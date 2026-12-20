package com.stay.xposed

import android.app.Application
import com.stay.core.Core
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.StayBootstrap
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.util.concurrent.atomic.AtomicBoolean

class XposedEntry : XposedModule() {

    private val started = AtomicBoolean(false)

    @Volatile
    private var activeProcess = false

    @Volatile
    private var modulePath: String? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        if (param.processName != Core.HOST_PACKAGE) {
            return
        }
        activeProcess = true
        Hooks.module = this
        modulePath = runCatching { moduleApplicationInfo.sourceDir }.getOrNull()
        Core.modulePath = modulePath
        Log2.i("模块已通过 LSPosed 加载到微信主进程")
    }

    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (!activeProcess || param.packageName != Core.HOST_PACKAGE || !param.isFirstPackage) {
            return
        }
        val loader = runCatching { param.defaultClassLoader }.getOrNull() ?: return
        startWatchdog(loader)
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!activeProcess || param.packageName != Core.HOST_PACKAGE || !param.isFirstPackage) {
            return
        }
        val loader = runCatching { param.classLoader }.getOrNull()
            ?: runCatching { param.defaultClassLoader }.getOrNull()
            ?: return
        startWatchdog(loader)
    }

    private fun startWatchdog(initialLoader: ClassLoader) {
        if (!started.compareAndSet(false, true)) return
        Thread({
            var waited = 0
            while (waited < 30_000) {
                val app = runCatching {
                    Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication")
                        .invoke(null) as? Application
                }.getOrNull()
                if (app != null) {
                    val loader = runCatching { app.classLoader }.getOrNull() ?: initialLoader
                    StayBootstrap.bootstrap(app, loader, modulePath)
                    return@Thread
                }
                runCatching { Thread.sleep(100) }
                waited += 100
            }
            Log2.w("LSPosed 等待微信 Application 超时")
        }, "StayXposedWatchdog").apply {
            isDaemon = true
            start()
        }
    }
}
