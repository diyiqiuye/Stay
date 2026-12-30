package com.stay.zygisk

import android.app.Application
import android.util.Log
import com.stay.core.Core
import com.stay.core.StayBootstrap
import com.stay.hook.NotificationReplyHook
import com.v7878.r8.annotations.DoNotObfuscate
import com.v7878.r8.annotations.DoNotShrink
import com.v7878.zygisk.ZygoteLoader
import java.util.concurrent.atomic.AtomicBoolean

object StayLoader {

    private const val TAG = StayEntry.TAG
    private val bootstrapped = AtomicBoolean(false)

    fun start() {
        val process = ZygoteLoader.getProcessName()
        if (!Core.isSupportedProcess(process)) return
        Core.setProcessName(process)
        Thread({
            var waited = 0
            while (waited < 30_000 && !bootstrapped.get()) {
                val app = runCatching {
                    Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication")
                        .invoke(null) as? Application
                }.getOrNull()
                if (app != null) {
                    onApplicationReady(app)
                    break
                }
                runCatching { Thread.sleep(100) }
                waited += 100
            }
            if (!bootstrapped.get()) Log.e(TAG, "no Application within 30s")
        }, "StayWatchdog").apply {
            isDaemon = true
            start()
        }
    }

    @DoNotShrink
    @DoNotObfuscate
    private fun onApplicationReady(app: Application) {
        if (!bootstrapped.compareAndSet(false, true)) return
        if (Core.isMainProcess()) {
            runCatching { NotificationReplyHook.installReceiverBridge(app.classLoader) }
        }
        val modulePath = runCatching {
            app.packageManager.getApplicationInfo(Core.MODULE_PACKAGE, 0).sourceDir
        }.getOrNull()
        StayBootstrap.bootstrap(app, app.classLoader, modulePath)
    }
}
