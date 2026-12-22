package com.stay.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Dynamic protobuf tree used for response tampering. Ported from WeKit's
 * WeProtoData with a self-contained wire-format reader/writer.
 */
class ProtoTree private constructor() {

    private val fields = ArrayList<Field>()
    private var packetPrefix: ByteArray = ByteArray(0)

    private enum class LenView { AUTO, SUB, UTF8, HEX }

    private data class Field(
        val fieldNumber: Int,
        val wireType: Int,
        var value: Any,
    )

    private class LenValue(raw: ByteArray?) {
        var raw: ByteArray = raw ?: ByteArray(0)
        var utf8: String? = null
        var sub: ProtoTree? = null
        var view: LenView = LenView.AUTO
    }

    companion object {
        fun fromBytes(bytes: ByteArray): ProtoTree {
            val data = ProtoTree()
            if (hasPacketPrefix(bytes)) {
                data.packetPrefix = bytes.copyOfRange(0, 4)
                data.parseMessageBytes(bytes.copyOfRange(4, bytes.size), 0)
            } else {
                data.parseMessageBytes(bytes, 0)
            }
            return data
        }

        fun fromMessageBytes(bytes: ByteArray): ProtoTree {
            val data = ProtoTree()
            data.parseMessageBytes(bytes, 0)
            return data
        }

        fun hasPacketPrefix(bytes: ByteArray?): Boolean =
            bytes != null && bytes.size >= 4 && (bytes[0].toInt() and 0xFF) == 0

        private fun bytesToHex(bytes: ByteArray?): String {
            if (bytes == null || bytes.isEmpty()) return ""
            return bytes.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        }

        private fun stripNonHex(s: String?): String =
            s?.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } ?: ""

        private fun hexToBytes(s: String): ByteArray {
            val clean = stripNonHex(s)
            if (clean.isEmpty()) return ByteArray(0)
            val len = clean.length / 2
            val out = ByteArray(len)
            for (i in 0 until len) {
                val hi = Character.digit(clean[i * 2], 16)
                val lo = Character.digit(clean[i * 2 + 1], 16)
                if (hi < 0 || lo < 0) return ByteArray(0)
                out[i] = ((hi shl 4) or lo).toByte()
            }
            return out
        }

        private fun tryDecodeUtf8(bytes: ByteArray): String? = runCatching {
            val text = String(bytes, StandardCharsets.UTF_8)
            text.takeIf { it.toByteArray(StandardCharsets.UTF_8).contentEquals(bytes) }
        }.getOrNull()

        private fun tryParseSubMessage(bytes: ByteArray, depth: Int): ProtoTree? {
            if (bytes.isEmpty() || depth > 64) return null
            return runCatching {
                val sub = ProtoTree()
                sub.parseMessageBytes(bytes, depth)
                if (sub.fields.isEmpty()) return@runCatching null
                val reencoded = sub.toMessageBytes()
                if (!reencoded.contentEquals(bytes)) null else sub
            }.getOrNull()
        }

        private fun analyzeLenValue(lv: LenValue, depth: Int) {
            tryParseSubMessage(lv.raw, depth)?.let {
                lv.sub = it
                lv.utf8 = null
                lv.view = LenView.SUB
                return
            }
            tryDecodeUtf8(lv.raw)?.let {
                lv.utf8 = it
                lv.sub = null
                lv.view = LenView.UTF8
                return
            }
            lv.utf8 = null
            lv.sub = null
            lv.view = LenView.HEX
        }

        private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int>? {
            var result = 0L
            var shift = 0
            var pos = start
            while (pos < bytes.size) {
                val byte = bytes[pos].toInt()
                result = result or ((byte and 0x7F).toLong() shl shift)
                if ((byte and 0x80) == 0) return result to (pos + 1)
                shift += 7
                pos++
                if (shift >= 64) return null
            }
            return null
        }

        private fun readFixed64(bytes: ByteArray, pos: Int): Long {
            var value = 0L
            for (i in 0 until 8) {
                value = value or ((bytes[pos + i].toLong() and 0xFF) shl (8 * i))
            }
            return value
        }

        private fun readFixed32(bytes: ByteArray, pos: Int): Int {
            var value = 0
            for (i in 0 until 4) {
                value = value or ((bytes[pos + i].toInt() and 0xFF) shl (8 * i))
            }
            return value
        }

        private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                }
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
        }

        private fun writeFixed64(out: ByteArrayOutputStream, value: Long) {
            for (i in 0 until 8) out.write(((value ushr (8 * i)) and 0xFF).toInt())
        }

        private fun writeFixed32(out: ByteArrayOutputStream, value: Int) {
            for (i in 0 until 4) out.write(((value ushr (8 * i)) and 0xFF))
        }
    }

    private fun parseMessageBytes(bytes: ByteArray, depth: Int) {
        if (depth > 64) throw IOException("protobuf nesting too deep")
        var pos = 0
        while (pos < bytes.size) {
            val (tag, afterTag) = readVarint(bytes, pos) ?: throw IOException("bad protobuf tag")
            pos = afterTag
            if (tag == 0L) break
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 7L).toInt()
            when (wireType) {
                0 -> {
                    val (value, next) = readVarint(bytes, pos) ?: throw IOException("bad varint")
                    fields.add(Field(fieldNumber, 0, value))
                    pos = next
                }
                1 -> {
                    if (pos + 8 > bytes.size) throw IOException("bad fixed64")
                    fields.add(Field(fieldNumber, 1, readFixed64(bytes, pos)))
                    pos += 8
                }
                2 -> {
                    val (lenValue, afterLen) = readVarint(bytes, pos) ?: throw IOException("bad length")
                    pos = afterLen
                    val len = lenValue.toInt()
                    if (len < 0 || pos + len > bytes.size) throw IOException("bad length value")
                    val lv = LenValue(bytes.copyOfRange(pos, pos + len))
                    analyzeLenValue(lv, depth + 1)
                    fields.add(Field(fieldNumber, 2, lv))
                    pos += len
                }
                5 -> {
                    if (pos + 4 > bytes.size) throw IOException("bad fixed32")
                    fields.add(Field(fieldNumber, 5, readFixed32(bytes, pos)))
                    pos += 4
                }
                else -> throw IOException("unexpected wireType: $wireType")
            }
        }
    }

    private fun ensureSub(lv: LenValue): ProtoTree? {
        lv.sub?.let { return it }
        return tryParseSubMessage(lv.raw, 0)?.also { lv.sub = it }
    }

    private fun ensureUtf8(lv: LenValue): String? {
        lv.utf8?.let { return it }
        return tryDecodeUtf8(lv.raw)?.also { lv.utf8 = it }
    }

    fun toJsonObject(): JSONObject {
        val obj = JSONObject()
        for (f in fields) {
            val key = f.fieldNumber.toString()
            val value = fieldValueToJson(f)
            if (!obj.has(key)) {
                obj.put(key, value)
            } else {
                val existing = obj.get(key)
                val array = existing as? JSONArray ?: JSONArray().also {
                    it.put(existing)
                    obj.put(key, it)
                }
                array.put(value)
            }
        }
        return obj
    }

    private fun fieldValueToJson(f: Field): Any {
        if (f.wireType != 2) return f.value
        val lv = f.value as LenValue
        return when (lv.view) {
            LenView.AUTO, LenView.SUB -> {
                ensureSub(lv)?.also { lv.view = LenView.SUB }?.toJsonObject()
                    ?: ensureUtf8(lv)?.also { lv.view = LenView.UTF8 }
                    ?: ("hex->" + bytesToHex(lv.raw)).also { lv.view = LenView.HEX }
            }
            LenView.UTF8 -> {
                ensureUtf8(lv)
                    ?: ensureSub(lv)?.toJsonObject()
                    ?: ("hex->" + bytesToHex(lv.raw))
            }
            LenView.HEX -> "hex->" + bytesToHex(lv.raw)
        }
    }

    fun toMessageBytes(): ByteArray {
        val bos = ByteArrayOutputStream()
        for (f in fields) {
            when (f.wireType) {
                0 -> {
                    writeVarint(bos, (f.fieldNumber shl 3).toLong())
                    writeVarint(bos, f.value as Long)
                }
                1 -> {
                    writeVarint(bos, ((f.fieldNumber shl 3) or 1).toLong())
                    writeFixed64(bos, f.value as Long)
                }
                2 -> {
                    val lv = f.value as LenValue
                    val sub = lv.sub
                    if (sub != null) {
                        val newRaw = sub.toMessageBytes()
                        if (!newRaw.contentEquals(lv.raw)) lv.raw = newRaw
                    } else if (lv.utf8 != null && lv.view == LenView.UTF8) {
                        val newRaw = lv.utf8!!.toByteArray(StandardCharsets.UTF_8)
                        if (!newRaw.contentEquals(lv.raw)) lv.raw = newRaw
                    }
                    writeVarint(bos, ((f.fieldNumber shl 3) or 2).toLong())
                    writeVarint(bos, lv.raw.size.toLong())
                    bos.write(lv.raw)
                }
                5 -> {
                    writeVarint(bos, ((f.fieldNumber shl 3) or 5).toLong())
                    writeFixed32(bos, f.value as Int)
                }
            }
        }
        return bos.toByteArray()
    }

    fun toPacketBytes(): ByteArray {
        val body = toMessageBytes()
        if (packetPrefix.isEmpty()) return body
        val out = ByteArray(packetPrefix.size + body.size)
        packetPrefix.copyInto(out, 0)
        body.copyInto(out, packetPrefix.size)
        return out
    }

    private fun findFieldIndex(fieldNumber: Int, occurrenceIndex: Int): Int {
        var occurrence = 0
        for (i in fields.indices) {
            if (fields[i].fieldNumber == fieldNumber) {
                if (occurrence == occurrenceIndex) return i
                occurrence++
            }
        }
        return -1
    }

    private fun indicesOf(fieldNumber: Int): List<Int> =
        fields.indices.filter { fields[it].fieldNumber == fieldNumber }

    private fun removeAllOccurrences(fieldNumber: Int): Int {
        val before = fields.size
        fields.removeAll { it.fieldNumber == fieldNumber }
        return before - fields.size
    }

    fun applyViewJson(view: JSONObject?, deleteMissing: Boolean): Int {
        if (view == null) return 0
        var changes = 0

        if (deleteMissing) {
            val existing = fields.map { it.fieldNumber }.distinct()
            for (fieldNumber in existing) {
                if (!view.has(fieldNumber.toString())) changes += removeAllOccurrences(fieldNumber)
            }
        }

        val keys = ArrayList<String>()
        val keyIterator = view.keys()
        while (keyIterator.hasNext()) keys.add(keyIterator.next())

        for (key in keys) {
            val fieldNumber = key.toIntOrNull() ?: continue
            val value = view.opt(key)
            if (value == null || value == JSONObject.NULL) {
                if (deleteMissing) changes += removeAllOccurrences(fieldNumber)
                continue
            }
            if (value is JSONArray) {
                val indices = indicesOf(fieldNumber)
                val min = minOf(value.length(), indices.size)
                for (i in 0 until min) {
                    val item = value.opt(i)
                    if (item == JSONObject.NULL) continue
                    changes += applyOne(fields[indices[i]], item, deleteMissing)
                }
                if (deleteMissing && indices.size > value.length()) {
                    for (i in indices.size - 1 downTo value.length()) {
                        fields.removeAt(indices[i])
                        changes++
                    }
                }
            } else {
                val index = findFieldIndex(fieldNumber, 0)
                if (index >= 0) changes += applyOne(fields[index], value, deleteMissing)
            }
        }
        return changes
    }

    private fun applyOne(field: Field, value: Any, deleteMissing: Boolean): Int {
        return runCatching {
            when (field.wireType) {
                0, 1 -> {
                    field.value = when (value) {
                        is Number -> value.toLong()
                        is String -> value.toLong()
                        else -> return@runCatching 0
                    }
                    1
                }
                5 -> {
                    field.value = when (value) {
                        is Number -> value.toInt()
                        is String -> value.toInt()
                        else -> return@runCatching 0
                    }
                    1
                }
                2 -> {
                    val lv = field.value as LenValue
                    when (value) {
                        is JSONObject -> {
                            val sub = ensureSub(lv) ?: ProtoTree()
                            val changes = sub.applyViewJson(value, deleteMissing)
                            lv.sub = sub
                            lv.raw = sub.toMessageBytes()
                            lv.utf8 = null
                            lv.view = LenView.SUB
                            maxOf(1, changes)
                        }
                        is String -> {
                            if (value.startsWith("hex->")) {
                                lv.raw = hexToBytes(value.substring(5))
                                lv.utf8 = null
                                lv.sub = null
                                lv.view = LenView.HEX
                            } else {
                                lv.utf8 = value
                                lv.raw = value.toByteArray(StandardCharsets.UTF_8)
                                lv.sub = null
                                lv.view = LenView.UTF8
                            }
                            1
                        }
                        else -> 0
                    }
                }
                else -> 0
            }
        }.getOrDefault(0)
    }
}
