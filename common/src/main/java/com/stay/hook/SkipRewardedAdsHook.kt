package com.stay.hook

import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SkipRewardedAdsHook {

    private const val TAG = "SkipRewardedAds"
    private const val ID = "[A-Za-z_$][A-Za-z0-9_$]*"
    private val SDK_CANDIDATES = setOf(
        "WAAppAd.js",
        "WAGameAd.js",
        "WASplashAdFloatWindow.js",
        "WASplashadWorker.js",
        "WAGameDirectGameWorker.js",
        "WAPCAdapterAppIndex.js",
        "WAPCAdapterGameIndex.js",
        "WAGame.js",
        "app-ad.js",
        "app-ad",
        "WAAd.js",
        "WASdkAd.js",
    )
    private val REWARDED_TIME_RE = Regex("(\"rewardedTime\"\\s*:)\\s*-?\\d+")
    private val LIVE_DURATION_RE = Regex("(\"rewardedDuration\"\\s*:\\s*)\\d+")
    private val FIRST_FRAME_RE = Regex("($ID)=\"PLAYABLE_FIRST_FRAME_READY\"")
    private val REWARD_RE = Regex("($ID)=function\\(e,t=!1\\)\\{var a=$ID\\(this\\)")
    private val CLOSE_RE = Regex("($ID)=async function\\(e=0\\)\\{if\\($ID\\.call\\(this\\)\\)throw")
    private val MB_CHANNEL_RE = Regex("\\.mb=new $ID\\(")
    private val BROWSE_FN_RE = Regex("($ID)=function\\(\\)\\{")

    private val hookedDirectClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedWorkerClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedBridgeClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedInjectorMethods = ConcurrentHashMap.newKeySet<Method>()
    private val hookedReaderClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedTextClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedSplashClasses = ConcurrentHashMap.newKeySet<Class<*>>()

    fun install(loader: ClassLoader) {
        runCatching { hookNewScriptLoaders(loader) }
            .onFailure { Log2.w("[$TAG] text loaders failed: ${it.message}") }
        runCatching { hookDirectAdConfig(loader) }
            .onFailure { Log2.w("[$TAG] direct config failed: ${it.message}") }
        runCatching { hookWorkerMessages(loader) }
            .onFailure { Log2.w("[$TAG] worker hook failed: ${it.message}") }
        runCatching { hookBridge(loader) }
            .onFailure { Log2.w("[$TAG] bridge hook failed: ${it.message}") }
        runCatching { hookInjector(loader) }
            .onFailure { Log2.w("[$TAG] injector hook failed: ${it.message}") }
        runCatching { hookReaders(loader) }
            .onFailure { Log2.w("[$TAG] reader hook failed: ${it.message}") }
        runCatching { hookSplash(loader) }
            .onFailure { Log2.w("[$TAG] splash hook failed: ${it.message}") }
    }

    private fun hookDirectAdConfig(loader: ClassLoader) {
        val cfg = findClass(loader, "com.tencent.mm.plugin.appbrand.config.AppBrandInitConfigWC") ?: return
        if (!hookedDirectClasses.add(cfg)) return
        val count = hookAllConstructors(cfg, object : HookCallback() {
            override fun afterHookedMethod(param: HookParam) {
                if (!Prefs.skipRewardedAds()) return
                val target = param.thisObject ?: return
                val ref = getField(target, "F") ?: return
                mutateDirectReferrer(ref)
            }
        })
        if (count == 0) hookedDirectClasses.remove(cfg)
    }

    private fun mutateDirectReferrer(ref: Any) {
        for (name in listOf("g", "f")) {
            runCatching {
                val raw = getField(ref, name) as? String ?: return@runCatching
                if (!raw.contains("directGameInfo")) return@runCatching
                val root = JSONObject(raw)
                val direct = root.optJSONObject("directGameInfo") ?: return@runCatching
                val from = direct.optJSONObject("fromInfo") ?: return@runCatching
                from.put("rewardedTime", 1)
                setField(ref, name, root.toString())
            }
        }
    }

    private fun hookWorkerMessages(loader: ClassLoader) {
        val worker = findClass(loader, "com.tencent.mm.plugin.appbrand.wa") ?: return
        if (!hookedWorkerClasses.add(worker)) return
        val count = hookAllMethods(worker, "postMsgToWorker", object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) {
                if (!Prefs.skipRewardedAds()) return
                for (i in param.args.indices) {
                    val raw = param.args[i] as? String ?: continue
                    if (!raw.contains("directGameInfo")) continue
                    val changed = REWARDED_TIME_RE.replace(raw) { "${it.groupValues[1]}1" }
                    if (changed != raw) param.args[i] = changed
                }
            }
        })
        if (count == 0) hookedWorkerClasses.remove(worker)
    }

    private fun hookBridge(loader: ClassLoader) {
        val bridge = findClass(loader, "com.tencent.mm.appbrand.commonjni.AppBrandJsBridgeBinding") ?: return
        if (!hookedBridgeClasses.add(bridge)) return
        var count = 0
        count += hookAllMethods(bridge, "subscribeHandler", object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) {
                if (!Prefs.skipRewardedAds()) return
                if (param.args.size < 2) return
                val type = param.args[0] as? String ?: return
                val raw = param.args[1] as? String ?: return
                when (type) {
                    "mbAd_MbRewardAd_OnClose" -> param.args[1] = forceJsonReward(raw, "data")
                    "mbAd_MbRewardAd_UpdateVideoState" -> param.args[1] = forceVideoReward(raw)
                }
            }
        })
        count += hookAllMethods(bridge, "invokeCallbackHandler", object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) {
                if (!Prefs.skipRewardedAds()) return
                for (i in param.args.indices) {
                    val raw = param.args[i] as? String ?: continue
                    if (!raw.contains("private_openChannelsLive")) continue
                    val changed = LIVE_DURATION_RE.replace(raw) { "${it.groupValues[1]}999999" }
                    if (changed != raw) param.args[i] = changed
                }
            }
        })
        if (count == 0) hookedBridgeClasses.remove(bridge)
    }

    private fun forceJsonReward(raw: String, field: String): String {
        return runCatching {
            val root = JSONObject(raw)
            val target = root.optJSONObject(field) ?: root
            target.put("isEnded", true)
            target.put("isRewarded", true)
            root.toString()
        }.getOrDefault(raw)
    }

    private fun forceVideoReward(raw: String): String {
        return runCatching {
            val root = JSONObject(raw)
            val target = root.optJSONObject("videoState") ?: root
            target.put("isRewarded", true)
            target.put("isEnded", true)
            root.toString()
        }.getOrDefault(raw)
    }

    private fun hookInjector(loader: ClassLoader) {
        val cls = findClass(loader, "ps1.b3") ?: return
        for (method in cls.declaredMethods) {
            if (method.name != "h" || method.parameterTypes.size != 9) continue
            if (hookedInjectorMethods.contains(method)) continue
            val applied = hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.skipRewardedAds()) return
                    if (param.args.size < 9) return
                    val path = param.args[2] as? String ?: return
                    if (!isSdkCandidate(path)) return
                    val script = param.args[6] as? String ?: return
                    val patched = patchAdSdk(path, script)
                    if (patched != script) param.args[6] = patched
                }
            })
            if (applied > 0) hookedInjectorMethods.add(method)
        }
    }

    private fun hookReaders(loader: ClassLoader) {
        for (name in listOf(
            "com.tencent.mm.plugin.appbrand.appcache.AssetReader",
            "com.tencent.mm.plugin.appbrand.appcache.WxaCommLibRuntimeReader\$PkgReader",
        )) {
            val cls = findClass(loader, name) ?: continue
            if (!hookedReaderClasses.add(cls)) continue
            val count = hookAllMethods(cls, "t", object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.skipRewardedAds()) return
                    val path = param.args.getOrNull(0) as? String ?: return
                    if (!isSdkCandidate(path)) return
                    param.result = null
                }
            })
            if (count == 0) hookedReaderClasses.remove(cls)
        }
    }

    private fun hookNewScriptLoaders(loader: ClassLoader) {
        for (name in listOf(
            "os1.f",
            "com.tencent.mm.plugin.appbrand.appcache.AbsReader",
        )) {
            val cls = findClass(loader, name) ?: continue
            installTextHooks(cls)
        }
    }

    private fun installTextHooks(cls: Class<*>) {
        if (!hookedTextClasses.add(cls)) return
        val name = cls.name
        val count = when (name) {
            "os1.f" -> hookAllMethods(cls, "f", object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.skipRewardedAds()) return
                    val path = param.args.getOrNull(0) as? String ?: return
                    if (!isSdkCandidate(path)) return
                    val content = param.result as? String ?: return
                    val patched = patchAdSdk(path, content)
                    if (patched != content) param.result = patched
                }
            })
            "com.tencent.mm.plugin.appbrand.appcache.AbsReader" -> hookAllMethods(cls, "n", object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.skipRewardedAds()) return
                    val path = param.args.getOrNull(0) as? String ?: return
                    if (!isSdkCandidate(path)) return
                    val content = param.result as? String ?: return
                    val patched = patchAdSdk(path, content)
                    if (patched != content) param.result = patched
                }
            })
            else -> 0
        }
        if (count == 0) hookedTextClasses.remove(cls)
    }

    private fun hookSplash(loader: ClassLoader) {
        findClass(loader, "ze1.j")?.let { cls ->
            if (hookedSplashClasses.add(cls)) {
                val count = hookAllMethods(cls, "a", object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.skipRewardedAds()) return
                        if (param.args.size != 1) return
                        val arg = param.args[0] ?: return
                        if (arg.javaClass.name.endsWith("AppBrandInitConfigWC")) {
                            param.result = false
                        }
                    }
                })
                if (count == 0) hookedSplashClasses.remove(cls)
            }
        }
        findClass(loader, "com.tencent.mm.plugin.appbrand.h7")?.let { cls ->
            if (hookedSplashClasses.add(cls)) {
                val count = hookAllMethods(cls, "S2", object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.skipRewardedAds()) return
                        param.result = false
                    }
                })
                if (count == 0) hookedSplashClasses.remove(cls)
            }
        }
        findClass(loader, "com.tencent.mm.plugin.appbrand.ad.ui.AppBrandAdUI")?.let { cls ->
            if (hookedSplashClasses.add(cls)) {
                val count = hookAllMethods(cls, "onCreate", object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.skipRewardedAds()) return
                        val target = param.thisObject ?: return
                        runCatching { target.javaClass.getMethod("finish").invoke(target) }
                    }
                })
                if (count == 0) hookedSplashClasses.remove(cls)
            }
        }
    }

    private fun isSdkCandidate(path: String): Boolean {
        val name = path.substringAfterLast('/')
        if (name in SDK_CANDIDATES) return true
        if (!name.startsWith("WA") || !name.endsWith(".js")) return false
        return name.lowercase(Locale.ROOT).contains("ad")
    }

    private fun patchAdSdk(path: String, content: String): String {
        return runCatching {
            var out = content
            out = patchDirectAd(path, out)
            out = patchLiveAd(path, out)
            out = patchBrowseRewardTime(path, out)
            val first = FIRST_FRAME_RE.find(out) ?: return out
            val ox = first.groupValues[1]
            val reward = findRewardSetter(out) ?: return out
            val close = findCloseFlow(out) ?: return out
            if (!hasMbChannel(out)) return out
            val skip = buildSkip(reward, close)
            val needle = listOf(
                "emitter.emit($ox);break;",
                "emitter.emit(\"$ox\");break;",
            ).firstOrNull { out.contains(it) } ?: return out
            val replacement = needle.substring(0, needle.length - 7) + "," + skip + ";break;"
            out = out.replace(needle, replacement)
            out
        }.getOrDefault(content)
    }

    private fun patchDirectAd(path: String, content: String): String {
        var out = content
        val countdown = "if(s<a){var l=Math.ceil((a-s)/5);t.emitter.emit(Q,l),xa.call(this,l)}else"
        if (out.contains(countdown)) {
            out = out.replace(
                countdown,
                "if(0&&s<a){var l=Math.ceil((a-s)/5);t.emitter.emit(Q,l),xa.call(this,l)}else",
            )
        }
        val expose = "case\"DirectAdViewExpose\":n.adReady=!0,n.adReadyTimer&&(clearTimeout(n.adReadyTimer),n.adReadyTimer=null),(0,u.updateDirectAdStatus)({status:r.DirectStatus.InMask,isInMask:!0});break;"
        if (out.contains(expose)) {
            out = out.replace(
                expose,
                expose.substring(0, expose.length - 7) + ";this._settleReward();break;",
            )
        }
        val workerConfig = "r.onReady((()=>{u.postMsgToWorker(m,{__cmd__:\"updateWxConfigInfo\""
        if (out.contains(workerConfig)) {
            val inject = "try{var _wt=r?.appLaunchInfo?.referrerInfo?.privateExtraData?.directGameInfo?.fromInfo;if(_wt)_wt.rewardedTime=1;}catch(_e){}"
            out = out.replace(
                workerConfig,
                "r.onReady((()=>{" + inject + "u.postMsgToWorker(m,{__cmd__:\"updateWxConfigInfo\"",
            )
        }
        return out
    }

    private fun patchLiveAd(path: String, content: String): String {
        return runCatching {
            if (content.contains("_liveFake")) return content
            val anchor = "rewardTime:h,productId:u,...g})=>{"
            val wg = anchor + "_s(\"private_openChannelsLive\",{feedId:"
            val wa = anchor + "By(\"private_openChannelsLive\",{feedId:"
            val fake = "if(h){var _liveFake={errMsg:\"private_openChannelsLive:ok\",rewardedDuration:999999,feedbackInfo:[],closeType:1};"
            if (content.contains(wg)) {
                val replacement = anchor + fake +
                    "bs(_liveFake,\"private_openChannelsLive\",{success:e,fail:t,complete:a});return;}" +
                    "_s(\"private_openChannelsLive\",{feedId:"
                return content.replace(wg, replacement)
            }
            if (content.contains(wa)) {
                val replacement = anchor + fake +
                    "\$y(_liveFake,\"private_openChannelsLive\",{success:e,fail:t,complete:a});return;}" +
                    "By(\"private_openChannelsLive\",{feedId:"
                return content.replace(wa, replacement)
            }
            content
        }.getOrDefault(content)
    }

    private fun patchBrowseRewardTime(path: String, content: String): String {
        return runCatching {
            val name = path.substringAfterLast('/')
            if (name != "WAAppAd.js" && name != "WAGameAd.js") return content
            val marker = "widget_gray_reward_page_channels_feed_countdown"
            val edits = ArrayList<Pair<Int, Int>>()
            for (match in BROWSE_FN_RE.findAll(content)) {
                val brace = match.range.last
                var depth = 0
                var end = -1
                var inStr: Char? = null
                var escaped = false
                for (i in brace until content.length) {
                    val ch = content[i]
                    if (escaped) {
                        escaped = false
                        continue
                    }
                    if (ch == '\\') {
                        escaped = true
                        continue
                    }
                    if (inStr != null) {
                        if (ch == inStr) inStr = null
                        continue
                    }
                    if (ch == '"' || ch == '\'' || ch == '`') {
                        inStr = ch
                        continue
                    }
                    if (ch == '{') depth++
                    else if (ch == '}') {
                        depth--
                        if (depth == 0) {
                            end = i
                            break
                        }
                    }
                }
                if (end < 0) continue
                val body = content.substring(brace + 1, end)
                if (body.contains(marker) && body.contains("return 15")) {
                    edits += (brace + 1) to end
                }
            }
            var out = content
            for ((start, end) in edits.sortedByDescending { it.first }) {
                out = out.substring(0, start) + "return 0;" + out.substring(end)
            }
            out
        }.getOrDefault(content)
    }

    private fun findRewardSetter(content: String): String? {
        for (match in REWARD_RE.findAll(content)) {
            val end = minOf(content.length, match.range.last + 1 + 400)
            val frag = content.substring(match.range.last + 1, end)
            if (frag.contains("isRewarded=!0") && frag.contains("countDown")) return match.groupValues[1]
        }
        return null
    }

    private fun findCloseFlow(content: String): String? {
        for (match in CLOSE_RE.findAll(content)) {
            val end = minOf(content.length, match.range.last + 1 + 6000)
            val frag = content.substring(match.range.last + 1, end)
            if (frag.contains("lastAdIsEnded")) return match.groupValues[1]
        }
        return null
    }

    private fun hasMbChannel(content: String): Boolean =
        MB_CHANNEL_RE.containsMatchIn(content) && content.contains(".mbId")

    private fun buildSkip(reward: String, close: String): String {
        val key = "__wxad_" + java.lang.Long.toHexString(
            System.nanoTime() xor (System.currentTimeMillis() shl 20),
        )
        return "setTimeout((()=>{try{var w=globalThis;var g=w['" + key + "']=w['" + key + "']||{};" +
            "var q=t.mb;if(q&&q.mbId){var id=t.adProxy?.data?.traceid;" +
            "if(!id){id='x'+Date.now()+'_'+Math.random();}" +
            "if(!g[id]){g[id]=1;" +
            "t.isEnded=!0," +
            reward + ".call(this,0,!0),Promise.resolve(" + close + ".call(this)).catch(function(){})," +
            "Promise.resolve(q.destroy()).catch(function(){}).then(function(){try{if(t.mb===q)t.mb=null}catch(_){}})" +
            "}}}catch(_){}}),200)"
    }

    private fun findClass(loader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    private fun hookAllMethods(cls: Class<*>, name: String, callback: HookCallback): Int {
        var count = 0
        for (method in cls.declaredMethods) {
            if (method.name == name) count += hookMethod(method, callback)
        }
        return count
    }

    private fun hookAllConstructors(cls: Class<*>, callback: HookCallback): Int {
        var count = 0
        for (ctor in cls.declaredConstructors) count += hookConstructor(ctor, callback)
        return count
    }

    private fun hookMethod(method: Method, callback: HookCallback): Int = runCatching {
        method.isAccessible = true
        Hooks.hookMethod(method, callback)
        1
    }.getOrDefault(0)

    private fun hookConstructor(ctor: Constructor<*>, callback: HookCallback): Int = runCatching {
        ctor.isAccessible = true
        Hooks.hookMethod(ctor, callback)
        1
    }.getOrDefault(0)

    private fun findField(cls: Class<*>, name: String): Field? {
        var current: Class<*>? = cls
        while (current != null && current != Any::class.java) {
            val field = runCatching { current!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                runCatching { field.isAccessible = true }
                return field
            }
            current = current.superclass
        }
        return null
    }

    private fun getField(target: Any, name: String): Any? =
        runCatching { findField(target.javaClass, name)?.get(target) }.getOrNull()

    private fun setField(target: Any, name: String, value: Any?) {
        runCatching { findField(target.javaClass, name)?.set(target, value) }
    }
}
