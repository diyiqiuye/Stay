package com.stay.core

import android.content.Context
import android.content.SharedPreferences
import de.robv.android.xposed.XSharedPreferences

object Prefs {

    const val ENABLED = "enabled"
    const val RECALL_OUTGOING = "recall_outgoing"

    const val MOMENTS_ENABLED = "moments_enabled"

    const val MOMENTS_ADS = "moments_ads"
    const val MOMENTS_ORIGINAL = "moments_original"
    const val MOMENTS_FAKE_LIKES = "moments_fake_likes"
    const val MOMENTS_COMMENTS_ANTI = "moments_comments_anti"

    const val BIZ_MESSAGE_LIST = "biz_message_list"

    const val VOICE_FORWARD = "voice_forward"
    const val NOTICE_ENABLED = "notice_enabled"
    const val NOTICE_DIM = "notice_dim"
    const val NOTICE_BADGE = "notice_badge"
    const val BADGE_TYPE = "badge_type"
    const val NOTICE_LABEL = "notice_label"
    const val VERBOSE = "verbose"

    const val GROUPING_ENABLED = "grouping_enabled"
    const val GROUP_SHOW_UNREAD = "group_show_unread"
    const val GROUP_INCLUDE_OFFICIAL_UNREAD = "group_include_official_unread"
    const val GROUP_ALL_LABEL = "group_all_label"

    const val LIQUID_GLASS_ENABLED = "liquid_glass_enabled"

    const val DEFAULT_LABEL = "已拦截撤回消息"

    const val BADGE_TYPE_ICON = "icon"
    const val BADGE_TYPE_TEXT = "text"

    const val DEX_CACHE_TAG = "dex_cache_tag"
    const val RECALL_RECORDS = "recall_records"

    @Volatile
    private var modulePrefs: XSharedPreferences? = null

    private fun sp() = Core.app?.getSharedPreferences(Core.PREFS_NAME, Context.MODE_PRIVATE)

    fun initModulePrefs() {
        runCatching {
            val prefs = XSharedPreferences(Core.MODULE_PACKAGE, Core.MODULE_PREFS_NAME)
            if (!prefs.file.canRead()) {
                Log2.w("App 配置不可读（检查 LSPosed 作用域是否勾选了本模块）：${prefs.file}")
                return@runCatching
            }
            prefs.reload()
            modulePrefs = prefs
            runCatching {
                prefs.registerOnSharedPreferenceChangeListener(
                    SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                        runCatching { prefs.reload() }
                    },
                )
            }
            Log2.i("已载入 App 配置：${prefs.file}")
        }.onFailure { Log2.w("载入 App 配置失败：${it.message}") }
    }

    fun enabled(): Boolean = getBool(ENABLED, false)
    fun recallOutgoing(): Boolean = getBool(RECALL_OUTGOING, false)
    fun momentsEnabled(): Boolean = getBool(MOMENTS_ENABLED, false)
    fun momentsAds(): Boolean = getBool(MOMENTS_ADS, false)
    fun momentsOriginal(): Boolean = getBool(MOMENTS_ORIGINAL, false)
    fun momentsFakeLikes(): Boolean = getBool(MOMENTS_FAKE_LIKES, false)
    fun momentsCommentsAnti(): Boolean = getBool(MOMENTS_COMMENTS_ANTI, false)
    fun bizMessageList(): Boolean = getBool(BIZ_MESSAGE_LIST, false)
    fun voiceForward(): Boolean = getBool(VOICE_FORWARD, false)
    fun anyMomentsEnhancement(): Boolean =
        momentsAds() || momentsOriginal() || momentsFakeLikes() || momentsCommentsAnti()
    fun noticeEnabled(): Boolean = getBool(NOTICE_ENABLED, false)

    fun noticeDim(): Boolean = getBool(NOTICE_DIM, true)
    fun noticeBadge(): Boolean = getBool(NOTICE_BADGE, true)

    fun badgeType(): String = getString(BADGE_TYPE) ?: BADGE_TYPE_TEXT
    fun noticeLabel(): String = getString(NOTICE_LABEL)?.takeIf { it.isNotBlank() } ?: DEFAULT_LABEL
    fun verbose(): Boolean = getBool(VERBOSE, false)

    fun groupingEnabled(): Boolean = getBool(GROUPING_ENABLED, false)
    fun showGroupUnread(): Boolean = getBool(GROUP_SHOW_UNREAD, false)
    fun includeOfficialUnread(): Boolean = getBool(GROUP_INCLUDE_OFFICIAL_UNREAD, false)

    fun allTabLabel(): String = getString(GROUP_ALL_LABEL)?.takeIf { it.isNotBlank() } ?: "全部"

    fun liquidGlassEnabled(): Boolean = getBool(LIQUID_GLASS_ENABLED, false)

    fun setBool(key: String, value: Boolean) = putBool(key, value)

    fun getBool(key: String, def: Boolean): Boolean {
        modulePrefs?.let { prefs ->
            if (runCatching { prefs.contains(key) }.getOrDefault(false)) {
                return runCatching { prefs.getBoolean(key, def) }.getOrDefault(def)
            }
        }
        return runCatching { sp()?.getBoolean(key, def) ?: def }.getOrDefault(def)
    }

    fun putBool(key: String, value: Boolean) {
        runCatching { sp()?.edit()?.putBoolean(key, value)?.apply() }
    }

    fun getString(key: String, def: String? = null): String? {
        modulePrefs?.let { prefs ->
            if (runCatching { prefs.contains(key) }.getOrDefault(false)) {
                return runCatching { prefs.getString(key, def) }.getOrNull()
            }
        }
        return runCatching { sp()?.getString(key, def) }.getOrNull()
    }

    fun putString(key: String, value: String?) {
        runCatching { sp()?.edit()?.putString(key, value)?.apply() }
    }

    fun getStringSet(key: String): Set<String> {
        val raw = runCatching { sp()?.getStringSet(key, emptySet<String>()) }.getOrNull()
        return raw?.toSet() ?: emptySet()
    }

    fun putStringSet(key: String, value: Set<String>) {
        runCatching { sp()?.edit()?.putStringSet(key, value.toSet())?.apply() }
    }
}
