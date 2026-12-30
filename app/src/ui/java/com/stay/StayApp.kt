package com.stay

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.stay.core.BridgedPreferences
import com.stay.core.Core
import com.stay.core.Prefs
import java.io.File

class StayApp : Application() {

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        clearActivationMarker()
        publishWallpaper(this)
    }

    companion object {
        @Volatile
        private var activationListener: (() -> Unit)? = null

        @Volatile
        private var appContext: Context? = null

        @Volatile
        private var activationThread: Thread? = null

        fun setActivationListener(listener: (() -> Unit)?) {
            activationListener = listener
            if (listener != null) ensureActivationWatcher()
        }

        fun remotePreferences(): SharedPreferences? = null

        fun notifyConfigChanged() {}

        fun publishWallpaper(context: Context, versionOverride: Int? = null) {
            val ctx = context.applicationContext
            runCatching {
                val prefs = ctx.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE)
                if (prefs.contains(Prefs.WALLPAPER_DATA)) {
                    prefs.edit().remove(Prefs.WALLPAPER_DATA).apply()
                }
            }
        }

        fun modulePreferences(context: Context): SharedPreferences =
            BridgedPreferences(context.applicationContext.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE))

        private fun clearActivationMarker() {
            val ctx = appContext ?: return
            runCatching { File(ctx.filesDir, Core.ACTIVATION_MARKER).delete() }
        }

        private fun ensureActivationWatcher() {
            if (activationThread?.isAlive == true) return
            val ctx = appContext ?: return
            val marker = File(ctx.filesDir, Core.ACTIVATION_MARKER)
            activationThread = Thread({
                var last = markerSignature(marker)
                while (true) {
                    try {
                        Thread.sleep(500L)
                    } catch (_: InterruptedException) {
                        return@Thread
                    }
                    val current = markerSignature(marker)
                    if (current != last) {
                        last = current
                        runCatching { activationListener?.invoke() }
                    }
                }
            }, "StayActivationWatcher").apply {
                isDaemon = true
                start()
            }
        }

        private fun markerSignature(marker: File): String = runCatching {
            if (marker.isFile) marker.readText().trim() else ""
        }.getOrDefault("")
    }
}
