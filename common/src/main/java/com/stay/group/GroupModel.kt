package com.stay.group

import org.json.JSONArray
import org.json.JSONObject

enum class GroupType { MANUAL, PRESET_UNREAD, PRESET_GROUPS, PRESET_FRIENDS, PRESET_OFFICIALS, SQL }

enum class BuiltInLabel { UNREAD, GROUPS, FRIENDS, OFFICIALS }

const val GROUP_PREFIX = "shanhai_group_"

const val ALL_TAB_ID = "${GROUP_PREFIX}all"

data class ConversationGroup(
    val id: String,
    val name: String = "",
    val members: List<String> = emptyList(),
    val type: GroupType = GroupType.MANUAL,
    val selectFields: String = "",
    val whereClause: String = "",
    val builtInLabel: BuiltInLabel? = null,
) {

    val isAll: Boolean get() = id == ALL_TAB_ID

    val builtIn: BuiltInLabel?
        get() = builtInLabel ?: when (type) {
            GroupType.PRESET_UNREAD -> BuiltInLabel.UNREAD
            GroupType.PRESET_GROUPS -> BuiltInLabel.GROUPS
            GroupType.PRESET_FRIENDS -> BuiltInLabel.FRIENDS
            GroupType.PRESET_OFFICIALS -> BuiltInLabel.OFFICIALS
            else -> null
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.name)
        put("members", JSONArray(members))
        put("selectFields", selectFields)
        put("whereClause", whereClause)
        if (builtInLabel != null) put("builtInLabel", builtInLabel.name)
    }

    companion object {
        fun fromJson(o: JSONObject): ConversationGroup? {
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
            val type = runCatching { GroupType.valueOf(o.optString("type")) }.getOrDefault(GroupType.MANUAL)
            val members = o.optJSONArray("members")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            } ?: emptyList()
            val label = o.optString("builtInLabel").takeIf { it.isNotBlank() }
                ?.let { runCatching { BuiltInLabel.valueOf(it) }.getOrNull() }
            return ConversationGroup(
                id = id,
                name = o.optString("name"),
                members = members,
                type = type,
                selectFields = o.optString("selectFields"),
                whereClause = o.optString("whereClause"),
                builtInLabel = label,
            )
        }
    }
}

fun defaultGroups(seed: Long = System.currentTimeMillis()): List<ConversationGroup> = listOf(
    ConversationGroup(id = ALL_TAB_ID),
    ConversationGroup(id = "$GROUP_PREFIX${seed}1", type = GroupType.PRESET_UNREAD),
    ConversationGroup(id = "$GROUP_PREFIX${seed}2", type = GroupType.PRESET_GROUPS),
    ConversationGroup(id = "$GROUP_PREFIX${seed}3", type = GroupType.PRESET_FRIENDS),
    ConversationGroup(id = "$GROUP_PREFIX${seed}4", type = GroupType.PRESET_OFFICIALS),
)
