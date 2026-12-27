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
import com.stay.dex.Symbols
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.io.InputStream
import java.io.OutputStream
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

    private var use70Logic = false
    private var hostVersion = ""
    private var storageAccPathMethod: Method? = null
    private var vfsRead: Method? = null
    private var vfsWrite: Method? = null

    fun install(loader: ClassLoader) {
        if (!DexKitLoader.ensureLoaded()) {
            Log2.w("语音转发：DexKit 不可用")
            return
        }
        hostVersion = runCatching { Core.readHostVersion() }.getOrDefault("")
        use70Logic = hostVersion.startsWith("8.0.70") || hostVersion.contains("(3060)")
        val bridge = runCatching { DexKitBridge.create(loader, true) }.getOrNull() ?: run {
            Log2.w("语音转发：DexKitBridge 创建失败")
            return
        }
        try {
            resolveVoice(loader, bridge)
            hookMenu(loader, bridge)
            hookActivityResult(loader)
            Log2.i(
                "语音转发 hook：version=$hostVersion, mode=${if (use70Logic) "8070" else "legacy"}, " +
                    "menu=${voiceLogicClass != null}, setVoice=${setVoice != null}, scene=${sceneStart != null}",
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
            sceneRun = findMethods(bridge, "MicroMsg.SceneVoiceService", "run() %s")
                .mapNotNull { it.resolve(loader) }
                .firstOrNull { it.parameterTypes.isEmpty() }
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
        if (use70Logic) {
            resolveVfs(loader, bridge)
        }
        Log2.i(
            "语音转发：version=$hostVersion mode=${if (use70Logic) "8070" else "legacy"}, " +
                "voiceLogic=${voiceLogicClass?.name}, nameGen=${voiceNameGen?.name}, " +
                "setVoice=${setVoice?.name}(${setVoice?.parameterTypes?.joinToString { it.simpleName }}), " +
                "pathGen=${pathGen?.declaringClass?.name}.${pathGen?.name}, " +
                "amr=${amrClass?.name}.${getAmrFullPath?.name}, scene=${sceneClass?.name}." +
                "${sceneGetter?.name}, sceneRun=${sceneRun?.declaringClass?.name}.${sceneRun?.name}",
        )
    }

    private fun resolveVfs(loader: ClassLoader, bridge: DexKitBridge) {
        val data = runCatching {
            bridge.findClass {
                matcher { usingStrings("MicroMsg.VFSFileOp", "Cannot resolve path or URI") }
            }.firstOrNull()
        }.getOrNull()
        val clazz = data?.let { runCatching { Class.forName(it.name, false, loader) }.getOrNull() }
        if (clazz == null) {
            Log2.w("语音转发(70)：未解析到 VFSFileOp 类")
            return
        }
        vfsRead = clazz.declaredMethods.firstOrNull {
            Modifier.isStatic(it.modifiers) && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == String::class.java && it.returnType == InputStream::class.java
        }
        vfsWrite = clazz.declaredMethods.firstOrNull {
            Modifier.isStatic(it.modifiers) && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                it.returnType == OutputStream::class.java
        }
        Log2.i("语音转发(70)：vfs=${clazz.name}, read=${vfsRead?.name}, write=${vfsWrite?.name}")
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
        Log2.i(
            "语音转发：create=${createList.size}(${createList.joinToString { "${it.declaringClass.substringAfterLast('.')}.${it.methodName}" }}), " +
                "select=${selectList.size}(${selectList.joinToString { "${it.declaringClass.substringAfterLast('.')}.${it.methodName}" }})",
        )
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

    fun forwardVoiceTo(toUser: String, imgPath: String, durationMs: Int): Boolean {
        val file = findVoiceFile(imgPath) ?: return false
        return sendVoice(toUser, file.absolutePath, durationMs)
    }

    fun voiceDurationMs(nativeMessage: Any): Int = voiceDuration(nativeMessage)

    private fun sendVoice(toUser: String, sourcePath: String, durationMs: Int): Boolean {
        return if (use70Logic) {
            sendVoice70(toUser, sourcePath, durationMs)
        } else {
            sendVoiceLegacy(toUser, sourcePath, durationMs)
        }
    }

    private fun sendVoiceLegacy(toUser: String, sourcePath: String, durationMs: Int): Boolean {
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

    private fun sendVoice70(toUser: String, sourcePath: String, durationMs: Int): Boolean {
        val nameGen = voiceNameGen
        if (nameGen == null) {
            Log2.w("语音转发(70)：未解析到 VoiceLogic 文件名生成方法")
            return false
        }
        val fileName = runCatching { nameGen.invoke(null, toUser, "amr_") as? String }.getOrNull()
        if (fileName.isNullOrEmpty()) {
            Log2.w("语音转发(70)：生成文件名失败")
            return false
        }
        val finalDuration = durationMs.coerceIn(1, 60_000)

        val primaryOk = runCatching {
            val pathMethod = pathGen ?: error("pathGen 未解析")
            val accPath = resolveAccPath() ?: error("找不到 MicroMsg 账号目录")
            val voice2Root = if (accPath.endsWith("/")) "${accPath}voice2/" else "$accPath/voice2/"
            val destPath = pathMethod.invoke(null, voice2Root, "msg_", fileName, ".amr", 2) as? String
                ?: error("路径拼装失败")
            if (!copyVoiceFile(sourcePath, destPath)) {
                error("复制语音失败：$sourcePath -> $destPath")
            }
            val setOk = invokeSetVoice(fileName, finalDuration)
            if (!setOk) Log2.w("语音转发(70)：setVoice 返回 false，仍尝试启动发送服务")
            startSceneVoice()
            Log2.i("语音转发(70)：primary 已提交 fileName=$fileName dest=$destPath setVoice=$setOk")
            true
        }.onFailure {
            Log2.w("语音转发(70)：primary 失败：${it.message}")
        }.getOrDefault(false)
        if (primaryOk) return true

        return runCatching {
            val fullPath = getVoiceFullPath(fileName) ?: error("getAmrFullPath 失败：$fileName")
            val dest = File(fullPath)
            dest.parentFile?.mkdirs()
            File(sourcePath).copyTo(dest, overwrite = true)
            if (!dest.exists() || dest.length() <= 0L) error("复制语音文件失败：$fullPath")
            val setOk = invokeSetVoice(fileName, finalDuration)
            startSceneVoice()
            Log2.i("语音转发(70)：fallback 已提交 fileName=$fileName fullPath=$fullPath setVoice=$setOk")
            true
        }.onFailure {
            Log2.e("语音转发(70)：fallback 失败", it)
        }.getOrDefault(false)
    }

    private fun invokeSetVoice(fileName: String, durationMs: Int): Boolean {
        val set = setVoice ?: return false
        return runCatching {
            if (set.parameterTypes.size == 5) {
                set.invoke(null, fileName, durationMs, 0, null, "") as? Boolean ?: false
            } else {
                set.invoke(null, fileName, durationMs, 0, null) as? Boolean ?: false
            }
        }.onFailure { Log2.w("语音转发：setVoice 异常 ${it.message}") }.getOrDefault(false)
    }

    private fun resolveAccPath(): String? {
        val storage = runCatching { Symbols.getStorage?.invoke(null) }.getOrNull()
        if (storage != null) {
            storageAccPathMethod?.let { cached ->
                val path = runCatching { cached.invoke(storage) as? String }.getOrNull()
                if (!path.isNullOrEmpty()) return path
            }
            var current: Class<*>? = storage.javaClass
            while (current != null && current != Any::class.java) {
                for (method in current.declaredMethods) {
                    if (method.parameterTypes.isNotEmpty() || method.returnType != String::class.java) continue
                    val path = runCatching {
                        method.isAccessible = true
                        method.invoke(storage) as? String
                    }.getOrNull()
                    if (!path.isNullOrEmpty() && path.contains("MicroMsg") && path.endsWith("/")) {
                        storageAccPathMethod = method
                        return path
                    }
                }
                current = current.superclass
            }
        }
        val dir = findAccDir() ?: return null
        val absolute = dir.absolutePath
        return if (absolute.endsWith("/")) absolute else "$absolute/"
    }

    private fun getVoiceFullPath(fileName: String): String? {
        val method = getAmrFullPath ?: return null
        val receiver = if (Modifier.isStatic(method.modifiers)) {
            null
        } else {
            val clazz = amrClass ?: method.declaringClass
            runCatching { serviceManagerGetService?.invoke(null, clazz) }.getOrNull()
                ?: return null
        }
        return runCatching {
            method.isAccessible = true
            method.invoke(receiver, null, fileName, true) as? String
        }.onFailure { Log2.w("语音转发(70)：getAmrFullPath 异常 ${it.message}") }.getOrNull()
    }

    private fun copyVoiceFile(sourcePath: String, destPath: String): Boolean {
        val read = vfsRead
        val write = vfsWrite
        if (read != null && write != null) {
            val vfsOk = runCatching {
                val input = read.invoke(null, sourcePath) as? InputStream
                    ?: error("VFS open failed: $sourcePath")
                val output = write.invoke(null, destPath, false) as? OutputStream
                    ?: error("VFS create failed: $destPath")
                input.use { i -> output.use { o -> i.copyTo(o) } }
                true
            }.onFailure {
                Log2.w("语音转发(70)：VFS 复制失败，改用文件复制：${it.message}")
            }.getOrDefault(false)
            if (vfsOk) return true
        }
        return runCatching {
            val dest = File(destPath)
            dest.parentFile?.mkdirs()
            File(sourcePath).copyTo(dest, overwrite = true)
            dest.exists() && dest.length() > 0L
        }.onFailure {
            Log2.w("语音转发(70)：文件复制失败：${it.message}")
        }.getOrDefault(false)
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
