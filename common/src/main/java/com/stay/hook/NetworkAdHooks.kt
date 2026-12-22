package com.stay.hook

import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.ProtoTree
import com.stay.dex.Symbols
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

/**
 * Response tampering for WeChat article ads (cgiId 21909) and official
 * account feed ads (bizmsgresortv2 / getrecommendfeedsv2 / ...).
 * Ported from WeKit's RemoveArticleAds + RemoveOfficialAccountAds.
 */
object NetworkAdHooks {

    private const val TAG = "NetworkAds"

    private const val URI_BIZ_MSG_RESORT = "/cgi-bin/mmbiz-bin/timeline/bizmsgresortv2"
    private const val URI_RECOMMEND_FEEDS = "/cgi-bin/mmbiz-bin/timeline/getrecommendfeedsv2"
    private const val URI_BATCH_GET_MSG_LIST = "/cgi-bin/mmbiz-bin/batchgetmsglist"
    private const val URI_FINDER_ASYNC_LOAD = "/cgi-bin/micromsg-bin/finderbatchgetobjectasyncloadinfo"

    private val TARGET_URIS = setOf(
        URI_BIZ_MSG_RESORT,
        URI_RECOMMEND_FEEDS,
        URI_BATCH_GET_MSG_LIST,
        URI_FINDER_ASYNC_LOAD,
    )

    private val AD_ARRAY_KEYS = setOf("ad_slot_data", "advertisement_info", "no_ad_indicator_info")
    private const val AD_NUM_KEY = "advertisement_num"
    private const val AD_CHECK_KEY = "check_ad_resp"
    private const val AD_CARD_PREFIX = "ad_card"

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        val dispatch = Symbols.netDispatch
        val callback = Symbols.netCallbackClass
        if (dispatch == null || callback == null) {
            Log2.w("[$TAG] symbols missing: dispatch=$dispatch callback=$callback")
            return
        }
        runCatching {
            dispatch.isAccessible = true
            Hooks.hookMethod(
                dispatch,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.removeArticleAds() && !Prefs.removeOfficialAccountAds()) return
                        val req = param.args.getOrNull(1) ?: return
                        val original = param.args.getOrNull(2) ?: return
                        if (Proxy.isProxyClass(original.javaClass)) return
                        val uri = invokeNoArg(req, "getUri") as? String ?: "null"
                        val cgiId = (invokeNoArg(req, "getType") as? Number)?.toInt() ?: -1
                        val proxyLoader = callback.classLoader
                            ?: Core.hostClassLoader
                            ?: loader
                        val proxy = Proxy.newProxyInstance(
                            proxyLoader,
                            arrayOf(callback),
                        ) { _, method, args ->
                            when (method.name) {
                                "hashCode" -> original.hashCode()
                                "toString" -> original.toString()
                                "equals" -> original === args?.getOrNull(0)
                                "onGYNetEnd" -> {
                                    runCatching { tamperResponse(args, req, uri, cgiId) }
                                        .onFailure { Log2.w("[$TAG] tamper failed uri=$uri: ${it.message}") }
                                    invokeDelegate(original, method, args)
                                }
                                else -> invokeDelegate(original, method, args)
                            }
                        }
                        param.args[2] = proxy
                    }
                },
            )
            Log2.i(
                "[$TAG] installed dispatch=${dispatch.declaringClass.name}.${dispatch.name}, " +
                    "callback=${callback.name}",
            )
        }.onFailure { Log2.w("[$TAG] hook dispatch failed: ${it.message}") }
    }

    private fun invokeDelegate(target: Any, method: Method, args: Array<Any?>?): Any? {
        return try {
            method.invoke(target, *(args ?: emptyArray()))
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
    }

    private fun tamperResponse(args: Array<Any?>?, req: Any, uri: String, cgiId: Int) {
        if (!Prefs.removeArticleAds() && !Prefs.removeOfficialAccountAds()) return
        val resp = args?.getOrNull(4) ?: req

        val wxpBytes = invokeNoArg(resp, "getWXPRespData") as? ByteArray
        if (wxpBytes != null) {
            val tampered = tamper(uri, cgiId, wxpBytes) ?: return
            invokeWithArgs(resp, "setWXPRespData", tampered)
            Log2.i("[$TAG] tampered WXP response uri=$uri cgiId=$cgiId")
            return
        }

        val respWrapper = getField(resp, "b") ?: invokeNoArg(resp, "getRespObj") ?: return
        val respPb = getField(respWrapper, "a") ?: return
        val bytes = invokeNoArg(respPb, "toByteArray") as? ByteArray ?: return
        val tampered = tamper(uri, cgiId, bytes) ?: return
        if (invokeParseFrom(respPb, tampered)) {
            Log2.i("[$TAG] tampered response uri=$uri cgiId=$cgiId")
        }
    }

    private fun tamper(uri: String, cgiId: Int, respBytes: ByteArray): ByteArray? {
        if (Prefs.removeArticleAds() && cgiId == 21909) {
            tamperArticleAds(respBytes)?.let { return it }
        }
        if (Prefs.removeOfficialAccountAds() && uri in TARGET_URIS) {
            tamperOfficialAccountAds(respBytes, uri)?.let { return it }
        }
        return null
    }

    private fun tamperArticleAds(respBytes: ByteArray): ByteArray? {
        return runCatching {
            val data = ProtoTree.fromBytes(respBytes)
            val json = data.toJsonObject()
            val field2 = json.optJSONObject("2") ?: return null
            val adJsonStr = field2.optString("3")
            if (adJsonStr.isNullOrEmpty()) return null
            val adJson = JSONObject(adJsonStr)
            var modified = false
            for (key in AD_ARRAY_KEYS) {
                if (adJson.has(key)) {
                    adJson.put(key, JSONArray())
                    modified = true
                }
            }
            if (adJson.has(AD_NUM_KEY)) {
                adJson.put(AD_NUM_KEY, 0)
                modified = true
            }
            if (adJson.has(AD_CHECK_KEY)) {
                adJson.put(AD_CHECK_KEY, emptyCheckAdResp())
                modified = true
            }
            if (!modified) return null
            field2.put("3", adJson.toString())
            data.applyViewJson(json, true)
            data.toPacketBytes()
        }.onFailure {
            Log2.w("[$TAG] article tamper failed: ${it.message}")
        }.getOrNull()
    }

    private fun tamperOfficialAccountAds(respBytes: ByteArray, uri: String): ByteArray? {
        return runCatching {
            val data = ProtoTree.fromBytes(respBytes)
            val root = data.toJsonObject()
            var cleared = neutralizeEmbeddedAdJson(root)
            cleared += stripAdCreatives(root)
            if (cleared == 0) return null
            data.applyViewJson(root, true)
            Log2.i("[$TAG] official account ads cleared=$cleared uri=$uri")
            data.toPacketBytes()
        }.onFailure {
            Log2.w("[$TAG] official account tamper failed uri=$uri: ${it.message}")
        }.getOrNull()
    }

    private fun emptyCheckAdResp(): JSONObject = JSONObject().apply {
        put("aid", "0")
        put("del_aid", JSONArray())
        put("offline_aid", JSONArray())
        put("online_aid", JSONArray())
    }

    private fun neutralizeEmbeddedAdJson(node: Any?): Int {
        var count = 0
        when (node) {
            is JSONObject -> {
                val keys = ArrayList<String>()
                val iterator = node.keys()
                while (iterator.hasNext()) keys.add(iterator.next())
                for (key in keys) {
                    when (val value = node.opt(key)) {
                        is String -> {
                            val inner = value.asAdControlJsonOrNull()
                            if (inner != null && neutralizeAdKeys(inner)) {
                                node.put(key, inner.toString())
                                count++
                            }
                        }
                        else -> count += neutralizeEmbeddedAdJson(value)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) count += neutralizeEmbeddedAdJson(node.opt(i))
            }
            else -> Unit
        }
        return count
    }

    private fun String.asAdControlJsonOrNull(): JSONObject? {
        val text = trim()
        if (!text.startsWith("{") || !text.endsWith("}")) return null
        if (AD_ARRAY_KEYS.none { it in text } && AD_NUM_KEY !in text && AD_CHECK_KEY !in text) return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    private fun neutralizeAdKeys(json: JSONObject): Boolean {
        var modified = false
        for (key in AD_ARRAY_KEYS) {
            if (json.has(key)) {
                json.put(key, JSONArray())
                modified = true
            }
        }
        if (json.has(AD_NUM_KEY)) {
            json.put(AD_NUM_KEY, 0)
            modified = true
        }
        if (json.has(AD_CHECK_KEY)) {
            json.put(AD_CHECK_KEY, emptyCheckAdResp())
            modified = true
        }
        return modified
    }

    private fun stripAdCreatives(node: Any?): Int {
        var removed = 0
        when (node) {
            is JSONObject -> {
                val keys = ArrayList<String>()
                val iterator = node.keys()
                while (iterator.hasNext()) keys.add(iterator.next())
                for (key in keys) {
                    val value = node.opt(key)
                    if (isAdEntry(value)) {
                        node.remove(key)
                        removed++
                    } else {
                        removed += stripAdCreatives(value)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) removed += stripAdCreatives(node.opt(i))
                var i = 0
                while (i < node.length()) {
                    if (isAdEntry(node.opt(i))) {
                        node.remove(i)
                        removed++
                    } else {
                        i++
                    }
                }
            }
        }
        return removed
    }

    private fun isAdCreative(node: Any?): Boolean {
        val obj = node as? JSONObject ?: return false
        return (obj.opt("1") as? String)?.startsWith(AD_CARD_PREFIX) == true
    }

    private fun isAdEntry(node: Any?): Boolean {
        val obj = node as? JSONObject ?: return false
        val iterator = obj.keys()
        while (iterator.hasNext()) {
            val key = iterator.next()
            if (isAdCreative(obj.opt(key))) return true
        }
        return false
    }

    private fun getField(obj: Any, name: String): Any? {
        var current: Class<*>? = obj.javaClass
        while (current != null && current != Any::class.java) {
            val field: Field? = runCatching { current!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return runCatching { field.get(obj) }.getOrNull()
            }
            current = current.superclass
        }
        return null
    }

    private fun invokeNoArg(obj: Any, name: String): Any? {
        var current: Class<*>? = obj.javaClass
        while (current != null && current != Any::class.java) {
            val method = current.declaredMethods.firstOrNull {
                it.name == name && it.parameterTypes.isEmpty()
            }
            if (method != null) {
                method.isAccessible = true
                return runCatching { method.invoke(obj) }.getOrNull()
            }
            current = current.superclass
        }
        val method = runCatching { obj.javaClass.getMethod(name) }.getOrNull() ?: return null
        method.isAccessible = true
        return runCatching { method.invoke(obj) }.getOrNull()
    }

    private fun invokeWithArgs(obj: Any, name: String, vararg args: Any?): Any? {
        var current: Class<*>? = obj.javaClass
        while (current != null && current != Any::class.java) {
            val method = current.declaredMethods.firstOrNull {
                it.name == name && it.parameterTypes.size == args.size &&
                    it.parameterTypes.indices.all { index ->
                        args[index] == null || boxed(it.parameterTypes[index]).isInstance(args[index])
                    }
            }
            if (method != null) {
                method.isAccessible = true
                return runCatching { method.invoke(obj, *args) }.getOrNull()
            }
            current = current.superclass
        }
        val method = runCatching {
            obj.javaClass.methods.firstOrNull {
                it.name == name && it.parameterTypes.size == args.size &&
                    it.parameterTypes.indices.all { index ->
                        args[index] == null || boxed(it.parameterTypes[index]).isInstance(args[index])
                    }
            }
        }.getOrNull() ?: return null
        method.isAccessible = true
        return runCatching { method.invoke(obj, *args) }.getOrNull()
    }

    private fun invokeParseFrom(pbObj: Any, bytes: ByteArray): Boolean {
        var current: Class<*>? = pbObj.javaClass
        while (current != null && current != Any::class.java) {
            val method = current.declaredMethods.firstOrNull {
                it.name == "parseFrom" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == ByteArray::class.java
            }
            if (method != null) {
                method.isAccessible = true
                val receiver = if (Modifier.isStatic(method.modifiers)) null else pbObj
                return runCatching { method.invoke(receiver, bytes) }.isSuccess
            }
            current = current.superclass
        }
        val method = runCatching {
            pbObj.javaClass.methods.firstOrNull {
                it.name == "parseFrom" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == ByteArray::class.java
            }
        }.getOrNull() ?: return false
        method.isAccessible = true
        val receiver = if (Modifier.isStatic(method.modifiers)) null else pbObj
        return runCatching { method.invoke(receiver, bytes) }.isSuccess
    }

    private fun boxed(type: Class<*>): Class<*> = when (type) {
        java.lang.Boolean.TYPE -> java.lang.Boolean::class.java
        java.lang.Byte.TYPE -> java.lang.Byte::class.java
        java.lang.Short.TYPE -> java.lang.Short::class.java
        java.lang.Integer.TYPE -> java.lang.Integer::class.java
        java.lang.Long.TYPE -> java.lang.Long::class.java
        java.lang.Float.TYPE -> java.lang.Float::class.java
        java.lang.Double.TYPE -> java.lang.Double::class.java
        java.lang.Character.TYPE -> java.lang.Character::class.java
        else -> type
    }
}
