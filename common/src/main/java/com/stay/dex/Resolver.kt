package com.stay.dex

import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Modifier

object Resolver {

    fun resolve(cl: ClassLoader) {
        val host = Core.readHostVersion()
        val tag = "$host|${SymbolKeys.ALL.hashCode()}"

        if (Prefs.getString(Prefs.DEX_CACHE_TAG) == tag) {
            val cached = readCached()
            if (load(cl, cached) && validate()) {
                return
            }
            Log2.w("符号缓存校验未通过，重新解析")
        }

        var found = scan(cl, SymbolKeys.ALL.toSet())
        load(cl, found)

        if (found.isNotEmpty()) {
            val stale = SymbolKeys.ALL.filter { it !in found && Prefs.getString(it) != null }
            stale.forEach { Prefs.putString(it, null) }
            found.forEach { (k, v) -> Prefs.putString(k, v) }
            if (SymbolKeys.CORE.all { found.containsKey(it) } && validate()) {
                Prefs.putString(Prefs.DEX_CACHE_TAG, tag)
            }
        }

        if (validate()) {
        } else {
            Log2.e("核心符号校验未通过：${Symbols.summary()}")
        }
    }

    private fun readCached(): Map<String, String> =
        SymbolKeys.ALL.mapNotNull { k ->
            Prefs.getString(k)?.takeIf { it.isNotEmpty() }?.let { k to it }
        }.toMap()

    private fun loaded(key: String): Boolean = when (key) {
        SymbolKeys.XML_PARSER -> Symbols.xmlParserClass != null
        SymbolKeys.REVOKE_CTOR -> Symbols.revokeSceneCtor != null
        SymbolKeys.REVOKE_END -> Symbols.revokeSceneEnd != null
        SymbolKeys.GET_STORAGE -> Symbols.getStorage != null
        SymbolKeys.SQLITE_WRAPPER -> Symbols.sqliteWrapperClass != null
        SymbolKeys.CHAT_BIND -> Symbols.chatItemBind != null
        SymbolKeys.CHAT_RECYCLED -> Symbols.chatItemRecycled != null
        SymbolKeys.CONV_GET_VIEW_LEGACY -> Symbols.convGetViewLegacy != null
        SymbolKeys.CONV_GET_VIEW_MVVM -> Symbols.convGetViewMvvm != null
        SymbolKeys.PLUS_MENU_ADD -> Symbols.plusMenuAdd != null
        SymbolKeys.PLUS_MENU_CLICK -> Symbols.plusMenuClick != null
        SymbolKeys.PLUS_MENU_ITEM_DATA -> Symbols.plusMenuItemDataClass != null
        SymbolKeys.PLUS_MENU_ITEM_WRAPPER -> Symbols.plusMenuItemWrapperClass != null
        SymbolKeys.CONV_QUERY_PAGE -> Symbols.convQueryPage != null
        SymbolKeys.CONV_SUBMIT_UI_CHANGE -> Symbols.convSubmitUiChange != null
        SymbolKeys.CONV_REFRESH_ALL -> Symbols.convRefreshAll != null
        SymbolKeys.FAKE_LOC_LISTENER -> Symbols.fakeLocationListener != null
        SymbolKeys.FAKE_LOC_LISTENER_WGS84 -> Symbols.fakeLocationListenerWgs84 != null
        SymbolKeys.FAKE_LOC_DEFAULT_MANAGER -> Symbols.fakeLocationDefaultManager != null
        SymbolKeys.FAKE_LOC_APP_GRID_GET_VIEW -> Symbols.fakeLocationAppGridGetView != null
        SymbolKeys.ROUND_AVATAR_CONVERSATION -> Symbols.roundAvatarConversation != null
        SymbolKeys.ROUND_AVATAR_CTOR -> Symbols.roundAvatarCtor != null
        SymbolKeys.ROUND_AVATAR_UPDATE -> Symbols.roundAvatarUpdate != null
        SymbolKeys.NET_SCENE_BASE -> Symbols.netSceneBaseClass != null
        SymbolKeys.NET_DISPATCH -> Symbols.netDispatch != null
        SymbolKeys.NET_CALLBACK -> Symbols.netCallbackClass != null
        SymbolKeys.DISABLE_PAT -> Symbols.disablePatMethod != null
        SymbolKeys.CONV_STORAGE -> Symbols.convStorageClass != null
        SymbolKeys.CONV_UPDATE_UNREAD -> Symbols.convUpdateUnread != null
        SymbolKeys.CONV_QUERY_BY_PARENT -> Symbols.convQueryByParent != null
        SymbolKeys.CONV_STORAGE_GETTER -> Symbols.convStorageGetter != null
        SymbolKeys.SERVICE_GET -> Symbols.serviceGet != null
        SymbolKeys.POPUP_MENU_SHOW -> Symbols.popupMenuShow != null
        SymbolKeys.SELECT_CONV_CLICK_USER -> Symbols.selectConvClickUser != null
        SymbolKeys.MVVM_MAIN_CLICK -> Symbols.mvvmMainClick != null
        SymbolKeys.MVVM_SEARCH_CLICK -> Symbols.mvvmSearchClick != null
        SymbolKeys.CONV_LONG_CLICK_MENU -> Symbols.convLongClickMenu != null
        SymbolKeys.CONV_LONG_CLICK_SELECT -> Symbols.convLongClickSelect != null
        SymbolKeys.SWIPE_CONTAINER_INTERCEPT -> Symbols.swipeContainerIntercept != null
        SymbolKeys.CHAT_FOOTER_HIDE -> Symbols.chatFooterHide != null
        SymbolKeys.SEND_MSG_CTOR -> Symbols.sendMsgCtor != null
        SymbolKeys.SEND_MSG_PARAM -> Symbols.sendMsgParamClass != null
        SymbolKeys.SEND_MSG_FACTORY -> Symbols.sendMsgParamFactory != null
        SymbolKeys.NET_QUEUE_GETTER -> Symbols.netQueueGetter != null
        SymbolKeys.NET_QUEUE_ENQUEUE -> Symbols.netQueueEnqueue != null
        SymbolKeys.MSG_STORAGE_SERVICE -> Symbols.msgStorageServiceClass != null
        SymbolKeys.MSG_STORAGE_GETTER -> Symbols.msgStorageGetter != null
        SymbolKeys.MSG_GET_BY_TALKER_SVRID -> Symbols.msgGetByTalkerSvrId != null
        SymbolKeys.IMG_STORAGE_GETTER -> Symbols.imgStorageGetter != null
        SymbolKeys.IMG_MD5 -> Symbols.imgMd5 != null
        SymbolKeys.IMG_SEND -> Symbols.imgSend != null
        SymbolKeys.EMOJI_SERVICE -> Symbols.emojiServiceClass != null
        SymbolKeys.EMOJI_MGR_GETTER -> Symbols.emojiMgrGetter != null
        SymbolKeys.EMOJI_STORAGE_MGR_GETTER -> Symbols.emojiStorageMgrGetter != null
        SymbolKeys.EMOJI_STORAGE_GETTER -> Symbols.emojiStorageGetter != null
        SymbolKeys.EMOJI_INFO_BY_MD5 -> Symbols.emojiInfoByMd5 != null
        SymbolKeys.EMOJI_SEND -> Symbols.emojiSend != null
        SymbolKeys.EMOJI_DECODE_AS_GIF -> Symbols.emojiDecodeAsGif != null
        SymbolKeys.EMOJI_FAV_UPDATE -> Symbols.emojiFavUpdate != null
        SymbolKeys.EMOJI_FAV_MAX_INDEX -> Symbols.emojiFavMaxIndex != null
        SymbolKeys.EMOJI_FAV_REORDER -> Symbols.emojiFavReorder != null
        SymbolKeys.AUTO_VIEW_IMAGE_ACTION -> Symbols.autoViewImageAction != null
        SymbolKeys.AUTO_VIEW_VIDEO_ACTION -> Symbols.autoViewVideoAction != null
        SymbolKeys.AUTO_VIEW_VIDEO_BOTTOM_UPDATE -> Symbols.autoViewVideoBottomUpdate != null
        SymbolKeys.AUTO_VIEW_LIVE_BIND -> Symbols.autoViewLiveBind != null
        SymbolKeys.WALLET_CACHE_READ -> Symbols.walletCacheRead != null
        SymbolKeys.SEC_MSG_INSERT -> Symbols.secMsgInsert != null
        SymbolKeys.SEC_MSG_MERGE -> Symbols.secMsgMerge != null
        SymbolKeys.SEC_MSG_RAW_SFN -> Symbols.secMsgRawSfn != null
        SymbolKeys.SEC_MSG_FULL_CHECK -> Symbols.secMsgFullCheck != null
        SymbolKeys.SEC_MSG_SEND_CLICK -> Symbols.secMsgSendClick != null
        SymbolKeys.SEC_MSG_FOOTER_INIT -> Symbols.secMsgFooterInit != null
        SymbolKeys.TYPING_SEND_DO_SCENE -> Symbols.typingSendDoScene != null
        SymbolKeys.TRANSFORM_COMPONENT -> Symbols.transformComponentClass != null
        SymbolKeys.CHATTING_CONTEXT -> Symbols.chattingContextClass != null
        SymbolKeys.API_MANAGER_GET_API -> Symbols.apiManagerGetApi != null
        SymbolKeys.MSG_INFO_CLASS -> Symbols.msgInfoClass != null
        SymbolKeys.MSG_INFO_IS_TRANSFORMED -> Symbols.msgInfoIsTransformed != null
        SymbolKeys.VOICE_LOGIC_CLASS -> Symbols.voiceLogicClass != null
        SymbolKeys.VOICE_MARK_PLAYED -> Symbols.voiceMarkPlayed != null
        SymbolKeys.REDIRECT_DOWNLOAD_FILE -> Symbols.redirectDownloadFile != null
        SymbolKeys.REDIRECT_INIT_ATTACH -> Symbols.redirectInitAttach != null
        SymbolKeys.REDIRECT_INSERT_ATTACH -> Symbols.redirectInsertAttach != null
        SymbolKeys.REDIRECT_MOVE_FILE -> Symbols.redirectMoveFile != null
        SymbolKeys.REDIRECT_COPY_FILE -> Symbols.redirectCopyFile != null
        SymbolKeys.REDIRECT_ATTACH_INFO -> Symbols.redirectAttachInfo != null
        SymbolKeys.SCREENSHOT_BOTTOM_SHEET -> Symbols.screenshotBottomSheet != null
        SymbolKeys.SCREENSHOT_ACTION_OVERLAY -> Symbols.screenshotActionOverlay != null
        else -> false
    }

    private fun load(cl: ClassLoader, map: Map<String, String>): Boolean {
        fun cls(key: String): Class<*>? = map[key]?.let { runCatching { Class.forName(it, false, cl) }.getOrNull() }

        fun method(key: String): java.lang.reflect.Method? = map[key]?.let { desc ->
            runCatching { Descriptor(desc).method(cl) }
                
                .getOrNull()
        }

        fun ctor(key: String): java.lang.reflect.Constructor<*>? = map[key]?.let { desc ->
            runCatching { Descriptor(desc).constructor(cl) }
                
                .getOrNull()
        }

        Symbols.xmlParserClass = cls(SymbolKeys.XML_PARSER)
        Symbols.revokeSceneCtor = ctor(SymbolKeys.REVOKE_CTOR)
        Symbols.revokeSceneEnd = method(SymbolKeys.REVOKE_END)
        Symbols.getStorage = method(SymbolKeys.GET_STORAGE)
        Symbols.sqliteWrapperClass = cls(SymbolKeys.SQLITE_WRAPPER)
        Symbols.chatItemBind = method(SymbolKeys.CHAT_BIND)
        Symbols.chatItemRecycled = method(SymbolKeys.CHAT_RECYCLED)
        Symbols.convGetViewLegacy = method(SymbolKeys.CONV_GET_VIEW_LEGACY)
        Symbols.convGetViewMvvm = method(SymbolKeys.CONV_GET_VIEW_MVVM)
        Symbols.plusMenuAdd = method(SymbolKeys.PLUS_MENU_ADD)
        Symbols.plusMenuClick = method(SymbolKeys.PLUS_MENU_CLICK)
        Symbols.plusMenuItemDataClass = cls(SymbolKeys.PLUS_MENU_ITEM_DATA)
        Symbols.plusMenuItemWrapperClass = cls(SymbolKeys.PLUS_MENU_ITEM_WRAPPER)
        Symbols.convQueryPage = method(SymbolKeys.CONV_QUERY_PAGE)
        Symbols.convSubmitUiChange = method(SymbolKeys.CONV_SUBMIT_UI_CHANGE)
        Symbols.convRefreshAll = method(SymbolKeys.CONV_REFRESH_ALL)
        Symbols.fakeLocationListener = method(SymbolKeys.FAKE_LOC_LISTENER)
        Symbols.fakeLocationListenerWgs84 = method(SymbolKeys.FAKE_LOC_LISTENER_WGS84)
        Symbols.fakeLocationDefaultManager = method(SymbolKeys.FAKE_LOC_DEFAULT_MANAGER)
        Symbols.fakeLocationAppGridGetView = method(SymbolKeys.FAKE_LOC_APP_GRID_GET_VIEW)
        Symbols.roundAvatarConversation = method(SymbolKeys.ROUND_AVATAR_CONVERSATION)
        Symbols.roundAvatarCtor = ctor(SymbolKeys.ROUND_AVATAR_CTOR)
        Symbols.roundAvatarUpdate = method(SymbolKeys.ROUND_AVATAR_UPDATE)
        Symbols.netSceneBaseClass = cls(SymbolKeys.NET_SCENE_BASE)
        Symbols.netDispatch = method(SymbolKeys.NET_DISPATCH)
        Symbols.netCallbackClass = cls(SymbolKeys.NET_CALLBACK)
        Symbols.disablePatMethod = method(SymbolKeys.DISABLE_PAT)
        Symbols.convStorageClass = cls(SymbolKeys.CONV_STORAGE)
        Symbols.convUpdateUnread = method(SymbolKeys.CONV_UPDATE_UNREAD)
        Symbols.convQueryByParent = method(SymbolKeys.CONV_QUERY_BY_PARENT)
        Symbols.convStorageGetter = method(SymbolKeys.CONV_STORAGE_GETTER)
        Symbols.serviceGet = method(SymbolKeys.SERVICE_GET)
        Symbols.popupMenuShow = method(SymbolKeys.POPUP_MENU_SHOW)
        Symbols.selectConvClickUser = method(SymbolKeys.SELECT_CONV_CLICK_USER)
        Symbols.mvvmMainClick = method(SymbolKeys.MVVM_MAIN_CLICK)
        Symbols.mvvmSearchClick = method(SymbolKeys.MVVM_SEARCH_CLICK)
        Symbols.convLongClickMenu = method(SymbolKeys.CONV_LONG_CLICK_MENU)
        Symbols.convLongClickSelect = method(SymbolKeys.CONV_LONG_CLICK_SELECT)
        Symbols.swipeContainerIntercept = method(SymbolKeys.SWIPE_CONTAINER_INTERCEPT)
        Symbols.chatFooterHide = method(SymbolKeys.CHAT_FOOTER_HIDE)
        Symbols.sendMsgCtor = ctor(SymbolKeys.SEND_MSG_CTOR)
        Symbols.sendMsgParamClass = cls(SymbolKeys.SEND_MSG_PARAM)
        Symbols.sendMsgParamFactory = method(SymbolKeys.SEND_MSG_FACTORY)
        Symbols.netQueueGetter = method(SymbolKeys.NET_QUEUE_GETTER)
        Symbols.netQueueEnqueue = method(SymbolKeys.NET_QUEUE_ENQUEUE)
        Symbols.msgStorageServiceClass = cls(SymbolKeys.MSG_STORAGE_SERVICE)
        Symbols.msgStorageGetter = method(SymbolKeys.MSG_STORAGE_GETTER)
        Symbols.msgGetByTalkerSvrId = method(SymbolKeys.MSG_GET_BY_TALKER_SVRID)
        Symbols.imgStorageGetter = method(SymbolKeys.IMG_STORAGE_GETTER)
        Symbols.imgMd5 = method(SymbolKeys.IMG_MD5)
        Symbols.imgSend = method(SymbolKeys.IMG_SEND)
        Symbols.emojiServiceClass = cls(SymbolKeys.EMOJI_SERVICE)
        Symbols.emojiMgrGetter = method(SymbolKeys.EMOJI_MGR_GETTER)
        Symbols.emojiStorageMgrGetter = method(SymbolKeys.EMOJI_STORAGE_MGR_GETTER)
        Symbols.emojiStorageGetter = method(SymbolKeys.EMOJI_STORAGE_GETTER)
        Symbols.emojiInfoByMd5 = method(SymbolKeys.EMOJI_INFO_BY_MD5)
        Symbols.emojiSend = method(SymbolKeys.EMOJI_SEND)
        Symbols.emojiDecodeAsGif = method(SymbolKeys.EMOJI_DECODE_AS_GIF)
        Symbols.emojiFavUpdate = method(SymbolKeys.EMOJI_FAV_UPDATE)
        Symbols.emojiFavMaxIndex = method(SymbolKeys.EMOJI_FAV_MAX_INDEX)
        Symbols.emojiFavReorder = method(SymbolKeys.EMOJI_FAV_REORDER)
        Symbols.autoViewImageAction = method(SymbolKeys.AUTO_VIEW_IMAGE_ACTION)
        Symbols.autoViewVideoAction = method(SymbolKeys.AUTO_VIEW_VIDEO_ACTION)
        Symbols.autoViewVideoBottomUpdate = method(SymbolKeys.AUTO_VIEW_VIDEO_BOTTOM_UPDATE)
        Symbols.autoViewLiveBind = method(SymbolKeys.AUTO_VIEW_LIVE_BIND)
        Symbols.walletCacheRead = method(SymbolKeys.WALLET_CACHE_READ)
        Symbols.secMsgInsert = method(SymbolKeys.SEC_MSG_INSERT)
        Symbols.secMsgMerge = method(SymbolKeys.SEC_MSG_MERGE)
        Symbols.secMsgRawSfn = method(SymbolKeys.SEC_MSG_RAW_SFN)
        Symbols.secMsgFullCheck = method(SymbolKeys.SEC_MSG_FULL_CHECK)
        Symbols.secMsgSendClick = method(SymbolKeys.SEC_MSG_SEND_CLICK)
        Symbols.secMsgFooterInit = method(SymbolKeys.SEC_MSG_FOOTER_INIT)
        Symbols.typingSendDoScene = method(SymbolKeys.TYPING_SEND_DO_SCENE)
        Symbols.transformComponentClass = cls(SymbolKeys.TRANSFORM_COMPONENT)
        Symbols.chattingContextClass = cls(SymbolKeys.CHATTING_CONTEXT)
        Symbols.apiManagerGetApi = method(SymbolKeys.API_MANAGER_GET_API)
        Symbols.msgInfoClass = cls(SymbolKeys.MSG_INFO_CLASS)
        Symbols.msgInfoIsTransformed = method(SymbolKeys.MSG_INFO_IS_TRANSFORMED)
        Symbols.voiceLogicClass = cls(SymbolKeys.VOICE_LOGIC_CLASS)
        Symbols.voiceMarkPlayed = method(SymbolKeys.VOICE_MARK_PLAYED)
        Symbols.redirectDownloadFile = method(SymbolKeys.REDIRECT_DOWNLOAD_FILE)
        Symbols.redirectInitAttach = method(SymbolKeys.REDIRECT_INIT_ATTACH)
        Symbols.redirectInsertAttach = method(SymbolKeys.REDIRECT_INSERT_ATTACH)
        Symbols.redirectMoveFile = method(SymbolKeys.REDIRECT_MOVE_FILE)
        Symbols.redirectCopyFile = method(SymbolKeys.REDIRECT_COPY_FILE)
        Symbols.redirectAttachInfo = method(SymbolKeys.REDIRECT_ATTACH_INFO)
        Symbols.screenshotBottomSheet = method(SymbolKeys.SCREENSHOT_BOTTOM_SHEET)
        Symbols.screenshotActionOverlay = method(SymbolKeys.SCREENSHOT_ACTION_OVERLAY)

        return Symbols.coreReady()
    }

    private fun probe(cl: ClassLoader, key: String, value: String): Boolean = runCatching {
        when (key) {
            SymbolKeys.XML_PARSER, SymbolKeys.SQLITE_WRAPPER,
            SymbolKeys.PLUS_MENU_ITEM_DATA, SymbolKeys.PLUS_MENU_ITEM_WRAPPER,
            SymbolKeys.CONV_STORAGE, SymbolKeys.TRANSFORM_COMPONENT, SymbolKeys.CHATTING_CONTEXT,
            SymbolKeys.MSG_INFO_CLASS, SymbolKeys.VOICE_LOGIC_CLASS,
            SymbolKeys.SEND_MSG_PARAM -> cl.loadClass(value)
            else -> {
                val d = Descriptor(value)
                if (d.name == "<init>") d.constructor(cl) else d.method(cl)
            }
        }
        true
    }.getOrElse { false }

    private fun validate(): Boolean {
        val parserOk = Symbols.xmlParserClass?.declaredMethods?.any { m ->
            m.parameterTypes.size >= 2 &&
                m.parameterTypes[0] == String::class.java &&
                m.parameterTypes[1] == String::class.java &&
                Map::class.java.isAssignableFrom(m.returnType)
        } ?: false

        val ctorOk = Symbols.revokeSceneCtor?.parameterTypes?.size == 3

        val end = Symbols.revokeSceneEnd
        val endOk = end != null && end.name == "onGYNetEnd" && end.parameterTypes.size == 6

        if (!parserOk) Log2.w("校验：XmlParser 类结构不符")
        if (!ctorOk) Log2.w("校验：撤回场景构造器参数数不符")
        if (!endOk) Log2.w("校验：onGYNetEnd 签名不符")

        return parserOk && ctorOk && endOk
    }

    private fun scan(cl: ClassLoader, needed: Set<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (needed.isEmpty()) return out

        val bridge = DexKit.get(cl)
        if (bridge == null) {
            Log2.e("DexKit 不可用，跳过本地扫描")
            return out
        }

        try {

            if (SymbolKeys.XML_PARSER in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.sdk.platformtools")
                    matcher { usingEqStrings("MicroMsg.SDK.XmlParser", "[ %s ]") }
                }.firstOrNull()?.let { out[SymbolKeys.XML_PARSER] = it.className }
            }

            if (SymbolKeys.REVOKE_CTOR in needed) {
                bridge.findMethod {
                    matcher {
                        declaredClass { usingEqStrings(REVOKE_INVOKE_XML) }
                        name = "<init>"
                        paramCount = 3
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.REVOKE_CTOR] = Descriptor.of(it.className, "<init>", it.methodSign)
                }
            }

            if (SymbolKeys.REVOKE_END in needed) {
                bridge.findMethod {
                    matcher {
                        declaredClass { usingEqStrings(REVOKE_INVOKE_XML) }
                        name = "onGYNetEnd"
                        paramCount = 6
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.REVOKE_END] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.GET_STORAGE in needed) {
                val kernel = bridge.findClass {
                    matcher { usingEqStrings("MicroMsg.MMKernel", "Kernel not null, has initialized.") }
                }.firstOrNull()
                if (kernel == null) {
                    Log2.w("MMKernel 类未匹配到")
                } else {
                    kernel.findMethod {
                        matcher {
                            modifiers = Modifier.PUBLIC or Modifier.STATIC
                            paramCount = 0
                            usingStrings("mCoreStorage not initialized!")
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.GET_STORAGE] = Descriptor.of(it.className, it.methodName, it.methodSign)
                    } ?: Log2.w("getStorage 未匹配到静态无参方法")
                }
            }

            if (SymbolKeys.SQLITE_WRAPPER in needed) {
                bridge.findClass {
                    matcher { usingEqStrings("MicroMsg.SqliteDB", "sql is null ") }
                }.firstOrNull()?.let { out[SymbolKeys.SQLITE_WRAPPER] = it.name }
            }

            if (SymbolKeys.CHAT_BIND in needed) {
                bridge.findMethod {
                    matcher { usingStrings("MicroMsg.MvvmChattingItem", "[onBindView]") }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CHAT_BIND] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CHAT_RECYCLED in needed) {
                bridge.findMethod {
                    matcher { usingStrings("rvnotify-test-onViewRecycled viewType=") }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CHAT_RECYCLED] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_GET_VIEW_LEGACY in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.ui.conversation")
                    matcher {
                        name = "getView"
                        paramTypes("int", "android.view.View", "android.view.ViewGroup")
                        returnType = "android.view.View"
                        usingEqStrings(CONV_ADAPTER_LEGACY_TAG, CONV_DUP_LOG)
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_GET_VIEW_LEGACY] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_GET_VIEW_MVVM in needed) {
                bridge.findMethod {
                    matcher {
                        declaredClass { usingEqStrings(CONV_ADAPTER_MVVM_TAG, CONV_DUP_LOG) }
                        name = "getView"
                        paramTypes("int", "android.view.View", "android.view.ViewGroup")
                        returnType = "android.view.View"
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_GET_VIEW_MVVM] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.PLUS_MENU_ADD in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.ui")
                    matcher {
                        usingEqStrings(PLUS_MENU_TAG, PLUS_MENU_CONFIG_LOG)
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.PLUS_MENU_ADD] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.PLUS_MENU_CLICK in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.ui")
                    matcher {
                        usingEqStrings(PLUS_MENU_TAG, PLUS_MENU_CLICK_LOG)
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.PLUS_MENU_CLICK] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.PLUS_MENU_ITEM_DATA in needed) {
                bridge.findClass {
                    searchPackages("com.tencent.mm.ui")
                    matcher {
                        addFieldForType("java.lang.String")
                        addFieldForType("int")
                        addFieldForType("int")
                        addFieldForType("int")
                        addFieldForType("java.lang.String")
                        fieldCount(5)
                        methods {
                            add {
                                usingEqStrings("")
                            }
                        }
                    }
                }.firstOrNull()?.let { out[SymbolKeys.PLUS_MENU_ITEM_DATA] = it.name }
            }

            if (SymbolKeys.PLUS_MENU_ITEM_WRAPPER in needed) {
                val dataName = out[SymbolKeys.PLUS_MENU_ITEM_DATA]
                if (dataName != null) {
                    val dataDesc = "L" + dataName.replace('.', '/') + ";"
                    bridge.findClass {
                        searchPackages("com.tencent.mm.ui")
                        matcher {
                            addFieldForType("boolean")
                            addFieldForType(dataDesc)
                        }
                    }.firstOrNull()?.let { out[SymbolKeys.PLUS_MENU_ITEM_WRAPPER] = it.name }
                }
            }

            if (SymbolKeys.CONV_QUERY_PAGE in needed) {
                bridge.findMethod {
                    matcher {
                        paramCount = 1
                        usingEqStrings(CONV_QUERY_PAGE_LOG, CONV_QUERY_PAGE_TAG)
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_QUERY_PAGE] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_SUBMIT_UI_CHANGE in needed) {
                val adapter = bridge.findClass {
                    matcher {
                        usingEqStrings(CONV_RECYCLER_ADAPTER_TAG, CONV_RECYCLER_ADAPTER_LOG)
                    }
                }.firstOrNull()
                val listField = adapter?.superClass?.fields?.singleOrNull()
                if (listField != null) {
                    bridge.findMethod {
                        matcher {
                            declaredClass = listField.typeName
                            paramCount = 1
                            returnType = "void"
                            usingEqStrings(CONV_SUBMIT_UI_LOG, CONV_SUBMIT_UI_LOG2)
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.CONV_SUBMIT_UI_CHANGE] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.CONV_REFRESH_ALL in needed) {
                val submitClass = out[SymbolKeys.CONV_SUBMIT_UI_CHANGE]
                    ?.let { Descriptor(it).declaringClass }
                if (submitClass != null) {
                    bridge.findMethod {
                        matcher {
                            declaredClass = submitClass
                            modifiers = Modifier.STATIC
                            paramTypes(submitClass, null, "int", "java.lang.Object")
                            returnType = "void"
                            usingEqStrings(CONV_REFRESH_ALL_LOG)
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.CONV_REFRESH_ALL] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.FAKE_LOC_LISTENER in needed) {
                bridge.findMethod {
                    matcher {
                        name = "onLocationChanged"
                        paramCount = 3
                        usingEqStrings("MicroMsg.SLocationListener")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.FAKE_LOC_LISTENER] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.FAKE_LOC_LISTENER_WGS84 in needed) {
                bridge.findMethod {
                    matcher {
                        name = "onLocationChanged"
                        paramCount = 3
                        usingEqStrings("MicroMsg.SLocationListenerWgs84")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.FAKE_LOC_LISTENER_WGS84] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.FAKE_LOC_DEFAULT_MANAGER in needed) {
                bridge.findMethod {
                    matcher {
                        returnType = "void"
                        usingEqStrings(
                            "MicroMsg.DefaultTencentLocationManager",
                            "[mlocationListener]error:%d, reason:%s",
                        )
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.FAKE_LOC_DEFAULT_MANAGER] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.FAKE_LOC_APP_GRID_GET_VIEW in needed) {
                bridge.findMethod {
                    matcher {
                        name = "getView"
                        paramTypes("int", "android.view.View", "android.view.ViewGroup")
                        returnType = "android.view.View"
                        usingStrings("MicroMsg.AppGrid", "pos:", "page:")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.FAKE_LOC_APP_GRID_GET_VIEW] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.ROUND_AVATAR_CONVERSATION in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.pluginsdk.ui")
                    matcher {
                        usingEqStrings("MicroMsg.AvatarDrawable", "imageView is null")
                        paramTypes(
                            "android.widget.ImageView",
                            "java.lang.String",
                            "float",
                            "boolean",
                        )
                        returnType = "void"
                        addInvoke {
                            declaredClass = "android.view.View"
                            name = "invalidate"
                        }
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.ROUND_AVATAR_CONVERSATION] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.ROUND_AVATAR_CTOR in needed) {
                bridge.findMethod {
                    matcher {
                        name = "<init>"
                        usingEqStrings("workerScope", "username")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.ROUND_AVATAR_CTOR] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.ROUND_AVATAR_UPDATE in needed) {
                bridge.findMethod {
                    matcher {
                        usingEqStrings("workerScope", "username")
                    }
                }.filter { it.methodName != "<init>" }.firstOrNull()?.let {
                    out[SymbolKeys.ROUND_AVATAR_UPDATE] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.NET_SCENE_BASE in needed || SymbolKeys.NET_DISPATCH in needed) {
                bridge.findClass {
                    matcher { usingEqStrings("scene security verification not passed, type=") }
                }.firstOrNull()?.let { cls ->
                    out[SymbolKeys.NET_SCENE_BASE] = cls.name
                    cls.findMethod {
                        matcher {
                            name = "dispatch"
                            paramCount = 3
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.NET_DISPATCH] = Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.NET_CALLBACK in needed) {
                bridge.findClass {
                    searchPackages("com.tencent.mm.network")
                    matcher {
                        methodCount(1)
                        methods {
                            add {
                                name = "onGYNetEnd"
                                paramCount = 6
                            }
                        }
                    }
                }.firstOrNull()?.let { out[SymbolKeys.NET_CALLBACK] = it.name }
            }

            if (SymbolKeys.DISABLE_PAT in needed) {
                bridge.findMethod {
                    matcher {
                        usingEqStrings("MicroMsg.AvatarDoubleClickListener", "onDoubleClick: %s")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.DISABLE_PAT] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_STORAGE in needed) {
                bridge.findClass {
                    searchPackages("com.tencent.mm.storage")
                    matcher {
                        usingEqStrings("rconversation", "PRAGMA table_info( rconversation)")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_STORAGE] = it.name
                }
            }

            val convStorageName = out[SymbolKeys.CONV_STORAGE]
                ?: Prefs.getString(SymbolKeys.CONV_STORAGE)

            if (SymbolKeys.CONV_UPDATE_UNREAD in needed && convStorageName != null) {
                bridge.findMethod {
                    matcher {
                        declaredClass = convStorageName
                        usingEqStrings("MicroMsg.ConversationStorage", "updateUnreadByTalker %s")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_UPDATE_UNREAD] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_QUERY_BY_PARENT in needed) {
                bridge.findMethod {
                    matcher {
                        usingStrings(
                            "select * from rconversation where ",
                            " order by flag desc, conversationTime desc",
                        )
                        paramTypes("int", "java.util.List", "java.lang.String", "int")
                        returnType = "android.database.Cursor"
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_QUERY_BY_PARENT] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_STORAGE_GETTER in needed && convStorageName != null) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.plugin.messenger.foundation")
                    matcher {
                        modifiers = Modifier.PUBLIC
                        paramCount = 0
                        returnType = convStorageName
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_STORAGE_GETTER] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.SERVICE_GET in needed) {
                bridge.findMethod {
                    matcher {
                        modifiers = Modifier.STATIC
                        paramTypes("java.lang.Class")
                        usingEqStrings("calling getService(...)")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.SERVICE_GET] = Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.POPUP_MENU_SHOW in needed) {
                bridge.findMethod {
                    matcher {
                        declaredClass { usingStrings("MicroMsg.MMPopupMenu") }
                        paramTypes(
                            "android.view.View", "int", "long",
                            "android.view.View\$OnCreateContextMenuListener", null, "int", "int",
                        )
                        returnType = "void"
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.POPUP_MENU_SHOW] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.SELECT_CONV_CLICK_USER in needed) {
                bridge.findMethod {
                    matcher {
                        usingEqStrings("MicroMsg.SelectConversationUI", "doClickUser=%s")
                        paramTypes("java.lang.String")
                        returnType = "void"
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.SELECT_CONV_CLICK_USER] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.MVVM_MAIN_CLICK in needed) {
                bridge.findMethod {
                    matcher {
                        usingStrings("MicroMsg.SelectContactMainRecycleViewUIC", "onItemClickListener data.type")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.MVVM_MAIN_CLICK] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.MVVM_SEARCH_CLICK in needed) {
                bridge.findMethod {
                    matcher {
                        usingStrings("MicroMsg.SelectContactSearchMvvmListUIC", "onItemClick: isAlwaysCheck=")
                        paramTypes("android.view.View", null, "int")
                        returnType = "void"
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.MVVM_SEARCH_CLICK] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_LONG_CLICK_MENU in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.ui.conversation")
                    matcher {
                        usingStrings("MicroMsg.ConversationLongClickListener", "onCreateContextMenu, contact is null")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_LONG_CLICK_MENU] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.CONV_LONG_CLICK_SELECT in needed) {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.ui.conversation")
                    matcher {
                        usingStrings("yuanbao_set_top", "yuanbao_set_read", "yuanbao_set_no_display")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.CONV_LONG_CLICK_SELECT] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.SWIPE_CONTAINER_INTERCEPT in needed) {
                val container = bridge.findClass {
                    searchPackages("com.tencent.mm.ui.chatting.viewitems")
                    matcher {
                        usingEqStrings("MicroMsg.ChattingItemContainer", "warn!!! cacheSize:%s sysSize:%s")
                    }
                }.firstOrNull()
                if (container != null) {
                    bridge.findMethod {
                        matcher {
                            declaredClass = container.name
                            name = "onInterceptTouchEvent"
                            paramTypes("android.view.MotionEvent")
                            returnType = "boolean"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.SWIPE_CONTAINER_INTERCEPT] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.CHAT_FOOTER_HIDE in needed) {
                val touch = bridge.findMethod {
                    searchPackages("com.tencent.mm.ui.chatting")
                    matcher {
                        usingEqStrings("onTouch: touch down", "onTouch: touch up")
                        paramTypes("android.view.View", "android.view.MotionEvent")
                        returnType = "boolean"
                    }
                }.firstOrNull()
                val hide = touch?.invokes?.firstOrNull { inv ->
                    inv.className == "com.tencent.mm.pluginsdk.ui.chat.ChatFooter" &&
                        (inv.methodSign == "(Z)V" || inv.methodSign == "(IZ)V")
                }
                if (hide != null) {
                    out[SymbolKeys.CHAT_FOOTER_HIDE] =
                        Descriptor.of(hide.className, hide.methodName, hide.methodSign)
                }
            }

            if (SymbolKeys.SEND_MSG_CTOR in needed) {
                val sendClass = bridge.findClass {
                    matcher {
                        usingEqStrings("MicroMsg.NetSceneSendMsg", "markMsgFailed for id:%d")
                    }
                }.firstOrNull()
                if (sendClass != null) {
                    val ctor = bridge.findMethod {
                        matcher {
                            declaredClass = sendClass.name
                            name = "<init>"
                            paramTypes(
                                "java.lang.String", "java.lang.String", "int", "int",
                                "java.lang.Object", "java.lang.String",
                            )
                        }
                    }.firstOrNull() ?: bridge.findMethod {
                        matcher {
                            declaredClass = sendClass.name
                            name = "<init>"
                            paramTypes(
                                "java.lang.String", "java.lang.String", "int", "int",
                                "java.lang.Object",
                            )
                        }
                    }.firstOrNull() ?: bridge.findMethod {
                        matcher {
                            declaredClass = sendClass.name
                            name = "<init>"
                            paramTypes(
                                "java.lang.String", "java.lang.String", "int", "int",
                                "long", "java.lang.String",
                            )
                        }
                    }.firstOrNull() ?: bridge.findMethod {
                        matcher {
                            declaredClass = sendClass.name
                            name = "<init>"
                            paramTypes("java.lang.String", "java.lang.String", "int", "int", "long")
                        }
                    }.firstOrNull()
                    if (ctor != null) {
                        out[SymbolKeys.SEND_MSG_CTOR] =
                            Descriptor.of(ctor.className, ctor.methodName, ctor.methodSign)
                    }
                }
            }

            if (SymbolKeys.SEND_MSG_PARAM in needed || SymbolKeys.SEND_MSG_FACTORY in needed) {
                val paramClass = bridge.findMethod {
                    matcher {
                        usingStrings("executeByPPC() called with: content size = ")
                    }
                }.firstOrNull()?.className ?: bridge.findMethod {
                    matcher {
                        usingStrings("MicroMsg.SendMsgCgiFactory")
                        returnType = "void"
                    }
                }.firstOrNull()?.className
                if (paramClass != null) {
                    out[SymbolKeys.SEND_MSG_PARAM] = paramClass
                    if (SymbolKeys.SEND_MSG_FACTORY in needed) {
                        bridge.findMethod {
                            matcher {
                                modifiers = Modifier.STATIC
                                paramTypes("java.lang.String")
                                returnType = paramClass
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.SEND_MSG_FACTORY] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                }
            }

            if (SymbolKeys.NET_QUEUE_GETTER in needed || SymbolKeys.NET_QUEUE_ENQUEUE in needed) {
                val queue = bridge.findClass {
                    searchPackages("com.tencent.mm.modelbase")
                    matcher {
                        usingStrings("worker thread has not been se", "MicroMsg.NetSceneQueue")
                    }
                }.firstOrNull()
                if (queue != null) {
                    if (SymbolKeys.NET_QUEUE_GETTER in needed) {
                        bridge.findMethod {
                            matcher {
                                paramCount = 0
                                returnType = queue.name
                                modifiers = Modifier.STATIC
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.NET_QUEUE_GETTER] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.NET_QUEUE_ENQUEUE in needed) {
                        val base = out[SymbolKeys.NET_SCENE_BASE]
                            ?: Prefs.getString(SymbolKeys.NET_SCENE_BASE)
                        if (base != null) {
                            bridge.findMethod {
                                matcher {
                                    declaredClass = queue.name
                                    paramTypes(base)
                                    returnType = "boolean"
                                }
                            }.firstOrNull()?.let {
                                out[SymbolKeys.NET_QUEUE_ENQUEUE] =
                                    Descriptor.of(it.className, it.methodName, it.methodSign)
                            }
                        }
                    }
                }
            }

            val msgInfoName = if (
                SymbolKeys.MSG_STORAGE_SERVICE in needed ||
                SymbolKeys.MSG_STORAGE_GETTER in needed ||
                SymbolKeys.MSG_GET_BY_TALKER_SVRID in needed ||
                SymbolKeys.IMG_MD5 in needed ||
                SymbolKeys.EMOJI_SEND in needed
            ) {
                bridge.findClass {
                    searchPackages("com.tencent.mm.storage")
                    matcher { usingEqStrings("MicroMsg.MsgInfo", "[parseNewXmlSysMsg]") }
                }.firstOrNull()?.name
            } else null

            if (
                SymbolKeys.MSG_STORAGE_SERVICE in needed ||
                SymbolKeys.MSG_STORAGE_GETTER in needed ||
                SymbolKeys.MSG_GET_BY_TALKER_SVRID in needed
            ) {
                val msgStorage = bridge.findClass {
                    searchPackages("com.tencent.mm.storage")
                    matcher {
                        usingEqStrings("MicroMsg.MsgInfoStorage", "deleted dirty msg ,count is %d")
                    }
                }.firstOrNull()
                if (msgStorage != null && msgInfoName != null) {
                    if (SymbolKeys.MSG_STORAGE_SERVICE in needed || SymbolKeys.MSG_STORAGE_GETTER in needed) {
                        val getter = bridge.findMethod {
                            searchPackages("com.tencent.mm.plugin.messenger.foundation")
                            matcher {
                                paramCount = 0
                                returnType = msgStorage.name
                            }
                        }.firstOrNull()
                        if (getter != null) {
                            out[SymbolKeys.MSG_STORAGE_SERVICE] = getter.className
                            out[SymbolKeys.MSG_STORAGE_GETTER] =
                                Descriptor.of(getter.className, getter.methodName, getter.methodSign)
                        }
                    }
                    if (SymbolKeys.MSG_GET_BY_TALKER_SVRID in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = msgStorage.name
                                paramTypes("java.lang.String", "long")
                                returnType = msgInfoName
                                usingEqStrings("msgSvrId=?")
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.MSG_GET_BY_TALKER_SVRID] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                }
            }

            if (SymbolKeys.IMG_STORAGE_GETTER in needed || SymbolKeys.IMG_MD5 in needed) {
                val imgStorage = bridge.findClass {
                    matcher { usingEqStrings("MicroMsg.ImgInfoStorage", "generateMd5: %s, %s") }
                }.firstOrNull()
                if (imgStorage != null) {
                    if (SymbolKeys.IMG_STORAGE_GETTER in needed) {
                        bridge.findMethod {
                            matcher {
                                paramCount = 0
                                returnType = imgStorage.name
                                modifiers = Modifier.STATIC
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.IMG_STORAGE_GETTER] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.IMG_MD5 in needed && msgInfoName != null) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = imgStorage.name
                                paramTypes(msgInfoName)
                                returnType = "java.lang.String"
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.IMG_MD5] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                }
            }

            if (SymbolKeys.IMG_SEND in needed) {
                val imgParams = bridge.findClass {
                    matcher { usingStrings("msg_raw_img_send") }
                }.firstOrNull()
                if (imgParams != null) {
                    bridge.findMethod {
                        matcher {
                            declaredClass {
                                usingEqStrings("MicroMsg.ImgUpload.MsgImgFeatureService", "taskListener", "params")
                            }
                            paramTypes(imgParams.name)
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.IMG_SEND] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (
                SymbolKeys.EMOJI_SERVICE in needed ||
                SymbolKeys.EMOJI_MGR_GETTER in needed ||
                SymbolKeys.EMOJI_SEND in needed ||
                SymbolKeys.EMOJI_DECODE_AS_GIF in needed
            ) {
                val service = bridge.findMethod {
                    matcher {
                        usingEqStrings("MicroMsg.EmojiFeatureService", "[onAccountInitialized]")
                    }
                }.firstOrNull()
                val emojiMgr = bridge.findClass {
                    matcher {
                        usingEqStrings("MicroMsg.emoji.EmojiMgrImpl", "sendEmoji: context is null")
                    }
                }.firstOrNull()
                if (service != null) {
                    out[SymbolKeys.EMOJI_SERVICE] = service.className
                    if (emojiMgr != null) {
                        if (SymbolKeys.EMOJI_MGR_GETTER in needed) {
                            bridge.findMethod {
                                matcher {
                                    declaredClass = service.className
                                    paramCount = 0
                                    returnType = emojiMgr.name
                                }
                            }.firstOrNull()?.let {
                                out[SymbolKeys.EMOJI_MGR_GETTER] =
                                    Descriptor.of(it.className, it.methodName, it.methodSign)
                            }
                        }
                        if (SymbolKeys.EMOJI_SEND in needed && msgInfoName != null) {
                            bridge.findMethod {
                                matcher {
                                    declaredClass = emojiMgr.name
                                    returnType = "void"
                                    paramTypes(
                                        "java.lang.String",
                                        "com.tencent.mm.storage.emotion.EmojiInfo",
                                        msgInfoName,
                                        null,
                                        "int",
                                    )
                                }
                            }.firstOrNull()?.let {
                                out[SymbolKeys.EMOJI_SEND] =
                                    Descriptor.of(it.className, it.methodName, it.methodSign)
                            }
                        }
                        if (SymbolKeys.EMOJI_DECODE_AS_GIF in needed) {
                            bridge.findMethod {
                                matcher {
                                    declaredClass = emojiMgr.name
                                    paramTypes("com.tencent.mm.storage.emotion.EmojiInfo")
                                    usingStrings("decodeAsGif")
                                }
                            }.firstOrNull()?.let {
                                out[SymbolKeys.EMOJI_DECODE_AS_GIF] =
                                    Descriptor.of(it.className, it.methodName, it.methodSign)
                            }
                        }
                    }
                }
            }

            if (
                SymbolKeys.EMOJI_STORAGE_MGR_GETTER in needed ||
                SymbolKeys.EMOJI_STORAGE_GETTER in needed ||
                SymbolKeys.EMOJI_INFO_BY_MD5 in needed ||
                SymbolKeys.EMOJI_FAV_UPDATE in needed ||
                SymbolKeys.EMOJI_FAV_MAX_INDEX in needed ||
                SymbolKeys.EMOJI_FAV_REORDER in needed
            ) {
                val emojiStorageMgr = bridge.findClass {
                    searchPackages("com.tencent.mm.storage")
                    matcher { usingEqStrings("MicroMsg.emoji.EmojiStorageMgr", "EmojiStorageMgr: %s") }
                }.firstOrNull()
                val emojiInfoStorage = bridge.findClass {
                    matcher {
                        usingEqStrings("MicroMsg.emoji.EmojiInfoStorage", "md5 is null or invalue. md5:%s")
                    }
                }.firstOrNull()
                if (emojiStorageMgr != null && emojiInfoStorage != null) {
                    if (SymbolKeys.EMOJI_STORAGE_MGR_GETTER in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = emojiStorageMgr.name
                                paramCount = 0
                                returnType = emojiStorageMgr.name
                                modifiers = Modifier.STATIC
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.EMOJI_STORAGE_MGR_GETTER] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.EMOJI_STORAGE_GETTER in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = emojiStorageMgr.name
                                paramCount = 0
                                returnType = emojiInfoStorage.name
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.EMOJI_STORAGE_GETTER] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.EMOJI_INFO_BY_MD5 in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = emojiInfoStorage.name
                                paramTypes("java.lang.String")
                                returnType = "com.tencent.mm.storage.emotion.EmojiInfo"
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.EMOJI_INFO_BY_MD5] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.EMOJI_FAV_UPDATE in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = emojiInfoStorage.name
                                paramTypes("com.tencent.mm.storage.emotion.EmojiInfo")
                                returnType = "boolean"
                                usingStrings("update %s, temp:%s")
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.EMOJI_FAV_UPDATE] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.EMOJI_FAV_MAX_INDEX in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = emojiInfoStorage.name
                                paramCount = 0
                                returnType = "int"
                                usingStrings("getCustomEmojiMaxIndex")
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.EMOJI_FAV_MAX_INDEX] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                    if (SymbolKeys.EMOJI_FAV_REORDER in needed) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = emojiInfoStorage.name
                                paramTypes("int", "int", "java.util.List")
                                returnType = "boolean"
                                usingStrings("begin moveCustomEmojiByMd5")
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.EMOJI_FAV_REORDER] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                }
            }

            if (SymbolKeys.AUTO_VIEW_IMAGE_ACTION in needed) {
                bridge.findMethod {
                    matcher {
                        declaredClass = "com.tencent.mm.ui.chatting.gallery.ImageGalleryUI"
                        paramCount = 0
                        returnType = "void"
                        usingEqStrings("setHdImageActionDownloadable")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.AUTO_VIEW_IMAGE_ACTION] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.AUTO_VIEW_VIDEO_ACTION in needed) {
                bridge.findMethod {
                    matcher {
                        declaredClass = "com.tencent.mm.ui.chatting.gallery.ImageGalleryUI"
                        paramCount = 0
                        returnType = "void"
                        usingEqStrings("checkNeedShowOriginVideoBtn")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.AUTO_VIEW_VIDEO_ACTION] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.AUTO_VIEW_VIDEO_BOTTOM_UPDATE in needed) {
                val videoBottom = bridge.findClass {
                    matcher {
                        methods {
                            add {
                                name = "<init>"
                                usingEqStrings("MediaGallery.VideoBottomBarLayer")
                            }
                        }
                    }
                }.firstOrNull()
                if (videoBottom != null) {
                    bridge.findMethod {
                        matcher {
                            declaredClass = videoBottom.name
                            paramTypes("java.lang.String", "boolean")
                            returnType = "void"
                            usingEqStrings("getString(...)")
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.AUTO_VIEW_VIDEO_BOTTOM_UPDATE] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.AUTO_VIEW_LIVE_BIND in needed) {
                val liveBottom = bridge.findClass {
                    matcher {
                        methods {
                            add {
                                name = "<init>"
                                usingEqStrings("MediaGallery.ChatLiveBottomBarLayer")
                            }
                        }
                    }
                }.firstOrNull()
                if (liveBottom != null) {
                    bridge.findMethod {
                        matcher {
                            declaredClass = liveBottom.name
                            paramCount = 1
                            returnType = "void"
                            usingEqStrings("bindContext", "msgInfo")
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.AUTO_VIEW_LIVE_BIND] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.WALLET_CACHE_READ in needed) {
                bridge.findMethod {
                    matcher {
                        paramTypes(null, "java.lang.Object")
                        paramCount = 2
                        returnType = "java.lang.Object"
                        usingEqStrings("db is null")
                    }
                }.firstOrNull()?.let {
                    out[SymbolKeys.WALLET_CACHE_READ] =
                        Descriptor.of(it.className, it.methodName, it.methodSign)
                }
            }

            if (SymbolKeys.TYPING_SEND_DO_SCENE in needed) {
                runCatching {
                    val cls = bridge.findClass {
                        searchPackages("com.tencent.mm.modelsimple")
                        matcher {
                            usingEqStrings(
                                "null cannot be cast to non-null type com.tencent.mm.protocal.MMTypingSend.Req",
                                "autoAuth",
                            )
                        }
                    }.firstOrNull()
                    if (cls != null) {
                        bridge.findMethod {
                            matcher {
                                declaredClass = cls.name
                                name = "doScene"
                            }
                        }.firstOrNull()?.let {
                            out[SymbolKeys.TYPING_SEND_DO_SCENE] =
                                Descriptor.of(it.className, it.methodName, it.methodSign)
                        }
                    }
                }
            }

            if (SymbolKeys.TRANSFORM_COMPONENT in needed) {
                runCatching {
                    bridge.findClass {
                        searchPackages("com.tencent.mm.ui.chatting.component")
                        matcher { usingEqStrings("MicroMsg.TransformComponent", "[onChattingPause]") }
                    }.firstOrNull()?.let { out[SymbolKeys.TRANSFORM_COMPONENT] = it.name }
                }
            }

            if (SymbolKeys.CHATTING_CONTEXT in needed) {
                runCatching {
                    bridge.findClass {
                        matcher { usingEqStrings("MicroMsg.ChattingContext", "[notifyDataSetChange]") }
                    }.firstOrNull()?.let { out[SymbolKeys.CHATTING_CONTEXT] = it.name }
                }
            }

            if (SymbolKeys.API_MANAGER_GET_API in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.ui.chatting.manager")
                        matcher { usingEqStrings("[get] ", " is not a interface!") }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.API_MANAGER_GET_API] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.REDIRECT_DOWNLOAD_FILE in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.vfs")
                        matcher {
                            declaredClass {
                                usingStrings("VFS.VFSStrategy", "Found wrong moving file: ", "accountSalt")
                            }
                            paramTypes("java.lang.String")
                            returnType = "java.lang.String"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.REDIRECT_DOWNLOAD_FILE] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.REDIRECT_INIT_ATTACH in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.pluginsdk.model.app")
                        matcher {
                            declaredClass {
                                usingStrings(
                                    "MicroMsg.AppMsgLogic",
                                    "summerbig initDownloadAttach msgLocalId[%d], msgXml[%s], downloadPath[%s]",
                                    "summerbig initDownloadAttach ret[%b], rowid[%d], field_totalLen[%d], type[%d], isLargeFile[%d], destFile[%s], msgLocalId[%s], stack[%s]",
                                )
                            }
                            paramTypes("long", "java.lang.String", "java.lang.String", "java.lang.String")
                            returnType = "java.lang.String"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.REDIRECT_INIT_ATTACH] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.REDIRECT_INSERT_ATTACH in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.pluginsdk.model.app")
                        matcher {
                            declaredClass {
                                usingStrings(
                                    "MicroMsg.AppMsgLogic",
                                    "summerbig initDownloadAttach ret[%b], rowid[%d], field_totalLen[%d], type[%d], isLargeFile[%d], destFile[%s], msgLocalId[%s], stack[%s]",
                                )
                            }
                            paramTypes(
                                "java.lang.String", "long", "java.lang.String", "int",
                                "java.lang.String", "java.lang.String", "long", "int",
                                "java.lang.String", "int",
                            )
                            returnType = "java.lang.String"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.REDIRECT_INSERT_ATTACH] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.REDIRECT_MOVE_FILE in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.vfs")
                        matcher {
                            declaredClass {
                                usingStrings("MicroMsg.VFSFileOp", "Failed to move file ")
                            }
                            paramTypes("java.lang.String", "java.lang.String", "boolean")
                            returnType = "boolean"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.REDIRECT_MOVE_FILE] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.REDIRECT_COPY_FILE in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.vfs")
                        matcher {
                            declaredClass {
                                usingStrings("MicroMsg.VFSFileOp", "Failed to copy file ")
                            }
                            paramTypes("java.lang.String", "java.lang.String", "boolean")
                            returnType = "long"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.REDIRECT_COPY_FILE] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.REDIRECT_ATTACH_INFO in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.pluginsdk.model.app")
                        matcher {
                            declaredClass {
                                usingStrings("MicroMsg.AppAttachInfoStorage", "appattach")
                            }
                            paramTypes("long", "java.lang.String")
                            returnType = "com.tencent.mm.pluginsdk.model.app.d"
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.REDIRECT_ATTACH_INFO] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.SCREENSHOT_BOTTOM_SHEET in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.ui.feature.api.screenshot")
                        matcher {
                            usingEqStrings(
                                "MicroMsg.ScreenShotShareService",
                                "initImageBottomSheet, getTopActivity failed",
                            )
                        }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.SCREENSHOT_BOTTOM_SHEET] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.SCREENSHOT_ACTION_OVERLAY in needed) {
                runCatching {
                    bridge.findMethod {
                        searchPackages("com.tencent.mm.ui.screenshot.action")
                        matcher { usingEqStrings("com.tencent.mm/.ScreenShotActionDrawing") }
                    }.firstOrNull()?.let {
                        out[SymbolKeys.SCREENSHOT_ACTION_OVERLAY] =
                            Descriptor.of(it.className, it.methodName, it.methodSign)
                    }
                }
            }

            if (SymbolKeys.MSG_INFO_CLASS in needed || SymbolKeys.MSG_INFO_IS_TRANSFORMED in needed ||
                SymbolKeys.VOICE_MARK_PLAYED in needed
            ) {
                runCatching {
                    val msgClass = bridge.findClass {
                        searchPackages("com.tencent.mm.storage")
                        matcher { usingEqStrings("MicroMsg.MsgInfo", "[parseNewXmlSysMsg]") }
                    }.firstOrNull()
                    if (msgClass != null) {
                        if (SymbolKeys.MSG_INFO_CLASS in needed) {
                            out[SymbolKeys.MSG_INFO_CLASS] = msgClass.name
                        }
                        if (SymbolKeys.MSG_INFO_IS_TRANSFORMED in needed) {
                            runCatching {
                                bridge.findMethod {
                                    matcher {
                                        declaredClass = msgClass.name
                                        usingNumbers(64, 0)
                                        usingFields { add { type = "int" } }
                                        returnType = "boolean"
                                    }
                                }.firstOrNull()?.let {
                                    out[SymbolKeys.MSG_INFO_IS_TRANSFORMED] =
                                        Descriptor.of(it.className, it.methodName, it.methodSign)
                                }
                            }
                        }
                        if (SymbolKeys.VOICE_LOGIC_CLASS in needed || SymbolKeys.VOICE_MARK_PLAYED in needed) {
                            runCatching {
                                val voiceClass = bridge.findClass {
                                    matcher { usingEqStrings("MicroMsg.VoiceLogic", "startRecord insert voicestg success") }
                                }.firstOrNull()
                                if (voiceClass != null) {
                                    if (SymbolKeys.VOICE_LOGIC_CLASS in needed) {
                                        out[SymbolKeys.VOICE_LOGIC_CLASS] = voiceClass.name
                                    }
                                    if (SymbolKeys.VOICE_MARK_PLAYED in needed) {
                                        bridge.findMethod {
                                            matcher {
                                                declaredClass = voiceClass.name
                                                paramTypes(msgClass.name)
                                                returnType = "void"
                                                modifiers = Modifier.STATIC
                                            }
                                        }.firstOrNull()?.let {
                                            out[SymbolKeys.VOICE_MARK_PLAYED] =
                                                Descriptor.of(it.className, it.methodName, it.methodSign)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }


        } catch (t: Throwable) {
            Log2.e("DexKit 扫描异常", t)
        }
        return out
    }

    private const val REVOKE_INVOKE_XML =
        "<sysmsg type=\"invokeMessage\"><invokeMessage><text><![CDATA[%s]]></text>" +
            "<timestamp><![CDATA[%s]]></timestamp><link><text><![CDATA[%s]]></text></link>" +
            "<preContent><![CDATA[%s]]></preContent><type><![CDATA[%s]]></type>" +
            "<msgSource><![CDATA[%s]]></msgSource></invokeMessage></sysmsg>"

    private const val CONV_DUP_LOG =
        "Get Item duplicated: positionMaps: %s username [%s, %d] Map: %s datas: %d"

    private const val CONV_ADAPTER_LEGACY_TAG = "MicroMsg.ConversationWithCacheAdapter"

    private const val CONV_ADAPTER_MVVM_TAG = "MicroMsg.ConversationAdapter.MvvmConversationAdapter"

    private const val PLUS_MENU_TAG = "MicroMsg.PlusSubMenuHelper"

    private const val PLUS_MENU_CONFIG_LOG = "dyna plus config is null, we use default one"

    private const val PLUS_MENU_CLICK_LOG = "processOnItemClick"

    private const val CONV_QUERY_PAGE_LOG = "getConvList: may getContact error, size mismatch"

    private const val CONV_QUERY_PAGE_TAG = "getConvList "

    private const val CONV_RECYCLER_ADAPTER_TAG = "MicroMsg.ConversationRecyclerAdapter"

    private const val CONV_RECYCLER_ADAPTER_LOG = "loadFirstPage size:"

    private const val CONV_SUBMIT_UI_LOG = "submitUIChange callback:"

    private const val CONV_SUBMIT_UI_LOG2 = " currentDataListVersion:"

    private const val CONV_REFRESH_ALL_LOG = "submitRefreshAll"
}
