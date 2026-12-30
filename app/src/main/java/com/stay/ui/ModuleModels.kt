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

internal val MOMENTS_DETAILS_PLACEHOLDERS = listOf(
    R.string.moments_details_placeholder_time to "\$时间",
    R.string.moments_details_placeholder_original to "\$原始时间",
    R.string.moments_details_placeholder_type to "\$类型",
    R.string.moments_details_placeholder_sns_id to "\$动态ID",
    R.string.moments_details_placeholder_user_name to "\$名称",
)

internal val MOMENTS_DETAILS_COLOR_FIELDS = listOf(
    "time" to R.string.moments_details_placeholder_time,
    "original" to R.string.moments_details_placeholder_original,
    "type" to R.string.moments_details_placeholder_type,
    "snsid" to R.string.moments_details_placeholder_sns_id,
    "username" to R.string.moments_details_placeholder_user_name,
)

internal fun primaryFeatures(): List<FeatureSpec> = listOf(
    FeatureSpec(Prefs.ENABLED, R.string.feature_recall_master, MiuixIcons.Messages, false),
)

internal fun chatFeatures(): List<FeatureSpec> = listOf(
    FeatureSpec(Prefs.MESSAGE_TIME_ENABLED, R.string.feature_message_time, MiuixIcons.Stopwatch, false),
    FeatureSpec(Prefs.SWIPE_OPS_ENABLED, R.string.feature_swipe_ops, MiuixIcons.Send, false),
    FeatureSpec(Prefs.EDIT_MESSAGE, R.string.feature_edit_message, MiuixIcons.Notes, false),
    FeatureSpec(Prefs.SEND_MEDIA_GROUP, R.string.feature_send_media_group, MiuixIcons.Photos, true),
    FeatureSpec(Prefs.FORWARD_MESSAGES_ENABLED, R.string.feature_forward_messages, MiuixIcons.Send, false),
    FeatureSpec(Prefs.AUTO_SPEECH_TO_TEXT, R.string.feature_auto_speech_to_text, MiuixIcons.Notes, false),
    FeatureSpec(Prefs.DISABLE_TYPING_STATUS_UPLOADING, R.string.feature_disable_typing_status_uploading, MiuixIcons.Blocklist, false),
    FeatureSpec(Prefs.REDIRECT_DOWNLOAD_PATH_ENABLED, R.string.feature_redirect_download_path, MiuixIcons.Notes, false),
    FeatureSpec(Prefs.MESSAGE_BLOCK_ENABLED, R.string.feature_message_block, MiuixIcons.Blocklist, false),
    FeatureSpec(Prefs.AUTO_RAW_IMAGE, R.string.feature_auto_raw_image, MiuixIcons.Photos, false),
    FeatureSpec(Prefs.AUTO_VIEW_ORIGINAL, R.string.feature_auto_view_original, MiuixIcons.Photos, false),
    FeatureSpec(Prefs.FORCE_NOTIFY_UNLIMITED, R.string.feature_force_notify_unlimited, MiuixIcons.Notes, false),
    FeatureSpec(Prefs.NOTIFICATION_REPLY_ENABLED, R.string.feature_notification_reply, MiuixIcons.Send, false),
    FeatureSpec(Prefs.DISABLE_PAT, R.string.feature_disable_pat, MiuixIcons.Blocklist, false),
    FeatureSpec(Prefs.GAME_EMOJI_ENABLED, R.string.feature_game_emoji, MiuixIcons.GridView, false),
)

internal fun featureGroups(): List<FeatureGroup> = listOf(
    FeatureGroup(
        R.string.section_contacts,
        MiuixIcons.Contacts,
        listOf(
            FeatureSpec(Prefs.GROUPING_ENABLED, R.string.feature_grouping, MiuixIcons.Sort, false),
            FeatureSpec(
                Prefs.CONVERSATION_AGGREGATION_ENABLED,
                R.string.feature_conversation_aggregation,
                MiuixIcons.Notes,
                false,
            ),
            FeatureSpec(Prefs.WX_ID_IN_CONTACT_DETAILS_ENABLED, R.string.feature_wx_id, MiuixIcons.Contacts, false),
            FeatureSpec(Prefs.FRIEND_ADDED_TIME_ENABLED, R.string.feature_friend_added_time, MiuixIcons.Stopwatch, false),
            FeatureSpec(Prefs.CUSTOM_AVATAR_ENABLED, R.string.feature_custom_avatar, MiuixIcons.Contacts, false),
            FeatureSpec(Prefs.MODIFY_FRIENDS_COUNT_ENABLED, R.string.feature_modify_friends_count, MiuixIcons.Notes, false),
        ),
    ),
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
            FeatureSpec(Prefs.MOMENTS_FORWARD, R.string.feature_moments_forward, MiuixIcons.Send, false),
            FeatureSpec(Prefs.MOMENTS_DETAILS, R.string.feature_moments_details, MiuixIcons.Notes, false),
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
        R.string.section_secret_friends,
        MiuixIcons.Blocklist,
        listOf(
            FeatureSpec(Prefs.HIDE_CONTACTS_ENABLED, R.string.feature_hide_contacts, MiuixIcons.Blocklist, false),
            FeatureSpec(Prefs.HIDE_CONTACTS_MANAGE, R.string.hide_contacts_manage, MiuixIcons.Contacts, false),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_CONVERSATIONS, R.string.hide_contacts_surface_conversations, MiuixIcons.Notes, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_CONTACTS, R.string.hide_contacts_surface_contacts, MiuixIcons.Contacts, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_GROUP_MEMBERS, R.string.hide_contacts_surface_group_members, MiuixIcons.Contacts, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_FAVORITES, R.string.hide_contacts_surface_favorites, MiuixIcons.Photos, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_SEARCH, R.string.hide_contacts_surface_search, MiuixIcons.Notes, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_MOMENTS, R.string.hide_contacts_surface_moments, MiuixIcons.Photos, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_MOMENTS_INLINE, R.string.hide_contacts_surface_moments_inline, MiuixIcons.Photos, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_NEW_FRIENDS, R.string.hide_contacts_surface_new_friends, MiuixIcons.Contacts, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_UNREAD, R.string.hide_contacts_surface_unread, MiuixIcons.Notes, true),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_BLOCK_CHAT, R.string.hide_contacts_surface_block_chat, MiuixIcons.Blocklist, false),
            FeatureSpec(Prefs.HIDE_CONTACTS_SURFACE_BLOCK_PROFILE, R.string.hide_contacts_surface_block_profile, MiuixIcons.Blocklist, false),
            FeatureSpec(Prefs.HIDE_CONTACTS_TRIPLE_CLICK_TITLE, R.string.hide_contacts_triple_click_title, MiuixIcons.Contacts, false),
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
