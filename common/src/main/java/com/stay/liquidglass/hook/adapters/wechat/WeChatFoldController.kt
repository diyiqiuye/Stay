package com.stay.liquidglass.hook.adapters.wechat

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.stay.liquidglass.hook.GlassHostLayout
import com.stay.core.HomeQuickPanelLongPressAction
import com.stay.core.Prefs
import com.stay.liquidglass.hook.adapters.AdapterBarLayout
import com.stay.liquidglass.compat.XposedBridge
import kotlin.math.abs
import kotlin.math.roundToInt

internal class WeChatFoldController {
    private val tabIndices = listOf(0, 1, 2, 3)
    private val visibleBounds = Rect()
    private var detachedProgress = 0f
    private var detachedTarget = false
    private var widthAnimation: ValueAnimator? = null
    private var tabLayout: AdapterBarLayout? = null
    private val weChatFoldBarBaseTranslations = java.util.WeakHashMap<View, Float>()
    private var managedRoot = java.lang.ref.WeakReference<View>(null)
    private fun nativeVisible(view: View): Boolean {
        if (!view.isShown || !view.getGlobalVisibleRect(visibleBounds)) return false
        var ancestor: View? = view
        while (ancestor != null) {
            if (ancestor.alpha <= 0.05f || ancestor.visibility != View.VISIBLE) return false
            ancestor = ancestor.parent as? View
        }
        return true
    }

    var weChatFoldBarTarget: View? = null
    var weChatFoldBarTouchProxy: WeChatFoldTouchProxy? = null
    private var lastWeChatFoldDiagMessage: String? = null
    private var lastWeChatFoldDiagTime = 0L
    private var lastWeChatFoldBarProbe = 0L
    private var weChatFoldInteractionHoldUntil = 0L
    private companion object {
        const val FOLD_BAR_PROBE_INTERVAL_MS = 120L
        const val FOLD_INTERACTION_SETTLE_MS = 420L
        const val DETACHED_GAP_DP = 12f
        private var activeHost = java.lang.ref.WeakReference<GlassHostLayout>(null)
        private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

        init {
            Prefs.addConfigListener(Runnable {
                if (!Prefs.homeQuickPanelEnabled()) HomeQuickPanel.dismissImmediate()
                mainHandler.post {
                    activeHost.get()?.let { host ->
                        if (host.isAttachedToWindow) host.invalidate()
                    }
                }
            })
        }
    }

    fun layout(width: Int, height: Int): AdapterBarLayout? {
        if (detachedProgress == 0f || height <= 0 || width <= 0) return null
        val reserved = height + DETACHED_GAP_DP * (managedRoot.get()?.resources?.displayMetrics?.density ?: 1f)
        val mainWidth = (width - reserved * detachedProgress).coerceAtLeast(1f)
        return tabLayout?.takeIf { it.mainWidth == mainWidth && it.actionLeft == width.toFloat() }
            ?: AdapterBarLayout(mainWidth, width.toFloat(), 0f, -1, tabIndices, localMainOptics = true,
                indicatorPressSlots = tabIndices.size + 1).also { tabLayout = it }
    }

    fun adjust(host: GlassHostLayout, selected: Int, density: Float, recentVisible: Boolean) {
        activeHost = java.lang.ref.WeakReference(host)
        if (!host.config.enabled) {
            HomeQuickPanel.dismissImmediate()
            if (managedRoot.get() != null) {
                dispose()
                host.refreshAnimatedBarGeometry()
            }
            return
        }
        if (managedRoot.get() !== host.rootView) {
            restoreAllWeChatFoldBarTranslations()
            weChatFoldBarTarget = null
            weChatFoldBarTouchProxy?.hideWithHost()
            lastWeChatFoldBarProbe = 0L
            weChatFoldInteractionHoldUntil = 0L
            managedRoot.get()?.let(WeChatFoldPresentation::release)
            managedRoot = java.lang.ref.WeakReference(host.rootView)
            WeChatFoldPresentation.manage(host.rootView)
        }

        if (!host.isShown || host.width <= 0 || host.height <= 0 || !host.hasWindowFocus()) {
            restoreAllWeChatFoldBarTranslations()
            weChatFoldBarTouchProxy?.hideWithHost()
            return
        }
        if (!host.barVisibilityTarget) {
            HomeQuickPanel.dismissForRoot(host.rootView, true)
            syncHost(host)
            return
        }
        if (!host.getGlobalVisibleRect(visibleBounds)) {
            weChatFoldBarTouchProxy?.hideWithHost()
            return
        }
        val useDetachedButton = Prefs.homeQuickPanelEnabled() &&
            host.width > host.height * 2 + DETACHED_GAP_DP * density
        val showDetachedButton = useDetachedButton
        if (showDetachedButton != detachedTarget) {
            if (host.isShown && !recentVisible && host.isSelectionMotionRunning()) {
                host.postInvalidateOnAnimation()
            } else {
                animateWidth(host, showDetachedButton)
            }
        }
        if (recentVisible) {
            HomeQuickPanel.dismissForRoot(host.rootView, true)
            restoreAllWeChatFoldBarTranslations()
            hideWeChatFoldTouchProxy()
            return
        }

        if (detachedTarget) {
            val root = host.rootView as? ViewGroup ?: return
            restoreAllWeChatFoldBarTranslations()
            weChatFoldBarTarget = null
            val proxy = obtainProxy(host) ?: return
            val scene = WeChatFoldPresentation.nativeFeed(root) ?: findConversationFeed(root)
            proxy.setPlanB(true)
            proxy.configure(host, null, scene)
            proxy.clickTarget = null
            proxy.beforeClick = null
            positionButton(host, proxy)
            proxy.onPanelToggle = {
                HomeQuickPanel.toggle(proxy, root, host.config)
            }
            WeChatFoldPresentation.nativeAction(root)?.state()
            val longPressFold: (() -> Unit)? = when (Prefs.homeQuickPanelLongPressAction()) {
                HomeQuickPanelLongPressAction.OPEN_FOLDED -> {
                    { toggleFoldedChats(root) }
                }
                HomeQuickPanelLongPressAction.TOGGLE_PINNED -> {
                    { togglePinnedChats(root) }
                }
                HomeQuickPanelLongPressAction.NONE -> null
            }
            proxy.onLongClick = longPressFold
            proxy.showAnimated()
            proxy.isEnabled = true
            return
        }

        if (!Prefs.homeQuickPanelEnabled()) {
            HomeQuickPanel.dismissForRoot(host.rootView, true)
        }

        val now = SystemClock.uptimeMillis()

        if (selected != 0 || detachedProgress > 0f || useDetachedButton) {

            restoreAllWeChatFoldBarTranslations()

            weChatFoldBarTarget = null

            hideWeChatFoldTouchProxy()

            return

        }

        if (now < weChatFoldInteractionHoldUntil) {





            restoreAllWeChatFoldBarTranslations()

            weChatFoldBarTarget = null

            hideWeChatFoldTouchProxy()

            return

        }



        val root = host.rootView as? ViewGroup ?: return



        val doSearch = now - lastWeChatFoldBarProbe >= FOLD_BAR_PROBE_INTERVAL_MS

        if (doSearch) lastWeChatFoldBarProbe = now



        val cachedTarget = weChatFoldBarTarget as? ViewGroup

        var target = cachedTarget

            ?.takeIf { it.rootView === root && it.isAttachedToWindow && nativeVisible(it) && WeChatFoldPresentation.isFloating(it) }

        if (cachedTarget != null && target == null) {





            logWeChatFoldDiag("target LOST(detach/invisible) last=${cachedTarget.javaClass.name}")

            restoreWeChatFoldBarTranslation(cachedTarget)

            weChatFoldBarTarget = null

            hideWeChatFoldTouchProxy()

        }

        if (target != null &&

            !isFoldBanner(target, density)

        ) {

            logWeChatFoldDiag("target LOST(no edge controls) last=${target.javaClass.name}")

            restoreWeChatFoldBarTranslation(target)

            weChatFoldBarTarget = null

            hideWeChatFoldTouchProxy()

            target = null

        }

        if (target == null && doSearch) {

            target = WeChatFoldPresentation.nativeBanner(root)?.takeIf { nativeVisible(it) }

            if (target != null) {

                val previous = weChatFoldBarTarget

                if (previous != null && previous !== target) {

                    restoreWeChatFoldBarTranslation(previous)

                }

                weChatFoldBarTarget = target

                weChatFoldBarBaseTranslations.getOrPut(target) { target.translationY }

                XposedBridge.log(

                    "[OfflineGlass][WeChatFoldBar] target FOUND=${target.javaClass.name} " +

                        "id=${viewResourceEntryName(target)} size=${target.width}x${target.height} " +

                        "translationY=${target.translationY}",

                )

            }

        }



        val bar = target ?: run { hideWeChatFoldTouchProxy(); return }

        if (bar.width <= 0 || bar.height <= 0) return




        updateWeChatFoldTouchProxy(root, bar, host)

    }

    private fun animateWidth(host: GlassHostLayout, show: Boolean) {
        detachedTarget = show
        widthAnimation?.cancel()
        widthAnimation = ValueAnimator.ofFloat(detachedProgress, if (show) 1f else 0f).apply {
            duration = WeChatFoldTouchProxy.DETACHED_DURATION_MS
            interpolator = WeChatFoldTouchProxy.detachedInterpolator
            addUpdateListener {
                detachedProgress = it.animatedValue as Float
                host.refreshAnimatedBarGeometry()
            }
            start()
        }
    }

    private fun restoreWeChatFoldBarTranslation(view: View?) {

        if (view == null) return

        val base = weChatFoldBarBaseTranslations.remove(view) ?: 0f

        if (abs(view.translationY - base) > 0.5f) view.translationY = base

    }

    private fun logWeChatFoldDiag(message: String) {

        val now = SystemClock.uptimeMillis()

        if (message == lastWeChatFoldDiagMessage &&

            now - lastWeChatFoldDiagTime < 4000L

        ) return

        lastWeChatFoldDiagMessage = message

        lastWeChatFoldDiagTime = now

        XposedBridge.log("[OfflineGlass][WeChatFoldDiag] $message")

    }

    fun restoreAllWeChatFoldBarTranslations() {

        if (weChatFoldBarBaseTranslations.isEmpty()) return
        val tracked = weChatFoldBarBaseTranslations.entries

            .map { (view, base) -> view to base }

        weChatFoldBarBaseTranslations.clear()

        tracked.forEach { (view, base) ->

            if (abs(view.translationY - base) > 0.5f) view.translationY = base

        }

    }

    fun hideWeChatFoldTouchProxy() {
        weChatFoldBarTouchProxy?.hideAnimated()

    }












    private fun updateWeChatFoldTouchProxy(root: ViewGroup, bar: ViewGroup, host: View) {
        val glass = host as? com.stay.liquidglass.hook.GlassHostLayout ?: return

        val proxy = obtainProxy(glass) ?: return
        proxy.onPanelToggle = null
        proxy.onLongClick = null
        proxy.clickTarget = WeChatFoldTouchProxy.findClickTarget(bar)
        if (proxy.clickTarget == null) { hideWeChatFoldTouchProxy(); return }
        proxy.configure(glass, bar, WeChatFoldPresentation.nativeFeed(root))
        proxy.setPlanB(false)

        if (proxy.beforeClick == null) proxy.beforeClick = {






            weChatFoldInteractionHoldUntil = SystemClock.uptimeMillis() +

                FOLD_INTERACTION_SETTLE_MS

            restoreAllWeChatFoldBarTranslations()

            weChatFoldBarTarget = null

            hideWeChatFoldTouchProxy()

        }

        positionButton(glass, proxy)

        proxy.showAnimated()

    }

    private fun obtainProxy(host: GlassHostLayout): WeChatFoldTouchProxy? {
        val parent = host.parent as? ViewGroup ?: return null
        val proxy = weChatFoldBarTouchProxy ?: WeChatFoldTouchProxy(host.context).also {
            weChatFoldBarTouchProxy = it
        }
        if (proxy.parent !== parent || parent.indexOfChild(proxy) < parent.indexOfChild(host)) {
            (proxy.parent as? ViewGroup)?.removeView(proxy)
            parent.addView(proxy, parent.indexOfChild(host) + 1, ViewGroup.LayoutParams(1, 1))
        }
        return proxy
    }

    fun syncHost(host: GlassHostLayout) {
        val proxy = weChatFoldBarTouchProxy ?: return
        if (proxy.visibility != View.VISIBLE) return
        if (!host.isShown || proxy.parent !== host.parent || !host.barVisibilityTarget && host.alpha <= 0f) {
            proxy.hideWithHost()
            return
        }
        if (!host.barVisibilityTarget || host.alpha <= 0f) proxy.stopInteraction()
        positionButton(host, proxy)
    }

    private fun togglePinnedChats(root: View) {
        val action = WeChatFoldPresentation.nativeAction(root)
        if (action != null && action.toggle()) return
        XposedBridge.log("[OfflineGlass][WeChatFoldBar] toggle pinned chats unavailable")
        toast(root.context, "收合置顶聊天失败")
    }

    private fun toggleFoldedChats(root: View) {
        val feed = WeChatFoldPresentation.nativeFeed(root) ?: findConversationFeed(root)
        if (feed == null) {
            XposedBridge.log("[OfflineGlass][WeChatFoldBar] open folded chats: feed not found")
            toast(feed?.context, "折叠聊天不可用")
            return
        }
        val context = feed.context
        val opened = runCatching {
            val intent = Intent()
                .setClassName(context.packageName, "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI")
                .putExtra("Contact_User", "conversationboxservice")
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.onFailure {
            XposedBridge.log("[OfflineGlass][WeChatFoldBar] open folded chats failed: ${it.message}")
        }.getOrDefault(false)
        if (!opened) toast(context, "打开折叠聊天失败")
    }

    private fun toast(context: android.content.Context?, message: String) {
        val appContext = context?.applicationContext ?: return
        runCatching { Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
    }

    private fun findConversationFeed(view: View): View? {
        val name = view.javaClass.name
        if (name == "com.tencent.mm.ui.conversation.ConversationListView" ||
            name == "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView"
        ) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findConversationFeed(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun findFolderHelper(feed: View): Any? {
        var type: Class<*>? = feed.javaClass
        var depth = 0
        while (type != null && type != Any::class.java && depth < 12) {
            for (field in type.declaredFields) {
                if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
                val fieldType = field.type
                if (fieldType.isPrimitive || fieldType.name.startsWith("android.") ||
                    fieldType.name.startsWith("java.")
                ) continue
                val value = runCatching {
                    field.isAccessible = true
                    field.get(feed)
                }.getOrNull() ?: continue
                if (isFolderHelper(value.javaClass)) return value
            }
            type = type.superclass
            depth++
        }
        return null
    }

    private fun isFolderHelper(type: Class<*>): Boolean {
        val methods = runCatching { type.methods }.getOrDefault(emptyArray())
        val hasToggle = methods.any { it.name == "v" && it.parameterTypes.isEmpty() && it.returnType == Void.TYPE }
        val hasCount = methods.any { it.name == "w" && it.parameterTypes.isEmpty() && it.returnType == Int::class.javaPrimitiveType }
        return hasToggle && hasCount
    }

    private fun positionButton(host: com.stay.liquidglass.hook.GlassHostLayout, proxy: WeChatFoldTouchProxy) {
        val d = host.resources.displayMetrics.density
        val b = proxy.planB
        val w = if (b) host.height else host.width
        val h = if (b) host.height else (48f * d).roundToInt()
        val padding = proxy.shadowInset
        val params = proxy.layoutParams
        if (params.width != w + padding * 2 || params.height != h + padding * 2) {
            params.width = w + padding * 2; params.height = h + padding * 2; proxy.layoutParams = params
        }
        if (proxy.transitionAlpha != host.alpha) proxy.transitionAlpha = host.alpha
        val x = host.x + (if (b) host.width - w else 0) - padding - proxy.left
        val y = host.y - (if (b) 0f else h + 8f * d) - padding - proxy.top
        if (proxy.translationX != x || proxy.translationY != y) {
            proxy.translationX = x
            proxy.translationY = y
            proxy.invalidateBackdrop()
        }
    }

    private fun isFoldBanner(group: ViewGroup, density: Float): Boolean {
        val avatarMin = (40f * density).roundToInt()
        var hasFoldText = false
        fun containsAvatar(parent: ViewGroup, depth: Int): Boolean {
            for (index in 0 until parent.childCount) {
                val view = parent.getChildAt(index)
                if (view is ImageView && view.visibility == View.VISIBLE &&
                    view.width >= avatarMin && view.height >= avatarMin) return true
                if (!hasFoldText && view is TextView) {
                    val text = view.text?.toString().orEmpty()
                    hasFoldText = text.contains("折叠") || text.contains("个聊天")
                }
                if (view is ViewGroup && depth < 5 && containsAvatar(view, depth + 1)) return true
            }
            return false
        }
        return !containsAvatar(group, 0) && hasFoldText
    }






























    private fun viewResourceEntryName(view: View): String? = runCatching {
        if (view.id == View.NO_ID) null else view.resources.getResourceEntryName(view.id)
    }.getOrNull()

    private fun isDescendantOf(view: View, ancestor: View?): Boolean {
        if (ancestor == null) return false
        var current = view.parent
        while (current is View) {
            if (current === ancestor) return true
            current = current.parent
        }
        return false
    }

    fun dispose() {
        HomeQuickPanel.dismissImmediate()
        widthAnimation?.cancel()
        widthAnimation = null
        detachedTarget = false
        detachedProgress = 0f
        tabLayout = null
        managedRoot.get()?.let(WeChatFoldPresentation::release)
        managedRoot.clear()
        weChatFoldBarTouchProxy?.let { proxy ->
            proxy.hideWithHost()
            val parent = proxy.parent as? ViewGroup ?: return@let
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (proxy.parent === parent) parent.removeView(proxy)
            }
        }
        weChatFoldBarTouchProxy = null
        restoreAllWeChatFoldBarTranslations()
        weChatFoldBarTarget = null
    }

}

