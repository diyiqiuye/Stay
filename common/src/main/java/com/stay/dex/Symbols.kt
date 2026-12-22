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

    fun coreReady(): Boolean = xmlParserClass != null && revokeSceneCtor != null && revokeSceneEnd != null

    fun noticeReady(): Boolean = chatItemBind != null

    fun groupingReady(): Boolean = convGetViewLegacy != null || convGetViewMvvm != null

    fun plusMenuReady(): Boolean = plusMenuAdd != null && plusMenuClick != null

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
