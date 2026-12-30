package com.stay.dex

import java.lang.reflect.Constructor
import java.lang.reflect.Method

object Symbols {

    var xmlParserClass: Class<*>? = null
    var revokeSceneCtor: Constructor<*>? = null
    var revokeSceneEnd: Method? = null

    var getStorage: Method? = null
    var sqliteWrapperClass: Class<*>? = null

    var chatItemBind: Method? = null
    var chatItemRecycled: Method? = null

    var convGetViewLegacy: Method? = null
    var convGetViewMvvm: Method? = null

    var plusMenuAdd: Method? = null
    var plusMenuClick: Method? = null
    var plusMenuItemDataClass: Class<*>? = null
    var plusMenuItemWrapperClass: Class<*>? = null

    var convQueryPage: Method? = null
    var convSubmitUiChange: Method? = null
    var convRefreshAll: Method? = null

    var fakeLocationListener: Method? = null
    var fakeLocationListenerWgs84: Method? = null
    var fakeLocationDefaultManager: Method? = null
    var fakeLocationAppGridGetView: Method? = null

    var roundAvatarConversation: Method? = null
    var roundAvatarCtor: Constructor<*>? = null
    var roundAvatarUpdate: Method? = null

    var netSceneBaseClass: Class<*>? = null
    var netDispatch: Method? = null
    var netCallbackClass: Class<*>? = null
    var disablePatMethod: Method? = null

    var convStorageClass: Class<*>? = null

    var convUpdateUnread: Method? = null

    var convQueryByParent: Method? = null

    var convStorageGetter: Method? = null

    var serviceGet: Method? = null

    var popupMenuShow: Method? = null

    var selectConvClickUser: Method? = null

    var mvvmMainClick: Method? = null

    var mvvmSearchClick: Method? = null

    var convLongClickMenu: Method? = null

    var convLongClickSelect: Method? = null

    var swipeContainerIntercept: Method? = null
    var chatFooterHide: Method? = null
    var sendMsgCtor: Constructor<*>? = null
    var sendMsgParamClass: Class<*>? = null
    var sendMsgParamFactory: Method? = null
    var netQueueGetter: Method? = null
    var netQueueEnqueue: Method? = null
    var msgStorageServiceClass: Class<*>? = null
    var msgStorageGetter: Method? = null
    var msgGetByTalkerSvrId: Method? = null
    var imgStorageGetter: Method? = null
    var imgMd5: Method? = null
    var imgSend: Method? = null
    var emojiServiceClass: Class<*>? = null
    var emojiMgrGetter: Method? = null
    var emojiStorageMgrGetter: Method? = null
    var emojiStorageGetter: Method? = null
    var emojiInfoByMd5: Method? = null
    var emojiSend: Method? = null
    var emojiDecodeAsGif: Method? = null
    var emojiFavUpdate: Method? = null
    var emojiFavMaxIndex: Method? = null
    var emojiFavReorder: Method? = null
    var autoViewImageAction: Method? = null
    var autoViewVideoAction: Method? = null
    var autoViewVideoBottomUpdate: Method? = null
    var autoViewLiveBind: Method? = null
    var walletCacheRead: Method? = null
    var secMsgInsert: Method? = null
    var secMsgMerge: Method? = null
    var secMsgRawSfn: Method? = null
    var secMsgFullCheck: Method? = null
    var secMsgSendClick: Method? = null
    var secMsgFooterInit: Method? = null
    var typingSendDoScene: Method? = null
    var transformComponentClass: Class<*>? = null
    var chattingContextClass: Class<*>? = null
    var apiManagerGetApi: Method? = null
    var msgInfoClass: Class<*>? = null
    var msgInfoIsTransformed: Method? = null
    var voiceLogicClass: Class<*>? = null
    var voiceMarkPlayed: Method? = null
    var redirectDownloadFile: Method? = null
    var redirectInitAttach: Method? = null
    var redirectInsertAttach: Method? = null
    var redirectMoveFile: Method? = null
    var redirectCopyFile: Method? = null
    var redirectAttachInfo: Method? = null
    var screenshotBottomSheet: Method? = null
    var screenshotActionOverlay: Method? = null

    fun aggregationReady(): Boolean =
        convStorageClass != null && convUpdateUnread != null && convQueryByParent != null &&
            convStorageGetter != null && serviceGet != null

    fun coreReady(): Boolean = xmlParserClass != null && revokeSceneCtor != null && revokeSceneEnd != null

    fun noticeReady(): Boolean = chatItemBind != null

    fun groupingReady(): Boolean = convGetViewLegacy != null || convGetViewMvvm != null

    fun plusMenuReady(): Boolean = plusMenuAdd != null && plusMenuClick != null

    fun swipeSendReady(): Boolean =
        swipeContainerIntercept != null && chatFooterHide != null && sendMsgCtor != null &&
            netQueueGetter != null && netQueueEnqueue != null

    fun convRecyclerReady(): Boolean =
        convQueryPage != null && convSubmitUiChange != null && convRefreshAll != null

    fun summary(): String = buildString {
        append("xmlParser=").append(xmlParserClass?.simpleName ?: "✗")
        append(", revokeCtor=").append(if (revokeSceneCtor != null) "✓" else "✗")
        append(", revokeEnd=").append(if (revokeSceneEnd != null) "✓" else "✗")
        append(", db=").append(if (getStorage != null) "✓" else "✗")
        append(", chatItem=").append(if (chatItemBind != null) "✓" else "✗")
        append(", convView=").append(
            when {
                convGetViewLegacy != null && convGetViewMvvm != null -> "both"
                convGetViewLegacy != null -> "legacy"
                convGetViewMvvm != null -> "mvvm"
                else -> "✗"
            }
        )
        append(", plusMenu=").append(if (plusMenuReady()) "✓" else "✗")
        append(", convRecycler=").append(if (convRecyclerReady()) "✓" else "✗")
    }
}
