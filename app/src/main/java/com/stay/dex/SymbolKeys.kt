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

    val CORE = listOf(XML_PARSER, REVOKE_CTOR, REVOKE_END)

    val ALL = CORE + listOf(GET_STORAGE, SQLITE_WRAPPER, CHAT_BIND, CHAT_RECYCLED) +
        listOf(CONV_GET_VIEW_LEGACY, CONV_GET_VIEW_MVVM)
}
