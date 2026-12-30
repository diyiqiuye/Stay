package com.stay.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import com.stay.dex.DexKitLoader
import com.stay.dex.Symbols
import org.luckypray.dexkit.DexKitBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap

object ForwardMessagesHook {

    private const val TAG = "ForwardMessages"
    private const val MENU_ID = 777020
    private const val MENU_TEXT = "转发"
    private const val REQ_SELECT_TARGETS = 777021
    private const val FORWARD_INTERVAL_MS = 500L

    private const val TYPE_TEXT = 1
    private const val TYPE_IMAGE = 3
    private const val TYPE_VOICE = 34
    private const val TYPE_STICKER = 47
    private const val TYPE_SO_GOU_EMOJI = 1048625
    private const val TYPE_QUOTE = 822083633

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var installed = false

    @Volatile
    private var currentView: WeakReference<View>? = null

    @Volatile
    private var currentActivity: WeakReference<Activity>? = null

    @Volatile
    private var pendingItems: List<ForwardItem> = emptyList()

    @Volatile
    private var selfWxIdCache: String? = null

    private data class ForwardItem(
        val talker: String,
        val typeCode: Int,
        val content: String,
        val imagePath: String,
        val native: Any,
    ) {
        companion object {
            fun from(info: MessageInfo): ForwardItem = ForwardItem(
                talker = info.talker,
                typeCode = info.typeCode,
                content = info.content,
                imagePath = info.imagePath,
                native = info.instance,
            )
        }
    }

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        trackActivity()
        hookActivityResult(loader)
        if (!DexKitLoader.ensureLoaded()) {
            Log2.w("[$TAG] DexKit 不可用，跳过菜单 hook")
            return
        }
        val bridge = DexKit.get(loader) ?: run { Log2.w("[$TAG] DexKit 不可用"); return }
        try {
            hookSingleMenu(loader, bridge)
            hookMultiMenu(loader, bridge)
        } catch (t: Throwable) {
            Log2.w("[$TAG] 转发消息 hook 安装异常：${t.message}", t)
        }
    }

    private fun trackActivity() {
        val app = com.stay.core.Core.app ?: return
        runCatching {
            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityResumed(activity: Activity) {
                    currentActivity = WeakReference(activity)
                }
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    if (currentActivity?.get() === activity) currentActivity = null
                }
            })
        }
    }

    private fun hookSingleMenu(loader: ClassLoader, bridge: DexKitBridge) {
        val create = runCatching {
            bridge.findMethod {
                matcher {
                    usingEqStrings("MicroMsg.ChattingItem", "msg is null!")
                }
            }.firstOrNull()
        }.getOrNull()
        val select = runCatching {
            bridge.findMethod {
                matcher {
                    usingEqStrings("MicroMsg.ChattingItem", "context item select failed, null dataTag")
                }
            }.firstOrNull()
        }.getOrNull()
        val createMethod = create?.let { resolve(loader, it) }
        val selectMethod = select?.let { resolve(loader, it) }
        if (createMethod != null) {
            runCatching {
                Hooks.hookMethod(createMethod, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.forwardMessagesEnabled()) return
                        runCatching {
                            val menu = param.args.getOrNull(0) ?: return
                            val view = param.args.getOrNull(1) as? View ?: return
                            if (nativeMessageFromTag(view.tag) == null) return
                            currentView = WeakReference(view)
                            addMenuItem(menu, view)
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook 单消息菜单创建失败：${it.message}") }
        }
        if (selectMethod != null) {
            runCatching {
                Hooks.hookMethod(selectMethod, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.forwardMessagesEnabled()) return
                        val item = param.args.getOrNull(0) as? MenuItem ?: return
                        if (item.itemId != MENU_ID) return
                        runCatching {
                            val view = currentView?.get()
                            val native = view?.let { nativeMessageFromTag(it.tag) }
                            currentView = null
                            if (native == null) return
                            val activity = view?.context?.let(::findActivity) ?: currentActivity?.get() ?: return
                            openSelector(activity, listOf(ForwardItem.from(MessageInfo(native))))
                            suppressResult(param)
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook 单消息菜单点击失败：${it.message}") }
        }
    }

    private fun hookMultiMenu(loader: ClassLoader, bridge: DexKitBridge) {
        val create = runCatching {
            bridge.findMethod {
                searchPackages("com.tencent.mm.ui.chatting.component")
                matcher {
                    name = "onCreateMMMenu"
                    returnType = "void"
                    addInvoke {
                        declaredClass = "com.tencent.wework.api.WWAPIFactory"
                    }
                }
            }.firstOrNull()
        }.getOrNull()
        val click = runCatching {
            bridge.findMethod {
                searchPackages("com.tencent.mm.ui.chatting.component")
                matcher {
                    name = "onMMMenuItemSelected"
                    paramTypes("android.view.MenuItem", "int")
                    returnType = "void"
                    usingEqStrings("MicroMsg.ChattingForwardMultiMsgLogic", "sendMultiMsg fromTalker:")
                }
            }.firstOrNull()
        }.getOrNull()
        val createMethod = create?.let { resolve(loader, it) }
        val clickMethod = click?.let { resolve(loader, it) }
        if (createMethod != null) {
            runCatching {
                Hooks.hookMethod(createMethod, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.forwardMessagesEnabled()) return
                        runCatching {
                            val menu = param.args.getOrNull(0) ?: return
                            val view = (param.thisObject as? View)
                                ?: findViewInObject(param.thisObject)
                                ?: currentActivity?.get()?.window?.decorView
                                ?: return
                            addMenuItem(menu, view)
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook 多选菜单创建失败：${it.message}") }
        }
        if (clickMethod != null) {
            runCatching {
                Hooks.hookMethod(clickMethod, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.forwardMessagesEnabled()) return
                        val item = param.args.getOrNull(0) as? MenuItem ?: return
                        if (item.itemId != MENU_ID) return
                        runCatching {
                            val natives = resolveSelectedMessages(param.thisObject)
                            if (natives.isEmpty()) {
                                toast("没有选中消息")
                                return
                            }
                            val activity = currentActivity?.get() ?: return
                            openSelector(activity, natives.map { ForwardItem.from(MessageInfo(it)) })
                            suppressResult(param)
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook 多选菜单点击失败：${it.message}") }
        }
    }

    private fun addMenuItem(menu: Any, view: View) {
        val icon = runCatching { view.context.getDrawable(android.R.drawable.ic_menu_share) }.getOrNull()
        val added = runCatching { (menu as? Menu)?.add(0, MENU_ID, 0, MENU_TEXT) }.getOrNull()
        if (added != null) {
            runCatching { added.setIcon(icon) }
            return
        }
        runCatching {
            val methods = menu.javaClass.methods.filter {
                (it.parameterTypes.size == 2 || it.parameterTypes.size == 3) &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    CharSequence::class.java.isAssignableFrom(it.parameterTypes[1])
            }
            val three = methods.filter { it.parameterTypes.size == 3 }
                .sortedByDescending { android.graphics.drawable.Drawable::class.java.isAssignableFrom(it.parameterTypes[2]) }
                .firstOrNull()
            if (three != null) {
                three.invoke(menu, MENU_ID, MENU_TEXT, icon)
            } else {
                methods.firstOrNull()?.invoke(menu, MENU_ID, MENU_TEXT)
            }
        }
    }

    private fun suppressResult(param: HookParam) {
        val method = param.method as? Method ?: return
        if (method.returnType == Void.TYPE) param.result = null
    }

    private fun openSelector(activity: Activity, items: List<ForwardItem>) {
        if (items.isEmpty()) return
        pendingItems = items
        runCatching {
            val intent = Intent().apply {
                setClassName(activity.packageName, "com.tencent.mm.ui.transmit.SelectConversationUI")
                putExtra("Select_Conv_Type", 35)
                putExtra("select_is_ret", true)
                putExtra("mutil_select_is_ret", true)
                putExtra("scene_from", 0)
            }
            activity.startActivityForResult(intent, REQ_SELECT_TARGETS)
        }.onFailure {
            pendingItems = emptyList()
            Log2.w("[$TAG] 打开原生选择器失败：${it.message}")
            toast("打开选择器失败")
        }
    }

    private fun hookActivityResult(loader: ClassLoader) {
        val activityClass = runCatching { Class.forName("android.app.Activity", false, loader) }.getOrNull() ?: return
        val method = activityClass.declaredMethods.firstOrNull {
            it.name == "onActivityResult" && it.parameterTypes.size == 3
        } ?: return
        runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    val requestCode = param.args.getOrNull(0) as? Int ?: return
                    if (requestCode != REQ_SELECT_TARGETS) return
                    val resultCode = param.args.getOrNull(1) as? Int ?: return
                    val items = pendingItems
                    pendingItems = emptyList()
                    if (resultCode != Activity.RESULT_OK || items.isEmpty()) return
                    val data = param.args.getOrNull(2) as? Intent ?: return
                    val raw = data.getStringExtra("Select_Contact")
                        ?: data.getStringExtra("Select_Conv_User")
                        ?: return
                    val targets = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    if (targets.isEmpty()) return
                    val activity = param.thisObject as? Activity ?: currentActivity?.get() ?: return
                    forwardAsync(activity.applicationContext, targets, items)
                }
            })
        }.onFailure { Log2.w("[$TAG] hook onActivityResult 失败：${it.message}") }
    }

    private fun forwardAsync(context: Context, targets: List<String>, items: List<ForwardItem>) {
        val total = targets.size * items.size
        toast("正在转发 ${items.size} 条消息到 ${targets.size} 个对象…")
        Thread({
            var success = 0
            var done = 0
            for (target in targets) {
                for (item in items) {
                    val ok = runCatching { sendTo(target, item) }.getOrElse {
                        Log2.w("[$TAG] 转发到 $target 失败（type=${item.typeCode}）：${it.message}")
                        false
                    }
                    if (ok) success++
                    done++
                    if (done < total) {
                        runCatching { Thread.sleep(FORWARD_INTERVAL_MS) }
                    }
                }
            }
            val finalSuccess = success
            mainHandler.post {
                runCatching {
                    Toast.makeText(
                        context,
                        if (finalSuccess == total) "转发完成：$finalSuccess/$total" else "转发完成（部分失败）：$finalSuccess/$total",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }, "Stay-ForwardMessages").apply {
            isDaemon = true
            start()
        }
    }

    private fun sendTo(toUser: String, item: ForwardItem): Boolean {
        return when (item.typeCode) {
            TYPE_TEXT -> sendText(toUser, actualText(item))
            TYPE_QUOTE -> {
                val title = extractXmlTag(item.content, "title")
                if (title.isBlank()) false else sendText(toUser, title)
            }
            TYPE_IMAGE -> sendImage(toUser, item)
            TYPE_VOICE -> VoiceForwardHook.forwardVoiceTo(
                toUser,
                item.imagePath,
                VoiceForwardHook.voiceDurationMs(item.native),
            )
            TYPE_STICKER, TYPE_SO_GOU_EMOJI -> sendEmoji(toUser, item)
            else -> {
                Log2.w("[$TAG] 暂不支持转发类型 ${item.typeCode}")
                false
            }
        }
    }

    private fun actualText(item: ForwardItem): String {
        var text = item.content
        if (item.talker.endsWith("@chatroom")) {
            val match = Regex("^[^:\\n]+:\\n").find(text)
            if (match != null) text = text.substring(match.range.last + 1)
        }
        return text
    }

    internal fun sendTextMessage(toUser: String, text: String): Boolean = sendText(toUser, text)

    private fun sendText(toUser: String, text: String): Boolean {
        val paramClass = Symbols.sendMsgParamClass
        val factory = Symbols.sendMsgParamFactory
        if (paramClass != null && factory != null) {
            return runCatching { sendTextNative(paramClass, factory, toUser, text) }
                .onFailure { Log2.w("[$TAG] sendText(native) failed: ${it.message}") }
                .getOrDefault(false)
        }
        Log2.w("[$TAG] sendText: native send entry unresolved")
        val ctor = Symbols.sendMsgCtor ?: run {
            Log2.w("[$TAG] sendText: NetSceneSendMsg 构造器未解析")
            return false
        }
        val args = buildSendMsgArgs(ctor, toUser, text) ?: return false
        return runCatching {
            ctor.isAccessible = true
            val scene = ctor.newInstance(*args)
            val queueGetter = Symbols.netQueueGetter ?: return false
            val enqueue = Symbols.netQueueEnqueue ?: return false
            queueGetter.isAccessible = true
            enqueue.isAccessible = true
            val queue = queueGetter.invoke(null) ?: return false
            enqueue.invoke(queue, scene) as? Boolean ?: false
        }.onFailure { Log2.w("[$TAG] sendText 失败：${it.message}") }.getOrDefault(false)
    }

    private fun sendTextNative(s1Class: Class<*>, factory: Method, toUser: String, text: String): Boolean {
        factory.isAccessible = true
        val params = factory.invoke(null, toUser) ?: return false
        val special = isSpecialTalker(toUser)
        if (!setDeclaredField(params, "d", text)) {
            Log2.w("[$TAG] sendText native: s1 content field missing")
            return false
        }
        if (!setDeclaredField(params, "e", 1)) {
            Log2.w("[$TAG] sendText native: s1 type field missing")
            return false
        }
        if (!setDeclaredField(params, "f", 0)) {
            Log2.w("[$TAG] sendText native: s1 flag field missing")
            return false
        }
        if (!setDeclaredField(params, "i", if (special) 4 else 0)) {
            Log2.w("[$TAG] sendText native: s1 mode field missing")
            return false
        }
        return if (special) {
            val create = s1Class.declaredMethods.firstOrNull { m ->
                m.parameterCount == 0 && m.returnType != Void.TYPE &&
                    m.returnType != String::class.java && !m.returnType.isPrimitive
            } ?: error("s1 create method not found")
            create.isAccessible = true
            val wrapper = create.invoke(params) ?: error("scene wrapper null")
            val enqueue = wrapper.javaClass.declaredMethods.firstOrNull { m ->
                m.parameterCount == 0 &&
                    (m.returnType == Boolean::class.javaPrimitiveType || m.returnType == java.lang.Boolean::class.java)
            } ?: error("scene enqueue method not found")
            enqueue.isAccessible = true
            (enqueue.invoke(wrapper) as? Boolean) ?: false
        } else {
            val execute = s1Class.declaredMethods.firstOrNull { m ->
                m.parameterCount == 0 && m.returnType == Void.TYPE
            } ?: error("s1 execute method not found")
            execute.isAccessible = true
            execute.invoke(params)
            true
        }
    }

    private fun setDeclaredField(target: Any, name: String, value: Any?): Boolean {
        val field = target.javaClass.declaredFields.firstOrNull { it.name == name } ?: return false
        field.isAccessible = true
        field.set(target, value)
        return true
    }

    private fun isSpecialTalker(talker: String): Boolean {
        val lower = talker.lowercase()
        return lower.endsWith("@weclaw") ||
            lower.endsWith("@findermsg") ||
            lower.endsWith("@gamelifesess") ||
            lower.endsWith("@status") ||
            lower.endsWith("@bizfansmsg") ||
            lower.endsWith("@picfansmsg") ||
            lower.endsWith("@bizfansb2bmsg") ||
            lower.endsWith("@picfansb2bmsg") ||
            lower.endsWith("@zhugemsg") ||
            lower.endsWith("@zhugepublic") ||
            lower.endsWith("@zhugeprivate")
    }

    private fun buildSendMsgArgs(ctor: Constructor<*>, toUser: String, content: String): Array<Any?>? {
        val types = ctor.parameterTypes
        if (types.size < 5) return null
        val args = arrayOfNulls<Any?>(types.size)
        for (i in types.indices) {
            val t = types[i]
            args[i] = when {
                t == String::class.java -> when (i) {
                    0 -> toUser
                    1 -> content
                    else -> null
                }
                t == Int::class.javaPrimitiveType || t == Integer::class.java -> if (i == 2) 1 else 0
                t == Long::class.javaPrimitiveType || t == java.lang.Long::class.java -> 0L
                t == Boolean::class.javaPrimitiveType || t == java.lang.Boolean::class.java -> false
                t == Byte::class.javaPrimitiveType || t == java.lang.Byte::class.java -> 0.toByte()
                t == Char::class.javaPrimitiveType || t == Character::class.java -> '\u0000'
                else -> null
            }
        }
        return args
    }

    private fun sendImage(toUser: String, item: ForwardItem): Boolean {
        val md5 = imageMd5(item.native)
        if (md5.isNullOrBlank()) {
            Log2.w("[$TAG] sendImage: 取不到图片 MD5")
            return false
        }
        val sendMethod = Symbols.imgSend ?: run {
            Log2.w("[$TAG] sendImage: imgSend 未解析")
            return false
        }
        return runCatching {
            val paramsClass = sendMethod.parameterTypes[0]
            val ctor = paramsClass.declaredConstructors.firstOrNull { c ->
                c.parameterTypes.size == 5 &&
                    c.parameterTypes[0] == String::class.java &&
                    c.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    c.parameterTypes[2] == String::class.java &&
                    c.parameterTypes[3] == String::class.java
            } ?: run {
                Log2.w("[$TAG] sendImage: 图片参数构造器不匹配 ${paramsClass.name}")
                return false
            }
            ctor.isAccessible = true
            val crossClass = ctor.parameterTypes[4]
            val cross = runCatching {
                crossClass.getDeclaredConstructor().also { it.isAccessible = true }.newInstance()
            }.getOrNull() ?: run {
                Log2.w("[$TAG] sendImage: 无法创建 crossParams ${crossClass.name}")
                return false
            }
            val self = selfWxId()
            val params = ctor.newInstance(md5, 1, self, toUser, cross)
            val serviceGet = Symbols.serviceGet ?: return false
            serviceGet.isAccessible = true
            val service = serviceGet.invoke(null, sendMethod.declaringClass) ?: run {
                Log2.w("[$TAG] sendImage: 取不到图片服务实例 ${sendMethod.declaringClass.name}")
                return false
            }
            sendMethod.isAccessible = true
            sendMethod.invoke(service, params)
            true
        }.onFailure { Log2.w("[$TAG] sendImage 失败：${it.message}") }.getOrDefault(false)
    }

    private fun imageMd5(nativeMessage: Any): String? {
        val getter = Symbols.imgStorageGetter ?: return null
        val md5Method = Symbols.imgMd5 ?: return null
        return runCatching {
            getter.isAccessible = true
            md5Method.isAccessible = true
            val storage = getter.invoke(null) ?: return null
            md5Method.invoke(storage, nativeMessage) as? String
        }.getOrNull()
    }

    private fun sendEmoji(toUser: String, item: ForwardItem): Boolean {
        val md5 = stickerMd5(item)
        if (md5.isNullOrBlank()) {
            Log2.w("[$TAG] sendEmoji: 取不到表情 MD5")
            return false
        }
        val serviceClass = Symbols.emojiServiceClass ?: return false
        val mgrGetter = Symbols.emojiMgrGetter ?: return false
        val storageMgrGetter = Symbols.emojiStorageMgrGetter ?: return false
        val storageGetter = Symbols.emojiStorageGetter ?: return false
        val infoByMd5 = Symbols.emojiInfoByMd5 ?: return false
        val sendMethod = Symbols.emojiSend ?: return false
        val serviceGet = Symbols.serviceGet ?: return false
        return runCatching {
            listOf(serviceGet, mgrGetter, storageMgrGetter, storageGetter, infoByMd5, sendMethod)
                .forEach { it.isAccessible = true }
            val service = serviceGet.invoke(null, serviceClass) ?: return false
            val emojiMgr = mgrGetter.invoke(service) ?: return false
            val storageMgr = storageMgrGetter.invoke(null) ?: return false
            val storage = storageGetter.invoke(storageMgr) ?: return false
            val info = infoByMd5.invoke(storage, md5) ?: run {
                Log2.w("[$TAG] sendEmoji: 未找到表情 md5=$md5")
                return false
            }
            val args = when (sendMethod.parameterCount) {
                5 -> arrayOf<Any?>(toUser, info, null, null, 0)
                4 -> arrayOf<Any?>(toUser, info, null, null)
                else -> arrayOf<Any?>(toUser, info, null)
            }
            sendMethod.invoke(emojiMgr, *args)
            true
        }.onFailure { Log2.w("[$TAG] sendEmoji 失败：${it.message}") }.getOrDefault(false)
    }

    private fun stickerMd5(item: ForwardItem): String? {
        if (item.imagePath.length == 32) return item.imagePath
        val attr = extractXmlAttr(item.content, "md5")
        if (attr.isNotBlank()) return attr
        val tag = extractXmlTag(item.content, "md5")
        return tag.takeIf { it.isNotBlank() }
    }

    private fun selfWxId(): String {
        selfWxIdCache?.let { return it }
        val value = runCatching {
            Db.queryStrings("SELECT value FROM userinfo WHERE id = 2 LIMIT 1").firstOrNull()
        }.getOrNull().orEmpty()
        if (value.isNotBlank()) selfWxIdCache = value
        return value
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val m = Regex("<$tag>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL).find(xml) ?: return ""
        return cleanXmlText(m.groupValues[1])
    }

    private fun extractXmlAttr(xml: String, attr: String): String {
        val m = Regex("$attr\\s*=\\s*\"([^\"]+)\"").find(xml) ?: return ""
        return m.groupValues[1]
    }

    private fun cleanXmlText(value: String): String {
        var text = value.trim()
        if (text.startsWith("<![CDATA[")) {
            text = text.removePrefix("<![CDATA[").substringBefore("]]>")
        }
        return text.trim()
    }

    private fun resolve(loader: ClassLoader, data: org.luckypray.dexkit.result.MethodData): Method? =
        runCatching {
            Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
        }.getOrNull()

    private fun nativeMessageFromTag(tag: Any?): Any? {
        if (tag == null) return null
        var c: Class<*>? = tag.javaClass
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                if (m.parameterTypes.isNotEmpty()) continue
                if (m.name == "toString") continue
                if (looksLikeMsgInfo(m.returnType)) {
                    return runCatching { m.isAccessible = true; m.invoke(tag) }.getOrNull()
                }
            }
            for (f in c.declaredFields) {
                if (looksLikeMsgInfo(f.type)) {
                    return runCatching { f.isAccessible = true; f.get(tag) }.getOrNull()
                }
            }
            c = c.superclass
        }
        return null
    }

    private fun looksLikeMsgInfo(c: Class<*>): Boolean {
        var x: Class<*>? = c
        var hasType = false
        var hasTalker = false
        while (x != null && x != Any::class.java) {
            for (f in x.declaredFields) {
                if (f.name == "field_type") hasType = true
                if (f.name == "field_talker") hasTalker = true
            }
            x = x.superclass
        }
        return hasType && hasTalker
    }

    private fun resolveSelectedMessages(root: Any?): List<Any> {
        if (root == null) return emptyList()
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val queue = ArrayDeque<Pair<Any, Int>>()
        visited.add(root)
        queue.add(root to 0)
        var guard = 0
        while (queue.isNotEmpty() && guard++ < 400) {
            val (node, depth) = queue.removeFirst()
            messagesFromValue(node)?.let { if (it.isNotEmpty()) return it }
            var c: Class<*>? = node.javaClass
            while (c != null && c != Any::class.java) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers)) continue
                    val type = f.type
                    if (type.isPrimitive || type.isArray) continue
                    val name = type.name
                    val value = runCatching { f.isAccessible = true; f.get(node) }.getOrNull() ?: continue
                    messagesFromValue(value)?.let { if (it.isNotEmpty()) return it }
                    if (name.startsWith("java.") || name.startsWith("android.") ||
                        name.startsWith("kotlin.") || name.startsWith("androidx.")
                    ) continue
                    if (depth < 4 && visited.add(value)) queue.add(value to depth + 1)
                }
                c = c.superclass
            }
            if (depth < 4) {
                for (m in node.javaClass.methods) {
                    if (m.parameterTypes.isNotEmpty() || !List::class.java.isAssignableFrom(m.returnType)) continue
                    val value = runCatching { m.isAccessible = true; m.invoke(node) }.getOrNull() ?: continue
                    messagesFromValue(value)?.let { if (it.isNotEmpty()) return it }
                }
            }
        }
        return emptyList()
    }

    private fun messagesFromValue(value: Any?): List<Any>? {
        val list = value as? List<*> ?: return null
        if (list.isEmpty()) return null
        val first = list.firstOrNull() ?: return null
        if (!looksLikeMsgInfo(first.javaClass)) return null
        return list.filterNotNull().filter { looksLikeMsgInfo(it.javaClass) }
    }

    private fun findViewInObject(root: Any?): View? {
        if (root == null) return null
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val queue = ArrayDeque<Pair<Any, Int>>()
        visited.add(root)
        queue.add(root to 0)
        var guard = 0
        while (queue.isNotEmpty() && guard++ < 200) {
            val (node, depth) = queue.removeFirst()
            if (node is View) return node
            if (depth >= 3) continue
            var c: Class<*>? = node.javaClass
            while (c != null && c != Any::class.java) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers)) continue
                    val type = f.type
                    if (type.isPrimitive || type.isArray) continue
                    val name = type.name
                    if (name.startsWith("java.") || name.startsWith("kotlin.")) continue
                    val value = runCatching { f.isAccessible = true; f.get(node) }.getOrNull() ?: continue
                    if (value is View) return value
                    if (name.startsWith("android.") || name.startsWith("androidx.")) continue
                    if (visited.add(value)) queue.add(value to depth + 1)
                }
                c = c.superclass
            }
        }
        return null
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return ctx as? Activity
    }

    private fun toast(message: String) {
        mainHandler.post {
            runCatching {
                Toast.makeText(com.stay.core.Core.app, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
