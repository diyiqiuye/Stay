package com.stay.dex

import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Modifier

object Resolver {

    const val MODULE_VERSION = "0.6"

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

        return Symbols.coreReady()
    }

    private fun probe(cl: ClassLoader, key: String, value: String): Boolean = runCatching {
        when (key) {
            SymbolKeys.XML_PARSER, SymbolKeys.SQLITE_WRAPPER -> cl.loadClass(value)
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
}
