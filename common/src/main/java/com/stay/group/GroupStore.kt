package com.stay.group

import com.stay.core.Log2
import com.stay.core.Prefs
import org.json.JSONArray

object GroupStore {

    private const val KEY = "conversation_groups"

    @Volatile
    private var cache: List<ConversationGroup>? = null

    fun groups(): List<ConversationGroup> {
        cache?.let { return it }
        val loaded = load()
        cache = loaded
        return loaded
    }

    fun byId(id: String?): ConversationGroup? =
        id?.let { gid -> groups().firstOrNull { it.id == gid } }

    fun all(): ConversationGroup = groups().firstOrNull { it.isAll }
        ?: ConversationGroup(id = ALL_TAB_ID)

    fun upsert(group: ConversationGroup) {
        val current = groups()
        val index = current.indexOfFirst { it.id == group.id }
        val next = if (index >= 0) current.toMutableList().also { it[index] = group } else current + group
        save(next)
    }

    fun delete(id: String): Boolean {
        if (id == ALL_TAB_ID) return false
        val next = groups().filterNot { it.id == id }
        if (next.size == groups().size) return false
        save(next)
        return true
    }

    fun reorder(orderedIds: List<String>) {
        val current = groups()
        val byId = current.associateBy { it.id }
        val next = orderedIds.mapNotNull { byId[it] } +
            current.filterNot { it.id in orderedIds }
        save(next)
    }

    private fun save(list: List<ConversationGroup>) {
        cache = list
        val json = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
        Prefs.putString(KEY, json)
    }

    fun invalidate() {
        cache = null
    }

    private fun load(): List<ConversationGroup> {
        val raw = Prefs.getString(KEY)
        if (raw.isNullOrBlank()) {
            val defaults = defaultGroups()
            save(defaults)
            return defaults
        }
        val parsed = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { ConversationGroup.fromJson(it) } }
        }.getOrElse {
            Log2.w("分组数据解析失败，重置为默认：${it.message}")
            emptyList()
        }
        if (parsed.isEmpty()) {
            val defaults = defaultGroups()
            save(defaults)
            return defaults
        }
        val cleaned = parsed.filter { it.id == ALL_TAB_ID || !it.id.endsWith("_all") }
        val withAll = if (cleaned.any { it.isAll }) {
            cleaned
        } else {
            listOf(ConversationGroup(id = ALL_TAB_ID)) + cleaned
        }
        if (withAll != parsed) save(withAll)
        return withAll
    }

    fun newGroupId(): String = "$GROUP_PREFIX${System.currentTimeMillis()}"
}
