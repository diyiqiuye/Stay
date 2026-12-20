package com.stay

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.stay.core.BridgedPreferences
import com.stay.core.Core
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File

class StayApp : Application(), XposedServiceHelper.OnServiceListener {

    override fun onCreate() {
        super.onCreate()
        Coui.initialize(defaultStyle = CouiMaterial3Style())
        runCatching { XposedServiceHelper.registerListener(this) }
    }

    override fun onServiceBind(service: XposedService) {
        val remote = runCatching { service.getRemotePreferences(Core.MODULE_PREFS_NAME) }.getOrNull() ?: return
        synchronized(lock) {
            remotePrefs = remote
            syncPreferences(this, remote)
        }
        writeActivationMarker()
    }

    override fun onServiceDied(service: XposedService) {
        synchronized(lock) {
            if (remotePrefs != null) remotePrefs = null
        }
    }

    private fun writeActivationMarker() {
        runCatching {
            filesDir.mkdirs()
            val marker = File(filesDir, Core.ACTIVATION_MARKER)
            if (!marker.isFile || marker.readText().trim().toLongOrNull() == null) {
                marker.writeText(System.currentTimeMillis().toString())
            }
        }
    }

    companion object {
        private val lock = Any()

        @Volatile
        private var remotePrefs: SharedPreferences? = null

        fun remotePreferences(): SharedPreferences? = remotePrefs

        fun modulePreferences(context: Context): SharedPreferences =
            BridgedPreferences(context.applicationContext.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE))

        private fun syncPreferences(context: Context, remote: SharedPreferences) {
            val local = context.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE)
            val localAll = local.all
            val remoteAll = runCatching { remote.all }.getOrDefault(emptyMap())
            val localEditor = local.edit()
            val remoteEditor = remote.edit()
            var localChanged = false
            var remoteChanged = false
            for ((key, value) in remoteAll) {
                if (!localAll.containsKey(key)) {
                    putValue(localEditor, key, value)
                    localChanged = true
                }
            }
            for ((key, value) in localAll) {
                if (!remoteAll.containsKey(key)) {
                    putValue(remoteEditor, key, value)
                    remoteChanged = true
                }
            }
            if (localChanged) localEditor.apply()
            if (remoteChanged) remoteEditor.apply()
        }

        private fun putValue(editor: SharedPreferences.Editor, key: String, value: Any?) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
    }
}
