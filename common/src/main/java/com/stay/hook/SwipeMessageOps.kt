package com.stay.hook

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import com.stay.dex.Symbols
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.abs

object SwipeMessageOps {

    private const val TAG = "SwipeMessageOps"
    private const val CHAT_FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
    private const val PACKAGE = "com.tencent.mm"

    private const val TRIGGER_DP = 60f
    private const val BUBBLE_DP = 44f
    private const val EDGE_MARGIN_DP = 16f
    private const val ICON_PADDING_DP = 10f
    private const val EDGE_SLOP_DP = 24f

    private const val TYPE_TEXT = 1
    private const val TYPE_IMAGE = 3
    private const val TYPE_STICKER = 47
    private const val TYPE_QUOTE = 822083633

    private const val DURATION_SPRING_MS = 250L
    private const val DURATION_CANCEL_MS = 150L
    private const val DURATION_DISMISS_MS = 120L

    private val springInterpolator = OvershootInterpolator(1.3f)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val states = Collections.synchronizedMap(WeakHashMap<View, SwipeState>())
    private val setQuoteMethods = Collections.synchronizedMap(WeakHashMap<Class<*>, Method>())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Stay-SwipeOps").apply { isDaemon = true }
    }

    @Volatile
    private var lastFooterRef = WeakReference<View>(null)

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        val intercept = Symbols.swipeContainerIntercept
        val bind = Symbols.chatItemBind
        if (intercept == null) {
            Log2.w("滑动消息快捷操作：未解析到消息容器拦截方法")
        } else {
            runCatching {
                Hooks.hookMethod(intercept, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        runCatching { onContainerIntercept(param) }
                            
                    }
                })
            }.onFailure { Log2.w("滑动消息快捷操作：容器拦截 hook 失败 ${it.message}") }
        }
        if (bind == null) {
            Log2.w("滑动消息快捷操作：未解析到消息绑定方法")
        } else {
            runCatching {
                Hooks.hookMethod(bind, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        runCatching { onBind(param) }
                            
                    }
                })
            }.onFailure { Log2.w("滑动消息快捷操作：行绑定 hook 失败 ${it.message}") }
        }
        if (!Symbols.swipeSendReady()) {
            Log2.w("滑动消息快捷操作：发送相关符号不完整 ${Symbols.summary()}")
        }
    }


    private fun onBind(param: HookParam) {
        val holder = param.args.getOrNull(0) ?: return
        val row = rowViewOf(holder) ?: return
        val msg = MessageInfo.find(param.args.getOrNull(1), 2) ?: return
        val state = states.getOrPut(row) {
            SwipeState(
                touchSlop = ViewConfiguration.get(row.context).scaledTouchSlop,
                triggerThreshold = dp(row.context, TRIGGER_DP),
            )
        }
        if (state.dragDirection == null) {
            state.actionOverlay?.dismiss(animated = false)
            state.actionOverlay = null
            runCatching {
                row.animate().cancel()
                if (row.translationX != 0f) row.translationX = 0f
            }
        }
        state.msgInfo = msg
        state.startX = 0f
        state.startY = 0f
        state.dragDirection = null
        state.triggered = false
        state.ignoreGesture = false
        attachTouchListener(row, state)
    }

    private fun rowViewOf(holder: Any): View? {
        (holder as? View)?.let { return it }
        var c: Class<*>? = holder.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (f.type == View::class.java) {
                    val v = runCatching {
                        f.isAccessible = true
                        f.get(holder)
                    }.getOrNull()
                    if (v is View) return v
                }
            }
            c = c.superclass
        }
        return Refl.firstFieldOfType(holder) { View::class.java.isAssignableFrom(it) } as? View
    }

    private class SwipeTouchListener(
        val state: SwipeState,
        val delegate: View.OnTouchListener?,
    ) : View.OnTouchListener {
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            if (!Prefs.swipeOpsEnabled()) {
                return runCatching { delegate?.onTouch(v, event) }.getOrNull() ?: false
            }
            val consumed = runCatching { handleSwipe(v, state, event) }.getOrElse {
                false
            }
            runCatching { delegate?.onTouch(v, event) }
            return consumed
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouchListener(view: View, state: SwipeState) {
        val current = getAttachedTouchListener(view)
        if (current is SwipeTouchListener) return
        view.setOnTouchListener(SwipeTouchListener(state, current))
    }

    private fun getAttachedTouchListener(view: View): View.OnTouchListener? = runCatching {
        val info = Refl.field(view, "mListenerInfo") ?: return null
        Refl.field(info, "mOnTouchListener") as? View.OnTouchListener
    }.getOrNull()


    private fun onContainerIntercept(param: HookParam) {
        if (!Prefs.swipeOpsEnabled()) return
        val v = param.thisObject as? ViewGroup ?: return
        val s = states[v] ?: return
        val event = param.args.getOrNull(0) as? MotionEvent ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetForDown(v, s, event)
                s.actionOverlay?.dismiss(animated = false)
                s.actionOverlay = null
            }

            MotionEvent.ACTION_MOVE -> {
                if (s.ignoreGesture) return
                val dx = event.rawX - s.startX
                val dy = event.rawY - s.startY
                if (s.dragDirection == null) {
                    detectDragDirection(dx, dy, s)?.let {
                        s.dragDirection = it
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                if (s.dragDirection != null) {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    param.result = true
                }
            }
        }
    }


    private fun handleSwipe(v: View, s: SwipeState, event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetForDown(v, s, event)
                s.actionOverlay?.dismiss(animated = false)
                s.actionOverlay = null
                if (s.ignoreGesture) false else true
            }

            MotionEvent.ACTION_MOVE -> {
                if (s.ignoreGesture) return false
                if (s.dragDirection == null) {
                    val dx = event.rawX - s.startX
                    val dy = event.rawY - s.startY
                    detectDragDirection(dx, dy, s)?.let {
                        s.dragDirection = it
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                val direction = s.dragDirection ?: return false
                val dx = event.rawX - s.startX
                v.translationX = when (direction) {
                    DragDirection.LEFT -> dx.coerceIn(-s.triggerThreshold, 0f)
                    DragDirection.RIGHT -> dx.coerceIn(0f, s.triggerThreshold)
                }
                val progress = when (direction) {
                    DragDirection.LEFT -> (-dx / s.triggerThreshold).coerceIn(0f, 1f)
                    DragDirection.RIGHT -> (dx / s.triggerThreshold).coerceIn(0f, 1f)
                }
                updateActionOverlay(v, s, direction, progress)
                val past = when (direction) {
                    DragDirection.LEFT -> dx <= -s.triggerThreshold
                    DragDirection.RIGHT -> dx >= s.triggerThreshold
                }
                if (past && !s.triggered) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                s.triggered = past
                true
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.rawX - s.startX
                val direction = s.dragDirection
                val fire = when (direction) {
                    DragDirection.LEFT -> dx <= -s.triggerThreshold
                    DragDirection.RIGHT -> dx >= s.triggerThreshold
                    null -> false
                }
                if (direction != null) {
                    v.animate()
                        .translationX(0f)
                        .setDuration(DURATION_SPRING_MS)
                        .setInterpolator(springInterpolator)
                        .start()
                    s.actionOverlay?.dismiss(direction, animated = true)
                    s.actionOverlay = null
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    s.dragDirection = null
                    if (fire) {
                        if (isSecondaryDirection(direction)) onSwipeSecondary(v, s)
                        else onSwipeQuote(v, s)
                    }
                    true
                } else {
                    if (!s.ignoreGesture) hideChatInput(v)
                    false
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                val direction = s.dragDirection
                if (direction != null) {
                    v.animate().translationX(0f).setDuration(DURATION_CANCEL_MS).start()
                    s.actionOverlay?.dismiss(direction, animated = true)
                    s.actionOverlay = null
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    s.dragDirection = null
                }
                false
            }

            else -> false
        }
    }

    private fun resetForDown(row: View, s: SwipeState, event: MotionEvent) {
        s.startX = event.rawX
        s.startY = event.rawY
        s.dragDirection = null
        s.triggered = false
        s.ignoreGesture = hasVisibleCheckBox(row) || isEdgeStart(row, event.rawX)
    }

    private fun detectDragDirection(dx: Float, dy: Float, s: SwipeState): DragDirection? {
        if (abs(dx) <= s.touchSlop || abs(dx) <= abs(dy)) return null
        val dir = if (dx < 0) DragDirection.LEFT else DragDirection.RIGHT
        if (!isSecondaryDirection(dir)) return dir
        val msg = s.msgInfo ?: return null
        return if (secondaryAction(msg) != null) dir else null
    }

    private fun isSecondaryDirection(dir: DragDirection): Boolean = dir == DragDirection.RIGHT

    private fun hasVisibleCheckBox(view: View): Boolean {
        if (view is CheckBox && view.visibility == View.VISIBLE) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (hasVisibleCheckBox(view.getChildAt(i))) return true
            }
        }
        return false
    }

    private fun isEdgeStart(view: View, rawX: Float): Boolean {
        val width = view.resources.displayMetrics.widthPixels
        val edge = dp(view.context, EDGE_SLOP_DP)
        return rawX <= edge || rawX >= width - edge
    }

    private fun hideChatInput(row: View) {
        val footer = findChatFooter(row) ?: return
        val hide = Symbols.chatFooterHide ?: return
        runCatching {
            hide.isAccessible = true
            if (hide.parameterTypes.size == 1) {
                hide.invoke(footer, true)
            } else {
                hide.invoke(footer, 0, true)
            }
        }
    }


    private fun updateActionOverlay(row: View, s: SwipeState, direction: DragDirection, progress: Float) {
        val action = if (isSecondaryDirection(direction)) {
            secondaryAction(s.msgInfo) ?: return
        } else SwipeAction.QUOTE
        val overlay = s.actionOverlay ?: SwipeActionOverlay(row).also { s.actionOverlay = it }
        overlay.update(row, direction, progress.coerceIn(0f, 1f), action)
    }

    private fun secondaryAction(msg: MessageInfo?): SwipeAction? = when (msg?.typeCode) {
        TYPE_STICKER -> if (Prefs.swipeOpsStickerEnabled()) SwipeAction.SAVE_STICKER else null
        TYPE_IMAGE -> if (Prefs.swipeOpsImageEnabled()) SwipeAction.SAVE_IMAGE else null
        TYPE_TEXT, TYPE_QUOTE -> if (Prefs.swipeOpsRepeatEnabled()) SwipeAction.REPEAT else null
        else -> null
    }

    private class SwipeActionOverlay(row: View) {
        private val root = row.rootView as? ViewGroup
        private val context = row.context
        private val size = SwipeMessageOps.dp(context, BUBBLE_DP).toInt()
        private val edgeMargin = SwipeMessageOps.dp(context, EDGE_MARGIN_DP).toInt()
        private val rootLocation = IntArray(2)
        private val rowLocation = IntArray(2)
        private var action: SwipeAction? = null
        private var bubble: View? = null
        private var iconView: View? = null

        fun update(row: View, direction: DragDirection, progress: Float, desiredAction: SwipeAction) {
            val root = root ?: return
            if (root.width <= 0) return
            root.getLocationOnScreen(rootLocation)
            row.getLocationOnScreen(rowLocation)
            val y = (rowLocation[1] - rootLocation[1] + (row.height - size) / 2f)
                .coerceIn(edgeMargin.toFloat(), (root.height - size - edgeMargin).toFloat())
            val leftHiddenX = -size - edgeMargin.toFloat()
            val leftVisibleX = edgeMargin.toFloat()
            val rightHiddenX = root.width + edgeMargin.toFloat()
            val rightVisibleX = root.width - size - edgeMargin.toFloat()

            ensureBubble(desiredAction)
            val x = if (direction == DragDirection.LEFT) {
                lerp(rightHiddenX, rightVisibleX, progress)
            } else {
                lerp(leftHiddenX, leftVisibleX, progress)
            }
            bubble?.let {
                it.y = y
                it.x = x
                it.alpha = progress
            }
            iconView?.let {
                it.y = y
                it.x = x
                it.alpha = progress
            }
        }

        fun dismiss(direction: DragDirection = DragDirection.LEFT, animated: Boolean) {
            val targetBubble = bubble
            val targetIcon = iconView
            val root = root
            bubble = null
            iconView = null
            action = null
            if (targetBubble == null && targetIcon == null) return
            val targets = listOfNotNull(targetBubble, targetIcon)
            if (animated && root != null && root.width > 0) {
                val offscreenX = when (direction) {
                    DragDirection.LEFT -> root.width + edgeMargin.toFloat()
                    DragDirection.RIGHT -> -size - edgeMargin.toFloat()
                }
                targets.forEach { target ->
                    target.animate()
                        .x(offscreenX)
                        .alpha(0f)
                        .setDuration(DURATION_DISMISS_MS)
                        .withEndAction { removeFromOverlay(target) }
                        .start()
                }
            } else {
                targets.forEach { removeFromOverlay(it) }
            }
        }

        private fun removeFromOverlay(view: View) {
            runCatching { view.animate().cancel() }
            runCatching { root?.overlay?.remove(view) }
        }

        private fun ensureBubble(desired: SwipeAction) {
            if (action == desired && bubble != null && iconView != null) return
            bubble?.let { removeFromOverlay(it) }
            iconView?.let { removeFromOverlay(it) }
            bubble = null
            iconView = null
            action = desired
            val dark = SwipeMessageOps.isDark(context)
            val icon = SwipeIconView(context, desired, desired.iconColor(dark)).apply {
                translationZ = 1f
            }
            icon.layout(0, 0, size, size)
            val background = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(desired.surfaceColor(dark))
                    setStroke(SwipeMessageOps.dp(context, 0.5f).toInt().coerceAtLeast(1), desired.strokeColor(dark))
                }
                layout(0, 0, size, size)
            }
            bubble = background
            iconView = icon
            runCatching {
                root?.overlay?.add(background)
                root?.overlay?.add(icon)
                background.layout(0, 0, size, size)
                icon.layout(0, 0, size, size)
            }.onFailure {
                removeFromOverlay(background)
                removeFromOverlay(icon)
                bubble = null
                iconView = null
            }
        }

        private fun lerp(start: Float, end: Float, progress: Float): Float =
            start + (end - start) * progress
    }


    private fun onSwipeQuote(row: View, s: SwipeState) {
        val msg = s.msgInfo ?: return
        val footer = findChatFooter(row) ?: run {
            Log2.w("滑动引用：未找到 ChatFooter")
            return
        }
        if (!invokeSetQuote(footer, msg.instance)) {
            Log2.w("滑动引用：设置引用消息失败")
        }
    }

    private fun invokeSetQuote(footer: Any, nativeMessage: Any): Boolean {
        val method = findSetQuoteMethod(footer.javaClass, nativeMessage) ?: return false
        return runCatching {
            val result = if (method.parameterTypes.size == 1) {
                method.invoke(footer, nativeMessage)
            } else {
                method.invoke(footer, nativeMessage, null)
            }
            result as? Boolean ?: true
        }.getOrElse {
            false
        }
    }

    private fun findSetQuoteMethod(clazz: Class<*>, nativeMessage: Any): Method? {
        setQuoteMethods[clazz]?.takeIf { it.parameterTypes[0].isInstance(nativeMessage) }?.let { return it }
        var twoArg: Method? = null
        var oneArg: Method? = null
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                if (java.lang.reflect.Modifier.isStatic(m.modifiers)) continue
                val ret = m.returnType
                if (ret != Boolean::class.javaPrimitiveType && ret != java.lang.Boolean::class.java) continue
                val types = m.parameterTypes
                if (types.size !in 1..2) continue
                if (!types[0].isInstance(nativeMessage)) continue
                runCatching { m.isAccessible = true }
                if (types.size == 2) {
                    if (twoArg == null) twoArg = m
                } else if (oneArg == null) {
                    oneArg = m
                }
            }
            c = c.superclass
        }
        val found = twoArg ?: oneArg ?: return null
        setQuoteMethods[clazz] = found
        return found
    }

    private fun onSwipeSecondary(row: View, s: SwipeState) {
        val msg = s.msgInfo ?: return
        when (secondaryAction(msg)) {
            SwipeAction.SAVE_STICKER -> onSwipeSaveSticker(row, s)
            SwipeAction.SAVE_IMAGE -> onSwipeSaveImage(row, s)
            SwipeAction.REPEAT -> onSwipeFillInput(row, msg)
            else -> Unit
        }
    }

    private fun onSwipeFillInput(row: View, msg: MessageInfo) {
        val footer = findChatFooter(row) ?: run {
            Log2.w("滑动填入：未找到 ChatFooter")
            return
        }
        val text: String
        if (msg.typeCode == TYPE_QUOTE) {
            val parts = parseQuoteXml(msg.content)
            text = parts?.titlePlain.orEmpty()
            val svrid = parts?.referSvrId ?: 0L
            if (svrid > 0L) {
                val original = getNativeMessageByTalkerSvrId(msg.talker, svrid)
                if (original != null) invokeSetQuote(footer, original)
            }
        } else {
            text = actualContent(msg)
        }
        if (text.isBlank() && msg.typeCode != TYPE_QUOTE) {
            Log2.w("滑动填入：内容为空")
            return
        }
        setFooterText(footer, text)
        setFooterMode(footer, 1)
        focusFooterInput(footer)
    }

    private fun actualContent(msg: MessageInfo): String {
        var text = msg.content
        if (msg.talker.endsWith("@chatroom")) {
            val match = GROUP_PREFIX_REGEX.find(text)
            if (match != null) text = match.groupValues[1]
        }
        return text
    }

    private fun stickerMd5(msg: MessageInfo): String? {
        val path = msg.imagePath
        if (path.length == 32) return path
        val attr = extractXmlAttr(msg.content, "md5")
        if (attr.isNotBlank()) return attr
        val tag = extractTagPlain(msg.content, "md5")
        return tag.takeIf { it.isNotBlank() }
    }


    private fun onSwipeSaveSticker(row: View, s: SwipeState) {
        val msg = s.msgInfo ?: return
        if (msg.typeCode != TYPE_STICKER) return
        val appContext = row.context.applicationContext
        executor.execute {
            val ok = runCatching { addStickerToFavorites(msg) }.getOrElse {
                Log2.w("收藏表情失败：${it.message}", it)
                false
            }
            mainHandler.post {
                showToast(appContext, if (ok) "表情已添加到收藏" else "添加收藏表情失败")
            }
        }
    }

    private fun addStickerToFavorites(msg: MessageInfo): Boolean {
        val md5 = stickerMd5(msg)
        if (md5.isNullOrBlank()) {
            Log2.w("收藏表情：未取到表情 MD5")
            return false
        }
        val storageMgrGetter = Symbols.emojiStorageMgrGetter
        val storageGetter = Symbols.emojiStorageGetter
        val infoByMd5 = Symbols.emojiInfoByMd5
        val update = Symbols.emojiFavUpdate
        val maxIndex = Symbols.emojiFavMaxIndex
        val reorder = Symbols.emojiFavReorder
        if (storageMgrGetter == null || storageGetter == null || infoByMd5 == null ||
            update == null || maxIndex == null || reorder == null
        ) {
            Log2.w("收藏表情：表情存储符号不完整")
            return false
        }
        return runCatching {
            storageMgrGetter.isAccessible = true
            storageGetter.isAccessible = true
            infoByMd5.isAccessible = true
            update.isAccessible = true
            maxIndex.isAccessible = true
            reorder.isAccessible = true
            val storageMgr = storageMgrGetter.invoke(null) ?: return false
            val storage = storageGetter.invoke(storageMgr) ?: return false
            val info = infoByMd5.invoke(storage, md5) ?: run {
                Log2.w("收藏表情：未找到表情信息 md5=$md5")
                return false
            }
            val catalog = Refl.intField(info, "field_catalog")
            if (catalog != 81) {
                setIntField(info, "field_catalog", 81)
                val index = runCatching { (maxIndex.invoke(storage) as? Number)?.toInt() }
                    .getOrNull() ?: 0
                setIntField(info, "field_reserved3", index + 1)
                val updated = update.invoke(storage, info) == true
                if (!updated) {
                    Log2.w("收藏表情：更新 EmojiInfo 失败 md5=$md5")
                    return false
                }
            }
            val moved = reorder.invoke(storage, 0, 0, listOf(md5)) == true
            true
        }.getOrElse {
            Log2.w("收藏表情异常：${it.message}", it)
            false
        }
    }

    private fun onSwipeSaveImage(row: View, s: SwipeState) {
        val msg = s.msgInfo ?: return
        if (msg.typeCode != TYPE_IMAGE) return
        val appContext = row.context.applicationContext
        executor.execute {
            val saved = runCatching { saveImageMessage(appContext, msg) }.getOrElse {
                Log2.w("保存图片失败：${it.message}", it)
                null
            }
            mainHandler.post {
                showToast(appContext, if (saved != null) "图片已保存到相册" else "保存图片失败")
            }
        }
    }

    private fun saveImageMessage(context: Context, msg: MessageInfo): String? {
        val file = findImageFile(context, msg) ?: run {
            Log2.w("保存图片：未找到图片文件 imgPath=${msg.imagePath}")
            return null
        }
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        if (raw.isEmpty()) return null
        val bytes = decodeWxgfIfNeeded(msg, raw)
        if (!isKnownImage(bytes)) {
            Log2.w("保存图片：解码后仍不是可识别图片格式 magic=${bytes.take(4).toByteArray().contentToString()}")
            return null
        }
        val (ext, mime) = detectMediaType(bytes)
        val name = "mmexport${System.currentTimeMillis()}.$ext"
        saveImageToGallery(context, name, mime, bytes)?.let { return it }
        val storageRoot = Environment.getExternalStorageDirectory()
        val dir = if (storageRoot != null && storageRoot.isDirectory) {
            File(storageRoot, "${Environment.DIRECTORY_PICTURES}/WeiXin")
        } else {
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.let { File(it, "WeiXin") }
                ?: File(context.filesDir, "WeiXin")
        }.apply { if (!exists()) mkdirs() }
        val out = File(dir, name)
        return runCatching {
            FileOutputStream(out).use { it.write(bytes) }
            out.absolutePath
        }.getOrElse {
            Log2.w("保存图片到文件失败：${it.message}", it)
            null
        }
    }

    private fun findImageFile(context: Context, msg: MessageInfo): File? {
        val candidates = LinkedHashSet<String>()
        msg.imagePath.trim().takeIf { it.isNotEmpty() }?.let { candidates.add(it) }
        if (msg.serverId != 0L) {
            runCatching {
                val rows = Db.queryRows(
                    "SELECT bigImgPath, hevcPath, midImgPath FROM ImgInfo2 WHERE msgSvrId=? LIMIT 1",
                    arrayOf(msg.serverId.toString()),
                )
                rows.firstOrNull()?.let { row ->
                    for (key in arrayOf("bigImgPath", "hevcPath", "midImgPath")) {
                        row[key]?.trim()?.takeIf { it.isNotEmpty() }?.let { candidates.add(it) }
                    }
                }
            }
        }
        for (candidate in candidates) {
            if (candidate.startsWith("/")) {
                File(candidate).takeIf { it.isFile && it.length() > 0L }?.let { return it }
            }
        }
        val microMsgDir = File(context.filesDir.parentFile, "MicroMsg")
        val accountDirs = microMsgDir.listFiles()
            ?.filter { it.isDirectory && it.name.length == 32 }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
        for (accountDir in accountDirs) {
            val image2 = File(accountDir, "image2")
            for (candidate in candidates) {
                val clean = candidate.removePrefix("/")
                val name = clean.substringAfterLast('/')
                val tries = ArrayList<File>()
                tries.add(File(image2, clean))
                tries.add(File(accountDir, clean))
                if (clean.length >= 4) {
                    tries.add(File(File(File(image2, clean.take(2)), clean.substring(2, 4)), clean))
                }
                if (name.length >= 4) {
                    tries.add(File(File(File(image2, name.take(2)), name.substring(2, 4)), name))
                }
                tries.firstOrNull { it.isFile && it.length() > 0L }?.let { return it }
            }
        }
        val wantedNames = candidates.map { it.substringAfterLast('/') }.filter { it.isNotEmpty() }.toSet()
        if (wantedNames.isEmpty()) return null
        for (accountDir in accountDirs) {
            val image2 = File(accountDir, "image2")
            if (!image2.isDirectory) continue
            val stack = ArrayDeque<File>()
            stack.add(image2)
            var visited = 0
            while (stack.isNotEmpty() && visited < 2000) {
                val dir = stack.removeLast()
                visited++
                val files = dir.listFiles() ?: continue
                for (f in files) {
                    if (f.isDirectory) stack.add(f)
                    else if (f.name in wantedNames && f.length() > 0L) return f
                }
            }
        }
        return null
    }

    private fun decodeWxgfIfNeeded(msg: MessageInfo, bytes: ByteArray): ByteArray {
        if (bytes.size < 4) return bytes
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (!magic.equals("wxgf", ignoreCase = true)) return bytes
        return runCatching {
            val cls = Class.forName(
                "com.tencent.mm.plugin.gif.MMWXGFJNI",
                true,
                msg.instance.javaClass.classLoader,
            )
            val decode = cls.getDeclaredMethod(
                "wxam2PicBuf",
                ByteArray::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            val decoded = decode.invoke(null, bytes, 0, 5) as? ByteArray
            if (decoded != null && decoded.isNotEmpty() && isKnownImage(decoded)) decoded else bytes
        }.getOrDefault(bytes)
    }

    private fun isKnownImage(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return when {
            bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() -> true
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> true
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> true
            bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() -> true
            else -> false
        }
    }

    private fun setIntField(obj: Any, name: String, value: Int): Boolean {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.setInt(obj, value)
                    true
                }.getOrDefault(false)
            }
            c = c.superclass
        }
        return false
    }

    private fun detectMediaType(bytes: ByteArray): Pair<String, String> {
        fun startsWith(vararg prefix: Int): Boolean {
            if (bytes.size < prefix.size) return false
            return prefix.indices.all { (bytes[it].toInt() and 0xFF) == prefix[it] }
        }
        return when {
            startsWith(0x47, 0x49, 0x46) -> "gif" to "image/gif"
            startsWith(0x89, 0x50, 0x4E, 0x47) -> "png" to "image/png"
            startsWith(0xFF, 0xD8, 0xFF) -> "jpg" to "image/jpeg"
            startsWith(0x52, 0x49, 0x46, 0x46) -> "webp" to "image/webp"
            else -> "jpg" to "image/jpeg"
        }
    }

    private fun saveImageToGallery(
        context: Context,
        name: String,
        mime: String,
        bytes: ByteArray,
    ): String? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/WeiXin")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@runCatching false
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        }.getOrDefault(false)
        if (ok) return "media:$uri"
        runCatching { resolver.delete(uri, null, null) }
        return null
    }

    private fun setFooterText(footer: Any, text: String) {
        val method = findNoArgLikeMethod(footer.javaClass, "setLastText", String::class.java)
        if (method != null) {
            runCatching { method.invoke(footer, text) }
                
            return
        }
        val et = findEditText(footer as? View)
        if (et != null) {
            runCatching { et.setText(text) }
        }
    }

    private fun setFooterMode(footer: Any, mode: Int) {
        val method = findNoArgLikeMethod(footer.javaClass, "setMode", Int::class.javaPrimitiveType!!)
            ?: return
        runCatching { method.invoke(footer, mode) }
            
    }

    private fun findNoArgLikeMethod(clazz: Class<*>, name: String, vararg params: Class<*>): Method? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                if (m.name != name) continue
                if (m.parameterTypes.size != params.size) continue
                if (m.parameterTypes.indices.any { m.parameterTypes[it] != params[it] }) continue
                runCatching { m.isAccessible = true }
                return m
            }
            c = c.superclass
        }
        return null
    }

    private fun focusFooterInput(footer: Any) {
        val footer = footer as? View ?: return
        val et = findEditText(footer) ?: return
        et.isFocusable = true
        et.isFocusableInTouchMode = true
        et.requestFocus()
        val imm = et.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        et.post { runCatching { imm?.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT) } }
    }

    private fun findEditText(view: View?): EditText? {
        if (view == null) return null
        if (view is EditText && view.visibility == View.VISIBLE) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findEditText(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun getNativeMessageByTalkerSvrId(talker: String, svrId: Long): Any? {
        val getter = Symbols.msgStorageGetter ?: return null
        val serviceClass = Symbols.msgStorageServiceClass ?: return null
        val serviceGet = Symbols.serviceGet ?: return null
        val lookup = Symbols.msgGetByTalkerSvrId ?: return null
        return runCatching {
            serviceGet.isAccessible = true
            getter.isAccessible = true
            lookup.isAccessible = true
            val service = serviceGet.invoke(null, serviceClass) ?: return null
            val storage = getter.invoke(service) ?: return null
            val result = lookup.invoke(storage, talker, svrId) ?: return null
            val info = MessageInfo(result)
            if (info.localId <= 0L || info.serverId != svrId) return null
            result
        }.getOrNull()
    }


    private fun findChatFooter(row: View): Any? {
        val root = row.rootView
        val cached = lastFooterRef.get()
        if (cached is View && cached.isAttachedToWindow && cached.rootView === root) return cached
        val found = findFooterInTree(root)
        if (found != null) lastFooterRef = WeakReference(found)
        return found
    }

    private fun findFooterInTree(view: View): View? {
        if (isChatFooter(view)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findFooterInTree(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun isChatFooter(view: View): Boolean {
        var c: Class<*>? = view.javaClass
        while (c != null && c != Any::class.java) {
            if (c.name == CHAT_FOOTER) return true
            c = c.superclass
        }
        return false
    }



    private fun showToast(context: Context, text: String) {
        runCatching {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    private fun isDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    private data class QuoteParts(
        val titleRaw: String,
        val titlePlain: String,
        val referBlock: String,
        val referSvrId: Long,
    )

    private fun parseQuoteXml(xml: String): QuoteParts? {
        if (xml.isBlank()) return null
        val titleRaw = extractTagRaw(xml, "title") ?: return null
        val start = xml.indexOf("<refermsg>")
        val end = xml.indexOf("</refermsg>")
        val referBlock = if (start >= 0 && end > start) {
            xml.substring(start, end + "</refermsg>".length)
        } else ""
        val svrSource = referBlock.ifBlank { xml }
        val svrRaw = extractTagRaw(svrSource, "svrid").orEmpty()
        val svrId = stripCdata(svrRaw).trim().toLongOrNull() ?: 0L
        return QuoteParts(
            titleRaw = titleRaw,
            titlePlain = unescapeXml(stripCdata(titleRaw)).trim(),
            referBlock = referBlock,
            referSvrId = svrId,
        )
    }

    private fun extractTagRaw(xml: String, tag: String): String? {
        val startTag = "<$tag>"
        val endTag = "</$tag>"
        val start = xml.indexOf(startTag)
        if (start < 0) return null
        val end = xml.indexOf(endTag, start + startTag.length)
        if (end < 0) return null
        return xml.substring(start + startTag.length, end)
    }

    private fun extractTagPlain(xml: String, tag: String): String =
        stripCdata(extractTagRaw(xml, tag).orEmpty()).trim()

    private fun extractXmlAttr(xml: String, attr: String): String {
        val regex = Regex("""$attr\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun stripCdata(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("<![CDATA[")) return trimmed
        return trimmed.removePrefix("<![CDATA[").substringBefore("]]>")
    }


    private fun unescapeXml(text: String): String {
        var result = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
        val numeric = Regex("""&#(x?[0-9a-fA-F]+);""")
        result = numeric.replace(result) { match ->
            val raw = match.groupValues[1]
            val code = if (raw.startsWith("x", ignoreCase = true)) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull()
            }
            if (code != null && code in 0..0x10FFFF) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        }
        return result
    }


    private class SwipeState(
        val touchSlop: Int,
        val triggerThreshold: Float,
    ) {
        var msgInfo: MessageInfo? = null
        var startX: Float = 0f
        var startY: Float = 0f
        var dragDirection: DragDirection? = null
        var triggered: Boolean = false
        var ignoreGesture: Boolean = false
        var actionOverlay: SwipeActionOverlay? = null
    }

    private enum class DragDirection { LEFT, RIGHT }

    private enum class SwipeAction {
        QUOTE, REPEAT, SAVE_IMAGE, SAVE_STICKER;

        fun iconColor(dark: Boolean): Int =
            if (dark) 0xE5FFFFFF.toInt() else 0xE6000000.toInt()

        fun surfaceColor(dark: Boolean): Int =
            if (dark) 0xCC232325.toInt() else 0xCCF7F7F8.toInt()

        fun strokeColor(dark: Boolean): Int =
            if (dark) 0x1FFFFFFF else 0x14000000
    }

    private class SwipeIconView(
        context: Context,
        private val action: SwipeAction,
        color: Int,
    ) : View(context) {
        private val density = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        init {
            val pad = (ICON_PADDING_DP * density).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = (width - paddingLeft - paddingRight).toFloat()
            val h = (height - paddingTop - paddingBottom).toFloat()
            if (w <= 0f || h <= 0f) return
            canvas.save()
            canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())
            when (action) {
                SwipeAction.QUOTE -> drawQuote(canvas, w)
                SwipeAction.REPEAT -> drawRepeat(canvas, w)
                SwipeAction.SAVE_IMAGE -> drawSave(canvas, w)
                SwipeAction.SAVE_STICKER -> drawFavorite(canvas, w)
            }
            canvas.restore()
        }

        private fun drawQuote(canvas: Canvas, w: Float) {
            val k = w / 24f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * k
            val shaft = Path().apply {
                moveTo(4.2f * k, 11f * k)
                lineTo(13.2f * k, 11f * k)
                cubicTo(17.3f * k, 11f * k, 20f * k, 13.7f * k, 20f * k, 17.8f * k)
                lineTo(20f * k, 19.4f * k)
            }
            canvas.drawPath(shaft, paint)
            val head = Path().apply {
                moveTo(8.2f * k, 7f * k)
                lineTo(4.2f * k, 11f * k)
                lineTo(8.2f * k, 15f * k)
            }
            canvas.drawPath(head, paint)
        }

        private fun drawRepeat(canvas: Canvas, w: Float) {
            val k = w / 24f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * k
            val back = Path().apply {
                moveTo(15f * k, 8.5f * k)
                lineTo(15f * k, 6.8f * k)
                cubicTo(15f * k, 5.8f * k, 14.2f * k, 5f * k, 13.2f * k, 5f * k)
                lineTo(6.8f * k, 5f * k)
                cubicTo(5.8f * k, 5f * k, 5f * k, 5.8f * k, 5f * k, 6.8f * k)
                lineTo(5f * k, 13.2f * k)
                cubicTo(5f * k, 14.2f * k, 5.8f * k, 15f * k, 6.8f * k, 15f * k)
                lineTo(8.5f * k, 15f * k)
            }
            canvas.drawPath(back, paint)
            val front = Path().apply {
                addRoundRect(RectF(9f * k, 9f * k, 19f * k, 19f * k), 2.4f * k, 2.4f * k, Path.Direction.CW)
            }
            canvas.drawPath(front, paint)
        }

        private fun drawSave(canvas: Canvas, w: Float) {
            val k = w / 24f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * k
            val arrow = Path().apply {
                moveTo(12f * k, 4.2f * k)
                lineTo(12f * k, 14.6f * k)
                moveTo(7.8f * k, 10.4f * k)
                lineTo(12f * k, 14.6f * k)
                lineTo(16.2f * k, 10.4f * k)
            }
            canvas.drawPath(arrow, paint)
            val tray = Path().apply {
                moveTo(5.2f * k, 15.4f * k)
                lineTo(5.2f * k, 17.4f * k)
                cubicTo(5.2f * k, 18.7f * k, 6.3f * k, 19.8f * k, 7.6f * k, 19.8f * k)
                lineTo(16.4f * k, 19.8f * k)
                cubicTo(17.7f * k, 19.8f * k, 18.8f * k, 18.7f * k, 18.8f * k, 17.4f * k)
                lineTo(18.8f * k, 15.4f * k)
            }
            canvas.drawPath(tray, paint)
        }

        private fun drawFavorite(canvas: Canvas, w: Float) {
            val k = w / 24f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * k
            val heart = Path().apply {
                moveTo(12f * k, 19.8f * k)
                cubicTo(8.6f * k, 17.1f * k, 4.4f * k, 13.7f * k, 4.4f * k, 9.7f * k)
                cubicTo(4.4f * k, 7f * k, 6.4f * k, 5.2f * k, 8.7f * k, 5.2f * k)
                cubicTo(10.3f * k, 5.2f * k, 11.4f * k, 6.1f * k, 12f * k, 7.1f * k)
                cubicTo(12.6f * k, 6.1f * k, 13.7f * k, 5.2f * k, 15.3f * k, 5.2f * k)
                cubicTo(17.6f * k, 5.2f * k, 19.6f * k, 7f * k, 19.6f * k, 9.7f * k)
                cubicTo(19.6f * k, 13.7f * k, 15.4f * k, 17.1f * k, 12f * k, 19.8f * k)
                close()
            }
            canvas.drawPath(heart, paint)
        }
    }

    private val GROUP_PREFIX_REGEX = Regex("""^wxid_[^:]+:\n([\s\S]*)$""")
}
