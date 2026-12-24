package com.stay.hook

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.RecallStore
import com.stay.core.Refl
import com.stay.dex.Symbols
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap

object ChatNotice {

    private const val DIM_ALPHA = 0.4f
    private const val ICON_SIZE_DP = 22
    private const val TEXT_HEIGHT_DP = 20
    private const val GAP_DP = 6
    private const val PAD_DP = 8

    private const val ICON_FG = 0xFFC62828.toInt()
    private const val TEXT_FG = 0xFFC62828.toInt()
    private const val TEXT_BG = 0xFFFFEBEE.toInt()

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val bindings = Collections.synchronizedMap(WeakHashMap<View, MessageInfo>())
    private val dimmed = Collections.synchronizedMap(WeakHashMap<View, View>())
    private val badges = Collections.synchronizedMap(WeakHashMap<View, Badge>())

    private class Badge(
        val drawable: RecallNoticeDrawable,
        val isSelfSender: Boolean,
        var anchor: View,
        val preDraw: ViewTreeObserver.OnPreDrawListener,
        val rowLoc: IntArray = IntArray(2),
        val anchorLoc: IntArray = IntArray(2),
        var originalPaddingBottom: Int = -1,
        var extraPadding: Int = 0
    )

    private inline fun guard(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log2.e("撤回提示 $what 异常（已忽略）", t)
        }
    }

    fun install() {
        Symbols.chatItemBind?.let { m ->
            runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        guard("onBind") { onBind(param) }
                    }
                })
                Log2.i("聊天消息绑定 hook 已安装")
            }.onFailure { Log2.w("hook 消息绑定失败：${it.message}") }
        } ?: Log2.w("未解析到聊天消息绑定方法，撤回提示不可用")

        Symbols.chatItemRecycled?.let { m ->
            runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        guard("onRecycled") { onRecycled(param) }
                    }
                })
            }.onFailure { Log2.d { "hook 消息回收失败：${it.message}" } }
        }
    }

    fun refresh(talker: String, serverId: Long) {
        if (!Prefs.noticeEnabled()) return
        val targets = synchronized(bindings) {
            bindings.entries.filter { it.value.talker == talker && it.value.serverId == serverId }
        }
        Log2.d { "撤回刷新：talker=$talker svrId=$serverId bindings=${bindings.size} targets=${targets.size}" }
        targets.forEach { (view, msg) ->
            view.postOnAnimation {
                guard("refresh") {
                    val current = bindings[view] ?: return@guard
                    if (current.instance === msg.instance) applyOrClear(view, current)
                }
            }
        }
    }

    private fun onBind(param: HookParam) {
        val holder = param.args.getOrNull(0) ?: return
        val row = rowViewOf(holder) ?: return
        val msg = MessageInfo.find(param.args.getOrNull(1), 2) ?: return
        Log2.d { "撤回绑定：row=${row.javaClass.simpleName} msg=$msg" }

        bindings[row] = msg
        row.postOnAnimation {
            guard("bind") {
                val current = bindings[row] ?: return@guard
                if (current.instance === msg.instance) applyOrClear(row, current)
            }
        }
    }

    private fun onRecycled(param: HookParam) {
        val row = param.args.getOrNull(0) as? View ?: return
        bindings.remove(row)
        row.postOnAnimation { guard("recycle") { clearStyle(row) } }
    }

    private fun rowViewOf(holder: Any): View? {
        (holder as? View)?.let { return it }
        exactViewField(holder)?.let { return it }
        return Refl.firstFieldOfType(holder) { View::class.java.isAssignableFrom(it) } as? View
    }

    private fun exactViewField(holder: Any): View? {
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
        return null
    }

    private fun applyOrClear(row: View, msg: MessageInfo) {
        if (Prefs.noticeEnabled() && msg.isUsable && !msg.isSelfSender && RecallStore.isRecalled(msg)) {
            applyStyle(row, msg)
        } else {
            clearStyle(row)
        }
    }

    private fun applyStyle(row: View, msg: MessageInfo) {
        Log2.d { "撤回样式应用：talker=${msg.talker} svrId=${msg.serverId} dim=${Prefs.noticeDim()} badge=${Prefs.noticeBadge()}" }

        val content = findMessageContent(row)

        if (Prefs.noticeDim() && content != null) {
            val previous = dimmed.put(row, content)
            if (previous != null && previous !== content) previous.alpha = 1f
            content.alpha = DIM_ALPHA
        }

        if (Prefs.noticeBadge()) {
            attachBadge(row, msg, content ?: row)
        }

        Log2.d { "已上色：talker=${msg.talker} svrId=${msg.serverId} anchor=${content?.javaClass?.simpleName}" }
    }

    private fun clearStyle(row: View) {
        dimmed.remove(row)?.alpha = 1f
        removeBadge(row)
    }

    private fun attachBadge(row: View, msg: MessageInfo, anchor: View) {
        if (badges.containsKey(row)) return

        val drawable = RecallNoticeDrawable(
            row.context,
            label = Prefs.noticeLabel(),
            time = RecallStore.timeOf(msg.talker, msg.serverId)
        )
        row.overlay.add(drawable)

        val badge = Badge(
            drawable = drawable,
            isSelfSender = msg.isSelfSender,
            anchor = anchor,
            preDraw = ViewTreeObserver.OnPreDrawListener {
                badges[row]?.let { guard("place") { place(row, it) } }
                true
            }
        )
        badges[row] = badge
        row.viewTreeObserver.addOnPreDrawListener(badge.preDraw)
        place(row, badge)
    }

    private fun removeBadge(row: View) {
        val badge = badges.remove(row) ?: return
        runCatching { row.viewTreeObserver.removeOnPreDrawListener(badge.preDraw) }
        runCatching { row.overlay.remove(badge.drawable) }
        if (badge.originalPaddingBottom >= 0) {
            runCatching {
                row.setPadding(row.paddingLeft, row.paddingTop, row.paddingRight, badge.originalPaddingBottom)
            }
        }
    }

    private fun place(row: View, badge: Badge) {
        if (!row.isAttachedToWindow || row.width == 0 || row.height == 0) return

        var anchor = badge.anchor
        if (!anchor.isAttachedToWindow || anchor.width == 0) {
            anchor = findMessageContent(row) ?: row
            badge.anchor = anchor
        }

        row.getLocationOnScreen(badge.rowLoc)
        anchor.getLocationOnScreen(badge.anchorLoc)

        val anchorLeft = (badge.anchorLoc[0] - badge.rowLoc[0]).toFloat()
        val anchorRight = anchorLeft + anchor.width
        val anchorTop = (badge.anchorLoc[1] - badge.rowLoc[1]).toFloat()

        val d = badge.drawable
        val w = d.intrinsicWidth
        val h = d.intrinsicHeight
        val gap = dp(row.context, GAP_DP).toFloat()

        val rawX = anchorLeft + (anchor.width - w) / 2f
        val anchorBottom = anchorTop + anchor.height
        val rawY = anchorBottom + gap * 2

        if (badge.originalPaddingBottom < 0) {
            badge.originalPaddingBottom = row.paddingBottom
        }
        val deficit = rawY + h - row.height
        if (deficit > 0f && badge.extraPadding == 0) {
            val extra = deficit.toInt().coerceAtMost(h + gap.toInt())
            if (extra > 0) {
                badge.extraPadding = extra
                runCatching {
                    row.setPadding(
                        row.paddingLeft,
                        row.paddingTop,
                        row.paddingRight,
                        badge.originalPaddingBottom + extra,
                    )
                }
            }
        }

        val maxX = (row.width - w).coerceAtLeast(0).toFloat()
        val maxY = (row.height - h).coerceAtLeast(0).toFloat()
        val left = rawX.coerceIn(0f, maxX).toInt()
        val top = rawY.coerceIn(0f, maxY).toInt()

        if (d.bounds.left != left || d.bounds.top != top) {
            d.setBounds(left, top, left + w, top + h)
        }
    }

    private fun findMessageContent(row: View): View? {
        firstTaggedBubble(row)?.let { return it }
        val holder = row.tag
        if (holder != null) {
            var c: Class<*>? = holder.javaClass
            while (c != null && c != Any::class.java) {
                val m = c.declaredMethods.firstOrNull {
                    it.name == "getMainContainerView" && it.parameterTypes.isEmpty()
                }
                if (m != null) {
                    val v = runCatching {
                        m.isAccessible = true
                        m.invoke(holder) as? View
                    }.getOrNull()
                    if (v != null && v.width > 0) return v
                }
                c = c.superclass
            }
        }
        return null
    }

    private fun firstTaggedBubble(view: View): View? {
        if (view !is ViewGroup) return null
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            val tagClass = child.tag?.javaClass?.name
            if (tagClass != null && tagClass.startsWith("com.tencent.mm.ui.chatting.viewitems")) return child
            firstTaggedBubble(child)?.let { return it }
        }
        return null
    }

    private fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    private class RecallNoticeDrawable(context: Context, label: String, time: Long) : Drawable() {

        private val icon = Prefs.badgeType() == Prefs.BADGE_TYPE_ICON

        private val text = buildString {
            append(label)
            if (time > 0) {
                append(' ')
                append(timeFormat.format(Date(time)))
            }
        }

        private val density = context.resources.displayMetrics.density
        private val scaled = context.resources.displayMetrics.scaledDensity
        private val padPx = (PAD_DP * density + 0.5f).toInt()

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (icon) Color.WHITE else TEXT_FG
            textSize = (if (icon) 12f else 11f) * scaled
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            alpha = (255 * DIM_ALPHA).toInt()
        }
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (icon) ICON_FG else TEXT_BG
            alpha = (255 * DIM_ALPHA).toInt()
        }

        private val widthPx: Int
        private val heightPx: Int

        init {
            if (icon) {
                widthPx = (ICON_SIZE_DP * density + 0.5f).toInt()
                heightPx = widthPx
            } else {
                heightPx = (TEXT_HEIGHT_DP * density + 0.5f).toInt()
                widthPx = (textPaint.measureText(text) + 2 * padPx).toInt()
                    .coerceAtLeast(heightPx)
            }
        }

        override fun getIntrinsicWidth(): Int = widthPx
        override fun getIntrinsicHeight(): Int = heightPx

        override fun draw(canvas: Canvas) {
            val b: Rect = bounds
            if (b.width() == 0 || b.height() == 0) return
            val radius = b.height() / 2f
            if (icon) {
                canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), radius, bgPaint)
            } else {
                canvas.drawRoundRect(RectF(b), radius, radius, bgPaint)
            }
            val fm = textPaint.fontMetrics
            val baseline = b.exactCenterY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(if (icon) "撤" else text, b.exactCenterX(), baseline, textPaint)
        }

        override fun setAlpha(alpha: Int) {
            textPaint.alpha = alpha
            bgPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            textPaint.colorFilter = colorFilter
            bgPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
