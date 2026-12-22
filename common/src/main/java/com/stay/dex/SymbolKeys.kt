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

    val CORE = listOf(XML_PARSER, REVOKE_CTOR, REVOKE_END)

    val ALL = CORE + listOf(GET_STORAGE, SQLITE_WRAPPER, CHAT_BIND, CHAT_RECYCLED) +
        listOf(CONV_GET_VIEW_LEGACY, CONV_GET_VIEW_MVVM) +
        listOf(PLUS_MENU_ADD, PLUS_MENU_CLICK, PLUS_MENU_ITEM_DATA, PLUS_MENU_ITEM_WRAPPER) +
        listOf(CONV_QUERY_PAGE, CONV_SUBMIT_UI_CHANGE, CONV_REFRESH_ALL) +
        listOf(FAKE_LOC_LISTENER, FAKE_LOC_LISTENER_WGS84, FAKE_LOC_DEFAULT_MANAGER, FAKE_LOC_APP_GRID_GET_VIEW) +
        listOf(ROUND_AVATAR_CONVERSATION, ROUND_AVATAR_CTOR, ROUND_AVATAR_UPDATE) +
        listOf(NET_SCENE_BASE, NET_DISPATCH, NET_CALLBACK, DISABLE_PAT)
}
