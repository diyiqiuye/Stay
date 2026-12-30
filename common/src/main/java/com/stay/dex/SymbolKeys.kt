package com.stay.dex

object SymbolKeys {

    const val XML_PARSER = "c_xmlParser"

    const val REVOKE_CTOR = "d_revokeCtor"

    const val REVOKE_END = "d_revokeSceneEnd"

    const val GET_STORAGE = "d_getStorage"

    const val SQLITE_WRAPPER = "c_sqliteWrapper"

    const val CHAT_BIND = "d_chatItemBind"

    const val CHAT_RECYCLED = "d_chatItemRecycled"

    const val CONV_GET_VIEW_LEGACY = "d_convGetViewLegacy"

    const val CONV_GET_VIEW_MVVM = "d_convGetViewMvvm"

    const val PLUS_MENU_ADD = "d_plusMenuAdd"

    const val PLUS_MENU_CLICK = "d_plusMenuClick"

    const val PLUS_MENU_ITEM_DATA = "c_plusMenuItemData"

    const val PLUS_MENU_ITEM_WRAPPER = "c_plusMenuItemWrapper"

    const val CONV_QUERY_PAGE = "d_convQueryPage"

    const val CONV_SUBMIT_UI_CHANGE = "d_convSubmitUiChange"

    const val CONV_REFRESH_ALL = "d_convRefreshAll"

    const val FAKE_LOC_LISTENER = "d_fakeLocListener"

    const val FAKE_LOC_LISTENER_WGS84 = "d_fakeLocListenerWgs84"

    const val FAKE_LOC_DEFAULT_MANAGER = "d_fakeLocDefaultManager"

    const val FAKE_LOC_APP_GRID_GET_VIEW = "d_fakeLocAppGridGetView"

    const val ROUND_AVATAR_CONVERSATION = "d_roundAvatarConversation"

    const val ROUND_AVATAR_CTOR = "d_roundAvatarCtor"

    const val ROUND_AVATAR_UPDATE = "d_roundAvatarUpdate"

    const val NET_SCENE_BASE = "c_netSceneBase"

    const val NET_DISPATCH = "d_netDispatch"

    const val NET_CALLBACK = "c_netCallback"

    const val DISABLE_PAT = "d_disablePat"

    const val CONV_STORAGE = "c_convStorage"

    const val CONV_UPDATE_UNREAD = "d_convUpdateUnread"

    const val CONV_QUERY_BY_PARENT = "d_convQueryByParent"

    const val CONV_STORAGE_GETTER = "d_convStorageGetter"

    const val SERVICE_GET = "d_serviceGet"

    const val POPUP_MENU_SHOW = "d_popupMenuShow"

    const val SELECT_CONV_CLICK_USER = "d_selectConvClickUser"

    const val MVVM_MAIN_CLICK = "d_mvvmMainClick"

    const val MVVM_SEARCH_CLICK = "d_mvvmSearchClick"

    const val CONV_LONG_CLICK_MENU = "d_convLongClickMenu"

    const val CONV_LONG_CLICK_SELECT = "d_convLongClickSelect"

    const val SWIPE_CONTAINER_INTERCEPT = "d_swipeContainerIntercept"

    const val CHAT_FOOTER_HIDE = "d_chatFooterHide"

    const val SEND_MSG_CTOR = "d_sendMsgCtor"

    const val SEND_MSG_PARAM = "c_sendMsgParam"

    const val SEND_MSG_FACTORY = "d_sendMsgFactory"

    const val NET_QUEUE_GETTER = "d_netQueueGetter"

    const val NET_QUEUE_ENQUEUE = "d_netQueueEnqueue"

    const val MSG_STORAGE_SERVICE = "c_msgStorageService"

    const val MSG_STORAGE_GETTER = "d_msgStorageGetter"

    const val MSG_GET_BY_TALKER_SVRID = "d_msgGetByTalkerSvrId"

    const val IMG_STORAGE_GETTER = "d_imgStorageGetter"

    const val IMG_MD5 = "d_imgMd5"

    const val IMG_SEND = "d_imgSend"

    const val EMOJI_SERVICE = "c_emojiService"

    const val EMOJI_MGR_GETTER = "d_emojiMgrGetter"

    const val EMOJI_STORAGE_MGR_GETTER = "d_emojiStorageMgrGetter"

    const val EMOJI_STORAGE_GETTER = "d_emojiStorageGetter"

    const val EMOJI_INFO_BY_MD5 = "d_emojiInfoByMd5"

    const val EMOJI_SEND = "d_emojiSend"

    const val EMOJI_DECODE_AS_GIF = "d_emojiDecodeAsGif"

    const val EMOJI_FAV_UPDATE = "d_emojiFavUpdate"

    const val EMOJI_FAV_MAX_INDEX = "d_emojiFavMaxIndex"

    const val EMOJI_FAV_REORDER = "d_emojiFavReorder"

    const val AUTO_VIEW_IMAGE_ACTION = "d_autoViewImageAction"

    const val AUTO_VIEW_VIDEO_ACTION = "d_autoViewVideoAction"

    const val AUTO_VIEW_VIDEO_BOTTOM_UPDATE = "d_autoViewVideoBottomUpdate"

    const val AUTO_VIEW_LIVE_BIND = "d_autoViewLiveBind"

    const val WALLET_CACHE_READ = "d_walletCacheRead"

    const val SEC_MSG_INSERT = "d_secMsgInsert"
    const val SEC_MSG_MERGE = "d_secMsgMerge"
    const val SEC_MSG_RAW_SFN = "d_secMsgRawSfn"
    const val SEC_MSG_FULL_CHECK = "d_secMsgFullCheck"
    const val SEC_MSG_SEND_CLICK = "d_secMsgSendClick"
    const val SEC_MSG_FOOTER_INIT = "d_secMsgFooterInit"

    const val TYPING_SEND_DO_SCENE = "d_typingSendDoScene"
    const val TRANSFORM_COMPONENT = "c_transformComponent"
    const val CHATTING_CONTEXT = "c_chattingContext"
    const val API_MANAGER_GET_API = "d_apiManagerGetApi"
    const val MSG_INFO_CLASS = "c_msgInfo"
    const val MSG_INFO_IS_TRANSFORMED = "d_msgInfoIsTransformed"
    const val VOICE_LOGIC_CLASS = "c_voiceLogic"
    const val VOICE_MARK_PLAYED = "d_voiceMarkPlayed"
    const val REDIRECT_DOWNLOAD_FILE = "d_redirectDownloadFile"
    const val REDIRECT_INIT_ATTACH = "d_redirectInitAttach"
    const val REDIRECT_INSERT_ATTACH = "d_redirectInsertAttach"
    const val REDIRECT_MOVE_FILE = "d_redirectMoveFile"
    const val REDIRECT_COPY_FILE = "d_redirectCopyFile"
    const val REDIRECT_ATTACH_INFO = "d_redirectAttachInfo"

    const val SCREENSHOT_BOTTOM_SHEET = "d_screenshotBottomSheet"

    const val SCREENSHOT_ACTION_OVERLAY = "d_screenshotActionOverlay"

    val CORE = listOf(XML_PARSER, REVOKE_CTOR, REVOKE_END)

    val ALL = CORE + listOf(GET_STORAGE, SQLITE_WRAPPER, CHAT_BIND, CHAT_RECYCLED) +
        listOf(CONV_GET_VIEW_LEGACY, CONV_GET_VIEW_MVVM) +
        listOf(PLUS_MENU_ADD, PLUS_MENU_CLICK, PLUS_MENU_ITEM_DATA, PLUS_MENU_ITEM_WRAPPER) +
        listOf(CONV_QUERY_PAGE, CONV_SUBMIT_UI_CHANGE, CONV_REFRESH_ALL) +
        listOf(FAKE_LOC_LISTENER, FAKE_LOC_LISTENER_WGS84, FAKE_LOC_DEFAULT_MANAGER, FAKE_LOC_APP_GRID_GET_VIEW) +
        listOf(ROUND_AVATAR_CONVERSATION, ROUND_AVATAR_CTOR, ROUND_AVATAR_UPDATE) +
        listOf(NET_SCENE_BASE, NET_DISPATCH, NET_CALLBACK, DISABLE_PAT) +
        listOf(
            CONV_STORAGE, CONV_UPDATE_UNREAD, CONV_QUERY_BY_PARENT, CONV_STORAGE_GETTER,
            SERVICE_GET, POPUP_MENU_SHOW, SELECT_CONV_CLICK_USER, MVVM_MAIN_CLICK,
            MVVM_SEARCH_CLICK, CONV_LONG_CLICK_MENU, CONV_LONG_CLICK_SELECT,
        ) +
        listOf(
            SWIPE_CONTAINER_INTERCEPT, CHAT_FOOTER_HIDE, SEND_MSG_CTOR,
            SEND_MSG_PARAM, SEND_MSG_FACTORY,
            NET_QUEUE_GETTER, NET_QUEUE_ENQUEUE,
            MSG_STORAGE_SERVICE, MSG_STORAGE_GETTER, MSG_GET_BY_TALKER_SVRID,
            IMG_STORAGE_GETTER, IMG_MD5, IMG_SEND,
            EMOJI_SERVICE, EMOJI_MGR_GETTER, EMOJI_STORAGE_MGR_GETTER,
            EMOJI_STORAGE_GETTER, EMOJI_INFO_BY_MD5, EMOJI_SEND, EMOJI_DECODE_AS_GIF,
            EMOJI_FAV_UPDATE, EMOJI_FAV_MAX_INDEX, EMOJI_FAV_REORDER,
            AUTO_VIEW_IMAGE_ACTION, AUTO_VIEW_VIDEO_ACTION,
            AUTO_VIEW_VIDEO_BOTTOM_UPDATE, AUTO_VIEW_LIVE_BIND,
            WALLET_CACHE_READ,
            TYPING_SEND_DO_SCENE, TRANSFORM_COMPONENT, CHATTING_CONTEXT, API_MANAGER_GET_API,
            MSG_INFO_CLASS, MSG_INFO_IS_TRANSFORMED, VOICE_LOGIC_CLASS, VOICE_MARK_PLAYED,
            REDIRECT_DOWNLOAD_FILE, REDIRECT_INIT_ATTACH, REDIRECT_INSERT_ATTACH,
            REDIRECT_MOVE_FILE, REDIRECT_COPY_FILE, REDIRECT_ATTACH_INFO,
            SCREENSHOT_BOTTOM_SHEET, SCREENSHOT_ACTION_OVERLAY,
        )
}
