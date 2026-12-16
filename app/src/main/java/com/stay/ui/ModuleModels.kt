package com.stay.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.stay.R
import com.stay.core.Prefs
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.HorizontalSplit
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Photos
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.icon.extended.Sort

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

internal fun primaryFeatures(): List<FeatureSpec> = listOf(
    FeatureSpec(Prefs.ENABLED, R.string.feature_recall_master, MiuixIcons.Messages, false),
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
        ),
    ),
    FeatureGroup(
        R.string.section_grouping,
        MiuixIcons.Sort,
        listOf(
            FeatureSpec(Prefs.GROUPING_ENABLED, R.string.feature_grouping, MiuixIcons.Sort, false),
            FeatureSpec(Prefs.GROUP_SHOW_UNREAD, R.string.feature_group_unread, MiuixIcons.GridView, false),
            FeatureSpec(
                Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD,
                R.string.feature_group_official,
                MiuixIcons.Community,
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
        ),
    ),
)
