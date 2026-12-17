package com.stay.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit

object LauncherIcon {

    private const val ALIAS_NAME = "com.stay.LauncherAlias"
    private const val PREFS = "stay_launcher_icon"
    private const val KEY_PREVIOUS = "previous_show_hidden_icon_apps_enabled"
    private const val GLOBAL_KEY = "show_hidden_icon_apps_enabled"

    fun isHidden(context: Context): Boolean = runCatching {
        val state = context.packageManager.getComponentEnabledSetting(
            ComponentName(context.packageName, ALIAS_NAME)
        )
        state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
    }.getOrDefault(false)

    fun setHiddenAsync(context: Context, hidden: Boolean, onDone: (Boolean) -> Unit) {
        val app = context.applicationContext
        Thread({
            val ok = setHidden(app, hidden)
            Handler(Looper.getMainLooper()).post { onDone(ok) }
        }, "StayLauncherIcon").apply {
            isDaemon = true
            start()
        }
    }

    private fun setHidden(context: Context, hidden: Boolean): Boolean = runCatching {
        val pm = context.packageManager
        val component = ComponentName(context.packageName, ALIAS_NAME)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (hidden) {
            val raw = readGlobalSetting()
            val current = if (raw.isNullOrBlank() || raw == "null") "1" else raw.trim()
            if (current != "0") {
                if (prefs.getString(KEY_PREVIOUS, null) == null) {
                    prefs.edit().putString(KEY_PREVIOUS, current).apply()
                }
                if (!writeGlobalSetting("0")) return false
            }
            pm.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        } else {
            pm.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            val previous = prefs.getString(KEY_PREVIOUS, null)
            if (previous != null) {
                writeGlobalSetting(previous)
                prefs.edit().remove(KEY_PREVIOUS).apply()
            }
        }
        true
    }.getOrDefault(false)

    private fun readGlobalSetting(): String? = runSu("settings get global $GLOBAL_KEY")

    private fun writeGlobalSetting(value: String): Boolean = runSu("settings put global $GLOBAL_KEY $value") != null

    private fun runSu(command: String): String? = runCatching {
        val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(10, TimeUnit.SECONDS)) {
            process.destroy()
            return null
        }
        if (process.exitValue() == 0) output else null
    }.getOrNull()
}
