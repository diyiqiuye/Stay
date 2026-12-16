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

    fun coreReady(): Boolean = xmlParserClass != null && revokeSceneCtor != null && revokeSceneEnd != null

    fun noticeReady(): Boolean = chatItemBind != null

    fun groupingReady(): Boolean = convGetViewLegacy != null || convGetViewMvvm != null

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
    }
}
