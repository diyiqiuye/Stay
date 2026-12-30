package com.stay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.stay.StayApp
import com.stay.core.Prefs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

internal fun uiWallpaperFile(context: Context): File =
    File(context.applicationContext.filesDir, "wallpaper.img")

internal fun uiSaveWallpaper(context: Context, uri: Uri): Boolean = runCatching {
    val app = context.applicationContext
    val resolver = app.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
    var sample = 1
    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxDim / sample > 1280) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return false
    val bytes = ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        out.toByteArray()
    }
    val file = uiWallpaperFile(app)
    FileOutputStream(file).use { it.write(bytes) }
    bitmap.recycle()
    val version = (System.currentTimeMillis() / 1000L).toInt()
    StayApp.publishWallpaper(app, version)
    val prefs = uiModulePreferences(app)
    val editor = prefs.edit()
        .putBoolean(Prefs.WALLPAPER_ENABLED, true)
        .putInt(Prefs.WALLPAPER_VERSION, version)
        .remove(Prefs.WALLPAPER_DATA)
    if (!prefs.contains(Prefs.WALLPAPER_ALPHA)) {
        editor.putFloat(Prefs.WALLPAPER_ALPHA, 0.15f)
    }
    editor.apply()
    true
}.getOrDefault(false)

internal fun uiClearWallpaper(context: Context) {
    val app = context.applicationContext
    uiWallpaperFile(app).delete()
    uiModulePreferences(app).edit()
        .putBoolean(Prefs.WALLPAPER_ENABLED, false)
        .putInt(Prefs.WALLPAPER_VERSION, 0)
        .remove(Prefs.WALLPAPER_DATA)
        .apply()
    StayApp.publishWallpaper(app)
}

internal fun uiSetWallpaperEnabled(context: Context, enabled: Boolean) {
    val app = context.applicationContext
    val hasFile = uiWallpaperFile(app).isFile
    val nextVersion = if (enabled && hasFile) (System.currentTimeMillis() / 1000L).toInt() else 0
    if (nextVersion > 0) StayApp.publishWallpaper(app, nextVersion)
    uiModulePreferences(app).edit()
        .putBoolean(Prefs.WALLPAPER_ENABLED, enabled && hasFile)
        .putInt(Prefs.WALLPAPER_VERSION, nextVersion)
        .apply()
    if (nextVersion <= 0) StayApp.publishWallpaper(app)
}

internal fun uiSetWallpaperAlpha(context: Context, alpha: Float) {
    val app = context.applicationContext
    uiModulePreferences(app).edit()
        .putFloat(Prefs.WALLPAPER_ALPHA, alpha.coerceIn(0.10f, 0.50f))
        .apply()
}
