package com.stay.core

object ProtoEdit {

    private fun readVarint(b: ByteArray, pos: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var p = pos
        while (p < b.size) {
            val byte = b[p].toInt()
            result = result or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return result to (p + 1)
            shift += 7
            p++
            if (shift > 63) return null
        }
        return null
    }

    fun prependString(bytes: ByteArray?, fieldNo: Int, prefix: String): ByteArray? {
        if (bytes == null || bytes.isEmpty() || fieldNo <= 0 || prefix.isEmpty()) return null

        var pos = 0
        while (pos < bytes.size) {
            val (tag, afterTag) = readVarint(bytes, pos) ?: return null
            val field = (tag ushr 3).toInt()
            val wireType = (tag and 0x7).toInt()
            when (wireType) {
                0 -> pos = readVarint(bytes, afterTag)?.second ?: return null
                1 -> pos = afterTag + 8
                5 -> pos = afterTag + 4
                2 -> {
                    val (len, afterLen) = readVarint(bytes, afterTag) ?: return null
                    if (len < 0L || len > Int.MAX_VALUE) return null
                    val l = len.toInt()
                    if (afterLen + l > bytes.size) return null
                    if (field == fieldNo) {
                        val payload = String(bytes, afterLen, l, Charsets.UTF_8)
                        if (payload.contains(prefix)) return null
                        val newPayload = "$prefix $payload".toByteArray(Charsets.UTF_8)
                        val newBytes = writeVarint(newPayload.size.toLong()) + newPayload
                        val oldSegmentLen = (afterLen + l) - afterTag
                        val out = ByteArray(bytes.size - oldSegmentLen + newBytes.size)
                        bytes.copyInto(out, 0, 0, afterTag)
                        newBytes.copyInto(out, afterTag)
                        bytes.copyInto(out, afterTag + newBytes.size, afterLen + l)
                        return out
                    }
                    pos = afterLen + l
                }
                else -> return null
            }
            if (pos > bytes.size) return null
        }
        val marker = prefix.toByteArray(Charsets.UTF_8)
        val tagBytes = writeVarint(((fieldNo shl 3) or 2).toLong())
        val lenBytes = writeVarint(marker.size.toLong())
        val out = ByteArray(bytes.size + tagBytes.size + lenBytes.size + marker.size)
        bytes.copyInto(out, 0, 0, bytes.size)
        tagBytes.copyInto(out, bytes.size)
        lenBytes.copyInto(out, bytes.size + tagBytes.size)
        marker.copyInto(out, bytes.size + tagBytes.size + lenBytes.size)
        return out
    }

    private fun writeVarint(v: Long): ByteArray {
        var value = v
        val out = ArrayList<Byte>(5)
        while (true) {
            if (value and 0x7F.inv() == 0L) {
                out.add(value.toByte())
                return out.toByteArray()
            }
            out.add(((value and 0x7F) or 0x80).toByte())
            value = value ushr 7
        }
    }
}
