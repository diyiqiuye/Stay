package com.stay.group

import java.lang.reflect.Field
import java.util.concurrent.ConcurrentHashMap

class ConversationItem(val instance: Any) {

    val username: String?
        get() {
            val (target, plan) = resolve()
            return (runCatching { plan.username?.get(target) }.getOrNull() as? String)
                ?.takeIf { it.isNotEmpty() }
        }

    val unread: Int
        get() {
            val (target, plan) = resolve()
            var sum = 0
            for (f in plan.unread) {
                sum += (runCatching { f.get(target) }.getOrNull() as? Number)?.toInt() ?: 0
            }
            return sum
        }

    private fun resolve(): Pair<Any, Plan> {
        val plan = planFor(instance.javaClass)
        val inner = plan.innerField?.let { field ->
            runCatching {
                field.isAccessible = true
                field.get(instance)
            }.getOrNull()
        }
        val innerPlan = plan.innerPlan
        return if (inner != null && innerPlan != null) inner to innerPlan else instance to plan
    }

    private class Plan(
        val username: Field?,
        val unread: List<Field>,
        val innerField: Field? = null,
        val innerPlan: Plan? = null,
    )

    companion object {

        private val FIELDS = ConcurrentHashMap<Class<*>, Plan>()

        private fun planFor(type: Class<*>): Plan {
            FIELDS[type]?.let { return it }
            val fields = ArrayList<Field>()
            var c: Class<*>? = type
            var depth = 0
            while (c != null && c != Any::class.java && depth < 8) {
                for (f in c.declaredFields) {
                    if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
                    runCatching { f.isAccessible = true }
                    fields.add(f)
                }
                c = c.superclass
                depth++
            }
            val username = fields.firstOrNull { it.name == "field_username" || it.name == "username" }
            val unread = fields.filter {
                it.name == "field_unReadCount" || it.name == "unReadCount" ||
                    it.name == "field_unReadMuteCount" || it.name == "unReadMuteCount"
            }
            var innerField: Field? = null
            var innerPlan: Plan? = null
            if (username == null) {
                innerField = fields.firstOrNull {
                    it.type != type && !it.type.isPrimitive && it.type != String::class.java &&
                        (it.name == "d" || it.type.name == "com.tencent.mm.storage.m4")
                }
                if (innerField != null) {
                    runCatching { innerField.isAccessible = true }
                    val inner = planFor(innerField.type)
                    if (inner.username != null) innerPlan = inner
                }
            }
            val plan = Plan(username, unread, if (innerPlan != null) innerField else null, innerPlan)
            FIELDS[type] = plan
            return plan
        }

        fun usernameOf(item: Any?): String? = when (item) {
            null -> null
            is Map<*, *> -> (item["username"] as? String)?.takeIf { it.isNotEmpty() }
            else -> ConversationItem(item).username
        }

        fun unreadOf(item: Any?): Int = when (item) {
            null -> 0
            is Map<*, *> -> listOf("field_unReadCount", "unReadCount", "field_unReadMuteCount", "unReadMuteCount")
                .sumOf { (item[it] as? Number)?.toInt() ?: 0 }
            else -> ConversationItem(item).unread
        }
    }
}

data class GroupFilter(val group: ConversationGroup, val members: Set<String>) {

    fun matches(item: Any?): Boolean {
        if (group.isAll) return true
        val username = ConversationItem.usernameOf(item) ?: return false
        return when (group.type) {
            GroupType.PRESET_UNREAD -> ConversationItem.unreadOf(item) > 0
            GroupType.PRESET_GROUPS -> GroupResolver.isChatRoom(username)
            GroupType.PRESET_FRIENDS -> !GroupResolver.isChatRoom(username) && !GroupResolver.isOfficial(username)
            GroupType.PRESET_OFFICIALS -> GroupResolver.isOfficial(username)
            GroupType.MANUAL, GroupType.SQL -> members.contains(username)
        }
    }

    companion object {
        fun of(groupId: String?): GroupFilter {
            val group = GroupStore.byId(groupId) ?: GroupStore.all()
            val members = when (group.type) {
                GroupType.MANUAL, GroupType.SQL -> GroupResolver.membersOf(group)
                else -> emptySet()
            }
            return GroupFilter(group, members)
        }
    }
}
