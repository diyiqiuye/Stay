package com.stay.hook

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.liquidglass.hook.adapters.wechat.WeChatLauncherPages
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

 




object WallpaperHook {

    private const val TAG = "Wallpaper"
    private const val TAG_ID = 0x53544159
    private const val TAG_KEY_OVERLAY = 0x5354415A
    private const val PAGER_CLASS = "com.tencent.mm.ui.base.CustomViewPager"
    private const val FROST_CLASS = "com.tencent.mm.ui.FrostedContentView"

    @Volatile
    private var installed = false

    private data class CachedBitmap(val version: Int, val bitmap: Bitmap)

    @Volatile
    private var cache: CachedBitmap? = null

    @Volatile
    private var loadingVersion = -1

    @Volatile
    private var failedVersion = -1

    private val loadLock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val states = WeakHashMap<Activity, ActivityState>()
    private val originalTextColors = WeakHashMap<TextView, Int>()
    private var launcherRef: java.lang.ref.WeakReference<Activity>? = null

    private class ActivityState {
        var pagerRef: java.lang.ref.WeakReference<ViewGroup>? = null
        var appliedVersion = -1
        var textPassDone = false
        var layoutWatcherInstalled = false
        var chatHostRef: java.lang.ref.WeakReference<View>? = null
        var chatSlideRef: java.lang.ref.WeakReference<View>? = null
        var lastChatScanMs = 0L
        var layerBelowChat = false
        var lastLayerScanMs = 0L
    }

    private fun state(activity: Activity): ActivityState = states.getOrPut(activity) { ActivityState() }

    private fun isTarget(activity: Activity): Boolean =
        activity.javaClass.name == "com.tencent.mm.ui.LauncherUI"

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        val app = Core.app ?: return
        runCatching {
            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityResumed(activity: Activity) {
                    if (!isTarget(activity)) return
                    launcherRef = java.lang.ref.WeakReference(activity)
                    mainHandler.post { apply(activity) }
                }

                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    if (isTarget(activity)) {
                        states.remove(activity)
                        if (launcherRef?.get() === activity) launcherRef = null
                    }
                }
            })
            Prefs.addConfigListener(Runnable {
                mainHandler.post { reapply() }
            })
            if (Prefs.wallpaperEnabled()) {
                requestBitmap(Prefs.wallpaperVersion())
            }
            runCatching {
                val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, loader)
                val onResume = launcher.getDeclaredMethod("onResume").apply { isAccessible = true }
                Hooks.hookMethod(onResume, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val act = param.thisObject as? Activity ?: return
                        launcherRef = java.lang.ref.WeakReference(act)
                        mainHandler.post { apply(act) }
                    }
                })
            }.onFailure { Log2.w("[$TAG] LauncherUI hook failed: ${it.message}") }
            installTextContrast()
            mainHandler.postDelayed({
                currentActivities().firstOrNull { isTarget(it) }?.let {
                    launcherRef = java.lang.ref.WeakReference(it)
                    apply(it)
                }
            }, 200L)
        }.onFailure { Log2.w("[$TAG] install failed: ${it.message}", it) }
    }

    private fun currentActivities(): List<Activity> = runCatching {
        val atClass = Class.forName("android.app.ActivityThread")
        val at = atClass.getDeclaredMethod("currentActivityThread").invoke(null)
        val field = atClass.getDeclaredField("mActivities").apply { isAccessible = true }
        val records = field.get(at) as? Map<*, *> ?: return emptyList()
        buildList {
            for (record in records.values) {
                val activity = record?.javaClass?.getDeclaredField("activity")
                    ?.apply { isAccessible = true }
                    ?.get(record) as? Activity ?: continue
                if (activity.isFinishing || activity.isDestroyed) continue
                add(activity)
            }
        }
    }.getOrDefault(emptyList())

    private fun reapply() {
        val activity = launcherRef?.get() ?: return
        if (!Prefs.wallpaperEnabled()) {
            remove(activity)
            return
        }
        apply(activity)
    }

    private fun apply(activity: Activity) {
        if (!isTarget(activity) || activity.isFinishing || activity.isDestroyed) return
        if (!Prefs.wallpaperEnabled()) {
            remove(activity)
            return
        }
        val version = Prefs.wallpaperVersion()
        val bmp = cache?.takeIf { it.version == version }?.bitmap ?: run {
            if (failedVersion != version) requestBitmap(version)
            return
        }
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val st = state(activity)
        val decor = activity.window?.decorView as? ViewGroup ?: return
        runCatching {
            val pager = findMainPager(content, st) ?: return@runCatching
            decorateHost(decor, activity, bmp, st)
            if (!st.textPassDone) {
                st.textPassDone = true
                enhanceExistingTexts(decor)
            }
        }.onFailure { Log2.w("[$TAG] apply failed: ${it.message}", it) }
    }

     
    private fun installTextContrast() {
        runCatching {
            val method = TextView::class.java.getDeclaredMethod(
                "setTextColor",
                Int::class.javaPrimitiveType,
            )
            method.isAccessible = true
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.wallpaperEnabled()) return
                    val tv = param.thisObject as? TextView ?: return
                    val launcher = launcherRef?.get() ?: return
                    if (tv.rootView !== launcher.window?.decorView) return
                    if (isInsideChatView(tv)) return
                    val color = param.args.getOrNull(0) as? Int ?: return
                    val enhanced = enhanceTextColor(tv, color) ?: return
                    param.args[0] = enhanced
                }
            })
        }.onFailure { Log2.w("[$TAG] text contrast hook failed: ${it.message}") }
    }

    private fun enhanceExistingTexts(root: View) {
        val density = root.resources.displayMetrics.density
        val queue = ArrayDeque<View>()
        queue += root
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (isChatContainer(v)) continue
            if (v is TextView) {
                val current = v.currentTextColor
                val enhanced = enhanceTextColor(v, current, density)
                if (enhanced != null) runCatching { v.setTextColor(enhanced) }
            }
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 120)) queue += v.getChildAt(i)
            }
        }
    }

    private fun enhanceTextColor(
        tv: TextView,
        color: Int,
        density: Float = tv.resources.displayMetrics.density,
    ): Int? {
        if (Color.alpha(color) == 0) return null
        if (tv.background != null && tv.width < 110 * density && tv.height < 36 * density) return null
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        if (maxC - minC > 36) return null
        if (b > r + 25 && b > g + 10) return null
        val alpha = Color.alpha(color)
        val lum = (r * 299 + g * 587 + b * 114) / 1000
        val enhanced: Int = when {

            maxC <= 60 && alpha in 60..200 -> (0xE6 shl 24) or (color and 0x00FFFFFF)

            alpha > 200 && lum in 95..235 -> (color and -0x1000000) or 0x16191F
            else -> return null
        }
        if (!originalTextColors.containsKey(tv)) originalTextColors[tv] = color
        return enhanced
    }

    private fun findMainPager(content: ViewGroup, st: ActivityState): ViewGroup? {
        st.pagerRef?.get()?.let { cached ->
            if (cached.parent != null && cached.isAttachedToWindow && WeChatLauncherPages.isMainPager(cached)) return cached
        }
        val queue = ArrayDeque<ViewGroup>()
        queue += content
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (v.javaClass.name == PAGER_CLASS && WeChatLauncherPages.isMainPager(v)) {
                st.pagerRef = java.lang.ref.WeakReference(v)
                return v
            }
            for (i in 0 until min(v.childCount, 40)) {
                (v.getChildAt(i) as? ViewGroup)?.let { queue += it }
            }
        }
        return null
    }

    private fun decorateHost(content: ViewGroup, activity: Activity, bmp: Bitmap, st: ActivityState) {
        val anchor = findChatLayerAnchor(content)
        val anchorParent = anchor?.parent as? ViewGroup
        val host: ViewGroup
        val beforeChild: View?
        if (anchorParent != null) {
            host = anchorParent
            beforeChild = anchor
            st.layerBelowChat = true
        } else {
            host = content
            beforeChild = null
            st.layerBelowChat = false
        }
        var iv = content.getTag(TAG_KEY_OVERLAY) as? ImageView
        if (iv != null && iv.parent !== host) {
            (iv.parent as? ViewGroup)?.removeView(iv)
            iv = null
        }
        if (iv == null) {
            iv = ImageView(activity).apply {
                tag = TAG_ID
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            content.setTag(TAG_KEY_OVERLAY, iv)
            addOverlayView(host, iv, beforeChild)
        } else if (beforeChild != null) {
            val anchorIndex = host.indexOfChild(beforeChild)
            val currentIndex = host.indexOfChild(iv)
            if (anchorIndex >= 0 && currentIndex != anchorIndex - 1) {
                host.removeView(iv)
                addOverlayView(host, iv, beforeChild)
            }
        } else if (host.indexOfChild(iv) != host.childCount - 1) {
            host.removeView(iv)
            addOverlayView(host, iv, null)
        }
        val version = Prefs.wallpaperVersion()
        if (st.appliedVersion != version || iv.drawable == null) {
            iv.setImageDrawable(MultiplyDrawable(bmp, Prefs.wallpaperAlpha()))
            st.appliedVersion = version
        } else {
            (iv.drawable as? MultiplyDrawable)?.setAlpha(Prefs.wallpaperAlpha())
        }
        if (st.layerBelowChat) {
            if (iv.visibility != View.VISIBLE) iv.visibility = View.VISIBLE
        } else {
            syncChatVisibility(activity, iv, st)
        }
        installOverlayWatchers(activity, st)
    }

    private fun addOverlayView(host: ViewGroup, iv: ImageView, beforeChild: View?) {
        val index = if (beforeChild != null && beforeChild.parent === host) {
            host.indexOfChild(beforeChild).coerceIn(0, host.childCount)
        } else {
            host.childCount
        }
        host.addView(
            iv,
            index,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    private fun installOverlayWatchers(activity: Activity, st: ActivityState) {
        if (st.layoutWatcherInstalled) return
        st.layoutWatcherInstalled = true
        val decor = activity.window?.decorView ?: return
        val onLayout = { if (Prefs.wallpaperEnabled()) updateChatOverlay(activity, st) }
        decor.viewTreeObserver.addOnGlobalLayoutListener { onLayout() }
        decor.viewTreeObserver.addOnPreDrawListener {
            if (Prefs.wallpaperEnabled()) updateChatOverlay(activity, st)
            true
        }
    }

    private fun updateChatOverlay(activity: Activity, st: ActivityState) {
        if (activity.isFinishing || activity.isDestroyed) return
        val decor = activity.window?.decorView as? ViewGroup ?: return
        val overlay = decor.getTag(TAG_KEY_OVERLAY) as? ImageView ?: return
        if (!st.layerBelowChat && overlay.parent === decor) {
            val now = SystemClock.uptimeMillis()
            if (now - st.lastLayerScanMs >= 500L) {
                st.lastLayerScanMs = now
                val anchor = findChatLayerAnchor(decor)
                val parent = anchor?.parent as? ViewGroup
                if (parent != null) {
                    decor.removeView(overlay)
                    addOverlayView(parent, overlay, anchor)
                    st.layerBelowChat = true
                }
            }
        }
        if (st.layerBelowChat) {
            if (overlay.visibility != View.VISIBLE) overlay.visibility = View.VISIBLE
            return
        }
        syncChatVisibility(activity, overlay, st)
    }

    private fun findChatLayerAnchor(decor: ViewGroup): View? {
        var found: View? = null
        fun containsSwipeBack(v: View, depth: Int): Boolean {
            if (depth > 12) return false
            if (v.javaClass.name.endsWith("SwipeBackLayout")) return true
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 60)) {
                    if (containsSwipeBack(v.getChildAt(i), depth + 1)) return true
                }
            }
            return false
        }
        fun walk(v: View, depth: Int) {
            if (found != null || depth > 14) return
            if (v.javaClass.name.endsWith("TestTimeForChatting") &&
                v.parent != null && containsSwipeBack(v, 0)
            ) {
                found = v
                return
            }
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 60)) {
                    walk(v.getChildAt(i), depth + 1)
                    if (found != null) return
                }
            }
        }
        walk(decor, 0)
        return found
    }

    private fun syncChatVisibility(activity: Activity, iv: View, st: ActivityState) {
        if (st.layerBelowChat) {
            if (iv.visibility != View.VISIBLE) iv.visibility = View.VISIBLE
            return
        }
        val inChat = isChatVisibleNow(activity, st)
        val settledInChat = inChat && !isChatLeaving(st)
        val want = if (settledInChat) View.GONE else View.VISIBLE
        if (iv.visibility != want) iv.visibility = want
    }

    private fun isChatLeaving(st: ActivityState): Boolean {
        val host = st.chatHostRef?.get() ?: return false
        if (host.animation != null) return true
        if (abs(host.translationX) > 0.5f || abs(host.translationY) > 0.5f) return true
        var slide = st.chatSlideRef?.get()
        if (slide == null || slide.parent == null || !slide.isAttachedToWindow) {
            slide = findChatSlideView(host)
            st.chatSlideRef = slide?.let { java.lang.ref.WeakReference(it) }
        }
        if (slide == null) return false
        if (slide.left > 0 || slide.scrollX != 0 || abs(slide.translationX) > 0.5f) return true
        val swipe = slide.parent as? View
        if (swipe != null && (swipe.scrollX != 0 || abs(swipe.translationX) > 0.5f)) return true
        return false
    }

    private fun findChatSlideView(host: View): View? {
        var found: View? = null
        fun walk(v: View, depth: Int) {
            if (found != null || depth > 5) return
            val name = v.javaClass.name
            if (name.endsWith("FrostedContentView") || name.endsWith("SwipeBackLayout")) {
                found = v
                return
            }
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 10)) walk(v.getChildAt(i), depth + 1)
            }
        }
        walk(host, 0)
        return found
    }

     
    private fun isChatVisibleNow(activity: Activity, st: ActivityState): Boolean {
        val decor = activity.window?.decorView as? ViewGroup ?: return false
        var host = st.chatHostRef?.get()
        if (host != null && (host.parent == null || !host.isAttachedToWindow)) {
            host = null
            st.chatHostRef = null
        }
        if (host != null && isVisibleChatHost(host)) return true
        val now = SystemClock.uptimeMillis()
        if (now - st.lastChatScanMs < 240L) return false
        st.lastChatScanMs = now
        val found = findActiveChatHost(decor)
        if (found != null) st.chatHostRef = java.lang.ref.WeakReference(found)
        return found != null && isVisibleChatHost(found)
    }

    private fun isVisibleChatHost(v: View): Boolean {
        val name = v.javaClass.name
        if (!(name.endsWith("TestTimeForChatting") || name.contains("ChattingUI"))) return false
        return v.visibility == View.VISIBLE && v.isShown && v.width > 0 && v.height > 0 && v.alpha > 0.01f
    }

    private fun findActiveChatHost(decor: ViewGroup): View? {
        var fallback: View? = null
        val stack = ArrayDeque<Pair<View, Int>>()
        stack.add(decor to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 2048) {
            val (v, depth) = stack.removeLast()
            if (isChatContainer(v) && v.parent != null) {
                if (isVisibleChatHost(v) && v.isShown && v.width > 0) return v
                if (fallback == null) fallback = v
            }
            if (v is ViewGroup && depth < 14) {
                for (i in 0 until min(v.childCount, 60)) {
                    stack.add(v.getChildAt(i) to depth + 1)
                }
            }
        }
        return fallback
    }

    private fun isChatContainer(v: View): Boolean {
        val name = v.javaClass.name
        return name.endsWith("TestTimeForChatting") || name.contains("ChattingUI")
    }

    private fun isInsideChatView(view: View): Boolean {
        var cur: View? = view
        while (cur != null) {
            if (isChatContainer(cur)) return true
            cur = cur.parent as? View
        }
        return false
    }

    private class MultiplyDrawable(
        private val source: Bitmap,
        alpha: Float,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            blendMode = BlendMode.MULTIPLY
        }

        init {
            setAlpha(alpha)
        }

        fun setAlpha(alpha: Float) {
            paint.alpha = (alpha.coerceIn(0.10f, 0.50f) * 255f).toInt()
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            val bounds = bounds
            val srcW = source.width
            val srcH = source.height
            val scale = maxOf(bounds.width().toFloat() / srcW, bounds.height().toFloat() / srcH)
            val dw = srcW * scale
            val dh = srcH * scale
            val left = bounds.left + (bounds.width() - dw) / 2f
            val top = bounds.top + (bounds.height() - dh) / 2f
            canvas.save()
            canvas.clipRect(bounds)
            canvas.drawBitmap(
                source,
                null,
                android.graphics.RectF(left, top, left + dw, top + dh),
                paint,
            )
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun remove(activity: Activity) {
        runCatching {
            val decor = activity.window?.decorView as? ViewGroup ?: return@runCatching
            val iv = decor.getTag(TAG_KEY_OVERLAY) as? ImageView
            if (iv != null) decor.removeView(iv)
            decor.setTag(TAG_KEY_OVERLAY, null)
        }
        states[activity]?.textPassDone = false
        runCatching {
            for ((tv, color) in originalTextColors.entries.toList()) {
                if (tv.isAttachedToWindow) tv.setTextColor(color)
                originalTextColors.remove(tv)
            }
        }
    }

    private fun requestBitmap(version: Int) {
        if (version <= 0) return
        synchronized(loadLock) {
            if (loadingVersion == version) return
            loadingVersion = version
        }
        Thread({
            val decoded = decodeWallpaper()
            synchronized(loadLock) {
                if (loadingVersion == version) loadingVersion = -1
                if (decoded != null && Prefs.wallpaperVersion() == version) {
                    cache = CachedBitmap(version, decoded)
                    failedVersion = -1
                } else if (decoded == null) {
                    failedVersion = version
                }
            }
            mainHandler.post { reapply() }
        }, "StayWallpaperLoad").apply {
            isDaemon = true
            start()
        }
    }

    private fun decodeWallpaper(): Bitmap? = runCatching {
        val app = Core.app ?: return@runCatching null
        val encoded = Hooks.readRemotePreference(
            Core.WALLPAPER_PREFS_NAME,
            Core.WALLPAPER_PREF_DATA,
        ) ?: return@runCatching null
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val metrics = app.resources.displayMetrics
        val maxW = metrics.widthPixels.coerceAtLeast(1)
        val maxH = metrics.heightPixels.coerceAtLeast(1)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxW && bounds.outHeight / (sample * 2) >= maxH) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: return@runCatching null
        val scale = min(maxW.toFloat() / raw.width, maxH.toFloat() / raw.height).coerceAtMost(1f)
        if (scale < 0.98f) {
            val scaled = Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            raw.recycle()
            scaled
        } else raw
    }.onFailure { Log2.w("[$TAG] load bitmap failed: ${it.message}", it) }.getOrNull()
}
