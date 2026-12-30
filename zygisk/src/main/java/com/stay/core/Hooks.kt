package com.stay.core

import android.os.FileObserver
import android.util.Base64
import java.io.File
import java.lang.reflect.Member

object Hooks {

    @Volatile
    private var configObserver: FileObserver? = null

    fun initBackend() {
        NativeBridge.init()
    }

    fun readRemotePreference(group: String, key: String): String? {
        if (group != Core.WALLPAPER_PREFS_NAME || key != Core.WALLPAPER_PREF_DATA) return null
        val app = Core.app ?: return null
        val file = File(app.filesDir, "stay_wallpaper.img")
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching { Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) }.getOrNull()
    }

    fun readRemoteBoolean(group: String, key: String, default: Boolean): Boolean =
        runCatching { Prefs.getBool(key, default) }.getOrDefault(default)

    fun initRemotePreferences() {
        val app = Core.app ?: return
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
        runCatching {
            File(filesDir, Core.ACTIVATION_MARKER).writeText(System.currentTimeMillis().toString())
        }.onFailure { Log2.w("写入激活标记失败：${it.message}") }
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
        NativeBridge.hookMethod(member, callback)
    }

    fun deoptimize(member: Member) {
        (member as? java.lang.reflect.Executable)?.let { NativeHook.deoptimize(it) }
    }

    fun log(priority: Int, tag: String, msg: String, tr: Throwable? = null) {
    }
}
