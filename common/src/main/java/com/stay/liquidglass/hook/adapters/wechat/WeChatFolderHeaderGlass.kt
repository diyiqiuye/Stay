package com.stay.liquidglass.hook.adapters.wechat

import android.app.Activity
import android.graphics.Rect
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.stay.liquidglass.compat.XC_MethodHook
import com.stay.liquidglass.config.GlassConfig
import com.stay.liquidglass.hook.HookConfigReader
import com.stay.liquidglass.hook.adapters.AdapterOwnedOverlay
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal object WeChatFolderHeaderGlass {
    private const val PACKAGE = "com.tencent.mm"
    private const val ACTION_BAR_CONTAINER = "androidx.appcompat.widget.ActionBarContainer"
    private const val ACTION_BAR_OVERLAY_LAYOUT = "androidx.appcompat.widget.ActionBarOverlayLayout"
    private const val TOOLBAR = "androidx.appcompat.widget.Toolbar"
    private const val FOLDER_ACTIVITY = "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI"
    private val headers = WeakHashMap<Activity, FolderHeader>()

    private const val KIND_FRAME_MARGIN = 0
    private const val KIND_FRAME_PAD = 1
    private const val KIND_PARENT_PAD = 2
    private const val KIND_PARENT_MARGIN = 3

    fun install(loader: ClassLoader) {
        val overlay = runCatching {
            WeChatUiHooks.findClass(ACTION_BAR_OVERLAY_LAYOUT, loader)
        }.getOrNull() ?: return
        WeChatUiHooks.hookAllMethods(overlay, "fitSystemWindows", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!isFolderHost(param.thisObject)) return
                (param.args.getOrNull(0) as? Rect)?.takeIf { it.top != 0 }?.let { it.top = 0 }
                correctActionBarMargin(param.thisObject)
            }
        })
        WeChatUiHooks.hookAllMethods(overlay, "onApplyWindowInsets", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (isFolderHost(param.thisObject)) correctActionBarMargin(param.thisObject)
            }
        })
        val baseConversation = runCatching {
            WeChatUiHooks.findClass("com.tencent.mm.ui.conversation.BaseConversationUI", loader)
        }.getOrNull() ?: return
        WeChatUiHooks.hookAllMethods(baseConversation, "closeChatting", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val activity = param.thisObject as? Activity ?: return
                if (activity.javaClass.name != FOLDER_ACTIVITY) return
                headers[activity]?.restoreFrameOffset()
            }
        })
    }

    private fun isFolderHost(host: Any?): Boolean {
        val activity = WeChatChatInsets.activityOf(host as? View ?: return false) ?: return false
        if (activity.javaClass.name != FOLDER_ACTIVITY) return false
        return HookConfigReader.cachedSnapshot(PACKAGE)?.enabled == true
    }

    private fun correctActionBarMargin(host: Any?) {
        val overlay = host as? ViewGroup ?: return
        for (i in 0 until overlay.childCount) {
            val child = overlay.getChildAt(i)
            if (child.javaClass.name != ACTION_BAR_CONTAINER) continue
            val lp = child.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            if (lp.topMargin != 0) {
                lp.topMargin = 0
                child.requestLayout()
            }
        }
    }

    fun bind(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        headers[activity]?.let { it.schedule(); return }
        val header = FolderHeader(activity)
        headers[activity] = header
        header.attach()
    }

    fun release(activity: Activity) {
        headers.remove(activity)?.release()
    }

    private class FrameCarrier(val view: View, val kind: Int, val value: Int)

    private class FolderHeader(private val activity: Activity) : ViewTreeObserver.OnPreDrawListener {
        private var decor: View? = null
        private var observer: ViewTreeObserver? = null
        private var nextProbe = 0L
        private var bound: Chrome? = null
        private var frameCarriers: List<FrameCarrier>? = null

        private fun snapshotFrameOffset(header: FrameLayout) {
            if (frameCarriers != null) return
            val overlay = header.parent as? View ?: return
            val frame = overlay.parent as? View ?: return
            val parent = frame.parent as? View ?: return
            val flp = frame.layoutParams as? ViewGroup.MarginLayoutParams
            val plp = parent.layoutParams as? ViewGroup.MarginLayoutParams
            frameCarriers = buildList {
                flp?.topMargin?.takeIf { it != 0 }?.let { add(FrameCarrier(frame, KIND_FRAME_MARGIN, it)) }
                frame.paddingTop.takeIf { it != 0 }?.let { add(FrameCarrier(frame, KIND_FRAME_PAD, it)) }
                parent.paddingTop.takeIf { it != 0 }?.let { add(FrameCarrier(parent, KIND_PARENT_PAD, it)) }
                plp?.topMargin?.takeIf { it != 0 }?.let { add(FrameCarrier(parent, KIND_PARENT_MARGIN, it)) }
            }
        }

        fun restoreFrameOffset() {
            for (carrier in frameCarriers ?: return) {
                val view = carrier.view
                val current = when (carrier.kind) {
                    KIND_FRAME_PAD, KIND_PARENT_PAD -> view.paddingTop
                    else -> (view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin
                } ?: continue
                if (current == carrier.value) continue
                when (carrier.kind) {
                    KIND_FRAME_PAD, KIND_PARENT_PAD ->
                        view.setPadding(view.paddingLeft, carrier.value, view.paddingRight, view.paddingBottom)
                    else -> (view.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                        it.topMargin = carrier.value
                        view.layoutParams = it
                    }
                }
                view.requestLayout()
            }
        }

        fun attach() {
            val root = activity.window?.peekDecorView() ?: return
            decor = root
            observer = root.viewTreeObserver.also { it.addOnPreDrawListener(this) }
            root.post { schedule() }
        }

        fun schedule() {
            val root = decor ?: return
            if (root.isAttachedToWindow) root.invalidate()
        }

        override fun onPreDraw(): Boolean {
            val root = decor
            if (activity.isFinishing || activity.isDestroyed || root?.isAttachedToWindow != true) {
                release()
                return true
            }
            val config = HookConfigReader.cachedSnapshot(PACKAGE) ?: return true
            if (!config.enabled) {
                bound?.release()
                bound = null
                return true
            }
            val chrome = bound?.takeIf { it.isAttached() } ?: run {
                bound?.release()
                val now = SystemClock.uptimeMillis()
                if (now < nextProbe) return true
                nextProbe = now + 300L
                bindChrome(activity)?.also {
                    bound = it
                    snapshotFrameOffset(it.header)
                } ?: return true
            }
            chrome.update(config)
            return true
        }

        fun release() {
            observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
            observer = null
            bound?.release()
            bound = null
            decor = null
        }
    }

    private class Chrome(
        private val scene: View,
        val header: FrameLayout,
        private val toolbar: ViewGroup,
        private val layout: RelativeLayout,
        private val backBranch: ViewGroup,
        private val back: ViewGroup,
        private val titleLabel: TextView,
    ) {
        private val rect = Rect()
        private val labelBounds = Rect()
        private val backBounds = Rect()
        private val backNative = HorizontalOffset(backBranch)
        private val surfaces = listOf(header, toolbar, layout)
        private val clips = generateSequence(header.parent as? ViewGroup) { it.parent as? ViewGroup }
            .takeWhile { it !== scene.rootView }.take(16).toList().plus(listOf(header, toolbar, layout))
            .distinct().map(::WeChatChatClip)
        private var leftGlass: WeChatConversationGlassPanel? = null
        private var titleGlass: WeChatConversationGlassPanel? = null
        private var backButton: View? = null
        private var nativeOutline: ViewOutlineProvider? = null
        private var nativeElevation = 0f
        private var nativeClip: Boolean? = null

        fun isAttached(): Boolean = header.parent != null && toolbar.parent === header &&
            layout.parent === toolbar && back.isAttachedToWindow && titleLabel.isAttachedToWindow

        fun update(config: GlassConfig) {
            if (!header.isShown || !toolbar.isShown || !layout.isShown || !back.isShown ||
                !titleLabel.isShown || header.width <= 0 || header.height <= 0) {
                hide()
                return
            }
            correctMargin()
            if (!contentBounds(backBranch, backBounds)) return
            val density = header.resources.displayMetrics.density
            val side = WeChatChatConversationHeader.buttonSidePx(density, header.height)
            val near = (12f * density).roundToInt()
            val gap = (8f * density).roundToInt()
            val y = (header.height - side) / 2
            if (leftGlass == null) {
                clips.forEach(WeChatChatClip::open)
                surfaces.forEach(WeChatChatComposerGlass::maskBackground)
                nativeOutline = header.outlineProvider
                nativeElevation = header.elevation
                nativeClip = header.clipChildren
                header.outlineProvider = null
                header.elevation = 0f
                header.clipChildren = false
                leftGlass = addGlass(config, side / density)
                titleGlass = addGlass(config, side / density)
                backButton = addBackButton()
            }
            labelBounds.set(0, 0, titleLabel.width, titleLabel.height)
            header.offsetDescendantRectToMyCoords(titleLabel, labelBounds)
            val leftLimit = near + side + gap
            val rightLimit = header.width - near
            val maxTitleWidth = (rightLimit - leftLimit).coerceAtLeast(side)
            val desiredTitleWidth = (labelBounds.width() + (32f * density).roundToInt()).coerceAtLeast(side)
            val titleWidth = minOf(desiredTitleWidth, maxTitleWidth)
            val titleLeft = (header.width / 2 - titleWidth / 2)
                .coerceIn(leftLimit, (rightLimit - titleWidth).coerceAtLeast(leftLimit))
            leftGlass?.apply {
                visibility = View.VISIBLE
                update(config, near, y, side, side, 50f)
            }
            titleGlass?.apply {
                visibility = if (titleLabel.text.isNullOrBlank()) View.INVISIBLE else View.VISIBLE
                update(config, titleLeft, y, titleWidth, side, 50f)
            }
            backNative.set((near - backBounds.left).toFloat())
            updateBackButton(near, y, side)
        }

        private fun addGlass(config: GlassConfig, heightDp: Float) =
            WeChatConversationGlassPanel(header.context, scene, config, heightDp, 50f, interactive = true).also {
                header.addView(it, 0, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                ))
            }

        private fun addBackButton(): View = (object : View(header.context), AdapterOwnedOverlay {}).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isSoundEffectsEnabled = false
            isFocusable = false
            setOnClickListener {
                if (isAttached() && back.isShown && back.isEnabled && back.isClickable) back.performClick()
            }
            header.addView(this, FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.LEFT))
        }

        private fun updateBackButton(left: Int, top: Int, side: Int) {
            val button = backButton ?: return
            val params = button.layoutParams as FrameLayout.LayoutParams
            if (params.leftMargin != left || params.topMargin != top || params.width != side || params.height != side) {
                params.leftMargin = left
                params.topMargin = top
                params.width = side
                params.height = side
                button.layoutParams = params
            }
            button.visibility = if (back.isEnabled && back.isClickable) View.VISIBLE else View.INVISIBLE
        }

        private fun bounds(view: View): Rect {
            rect.set(0, 0, view.width, view.height)
            header.offsetDescendantRectToMyCoords(view, rect)
            return rect
        }

        private fun contentBounds(group: ViewGroup, out: Rect): Boolean {
            out.setEmpty()
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child.visibility == View.VISIBLE && child.width > 0 && child.height > 0) out.union(bounds(child))
            }
            return !out.isEmpty
        }

        private fun correctMargin() {
            val lp = header.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (lp.topMargin != 0) {
                lp.topMargin = 0
                header.requestLayout()
            }
        }

        private fun hide() {
            leftGlass?.visibility = View.INVISIBLE
            titleGlass?.visibility = View.INVISIBLE
            backButton?.visibility = View.INVISIBLE
        }

        fun release() {
            clips.asReversed().forEach(WeChatChatClip::restore)
            backNative.restore()
            leftGlass?.let(header::removeView)
            titleGlass?.let(header::removeView)
            backButton?.let(header::removeView)
            leftGlass = null
            titleGlass = null
            backButton = null
            surfaces.forEach(WeChatChatComposerGlass::restoreBackground)
            if (header.outlineProvider == null) header.outlineProvider = nativeOutline
            header.elevation = nativeElevation
            nativeClip?.let { header.clipChildren = it }
        }
    }

    private class HorizontalOffset(private val view: View) {
        private var original = view.translationX
        private var applied = original

        fun set(offset: Float) {
            if (view.translationX != applied) original = view.translationX
            applied = offset
            if (view.translationX != applied) view.translationX = applied
        }

        fun restore() {
            if (view.translationX == applied) view.translationX = original
        }
    }

    private fun children(group: ViewGroup) = (0 until group.childCount).map(group::getChildAt)

    private fun descendants(group: ViewGroup): Sequence<View> = sequence {
        val pending = ArrayDeque<View>()
        pending.addAll(children(group))
        repeat(64) {
            val view = pending.removeFirstOrNull() ?: return@sequence
            yield(view)
            if (view is ViewGroup && view.visibility == View.VISIBLE) pending.addAll(children(view))
        }
    }

    private fun isInside(view: View, parent: View): Boolean {
        var current = view
        repeat(12) {
            if (current === parent) return true
            current = current.parent as? View ?: return false
        }
        return false
    }

    private fun isCentered(view: View): Boolean {
        val lp = view.layoutParams as? RelativeLayout.LayoutParams ?: return false
        return lp.getRule(RelativeLayout.CENTER_IN_PARENT) != 0 ||
            lp.getRule(RelativeLayout.CENTER_HORIZONTAL) != 0
    }

    private fun bindChrome(activity: Activity): Chrome? {
        val decor = activity.window?.peekDecorView() as? ViewGroup ?: return null
        if (!decor.isAttachedToWindow || decor.width <= 0 || decor.height <= 0) return null
        val backId = decor.resources.getIdentifier("actionbar_up_indicator", "id", decor.context.packageName)
        if (backId == 0) return null
        val header = descendants(decor).filterIsInstance<FrameLayout>()
            .singleOrNull { it.javaClass.name == ACTION_BAR_CONTAINER } ?: return null
        val toolbar = children(header).filterIsInstance<ViewGroup>()
            .singleOrNull { it.javaClass.name == TOOLBAR } ?: return null
        val layout = children(toolbar).filterIsInstance<RelativeLayout>().singleOrNull() ?: return null
        val branches = children(layout)
        val back = layout.findViewById<ViewGroup>(backId)?.takeIf { it.hasOnClickListeners() } ?: return null
        val backBranch = branches.singleOrNull { isInside(back, it) } as? ViewGroup ?: return null
        val title = branches.filterIsInstance<ViewGroup>().singleOrNull {
            it !== backBranch && isCentered(it) && descendants(it).any { child -> child is TextView }
        } ?: return null
        val labels = descendants(title).filterIsInstance<TextView>()
            .filter { it.isShown && !it.text.isNullOrBlank() }.toList()
        val titleSize = labels.maxOfOrNull(TextView::getTextSize) ?: return null
        val titleLabel = labels.singleOrNull { it.textSize == titleSize } ?: return null
        val scene = activity.findViewById<View>(android.R.id.content) ?: decor
        return Chrome(scene, header, toolbar, layout, backBranch, back, titleLabel)
    }
}
