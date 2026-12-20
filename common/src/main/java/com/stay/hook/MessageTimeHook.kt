package com.stay.hook

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import android.widget.TextView
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import com.stay.dex.Symbols
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap

object MessageTimeHook {

    private data class OriginalStyle(
        val textColor: Int,
        val textSizePx: Float,
        val paddingLeft: Int,
        val paddingTop: Int,
        val paddingRight: Int,
        val paddingBottom: Int,
        val gravity: Int,
        val layoutParams: RelativeLayout.LayoutParams?,
        val background: Drawable?,
    )

    private val originals = Collections.synchronizedMap(WeakHashMap<TextView, OriginalStyle>())

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        val m = Symbols.chatItemBind
        if (m == null) {
            Log2.w("消息时间增强：未解析到聊天消息绑定方法")
            return
        }
        runCatching {
            Hooks.hookMethod(m, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    runCatching { onBind(param) }
                        .onFailure { Log2.d { "消息时间增强异常：${it.message}" } }
                }
            })
            Log2.i("消息时间增强 hook 已安装")
        }.onFailure { Log2.w("消息时间增强 hook 安装失败：${it.message}") }
    }

    private fun onBind(param: HookParam) {
        val holder = param.args.getOrNull(0) ?: return
        val row = rowViewOf(holder) ?: return
        val time = timeViewOf(row) ?: return
        if (!Prefs.messageTimeEnabled()) {
            restore(time)
            return
        }
        val msg = MessageInfo.find(param.args.getOrNull(1), 2) ?: return
        render(msg, time)
    }

    private fun render(msg: MessageInfo, time: TextView) {
        saveOriginal(time)

        time.background = null
        time.text = formatTemplate(msg)
        time.visibility = View.VISIBLE

        val context = time.context
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val rawColor = if (dark) Prefs.messageTimeColorDark() else Prefs.messageTimeColorLight()
        val color = runCatching { Color.parseColor(rawColor.trim()) }.getOrElse { Color.GRAY }
        time.setTextColor(color)
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, Prefs.messageTimeSize().toFloat())

        val dm = context.resources.displayMetrics
        val edgeMarginPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12f, dm).toInt()
        val verticalPaddingPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 2f, dm).toInt()
        time.setPadding(time.paddingLeft, verticalPaddingPx, time.paddingRight, verticalPaddingPx)

        val lp = time.layoutParams as? RelativeLayout.LayoutParams
        if (lp != null) {
            if (Prefs.messageTimeCentered() || msg.isSystem) {
                lp.addRule(RelativeLayout.CENTER_HORIZONTAL)
                lp.removeRule(RelativeLayout.ALIGN_PARENT_START)
                lp.removeRule(RelativeLayout.ALIGN_PARENT_END)
                lp.marginStart = 0
                lp.marginEnd = 0
                time.gravity = Gravity.CENTER_HORIZONTAL
            } else {
                lp.removeRule(RelativeLayout.CENTER_HORIZONTAL)
                if (msg.isSelfSender) {
                    lp.removeRule(RelativeLayout.ALIGN_PARENT_START)
                    lp.addRule(RelativeLayout.ALIGN_PARENT_END)
                    lp.marginEnd = edgeMarginPx
                    lp.marginStart = 0
                    time.gravity = Gravity.END
                } else {
                    lp.removeRule(RelativeLayout.ALIGN_PARENT_END)
                    lp.addRule(RelativeLayout.ALIGN_PARENT_START)
                    lp.marginStart = edgeMarginPx
                    lp.marginEnd = 0
                    time.gravity = Gravity.START
                }
            }
            time.layoutParams = lp
        }
    }

    private fun saveOriginal(time: TextView) {
        if (originals.containsKey(time)) return
        val lp = time.layoutParams as? RelativeLayout.LayoutParams
        val copy = lp?.let { RelativeLayout.LayoutParams(it) }
        originals[time] = OriginalStyle(
            textColor = time.currentTextColor,
            textSizePx = time.textSize,
            paddingLeft = time.paddingLeft,
            paddingTop = time.paddingTop,
            paddingRight = time.paddingRight,
            paddingBottom = time.paddingBottom,
            gravity = time.gravity,
            layoutParams = copy,
            background = time.background,
        )
    }

    private fun restore(time: TextView) {
        val original = originals.remove(time) ?: return
        time.setTextColor(original.textColor)
        time.setTextSize(TypedValue.COMPLEX_UNIT_PX, original.textSizePx)
        time.setPadding(
            original.paddingLeft,
            original.paddingTop,
            original.paddingRight,
            original.paddingBottom,
        )
        time.gravity = original.gravity
        time.background = original.background
        original.layoutParams?.let { time.layoutParams = it }
    }

    private fun formatTemplate(msg: MessageInfo): String {
        var result = Prefs.messageTimeTemplate()
        if (result.contains("\$time")) {
            result = result.replace("\$time", formatTime(msg.createTime, Prefs.messageTimeFormat()))
        }
        if (result.contains("\$relativeTime")) {
            result = result.replace("\$relativeTime", relativeTime(msg.createTime))
        }
        if (result.contains("\$type")) {
            result = result.replace("\$type", msg.typeCode.toString())
        }
        if (result.contains("\$msgId")) {
            result = result.replace("\$msgId", msg.localId.toString())
        }
        if (result.contains("\$msgSvrId")) {
            result = result.replace("\$msgSvrId", msg.serverId.toString())
        }
        if (result.contains("\$mentionedUsers")) {
            result = result.replace("\$mentionedUsers", mentionedUsersText(msg))
        }
        return result
    }

    private fun mentionedUsersText(msg: MessageInfo): String {
        val users = msg.mentionedUsers
        return when {
            users.isEmpty() -> ""
            users.contains("announcement@all") -> "群公告"
            users.contains("notify@all") &&
                (msg.content.contains("@所有人") || msg.content.contains("@ all people")) -> "@所有人"
            else -> "@${users.size} 人"
        }
    }

    private fun normalizeMillis(time: Long): Long =
        if (time in 1L..99_999_999_999L) time * 1000L else time

    private fun formatTime(time: Long, pattern: String): String {
        val millis = normalizeMillis(time)
        val p = pattern.ifBlank { Prefs.DEFAULT_MESSAGE_TIME_FORMAT }
        return runCatching {
            SimpleDateFormat(p, Locale.getDefault()).format(Date(millis))
        }.getOrElse {
            runCatching {
                SimpleDateFormat(Prefs.DEFAULT_MESSAGE_TIME_FORMAT, Locale.getDefault()).format(Date(millis))
            }.getOrDefault(millis.toString())
        }
    }

    private fun relativeTime(time: Long): String {
        val create = normalizeMillis(time)
        val zone = ZoneId.systemDefault()
        val epochDay = LocalDate.now(zone).toEpochDay() -
            Instant.ofEpochMilli(create).atZone(zone).toLocalDate().toEpochDay()
        return when {
            epochDay > 1L -> "${epochDay} 天前"
            epochDay == 1L -> "昨天"
            else -> {
                val diff = System.currentTimeMillis() - create
                when {
                    diff <= 0L -> "刚刚"
                    else -> {
                        val mins = diff / 60000L
                        val hours = diff / 3600000L
                        when {
                            mins < 1L -> "刚刚"
                            hours < 1L -> "${mins} 分钟前"
                            else -> "${maxOf(hours, 1L)} 小时前"
                        }
                    }
                }
            }
        }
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

    private fun timeViewOf(row: View): TextView? {
        val tag = row.tag
        if (tag != null) {
            (Refl.field(tag, "timeTV") as? TextView)?.let { return it }
        }
        return findTimeView(row)
    }

    private fun findTimeView(view: View): TextView? {
        if (view is TextView) {
            val id = view.id
            if (id != View.NO_ID) {
                val name = runCatching {
                    view.resources.getResourceEntryName(id)
                }.getOrNull()
                if (name == "timeTV") return view
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findTimeView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
