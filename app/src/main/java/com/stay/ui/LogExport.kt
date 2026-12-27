package com.stay.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import com.stay.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogExport {

    private const val SESSION_FILE = "stay_log_session.txt"
    private val STAY_TAGS = setOf(
        "Shanhai", "StayZygisk", "StayLiquidGlass", "StayHook", "LiquidGlass",
        "StayAggregation", "StayQuickPanel",
    )
    private val STAY_TAG_PREFIXES = listOf("Stay", "Shanhai", "LiquidGlass")

    @Volatile
    private var captureProcess: Process? = null

    @Volatile
    private var captureThread: Thread? = null

    @Volatile
    private var capturing: Boolean = false

    val isCapturing: Boolean get() = capturing

    fun startCaptureAndOpenWeChat(context: Context): Boolean {
        if (capturing) return true
        val appContext = context.applicationContext
        val sessionFile = File(appContext.cacheDir, SESSION_FILE)
        runCatching { sessionFile.delete() }
        val process = runCatching {
            ProcessBuilder("su", "-c", "logcat -v threadtime -T 1")
                .redirectErrorStream(true)
                .start()
        }.getOrNull() ?: return false
        captureProcess = process
        capturing = true
        val writer = Thread {
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    sessionFile.outputStream().bufferedWriter(Charsets.UTF_8).use { out ->
                        val buffer = CharArray(4096)
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            out.flush()
                        }
                    }
                }
            }
        }.apply {
            name = "Stay-LogCapture"
            isDaemon = true
            start()
        }
        captureThread = writer
        val launch = appContext.packageManager.getLaunchIntentForPackage("com.tencent.mm")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(launch) }
        } else {
            stopCapture()
            return false
        }
        Toast.makeText(appContext, R.string.log_capture_started, Toast.LENGTH_LONG).show()
        return true
    }

    private fun stopCapture() {
        capturing = false
        val process = captureProcess
        captureProcess = null
        runCatching { process?.destroy() }
        runCatching { captureThread?.join(300) }
        captureThread = null
    }

    fun finishCaptureAsync(context: Context, onDone: (String?) -> Unit) {
        if (!capturing) return
        stopCapture()
        val appContext = context.applicationContext
        val handler = Handler(Looper.getMainLooper())
        Thread {
            val path = export(appContext)
            handler.post {
                onDone(path)
                Toast.makeText(
                    appContext,
                    if (path != null) appContext.getString(R.string.log_export_done, path)
                    else appContext.getString(R.string.log_export_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }.start()
    }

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

        sb.appendLine("=== 会话日志（Stay 相关） ===")
        sb.appendLine(collectSessionLog(context))
        sb.appendLine()

        sb.appendLine("=== 微信崩溃记录 ===")
        sb.appendLine(collectCrashSummary())
        return sb.toString()
    }

    private fun collectSessionLog(context: Context): String {
        val sessionFile = File(context.cacheDir, SESSION_FILE)
        val raw = runCatching { sessionFile.readText(Charsets.UTF_8) }.getOrDefault("")
        if (raw.isBlank()) return "(本次会话未捕获到日志)"
        val filtered = raw.lineSequence().filter { line ->
            val tag = parseTag(line)
            tag != null && (tag in STAY_TAGS || STAY_TAG_PREFIXES.any { tag.startsWith(it) })
        }.toList()
        if (filtered.isEmpty()) return "(本次会话未捕获到 Stay 相关日志)"
        val tail = if (filtered.size > 3000) filtered.takeLast(3000) else filtered
        return buildString {
            if (filtered.size > tail.size) appendLine("... 已截断较早的 ${filtered.size - tail.size} 行 ...")
            tail.forEach { appendLine(it) }
        }
    }

    private fun parseTag(line: String): String? {
        val match = Regex("""^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d+\s+\d+\s+\d+\s+[VDIWEFS]\s+([^:]+):""").find(line)
        return match?.groupValues?.getOrNull(1)?.trim()
    }

    private fun collectCrashSummary(): String {
        val dir = "/data/data/com.tencent.mm/files/crash"
        val listing = runProcess("su", "-c", "ls -t $dir/*.dmp 2>/dev/null | head -3").orEmpty().trim()
        if (listing.isBlank()) return "(未发现崩溃记录)"
        val sb = StringBuilder()
        listing.lines().filter { it.isNotBlank() }.forEachIndexed { index, path ->
            val name = path.substringAfterLast('/')
            sb.appendLine("文件: $name")
            if (index == 0) {
                val head = runProcess("su", "-c", "head -n 60 $path").orEmpty()
                if (head.isNotBlank()) {
                    head.lines().take(60).forEach { sb.appendLine("  $it") }
                }
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    private fun runProcess(vararg command: String): String? = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        process.waitFor()
        out
    }.getOrNull()
}
