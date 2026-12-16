package com.stay.ui

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogExport {

    fun export(context: Context): String? {
        return try {
            val body = buildReport(context)
            val name = "Stay-日志-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Stay日志")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                out.write(body.toByteArray(Charsets.UTF_8))
            } ?: return null
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "下载/Stay日志/$name"
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildReport(context: Context): String {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("=== Stay 日志导出 ===")
        sb.appendLine("导出时间: $now")
        sb.appendLine()

        sb.appendLine("=== 设备信息 ===")
        sb.appendLine("厂商: ${Build.MANUFACTURER}")
        sb.appendLine("型号: ${Build.MODEL}")
        sb.appendLine("设备: ${Build.DEVICE}")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("显示: ${Build.DISPLAY}")
        sb.appendLine("指纹: ${Build.FINGERPRINT}")
        sb.appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.appendLine("语言: ${Locale.getDefault()}")
        sb.appendLine()

        sb.appendLine("=== 模块信息 ===")
        runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            sb.appendLine("模块版本: ${pi.versionName} (${pi.longVersionCode})")
        }
        runCatching {
            val wi = context.packageManager.getPackageInfo("com.tencent.mm", 0)
            sb.appendLine("微信版本: ${wi.versionName} (${wi.longVersionCode})")
        }
        runCatching {
            val st = uiReadModuleStatus(context)
            sb.appendLine("模块状态: active=${st.active} activatedAt=${st.activatedAt}")
            sb.appendLine("界面风格: ${UiStyleStore.read(context).displayName}")
        }
        sb.appendLine()

        sb.appendLine("=== 模块配置 ===")
        runCatching {
            val prefs = uiModulePreferences(context)
            prefs.all.entries.sortedBy { it.key }.forEach { (k, v) ->
                sb.appendLine("$k = $v")
            }
        }
        sb.appendLine()

        sb.appendLine("=== logcat ===")
        sb.appendLine(collectLogcat())
        sb.appendLine()

        sb.appendLine("=== LSPosed 模块日志 ===")
        sb.appendLine(collectLsposedLog())
        return sb.toString()
    }

    private fun collectLogcat(): String {
        return runProcess("su", "-c", "logcat -d -v threadtime -t 15000")
            ?: runProcess("logcat", "-d", "-v", "threadtime", "-t", "15000")
            ?: ""
    }

    private fun collectLsposedLog(): String {
        val text = runProcess("su", "-c", "cat /data/adb/lspd/log/modules_*.log")
            ?: return ""
        val lines = text.lineSequence().filter { it.contains("com.stay") }.toList()
        return if (lines.size > 3000) lines.takeLast(3000).joinToString("\n") else lines.joinToString("\n")
    }

    private fun runProcess(vararg command: String): String? = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        process.waitFor()
        out
    }.getOrNull()
}
