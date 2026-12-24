package com.stay.core

import android.content.Context
import java.util.concurrent.CopyOnWriteArrayList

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
    const val AUTO_RAW_IMAGE = "auto_raw_image"
    const val AUTO_VIEW_ORIGINAL = "auto_view_original"
    const val FORCE_NOTIFY_UNLIMITED = "force_notify_unlimited"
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

    const val MESSAGE_TIME_ENABLED = "message_time_enabled"
    const val MESSAGE_TIME_TEMPLATE = "message_time_template"
    const val MESSAGE_TIME_FORMAT = "message_time_format"
    const val MESSAGE_TIME_SIZE = "message_time_size"
    const val MESSAGE_TIME_COLOR_LIGHT = "message_time_color_light"
    const val MESSAGE_TIME_COLOR_DARK = "message_time_color_dark"
    const val MESSAGE_TIME_CENTERED = "message_time_centered"

    const val SWIPE_OPS_ENABLED = "swipe_ops_enabled"
    const val SWIPE_OPS_REPEAT = "swipe_ops_repeat_enabled"
    const val SWIPE_OPS_STICKER = "swipe_ops_sticker_enabled"
    const val SWIPE_OPS_IMAGE = "swipe_ops_image_enabled"

    const val CENTER_PROFILE_CARD_ENABLED = "center_profile_card_enabled"
    const val CENTER_PROFILE_SHOW_NAME = "center_profile_show_name"
    const val CENTER_PROFILE_SHOW_ALIAS = "center_profile_show_alias"
    const val CENTER_PROFILE_SHOW_SIGNATURE = "center_profile_show_signature"
    const val CENTER_PROFILE_NAME_TEXT = "center_profile_name_text"
    const val CENTER_PROFILE_ALIAS_TEXT = "center_profile_alias_text"
    const val CENTER_PROFILE_SIGNATURE_TEXT = "center_profile_signature_text"
    const val CENTER_PROFILE_AVATAR_TOP_MARGIN = "center_profile_avatar_top_margin"
    const val CENTER_PROFILE_AVATAR_SIZE = "center_profile_avatar_size"
    const val CENTER_PROFILE_NAME_TOP_MARGIN = "center_profile_name_top_margin"
    const val CENTER_PROFILE_ALIAS_TOP_MARGIN = "center_profile_alias_top_margin"
    const val CENTER_PROFILE_SIGNATURE_TOP_MARGIN = "center_profile_signature_top_margin"
    const val CENTER_PROFILE_LIGHT_BG = "center_profile_light_bg"
    const val CENTER_PROFILE_DARK_BG = "center_profile_dark_bg"

    const val HIDE_ME_TAB_ENABLED = "hide_me_tab_enabled"
    const val HIDE_ME_MOMENTS = "hide_me_moments"
    const val HIDE_ME_FINDER = "hide_me_finder"
    const val HIDE_ME_CARDS = "hide_me_cards"
    const val HIDE_ME_EMOJI = "hide_me_emoji"

    const val DEFAULT_PROFILE_AVATAR_TOP_MARGIN = 40
    const val DEFAULT_PROFILE_AVATAR_SIZE = 80
    const val DEFAULT_PROFILE_NAME_TOP_MARGIN = 4
    const val DEFAULT_PROFILE_ALIAS_TOP_MARGIN = 4
    const val DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN = 4
    const val DEFAULT_PROFILE_LIGHT_BG = "#FFFFFFFF"
    const val DEFAULT_PROFILE_DARK_BG = "#FF191919"

    const val DEFAULT_MESSAGE_TIME_TEMPLATE = "\$time"
    const val LEGACY_MESSAGE_TIME_TEMPLATE = "\$time | \$type"
    const val DEFAULT_MESSAGE_TIME_FORMAT = "yyyy/MM/dd HH:mm:ss"
    const val DEFAULT_MESSAGE_TIME_SIZE = 11
    const val DEFAULT_MESSAGE_TIME_COLOR = "gray"

    const val LIQUID_GLASS_ENABLED = "liquid_glass_enabled"

    const val GLASS_SOLID_BAR = "glass_solid_bar_enabled"
    const val GLASS_OUTLINE = "glass_outline_enabled"
    const val GLASS_CLASSIC_NAVIGATION = "glass_classic_navigation"
    const val GLASS_THEME_MODE = "glass_theme_mode"
    const val GLASS_ICON_ONLY = "glass_icon_only"
    const val GLASS_SELECTED_ACCENT = "glass_selected_accent"
    const val GLASS_TAB_WIDTH = "glass_tab_width"
    const val GLASS_BOTTOM_PADDING = "glass_bottom_padding"
    const val GLASS_BLUR_RADIUS = "glass_blur_radius"
    const val GLASS_BAR_HEIGHT = "glass_bar_height"
    const val GLASS_ICON_SCALE = "glass_icon_scale"
    const val GLASS_TEXT_SIZE = "glass_text_size"
    const val GLASS_DARK_HIGHLIGHT_STRENGTH = "glass_dark_bar_highlight_strength"
    const val GLASS_FULL_BAR_SIDE_MARGIN = "glass_full_bar_side_margin_percent"
    const val GLASS_BOTTOM_BAR_MARGIN = "glass_bottom_bar_margin_percent"
    const val WECHAT_REBUILD_MENU = "wechat_rebuild_menu"
    const val HOME_QUICK_PANEL_ENABLED = "home_quick_panel_enabled"
    const val HOME_QUICK_PANEL_CARD_TIME = "home_quick_panel_card_time"
    const val HOME_QUICK_PANEL_CARD_WALLET = "home_quick_panel_card_wallet"
    const val HOME_QUICK_PANEL_CARD_HITOKOTO = "home_quick_panel_card_hitokoto"
    const val HOME_QUICK_PANEL_ACT_MARK_READ = "home_quick_panel_act_mark_read"
    const val HOME_QUICK_PANEL_ACT_SCAN = "home_quick_panel_act_scan"
    const val HOME_QUICK_PANEL_ACT_PAY = "home_quick_panel_act_pay"
    const val HOME_QUICK_PANEL_ACT_ADD_FRIEND = "home_quick_panel_act_add_friend"
    const val HOME_QUICK_PANEL_ACT_MOMENTS = "home_quick_panel_act_moments"

    const val FAKE_LOCATION_ENABLED = "fake_location_enabled"
    const val FAKE_LOCATION_LAT = "fake_location_lat"
    const val FAKE_LOCATION_LNG = "fake_location_lng"
    const val FAKE_LOCATION_RANDOM_ENABLED = "fake_location_random_enabled"
    const val FAKE_LOCATION_RANDOM_RADIUS_M = "fake_location_random_radius_m"
    const val FAKE_LOCATION_RANDOM_INTERVAL_SEC = "fake_location_random_interval_sec"
    const val DEFAULT_FAKE_LOCATION_LAT = 31.224361f
    const val DEFAULT_FAKE_LOCATION_LNG = 121.469170f

    const val ROUND_AVATAR_ENABLED = "round_avatar_enabled"
    const val ROUND_AVATAR_RADIUS = "round_avatar_radius_factor"
    const val DEFAULT_ROUND_AVATAR_RADIUS = 0.5f

    const val CONVERSATION_AGGREGATION_ENABLED = "conversation_aggregation_enabled"
    const val CONVERSATION_ADD_TO_FOLDER_ENABLED = "conversation_add_to_folder_enabled"
    const val CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG = "conversation_add_to_folder_open_config"

    const val REMOVE_OFFICIAL_ACCOUNT_ADS = "remove_official_account_ads"
    const val REMOVE_ARTICLE_ADS = "remove_article_ads"
    const val DISABLE_PAT = "disable_pat"
    const val DISABLE_HOST_HOT_UPDATES = "disable_host_hot_updates"

    const val DEFAULT_LABEL = "对方撤回了一条消息"

    const val BADGE_TYPE_ICON = "icon"
    const val BADGE_TYPE_TEXT = "text"

    const val DEX_CACHE_TAG = "dex_cache_tag"
    const val RECALL_RECORDS = "recall_records"

    @Volatile
    private var remoteMap: Map<String, Any?>? = null

    private val configListeners = CopyOnWriteArrayList<Runnable>()

    private fun sp() = Core.app?.getSharedPreferences(Core.PREFS_NAME, Context.MODE_PRIVATE)

    fun addConfigListener(listener: Runnable) {
        if (!configListeners.contains(listener)) configListeners.add(listener)
    }

    fun setRemoteSnapshot(values: Map<String, Any?>) {
        remoteMap = values
        for (listener in configListeners) {
            runCatching { listener.run() }
        }
    }

    private fun remoteRaw(key: String): Pair<Boolean, Any?> {
        val map = remoteMap
        if (map != null && map.containsKey(key)) {
            return true to map[key]
        }
        return false to null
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
    fun autoRawImage(): Boolean = getBool(AUTO_RAW_IMAGE, false)
    fun autoViewOriginal(): Boolean = getBool(AUTO_VIEW_ORIGINAL, false)
    fun forceNotifyUnlimited(): Boolean = getBool(FORCE_NOTIFY_UNLIMITED, false)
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
    fun glassSolidBar(): Boolean = getBool(GLASS_SOLID_BAR, false)
    fun glassOutline(): Boolean = getBool(GLASS_OUTLINE, true)
    fun glassClassicNavigation(): Boolean = getBool(GLASS_CLASSIC_NAVIGATION, false)
    fun glassThemeMode(): Int = getInt(GLASS_THEME_MODE, 0)
    fun glassIconOnly(): Boolean = getBool(GLASS_ICON_ONLY, false)
    fun glassSelectedAccent(): Boolean = getBool(GLASS_SELECTED_ACCENT, false)
    fun glassTabWidth(): Float = getFloat(GLASS_TAB_WIDTH, 76f)
    fun glassBottomPadding(): Float = getFloat(GLASS_BOTTOM_PADDING, 12f)
    fun glassBlurRadius(): Float = getFloat(GLASS_BLUR_RADIUS, 2f)
    fun glassBarHeight(): Float = getFloat(GLASS_BAR_HEIGHT, 56f)
    fun glassIconScale(): Float = getFloat(GLASS_ICON_SCALE, 1f)
    fun glassTextSize(): Float = getFloat(GLASS_TEXT_SIZE, 11f)
    fun glassDarkHighlightStrength(): Float = getFloat(GLASS_DARK_HIGHLIGHT_STRENGTH, 0.5f)
    fun glassFullBarSideMargin(): Float = getFloat(GLASS_FULL_BAR_SIDE_MARGIN, 100f)
    fun glassBottomBarMargin(): Float = getFloat(GLASS_BOTTOM_BAR_MARGIN, 100f)
    fun wechatRebuildMenu(): Boolean = getBool(WECHAT_REBUILD_MENU, false)
    fun homeQuickPanelEnabled(): Boolean = getBool(HOME_QUICK_PANEL_ENABLED, false)

    fun fakeLocationEnabled(): Boolean = getBool(FAKE_LOCATION_ENABLED, false)
    fun fakeLocationLat(): Float = getFloat(FAKE_LOCATION_LAT, DEFAULT_FAKE_LOCATION_LAT)
    fun fakeLocationLng(): Float = getFloat(FAKE_LOCATION_LNG, DEFAULT_FAKE_LOCATION_LNG)
    fun fakeLocationRandomEnabled(): Boolean = getBool(FAKE_LOCATION_RANDOM_ENABLED, false)
    fun fakeLocationRandomRadiusM(): Int = getInt(FAKE_LOCATION_RANDOM_RADIUS_M, 100).coerceIn(10, 2000)
    fun fakeLocationRandomIntervalSec(): Int = getInt(FAKE_LOCATION_RANDOM_INTERVAL_SEC, 30).coerceIn(5, 600)

    fun roundAvatarEnabled(): Boolean = getBool(ROUND_AVATAR_ENABLED, false)
    fun roundAvatarRadiusFactor(): Float =
        getFloat(ROUND_AVATAR_RADIUS, DEFAULT_ROUND_AVATAR_RADIUS).coerceIn(0.1f, 0.5f)

    fun conversationAggregationEnabled(): Boolean = getBool(CONVERSATION_AGGREGATION_ENABLED, false)
    fun conversationAddToFolderEnabled(): Boolean = conversationAggregationEnabled()
    fun conversationAddToFolderOpenConfig(): Boolean = getBool(CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, false)

    fun removeOfficialAccountAds(): Boolean = getBool(REMOVE_OFFICIAL_ACCOUNT_ADS, false)
    fun removeArticleAds(): Boolean = getBool(REMOVE_ARTICLE_ADS, false)
    fun disablePat(): Boolean = getBool(DISABLE_PAT, false)
    fun disableHostHotUpdates(): Boolean = getBool(DISABLE_HOST_HOT_UPDATES, false)

    fun messageTimeEnabled(): Boolean = getBool(MESSAGE_TIME_ENABLED, false)
    fun messageTimeTemplate(): String {
        val stored = getString(MESSAGE_TIME_TEMPLATE)
        if (stored == null || stored == LEGACY_MESSAGE_TIME_TEMPLATE) return DEFAULT_MESSAGE_TIME_TEMPLATE
        return stored
    }
    fun messageTimeFormat(): String =
        getString(MESSAGE_TIME_FORMAT)?.takeIf { it.isNotBlank() } ?: DEFAULT_MESSAGE_TIME_FORMAT
    fun messageTimeSize(): Int = getInt(MESSAGE_TIME_SIZE, DEFAULT_MESSAGE_TIME_SIZE)
    fun messageTimeColorLight(): String =
        getString(MESSAGE_TIME_COLOR_LIGHT)?.takeIf { it.isNotBlank() } ?: DEFAULT_MESSAGE_TIME_COLOR
    fun messageTimeColorDark(): String =
        getString(MESSAGE_TIME_COLOR_DARK)?.takeIf { it.isNotBlank() } ?: DEFAULT_MESSAGE_TIME_COLOR
    fun messageTimeCentered(): Boolean = getBool(MESSAGE_TIME_CENTERED, false)

    fun swipeOpsEnabled(): Boolean = getBool(SWIPE_OPS_ENABLED, false)
    fun swipeOpsRepeatEnabled(): Boolean = getBool(SWIPE_OPS_REPEAT, true)
    fun swipeOpsStickerEnabled(): Boolean = getBool(SWIPE_OPS_STICKER, true)
    fun swipeOpsImageEnabled(): Boolean = getBool(SWIPE_OPS_IMAGE, true)

    fun centerProfileCardEnabled(): Boolean = getBool(CENTER_PROFILE_CARD_ENABLED, false)
    fun centerProfileShowName(): Boolean = getBool(CENTER_PROFILE_SHOW_NAME, true)
    fun centerProfileShowAlias(): Boolean = getBool(CENTER_PROFILE_SHOW_ALIAS, true)
    fun centerProfileShowSignature(): Boolean = getBool(CENTER_PROFILE_SHOW_SIGNATURE, true)
    fun centerProfileNameText(): String = getString(CENTER_PROFILE_NAME_TEXT).orEmpty()
    fun centerProfileAliasText(): String = getString(CENTER_PROFILE_ALIAS_TEXT).orEmpty()
    fun centerProfileSignatureText(): String = getString(CENTER_PROFILE_SIGNATURE_TEXT).orEmpty()
    fun centerProfileAvatarTopMargin(): Int =
        getInt(CENTER_PROFILE_AVATAR_TOP_MARGIN, DEFAULT_PROFILE_AVATAR_TOP_MARGIN)
    fun centerProfileAvatarSize(): Int =
        getInt(CENTER_PROFILE_AVATAR_SIZE, DEFAULT_PROFILE_AVATAR_SIZE)
    fun centerProfileNameTopMargin(): Int =
        getInt(CENTER_PROFILE_NAME_TOP_MARGIN, DEFAULT_PROFILE_NAME_TOP_MARGIN)
    fun centerProfileAliasTopMargin(): Int =
        getInt(CENTER_PROFILE_ALIAS_TOP_MARGIN, DEFAULT_PROFILE_ALIAS_TOP_MARGIN)
    fun centerProfileSignatureTopMargin(): Int =
        getInt(CENTER_PROFILE_SIGNATURE_TOP_MARGIN, DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN)
    fun centerProfileLightBg(): String =
        getString(CENTER_PROFILE_LIGHT_BG)?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_LIGHT_BG
    fun centerProfileDarkBg(): String =
        getString(CENTER_PROFILE_DARK_BG)?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_DARK_BG

    fun hideMeTabEnabled(): Boolean = getBool(HIDE_ME_TAB_ENABLED, false)
    fun hideMeMoments(): Boolean = getBool(HIDE_ME_MOMENTS, false)
    fun hideMeFinder(): Boolean = getBool(HIDE_ME_FINDER, false)
    fun hideMeCards(): Boolean = getBool(HIDE_ME_CARDS, false)
    fun hideMeEmoji(): Boolean = getBool(HIDE_ME_EMOJI, false)

    fun setBool(key: String, value: Boolean) = putBool(key, value)

    fun getBool(key: String, def: Boolean): Boolean {
        val (has, value) = remoteRaw(key)
        if (has) return (value as? Boolean) ?: def
        return runCatching { sp()?.getBoolean(key, def) ?: def }.getOrDefault(def)
    }

    fun putBool(key: String, value: Boolean) {
        runCatching { sp()?.edit()?.putBoolean(key, value)?.apply() }
    }

    fun getString(key: String, def: String? = null): String? {
        val (has, value) = remoteRaw(key)
        if (has) return (value as? String) ?: def
        return runCatching { sp()?.getString(key, def) }.getOrNull()
    }

    fun putString(key: String, value: String?) {
        runCatching { sp()?.edit()?.putString(key, value)?.apply() }
    }

    fun getInt(key: String, def: Int): Int {
        val (has, value) = remoteRaw(key)
        if (has) return (value as? Number)?.toInt() ?: def
        return runCatching { sp()?.getInt(key, def) ?: def }.getOrDefault(def)
    }

    fun putInt(key: String, value: Int) {
        runCatching { sp()?.edit()?.putInt(key, value)?.apply() }
    }

    fun getFloat(key: String, def: Float): Float {
        val (has, value) = remoteRaw(key)
        if (has) return (value as? Number)?.toFloat() ?: def
        return runCatching { sp()?.getFloat(key, def) ?: def }.getOrDefault(def)
    }

    fun putFloat(key: String, value: Float) {
        runCatching { sp()?.edit()?.putFloat(key, value)?.apply() }
    }

    fun getStringSet(key: String): Set<String> {
        val raw = runCatching { sp()?.getStringSet(key, emptySet<String>()) }.getOrNull()
        return raw?.toSet() ?: emptySet()
    }

    fun putStringSet(key: String, value: Set<String>) {
        runCatching { sp()?.edit()?.putStringSet(key, value.toSet())?.apply() }
    }
}
