package com.stay.hook

import com.stay.core.Log2
import com.stay.core.Refl
import com.stay.core.Prefs
import com.stay.core.RecallStore
import com.stay.dex.Symbols
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap

object ShanhaiHook {

    private const val TYPE_KEY = ".sysmsg.\$type"
    private const val ROOT_TAG = "sysmsg"
    private const val REVOKE_TAG = "revokemsg"

    private val pendingSelfRecalls = Collections.synchronizedMap(WeakHashMap<Any, MessageInfo>())

    fun install() {
        installXmlParserHooks()
        installRevokeSceneHooks()
    }

    private inline fun guard(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log2.e("$what 异常（已忽略）", t)
        }
    }

    private fun installXmlParserHooks() {
        val parserClass = Symbols.xmlParserClass
        if (parserClass == null) {
            Log2.e("未解析到 XmlParser，防撤回不可用")
            return
        }
        var count = 0
        for (m in parserClass.declaredMethods) {
            val types = m.parameterTypes
            if (types.size >= 2 && types[0] == String::class.java && types[1] == String::class.java &&
                Map::class.java.isAssignableFrom(m.returnType)
            ) {
                count += runCatching {
                    Hooks.hookMethod(m, object : HookCallback() {
                        override fun afterHookedMethod(param: HookParam) {
                            guard("XmlParser") { onXmlParsed(param) }
                        }
                    })
                    1
                }.getOrElse {
                    Log2.w("hook XmlParser.${m.name} 失败：${it.message}", it)
                    0
                }
            }
        }
        Log2.i("XmlParser hook：$count 处")
    }

    private fun onXmlParsed(param: HookParam) {
        if (!Prefs.enabled()) return

        val xml = param.args.getOrNull(0) as? String ?: return
        val rootTag = param.args.getOrNull(1) as? String ?: return
        if (rootTag != ROOT_TAG || !xml.contains(REVOKE_TAG)) return

        @Suppress("UNCHECKED_CAST")
        val result = param.result as? MutableMap<String, Any?> ?: run {
            Log2.w("XmlParser 撤回回调 result 类型异常：${param.result?.javaClass?.name}")
            return
        }
        val type = result[TYPE_KEY] as? String
        if (type != REVOKE_TAG) return
        val newMsgId = extractNewMsgId(result, xml)
        if (newMsgId == null) {
            Log2.w("撤回通知缺少 newmsgid")
            return
        }
        Log2.d { "命中撤回通知：svrId=$newMsgId" }

        val row = Db.findMessage(newMsgId)

        if (row == null) {
            if (!Db.ready()) {
                Log2.w("命中撤回但数据库通道未建立，无法判断发送者（svrId=$newMsgId）")
            } else {
                Log2.w("命中撤回但查不到原消息（svrId=$newMsgId），DB 通道就绪但查询失败/无此行")
            }
            return
        }

        if (row.isSelfSender && !Prefs.recallOutgoing()) {
            Log2.d { "自己撤回且未开启出站拦截，交回微信处理" }
            return
        }

        result[TYPE_KEY] = null

        if (RecallStore.record(row.talker, row.serverId)) {
            Log2.i("已拦截撤回：talker=${row.talker} svrId=${row.serverId} self=${row.isSelfSender}")
        }
        ChatNotice.refresh(row.talker, row.serverId)
    }

    private fun extractNewMsgId(result: Map<String, Any?>, xml: String): String? {
        val fromMap = result.entries.firstOrNull { entry ->
            entry.key.endsWith(".newmsgid") && !(entry.value as? String).isNullOrBlank()
        }?.value as? String
        if (!fromMap.isNullOrBlank()) return fromMap.trim()
        val regex = Regex("<newmsgid>\\s*(?:<!\\[CDATA\\[)?\\s*([0-9]+)")
        return regex.find(xml)?.groupValues?.getOrNull(1)
    }

    private fun installRevokeSceneHooks() {
        val ctor = Symbols.revokeSceneCtor
        val end = Symbols.revokeSceneEnd
        if (ctor == null || end == null) {
            Log2.w("未解析到撤回场景，出站撤回拦截不可用")
            return
        }

        runCatching {
            ctor.isAccessible = true
            Hooks.hookMethod(ctor, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    guard("撤回场景构造器") {
                        val scene = param.thisObject ?: return@guard
                        val msg = MessageInfo.find(param.args.getOrNull(0), 1) ?: return@guard
                        pendingSelfRecalls[scene] = msg
                    }
                }

                override fun afterHookedMethod(param: HookParam) {
                    guard("撤回场景构造器还原") {
                        if (!Prefs.enabled() || !Prefs.recallOutgoing()) return@guard
                        val scene = param.thisObject ?: return@guard
                        val msg = pendingSelfRecalls[scene] ?: return@guard
                        if (msg.isSelfSender) restoreKeptSelfMessage(msg)
                    }
                }
            })
        }.onFailure { Log2.w("hook 撤回场景构造器失败：${it.message}") }

        runCatching {
            Hooks.hookMethod(end, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    guard("onGYNetEnd") { onRevokeSceneEnd(param) }
                }
            })
        }.onFailure { Log2.w("hook onGYNetEnd 失败：${it.message}") }

        Log2.i("撤回场景 hook 已安装")
    }

    private fun onRevokeSceneEnd(param: HookParam) {
        if (!Prefs.enabled() || !Prefs.recallOutgoing()) return

        val scene = param.thisObject ?: return
        val msg = pendingSelfRecalls.remove(scene) ?: return

        val errType = param.args.getOrNull(1) as? Int ?: return
        val errCode = param.args.getOrNull(2) as? Int ?: return
        if (errType != 0 || errCode != 0) {
            Log2.d { "撤回场景失败（errType=$errType errCode=$errCode），交回微信" }
            return
        }
        if (!msg.isSelfSender) return

        val completed = runCatching {
            val field = interfaceFieldOf(scene) { type ->
                type.isInterface && type.declaredMethods.any { it.name == "onSceneEnd" }
            } ?: return@runCatching false
            field.isAccessible = true
            val wrapper = field.get(scene) ?: return@runCatching false
            val onSceneEnd = field.type.declaredMethods.firstOrNull {
                it.name == "onSceneEnd" && it.parameterTypes.size == 4
            } ?: return@runCatching false
            onSceneEnd.isAccessible = true
            onSceneEnd.invoke(wrapper, errType, errCode, param.args.getOrNull(3), scene)
            true
        }.onFailure { Log2.w("补全撤回场景失败：${it.message}") }.getOrDefault(false)

        if (!completed) return

        param.result = null
        if (RecallStore.record(msg.talker, msg.serverId)) {
            Log2.i("已保留自己撤回的消息：$msg")
        }
        ChatNotice.refresh(msg.talker, msg.serverId)
    }


    private fun restoreKeptSelfMessage(msg: MessageInfo) {
        val instance = msg.instance
        val flag = Refl.intField(instance, "F")
        if ((flag and 4) != 0 && setIntField(instance, "F", flag and 4.inv())) {
            Log2.d { "已清除自己撤回标记：msgId=${msg.localId}" }
        }
        runCatching {
            val serviceGet = Symbols.serviceGet ?: return@runCatching
            val serviceClass = Symbols.msgStorageServiceClass ?: return@runCatching
            val storageGetter = Symbols.msgStorageGetter ?: return@runCatching
            serviceGet.isAccessible = true
            storageGetter.isAccessible = true
            val service = serviceGet.invoke(null, serviceClass) ?: return@runCatching
            val storage = storageGetter.invoke(service) ?: return@runCatching
            val sync = findMessageSyncMethod(storage.javaClass, instance) ?: return@runCatching
            sync.isAccessible = true
            sync.invoke(storage, msg.localId, instance, true)
        }.onFailure { Log2.d { "同步自己撤回原消息失败：${it.message}" } }
    }

    private fun findMessageSyncMethod(storageClass: Class<*>, message: Any): java.lang.reflect.Method? {
        var c: Class<*>? = storageClass
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                val t = m.parameterTypes
                if (t.size != 3) continue
                if (t[0] != java.lang.Long.TYPE) continue
                if (!t[1].isInstance(message)) continue
                if (t[2] != java.lang.Boolean.TYPE && t[2] != java.lang.Boolean::class.java) continue
                if (m.returnType != Void.TYPE) continue
                return m
            }
            c = c.superclass
        }
        return null
    }

    private fun setIntField(obj: Any, name: String, value: Int): Boolean {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.setInt(obj, value)
                    true
                }.getOrDefault(false)
            }
            c = c.superclass
        }
        return false
    }

    private fun interfaceFieldOf(obj: Any, predicate: (Class<*>) -> Boolean): Field? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (predicate(f.type)) return f
            }
            c = c.superclass
        }
        return null
    }
}
