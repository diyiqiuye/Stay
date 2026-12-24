package com.stay.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.stay.R
import com.stay.core.Prefs
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.HorizontalSplit
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Photos
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Stopwatch

internal data class ModuleStatus(
    val active: Boolean = false,
    val activatedAt: String? = null,
    val moduleVersion: String = "?",
    val wechatVersion: String = "?",
)

internal data class FeatureSpec(
    val key: String,
    val titleRes: Int,
    val icon: ImageVector,
    val default: Boolean,
)

internal data class FeatureGroup(
    val titleRes: Int,
    val icon: ImageVector,
    val features: List<FeatureSpec>,
)

internal data class AvatarContact(
    val username: String,
    val display: String,
)

internal val MESSAGE_TIME_PLACEHOLDERS = listOf(
    R.string.message_time_placeholder_time to "\$time",
    R.string.message_time_placeholder_relative to "\$relativeTime",
    R.string.message_time_placeholder_type to "\$type",
    R.string.message_time_placeholder_msg_id to "\$msgId",
    R.string.message_time_placeholder_msg_svr_id to "\$msgSvrId",
    R.string.message_time_placeholder_mentioned to "\$mentionedUsers",
)

internal fun primaryFeatures(): List<FeatureSpec> = listOf(
    FeatureSpec(Prefs.ENABLED, R.string.feature_recall_master, MiuixIcons.Messages, false),
)

internal fun chatFeatures(): List<FeatureSpec> = listOf(
    FeatureSpec(Prefs.MESSAGE_TIME_ENABLED, R.string.feature_message_time, MiuixIcons.Stopwatch, false),
    FeatureSpec(Prefs.SWIPE_OPS_ENABLED, R.string.feature_swipe_ops, MiuixIcons.Send, false),
    FeatureSpec(Prefs.AUTO_RAW_IMAGE, R.string.feature_auto_raw_image, MiuixIcons.Photos, false),
    FeatureSpec(Prefs.AUTO_VIEW_ORIGINAL, R.string.feature_auto_view_original, MiuixIcons.Photos, false),
    FeatureSpec(Prefs.FORCE_NOTIFY_UNLIMITED, R.string.feature_force_notify_unlimited, MiuixIcons.Notes, false),
    FeatureSpec(Prefs.DISABLE_PAT, R.string.feature_disable_pat, MiuixIcons.Blocklist, false),
)

internal fun featureGroups(): List<FeatureGroup> = listOf(
    FeatureGroup(
        R.string.section_advanced,
        MiuixIcons.Messages,
        listOf(
            FeatureSpec(Prefs.NOTICE_ENABLED, R.string.feature_notice, MiuixIcons.Notes, false),
            FeatureSpec(Prefs.RECALL_OUTGOING, R.string.feature_outgoing, MiuixIcons.Send, false),
        ),
    ),
    FeatureGroup(
        R.string.section_moments,
        MiuixIcons.Photos,
        listOf(
            FeatureSpec(Prefs.MOMENTS_ENABLED, R.string.feature_moments, MiuixIcons.Photos, false),
            FeatureSpec(Prefs.MOMENTS_ADS, R.string.feature_moments_ads, MiuixIcons.Blocklist, false),
            FeatureSpec(Prefs.MOMENTS_ORIGINAL, R.string.feature_moments_original, MiuixIcons.Photos, false),
            FeatureSpec(Prefs.MOMENTS_FAKE_LIKES, R.string.feature_moments_fake_likes, MiuixIcons.Notes, false),
            FeatureSpec(Prefs.MOMENTS_COMMENTS_ANTI, R.string.feature_moments_comments, MiuixIcons.Notes, false),
        ),
    ),
    FeatureGroup(
        R.string.section_beautify,
        MiuixIcons.Photos,
        listOf(
            FeatureSpec(Prefs.LIQUID_GLASS_ENABLED, R.string.feature_liquid_glass, MiuixIcons.HorizontalSplit, false),
            FeatureSpec(Prefs.CENTER_PROFILE_CARD_ENABLED, R.string.feature_center_profile_card, MiuixIcons.Contacts, false),
            FeatureSpec(Prefs.HIDE_ME_TAB_ENABLED, R.string.feature_hide_me_tab, MiuixIcons.Blocklist, false),
            FeatureSpec(Prefs.HOME_QUICK_PANEL_ENABLED, R.string.feature_home_quick_panel, MiuixIcons.GridView, false),
        ),
    ),
    FeatureGroup(
        R.string.section_grouping,
        MiuixIcons.Sort,
        listOf(
            FeatureSpec(Prefs.GROUPING_ENABLED, R.string.feature_grouping, MiuixIcons.Sort, false),
            FeatureSpec(
                Prefs.CONVERSATION_AGGREGATION_ENABLED,
                R.string.feature_conversation_aggregation,
                MiuixIcons.Notes,
                false,
            ),
        ),
    ),
    FeatureGroup(
        R.string.section_other,
        MiuixIcons.GridView,
        listOf(
            FeatureSpec(Prefs.BIZ_MESSAGE_LIST, R.string.feature_biz_message_list, MiuixIcons.Messages, false),
            FeatureSpec(Prefs.VOICE_FORWARD, R.string.feature_voice_forward, MiuixIcons.Send, false),
            FeatureSpec(
                Prefs.REMOVE_OFFICIAL_ACCOUNT_ADS,
                R.string.feature_remove_official_account_ads,
                MiuixIcons.Notes,
                false,
            ),
            FeatureSpec(
                Prefs.REMOVE_ARTICLE_ADS,
                R.string.feature_remove_article_ads,
                MiuixIcons.Blocklist,
                false,
            ),
            FeatureSpec(
                Prefs.DISABLE_HOST_HOT_UPDATES,
                R.string.feature_disable_host_hot_updates,
                MiuixIcons.Blocklist,
                false,
            ),
        ),
    ),
)
