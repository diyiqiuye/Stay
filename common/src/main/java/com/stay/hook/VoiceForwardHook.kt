package com.stay.hook

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.Menu
import android.view.View
import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Descriptor
import com.stay.dex.DexKitLoader
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.LinkedList

object VoiceForwardHook {

    private const val TAG = "VoiceForward"
    private const val MENU_ID = 777013
    private const val MENU_TEXT = "语音转发"
    private const val REQ_SELECT_CONTACT = 777014

    private var currentView: WeakReference<View>? = null
    private var pendingImgPath: String? = null
    private var pendingDurationMs: Int = 0

    private var voiceLogicClass: Class<*>? = null
    private var voiceNameGen: Method? = null
    private var setVoice: Method? = null
    private var getAmrFullPath: Method? = null
    private var amrClass: Class<*>? = null
    private var pathGen: Method? = null
    private var sceneClass: Class<*>? = null
    private var sceneStart: Method? = null
    private var sceneRun: Method? = null
    private var sceneGetter: Method? = null
    private var serviceManagerGetService: Method? = null

    fun install(loader: ClassLoader) {
        if (!DexKitLoader.ensureLoaded()) {
            Log2.w("语音转发：DexKit 不可用")
            return
        }
        val bridge = runCatching { DexKitBridge.create(loader, true) }.getOrNull() ?: run {
            Log2.w("语音转发：DexKitBridge 创建失败")
            return
        }
        try {
            resolveVoice(loader, bridge)
            hookMenu(loader, bridge)
            hookActivityResult(loader)
            Log2.i(
                "语音转发 hook：menu=${voiceLogicClass != null}, " +
                    "setVoice=${setVoice != null}, scene=${sceneStart != null}",
            )
        } finally {
            runCatching { bridge.close() }
        }
    }

    private fun resolveVoice(loader: ClassLoader, bridge: DexKitBridge) {
        val voiceData = findMethod(bridge, loader, "MicroMsg.VoiceLogic", "startRecord insert voicestg success")
        if (voiceData != null) {
            voiceLogicClass = runCatching { Class.forName(voiceData.declaringClass, false, loader) }.getOrNull()
            voiceNameGen = voiceLogicClass?.declaredMethods?.firstOrNull {
                it.returnType == String::class.java && it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == String::class.java
            }
            setVoice = voiceLogicClass?.declaredMethods?.firstOrNull {
                Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                    (it.parameterTypes.size == 4 || it.parameterTypes.size == 5) &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[2] == Int::class.javaPrimitiveType
            }
        }
        val amrData = findMethod(bridge, loader, "getAmrFullPath cost: ")
        if (amrData != null) {
            amrClass = runCatching { Class.forName(amrData.declaringClass, false, loader) }.getOrNull()
            getAmrFullPath = runCatching { Descriptor(Descriptor.of(amrData.className, amrData.methodName, amrData.methodSign)).method(loader) }.getOrNull()
        }
        val sceneData = findMethod(bridge, loader, "MicroMsg.SceneVoiceService", "Start Recv[%s] :%s", "Start Send :")
        if (sceneData != null) {
            sceneStart = runCatching { Descriptor(Descriptor.of(sceneData.className, sceneData.methodName, sceneData.methodSign)).method(loader) }.getOrNull()
            sceneRun = findMethod(bridge, loader, "MicroMsg.SceneVoiceService", "run() %s")
                ?.resolve(loader)
        }
        val getterData = findMethod(bridge, loader, "MicroMsg.SubCoreVoice", "getVoiceService %s")
        if (getterData != null) {
            sceneClass = runCatching { Class.forName(getterData.declaringClass, false, loader) }.getOrNull()
            sceneGetter = getterData.resolve(loader)
        }

        pathGen = resolvePathMethod(loader, bridge)
        serviceManagerGetService = findMethod(bridge, loader, "calling getService(...)")?.let {
            runCatching { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }.getOrNull()
        }
        Log2.i(
            "语音转发：voiceLogic=${voiceLogicClass?.name}, nameGen=${voiceNameGen?.name}, " +
                "setVoice=${setVoice?.name}, pathGen=${pathGen?.declaringClass?.name}.${pathGen?.name}, " +
                "amr=${amrClass?.name}, scene=${sceneClass?.name}",
        )
    }

    private fun resolvePathMethod(loader: ClassLoader, bridge: DexKitBridge): Method? {
        val data = runCatching {
            bridge.findMethod {
                matcher {
                    descriptor("(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I)Ljava/lang/String;")
                }
            }.firstOrNull { it.className.startsWith("com/tencent/mm/sdk/platformtools/") }
        }.getOrNull()
        if (data != null) {
            runCatching {
                Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
            }.getOrNull()?.let { return it }
        }
        for (name in listOf("com.tencent.mm.sdk.platformtools.i1", "com.tencent.mm.sdk.platformtools.h1")) {
            val method = runCatching {
                Class.forName(name, false, loader)
                    .getDeclaredMethod("c", String::class.java, String::class.java, String::class.java, String::class.java, Int::class.javaPrimitiveType)
            }.getOrNull()
            if (method != null) return method
        }
        return null
    }

    private fun hookMenu(loader: ClassLoader, bridge: DexKitBridge) {
        val createList = findMethods(bridge, "MicroMsg.ChattingItem", "msg is null!")
        val selectList = findMethods(bridge, "MicroMsg.ChattingItem", "context item select failed, null dataTag")
        Log2.i("语音转发：create=${createList.size}, select=${selectList.size}")
        var hooked = 0
        for (data in createList) {
            val method = data.resolve(loader) ?: continue
            hooked += runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.voiceForward()) return
                        val view = param.args.getOrNull(1) as? View ?: return
                        currentView = WeakReference(view)
                        val menuObj = param.args.getOrNull(0) ?: return
                        val msg = messageFromTag(view.tag)
                        Log2.i(
                            "语音转发菜单：${method.declaringClass.simpleName}.${method.name} " +
                                "tag=${view.tag?.javaClass?.name} menu=${menuObj.javaClass.name} " +
                                "msg=${msg?.javaClass?.name} type=${msg?.let { messageType(it) }}",
                        )
                        if (msg == null || messageType(msg) != 34) return
                        val icon = runCatching {
                            view.context.getDrawable(android.R.drawable.ic_btn_speak_now)
                        }.getOrNull()
                        val added = runCatching { (menuObj as? Menu)?.add(0, MENU_ID, 0, MENU_TEXT) }.getOrNull()
                        if (added != null) {
                            runCatching { added.setIcon(icon) }
                        } else {
                            runCatching {
                                val add = menuObj.javaClass.methods.firstOrNull {
                                    it.name == "add" && it.parameterTypes.size == 3 &&
                                        it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                                        CharSequence::class.java.isAssignableFrom(it.parameterTypes[1])
                                }
                                add?.invoke(menuObj, MENU_ID, MENU_TEXT, icon)
                            }
                        }
                    }
                })
                1
            }.getOrDefault(0)
        }
        for (data in selectList) {
            val method = data.resolve(loader) ?: continue
            hooked += runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.voiceForward()) return
                        val item = param.args.getOrNull(0) as? android.view.MenuItem ?: return
                        if (item.itemId != MENU_ID) return
                        val view = currentView?.get() ?: return
                        val msg = messageFromTag(view.tag) ?: return
                        val activity = findActivity(view.context) ?: return
                        val imgPath = readString(msg, "field_imgPath") ?: return
                        val duration = voiceDuration(msg)
                        openNativeSelector(activity, imgPath, duration)
                        param.result = null
                    }
                })
                1
            }.getOrDefault(0)
        }
        Log2.i("语音转发：已 hook $hooked 个菜单方法")
    }

    private fun hookActivityResult(loader: ClassLoader) {
        val activityClass = runCatching { Class.forName("android.app.Activity", false, loader) }.getOrNull() ?: return
        for (m in activityClass.declaredMethods) {
            if (m.name != "onActivityResult" || m.parameterTypes.size != 3) continue
            runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val requestCode = param.args.getOrNull(0) as? Int ?: return
                        if (requestCode != REQ_SELECT_CONTACT) return
                        val resultCode = param.args.getOrNull(1) as? Int ?: return
                        if (resultCode != Activity.RESULT_OK) return
                        val intent = param.args.getOrNull(2) as? Intent ?: return
                        val raw = intent.getStringExtra("Select_Contact")
                            ?: intent.getStringExtra("Select_Conv_User")
                            ?: return
                        val targets = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        val imgPath = pendingImgPath ?: return
                        val duration = pendingDurationMs
                        pendingImgPath = null
                        if (targets.isEmpty()) return
                        val activity = param.thisObject as? Activity ?: return
                        Log2.i("语音转发：微信原生选择器返回 ${targets.size} 个联系人")
                        val names = targets.joinToString("、") { displayName(it) }
                        AlertDialog.Builder(activity)
                            .setTitle("语音转发")
                            .setMessage("发送给 $names ？")
                            .setPositiveButton("发送") { _, _ -> sendAsync(targets, imgPath, duration) }
                            .setNegativeButton("取消", null)
                            .show()
                    }
                })
                Log2.i("语音转发：原生选择联系人结果 hook 已安装")
            }.onFailure { Log2.w("语音转发：hook onActivityResult 失败：${it.message}") }
        }
    }

    private fun openNativeSelector(activity: Activity, imgPath: String, durationMs: Int) {
        pendingImgPath = imgPath
        pendingDurationMs = durationMs
        runCatching {
            val intent = Intent().apply {
                setClassName(activity.packageName, "com.tencent.mm.ui.transmit.SelectConversationUI")
                putExtra("Select_Conv_Type", 35)
                putExtra("select_is_ret", true)
                putExtra("scene_from", 0)
            }
            activity.startActivityForResult(intent, REQ_SELECT_CONTACT)
            Log2.i("语音转发：打开微信原生「选择一个聊天」界面")
        }.onFailure {
            Log2.w("语音转发：原生选择器启动失败，回退自定义选择器：${it.message}")
            showPicker(activity, imgPath, durationMs)
        }
    }

    private fun displayName(username: String): String {
        val row = Db.withQuery(
            "SELECT conRemark, nickname FROM rcontact WHERE username = ? LIMIT 1",
            arrayOf(username),
        ) { c ->
            if (c.moveToFirst()) {
                (c.getString(0).orEmpty().ifBlank { c.getString(1).orEmpty() }).ifBlank { username }
            } else {
                username
            }
        }
        return row ?: username
    }

    private fun showPicker(activity: Activity, imgPath: String, durationMs: Int) {
        val contacts = runCatching {
            Db.queryRows(
                "SELECT username, conRemark, nickname, alias FROM rcontact " +
                    "WHERE ((type & 1) != 0 OR username LIKE '%@chatroom') AND type != 33 " +
                    "AND username NOT LIKE '%@openim' AND username NOT LIKE '%@app' " +
                    "AND username NOT LIKE 'gh_%' ORDER BY nickname LIMIT 500",
            )
        }.getOrDefault(emptyList()).mapNotNull { row ->
            val wxId = row["username"].orEmpty()
            if (wxId.isBlank()) null else wxId to
                (row["conRemark"].orEmpty().ifBlank { row["nickname"].orEmpty() }
                    .ifBlank { row["alias"].orEmpty() }.ifBlank { wxId })
        }.distinctBy { it.first }
        if (contacts.isEmpty()) {
            Log2.w("语音转发：没有可选联系人")
            return
        }
        val labels = contacts.map { it.second }.toTypedArray()
        val checked = BooleanArray(contacts.size)
        AlertDialog.Builder(activity)
            .setTitle("语音转发")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("发送") { _, _ ->
                val targets = contacts.filterIndexed { i, _ -> checked[i] }.map { it.first }
                if (targets.isEmpty()) return@setPositiveButton
                sendAsync(targets, imgPath, durationMs)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun sendAsync(targets: List<String>, imgPath: String, durationMs: Int) {
        val file = findVoiceFile(imgPath)
        if (file == null) {
            Log2.w("语音转发：找不到语音文件 $imgPath")
            return
        }
        Thread {
            targets.forEach {
                runCatching { sendVoice(it, file.absolutePath, durationMs) }
                    .onSuccess { ok -> Log2.i("语音转发结果：$it -> $ok") }
                    .onFailure { e -> Log2.w("语音转发到 $it 失败：${e.message}") }
            }
        }.start()
    }

    private fun sendVoice(toUser: String, sourcePath: String, durationMs: Int): Boolean {
        val logic = voiceLogicClass ?: return false
        val nameGen = voiceNameGen ?: return false
        val set = setVoice ?: return false
        val pathMethod = pathGen ?: return false

        val fileName = nameGen.invoke(null, toUser, "amr_") as? String
        if (fileName == null) {
            Log2.w("语音转发：VoiceLogic 生成文件名失败")
            return false
        }
        val accDir = findAccDir()
        if (accDir == null) {
            Log2.w("语音转发：找不到 MicroMsg 账号目录")
            return false
        }
        val voice2 = File(accDir, "voice2").absolutePath.let { if (it.endsWith("/")) it else "$it/" }
        val destPath = pathMethod.invoke(null, voice2, "msg_", fileName, ".amr", 2) as? String
        if (destPath == null) {
            Log2.w("语音转发：路径拼装失败")
            return false
        }
        val dest = File(destPath)
        dest.parentFile?.mkdirs()
        runCatching { File(sourcePath).copyTo(dest, overwrite = true) }
            .onFailure { Log2.w("语音转发：复制语音失败 ${it.message}（$sourcePath -> $destPath）"); return false }
        Log2.i("语音转发：fileName=$fileName dest=$destPath size=${dest.length()}")

        val finalDuration = durationMs.coerceIn(1, 60_000)
        val ok = runCatching {
            if (set.parameterTypes.size == 5) {
                set.invoke(null, fileName, finalDuration, 0, null, "") as? Boolean ?: false
            } else {
                set.invoke(null, fileName, finalDuration, 0, null) as? Boolean ?: false
            }
        }.onFailure { Log2.w("语音转发：setVoice 异常 ${it.message}") }.getOrDefault(false)
        if (!ok) Log2.w("语音转发：VoiceLogic.setVoice 返回 false，仍尝试启动发送服务")
        startSceneVoice()
        Log2.i("语音转发：已提交 $fileName -> $toUser (setVoice=$ok)")
        return true
    }

    private fun startSceneVoice() {
        val start = sceneStart ?: return
        runCatching {
            val service = sceneGetter?.invoke(null)
            if (service == null) {
                Log2.w("语音转发：SceneVoiceService 实例为空（getter=${sceneGetter?.name}）")
                return@runCatching
            }
            if (sceneRun != null) {
                sceneRun!!.invoke(service)
                Log2.i("语音转发：SceneVoiceService.run 已调用")
            } else if (start.parameterTypes.size == 1) {
                start.invoke(null, service)
                Log2.i("语音转发：SceneVoiceService.start 已调用")
            }
        }.onFailure { Log2.w("语音转发：启动 SceneVoiceService 失败：${it.message}") }
    }

    private fun findAccDir(): File? {
        val root = Core.app?.filesDir?.parentFile?.resolve("MicroMsg") ?: return null
        return root.listFiles()?.firstOrNull { File(it, "voice2").isDirectory }
    }

    private fun findVoiceFile(imgPath: String): File? {
        val root = findAccDir() ?: return null
        val target = "msg_$imgPath.amr"
        return runCatching {
            File(root, "voice2").walkTopDown().firstOrNull { it.isFile && it.name == target }
        }.getOrNull()
    }

    private fun messageFromTag(tag: Any?): Any? {
        if (tag == null) return null
        var c: Class<*>? = tag.javaClass
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                if (m.parameterTypes.isNotEmpty()) continue
                if (m.name == "toString") continue
                if (hasMsgFields(m.returnType)) {
                    return runCatching { m.isAccessible = true; m.invoke(tag) }.getOrNull()
                }
            }
            for (f in c.declaredFields) {
                if (hasMsgFields(f.type)) {
                    return runCatching { f.isAccessible = true; f.get(tag) }.getOrNull()
                }
            }
            c = c.superclass
        }
        return null
    }

    private fun hasMsgFields(c: Class<*>): Boolean {
        var x: Class<*>? = c
        var hasType = false
        var hasPath = false
        while (x != null) {
            for (f in x.declaredFields) {
                if (f.name == "field_type") hasType = true
                if (f.name == "field_imgPath") hasPath = true
            }
            x = x.superclass
        }
        return hasType && hasPath
    }

    private fun messageType(msg: Any): Int = readInt(msg, "field_type")

    private fun voiceDuration(msg: Any): Int {
        val content = readString(msg, "field_content").orEmpty()
        Regex("""voicelength\s*=\s*["']?(\d+)""").find(content)?.let {
            return it.groupValues[1].toIntOrNull() ?: 1000
        }
        Regex(":(\\d+):").find(content)?.let {
            return it.groupValues[1].toIntOrNull() ?: 1000
        }
        return 1000
    }

    private fun readString(obj: Any, name: String): String? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                return runCatching { f.get(obj) as? String }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }

    private fun readInt(obj: Any, name: String): Int {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                return runCatching { (f.get(obj) as? Number)?.toInt() }.getOrNull() ?: 0
            }
            c = c.superclass
        }
        return 0
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return ctx as? Activity
    }

    private data class FoundMethod(
        val className: String,
        val methodName: String,
        val methodSign: String,
    ) {
        val declaringClass: String get() = className.replace('/', '.')

        fun resolve(loader: ClassLoader): Method? = runCatching {
            Descriptor(Descriptor.of(className, methodName, methodSign)).method(loader)
        }.getOrNull()
    }

    private fun findMethod(bridge: DexKitBridge, loader: ClassLoader, vararg strings: String): FoundMethod? =
        findMethods(bridge, *strings).firstOrNull()

    private fun findMethods(bridge: DexKitBridge, vararg strings: String): List<FoundMethod> =
        runCatching {
            bridge.findMethod { matcher { usingStrings(*strings) } }
                .map { FoundMethod(it.className, it.methodName, it.methodSign) }
        }.getOrDefault(emptyList())
}
