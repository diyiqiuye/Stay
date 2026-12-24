package com.stay.core

import org.json.JSONArray
import org.json.JSONObject

const val CONVERSATION_FOLDER_PREFIX = "stay_folder_"

enum class ConversationFolderType {
    MANUAL,
    PRESET_GROUPS,
    PRESET_OFFICIALS,
    SQL,
}

data class ConversationFolder(
    val id: String = "",
    val name: String = "",
    val members: List<String> = emptyList(),
    val type: ConversationFolderType = ConversationFolderType.MANUAL,
    val selectFields: String = "",
    val whereClause: String = "",
    val pinFlag: Long = 0L,
) {
    val isAuto: Boolean get() = type != ConversationFolderType.MANUAL

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("members", JSONArray(members))
        put("type", type.name)
        put("selectFields", selectFields)
        put("whereClause", whereClause)
        put("pinFlag", pinFlag)
    }

    companion object {
        fun fromJson(o: JSONObject): ConversationFolder? {
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
            val type = runCatching {
                ConversationFolderType.valueOf(o.optString("type"))
            }.getOrDefault(ConversationFolderType.MANUAL)
            val members = o.optJSONArray("members")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val member = arr.optString(i)
                        if (member.isNotBlank()) add(member)
                    }
                }
            }.orEmpty()
            return ConversationFolder(
                id = id,
                name = name,
                members = members.distinct(),
                type = type,
                selectFields = o.optString("selectFields"),
                whereClause = o.optString("whereClause"),
                pinFlag = o.optLong("pinFlag", 0L),
            )
        }
    }
}

object ConversationFolderCodec {

    fun decode(raw: String?): List<ConversationFolder> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val folder = ConversationFolder.fromJson(obj) ?: continue
                    if (folder.id.startsWith(CONVERSATION_FOLDER_PREFIX)) add(folder)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encode(folders: List<ConversationFolder>): String =
        JSONArray().apply { folders.forEach { put(it.toJson()) } }.toString()

    fun newId(): String = "$CONVERSATION_FOLDER_PREFIX${System.currentTimeMillis()}"
}

object ConversationFolderStore {

    interface Backend {
        fun read(): String?
        fun write(raw: String)
    }

    @Volatile
    private var backend: Backend? = null

    @Volatile
    private var cache: List<ConversationFolder>? = null

    @Volatile
    private var cachedRaw: String? = null

    fun bind(newBackend: Backend) {
        backend = newBackend
        invalidate()
    }

    fun invalidate() {
        cache = null
        cachedRaw = null
    }

    fun folders(): List<ConversationFolder> {
        cache?.let { return it }
        val raw = backend?.read()
        val loaded = ConversationFolderCodec.decode(raw)
        cachedRaw = raw
        cache = loaded
        return loaded
    }

    fun save(folders: List<ConversationFolder>) {
        val normalized = folders.filter { it.id.startsWith(CONVERSATION_FOLDER_PREFIX) && it.name.isNotBlank() }
        val raw = ConversationFolderCodec.encode(normalized)
        cache = normalized
        cachedRaw = raw
        backend?.write(raw)
    }

    fun byId(id: String?): ConversationFolder? =
        id?.let { folderId -> folders().firstOrNull { it.id == folderId } }

    fun upsert(folder: ConversationFolder) {
        val current = folders()
        val index = current.indexOfFirst { it.id == folder.id }
        val next = if (index >= 0) {
            current.toMutableList().also { it[index] = folder }
        } else {
            current + folder
        }
        save(next)
    }

    fun delete(id: String): Boolean {
        val current = folders()
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return false
        save(next)
        return true
    }

    fun newId(): String = ConversationFolderCodec.newId()
}
