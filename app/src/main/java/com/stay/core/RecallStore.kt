package com.stay.core

import com.stay.hook.MessageInfo

object RecallStore {

    private const val SEP = "\u001F"
    private const val SEP_TIME = "\u001E"

    @Volatile
    private var cache: Set<String> = emptySet()

    fun init() {
        cache = Prefs.getStringSet(Prefs.RECALL_RECORDS)
        Log2.i("撤回记录已载入：${cache.size} 条")
    }

    fun key(talker: String, serverId: Long): String = "$talker$SEP$serverId"

    fun isRecalled(talker: String, serverId: Long): Boolean {
        val k = key(talker, serverId)
        return cache.any { it == k || it.startsWith("$k$SEP_TIME") }
    }

    fun isRecalled(msg: MessageInfo): Boolean = isRecalled(msg.talker, msg.serverId)

    fun timeOf(talker: String, serverId: Long): Long {
        val k = key(talker, serverId)
        return cache.firstOrNull { it.startsWith("$k$SEP_TIME") }
            ?.substringAfter(SEP_TIME)
            ?.toLongOrNull()
            ?: 0L
    }

    fun record(talker: String, serverId: Long): Boolean {
        if (isRecalled(talker, serverId)) return false
        cache = cache + "${key(talker, serverId)}$SEP_TIME${System.currentTimeMillis()}"
        Prefs.putStringSet(Prefs.RECALL_RECORDS, cache)
        return true
    }

    fun size(): Int = cache.size
}
