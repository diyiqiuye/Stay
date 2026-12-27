package com.stay

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.stay.core.BridgedPreferences
import com.stay.core.Core
import com.stay.core.Prefs
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File

class StayApp : Application(), XposedServiceHelper.OnServiceListener {

    override fun onCreate() {
        super.onCreate()
        Coui.initialize(defaultStyle = CouiMaterial3Style())
        clearActivationMarker()
        runCatching { XposedServiceHelper.registerListener(this) }
    }

    override fun onServiceBind(service: XposedService) {
        val remote = runCatching { service.getRemotePreferences(Core.MODULE_PREFS_NAME) }.getOrNull() ?: return
        synchronized(lock) {
            remotePrefs = remote
            syncPreferences(this, remote)
        }
        writeActivationMarker()
        notifyActivationChanged()
    }

    override fun onServiceDied(service: XposedService) {
        synchronized(lock) {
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
        private var activationListener: (() -> Unit)? = null

        fun setActivationListener(listener: (() -> Unit)?) {
            activationListener = listener
        }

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
                    putValue(localEditor, key, decodeFromRemote(key, value))
                    localChanged = true
                }
            }
            // The UI app's local preferences are authoritative: push every value to
            // LSPosed remote prefs, overwriting stale entries. Set preferences are
            // encoded as JSON strings because LSPosed's daemon cannot deserialize
            // custom Serializable Set implementations across the Binder.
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
