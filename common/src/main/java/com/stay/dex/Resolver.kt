package com.stay.dex

import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Modifier

object Resolver {

    const val MODULE_VERSION = "0.11"

    fun resolve(cl: ClassLoader) {
        val host = Core.readHostVersion()
        val tag = "$host|$MODULE_VERSION"

        if (Prefs.getString(Prefs.DEX_CACHE_TAG) == tag) {
            val cached = readCached()
            if (load(cl, cached) && validate()) {
                Log2.i("符号解析：命中缓存（$tag）")
                return
            }
            Log2.w("符号缓存校验未通过，重新解析")
        }

        var found = scan(cl, SymbolKeys.ALL.toSet())
        load(cl, found)

        if (found.isNotEmpty()) {
            val stale = SymbolKeys.ALL.filter { it !in found && Prefs.getString(it) != null }
            stale.forEach { Prefs.putString(it, null) }
            if (stale.isNotEmpty()) Log2.i("清理上一版本遗留符号：$stale")
            found.forEach { (k, v) -> Prefs.putString(k, v) }
            if (SymbolKeys.CORE.all { found.containsKey(it) } && validate()) {
                Prefs.putString(Prefs.DEX_CACHE_TAG, tag)
            }
        }

        if (validate()) {
            Log2.i("符号解析完成：${Symbols.summary()}")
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
        else -> false
    }

    private fun load(cl: ClassLoader, map: Map<String, String>): Boolean {
        fun cls(key: String): Class<*>? = map[key]?.let { runCatching { Class.forName(it, false, cl) }.getOrNull() }

        fun method(key: String): java.lang.reflect.Method? = map[key]?.let { desc ->
            runCatching { Descriptor(desc).method(cl) }
                .onFailure { Log2.d { "解析 $key 失败：$desc（${it.message}）" } }
                .getOrNull()
        }

        fun ctor(key: String): java.lang.reflect.Constructor<*>? = map[key]?.let { desc ->
            runCatching { Descriptor(desc).constructor(cl) }
                .onFailure { Log2.d { "解析 $key 失败：$desc（${it.message}）" } }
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

        return Symbols.coreReady()
    }

    private fun probe(cl: ClassLoader, key: String, value: String): Boolean = runCatching {
        when (key) {
            SymbolKeys.XML_PARSER, SymbolKeys.SQLITE_WRAPPER,
            SymbolKeys.PLUS_MENU_ITEM_DATA, SymbolKeys.PLUS_MENU_ITEM_WRAPPER -> cl.loadClass(value)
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

        if (!DexKitLoader.ensureLoaded()) {
            Log2.e("libdexkit.so 不可用，跳过本地扫描")
            return out
        }

        val bridge = try {
            DexKitBridge.create(cl, true)
        } catch (t: Throwable) {
            Log2.e("DexKitBridge 创建失败", t)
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

        } catch (t: Throwable) {
            Log2.e("DexKit 扫描异常", t)
        } finally {
            runCatching { bridge.close() }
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
