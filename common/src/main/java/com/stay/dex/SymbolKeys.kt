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

    val CORE = listOf(XML_PARSER, REVOKE_CTOR, REVOKE_END)

    val ALL = CORE + listOf(GET_STORAGE, SQLITE_WRAPPER, CHAT_BIND, CHAT_RECYCLED) +
        listOf(CONV_GET_VIEW_LEGACY, CONV_GET_VIEW_MVVM) +
        listOf(PLUS_MENU_ADD, PLUS_MENU_CLICK, PLUS_MENU_ITEM_DATA, PLUS_MENU_ITEM_WRAPPER) +
        listOf(CONV_QUERY_PAGE, CONV_SUBMIT_UI_CHANGE, CONV_REFRESH_ALL)
}
