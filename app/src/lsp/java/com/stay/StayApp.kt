package com.stay

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Base64
import com.stay.core.BridgedPreferences
import com.stay.core.Core
import com.stay.core.Prefs
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File

class StayApp : Application(), XposedServiceHelper.OnServiceListener {

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        clearActivationMarker()
        runCatching { XposedServiceHelper.registerListener(this) }
    }

    override fun onServiceBind(service: XposedService) {
        val remote = runCatching { service.getRemotePreferences(Core.MODULE_PREFS_NAME) }.getOrNull() ?: return
        synchronized(lock) {
            serviceRef = service
            remotePrefs = remote
        }


        publishWallpaper(this)
        synchronized(lock) {
            syncPreferences(this, remote)
        }
        writeActivationMarker()
        notifyActivationChanged()
    }

    override fun onServiceDied(service: XposedService) {
        synchronized(lock) {
            if (serviceRef === service) serviceRef = null
            if (remotePrefs != null) remotePrefs = null
        }
        clearActivationMarker()
        notifyActivationChanged()
    }

    private fun writeActivationMarker() {
        runCatching {
            filesDir.mkdirs()
            File(filesDir, Core.ACTIVATION_MARKER).writeText(System.currentTimeMillis().toString())
        }
    }

    private fun clearActivationMarker() {
        runCatching { File(filesDir, Core.ACTIVATION_MARKER).delete() }
    }

    private fun notifyActivationChanged() {
        val listener = activationListener ?: return
        runCatching { listener() }
    }

    companion object {
        private val lock = Any()

        @Volatile
        private var remotePrefs: SharedPreferences? = null

        @Volatile
        private var serviceRef: XposedService? = null

        @Volatile
        private var activationListener: (() -> Unit)? = null

        @Volatile
        private var appContext: Context? = null

        fun setActivationListener(listener: (() -> Unit)?) {
            activationListener = listener
        }

        fun remotePreferences(): SharedPreferences? = remotePrefs

        fun notifyConfigChanged() {
            val ctx = appContext ?: return
            runCatching {
                ctx.sendBroadcast(
                    Intent(Core.ACTION_CONFIG_CHANGED).setPackage(Core.HOST_PACKAGE),
                )
            }
        }

         





        fun publishWallpaper(context: Context, versionOverride: Int? = null) {
            val ctx = context.applicationContext
            val service = serviceRef ?: return
            val remote = runCatching {
                service.getRemotePreferences(Core.WALLPAPER_PREFS_NAME)
            }.getOrNull() ?: return
            val local = ctx.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE)
            val version = versionOverride ?: local.getInt(Prefs.WALLPAPER_VERSION, 0)
            val file = File(ctx.filesDir, "wallpaper.img")
            if (version <= 0 || !file.isFile) {
                if (remote.contains(Core.WALLPAPER_PREF_DATA) ||
                    remote.getInt(Core.WALLPAPER_PREF_VERSION, 0) != 0
                ) {
                    runCatching {
                        remote.edit()
                            .remove(Core.WALLPAPER_PREF_DATA)
                            .putInt(Core.WALLPAPER_PREF_VERSION, 0)
                            .commit()
                    }
                }
                return
            }
            if (remote.getInt(Core.WALLPAPER_PREF_VERSION, -1) == version &&
                !remote.getString(Core.WALLPAPER_PREF_DATA, null).isNullOrEmpty()
            ) return
            val encoded = runCatching {
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            }.getOrNull() ?: return
            runCatching {
                remote.edit()
                    .putString(Core.WALLPAPER_PREF_DATA, encoded)
                    .putInt(Core.WALLPAPER_PREF_VERSION, version)
                    .commit()
            }
        }

        fun modulePreferences(context: Context): SharedPreferences =
            BridgedPreferences(context.applicationContext.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE))

        private fun syncPreferences(context: Context, remote: SharedPreferences) {
            val local = context.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE)
            val rawLocal = local.all
            val rawRemote = runCatching { remote.all }.getOrDefault(emptyMap())
            val localAll = rawLocal.filterKeys { it != Prefs.WALLPAPER_DATA }
            val remoteAll = rawRemote.filterKeys { it != Prefs.WALLPAPER_DATA }
            val localEditor = local.edit()
            val remoteEditor = remote.edit()
            var localChanged = false
            var remoteChanged = false
            if (rawLocal.containsKey(Prefs.WALLPAPER_DATA)) {
                localEditor.remove(Prefs.WALLPAPER_DATA)
                localChanged = true
            }
            if (rawRemote.containsKey(Prefs.WALLPAPER_DATA)) {
                remoteEditor.remove(Prefs.WALLPAPER_DATA)
                remoteChanged = true
            }
            for ((key, value) in remoteAll) {
                if (!localAll.containsKey(key)) {
                    putValue(localEditor, key, decodeFromRemote(key, value))
                    localChanged = true
                }
            }




            for ((key, value) in localAll) {
                val encoded = Prefs.encodeRemoteValue(value)
                if (remoteAll[key] != encoded) {
                    putValue(remoteEditor, key, encoded)
                    remoteChanged = true
                }
            }
            if (localChanged) localEditor.apply()
            if (remoteChanged) remoteEditor.apply()
        }

        private fun decodeFromRemote(key: String, value: Any?): Any? =
            if (key in setOf(Prefs.HIDDEN_CONTACTS, Prefs.MESSAGE_BLOCK_TALKERS, Prefs.RECALL_RECORDS) && value is String) {
                runCatching {
                    val array = org.json.JSONArray(value)
                    (0 until array.length()).mapNotNull { array.optString(it) }.toSet()
                }.getOrDefault(value)
            } else value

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
