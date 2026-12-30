package com.stay.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.FileObserver
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.io.File
import java.lang.reflect.Executable
import java.lang.reflect.Member

object Hooks {

    private const val TAG = "StayHook"

    @Volatile
    private var moduleRef: XposedModule? = null

    @Volatile
    private var configObserver: FileObserver? = null

    @Volatile
    private var remotePrefsStarted = false

    var module: XposedModule
        get() = moduleRef ?: error("Xposed module not attached")
        set(value) {
            moduleRef = value
        }

    fun isAttached(): Boolean = moduleRef != null

    fun initBackend() {
        val mod = moduleRef
        if (mod != null) {
            runCatching {
                Log.i(TAG, "LSPosed backend: ${mod.frameworkName} ${mod.frameworkVersion} api=${mod.apiVersion}")
            }
        }
    }

    fun readRemotePreference(group: String, key: String): String? {
        val mod = moduleRef ?: return null
        return runCatching {
            mod.getRemotePreferences(group).getString(key, null)
        }.getOrNull()
    }

    fun readRemoteBoolean(group: String, key: String, default: Boolean): Boolean {
        val mod = moduleRef ?: return default
        return runCatching {
            mod.getRemotePreferences(group).getBoolean(key, default)
        }.getOrDefault(default)
    }

    fun initRemotePreferences() {
        val app = Core.app ?: return
        val mod = moduleRef
        if (mod != null) {
            val remote = runCatching { mod.getRemotePreferences(Core.MODULE_PREFS_NAME) }.getOrNull()
            if (remote != null) {
                startRemotePrefs(remote)
                writeActivationMarker(app)
                return
            }
            Log2.w("读取 LSPosed 远程配置失败，尝试本地配置")
        }
        initFilePreferences(app)
    }

    private fun startRemotePrefs(prefs: SharedPreferences) {
        if (remotePrefsStarted) return
        remotePrefsStarted = true
        val lock = Any()
        var last: Map<String, Any?>? = null
        fun sync() {
            synchronized(lock) {
                val all = runCatching { prefs.all }.getOrNull() ?: return
                val map = HashMap<String, Any?>(all.size)
                all.forEach { (key, value) ->
                    if (key != Prefs.WALLPAPER_DATA) map[key] = value
                }
                if (map == last) return
                last = map
                Prefs.setRemoteSnapshot(map)
            }
        }
        val broadcastLock = Any()
        var syncScheduled = false
        fun scheduleSync() {
            synchronized(broadcastLock) {
                if (syncScheduled) return
                syncScheduled = true
            }
            Thread({
                try {
                    Thread.sleep(16L)
                } catch (_: InterruptedException) {
                }
                synchronized(broadcastLock) { syncScheduled = false }
                runCatching { sync() }
            }, "StayConfigSync").apply {
                isDaemon = true
                start()
            }
        }
        sync()
        runCatching {
            prefs.registerOnSharedPreferenceChangeListener { _, _ -> sync() }
        }.onFailure { Log2.w("监听 LSPosed 配置失败：${it.message}") }
        runCatching {
            val app = Core.app ?: return@runCatching
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action != Core.ACTION_CONFIG_CHANGED) return
                    scheduleSync()
                }
            }
            val filter = IntentFilter(Core.ACTION_CONFIG_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                app.registerReceiver(receiver, filter)
            }
        }.onFailure { Log2.w("register config receiver failed: ${it.message}") }
        Thread({
            while (true) {
                runCatching { sync() }.onFailure { Log2.w("刷新 LSPosed 配置失败：${it.message}") }
                try {
                    Thread.sleep(500L)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
        }, "StayRemotePrefsPoll").apply {
            isDaemon = true
            start()
        }
    }

    private fun writeActivationMarker(app: android.app.Application) {
        runCatching {
            File(app.filesDir, Core.ACTIVATION_MARKER).writeText(System.currentTimeMillis().toString())
        }.onFailure { Log2.w("写入激活标记失败：${it.message}") }
    }

    private fun initFilePreferences(app: android.app.Application) {
        val filesDir = app.filesDir
        val configFile = File(filesDir, "stay_config.xml")

        fun reload() {
            val xml = runCatching {
                if (configFile.isFile) configFile.readText() else null
            }.getOrNull()
            if (xml.isNullOrBlank()) {
                Log2.w("读取 Stay 配置失败")
                return
            }
            val values = ConfigXmlParser.parse(xml)
            Prefs.setRemoteSnapshot(values)
        }

        reload()
        writeActivationMarker(app)
        runCatching {
            val observer = object : FileObserver(
                filesDir.absolutePath,
                FileObserver.CREATE or FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE,
            ) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == null || path == "stay_config.xml") {
                        Thread({
                            runCatching { reload() }.onFailure { Log2.w("刷新 Stay 配置失败：${it.message}") }
                        }, "StayConfigReload").apply {
                            isDaemon = true
                            start()
                        }
                    }
                }
            }
            observer.startWatching()
            configObserver = observer
        }.onFailure { Log2.w("注册 Stay 配置监听失败：${it.message}") }
    }

    fun hookMethod(member: Member, callback: HookCallback) {
        HooksImpl.add(member, callback)
    }

    fun deoptimize(member: Member) {
        val executable = member as? Executable ?: return
        runCatching { moduleRef?.deoptimize(executable) }
    }

    fun log(priority: Int, tag: String, msg: String, tr: Throwable? = null) {
        val mod = moduleRef ?: return
        runCatching {
            if (tr == null) mod.log(priority, tag, msg) else mod.log(priority, tag, msg, tr)
        }
    }
}

private object HooksImpl {

    private const val TAG = "StayHook"

    private val entries = HashMap<Member, XposedHookEntry>()

    @Synchronized
    fun add(member: Member, callback: HookCallback) {
        val executable = member as? Executable ?: error("not an executable member: $member")
        val existing = entries[member]
        if (existing != null) {
            existing.addCallback(callback)
            return
        }
        val mod = Hooks.module
        val entry = XposedHookEntry(executable)
        entry.addCallback(callback)
        mod.hook(executable)
            .setPriority(callback.priority)
            .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH)
            .intercept(XposedInterface.Hooker { chain -> entry.intercept(chain) })
        entries[member] = entry
    }
}

private class XposedHookEntry(private val executable: Executable) {

    private data class PrioritizedCallback(val callback: HookCallback, val priority: Int)

    private val callbacks = ArrayList<PrioritizedCallback>()

    @Synchronized
    fun addCallback(callback: HookCallback) {
        val priority = callback.priority
        val index = callbacks.indexOfFirst { it.priority < priority }
        val item = PrioritizedCallback(callback, priority)
        if (index < 0) callbacks.add(item) else callbacks.add(index, item)
    }

    @Synchronized
    private fun snapshot(): Array<PrioritizedCallback> = callbacks.toTypedArray()

    fun intercept(chain: XposedInterface.Chain): Any? {
        val snapshot = snapshot()
        val param = HookParam(chain.thisObject, executable, chain.args.toTypedArray())
        param.proceedHandler = { newArgs -> chain.proceed(newArgs) }
        var beforeCount = 0
        for (registration in snapshot) {
            if (param.resultSet) break
            try {
                registration.callback.beforeHookedMethod(param)
            } catch (t: Throwable) {
                Log.e("StayHook", "before callback failed for $executable", t)
                param.resetAfterBeforeFailure()
            }
            beforeCount++
        }
        var failure: Throwable? = null
        if (!param.resultSet) {
            try {
                param.result = chain.proceed(param.args)
            } catch (t: Throwable) {
                failure = t
            }
        }
        for (index in beforeCount - 1 downTo 0) {
            try {
                snapshot[index].callback.afterHookedMethod(param)
            } catch (t: Throwable) {
                Log.e("StayHook", "after callback failed for $executable", t)
            }
        }
        if (failure != null) throw failure
        return param.result
    }
}
