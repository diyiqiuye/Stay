package com.stay.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.Toast
import com.stay.R
import com.stay.StayApp
import com.stay.core.Core
import com.stay.core.Prefs
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun uiModulePreferences(context: Context): SharedPreferences =
    StayApp.modulePreferences(context)

internal fun uiReadModuleStatus(context: Context): ModuleStatus {
    val marker = File(context.filesDir, Core.ACTIVATION_MARKER)
    val timestamp = runCatching {
        marker.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull()
    }.getOrNull()
    val bootTime = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
    val fresh = timestamp != null &&
        timestamp >= bootTime - 10_000L &&
        timestamp <= System.currentTimeMillis() + 60_000L
    val active = marker.isFile && fresh

    return ModuleStatus(
        active = active,
        activatedAt = timestamp?.takeIf { active }?.let(::uiFormatTimestamp),
        moduleVersion = uiReadModuleVersion(context),
        wechatVersion = uiReadWeChatVersion(context),
    )
}

private fun uiReadWeChatVersion(context: Context): String = try {
    val info = context.packageManager.getPackageInfo(Core.HOST_PACKAGE, 0)
    "${info.versionName?.takeIf { it.isNotBlank() } ?: "?"} (${info.longVersionCodeCompat()})"
} catch (_: android.content.pm.PackageManager.NameNotFoundException) {
    context.getString(R.string.value_not_installed)
} catch (_: Throwable) {
    context.getString(R.string.value_read_failed)
}

private fun uiReadModuleVersion(context: Context): String = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    "${info.versionName ?: "?"} (${info.longVersionCodeCompat()})"
}.getOrDefault("?")

private fun uiFormatTimestamp(timestamp: Long): String = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
}.getOrDefault("?")

private fun android.content.pm.PackageInfo.longVersionCodeCompat(): Long =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        @Suppress("DEPRECATION")
        versionCode.toLong()
    }

internal fun uiRestartWeChat(context: Context) {
    val appContext = context.applicationContext
    Thread {
        fun shell(command: String): String? = runCatching {
            val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            process.waitFor()
            output
        }.getOrNull()

        val keys = listOf(
            "accelerometer_rotation",
            "accelerometer_rotation_secondary",
            "user_rotation",
        )
        val before = keys.associateWith { key -> shell("settings get system $key") }
        shell("am force-stop ${Core.HOST_PACKAGE}")
        Thread.sleep(1000L)
        Handler(Looper.getMainLooper()).post {
            val launched = runCatching {
                val intent = appContext.packageManager.getLaunchIntentForPackage(Core.HOST_PACKAGE)
                    ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(Core.HOST_PACKAGE, "com.tencent.mm.ui.LauncherUI")
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                appContext.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) {
                Thread {
                    repeat(4) { attempt ->
                        Thread.sleep(if (attempt == 0) 350L else 400L)
                        keys.forEach { key ->
                            val original = before[key]
                            if (!original.isNullOrBlank()) {
                                val current = shell("settings get system $key")
                                if (current != original) {
                                    shell("settings put system $key $original")
                                }
                            }
                        }
                    }
                }.start()
            }
            Toast.makeText(
                appContext,
                if (launched) R.string.restarting_wechat else R.string.restart_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }.start()
}

internal fun uiEnsureFeatureDefaults(context: Context) {
    val prefs = uiModulePreferences(context)
    val editor = prefs.edit()
    var changed = false
    val all = allFeatureSpecs()

    val baselineKey = "shanhai_config_baseline_v1"
    if (!prefs.contains(baselineKey)) {
        all.forEach { editor.putBoolean(it.key, it.default) }
        editor.putBoolean(Prefs.VERBOSE, false)
        editor.remove("theme_enabled")
        editor.remove("theme_current_id")
        editor.remove("bubble_skin_enabled")
        editor.putBoolean(baselineKey, true)
        changed = true
    } else {
        all.forEach { spec ->
            if (!prefs.contains(spec.key)) {
                editor.putBoolean(spec.key, spec.default)
                changed = true
            }
        }
    }
    if (changed) editor.apply()
}

internal fun uiReadAvatarMap(prefs: SharedPreferences): Map<String, String> =
    uiReadJsonMap(prefs, Core.CUSTOM_AVATARS)

internal fun uiReadAvatarNames(prefs: SharedPreferences): Map<String, String> =
    uiReadJsonMap(prefs, Core.CUSTOM_AVATAR_NAMES)

private fun uiReadJsonMap(prefs: SharedPreferences, key: String): Map<String, String> {
    val raw = prefs.getString(key, null) ?: return emptyMap()
    return runCatching {
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { name ->
                val value = obj.optString(name)
                if (name.isNotBlank() && value.isNotBlank()) put(name, value)
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun uiSaveCustomAvatar(
    context: Context,
    username: String,
    display: String,
    base64: String,
) {
    val prefs = uiModulePreferences(context)
    val avatars = uiReadAvatarMap(prefs).toMutableMap().apply { put(username, base64) }
    val names = uiReadAvatarNames(prefs).toMutableMap().apply { put(username, display) }
    uiWriteAvatarConfig(prefs, avatars, names)
}

internal fun uiRemoveCustomAvatar(context: Context, username: String) {
    val prefs = uiModulePreferences(context)
    val avatars = uiReadAvatarMap(prefs).toMutableMap().apply { remove(username) }
    val names = uiReadAvatarNames(prefs).toMutableMap().apply { remove(username) }
    uiWriteAvatarConfig(prefs, avatars, names)
}

private fun uiWriteAvatarConfig(
    prefs: SharedPreferences,
    avatars: Map<String, String>,
    names: Map<String, String>,
) {
    val avatarObj = JSONObject().apply { avatars.forEach { (k, v) -> put(k, v) } }
    val nameObj = JSONObject().apply { names.forEach { (k, v) -> put(k, v) } }
    prefs.edit()
        .putString(Core.CUSTOM_AVATARS, avatarObj.toString())
        .putString(Core.CUSTOM_AVATAR_NAMES, nameObj.toString())
        .putString(Core.CUSTOM_AVATAR_REVISION, System.currentTimeMillis().toString())
        .apply()
}

internal fun uiEncodeAvatar(context: Context, uri: android.net.Uri): String? {
    return try {
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("openInputStream returned null")
        if (bytes.isEmpty()) throw IllegalStateException("empty image stream")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            Log.e(
                "ShanhaiAvatar",
                "bounds decode failed: mime=${resolver.getType(uri)} size=${bytes.size}",
            )
            return null
        }

        var sample = 1
        while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IllegalStateException("full decode failed ${bounds.outWidth}x${bounds.outHeight}")

        val sourceWidth = source.width
        val sourceHeight = source.height
        val side = minOf(sourceWidth, sourceHeight).coerceAtLeast(1)
        val left = (sourceWidth - side) / 2
        val top = (sourceHeight - side) / 2
        val cropped = Bitmap.createBitmap(source, left, top, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        val jpeg = out.toByteArray()

        if (source !== cropped) source.recycle()
        if (cropped !== scaled) cropped.recycle()
        scaled.recycle()

        Log.i("ShanhaiAvatar", "encoded ${sourceWidth}x${sourceHeight} -> ${jpeg.size} bytes")
        Base64.encodeToString(jpeg, Base64.NO_WRAP)
    } catch (t: Throwable) {
        Log.e("ShanhaiAvatar", "encodeAvatar exception: $uri", t)
        null
    }
}
