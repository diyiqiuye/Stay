package com.stay.liquidglass.hook.adapters.wechat

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.stay.liquidglass.compat.XC_MethodHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object WeChatTaskbarTitleGuard {
    private val bindings = WeakHashMap<ViewGroup, WeakReference<ViewGroup>>()
    private val copies = WeakHashMap<View, WeChatTaskbarTitleContract.PaintState>()
    private val observers = WeakHashMap<ViewGroup, Boolean>()
    private val savedAlpha = WeakHashMap<View, Float>()

    private fun update(root: ViewGroup) {
        val wrapper = bindings[root]?.get() ?: return
        val state = copies[wrapper] ?: return
        val expanded = WeChatRecentDrawerDetector.isExpanded(root, root.rootView, .25f)
        val changed = state.update(WeChatChatToolbarGradient.nativeMainHeaderVisible(root.rootView), expanded)
        applySuppression(wrapper, state.isSuppressed)
        if (!changed) return
        var view: View? = wrapper
        while (view != null) {
            view.invalidate()
            if (view === root) break
            view = view.parent as? View
        }
    }

    private fun applySuppression(wrapper: View, suppressed: Boolean) {
        if (suppressed) {
            if (!savedAlpha.containsKey(wrapper)) savedAlpha[wrapper] = wrapper.alpha
            if (wrapper.alpha != 0f) wrapper.alpha = 0f
        } else {
            savedAlpha.remove(wrapper)?.let { alpha -> if (wrapper.alpha != alpha) wrapper.alpha = alpha }
        }
    }

    private fun observe(root: ViewGroup) {
        if (observers.put(root, true) != null) return
        val listener = object : android.view.ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
            var observer: android.view.ViewTreeObserver? = null
            fun bind() {
                val next = root.viewTreeObserver
                if (observer === next) return
                observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
                observer = next
                next.addOnPreDrawListener(this)
            }
            override fun onPreDraw(): Boolean { update(root); return true }
            override fun onViewAttachedToWindow(view: View) = bind()
            override fun onViewDetachedFromWindow(view: View) {
                observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
                observer = null
            }
        }
        root.addOnAttachStateChangeListener(listener)
        listener.bind()
    }

    fun install(loader: ClassLoader) {
        val type = WeChatUiHooks.findClass("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer", loader)
        var owner: Class<*>? = type
        while (owner != null && owner.declaredMethods.none {
            it.name == "onLayout" && it.parameterTypes.contentEquals(arrayOf(
                Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType))
        }) owner = owner.superclass
        WeChatUiHooks.hookAllMethods(owner ?: error("Missing taskbar layout contract"), "onLayout", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val root = param.thisObject as? ViewGroup ?: return
                if (!type.isInstance(root)) return
                bindings[root]?.get()?.let { bound ->
                    var ancestor: View? = bound
                    while (ancestor != null && ancestor !== root) ancestor = ancestor.parent as? View
                    if (ancestor === root) { update(root); return }
                    copies.remove(bound)
                    savedAlpha.remove(bound)?.let { alpha -> if (bound.alpha != alpha) bound.alpha = alpha }
                    bound.invalidate()
                }
                val plusId = root.resources.getIdentifier("plus_icon", "id", "com.tencent.mm")
                val backId = root.resources.getIdentifier("actionbar_up_indicator_btn", "id", "com.tencent.mm")
                if (plusId == 0 || backId == 0) return
                val pending = ArrayDeque<Pair<View, Int>>()
                pending += root to 0
                val titles = ArrayList<View>()
                val plus = ArrayList<View>()
                val back = ArrayList<View>()
                var visited = 0
                while (pending.isNotEmpty() && visited++ < 256) {
                    val (view, depth) = pending.removeFirst()
                    if (view is TextView && view.id == android.R.id.text1) titles += view
                    if (view.id == plusId) plus += view
                    if (view.id == backId) back += view
                    if (view is android.widget.AbsListView || view.javaClass.name.contains("RecyclerView")) continue
                    if (view is ViewGroup && depth < 12) for (i in 0 until view.childCount) pending += view.getChildAt(i) to depth + 1
                }
                val maximum = (root.rootWindowInsets?.systemWindowInsetTop ?: 0) + 112f * root.resources.displayMetrics.density
                val bar = WeChatTaskbarTitleContract.select<View>(root, titles, plus, back,
                    object : WeChatTaskbarTitleContract.Tree<View> {
                        override fun parent(node: View): View? = node.parent as? View
                        override fun width(node: View): Int = node.width
                        override fun height(node: View): Int = node.height
                    }, root.width * .7f, maximum) as? ViewGroup ?: return
                val wrapper = bar.parent as? ViewGroup ?: return
                val surfaces = (0 until wrapper.childCount).map(wrapper::getChildAt).filter {
                    it.javaClass.name == "com.tencent.mm.plugin.taskbar.ui.TaskBarBottomView"
                }
                if (surfaces.size != 1 || wrapper.height <= 0 || wrapper.height > maximum ||
                    wrapper.width < root.width * .7f) return
                bindings[root] = WeakReference(wrapper)
                copies[wrapper] = WeChatTaskbarTitleContract.PaintState()
                observe(root)
                update(root)
            }
        })
    }
}
