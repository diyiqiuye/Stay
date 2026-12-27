package com.stay.hook

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.stay.core.Core
import com.stay.core.DownloadRedirectConfig
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.io.File
import java.io.FileInputStream
import java.lang.reflect.Field
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object RedirectDownloadPathHook {

    private const val TAG = "RedirectDownloadPath"

    @Volatile
    private var installed = false

    @Volatile
    private var attachmentDirCache: String? = null

    private val pendingMsgXml = ThreadLocal<String>()
    private val pendingTargets = ConcurrentHashMap<String, String>()
    private val repairedPaths = ConcurrentHashMap<String, String>()

    private val exportExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Stay-DownloadRedirect").apply { isDaemon = true }
    }

    fun install() {
        if (installed) return
        installed = true
        var count = 0

        // Capture x7.b("attachment") result so we know WeChat's private attachment dir.
        // Do not modify it: WeChat must keep writing to its own writable directory.
        Symbols.redirectDownloadFile?.let { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.redirectDownloadPathEnabled()) return
                        val type = param.args.getOrNull(0) as? String ?: return
                        val dir = param.result as? String ?: return
                        if (type != "attachment") return
                        cacheAttachmentDir(dir)
                    }
                })
                count++
            }.onFailure { Log2.w("[$TAG] hook attachment dir failed: ${it.message}") }
        } ?: Log2.w("[$TAG] symbol attachment dir missing")

        // k0.v(long, talker, msgXml, downloadPath) calls k0.w synchronously.
        // Pass msgXml to k0.w via ThreadLocal so k0.w can derive the display file name.
        Symbols.redirectInitAttach?.let { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.redirectDownloadPathEnabled()) {
                            pendingMsgXml.remove()
                            return
                        }
                        val msgXml = param.args.getOrNull(2) as? String
                        if (msgXml == null) pendingMsgXml.remove() else pendingMsgXml.set(msgXml)
                    }

                    override fun afterHookedMethod(param: HookParam) {
                        pendingMsgXml.remove()
                    }
                })
                count++
            }.onFailure { Log2.w("[$TAG] hook init attach failed: ${it.message}") }
        } ?: Log2.w("[$TAG] symbol init attach missing")

        // k0.w(destPath, msgId, talker, ...) inserts the attachment DB record.
        // Keep WeChat's own private path intact; only remember where the completed
        // file should be exported afterwards.
        Symbols.redirectInsertAttach?.let { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.redirectDownloadPathEnabled()) return
                        val currentPath = param.args.getOrNull(0) as? String ?: return
                        if (!looksLikeWechatAttachPath(currentPath)) return
                        val targetName = resolveTargetName(pendingMsgXml.get(), currentPath)
                        pendingTargets[normalizePath(currentPath)] = targetName
                        Log2.i("[$TAG] track download path=$currentPath name=$targetName")
                    }
                })
                count++
            }.onFailure { Log2.w("[$TAG] hook insert attach failed: ${it.message}") }
        } ?: Log2.w("[$TAG] symbol insert attach missing")

        // WeChat moves the finished temp file into its attachment dir through d7.x / d7.c.
        // Hook after completion and export a copy to the user's chosen directory.
        Symbols.redirectMoveFile?.let { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (param.result != true) return
                        val dest = param.args.getOrNull(1) as? String ?: return
                        handleCompletedFile(dest)
                    }
                })
                count++
            }.onFailure { Log2.w("[$TAG] hook move file failed: ${it.message}") }
        } ?: Log2.w("[$TAG] symbol move file missing")

        Symbols.redirectCopyFile?.let { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val copied = (param.result as? Number)?.toLong() ?: return
                        if (copied < 0L) return
                        val dest = param.args.getOrNull(1) as? String ?: return
                        handleCompletedFile(dest)
                    }
                })
                count++
            }.onFailure { Log2.w("[$TAG] hook copy file failed: ${it.message}") }
        } ?: Log2.w("[$TAG] symbol copy file missing")

        // Repair old attachment records whose path was rewritten to the public
        // download directory by previous builds. WeChat cannot write there directly.
        Symbols.redirectAttachInfo?.let { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.redirectDownloadPathEnabled()) return
                        val record = param.result ?: return
                        val msgId = (param.args.getOrNull(0) as? Number)?.toLong() ?: 0L
                        val talker = param.args.getOrNull(1) as? String
                        repairAttachRecord(record, msgId, talker)
                    }
                })
                count++
            }.onFailure { Log2.w("[$TAG] hook attach info failed: ${it.message}") }
        } ?: Log2.w("[$TAG] symbol attach info missing")

        Log2.i("[$TAG] installed hooks=$count")
    }

    private fun cacheAttachmentDir(dir: String) {
        val normalized = normalizePath(dir)
        if (normalized.isNotEmpty()) attachmentDirCache = normalized
    }

    private fun internalAttachmentDir(): String? {
        attachmentDirCache?.let { return it }
        val method = Symbols.redirectDownloadFile ?: return null
        val dir = runCatching { method.invoke(null, "attachment") as? String }.getOrNull() ?: return null
        cacheAttachmentDir(dir)
        return attachmentDirCache
    }

    private fun handleCompletedFile(dest: String) {
        if (!Prefs.redirectDownloadPathEnabled()) return
        if (isUnderSaveDir(dest)) return

        val normalizedDest = normalizePath(dest)
        val trackedName = pendingTargets.remove(normalizedDest)
        val targetName = trackedName ?: run {
            if (!isUnderInternalAttachment(dest)) return
            dest.replace('\\', '/').substringAfterLast('/').takeIf { it.isNotBlank() }
        } ?: return

        val source = File(dest)
        if (!source.isFile) {
            Log2.w("[$TAG] completed file not found: $dest")
            return
        }

        val saveDir = DownloadRedirectConfig.configuredDir()
        Log2.i("[$TAG] export start ${source.name} -> $saveDir")
        exportExecutor.execute {
            val ok = runCatching { exportFile(source, targetName, saveDir) }
                .onFailure { Log2.w("[$TAG] export exception: ${it.message}", it) }
                .getOrDefault(false)
            if (ok) {
                Log2.i("[$TAG] export success ${source.name} -> $saveDir/$targetName")
            } else {
                Log2.w("[$TAG] export failed ${source.name} -> $saveDir/$targetName")
            }
        }
    }

    private fun exportFile(source: File, fileName: String, saveDir: String): Boolean {
        if (exportToMediaStore(source, fileName, saveDir)) return true
        return exportToDirectFile(source, fileName, saveDir)
    }

    private fun exportToMediaStore(source: File, fileName: String, saveDir: String): Boolean {
        val context = Core.app ?: return false
        val (collection, relativePath) = toMediaStoreTarget(saveDir, fileName) ?: return false
        val resolver = context.contentResolver
        val displayName = chooseAvailableDisplayName(resolver, collection, relativePath, fileName)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeTypeOf(displayName))
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }
            .onFailure { Log2.w("[$TAG] MediaStore insert failed for $relativePath$displayName: ${it.message}") }
            .getOrNull() ?: return false

        val error = runCatching {
            FileInputStream(source).use { input ->
                val output = resolver.openOutputStream(uri) ?: error("openOutputStream returned null")
                output.use { input.copyTo(it) }
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        }.exceptionOrNull()
        if (error == null) return true

        Log2.w("[$TAG] MediaStore copy failed for $uri: ${error.message}")
        runCatching { resolver.delete(uri, null, null) }
        return false
    }

    private fun toMediaStoreTarget(saveDir: String, fileName: String): Pair<Uri, String>? {
        val primary = Environment.getExternalStorageDirectory()?.absolutePath
            ?.trimEnd('/', '\\')
            ?.takeIf { it.isNotBlank() } ?: return null
        val normalized = normalizePath(saveDir)
        val prefix = "$primary/"
        if (!normalized.startsWith(prefix)) return null
        val relative = normalized.substring(prefix.length).trim('/')
        if (relative.isEmpty()) return null
        val segments = relative.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty() || segments.any { it == "." || it == ".." }) return null
        val relativePath = segments.joinToString("/") + "/"
        val top = segments[0].lowercase(Locale.ROOT)
        val mime = mimeTypeOf(fileName)
        val collection = when (top) {
            "download" -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            "pictures", "dcim" -> if (mime.startsWith("image/")) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            "movies" -> if (mime.startsWith("video/")) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            "music" -> if (mime.startsWith("audio/")) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            else -> MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        return collection to relativePath
    }

    private fun chooseAvailableDisplayName(
        resolver: ContentResolver,
        collection: Uri,
        relativePath: String,
        fileName: String,
    ): String {
        if (!existsInMediaStore(resolver, collection, relativePath, fileName)) return fileName
        repeat(19) { index ->
            val candidate = "${index + 1}_$fileName"
            if (!existsInMediaStore(resolver, collection, relativePath, candidate)) return candidate
        }
        val dotIndex = fileName.lastIndexOf('.')
        val prefix = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val suffix = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        return "${prefix}_${System.currentTimeMillis()}$suffix"
    }

    private fun existsInMediaStore(
        resolver: ContentResolver,
        collection: Uri,
        relativePath: String,
        displayName: String,
    ): Boolean {
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?"
        return runCatching {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                selection,
                arrayOf(relativePath, displayName),
                null,
            )?.use { it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    private fun mimeTypeOf(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotEmpty()) {
            runCatching {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return "application/octet-stream"
    }

    private fun exportToDirectFile(source: File, fileName: String, saveDir: String): Boolean {
        val dir = File(saveDir)
        if (!dir.isDirectory) {
            runCatching { dir.mkdirs() }
        }
        if (!dir.isDirectory) {
            Log2.w("[$TAG] direct export dir unavailable: $saveDir")
            return false
        }
        val target = nextAvailableFile(dir, fileName)
        return runCatching {
            FileInputStream(source).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            true
        }.onFailure {
            Log2.w("[$TAG] direct export failed ${target.absolutePath}: ${it.message}")
        }.getOrDefault(false)
    }

    private fun repairAttachRecord(record: Any, msgId: Long, talker: String?) {
        val path = readStringField(record, "field_fileFullPath") ?: return
        if (!isUnderSaveDir(path)) return
        val internalDir = internalAttachmentDir() ?: return
        if (isUnderDir(path, internalDir)) return

        val fileName = path.replace('\\', '/').substringAfterLast('/').takeIf { it.isNotBlank() } ?: return
        val key = "$msgId|${talker.orEmpty()}|${normalizePath(path)}"
        var internalPath = repairedPaths[key]
        if (internalPath == null) {
            val candidate = nextAvailableFile(File(internalDir), fileName).absolutePath
            internalPath = repairedPaths.putIfAbsent(key, candidate) ?: candidate
        }
        if (!writeStringField(record, "field_fileFullPath", internalPath)) return
        pendingTargets[normalizePath(internalPath)] = fileName
        Log2.i("[$TAG] repair attach path -> $internalPath")
    }

    private fun readStringField(target: Any, name: String): String? {
        val field = findField(target.javaClass, name) ?: return null
        return runCatching { field.get(target) as? String }.getOrNull()
    }

    private fun writeStringField(target: Any, name: String, value: String): Boolean {
        val field = findField(target.javaClass, name) ?: return false
        return runCatching { field.set(target, value) }.isSuccess
    }

    private fun findField(clazz: Class<*>, name: String): Field? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            runCatching {
                val field = current.getDeclaredField(name)
                field.isAccessible = true
                return field
            }
            current = current.superclass
        }
        return null
    }

    private fun resolveTargetName(msgXml: String?, currentPath: String): String {
        val nameFromXml = msgXml?.let { extractOriginalFileName(it) }
        val extFromXml = msgXml?.let { extractXmlTag(it, "fileext") }
        val fallbackName = currentPath
            .replace('\\', '/')
            .substringAfterLast('/')
            .takeIf { it.isNotBlank() }
        return buildFileName(nameFromXml ?: fallbackName, extFromXml)
    }

    private fun buildFileName(rawName: String?, rawExt: String?): String {
        val ext = rawExt.orEmpty()
            .trim()
            .trimStart('.')
            .substringBefore('/')
            .substringBefore('\\')
        val baseName = rawName.orEmpty()
            .trim()
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\u0000-\\u001F]"), "")
            .takeIf { it.isNotBlank() }
            ?: "da_${System.currentTimeMillis()}"

        if (ext.isEmpty()) return baseName
        return if (baseName.lowercase(Locale.ROOT).endsWith(".${ext.lowercase(Locale.ROOT)}")) {
            baseName
        } else {
            "$baseName.$ext"
        }
    }

    private fun nextAvailableFile(dir: File, fileName: String): File {
        val first = File(dir, fileName)
        if (!first.exists()) return first

        repeat(19) { index ->
            val candidate = File(dir, "${index + 1}_$fileName")
            if (!candidate.exists()) return candidate
        }

        val dotIndex = fileName.lastIndexOf('.')
        val prefix = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val suffix = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        return File(dir, "${prefix}_${System.currentTimeMillis()}$suffix")
    }

    private fun normalizePath(path: String): String {
        return path.trim().replace('\\', '/').trimEnd('/')
    }

    private fun isUnderDir(path: String, dir: String): Boolean {
        val target = normalizePath(path)
        val base = normalizePath(dir)
        if (base.isEmpty()) return false
        return target == base || target.startsWith("$base/")
    }

    private fun isUnderSaveDir(path: String): Boolean {
        val configured = DownloadRedirectConfig.configuredDir()
        if (isUnderDir(path, configured)) return true
        val defaultDir = DownloadRedirectConfig.defaultDir()
        return configured != defaultDir && isUnderDir(path, defaultDir)
    }

    private fun isUnderInternalAttachment(path: String): Boolean {
        val internalDir = internalAttachmentDir() ?: return false
        return isUnderDir(path, internalDir)
    }

    @SuppressLint("SdCardPath")
    private fun looksLikeWechatAttachPath(path: String): Boolean {
        val normalized = path.replace('\\', '/').lowercase(Locale.ROOT)
        return normalized.startsWith("wcf://attachment/") ||
            (normalized.contains("/micromsg/") && normalized.contains("/attachment/")) ||
            normalized.startsWith("/data/data/com.tencent.mm/") ||
            normalized.startsWith("/data/user/0/com.tencent.mm/")
    }

    private fun extractOriginalFileName(xml: String): String? {
        val title = extractXmlTag(xml, "title")
        val attachFileName = extractXmlTag(xml, "filename")

        return title
            ?: attachFileName
            ?: extractXmlAttr(xml, "title")
            ?: extractXmlAttr(xml, "filename")
    }

    private fun extractXmlTag(xml: String, tag: String): String? {
        val value = Regex("<$tag(?:\\s[^>]*)?>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL)
            .find(xml)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return value
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }

    private fun extractXmlAttr(xml: String, attr: String): String? {
        val value = Regex(
            """\b$attr\s*=\s*(['"])(.*?)\1""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
            .find(xml)
            ?.groupValues
            ?.getOrNull(2)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return value
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }
}
