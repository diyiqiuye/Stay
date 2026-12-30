package com.stay.hook

import com.stay.core.Core
import com.stay.core.Log2
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object MomentsInterceptStore {

    private const val KEY = "stay_moments_intercepted_v2"
    private const val LEGACY_KEY = "stay_moments_intercepted"
    private const val MAX = 500

    private val entries = ConcurrentHashMap<Long, Long>()
    private val loaded = AtomicBoolean(false)

    private fun ensureLoaded() {
        if (!loaded.compareAndSet(false, true)) return
        runCatching {
            val prefs = Core.prefs()
            val raw = prefs?.getString(KEY, null)
            if (raw != null) {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    if (id == 0L) continue
                    entries[id] = obj.optLong("time", 0L)
                }
                return@runCatching
            }
            val legacy = prefs?.getString(LEGACY_KEY, null) ?: return@runCatching
            val array = JSONArray(legacy)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id == 0L) continue
                entries[id] = 0L
            }
            prefs?.edit()?.remove(LEGACY_KEY)?.apply()
            persist()
        }.onFailure { Log2.w("朋友圈撤回记录加载失败：${it.message}") }
    }

    fun mark(snsId: Long, time: Long = System.currentTimeMillis()) {
        if (snsId == 0L) return
        ensureLoaded()
        val existing = entries[snsId]
        if (existing == null || (existing == 0L && time != 0L)) {
            entries[snsId] = time
        }
        persist()
    }

    fun isIntercepted(snsId: Long): Boolean {
        if (snsId == 0L) return false
        ensureLoaded()
        return entries.containsKey(snsId)
    }

    fun timeOf(snsId: Long): Long {
        if (snsId == 0L) return 0L
        ensureLoaded()
        return entries[snsId] ?: 0L
    }

    @Synchronized
    private fun persist() {
        runCatching {
            val array = JSONArray()
            entries.entries.sortedBy { it.value }.takeLast(MAX).forEach { (id, time) ->
                array.put(JSONObject().apply {
                    put("id", id)
                    put("time", time)
                })
            }
            Core.prefs()?.edit()?.putString(KEY, array.toString())?.apply()
        }.onFailure { Log2.w("朋友圈撤回记录保存失败：${it.message}") }
    }
}
