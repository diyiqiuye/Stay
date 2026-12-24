package com.stay.hook

import com.stay.core.Refl

class MessageInfo(val instance: Any) {

    val talker: String
        get() = Refl.stringField(instance, FIELD_TALKER).orEmpty()

    val serverId: Long
        get() = Refl.longField(instance, FIELD_MSG_SVR_ID)

    val localId: Long
        get() = Refl.longField(instance, FIELD_MSG_ID)

    val isSelfSender: Boolean
        get() = Refl.intField(instance, FIELD_IS_SEND) != 0

    val createTime: Long
        get() = Refl.longField(instance, FIELD_CREATE_TIME)

    val typeCode: Int
        get() = Refl.intField(instance, FIELD_TYPE)

    val isSystem: Boolean
        get() = typeCode == TYPE_SYSTEM || typeCode == TYPE_SYSTEM_NOTICE

    val content: String
        get() = Refl.stringField(instance, FIELD_CONTENT).orEmpty()

    val imagePath: String
        get() = Refl.stringField(instance, FIELD_IMG_PATH).orEmpty()

    val mentionedUsers: List<String>
        get() = parseAtUserList(msgSource)

    private val msgSource: String
        get() {
            val buffer = Refl.field(instance, FIELD_LVBUFFER) as? ByteArray ?: return ""
            if (buffer.isEmpty()) return ""
            if (buffer[0] != '{'.code.toByte() || buffer[buffer.lastIndex] != '}'.code.toByte()) return ""
            return runCatching {
                val bb = java.nio.ByteBuffer.wrap(buffer)
                bb.position(1)
                if (bb.remaining() >= 2) {
                    val n1 = bb.short.toInt()
                    if (n1 > 3072) return ""
                    if (n1 > 0 && bb.remaining() >= n1) bb.position(bb.position() + n1)
                }
                if (bb.remaining() >= 4) bb.position(bb.position() + 4)
                if (bb.remaining() < 2) return ""
                val n2 = bb.short.toInt()
                if (n2 > 3072) return ""
                if (n2 <= 0 || bb.remaining() < n2) return ""
                val bytes = ByteArray(n2)
                bb.get(bytes)
                String(bytes, Charsets.UTF_8)
            }.getOrDefault("")
        }

    val isUsable: Boolean
        get() = talker.isNotEmpty() && serverId != 0L

    override fun toString(): String = "MessageInfo(talker=$talker, svrId=$serverId, self=$isSelfSender)"

    companion object {
        const val FIELD_TALKER = "field_talker"
        const val FIELD_MSG_SVR_ID = "field_msgSvrId"
        const val FIELD_MSG_ID = "field_msgId"
        const val FIELD_IS_SEND = "field_isSend"
        const val FIELD_CREATE_TIME = "field_createTime"
        const val FIELD_TYPE = "field_type"
        const val FIELD_CONTENT = "field_content"
        const val FIELD_LVBUFFER = "field_lvbuffer"
    const val FIELD_IMG_PATH = "field_imgPath"
        const val TYPE_SYSTEM_NOTICE = 9999
        const val TYPE_SYSTEM = 10000

        private fun parseAtUserList(source: String): List<String> {
            if (source.isEmpty()) return emptyList()
            val start = source.indexOf("<atuserlist>")
            if (start < 0) return emptyList()
            var body = source.substring(start + "<atuserlist>".length)
            val end = body.indexOf("</atuserlist>")
            if (end >= 0) body = body.substring(0, end)
            body = body.trim()
            if (body.startsWith("<![CDATA[")) {
                body = body.removePrefix("<![CDATA[").substringBefore("]]>")
            }
            return body.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

        private fun looksLikeMsgInfo(obj: Any): Boolean {
            val c = obj.javaClass
            return hasField(c, FIELD_TALKER) && hasField(c, FIELD_MSG_SVR_ID) && hasField(c, FIELD_IS_SEND)
        }

        private fun hasField(c: Class<*>, name: String): Boolean {
            var cur: Class<*>? = c
            while (cur != null && cur != Any::class.java) {
                if (cur.declaredFields.any { it.name == name }) return true
                cur = cur.superclass
            }
            return false
        }

        fun find(root: Any?, depth: Int = 2): MessageInfo? {
            val found = search(root, depth, HashSet()) ?: return null
            return MessageInfo(found)
        }

        private fun search(node: Any?, depth: Int, seen: MutableSet<Any>): Any? {
            if (node == null || depth < 0) return null
            if (!seen.add(node)) return null
            if (looksLikeMsgInfo(node)) return node
            if (node is String || node is Number || node is Boolean) return null
            if (node.javaClass.isArray) return null

            var c: Class<*>? = node.javaClass
            var level = 0
            while (c != null && c != Any::class.java && level < 4) {
                for (f in c.declaredFields) {
                    if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
                    if (f.type.isPrimitive) continue
                    val value = runCatching {
                        f.isAccessible = true
                        f.get(node)
                    }.getOrNull() ?: continue
                    search(value, depth - 1, seen)?.let { return it }
                }
                c = c.superclass
                level++
            }
            return null
        }
    }
}
