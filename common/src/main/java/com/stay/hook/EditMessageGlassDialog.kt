package com.stay.hook

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import com.stay.liquidglass.config.GlassConfig
import com.stay.liquidglass.hook.HookConfigReader
import com.stay.liquidglass.hook.adapters.wechat.WeChatConversationGlassPanel
import com.stay.liquidglass.hook.adapters.wechat.WeChatMenuMaterial
import com.kyant.capsule.ContinuousRoundedRectangle
import kotlin.math.roundToInt

internal object EditMessageGlassDialog {

    private const val PACKAGE = "com.tencent.mm"
    private const val CHAT_SCENE = "com.tencent.mm.pluginsdk.ui.chat.ChattingContent"
    private const val CHAT_SCROLL = "com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout"
    private const val MIUIX_SMOOTHING = 0.5f
    private const val ACCENT = 0xFF07C160.toInt()
    private const val DANGER = 0xFFE64545.toInt()

    private var current: Overlay? = null

    fun show(
        activity: Activity,
        title: String,
        subtitle: String,
        initialText: String,
        confirmLabel: String,
        neutralLabel: String?,
        onNeutral: (() -> Unit)?,
        onConfirm: (String) -> Boolean,
        onDismiss: () -> Unit,
    ) {
        current?.dismiss()
        val root = activity.window?.decorView as? ViewGroup ?: return
        if (root.width <= 0 || root.height <= 0) return
        val context = activity
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).roundToInt()
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val ink = if (dark) Color.WHITE else Color.rgb(28, 28, 30)
        val secondary = if (dark) 0xAFFFFFFF.toInt() else 0x8C000000.toInt()
        val cardColor = if (dark) 0x3AFFFFFF else 0x38FFFFFF
        val cardStroke = if (dark) 0x1FFFFFFF else 0x12000000

        val safe = root.rootWindowInsets?.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val available = root.width - (safe?.left ?: 0) - (safe?.right ?: 0) - dp(32)
        val width = minOf(dp(340), available).coerceAtLeast(dp(260))

        fun rounded(radiusDp: Int, color: Int, stroke: Boolean = true): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusDp * density
                setColor(color)
                if (stroke) setStroke(dp(1).coerceAtLeast(1), cardStroke)
            }

        fun clickableBackground(radiusDp: Int, color: Int): RippleDrawable {
            val normal = rounded(radiusDp, color)
            val mask = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusDp * density
                setColor(Color.WHITE)
            }
            return RippleDrawable(
                ColorStateList.valueOf(if (dark) 0x2EFFFFFF else 0x24000000),
                normal,
                mask,
            )
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(18))
        }

        content.addView(TextView(context).apply {
            text = title
            textSize = 17f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (subtitle.isNotBlank()) {
            content.addView(TextView(context).apply {
                text = subtitle
                textSize = 12.5f
                setTextColor(secondary)
                includeFontPadding = false
                setPadding(0, dp(6), 0, dp(14))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val input = EditText(context).apply {
            setText(initialText)
            if (initialText.isNotEmpty()) setSelection(initialText.length)
            setTextColor(ink)
            setHintTextColor(secondary)
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            maxLines = 8
            gravity = Gravity.TOP or Gravity.START
            includeFontPadding = false
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(16, cardColor)
        }
        content.addView(input, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(16) })

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (!neutralLabel.isNullOrBlank()) {
            val neutral = TextView(context).apply {
                text = neutralLabel
                textSize = 14f
                setTextColor(DANGER)
                gravity = Gravity.CENTER
                includeFontPadding = false
                background = clickableBackground(18, cardColor)
                setPadding(dp(16), dp(10), dp(16), dp(10))
                setOnClickListener {
                    dismiss()
                    onNeutral?.invoke()
                }
            }
            actions.addView(neutral, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }

        actions.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))

        val cancel = TextView(context).apply {
            text = "取消"
            textSize = 14f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { dismiss() }
        }
        actions.addView(cancel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        val save = TextView(context).apply {
            text = confirmLabel
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 18 * density
                    setColor(ACCENT)
                },
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 18 * density
                    setColor(Color.WHITE)
                },
            )
            setPadding(dp(18), dp(10), dp(18), dp(10))
            setOnClickListener {
                val text = input.text?.toString().orEmpty()
                if (onConfirm(text)) dismiss()
            }
        }
        actions.addView(save, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(6) })

        content.addView(actions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED,
        )
        val height = content.measuredHeight

        val scene = findChatScene(root) ?: root
        val config = HookConfigReader.cachedSnapshot(PACKAGE) ?: HookConfigReader.read(context, PACKAGE)
        val glassConfig = WeChatMenuMaterial.apply(config).copy(cornerSmoothing = MIUIX_SMOOTHING)
        val radius = minOf(dp(28).toFloat(), height / 2f)
        val metrics = Density(density)
        val shape = ContinuousRoundedRectangle(with(metrics) { radius.toDp() })
        val outline = shape.createOutline(
            androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat()),
            androidx.compose.ui.unit.LayoutDirection.Ltr,
            metrics,
        )
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }.asAndroidPath()
        val percent = 100f * radius / minOf(width, height)

        val scrim = View(context).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            setOnClickListener { dismiss() }
        }
        val overlay = FrameLayout(context).apply {
            clipChildren = false
            isFocusable = false
        }
        val card = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = true
        }
        val glass = WeChatConversationGlassPanel(
            context,
            scene,
            glassConfig,
            height / density,
            percent,
            nativeSurfaceColor = null,
            fixedBlurDp = WeChatMenuMaterial.BLUR_DP,
            darkHighlightColor = WeChatMenuMaterial.DARK_HIGHLIGHT,
            refractionDepth = WeChatMenuMaterial.REFRACTION_DEPTH,
        )
        val viewport = object : FrameLayout(context) {
            override fun dispatchDraw(canvas: android.graphics.Canvas) {
                val save = canvas.save()
                canvas.clipPath(path)
                super.dispatchDraw(canvas)
                canvas.restoreToCount(save)
            }
        }
        viewport.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(glass, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        card.addView(viewport, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        overlay.addView(scrim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        overlay.addView(card, FrameLayout.LayoutParams(width, height, Gravity.CENTER))

        val dispatcher = if (Build.VERSION.SDK_INT >= 33) root.findOnBackInvokedDispatcher() else null
        var backCallback: android.window.OnBackInvokedCallback? = null
        if (Build.VERSION.SDK_INT >= 33 && dispatcher != null) {
            val cb = android.window.OnBackInvokedCallback { dismiss() }
            backCallback = cb
            dispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                cb,
            )
        }

        val overlayState = Overlay(root, overlay, activity, input, backCallback, dispatcher, onDismiss)
        current = overlayState

        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        overlay.bringToFront()
        glass.setPanelContour(path, null, WeChatMenuMaterial.REFRACTION_DEPTH)
        glass.update(glassConfig, 0, 0, width, height, percent)

        card.alpha = 0f
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180L).start()
        scrim.animate().alpha(0.22f).setDuration(180L).start()

        input.requestFocus()
        input.post {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun dismiss() {
        current?.dismiss()
    }

    private fun findChatScene(root: ViewGroup): View? {
        val queue = ArrayDeque<View>()
        queue += root
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view.javaClass.name == CHAT_SCENE && view.parent?.javaClass?.name == CHAT_SCROLL) {
                return view
            }
            if (view is ViewGroup) {
                for (i in 0 until minOf(view.childCount, 60)) queue += view.getChildAt(i)
            }
        }
        return null
    }

    private class Overlay(
        private val root: ViewGroup,
        private val view: View,
        private val activity: Activity,
        private val input: EditText,
        private val backCallback: android.window.OnBackInvokedCallback?,
        private val dispatcher: android.window.OnBackInvokedDispatcher?,
        private val onDismiss: () -> Unit,
    ) {
        private var dismissed = false

        fun dismiss() {
            if (dismissed) return
            dismissed = true
            runCatching {
                if (Build.VERSION.SDK_INT >= 33 && backCallback != null && dispatcher != null) {
                    dispatcher.unregisterOnBackInvokedCallback(backCallback)
                }
            }
            runCatching {
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(input.windowToken, 0)
            }
            runCatching { (view.parent as? ViewGroup)?.removeView(view) }
            if (current === this) current = null
            runCatching { onDismiss() }
        }
    }
}
