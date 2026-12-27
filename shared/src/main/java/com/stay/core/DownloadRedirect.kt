package com.stay.core

import android.os.Environment
import java.io.File

object DownloadRedirectConfig {

    fun defaultDir(): String {
        val base = Environment.getExternalStorageDirectory()?.absolutePath
            ?.takeIf { it.isNotBlank() }
            ?: "/storage/emulated/0"
        return base.trimEnd('/', '\\') + "/Download/WeiXin"
    }

    fun normalize(rawPath: String): String {
        val normalized = rawPath.trim().replace('\\', '/').trimEnd('/')
        if (normalized.isEmpty()) return defaultDir()
        if (normalized.startsWith("/")) return normalized
        val base = Environment.getExternalStorageDirectory()?.absolutePath
            ?.takeIf { it.isNotBlank() }
            ?: "/storage/emulated/0"
        return File(base, normalized).absolutePath
    }

    fun configuredDir(): String = normalize(Prefs.redirectDownloadPathSaveDir())
}
