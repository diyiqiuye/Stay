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

    val isUsable: Boolean
        get() = talker.isNotEmpty() && serverId != 0L

    override fun toString(): String = "MessageInfo(talker=$talker, svrId=$serverId, self=$isSelfSender)"

    companion object {
        const val FIELD_TALKER = "field_talker"
        const val FIELD_MSG_SVR_ID = "field_msgSvrId"
        const val FIELD_MSG_ID = "field_msgId"
        const val FIELD_IS_SEND = "field_isSend"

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
