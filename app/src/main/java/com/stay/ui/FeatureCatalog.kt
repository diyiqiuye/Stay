package com.stay.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.stay.R
import com.stay.core.Prefs
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.HorizontalSplit
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Photos
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Stopwatch

internal data class FeatureCategory(
    val id: String,
    val titleRes: Int,
    val icon: ImageVector,
    val features: List<FeatureSpec>,
    val hasSecretFriendsEntry: Boolean = false,
)

internal const val CATEGORY_CHAT = "chat"
internal const val CATEGORY_CONTACTS = "contacts"
internal const val CATEGORY_RECALL = "recall"
internal const val CATEGORY_MOMENTS = "moments"
internal const val CATEGORY_BEAUTIFY = "beautify"
internal const val CATEGORY_OTHER = "other"

internal fun secretFriendsFeatures(): List<FeatureSpec> =
    featureGroups().firstOrNull { it.titleRes == R.string.section_secret_friends }?.features.orEmpty()

 
internal fun nestedFeatureSpecs(): List<FeatureSpec> = listOf(
    FeatureSpec(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, R.string.feature_conversation_add_to_folder, MiuixIcons.Send, true),
)

internal fun featureCategories(): List<FeatureCategory> {
    val groups = featureGroups().associateBy { it.titleRes }
    val contacts = groups[R.string.section_contacts]?.features.orEmpty()
    val moments = groups[R.string.section_moments]?.features.orEmpty()
    val other = groups[R.string.section_other]?.features.orEmpty() + listOf(
        FeatureSpec(Prefs.FAKE_LOCATION_ENABLED, R.string.feature_fake_location, MiuixIcons.Stopwatch, false),
        FeatureSpec(Prefs.DISABLE_SHARE_SCREENSHOT_TOAST, R.string.disable_share_screenshot_toast, MiuixIcons.Blocklist, false),
        FeatureSpec(Prefs.SKIP_REWARDED_ADS, R.string.feature_skip_rewarded_ads, MiuixIcons.Blocklist, false),
        FeatureSpec(Prefs.FAKE_SCAN_CAMERA, R.string.feature_fake_scan_camera, MiuixIcons.GridView, false),
    )
    val recall = listOf(
        FeatureSpec(Prefs.ENABLED, R.string.feature_recall_master, MiuixIcons.Messages, false),
        FeatureSpec(Prefs.NOTICE_ENABLED, R.string.feature_notice, MiuixIcons.Notes, false),
        FeatureSpec(Prefs.RECALL_OUTGOING, R.string.feature_outgoing, MiuixIcons.Send, false),
    )
    val beautify = listOf(
        FeatureSpec(Prefs.LIQUID_GLASS_ENABLED, R.string.feature_liquid_glass, MiuixIcons.HorizontalSplit, false),
        FeatureSpec(Prefs.CENTER_PROFILE_CARD_ENABLED, R.string.feature_center_profile_card, MiuixIcons.Contacts, false),
        FeatureSpec(Prefs.HIDE_ME_TAB_ENABLED, R.string.feature_hide_me_tab, MiuixIcons.Blocklist, false),
        FeatureSpec(Prefs.ROUND_AVATAR_ENABLED, R.string.feature_round_avatar, MiuixIcons.Contacts, false),
        FeatureSpec(Prefs.HOME_QUICK_PANEL_ENABLED, R.string.feature_home_quick_panel, MiuixIcons.GridView, false),
    )
    return listOf(
        FeatureCategory(CATEGORY_CHAT, R.string.section_chat, MiuixIcons.Messages, chatFeatures()),
        FeatureCategory(CATEGORY_CONTACTS, R.string.section_contacts, MiuixIcons.Contacts, contacts),
        FeatureCategory(CATEGORY_RECALL, R.string.section_anti_recall, MiuixIcons.Messages, recall),
        FeatureCategory(CATEGORY_MOMENTS, R.string.section_moments, MiuixIcons.Photos, moments),
        FeatureCategory(CATEGORY_BEAUTIFY, R.string.section_beautify, MiuixIcons.Photos, beautify),
        FeatureCategory(CATEGORY_OTHER, R.string.section_other, MiuixIcons.GridView, other, hasSecretFriendsEntry = true),
    )
}

internal fun allFeatureSpecs(): List<FeatureSpec> =
    (featureCategories().flatMap { it.features } + secretFriendsFeatures() + nestedFeatureSpecs())
        .distinctBy { it.key }

 
internal fun mainFeatureSpecs(): List<FeatureSpec> {
    val secretMaster = secretFriendsFeatures().firstOrNull { it.key == Prefs.HIDE_CONTACTS_ENABLED }
    return (featureCategories().flatMap { it.features } + listOfNotNull(secretMaster))
        .distinctBy { it.key }
}

internal fun featureDescriptionRes(spec: FeatureSpec): Int = when (spec.key) {
    Prefs.ENABLED -> R.string.desc_recall_master
    Prefs.MESSAGE_TIME_ENABLED -> R.string.desc_message_time
    Prefs.SWIPE_OPS_ENABLED -> R.string.desc_swipe_ops
    Prefs.EDIT_MESSAGE -> R.string.desc_edit_message
    Prefs.SEND_MEDIA_GROUP -> R.string.desc_send_media_group
    Prefs.FORWARD_MESSAGES_ENABLED -> R.string.desc_forward_messages
    Prefs.AUTO_SPEECH_TO_TEXT -> R.string.desc_auto_speech_to_text
    Prefs.DISABLE_TYPING_STATUS_UPLOADING -> R.string.desc_disable_typing_status
    Prefs.DISABLE_SHARE_SCREENSHOT_TOAST -> R.string.desc_disable_share_screenshot_toast
    Prefs.GAME_EMOJI_ENABLED -> R.string.desc_game_emoji
    Prefs.SKIP_REWARDED_ADS -> R.string.desc_skip_rewarded_ads
    Prefs.FAKE_SCAN_CAMERA -> R.string.desc_fake_scan_camera
    Prefs.REDIRECT_DOWNLOAD_PATH_ENABLED -> R.string.desc_redirect_download_path
    Prefs.MESSAGE_BLOCK_ENABLED -> R.string.desc_message_block
    Prefs.AUTO_RAW_IMAGE -> R.string.desc_auto_raw_image
    Prefs.AUTO_VIEW_ORIGINAL -> R.string.desc_auto_view_original
    Prefs.FORCE_NOTIFY_UNLIMITED -> R.string.desc_force_notify_unlimited
    Prefs.NOTIFICATION_REPLY_ENABLED -> R.string.desc_notification_reply
    Prefs.DISABLE_PAT -> R.string.desc_disable_pat
    Prefs.GROUPING_ENABLED -> R.string.desc_grouping
    Prefs.CONVERSATION_AGGREGATION_ENABLED -> R.string.desc_conversation_aggregation
    Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED -> R.string.desc_conversation_add_to_folder
    Prefs.WX_ID_IN_CONTACT_DETAILS_ENABLED -> R.string.desc_wx_id
    Prefs.FRIEND_ADDED_TIME_ENABLED -> R.string.desc_friend_added_time
    Prefs.CUSTOM_AVATAR_ENABLED -> R.string.desc_custom_avatar
    Prefs.MODIFY_FRIENDS_COUNT_ENABLED -> R.string.desc_modify_friends_count
    Prefs.NOTICE_ENABLED -> R.string.desc_notice
    Prefs.RECALL_OUTGOING -> R.string.desc_recall_outgoing
    Prefs.MOMENTS_ENABLED -> R.string.desc_moments
    Prefs.MOMENTS_ADS -> R.string.desc_moments_ads
    Prefs.MOMENTS_ORIGINAL -> R.string.desc_moments_original
    Prefs.MOMENTS_FAKE_LIKES -> R.string.desc_moments_fake_likes
    Prefs.MOMENTS_COMMENTS_ANTI -> R.string.desc_moments_comments
    Prefs.MOMENTS_FORWARD -> R.string.desc_moments_forward
    Prefs.MOMENTS_DETAILS -> R.string.desc_moments_details
    Prefs.LIQUID_GLASS_ENABLED -> R.string.desc_liquid_glass
    Prefs.CENTER_PROFILE_CARD_ENABLED -> R.string.desc_center_profile_card
    Prefs.HIDE_ME_TAB_ENABLED -> R.string.desc_hide_me_tab
    Prefs.ROUND_AVATAR_ENABLED -> R.string.desc_round_avatar
    Prefs.HOME_QUICK_PANEL_ENABLED -> R.string.desc_home_quick_panel
    Prefs.FAKE_LOCATION_ENABLED -> R.string.desc_fake_location
    Prefs.BIZ_MESSAGE_LIST -> R.string.desc_biz_message_list
    Prefs.VOICE_FORWARD -> R.string.desc_voice_forward
    Prefs.REMOVE_OFFICIAL_ACCOUNT_ADS -> R.string.desc_remove_official_account_ads
    Prefs.REMOVE_ARTICLE_ADS -> R.string.desc_remove_article_ads
    Prefs.DISABLE_HOST_HOT_UPDATES -> R.string.desc_disable_host_hot_updates
    Prefs.HIDE_CONTACTS_ENABLED -> R.string.desc_hide_contacts_master
    Prefs.HIDE_CONTACTS_MANAGE -> R.string.desc_hide_contacts_manage
    Prefs.HIDE_CONTACTS_SURFACE_CONVERSATIONS -> R.string.hide_contacts_surface_conversations_summary
    Prefs.HIDE_CONTACTS_SURFACE_CONTACTS -> R.string.hide_contacts_surface_contacts_summary
    Prefs.HIDE_CONTACTS_SURFACE_GROUP_MEMBERS -> R.string.hide_contacts_surface_group_members_summary
    Prefs.HIDE_CONTACTS_SURFACE_FAVORITES -> R.string.hide_contacts_surface_favorites_summary
    Prefs.HIDE_CONTACTS_SURFACE_SEARCH -> R.string.hide_contacts_surface_search_summary
    Prefs.HIDE_CONTACTS_SURFACE_MOMENTS -> R.string.hide_contacts_surface_moments_summary
    Prefs.HIDE_CONTACTS_SURFACE_MOMENTS_INLINE -> R.string.hide_contacts_surface_moments_inline_summary
    Prefs.HIDE_CONTACTS_SURFACE_NEW_FRIENDS -> R.string.hide_contacts_surface_new_friends_summary
    Prefs.HIDE_CONTACTS_SURFACE_UNREAD -> R.string.hide_contacts_surface_unread_summary
    Prefs.HIDE_CONTACTS_SURFACE_BLOCK_CHAT -> R.string.hide_contacts_surface_block_chat_summary
    Prefs.HIDE_CONTACTS_SURFACE_BLOCK_PROFILE -> R.string.hide_contacts_surface_block_profile_summary
    Prefs.HIDE_CONTACTS_TRIPLE_CLICK_TITLE -> R.string.hide_contacts_triple_click_summary
    else -> R.string.feature_hide_contacts_summary
}

internal fun featureNeedsConfig(key: String): Boolean = when (key) {
    Prefs.MESSAGE_TIME_ENABLED,
    Prefs.SWIPE_OPS_ENABLED,
    Prefs.REDIRECT_DOWNLOAD_PATH_ENABLED,
    Prefs.MESSAGE_BLOCK_ENABLED,
    Prefs.GROUPING_ENABLED,
    Prefs.CONVERSATION_AGGREGATION_ENABLED,
    Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED,
    Prefs.MODIFY_FRIENDS_COUNT_ENABLED,
    Prefs.CUSTOM_AVATAR_ENABLED,
    Prefs.NOTICE_ENABLED,
    Prefs.LIQUID_GLASS_ENABLED,
    Prefs.CENTER_PROFILE_CARD_ENABLED,
    Prefs.HIDE_ME_TAB_ENABLED,
    Prefs.ROUND_AVATAR_ENABLED,
    Prefs.HOME_QUICK_PANEL_ENABLED,
    Prefs.NOTIFICATION_REPLY_ENABLED,
    Prefs.FAKE_LOCATION_ENABLED,
    Prefs.MOMENTS_DETAILS,
    Prefs.BIZ_MESSAGE_LIST,
    Prefs.HIDE_CONTACTS_ENABLED,
    Prefs.HIDE_CONTACTS_MANAGE -> true
    else -> false
}

internal fun featureConfigLabelRes(key: String): Int? = when (key) {
    Prefs.MESSAGE_TIME_ENABLED -> R.string.message_time_title
    Prefs.SWIPE_OPS_ENABLED -> R.string.feature_swipe_ops
    Prefs.REDIRECT_DOWNLOAD_PATH_ENABLED -> R.string.feature_redirect_download_path
    Prefs.MESSAGE_BLOCK_ENABLED -> R.string.feature_message_block
    Prefs.GROUPING_ENABLED -> R.string.feature_grouping
    Prefs.CONVERSATION_AGGREGATION_ENABLED -> R.string.feature_conversation_aggregation
    Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED -> R.string.feature_conversation_add_to_folder
    Prefs.MODIFY_FRIENDS_COUNT_ENABLED -> R.string.feature_modify_friends_count
    Prefs.CUSTOM_AVATAR_ENABLED -> R.string.feature_custom_avatar
    Prefs.NOTICE_ENABLED -> R.string.feature_notice
    Prefs.LIQUID_GLASS_ENABLED -> R.string.feature_liquid_glass
    Prefs.CENTER_PROFILE_CARD_ENABLED -> R.string.feature_center_profile_card
    Prefs.HIDE_ME_TAB_ENABLED -> R.string.feature_hide_me_tab
    Prefs.ROUND_AVATAR_ENABLED -> R.string.feature_round_avatar
    Prefs.HOME_QUICK_PANEL_ENABLED -> R.string.feature_home_quick_panel
    Prefs.NOTIFICATION_REPLY_ENABLED -> R.string.feature_notification_reply
    Prefs.FAKE_LOCATION_ENABLED -> R.string.feature_fake_location
    Prefs.MOMENTS_DETAILS -> R.string.feature_moments_details
    Prefs.BIZ_MESSAGE_LIST -> R.string.feature_biz_message_list
    Prefs.HIDE_CONTACTS_ENABLED, Prefs.HIDE_CONTACTS_MANAGE -> R.string.feature_hide_contacts
    else -> null
}

internal fun searchFeatureSpecs(query: String, context: android.content.Context): List<Pair<FeatureSpec, FeatureCategory>> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    val result = ArrayList<Pair<FeatureSpec, FeatureCategory>>()
    featureCategories().forEach { category ->
        category.features.forEach { spec ->
            val title = context.getString(spec.titleRes)
            val desc = context.getString(featureDescriptionRes(spec))
            if (title.contains(q, ignoreCase = true) || desc.contains(q, ignoreCase = true)) {
                result += spec to category
            }
        }
        if (category.hasSecretFriendsEntry) {
            val secretTitle = context.getString(R.string.feature_hide_contacts)
            val secretDesc = context.getString(R.string.feature_hide_contacts_entry_summary)
            if (secretTitle.contains(q, ignoreCase = true) || secretDesc.contains(q, ignoreCase = true)) {
                secretFriendsFeatures().forEach { spec ->
                    if (spec.key != Prefs.HIDE_CONTACTS_ENABLED) result += spec to category
                }
            }
        }
    }
    nestedFeatureSpecs().forEach { spec ->
        val title = context.getString(spec.titleRes)
        val desc = context.getString(featureDescriptionRes(spec))
        if (title.contains(q, ignoreCase = true) || desc.contains(q, ignoreCase = true)) {
            if (result.none { it.first.key == spec.key }) {
                result += spec to (featureCategories().firstOrNull { it.id == CATEGORY_CONTACTS }
                    ?: featureCategories().last())
            }
        }
    }
    secretFriendsFeatures().forEach { spec ->
        val title = context.getString(spec.titleRes)
        val desc = context.getString(featureDescriptionRes(spec))
        if (title.contains(q, ignoreCase = true) || desc.contains(q, ignoreCase = true)) {
            if (result.none { it.first.key == spec.key }) {
                result += spec to (featureCategories().firstOrNull { it.id == CATEGORY_OTHER }
                    ?: featureCategories().last())
            }
        }
    }
    return result.distinctBy { it.first.key }
}
