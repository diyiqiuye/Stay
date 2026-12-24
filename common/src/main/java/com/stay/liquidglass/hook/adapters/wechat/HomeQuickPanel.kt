package com.stay.liquidglass.hook.adapters.wechat

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import com.stay.hook.Db
import com.stay.liquidglass.config.GlassConfig
import org.json.JSONObject
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal object HomeQuickPanel {

    private enum class ActionKind(val prefKey: String, val label: String) {
        SCAN(Prefs.HOME_QUICK_PANEL_ACT_SCAN, "扫一扫"),
        PAY(Prefs.HOME_QUICK_PANEL_ACT_PAY, "收付款"),
        MARK_READ(Prefs.HOME_QUICK_PANEL_ACT_MARK_READ, "清空未读"),
        ADD_FRIEND(Prefs.HOME_QUICK_PANEL_ACT_ADD_FRIEND, "加好友"),
        MOMENTS(Prefs.HOME_QUICK_PANEL_ACT_MOMENTS, "朋友圈"),
    }

    private class HitokotoItem(val text: String, val source: String)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Stay-HomeQuickPanel").apply { isDaemon = true }
    }

    private val fallbackQuotes = listOf(
        HitokotoItem("把普通的日子过得浪漫一点。", "Stay 一言"),
        HitokotoItem("山高月小，水落石出。", "苏轼"),
        HitokotoItem("人生忽如寄，莫辜负茶、汤和好天气。", "汪曾祺"),
        HitokotoItem("凡是过往，皆为序章。", "莎士比亚"),
        HitokotoItem("且听风吟，静待花开。", "村上春树"),
        HitokotoItem("愿你出走半生，归来仍是少年。", "网络"),
        HitokotoItem("保持热爱，奔赴山海。", "网络"),
        HitokotoItem("星光不问赶路人，时光不负有心人。", "大冰"),
        HitokotoItem("且将新火试新茶，诗酒趁年华。", "苏轼"),
        HitokotoItem("所求皆如愿，所行化坦途。", "古语"),
    )

    @Volatile
    private var cachedQuote: HitokotoItem? = null

    @Volatile
    private var lastQuoteRequestAt = 0L

    private var fallbackIndex = 0
    private var panelRoot: ViewGroup? = null
    private var overlayView: View? = null
    private var transition: PanelTransition? = null
    private var cleanup: (() -> Unit)? = null

    private class SpringValue(
        initial: Float,
        private val response: Float,
        bounce: Float,
    ) {
        var value: Float = initial
            private set
        var velocity: Float = 0f
            private set
        private var target: Float = initial
        private val omega = (2.0 * Math.PI / response).toFloat()
        private val zeta = (1f - bounce).coerceIn(0.05f, 1f)

        fun setTarget(next: Float) {
            target = next
        }

        fun snap(value: Float) {
            this.value = value
            target = value
            velocity = 0f
        }

        fun advance(dt: Float) {
            if (zeta >= 0.999f) {
                val e = kotlin.math.exp(-omega * dt)
                val d = value - target
                val c1 = d
                val c2 = velocity + omega * d
                value = target + (c1 + c2 * dt) * e
                velocity = (c2 - omega * (c1 + c2 * dt)) * e
            } else {
                val wd = omega * kotlin.math.sqrt(1f - zeta * zeta)
                val e = kotlin.math.exp(-zeta * omega * dt)
                val d = value - target
                val c1 = d
                val c2 = (velocity + zeta * omega * d) / wd
                val cos = kotlin.math.cos(wd * dt)
                val sin = kotlin.math.sin(wd * dt)
                value = target + e * (c1 * cos + c2 * sin)
                velocity = e * (-zeta * omega * (c1 * cos + c2 * sin) + wd * (-c1 * sin + c2 * cos))
            }
        }

        fun settled(): Boolean =
            kotlin.math.abs(value - target) < 0.001f && kotlin.math.abs(velocity) < 0.002f
    }

    private class PanelTransition(
        private val shell: View,
        private val content: View,
        private val scrim: View,
        private val clipPath: Path,
        private val panelWidth: Float,
        private val panelHeight: Float,
        private val pivotX: Float,
        private val pivotY: Float,
        private val startDiameter: Float,
        private val panelRadius: Float,
        private val remove: () -> Unit,
    ) : Choreographer.FrameCallback {
        private val clock = Choreographer.getInstance()
        private val shape = SpringValue(0f, 0.35f, 0.35f)
        private val alpha = SpringValue(0f, 0.2f, 0f)
        private val clipRect = RectF()
        private var last = 0L
        private var action: (() -> Unit)? = null
        private var closing = false
        private var running = false

        init {
            shell.pivotX = panelWidth * 0.5f
            shell.pivotY = panelHeight * 0.5f
            shell.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }

        fun open() {
            closing = false
            shape.setTarget(1f)
            alpha.setTarget(1f)
            applyFrame()
            start()
        }

        fun close(after: (() -> Unit)? = null) {
            closing = true
            if (after != null) action = after
            shape.setTarget(0f)
            alpha.setTarget(0f)
            start()
        }

        fun cancel() {
            running = false
            clock.removeFrameCallback(this)
            action = null
            shell.setLayerType(View.LAYER_TYPE_NONE, null)
        }

        private fun start() {
            if (running) return
            running = true
            last = 0L
            clock.postFrameCallback(this)
        }

        private fun finish() {
            running = false
            shell.setLayerType(View.LAYER_TYPE_NONE, null)
            val run = action
            action = null
            remove()
            run?.invoke()
        }

        private fun applyFrame() {
            val p = shape.value
            val startSx = startDiameter / panelWidth
            val startSy = startDiameter / panelHeight
            val sx = (startSx + (1f - startSx) * p).coerceAtLeast(0.02f)
            val sy = (startSy + (1f - startSy) * p).coerceAtLeast(0.02f)
            shell.scaleX = sx
            shell.scaleY = sy
            val offset = 1f - p
            shell.translationX = (pivotX - panelWidth * 0.5f) * offset
            shell.translationY = (pivotY - panelHeight * 0.5f) * offset
            val tRad = p.coerceIn(0f, 1f)
            val radiusPx = startDiameter * 0.5f + (panelRadius - startDiameter * 0.5f) * tRad
            val rxLocal = (radiusPx / sx).coerceIn(0f, panelWidth * 0.5f)
            val ryLocal = (radiusPx / sy).coerceIn(0f, panelHeight * 0.5f)
            clipPath.reset()
            clipRect.set(0f, 0f, panelWidth, panelHeight)
            clipPath.addRoundRect(clipRect, rxLocal, ryLocal, Path.Direction.CW)
            val a = alpha.value.coerceIn(0f, 1f)
            shell.alpha = a
            scrim.alpha = a * 0.22f
            shell.invalidateOutline()
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val dt = if (last == 0L) 1f / 60f else (frameTimeNanos - last) / 1e9f
            last = frameTimeNanos
            val step = dt.coerceIn(0f, 0.05f)
            shape.advance(step)
            alpha.advance(step)
            applyFrame()
            if (closing && alpha.settled() &&
                (shape.settled() || (kotlin.math.abs(shape.value) < 0.02f && kotlin.math.abs(shape.velocity) < 0.8f))
            ) {
                return finish()
            }
            if (!closing && shape.settled() && alpha.settled()) {
                shape.snap(1f)
                alpha.snap(1f)
                applyFrame()
                running = false
                shell.setLayerType(View.LAYER_TYPE_NONE, null)
                return
            }
            clock.postFrameCallback(this)
        }
    }

    fun toggle(anchor: View, root: ViewGroup, config: GlassConfig) {
        val current = overlayView
        if (current != null && panelRoot === root) {
            transition?.close()
            return
        }
        dismissImmediate()
        open(anchor, root, config)
    }

    fun dismissForRoot(root: View?, animated: Boolean) {
        val currentRoot = panelRoot ?: return
        if (root != null && root.rootView !== currentRoot.rootView && root !== currentRoot) return
        if (animated) transition?.close() else dismissImmediate()
    }

    fun dismissImmediate() {
        transition?.cancel()
        transition = null
        val run = cleanup
        cleanup = null
        run?.invoke()
    }

    private fun open(anchor: View, root: ViewGroup, config: GlassConfig) {
        if (!anchor.isAttachedToWindow || root.width <= 0 || root.height <= 0) return
        val scene = WeChatFoldPresentation.nativeFeed(root) ?: findConversationScene(root)
        if (scene == null || scene === root || isAncestor(scene, root)) {
            return
        }
        val context = anchor.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).roundToInt()
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val ink = if (dark) Color.WHITE else Color.rgb(28, 28, 30)
        val secondary = if (dark) 0xAFFFFFFF.toInt() else 0x8C000000.toInt()

        val xy = IntArray(2).also(anchor::getLocationInWindow)
        val safe = root.rootWindowInsets?.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val leftSafe = safe?.left ?: 0
        val rightSafe = safe?.right ?: 0
        val w = minOf(dp(344), root.width - leftSafe - rightSafe - dp(32)).coerceAtLeast(dp(260))

        val enabledActions = ActionKind.entries.filter { Prefs.getBool(it.prefKey, true) }
        val showTime = Prefs.getBool(Prefs.HOME_QUICK_PANEL_CARD_TIME, true)
        val showWallet = Prefs.getBool(Prefs.HOME_QUICK_PANEL_CARD_WALLET, true)
        val showHitokoto = Prefs.getBool(Prefs.HOME_QUICK_PANEL_CARD_HITOKOTO, true)

        val cardColor = if (dark) 0x3AFFFFFF else 0x38FFFFFF
        val cardStroke = if (dark) 0x1FFFFFFF else 0x12000000

        fun tileBackground(radiusDp: Int = 20): android.graphics.drawable.Drawable {
            val normal = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusDp * density
                setColor(cardColor)
                setStroke(dp(1).coerceAtLeast(1), cardStroke)
            }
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
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = ViewGroup.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        fun spacer(heightDp: Int) {
            content.addView(View(context), LinearLayout.LayoutParams(-1, dp(heightDp)))
        }

        content.addView(brandHeader(context, ink, secondary) { dp(it) })
        spacer(10)

        fun addRowTiles(tiles: List<Pair<ActionKind, Int>>, heightDp: Int) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            tiles.forEachIndexed { index, (kind, textSp) ->
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    background = tileBackground(18)
                    setPadding(dp(6), 0, dp(6), 0)
                    addView(ActionIconView(context, kind, ink), LinearLayout.LayoutParams(dp(21), dp(21)))
                    addView(TextView(context).apply {
                        text = kind.label
                        textSize = textSp.toFloat()
                        setTextColor(ink)
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        includeFontPadding = false
                        setPadding(dp(5), 0, 0, 0)
                    }, LinearLayout.LayoutParams(-2, -2))
                    setOnClickListener { handleAction(context, kind) }
                }
                val lp = LinearLayout.LayoutParams(0, dp(heightDp), 1f)
                if (index > 0) lp.leftMargin = dp(8)
                row.addView(tile, lp)
            }
            content.addView(row, LinearLayout.LayoutParams(-1, dp(heightDp)))
        }

        if (showTime || showWallet) {
            val topRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            if (showTime) {
                val now = java.util.Calendar.getInstance()
                val chinese = android.icu.util.ChineseCalendar().apply {
                    timeInMillis = now.timeInMillis
                }
                val lunarMonth = chinese.get(android.icu.util.Calendar.MONTH) + 1
                val lunarDay = chinese.get(android.icu.util.Calendar.DAY_OF_MONTH)
                val leap = chinese.get(android.icu.util.Calendar.IS_LEAP_MONTH) == 1
                val monthNames = arrayOf("正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月")
                val dayNames = arrayOf(
                    "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
                    "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
                    "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
                )
                val weekNames = arrayOf("星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六")
                val weekText = weekNames[(now.get(java.util.Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
                val lunarText = (if (leap) "闰" else "") +
                    monthNames[(lunarMonth - 1).coerceIn(0, 11)] +
                    dayNames[(lunarDay - 1).coerceIn(0, 29)]
                val dateCard = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = tileBackground(20)
                    setPadding(dp(14), dp(8), dp(10), dp(8))
                    addView(TextView(context).apply {
                        text = "${now.get(java.util.Calendar.MONTH) + 1}月${now.get(java.util.Calendar.DAY_OF_MONTH)}日"
                        textSize = 20f
                        setTextColor(ink)
                        typeface = Typeface.DEFAULT_BOLD
                        includeFontPadding = false
                        maxLines = 1
                    })
                    addView(TextView(context).apply {
                        text = "$weekText · $lunarText"
                        textSize = 11f
                        setTextColor(secondary)
                        includeFontPadding = false
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(6), 0, 0)
                    })
                }
                val lp = LinearLayout.LayoutParams(0, dp(84), 1f)
                if (showWallet) lp.rightMargin = dp(5)
                topRow.addView(dateCard, lp)
            }
            if (showWallet) {
                var masked = true
                var generation = 0
                var balanceFen: Long? = null
                var amountView: TextView? = null
                var hintView: TextView? = null
                fun render() {
                    val amount = amountView ?: return
                    val hint = hintView ?: return
                    if (masked) {
                        amount.text = "¥ ******"
                        hint.text = "点击显示余额"
                    } else {
                        val fen = balanceFen
                        amount.text = if (fen != null) {
                            val f = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.CHINA))
                            "¥ ${f.format(BigDecimal.valueOf(fen, 2))}"
                        } else {
                            "¥ --"
                        }
                        hint.text = "点击隐藏余额"
                    }
                }
                val walletCard = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    background = tileBackground(20)
                    setPadding(dp(14), dp(8), dp(12), dp(8))
                    addView(TextView(context).apply {
                        text = "钱包余额"
                        textSize = 12f
                        setTextColor(secondary)
                        includeFontPadding = false
                    })
                    addView(TextView(context).apply {
                        textSize = 18f
                        setTextColor(ink)
                        typeface = Typeface.DEFAULT_BOLD
                        includeFontPadding = false
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(4), 0, 0)
                    }.also { amountView = it })
                    addView(TextView(context).apply {
                        textSize = 10f
                        setTextColor(secondary)
                        includeFontPadding = false
                        setPadding(0, dp(3), 0, 0)
                    }.also { hintView = it })
                    render()
                    setOnClickListener {
                        masked = !masked
                        generation++
                        val gen = generation
                        render()
                        if (!masked) {
                            executor.execute {
                                val value = readWalletBalance()
                                mainHandler.post {
                                    if (gen == generation) {
                                        balanceFen = value
                                        render()
                                    }
                                }
                            }
                        }
                    }
                }
                val lp = LinearLayout.LayoutParams(0, dp(84), 1f)
                if (showTime) lp.leftMargin = dp(5)
                topRow.addView(walletCard, lp)
            }
            content.addView(topRow, LinearLayout.LayoutParams(-1, dp(84)))
        }

        if (enabledActions.isNotEmpty()) {
            if (showTime || showWallet) spacer(10)
            when (enabledActions.size) {
                5 -> {
                    addRowTiles(enabledActions.subList(0, 2).map { it to 14 }, 50)
                    spacer(8)
                    addRowTiles(enabledActions.subList(2, 5).map { it to 12 }, 50)
                }
                4 -> {
                    addRowTiles(enabledActions.subList(0, 2).map { it to 14 }, 50)
                    spacer(8)
                    addRowTiles(enabledActions.subList(2, 4).map { it to 14 }, 50)
                }
                3 -> addRowTiles(enabledActions.map { it to 12 }, 50)
                2 -> addRowTiles(enabledActions.map { it to 14 }, 50)
                1 -> addRowTiles(enabledActions.map { it to 14 }, 50)
            }
        }

        if (showHitokoto) {
            if (showTime || showWallet || enabledActions.isNotEmpty()) spacer(10)
            val quoteText = TextView(context).apply {
                textSize = 14f
                setTextColor(ink)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setLineSpacing(0f, 1.12f)
            }
            val quoteSource = TextView(context).apply {
                textSize = 11f
                setTextColor(secondary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(0, dp(6), 0, 0)
            }
            val initial = cachedQuote ?: fallbackQuotes.first()
            quoteText.text = initial.text
            quoteSource.text = initial.source

            fun applyQuote(item: HitokotoItem) {
                quoteText.text = item.text
                quoteSource.text = item.source
            }

            fun requestQuote(fromUserTap: Boolean) {
                val now = System.currentTimeMillis()
                if (now - lastQuoteRequestAt < 900L) return
                lastQuoteRequestAt = now
                quoteText.animate().cancel()
                quoteSource.animate().cancel()
                quoteText.animate().alpha(0.25f).setDuration(110).start()
                quoteSource.animate().alpha(0.25f).setDuration(110).start()
                executor.execute {
                    val fetched = fetchHitokoto()
                    mainHandler.post {
                        if (!quoteText.isAttachedToWindow) return@post
                        val item = fetched ?: nextFallback(fromUserTap)
                        cachedQuote = item
                        applyQuote(item)
                        quoteText.animate().alpha(1f).setDuration(190).setInterpolator(LinearInterpolator()).start()
                        quoteSource.animate().alpha(1f).setDuration(190).setInterpolator(LinearInterpolator()).start()
                    }
                }
            }

            if (cachedQuote == null) requestQuote(false)

            val quoteCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                background = tileBackground(20)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                addView(quoteText)
                addView(quoteSource)
                setOnClickListener { requestQuote(true) }
            }
            content.addView(quoteCard, LinearLayout.LayoutParams(-1, dp(80)))
        }

        content.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED,
        )
        val bottom = xy[1] - dp(12)
        val minTop = (safe?.top ?: 0) + dp(72)
        val maxHeight = (bottom - minTop).coerceAtLeast(dp(200))
        val h = minOf(content.measuredHeight, maxHeight)
        val left = (xy[0] + anchor.width - w).coerceIn(leftSafe + dp(16), root.width - rightSafe - dp(16) - w)
        val radius = minOf(dp(28).toFloat(), h / 2f)
        val metrics = Density(density)
        val shape = com.kyant.capsule.ContinuousRoundedRectangle(with(metrics) { radius.toDp() })
        val outline = shape.createOutline(
            androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()),
            androidx.compose.ui.unit.LayoutDirection.Ltr,
            metrics,
        )
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }.asAndroidPath()
        val percent = 100f * radius / minOf(w, h)

        val scrim = View(context).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
        }
        val overlay = FrameLayout(context).apply {
            clipChildren = false
            isFocusable = false
            setOnClickListener { transition?.close() }
        }
        val halo = dp(36)
        val card = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(halo, halo, halo, halo)
        }
        val glass = WeChatConversationGlassPanel(
            context,
            scene,
            config,
            h / density,
            percent,
            nativeSurfaceColor = null,
            fixedBlurDp = WeChatMenuMaterial.BLUR_DP,
            darkHighlightColor = WeChatMenuMaterial.DARK_HIGHLIGHT,
        )
        val shellClip = Path()
        val shell = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    if (!shellClip.isEmpty) outline.setPath(shellClip)
                }
            }
        }
        shell.addView(glass, -1, -1)
        glass.setPanelContour(path, null, WeChatMenuMaterial.REFRACTION_DEPTH)
        glass.update(config, 0, 0, w, h, percent)

        val viewport = FrameLayout(context)
        viewport.addView(ScrollView(context).apply {
            isFocusable = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content, -1, -2)
        }, -1, -1)
        shell.addView(viewport, -1, -1)
        card.addView(shell, ViewGroup.LayoutParams(w, h))
        overlay.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        overlay.addView(card, FrameLayout.LayoutParams(w + 2 * halo, h + 2 * halo).apply {
            leftMargin = left - halo
            topMargin = bottom - h - halo
        })

        val dispatcher = if (Build.VERSION.SDK_INT >= 33) anchor.findOnBackInvokedDispatcher() else null
        var backCallback: android.window.OnBackInvokedCallback? = null
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) dismissImmediate()
        }
        val detachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                dismissImmediate()
            }
        }
        overlay.addOnAttachStateChangeListener(detachListener)
        var cleaned = false
        cleanup = {
            if (!cleaned) {
                cleaned = true
                if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
                if (Build.VERSION.SDK_INT >= 33) {
                    backCallback?.let { cb -> dispatcher?.unregisterOnBackInvokedCallback(cb) }
                }
                overlay.removeOnAttachStateChangeListener(detachListener)
                (overlay.parent as? ViewGroup)?.removeView(overlay)
                if (overlayView === overlay) {
                    overlayView = null
                    transition = null
                    panelRoot = null
                }
            }
        }
        root.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        if (Build.VERSION.SDK_INT >= 33 && dispatcher != null) {
            val cb = android.window.OnBackInvokedCallback {
                transition?.close()
            }
            backCallback = cb
            dispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                cb,
            )
        }

        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        overlay.bringToFront()
        overlayView = overlay
        panelRoot = root
        val rootLoc = IntArray(2).also(root::getLocationInWindow)
        val startCx = xy[0] - rootLoc[0] + anchor.width / 2f
        val startCy = xy[1] - rootLoc[1] + anchor.height / 2f
        val panelTop = bottom - h
        val shadowInset = dp(16).toFloat()
        val startDiameter = (anchor.height - 2f * shadowInset).coerceAtLeast(dp(36).toFloat())
        transition = PanelTransition(
            shell = shell,
            content = content,
            scrim = scrim,
            clipPath = shellClip,
            panelWidth = w.toFloat(),
            panelHeight = h.toFloat(),
            pivotX = startCx - left,
            pivotY = startCy - panelTop,
            startDiameter = startDiameter,
            panelRadius = radius,
            remove = ::dismissImmediate,
        ).also { it.open() }
    }

    private fun brandHeader(
        context: Context,
        ink: Int,
        secondary: Int,
        dp: (Int) -> Int,
    ): View {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        header.addView(TextView(context).apply {
            text = "Stay"
            textSize = 18f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
        }, LinearLayout.LayoutParams(-2, -2))
        header.addView(TextView(context).apply {
            text = "Beyond the Ordinary"
            textSize = 11f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = 0.04f
            setPadding(0, dp(2), 0, 0)
        }, LinearLayout.LayoutParams(-2, -2))
        return header
    }

    private fun findConversationScene(root: ViewGroup): View? {
        if (root === overlayView) return null
        var cls: Class<*>? = root.javaClass
        while (cls != null && cls != Any::class.java) {
            if (cls.name == "com.tencent.mm.ui.conversation.ConversationRecyclerView" ||
                cls.name == "com.tencent.mm.ui.conversation.ConversationListView"
            ) return root
            cls = cls.superclass
        }
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child === overlayView) continue
            if (child is ViewGroup) {
                findConversationScene(child)?.let { return it }
            }
        }
        return null
    }

    private fun isAncestor(ancestor: View?, child: View?): Boolean {
        if (ancestor == null || child == null) return false
        var current = child.parent
        while (current is View) {
            if (current === ancestor) return true
            current = current.parent
        }
        return false
    }

    private fun handleAction(context: Context, kind: ActionKind) {
        when (kind) {
            ActionKind.MARK_READ -> {
                transition?.close()
                markAllAsRead(context.applicationContext)
            }

            ActionKind.SCAN -> closeThenLaunch(context, "com.tencent.mm.plugin.scanner.ui.BaseScanUI")

            ActionKind.PAY -> {
                val openPay = {
                    val opened = launchClass(context, "com.tencent.mm.plugin.offline.ui.WalletOfflineCoinPurseUI")
                    if (!opened) {
                        launchClass(
                            context,
                            "com.tencent.mm.plugin.mall.ui.MallIndexUIv2",
                            "key_not_goto_launcher_ui_when_back" to true,
                        )
                    }
                }
                val current = transition
                if (current != null) current.close(openPay) else openPay()
            }

            ActionKind.ADD_FRIEND ->
                closeThenLaunch(context, "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI")

            ActionKind.MOMENTS ->
                closeThenLaunch(context, "com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI")
        }
    }

    private fun closeThenLaunch(context: Context, className: String) {
        val current = transition
        if (current != null) {
            current.close { launchClass(context, className) }
        } else {
            launchClass(context, className)
        }
    }

    private fun launchClass(context: Context, className: String, vararg extras: Pair<String, Any>): Boolean {
        return runCatching {
            val intent = Intent().setClassName("com.tencent.mm", className)
            for ((key, value) in extras) {
                when (value) {
                    is Boolean -> intent.putExtra(key, value)
                    is String -> intent.putExtra(key, value)
                    is Int -> intent.putExtra(key, value)
                }
            }
            context.startActivity(intent)
            true
        }.onFailure {
            Log2.w("快捷面板打开失败 $className：${it.message}")
            Toast.makeText(context, "打开失败", Toast.LENGTH_SHORT).show()
        }.getOrDefault(false)
    }

    private fun markAllAsRead(appContext: Context) {
        executor.execute {
            val count = runCatching {
                val talkers = Db.queryStrings(
                    "SELECT username FROM rconversation WHERE unReadCount>0 OR unReadMuteCount>0 OR atCount>0",
                )
                val method = Symbols.convUpdateUnread ?: return@runCatching -1
                val getter = Symbols.convStorageGetter ?: return@runCatching -1
                val serviceGet = Symbols.serviceGet ?: return@runCatching -1
                method.isAccessible = true
                getter.isAccessible = true
                serviceGet.isAccessible = true
                val service = serviceGet.invoke(null, getter.declaringClass) ?: return@runCatching -1
                val storage = getter.invoke(service) ?: return@runCatching -1
                var marked = 0
                for (talker in talkers) {
                    if (talker.isBlank()) continue
                    if (runCatching { method.invoke(storage, talker); true }.getOrDefault(false)) marked++
                }
                marked
            }.getOrDefault(-1)
            mainHandler.post {
                runCatching {
                    val text = if (count >= 0) "已清空 $count 个会话的未读" else "清空未读失败"
                    Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun readWalletBalance(): Long? {
        val read = Symbols.walletCacheRead ?: return null
        val serviceGet = Symbols.serviceGet ?: return null
        return runCatching {
            read.isAccessible = true
            serviceGet.isAccessible = true
            val cacheClass = read.declaringClass
            val ifaceClass = Class.forName(
                "com.tencent.mm.plugin.wxpay.api.IPluginWxPay",
                false,
                cacheClass.classLoader,
            )
            val service = serviceGet.invoke(null, ifaceClass) ?: return null
            val getter = service.javaClass.declaredMethods.firstOrNull {
                it.parameterTypes.isEmpty() && it.returnType == cacheClass
            }?.apply { isAccessible = true } ?: return null
            val cache = getter.invoke(service) ?: return null
            val enumClass = read.parameterTypes.getOrNull(0) ?: return null
            val key = enumClass.enumConstants?.firstOrNull {
                (it as? Enum<*>)?.name == "USERINFO_NEW_BALANCE_LONG_SYNC"
            } ?: return null
            read.invoke(cache, key, null) as? Long
        }.onFailure { Log2.d { "读取钱包余额失败：${it.message}" } }.getOrNull()
    }

    private fun nextFallback(fromUserTap: Boolean): HitokotoItem {
        if (!fromUserTap) {
            cachedQuote?.let { return it }
            return fallbackQuotes[fallbackIndex % fallbackQuotes.size]
        }
        fallbackIndex = (fallbackIndex + 1) % fallbackQuotes.size
        return fallbackQuotes[fallbackIndex]
    }

    private fun fetchHitokoto(): HitokotoItem? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL("https://v1.hitokoto.cn/?encode=json&charset=utf-8").openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code != 200) return null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val text = json.optString("hitokoto").trim()
            if (text.isBlank()) return null
            val from = json.optString("from").trim()
            val who = json.optString("from_who").trim().let { if (it == "null") "" else it }
            val detail = listOf(who, from).filter { it.isNotBlank() }.joinToString(" · ")
            HitokotoItem(text, if (detail.isBlank()) "一言 · 点击换一句" else "—— $detail")
        } catch (t: Throwable) {
            Log2.d { "一言拉取失败：${t.message}" }
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private class ActionIconView(
        context: Context,
        private val kind: ActionKind,
        color: Int,
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val s = minOf(width, height).toFloat() / 24f
            val ox = (width - 24f * s) / 2f
            val oy = (height - 24f * s) / 2f
            canvas.save()
            canvas.translate(ox, oy)
            canvas.scale(s, s)
            when (kind) {
                ActionKind.SCAN -> {
                    val p = Path()
                    p.moveTo(4f, 9f); p.lineTo(4f, 4f); p.lineTo(9f, 4f)
                    p.moveTo(15f, 4f); p.lineTo(20f, 4f); p.lineTo(20f, 9f)
                    p.moveTo(20f, 15f); p.lineTo(20f, 20f); p.lineTo(15f, 20f)
                    p.moveTo(9f, 20f); p.lineTo(4f, 20f); p.lineTo(4f, 15f)
                    canvas.drawPath(p, paint)
                    canvas.drawLine(4f, 12f, 20f, 12f, paint)
                }
                ActionKind.PAY -> {
                    val p = Path()
                    p.moveTo(7f, 4.5f); p.lineTo(12f, 10.5f); p.lineTo(17f, 4.5f)
                    p.moveTo(12f, 10.5f); p.lineTo(12f, 19.5f)
                    p.moveTo(8f, 12.5f); p.lineTo(16f, 12.5f)
                    p.moveTo(8f, 15.8f); p.lineTo(16f, 15.8f)
                    canvas.drawPath(p, paint)
                }
                ActionKind.MARK_READ -> {
                    canvas.drawCircle(12f, 12f, 8.5f, paint)
                    val p = Path().apply {
                        moveTo(8f, 12f); lineTo(10.8f, 14.8f); lineTo(16f, 9.5f)
                    }
                    canvas.drawPath(p, paint)
                }
                ActionKind.ADD_FRIEND -> {
                    canvas.drawCircle(9f, 7.8f, 3.2f, paint)
                    val p = Path().apply {
                        moveTo(3.2f, 19f)
                        cubicTo(3.2f, 15.2f, 5.8f, 13.6f, 9f, 13.6f)
                        cubicTo(12.2f, 13.6f, 14.4f, 14.8f, 14.6f, 17.4f)
                    }
                    canvas.drawPath(p, paint)
                    canvas.drawLine(18f, 13.8f, 18f, 19.8f, paint)
                    canvas.drawLine(15f, 16.8f, 21f, 16.8f, paint)
                }
                ActionKind.MOMENTS -> {
                    val body = Path().apply {
                        moveTo(9f, 6.5f); lineTo(10.2f, 4.8f); lineTo(13.8f, 4.8f); lineTo(15f, 6.5f)
                    }
                    canvas.drawPath(body, paint)
                    canvas.drawRoundRect(
                        android.graphics.RectF(3.8f, 6.5f, 20.2f, 19.5f),
                        3f, 3f, paint,
                    )
                    canvas.drawCircle(12f, 13f, 3.3f, paint)
                }
            }
            canvas.restore()
        }
    }
}
