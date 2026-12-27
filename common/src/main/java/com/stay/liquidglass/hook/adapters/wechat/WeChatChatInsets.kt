package com.stay.liquidglass.hook.adapters.wechat

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import com.stay.liquidglass.hook.GlassInstaller
import com.stay.liquidglass.hook.HookConfigReader
import com.stay.liquidglass.compat.XC_MethodHook
import java.util.WeakHashMap

internal object WeChatChatInsets {
    private val immersiveRoots = WeakHashMap<View, Boolean>()
    private val nativeNavigationColors = WeakHashMap<View, Int>()
    private val nativeInsets = WeakHashMap<View, NativeInset>()
    private data class NativeInset(val width: Int, val height: Int, val bottom: Int)
    private val observed = WeakHashMap<View, Unit>()
    private val gestureFeeds = java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val CHAT_LAYOUT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout"

    internal fun hasType(view: Any, name: String): Boolean {
        var type: Class<*>? = view.javaClass
        while (type != null) {
            if (type.name == name) return true
            type = type.superclass
        }
        return false
    }

    internal fun embeddedHost(page: View): ViewGroup? {
        var ancestor = page.parent as? ViewGroup
        while (ancestor != null) {
            if (hasType(ancestor, "com.tencent.mm.ui.tools.TestTimeForChatting")) return ancestor
            ancestor = ancestor.parent as? ViewGroup
        }
        return null
    }

    fun bindExisting(view: View) {
        if (view !is ViewGroup || !hasType(view, CHAT_LAYOUT) || observed.put(view, Unit) != null) return
        val binding = ChatBinding(view)
        view.addOnAttachStateChangeListener(binding)
        if (view.isAttachedToWindow) binding.onViewAttachedToWindow(view)
    }

    fun setGestureFeed(page: View, enabled: Boolean) {
        if (enabled) gestureFeeds.add(page) else gestureFeeds.remove(page)
    }

    fun configure(decor: View, enabled: Boolean) {
        activityOf(decor)?.window?.navigationBarColor?.let { color ->
            if (Color.alpha(color) >= 224) nativeNavigationColors[decor] = color
        }
        if (enabled && immersiveRoots[decor] != true) {
            val insets = decor.rootWindowInsets
            val bottom = navigationBottom(decor, insets)
            if (bottom > 0) nativeInsets[decor] = NativeInset(decor.width, decor.height, bottom)
        } else if (!enabled) {
            nativeInsets.remove(decor)
        }
        immersiveRoots[decor] = enabled
    }

    fun install(loader: ClassLoader) {
        val pageType = WeChatUiHooks.findClass(CHAT_LAYOUT, loader)
            .asSubclass(ViewGroup::class.java)
        WeChatUiHooks.hookAllConstructors(pageType, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                bindExisting(param.thisObject as? View ?: return)
            }
        })

        val windowType = WeChatUiHooks.findClass("com.android.internal.policy.PhoneWindow", loader)
        WeChatUiHooks.hookAllMethods(windowType, "setNavigationBarColor", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val color = param.args.firstOrNull() as? Int ?: return
                if (Color.alpha(color) < 224) return
                val decor = (param.thisObject as? Window)?.peekDecorView() ?: return
                nativeNavigationColors[decor] = color
            }
        })
    }

    internal fun activityOf(view: View): Activity? {
        var context = view.context
        while (context is ContextWrapper && context !is Activity) {
            val base = context.baseContext
            if (base === context) return null
            context = base
        }
        return context as? Activity
    }

    @Suppress("DEPRECATION")
    private fun navigationBottom(view: View, insets: WindowInsets?): Int {
        if (WeChatChatDeviceTuning.isPhn110) {
            return WeChatChatDeviceTuning.fixedNavigationBottom(view, insets)
        }
        insets ?: return 0
        if (Build.VERSION.SDK_INT >= 30) {
            return maxOf(
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom,
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom,
            )
        }
        val current = insets.systemWindowInsetBottom
        val stable = insets.stableInsetBottom
        if (current > stable && current - stable > 100 * view.resources.displayMetrics.density) return stable
        return maxOf(current, stable, if (Build.VERSION.SDK_INT >= 29) insets.mandatorySystemGestureInsets.bottom else 0)
    }

    private class ChatBinding(
        private val page: ViewGroup,
    ) : View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private var observer: ViewTreeObserver? = null
        private var activity: Activity? = null
        private var owner: View? = null
        private var standaloneImmersed = false
        private var edgeChild: View? = null
        private var edgeWrapper: ViewGroup? = null
        private var edgeChecked = false
        private var originalMargin = 0
        private var ownedMargin: Int? = null
        private var openedPadding = false
        private class EdgeColor(val getter: java.lang.reflect.Method, val setter: java.lang.reflect.Method) {
            fun read(view: View) = getter.invoke(view) as Int
            fun write(view: View, color: Int) { setter.invoke(view, color) }
        }
        private var edgeColor: EdgeColor? = null
        private var originalColor: Int? = null
        private var nativeBottom = 0
        private var appliedBottom: Int? = null
        private val rootPosition = IntArray(2)
        private val ownerPosition = IntArray(2)
        private val pagePosition = IntArray(2)
        private val visibleFrame = Rect()
        private var metrics: android.view.WindowMetrics? = null
        private var metricsInsets: WindowInsets? = null
        private var metricsWidth = 0
        private var metricsHeight = 0
        private var metricsConfiguration = 0
        private var retryMetricsAt = 0L
        private val fill = object : ColorDrawable(Color.TRANSPARENT) {
            override fun draw(canvas: android.graphics.Canvas) {
                val container = owner ?: return
                if (!page.isShown || !page.isAttachedToWindow) return
                page.getLocationInWindow(pagePosition)
                container.getLocationInWindow(ownerPosition)
                val left = pagePosition[0] - ownerPosition[0]
                val saved = canvas.save()
                canvas.clipRect(left, bounds.top, left + page.width, bounds.bottom)
                super.draw(canvas)
                canvas.restoreToCount(saved)
            }
        }
        private var fillAttached = false
        private var lastFillLeft = Int.MIN_VALUE
        private var stripPaint: Paint? = null
        private var stripOriginalAlpha = 255
        private var stripChecked = false

        private fun bindNavStrip() {
            if (stripChecked) return
            stripChecked = true
            val field = page.javaClass.declaredFields.firstOrNull {
                !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == Paint::class.java
            } ?: return
            runCatching {
                field.isAccessible = true
                val paint = field.get(page) as? Paint ?: return
                stripPaint = paint
                stripOriginalAlpha = paint.alpha
            }
        }

        private fun syncNavStrip(enabled: Boolean) {
            bindNavStrip()
            val paint = stripPaint ?: return
            val target = if (enabled) 0 else stripOriginalAlpha
            if (paint.alpha != target) {
                paint.alpha = target
                page.invalidate()
            }
        }

        override fun onViewAttachedToWindow(v: View) {
            val host = activityOf(page) ?: return
            if (host.isFinishing || host.isDestroyed) return
            val container = embeddedHost(page)
            if (container == null && !hasType(host, "com.tencent.mm.ui.chatting.ChattingUI")) return
            activity = host
            changeOwner(container)
            observer = page.viewTreeObserver.also { it.addOnPreDrawListener(this) }
        }

        override fun onViewDetachedFromWindow(v: View) {
            restoreEdge()
            stripPaint?.let { if (it.alpha != stripOriginalAlpha) it.alpha = stripOriginalAlpha }
            observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
            observer = null
            activity?.takeIf { standaloneImmersed }?.let { host ->
                mainHandler.post { if (!page.isAttachedToWindow) setStandaloneImmersed(host, false) }
            }
            changeOwner(null)
            activity = null
            metrics = null
            metricsInsets = null
            retryMetricsAt = 0L
        }

        private fun changeOwner(next: View?) {
            if (owner === next) return
            owner?.let { old ->
                if (fillAttached) old.overlay.remove(fill)
                if (appliedBottom == old.paddingBottom) {
                    old.setPadding(old.paddingLeft, old.paddingTop, old.paddingRight, nativeBottom)
                }
            }
            owner = next
            nativeBottom = next?.paddingBottom ?: 0
            appliedBottom = null
            fillAttached = false
            lastFillLeft = Int.MIN_VALUE
        }

        override fun onPreDraw(): Boolean {
            val host = activity ?: return true
            if (host.isFinishing || host.isDestroyed) return true
            val root = host.window.peekDecorView() ?: return true
            if (page.rootView !== root) return true
            val enabled = HookConfigReader.startupSnapshot("com.tencent.mm")?.enabled != false &&
                immersiveRoots[root] != false
            syncNavStrip(enabled)
            val currentOwner = owner
            if (currentOwner == null) {
                val active = page.isShown && page.height > 0 && page in gestureFeeds
                setStandaloneImmersed(host, active)
                if (active) extendEdge(root, standalone = true) else restoreEdge()
                return true
            }
            if (currentOwner.rootView !== root) return true
            if (enabled && page.isShown && page.height > 0 && page in gestureFeeds) {
                extendEdge(root, standalone = false)
            } else if (edgeChecked) restoreEdge()
            if (!page.isShown || page.height <= 0 || root.height <= 0) {
                updateFill(currentOwner, root, 0)
                if (enabled) return true
            }

            val retainedPadding = appliedBottom?.takeIf { currentOwner.paddingBottom == it }
            if (retainedPadding == null) nativeBottom = currentOwner.paddingBottom
            val ownedPadding = (retainedPadding ?: nativeBottom) - nativeBottom
            val extra = if (enabled && page !in gestureFeeds) {
                requiredPadding(host, root, currentOwner, ownedPadding)
            } else 0
            val target = nativeBottom + extra
            updateFill(currentOwner, root, extra)
            if (currentOwner.paddingBottom == target) return true

            val changedTarget = appliedBottom != target
            appliedBottom = target
            if (false && changedTarget) {
                android.util.Log.d("LiquidTabWeChatInsets", "embedded chat: native=$nativeBottom added=$extra")
            }
            currentOwner.setPadding(currentOwner.paddingLeft, currentOwner.paddingTop, currentOwner.paddingRight, target)
            return !changedTarget
        }

        private fun restoreEdge() {
            val wrapper = edgeWrapper
            val color = originalColor
            val field = edgeColor
            if (wrapper != null && color != null && field != null) runCatching {
                if (field.read(wrapper) == Color.TRANSPARENT) {
                    field.write(wrapper, color)
                    wrapper.invalidate()
                }
            }
            originalColor = null
            edgeColor = null
            val child = edgeChild
            val params = child?.layoutParams as? ViewGroup.MarginLayoutParams
            if (child != null && params != null && params.bottomMargin == ownedMargin) {
                params.bottomMargin = originalMargin
                child.layoutParams = params
            }
            if (openedPadding) edgeWrapper?.clipToPadding = true
            openedPadding = false
            ownedMargin = null
            edgeChild = null
            edgeWrapper = null
            edgeChecked = false
        }

        private fun extendEdge(root: View, standalone: Boolean) {
            if (Build.VERSION.SDK_INT < 30) return
            val insets = root.rootWindowInsets ?: return
            if (insets.isVisible(WindowInsets.Type.ime()) || insets.getInsets(WindowInsets.Type.ime()).bottom > 0) return
            val buttons = insets.getInsetsIgnoringVisibility(WindowInsets.Type.tappableElement())
            if (buttons.bottom > 0 || buttons.left > 0 || buttons.right > 0) {
                restoreEdge()
                return
            }
            if (edgeChecked && edgeWrapper == null) return
            if (!edgeChecked || edgeChild?.parent !== edgeWrapper || edgeChild?.rootView !== root) {
                restoreEdge()
                edgeChecked = true
                val child = generateSequence<View>(page) { it.parent as? View }.take(20)
                    .singleOrNull { view -> (view.parent as? ViewGroup)?.let {
                        hasType(it, "com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout")
                    } == true } ?: return
                val parent = child.parent as? ViewGroup ?: return
                val type = parent.javaClass
                edgeColor = runCatching {
                    val getter = type.getMethod("getNavigationBarBackgroundColor")
                    val setter = type.getMethod("setNavigationBarBackgroundColor", Integer.TYPE)
                    check(getter.returnType == Integer.TYPE && setter.returnType == Void.TYPE)
                    check(!java.lang.reflect.Modifier.isStatic(getter.modifiers) &&
                        !java.lang.reflect.Modifier.isStatic(setter.modifiers))
                    EdgeColor(getter, setter)
                }.onFailure {
                    android.util.Log.w("LiquidTabWeChatInsets", "Navigation background contract unavailable", it)
                }.getOrNull() ?: return
                edgeChild = child
                edgeWrapper = parent
            }
            val child = edgeChild ?: return
            val wrapper = edgeWrapper ?: return
            if (child.isLayoutRequested || child.width != wrapper.width || wrapper.width != root.width) return
            if (wrapper.height != root.height) {
                wrapper.getLocationInWindow(ownerPosition)
                if (ownerPosition[1] + wrapper.height != root.height) return
            }
            edgeColor?.let { field ->
                runCatching {
                    val color = field.read(wrapper)
                    if (color != Color.TRANSPARENT) {
                        field.write(wrapper, Color.TRANSPARENT)
                        originalColor = color
                        wrapper.invalidate()
                    }
                }.onFailure { edgeColor = null }
            }
            if (!standalone || wrapper.height != root.height) return
            val nav = if (WeChatChatDeviceTuning.isPhn110) {
                WeChatChatDeviceTuning.fixedNavigationBottom(root, insets)
            } else {
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
            }
            val gap = wrapper.height - child.bottom
            val params = child.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (nav <= 0 || gap <= 0 || kotlin.math.abs(gap - nav) > 1 || params.bottomMargin == ownedMargin) return
            originalMargin = params.bottomMargin
            params.bottomMargin -= gap
            ownedMargin = params.bottomMargin
            if (wrapper.paddingBottom > 0 && wrapper.clipToPadding) {
                openedPadding = true
                wrapper.clipToPadding = false
            }
            child.layoutParams = params
        }

        private fun setStandaloneImmersed(host: Activity, enabled: Boolean) {
            if (standaloneImmersed == enabled) return
            standaloneImmersed = enabled
            GlassInstaller.setNavigationBarImmersion(host, enabled)
        }

        private fun requiredPadding(host: Activity, root: View, container: View, ownedPadding: Int): Int {
            val insets = root.rootWindowInsets
            if (Build.VERSION.SDK_INT >= 30 && insets?.isVisible(WindowInsets.Type.ime()) == true) return 0
            root.getLocationOnScreen(rootPosition)
            container.getLocationOnScreen(ownerPosition)
            val rootBottom = rootPosition[1] + root.height
            val window = if (Build.VERSION.SDK_INT >= 30) windowMetrics(host, root, insets) else null
            val reportedNav = maxOf(navigationBottom(root, insets), navigationBottom(root, window?.windowInsets))
            val nav = if (reportedNav > 0) reportedNav else nativeInsets[root]?.takeIf {
                it.width == root.width && it.height == root.height
            }?.bottom ?: 0
            if (nav <= 0) return 0

            root.getWindowVisibleDisplayFrame(visibleFrame)
            val keyboardThreshold = maxOf(nav * 2, (80f * root.resources.displayMetrics.density).toInt())
            if (!visibleFrame.isEmpty && rootBottom - visibleFrame.bottom > keyboardThreshold) return 0
            val safeBottom = (window?.bounds?.bottom ?: rootBottom) - nav
            val ownerContentBottom = ownerPosition[1] + container.height - nativeBottom
            page.getLocationOnScreen(pagePosition)
            val nativeContentBottom = minOf(
                ownerContentBottom,
                pagePosition[1] + page.height + ownedPadding - page.paddingBottom,
            )
            return (nativeContentBottom - safeBottom).coerceIn(0, nav)
        }

        @android.annotation.TargetApi(30)
        private fun windowMetrics(host: Activity, root: View, insets: WindowInsets?): android.view.WindowMetrics? {
            val configuration = root.resources.configuration.hashCode()
            val now = SystemClock.uptimeMillis()
            if (metricsInsets != insets || metricsWidth != root.width || metricsHeight != root.height ||
                metricsConfiguration != configuration || (retryMetricsAt != 0L && now >= retryMetricsAt)
            ) {
                metricsInsets = insets
                metricsWidth = root.width
                metricsHeight = root.height
                metricsConfiguration = configuration
                metrics = runCatching { host.windowManager.currentWindowMetrics }.getOrNull()
                retryMetricsAt = if (navigationBottom(root, metrics?.windowInsets) == 0 && navigationBottom(root, insets) == 0) {
                    now + 500L
                } else 0L
            }
            return metrics
        }

        private fun updateFill(container: View, root: View, extra: Int) {
            if (extra <= 0) {
                if (fillAttached) container.overlay.remove(fill)
                fillAttached = false
                return
            }
            val color = nativeNavigationColors[root] ?: run {
                val value = TypedValue()
                if (page.context.theme.resolveAttribute(android.R.attr.navigationBarColor, value, true)) {
                    value.data
                } else Color.TRANSPARENT
            }
            fill.color = color
            val bottom = container.height - nativeBottom
            fill.setBounds(0, bottom - extra, container.width, bottom)
            page.getLocationInWindow(pagePosition)
            container.getLocationInWindow(ownerPosition)
            val left = pagePosition[0] - ownerPosition[0]
            if (left != lastFillLeft) {
                lastFillLeft = left
                fill.invalidateSelf()
            }
            if (!fillAttached || fill.callback == null) {
                container.overlay.add(fill)
                fillAttached = true
            }
        }
    }
}
