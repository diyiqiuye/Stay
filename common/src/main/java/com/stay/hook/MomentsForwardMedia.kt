package com.stay.hook

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.stay.core.Core
import com.stay.core.Log2
import com.stay.group.GroupResolver
import com.stay.hook.MomentsForwardHook.SnsSnapshot
import com.stay.hook.MomentsForwardHook.Symbols
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

 
internal object MomentsForwardMedia {

    private const val TAG = "MomentsForward"
    private val counter = AtomicInteger()
    private val mainHandler = Handler(Looper.getMainLooper())

    private data class MediaItem(
        val native: Any?,
        val id: String?,
        val type: Int,
        val url: String?,
        val thumbUrl: String?,
        val liveVideo: MediaItem?,
    )

    private data class ForwardContent(
        val text: String,
        val type: Int,
        val media: List<MediaItem>,
        val snsTableId: String?,
        val createTime: Int,
        val cardTitle: String?,
        val cardUrl: String?,
        val cardDesc: String?,
    )

    private data class PreparedMedia(
        val imagePaths: List<String>,
        val liveVideos: Map<Int, String>,
        val videoPath: String?,
        val videoThumb: String?,
    )

    private val CARD_TYPES = setOf(3, 4, 5, 14, 18, 19, 28, 36, 42, 47)

    private fun toast(msg: String) {
        runCatching {
            Core.app?.let { Toast.makeText(it, msg, Toast.LENGTH_SHORT).show() }
        }
    }

    fun repost(snapshot: SnsSnapshot, s: Symbols) {
        val activity = snapshot.activity ?: run { toast("无法打开朋友圈编辑器"); return }
        val content = parse(snapshot, s)
        if (content == null) {
            toast("无法读取该朋友圈内容")
            return
        }
        toast("正在准备转发内容…")
        Thread({
            val prepared = runCatching { prepare(content, s) }
                .onFailure { Log2.w("[$TAG] prepare failed: ${it.message}", it) }
                .getOrNull()
            mainHandler.post {
                if (prepared == null) {
                    toast("媒体缓存失败，请稍后重试")
                    return@post
                }
                runCatching { launchEditor(activity, content, prepared, s) }
                    .onFailure {
                        Log2.w("[$TAG] open editor failed: ${it.message}", it)
                        toast("打开朋友圈编辑器失败")
                    }
            }
        }, "StaySnsForwardPrepare").apply { isDaemon = true; start() }
    }

    fun quickRepost(snapshot: SnsSnapshot, s: Symbols) {
        val content = parse(snapshot, s)
        if (content == null) {
            toast("无法读取该朋友圈内容")
            return
        }
        toast("正在一键转发…")
        Thread({
            val prepared = runCatching { prepare(content, s) }
                .onFailure { Log2.w("[$TAG] quick prepare failed: ${it.message}", it) }
                .getOrNull()
            if (prepared == null) {
                mainHandler.post { toast("媒体缓存失败，请稍后重试") }
                return@Thread
            }
            val ok = runCatching { publish(content, prepared, s) }
                .onFailure { Log2.w("[$TAG] quick publish failed: ${it.message}", it) }
                .getOrDefault(false)
            mainHandler.post { toast(if (ok) "已发布到朋友圈" else "一键转发失败，请尝试「转发」") }
        }, "StaySnsQuickForward").apply { isDaemon = true; start() }
    }

     
    fun forwardToFriends(snapshot: SnsSnapshot, s: Symbols) {
        val activity = snapshot.activity ?: run { toast("无法读取当前页面"); return }
        if (activity.isFinishing || activity.isDestroyed) return
        val content = parse(snapshot, s)
        if (content == null) {
            toast("无法读取该朋友圈内容")
            return
        }
        val loading = runCatching { StaySheet.showLoading(activity, "正在载入联系人…") }
            .getOrNull()
        Thread({
            val rows = runCatching { GroupResolver.allBlockTargets() }
                .onFailure { Log2.w("[$TAG] load contacts failed: ${it.message}") }
                .getOrDefault(emptyList())
            mainHandler.post {
                loading?.close()
                if (activity.isFinishing || activity.isDestroyed) return@post
                val contacts = rows.map {
                    StaySheet.ContactRow(it.username, it.display.ifBlank { it.username })
                }
                if (contacts.isEmpty()) {
                    toast("暂无可转发的联系人")
                    return@post
                }
                runCatching {
                    StaySheet.showFriendPicker(
                        activity = activity,
                        title = "转发给好友",
                        contacts = contacts,
                        onConfirm = { targets ->
                            startForwardToTargets(activity, content, targets, s)
                        },
                    )
                }.onFailure {
                    Log2.w("[$TAG] friend picker failed: ${it.message}", it)
                    toast("无法打开好友列表")
                }
            }
        }, "StaySnsContacts").apply { isDaemon = true; start() }
    }

    private data class ShareCard(
        val title: String,
        val description: String,
        val url: String,
        val thumbData: ByteArray?,
    )

    private fun startForwardToTargets(
        activity: Activity,
        content: ForwardContent,
        targets: List<String>,
        s: Symbols,
    ) {
        if (targets.isEmpty()) return
        val loading = runCatching { StaySheet.showLoading(activity, "正在准备转发内容…") }.getOrNull()
        Thread({
            val prepared = runCatching { prepare(content, s) }
                .onFailure { Log2.w("[$TAG] forward prepare failed: ${it.message}") }
                .getOrNull()
            val cardUrl = content.cardUrl?.takeIf {
                it.startsWith("http://") || it.startsWith("https://")
            }


            val shareCard = if (!cardUrl.isNullOrBlank() && content.type !in setOf(1, 54, 15, 5)) {
                runCatching { buildShareCard(content, prepared, cardUrl) }
                    .onFailure { Log2.w("[$TAG] build card failed: ${it.message}") }
                    .getOrNull()
            } else null
            val videoPath = prepared?.videoPath
            val imagePaths = prepared?.imagePaths.orEmpty()
            val text = content.text
            val hasMedia = videoPath != null || imagePaths.isNotEmpty()
            var ok = 0
            val details = ArrayList<String>()
            for (target in targets) {
                if (shareCard != null) {
                    val ret = runCatching { sendShareCard(target, shareCard, s) }.getOrDefault(-99)
                    details += "$target:card=$ret"
                    if (ret >= 0) ok++
                    runCatching { Thread.sleep(220L) }
                    continue
                }
                var targetOk = true
                var attempted = false
                val steps = ArrayList<String>()
                if (text.isNotBlank()) {
                    attempted = true
                    val sent = runCatching { ForwardMessagesHook.sendTextMessage(target, text) }
                        .getOrDefault(false)
                    steps += "text=${if (sent) 1 else 0}"
                    if (!sent) targetOk = false
                    runCatching { Thread.sleep(260L) }
                }
                if (videoPath != null) {
                    attempted = true
                    val sent = runCatching { sendVideoMessage(target, videoPath, prepared?.videoThumb, s) }
                        .getOrDefault(false)
                    steps += "video=${if (sent) 1 else 0}"
                    if (!sent) targetOk = false
                    runCatching { Thread.sleep(320L) }
                } else if (imagePaths.isNotEmpty()) {
                    attempted = true
                    var imgOk = 0
                    for (path in imagePaths) {
                        val sent = runCatching { sendImagePathMessage(target, path, s) }
                            .getOrDefault(false)
                        if (sent) imgOk++
                        runCatching { Thread.sleep(300L) }
                    }
                    steps += "img=$imgOk/${imagePaths.size}"
                    if (imgOk != imagePaths.size) targetOk = false
                }
                if (!attempted) {
                    targetOk = false
                    steps += "empty"
                }
                if (targetOk) ok++
                details += "$target:${steps.joinToString("+")}"
            }
            mainHandler.post {
                loading?.close()
                if (shareCard == null && !hasMedia && text.isBlank()) {
                    toast("该内容暂不支持转发")
                } else {
                    toast(if (ok == targets.size) "已转发给 $ok 位好友/群聊" else "转发完成 $ok/${targets.size}")
                }
            }
        }, "StaySnsForwardFriends").apply { isDaemon = true; start() }
    }

    private fun buildShareCard(
        content: ForwardContent,
        prepared: PreparedMedia?,
        url: String,
    ): ShareCard {
        val rawText = content.text.trim()
        val firstLine = rawText.lineSequence().firstOrNull()?.trim().orEmpty()
        val title = firstLine.takeIf { it.isNotEmpty() }?.let { if (it.length > 64) it.take(64) + "…" else it }
            ?: content.cardTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: "朋友圈分享"
        val desc = content.cardDesc?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (rawText.length > firstLine.length + 4) rawText.replace('\n', ' ').take(180) else rawText.take(180)
        val thumbSource = prepared?.imagePaths?.firstOrNull() ?: prepared?.videoThumb ?: prepared?.videoPath
        val thumb = runCatching { buildThumbData(thumbSource) }.getOrNull()
        return ShareCard(title, desc.take(1024), url, thumb)
    }

    private fun buildThumbData(path: String?): ByteArray? {
        if (path.isNullOrBlank()) return null
        var bmp = BitmapFactory.decodeFile(path)
        if (bmp == null) {
            bmp = runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(path)
                val frame = retriever.frameAtTime
                retriever.release()
                frame
            }.getOrNull()
        }
        val source = bmp ?: return null
        val maxSide = maxOf(source.width, source.height).coerceAtLeast(1)
        val scale = min(1f, 200f / maxSide)
        val scaled = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else source
        var result: ByteArray? = null
        for (quality in intArrayOf(82, 65, 50, 36)) {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val bytes = out.toByteArray()
            result = bytes
            if (bytes.size <= 32 * 1024) break
        }
        return result
    }

    private fun sendShareCard(target: String, card: ShareCard, s: Symbols): Int {
        val method = s.sendAppMsg ?: run {
            Log2.w("[$TAG] sendShareCard: AppMsgLogic 锚点未解析")
            return -1
        }
        return runCatching {
            val loader = MomentsForwardHook.hostLoader ?: method.declaringClass.classLoader
            val webCls = Class.forName("com.tencent.mm.opensdk.modelmsg.WXWebpageObject", false, loader)
            val webObj = webCls.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            setFieldRecursive(webObj, "webpageUrl", card.url)
            val msgCls = Class.forName("com.tencent.mm.opensdk.modelmsg.WXMediaMessage", false, loader)
            val msg = runCatching {
                msgCls.getDeclaredConstructor(webCls).apply { isAccessible = true }.newInstance(webObj)
            }.getOrElse {
                msgCls.getDeclaredConstructor().apply { isAccessible = true }.newInstance().also { m ->
                    setFieldRecursive(m, "mediaObject", webObj)
                }
            }
            setFieldRecursive(msg, "title", card.title)
            setFieldRecursive(msg, "description", card.description)
            card.thumbData?.let { setFieldRecursive(msg, "thumbData", it) }
            val session = "Stay_sns_${System.currentTimeMillis()}"
            val ret = method.invoke(null, msg, "wx4310bbd51be7d979", "WeChat", target, 2, session) as? Int ?: -1
            ret
        }.onFailure { Log2.w("[$TAG] sendShareCard failed target=$target: ${it.message}", it) }.getOrDefault(-1)
    }

    private fun sendImagePathMessage(target: String, imagePath: String, s: Symbols): Boolean {
        val method = s.sendImagePath ?: run {
            Log2.w("[$TAG] sendImage: 原生发图锚点未解析")
            return false
        }
        return runCatching {
            val serviceGet = com.stay.dex.Symbols.serviceGet ?: run {
                Log2.w("[$TAG] sendImage: serviceGet 未解析")
                return false
            }
            serviceGet.isAccessible = true
            val service = serviceGet.invoke(null, method.declaringClass) ?: runCatching {
                method.declaringClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            }.getOrNull() ?: run {
                Log2.w("[$TAG] sendImage: 取不到发送服务 ${method.declaringClass.name}")
                return false
            }
            val types = method.parameterTypes
            val args = arrayOfNulls<Any?>(types.size)
            for (i in types.indices) {
                val t = types[i]
                args[i] = when {
                    i == 0 && Context::class.java.isAssignableFrom(t) -> Core.app
                    i == 1 && t == String::class.java -> target
                    i == 2 && t == String::class.java -> imagePath
                    t == Int::class.javaPrimitiveType || t == Integer::class.java -> if (i == 3) 1 else 0
                    t == Boolean::class.javaPrimitiveType || t == java.lang.Boolean::class.java -> false
                    t == String::class.java -> ""
                    else -> null
                }
            }
            method.isAccessible = true
            method.invoke(service, *args)
            true
        }.onFailure {
            Log2.w("[$TAG] sendImage failed target=$target: ${it.message}", it)
        }.getOrDefault(false)
    }

    private fun sendVideoMessage(
        target: String,
        videoPath: String,
        thumbPath: String?,
        s: Symbols,
    ): Boolean {
        val paramsCtor = s.videoParamsCtor ?: run {
            Log2.w("[$TAG] sendVideo: VideoSendParams 构造器未解析")
            return false
        }
        val elementCtor = s.videoElementCtor ?: run {
            Log2.w("[$TAG] sendVideo: Element 构造器未解析")
            return false
        }
        val optionCtor = s.videoOptionCtor ?: run {
            Log2.w("[$TAG] sendVideo: Option 构造器未解析")
            return false
        }
        val gallery = s.videoGalleryConst ?: run {
            Log2.w("[$TAG] sendVideo: FromGallery 枚举未解析")
            return false
        }
        val createTask = s.videoCreateTask ?: run {
            Log2.w("[$TAG] sendVideo: 创建任务方法未解析")
            return false
        }
        val filenameMethod = s.videoFilename ?: run {
            Log2.w("[$TAG] sendVideo: 文件名生成方法未解析")
            return false
        }
        val submit = s.videoSubmit ?: run {
            Log2.w("[$TAG] sendVideo: sendAsync 方法未解析")
            return false
        }
        return runCatching {
            val owner = s.videoSubmitOwner ?: run {
                val serviceGet = com.stay.dex.Symbols.serviceGet ?: run {
                    Log2.w("[$TAG] sendVideo: serviceGet 未解析")
                    return false
                }
                serviceGet.isAccessible = true
                serviceGet.invoke(null, submit.declaringClass) ?: run {
                    Log2.w("[$TAG] sendVideo: 取不到 VideoSendFeatureService 实例")
                    return false
                }
            }
            val thumb = ensureVideoThumb(videoPath, thumbPath) ?: run {
                Log2.w("[$TAG] sendVideo: 缩略图生成失败")
                return false
            }
            val filename = filenameMethod.invoke(null, target) as? String
            if (filename.isNullOrBlank()) {
                Log2.w("[$TAG] sendVideo: 文件名生成失败")
                return false
            }
            val element = elementCtor.newInstance(filename, videoPath, thumb, false, 0, null, null, 0x60, null)
            val option = optionCtor.newInstance(gallery)
            val params = paramsCtor.newInstance(target, element, false, option)
            val task = createTask.invoke(owner, params) ?: run {
                Log2.w("[$TAG] sendVideo: 创建任务失败")
                return false
            }
            submit.invoke(owner, task)
            true
        }.onFailure {
            Log2.w("[$TAG] sendVideo failed target=$target: ${it.message}", it)
        }.getOrDefault(false)
    }

    private fun ensureVideoThumb(videoPath: String, preferred: String?): String? {
        if (!preferred.isNullOrBlank()) {
            val f = File(preferred)
            if (f.isFile && f.length() > 0) return preferred
        }
        return runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(videoPath)
            val frame = retriever.frameAtTime
            retriever.release()
            if (frame == null) null else {
                val out = File(cacheDir(), "stay_sns_fwd_vthumb_${counter.incrementAndGet()}.jpg")
                out.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                out.takeIf { it.length() > 0 }?.absolutePath
            }
        }.getOrNull()
    }

    private fun setFieldRecursive(obj: Any, name: String, value: Any?) {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                runCatching { f.isAccessible = true }
                runCatching { f.set(obj, value) }
                return
            }
            c = c.superclass
        }
    }



    private fun parse(snapshot: SnsSnapshot, s: Symbols): ForwardContent? {
        val timeline = snapshot.timeline
            ?: runCatching { snapshot.snsInfo?.javaClass?.getMethod("getTimeLine")?.invoke(snapshot.snsInfo) }.getOrNull()
            ?: return null
        val text = runCatching { field(timeline, "ContentDesc") as? String }.getOrDefault("").orEmpty()
        val contentObj = runCatching { field(timeline, "ContentObj") }.getOrNull() ?: return null
        val type = intField(contentObj, "e", 0)
        val mediaList = runCatching {
            @Suppress("UNCHECKED_CAST")
            field(contentObj, "h") as? Collection<Any?>
        }.getOrNull() ?: emptyList()
        val media = mediaList.mapNotNull { parseMedia(it) }
        val snsId = runCatching {
            snapshot.snsInfo?.javaClass?.getMethod("getSnsId")?.invoke(snapshot.snsInfo) as? String
        }.getOrNull() ?: runCatching { field(snapshot.snsInfo, "field_snsId")?.toString() }.getOrNull()
        val createTime = intField(timeline, "CreateTime", 0)
        return ForwardContent(
            text = text,
            type = type,
            media = media,
            snsTableId = snsId,
            createTime = createTime,
            cardTitle = stringField(contentObj, "d"),
            cardUrl = stringField(contentObj, "g"),
            cardDesc = stringField(contentObj, "f590f") ?: stringField(contentObj, "m"),
        )
    }

    private fun parseMedia(raw: Any?): MediaItem? {
        if (raw == null) return null
        val id = stringField(raw, "d")
        val type = intField(raw, "e", 0)
        val url = stringField(raw, "i")
        val thumb = stringField(raw, "o") ?: stringField(raw, "q")
        val liveRaw = runCatching { field(raw, "X") }.getOrNull()
        val live = if (type == 0x36 && liveRaw != null && liveRaw.javaClass == raw.javaClass) {
            parseMedia(liveRaw)
        } else null
        return MediaItem(raw, id, type, url, thumb, live)
    }

    private fun field(obj: Any?, name: String): Any? {
        if (obj == null) return null
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                runCatching { f.isAccessible = true }
                return runCatching { f.get(obj) }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }

    private fun stringField(obj: Any?, name: String): String? = field(obj, name) as? String

    private fun intField(obj: Any?, name: String, def: Int): Int = when (val v = field(obj, name)) {
        is Int -> v
        is Number -> v.toInt()
        else -> def
    }



    private fun prepare(content: ForwardContent, s: Symbols): PreparedMedia? {
        val type = content.type
        if (type == 15 || type == 5) {
            val video = content.media.firstOrNull { it.native != null } ?: return null
            val resolved = ensureVideo(content, video, s) ?: return null
            return PreparedMedia(emptyList(), emptyMap(), resolved.first, resolved.second)
        }
        if (type == 1 || type == 54) {
            val imagePaths = ArrayList<String>()
            val lives = HashMap<Int, String>()
            content.media.forEachIndexed { index, item ->
                val path = ensureImage(item, s) ?: return@forEachIndexed
                imagePaths += path
                item.liveVideo?.let { live ->
                    ensureLiveVideo(content, live, s)?.let { lives[index] = it }
                }
            }
            if (imagePaths.isEmpty()) return null
            return PreparedMedia(imagePaths, lives, null, null)
        }
        return PreparedMedia(emptyList(), emptyMap(), null, null)
    }

    private fun resolveBigImage(item: MediaItem, s: Symbols): String? {
        val root = s.getAccSnsPath?.invoke(null) as? String ?: return null
        val dir = item.id?.let { s.getMediaFilePath?.invoke(null, root, it) as? String } ?: return null
        val name = s.getSnsBigName?.invoke(null, item.native) as? String ?: return null
        return dir + name
    }

    private fun resolveThumbImage(item: MediaItem, s: Symbols): String? {
        val root = s.getAccSnsPath?.invoke(null) as? String ?: return null
        val dir = item.id?.let { s.getMediaFilePath?.invoke(null, root, it) as? String } ?: return null
        val name = s.getSnsThumbName?.invoke(null, item.native) as? String ?: return null
        return dir + name
    }

    private fun ensureImage(item: MediaItem, s: Symbols): String? {
        val big = resolveBigImage(item, s)
        val thumb = resolveThumbImage(item, s)
        if (usableFile(big, s, 256L)) return materialize(big!!, s, ".jpg")
        if (usableFile(thumb, s, 256L)) return materialize(thumb!!, s, ".jpg")
        triggerImageDownload(item, s)
        val deadline = System.currentTimeMillis() + 45_000L
        while (System.currentTimeMillis() < deadline) {
            if (usableFile(big, s, 256L)) return materialize(big!!, s, ".jpg")
            if (usableFile(thumb, s, 256L)) return materialize(thumb!!, s, ".jpg")
            Thread.sleep(400L)
        }
        return null
    }

    private fun triggerImageDownload(item: MediaItem, s: Symbols) {
        val media = item.native ?: return
        val manager = s.getSnsDownManager?.invoke(null) ?: return
        val decode = runCatching { s.decodeElementCtor?.newInstance(media) }.getOrNull() ?: return
        val scene = s.downloadScene ?: return
        runCatching { s.addDownLoadSns?.invoke(manager, media, 2, decode, scene) }
            .onFailure { Log2.w("[$TAG] trigger image download failed: ${it.message}") }
    }

    private fun triggerVideoDownload(content: ForwardContent, item: MediaItem, s: Symbols, scene: Int = 31) {
        val media = item.native ?: return
        val service = s.getSnsVideoService?.invoke(null) ?: return
        val createTime = content.createTime.takeIf { it > 0 } ?: 1
        val mediaId = runCatching { s.genCdnMediaId?.invoke(null, createTime, media) as? String }.getOrNull()
            ?: item.id.orEmpty()
        val localId = content.snsTableId ?: item.id.orEmpty()
        runCatching {
            s.addSnsVideoTask?.invoke(service, media, createTime, localId, false, true, scene, mediaId)
        }
    }

    private fun ensureVideo(content: ForwardContent, item: MediaItem, s: Symbols): Pair<String, String?>? {
        val key = content.snsTableId ?: item.id
        fun candidates(): List<String?> = listOfNotNull(
            key?.let { runCatching { s.getSnsVideoFullPath?.invoke(null, it, item.native) as? String }.getOrNull() },
            key?.let { runCatching { s.isDownloadFinish?.invoke(null, it, item.native) as? String }.getOrNull() },
            runCatching { s.getSnsVideoPath?.invoke(null, item.native) as? String }.getOrNull(),
        )
        fun findUsable(): String? {
            for (candidate in candidates()) {
                val real = materializeVideo(candidate, s) ?: continue
                if (probeVideo(real)) return real
            }
            return null
        }
        findUsable()?.let { return it to videoThumb(item, s) }
        triggerVideoDownload(content, item, s, 31)
        val deadline = System.currentTimeMillis() + 75_000L
        while (System.currentTimeMillis() < deadline) {
            findUsable()?.let { return it to videoThumb(item, s) }
            Thread.sleep(500L)
        }
        return null
    }

    private fun ensureLiveVideo(content: ForwardContent, item: MediaItem, s: Symbols): String? {
        fun findUsable(): String? {
            val path = runCatching { s.getSnsVideoPath?.invoke(null, item.native) as? String }.getOrNull()
            val real = materializeVideo(path, s) ?: return null
            return real.takeIf { probeVideo(it) }
        }
        findUsable()?.let { return it }
        triggerVideoDownload(content, item, s, 31)
        val deadline = System.currentTimeMillis() + 60_000L
        while (System.currentTimeMillis() < deadline) {
            findUsable()?.let { return it }
            Thread.sleep(500L)
        }
        return null
    }

    private fun videoThumb(item: MediaItem, s: Symbols): String? {
        val path = runCatching { s.getSnsVideoThumbImagePath?.invoke(null, item.native) as? String }.getOrNull()
        if (usableFile(path, s, 64L)) return materialize(path!!, s, ".jpg")
        val videoPath = runCatching { s.getSnsVideoPath?.invoke(null, item.native) as? String }.getOrNull()
        val real = materializeVideo(videoPath, s) ?: return null
        return runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(real)
            val frame = retriever.frameAtTime
            retriever.release()
            if (frame == null) null else {
                val out = File(cacheDir(), "stay_sns_fwd_thumb_${counter.incrementAndGet()}.jpg")
                out.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                out.absolutePath
            }
        }.getOrNull()
    }

    private fun probeVideo(path: String?): Boolean {
        if (path == null) return false
        return runCatching {
            val r = MediaMetadataRetriever()
            r.setDataSource(path)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            r.release()
            duration > 0 && w > 0 && h > 0
        }.getOrDefault(false)
    }

    private fun usableFile(path: String?, s: Symbols, minBytes: Long): Boolean {
        if (path.isNullOrBlank()) return false
        val f = File(path)
        if (f.isFile && f.length() >= minBytes) return true
        val vfsSize = runCatching { s.vfsLength?.invoke(null, path) as? Long }.getOrNull() ?: 0L
        return vfsSize >= minBytes
    }

    private fun materialize(path: String, s: Symbols, suffix: String): String? {
        val f = File(path)
        if (f.isFile && f.length() > 0) return path
        val input = runCatching { s.vfsInputStream?.invoke(null, path) as? InputStream }.getOrNull() ?: return null
        return copyToCache(input, suffix)
    }

    private fun materializeVideo(path: String?, s: Symbols): String? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (f.isFile && f.length() > 0) return path
        val input = runCatching { s.vfsInputStream?.invoke(null, path) as? InputStream }.getOrNull() ?: return null
        return copyToCache(input, ".mp4")
    }

    private fun copyToCache(input: InputStream, suffix: String): String? = runCatching {
        val out = File(cacheDir(), "stay_sns_fwd_${System.currentTimeMillis()}_${counter.incrementAndGet()}$suffix")
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        out.takeIf { it.length() > 0 }?.absolutePath
    }.getOrNull()

    private fun cacheDir(): File {
        val base = Core.app?.cacheDir ?: File("/data/local/tmp")
        val dir = File(base, "stay_sns_forward")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }



    private fun launchEditor(activity: Activity, content: ForwardContent, prepared: PreparedMedia, s: Symbols) {
        val cls = s.snsUploadUiClass
            ?: runCatching { Class.forName("com.tencent.mm.plugin.sns.ui.SnsUploadUI", false, activity.classLoader) }.getOrNull()
            ?: error("SnsUploadUI not found")
        val intent = Intent(activity, cls)
        intent.putExtra("Kdescription", content.text)
        when (content.type) {
            1, 54 -> {
                if (prepared.imagePaths.isEmpty()) error("no images")
                intent.putStringArrayListExtra("sns_kemdia_path_list", ArrayList(prepared.imagePaths))
                intent.putExtra("KSnsPostManu", true)
                intent.putExtra("KFilterId", 0)
                intent.putExtra("Kis_take_photo", false)
                intent.putStringArrayListExtra("sns_media_latlong_list", ArrayList<String>())
                if (prepared.liveVideos.isNotEmpty()) {
                    val items = buildGalleryItems(prepared, s)
                    if (items != null) {
                        intent.putParcelableArrayListExtra("KMulti_Pic_Item_List", items)
                        intent.putExtra("KSnsFrom", 14)
                        intent.putExtra("KTouchCameraTime", System.currentTimeMillis() / 1000L)
                    }
                }
                activity.startActivityForResult(intent, 6)
            }
            15, 5 -> {
                val video = prepared.videoPath ?: error("no video")
                intent.putExtra("Ksnsupload_type", 14)
                intent.putExtra("KSightPath", video)
                prepared.videoThumb?.let { intent.putExtra("KSightThumbPath", it) }
                intent.putExtra("KSnsPostManu", true)
                intent.putExtra("KTouchCameraTime", System.currentTimeMillis() / 1000L)
                intent.putExtra("Kis_take_photo", false)
                activity.startActivityForResult(intent, 6)
            }
            3 -> {
                intent.putExtra("Ksnsupload_type", 1)
                intent.putExtra("Ksnsupload_link", content.cardUrl.orEmpty())
                intent.putExtra("Ksnsupload_title", content.cardTitle.orEmpty())
                intent.putExtra("ksnsupload_link_desc", content.cardDesc.orEmpty())
                activity.startActivity(intent)
            }
            else -> {
                if (content.type in CARD_TYPES) {
                    toast("该卡片类型不支持编辑转发，请使用「一键转发」")
                    return
                }
                intent.putExtra("Ksnsupload_type", 9)
                activity.startActivity(intent)
            }
        }
    }

    private fun buildGalleryItems(prepared: PreparedMedia, s: Symbols): ArrayList<android.os.Parcelable>? {
        val imageCls = runCatching {
            Class.forName("com.tencent.mm.plugin.gallery.model.GalleryItem\$ImageMediaItem", false, Core.app?.classLoader)
        }.getOrNull() ?: return null
        val imageCtor = imageCls.declaredConstructors.firstOrNull {
            it.parameterTypes.size == 4 && it.parameterTypes[0] == Long::class.javaPrimitiveType &&
                it.parameterTypes[1] == String::class.java
        }?.apply { isAccessible = true } ?: return null
        val out = ArrayList<android.os.Parcelable>()
        prepared.imagePaths.forEachIndexed { index, cover ->
            val live = prepared.liveVideos[index]
            val (cls, ctor) = if (live != null && s.livePhotoMediaClass != null && s.livePhotoMediaCtor != null) {
                s.livePhotoMediaClass!! to s.livePhotoMediaCtor!!
            } else imageCls to imageCtor
            val item = runCatching {
                ctor.newInstance(System.currentTimeMillis() + index, live ?: cover, cover, "image/jpeg")
            }.getOrNull() ?: return null
            if (live != null) fillLivePhotoFields(item, cls, live)
            (item as? android.os.Parcelable)?.let { out += it } ?: return null
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun fillLivePhotoFields(item: Any, cls: Class<*>, videoPath: String) {
        var duration = 0
        var width = 0
        var height = 0
        runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(videoPath)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            retriever.release()
        }
        val fileSize = File(videoPath).length().toInt()
        val labels = mapOf(
            "videoDuration=" to duration,
            "videoWidth=" to width,
            "videoHeight=" to height,
            "videoSize=" to fileSize,
            "isParsedVideo=" to 1,
            "isValid=" to 1,
        )
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || f.type != Int::class.javaPrimitiveType) continue
                runCatching { f.isAccessible = true }
                val text = runCatching { f.get(item)?.toString() ?: "" }.getOrDefault("")
                for ((label, value) in labels) {
                    if (text.contains(label)) {
                        runCatching { f.setInt(item, value) }
                        break
                    }
                }
            }
            c = c.superclass
        }
    }



    private fun publish(content: ForwardContent, prepared: PreparedMedia, s: Symbols): Boolean {
        val ctor = s.uploadCtor ?: return false
        val commit = s.uploadCommit ?: return false
        val setDes = s.uploadSetContentDes
        val addImage = s.uploadAddImage
        val addSight = s.uploadAddSight
        val setUploadList = s.uploadSetUploadList
        val type = content.type
        val packType = when (type) {
            15, 5 -> 15
            1, 54 -> if (prepared.liveVideos.isNotEmpty()) 54 else 1
            in CARD_TYPES -> type
            else -> 2
        }
        val helper = ctor.newInstance(packType, Core.app) ?: return false
        setDes?.invoke(helper, content.text)
        when (type) {
            15, 5 -> {
                val video = prepared.videoPath ?: return false
                if (addSight == null) return false
                val ok = runCatching {
                    addSight.invoke(helper, video, prepared.videoThumb.orEmpty(), "", "", "") as? Boolean
                }.getOrNull() == true
                if (!ok) return false
            }
            1, 54 -> {
                if (prepared.liveVideos.isNotEmpty()) {
                    if (setUploadList == null) return false
                    val elements = buildUploadElements(prepared, s) ?: return false
                    setUploadList.invoke(helper, elements)
                } else {
                    if (addImage == null) return false
                    for (path in prepared.imagePaths) {
                        val ok = runCatching { addImage.invoke(helper, path, "") as? Boolean }.getOrNull() == true
                        if (!ok) return false
                    }
                }
            }
            in CARD_TYPES -> {
                cloneNativeContentObj(content, helper, s)
            }
        }
        val localId = commit.invoke(helper) as? Int ?: 0
        return localId > 0
    }

     
    private fun buildUploadElements(prepared: PreparedMedia, s: Symbols): List<Any>? {
        val elementClass = s.uploadElementClass ?: return null
        val ctor = elementClass.declaredConstructors.firstOrNull {
            it.parameterTypes.size == 2 && it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true } ?: return null
        val out = ArrayList<Any>()
        prepared.imagePaths.forEachIndexed { index, cover ->
            val parent = ctor.newInstance(cover, 2) ?: return null
            val live = prepared.liveVideos[index]
            if (live != null) {
                val child = ctor.newInstance(live, 6) ?: return null
                var width = 0
                var height = 0
                runCatching {
                    val r = MediaMetadataRetriever()
                    r.setDataSource(live)
                    width = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    r.release()
                }
                setIntField(elementClass, child, "g", width)
                setIntField(elementClass, child, "h", height)
                setIntField(elementClass, child, "f1594i", File(live).length().toInt())
                setStringField(elementClass, child, "m", cover)
                setLongField(elementClass, child, "t", 0L)

                for (f in elementClass.declaredFields) {
                    if (!Modifier.isStatic(f.modifiers) && f.type == elementClass) {
                        runCatching { f.isAccessible = true; f.set(parent, child) }
                        break
                    }
                }
            }
            out += parent
        }
        return out
    }

    private fun setIntField(cls: Class<*>, obj: Any, name: String, value: Int) {
        runCatching { cls.getDeclaredField(name).apply { isAccessible = true }.setInt(obj, value) }
    }

    private fun setLongField(cls: Class<*>, obj: Any, name: String, value: Long) {
        runCatching { cls.getDeclaredField(name).apply { isAccessible = true }.setLong(obj, value) }
    }

    private fun setStringField(cls: Class<*>, obj: Any, name: String, value: String) {
        runCatching { cls.getDeclaredField(name).apply { isAccessible = true }.set(obj, value) }
    }

     
    private fun cloneNativeContentObj(content: ForwardContent, helper: Any, s: Symbols) {
        val timelineField = findFieldOfType(helper.javaClass, s.timelineClass) ?: return
        timelineField.isAccessible = true
        val tl = timelineField.get(helper) ?: return
        val contentObjField = runCatching { tl.javaClass.getField("ContentObj") }.getOrNull() ?: return
        val old = contentObjField.get(tl) ?: return
        val bytes = runCatching { old.javaClass.getMethod("toByteArray").invoke(old) as? ByteArray }.getOrNull()
            ?: return
        val cloned = runCatching {
            val inst = old.javaClass.getDeclaredConstructor().newInstance()
            old.javaClass.getMethod("parseFrom", ByteArray::class.java).invoke(inst, bytes)
            inst
        }.getOrNull() ?: return
        contentObjField.set(tl, cloned)
    }

    private fun findFieldOfType(start: Class<*>, target: Class<*>?): Field? {
        if (target == null) return null
        var c: Class<*>? = start
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (!Modifier.isStatic(f.modifiers) && target.isAssignableFrom(f.type)) return f
            }
            c = c.superclass
        }
        return null
    }
}
