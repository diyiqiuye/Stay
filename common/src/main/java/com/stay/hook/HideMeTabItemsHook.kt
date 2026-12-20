package com.stay.hook

import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import java.util.Collections
import java.util.WeakHashMap

object HideMeTabItemsHook {

    private data class RowState(
        val container: View,
        val originalVisibility: Int,
        val originalMinHeight: Int,
        val originalPadding: IntArray,
        val originalHeight: Int,
        val originalMargins: IntArray?,
        val previous: View?,
        val previousVisibility: Int,
        val previousHeight: Int,
        val previousMargins: IntArray?,
    )

    private data class RootState(
        val signature: String,
        val rows: MutableList<RowState>,
    )

    private val states = Collections.synchronizedMap(WeakHashMap<ViewGroup, RootState>())
    private val installedRoots = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        val prefCls = runCatching {
            Class.forName("com.tencent.mm.pluginsdk.ui.preference.AccountInfoPreference", false, loader)
        }.getOrNull()
        if (prefCls == null) {
            Log2.w("「我」页面精简：未找到 AccountInfoPreference")
            return
        }
        val bind = prefCls.declaredMethods.firstOrNull {
            it.name == "u" && it.parameterTypes.size == 1 && it.parameterTypes[0] == View::class.java
        } ?: prefCls.declaredMethods.firstOrNull {
            it.parameterTypes.size == 1 && it.parameterTypes[0] == View::class.java
        }
        if (bind == null) {
            Log2.w("「我」页面精简：未找到绑定方法")
            return
        }
        runCatching {
            bind.isAccessible = true
            Hooks.hookMethod(bind, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    val rootView = param.args.getOrNull(0) as? View ?: return
                    runCatching { onProfileBind(rootView) }
                        .onFailure { Log2.w("「我」页面精简异常：${it.message}", it) }
                }
            })
            Log2.i("「我」页面精简 hook 已安装")
        }.onFailure { Log2.w("「我」页面精简 hook 安装失败：${it.message}") }
    }

    private fun onProfileBind(rootView: View) {
        val page = pageRootOf(rootView)
        if (page != null) {
            attach(page)
            return
        }
        rootView.post {
            runCatching {
                pageRootOf(rootView)?.let { attach(it) }
            }.onFailure { Log2.w("「我」页面精简 post 异常：${it.message}", it) }
        }
        if (rootView.parent == null) {
            rootView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    rootView.removeOnAttachStateChangeListener(this)
                    runCatching {
                        pageRootOf(rootView)?.let { attach(it) }
                    }.onFailure { Log2.w("「我」页面精简 attach 异常：${it.message}", it) }
                }

                override fun onViewDetachedFromWindow(v: View) {
                }
            })
        }
    }

    private fun pageRootOf(view: View): ViewGroup? {
        var current: View? = view
        while (current != null) {
            val parent = current.parent
            if (parent is ListView || (parent is ViewGroup && isRecyclerView(parent))) {
                return parent
            }
            current = parent as? View
        }
        return null
    }

    private fun attach(root: ViewGroup) {
        if (!installedRoots.containsKey(root)) {
            installedRoots[root] = true
            root.viewTreeObserver.addOnGlobalLayoutListener {
                runCatching { apply(root) }
                    .onFailure { Log2.w("「我」页面精简布局异常：${it.message}", it) }
            }
        }
        root.post {
            runCatching { apply(root) }
                .onFailure { Log2.w("「我」页面精简应用异常：${it.message}", it) }
        }
    }

    private fun selectedTargets(): Set<String> {
        val targets = linkedSetOf<String>()
        if (Prefs.hideMeMoments()) targets += "朋友圈"
        if (Prefs.hideMeFinder()) {
            targets += "视频号"
            targets += "视频号和公众号"
            targets += "作品"
        }
        if (Prefs.hideMeCards()) {
            targets += "卡包"
            targets += "小店与卡包"
        }
        if (Prefs.hideMeEmoji()) targets += "表情"
        return targets
    }

    private fun apply(root: ViewGroup) {
        val targets = selectedTargets()
        val signature = targets.joinToString("|")
        val previous = states[root]
        if (targets.isEmpty()) {
            if (previous != null) {
                restore(previous)
                states.remove(root)
            }
            return
        }
        if (previous != null && previous.signature != signature) {
            restore(previous)
            states.remove(root)
        }
        val state = states[root] ?: RootState(signature, ArrayList()).also { states[root] = it }
        findTextViews(root).forEach { view ->
            val text = view.text?.toString()?.trim().orEmpty()
            if (text in targets) hideContainerFor(view, state.rows)
        }
    }

    private fun findTextViews(root: View): List<TextView> {
        val out = ArrayList<TextView>()
        fun walk(view: View) {
            if (view is TextView) out.add(view)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    private fun hideContainerFor(labelView: View, rows: MutableList<RowState>) {
        val container = findRowContainer(labelView) ?: return
        if (container.visibility == View.GONE && container.layoutParams?.height == 1) return
        val previous = previousDivider(container)
        val params = container.layoutParams
        val margins = (params as? ViewGroup.MarginLayoutParams)?.let {
            intArrayOf(it.leftMargin, it.topMargin, it.rightMargin, it.bottomMargin)
        }
        val previousParams = previous?.layoutParams
        val previousMargins = (previousParams as? ViewGroup.MarginLayoutParams)?.let {
            intArrayOf(it.leftMargin, it.topMargin, it.rightMargin, it.bottomMargin)
        }
        rows.add(
            RowState(
                container = container,
                originalVisibility = container.visibility,
                originalMinHeight = container.minimumHeight,
                originalPadding = intArrayOf(
                    container.paddingLeft,
                    container.paddingTop,
                    container.paddingRight,
                    container.paddingBottom,
                ),
                originalHeight = params?.height ?: -1,
                originalMargins = margins,
                previous = previous,
                previousVisibility = previous?.visibility ?: View.VISIBLE,
                previousHeight = previousParams?.height ?: -1,
                previousMargins = previousMargins,
            ),
        )
        container.visibility = View.GONE
        container.minimumHeight = 0
        container.setPadding(0, 0, 0, 0)
        params?.let {
            it.height = 1
            if (it is ViewGroup.MarginLayoutParams) it.setMargins(0, 0, 0, 0)
            container.layoutParams = it
        }
        if (previous != null) {
            previous.visibility = View.GONE
            previous.layoutParams?.let {
                it.height = 1
                previous.layoutParams = it
            }
        }
        (container.parent as? View)?.requestLayout()
    }

    private fun findRowContainer(view: View): View? {
        var current = view
        while (true) {
            val parent = current.parent
            if (parent !is ViewGroup) return null
            if (parent is ListView || isRecyclerView(parent)) return current
            current = parent
        }
    }

    private fun isRecyclerView(view: View): Boolean {
        var c: Class<*>? = view.javaClass
        while (c != null && c != View::class.java && c != Any::class.java) {
            if (c.name == "androidx.recyclerview.widget.RecyclerView") return true
            c = c.superclass
        }
        return false
    }

    private fun previousDivider(container: View): View? {
        val parent = container.parent as? ViewGroup ?: return null
        val index = parent.indexOfChild(container)
        if (index <= 0) return null
        val previous = parent.getChildAt(index - 1)
        if (previous is TextView) return null
        val density = previous.resources.displayMetrics.density
        val measuredHeight = previous.height.takeIf { it > 0 } ?: return null
        if (measuredHeight >= 30f * density) return null
        return previous
    }

    private fun restore(state: RootState) {
        for (row in state.rows) {
            row.container.visibility = row.originalVisibility
            row.container.minimumHeight = row.originalMinHeight
            row.container.setPadding(
                row.originalPadding[0],
                row.originalPadding[1],
                row.originalPadding[2],
                row.originalPadding[3],
            )
            row.container.layoutParams?.let { params ->
                if (row.originalHeight >= 0) params.height = row.originalHeight
                if (params is ViewGroup.MarginLayoutParams && row.originalMargins != null) {
                    params.setMargins(
                        row.originalMargins[0],
                        row.originalMargins[1],
                        row.originalMargins[2],
                        row.originalMargins[3],
                    )
                }
                row.container.layoutParams = params
            }
            row.previous?.let { previous ->
                previous.visibility = row.previousVisibility
                previous.layoutParams?.let { params ->
                    if (row.previousHeight >= 0) params.height = row.previousHeight
                    if (params is ViewGroup.MarginLayoutParams && row.previousMargins != null) {
                        params.setMargins(
                            row.previousMargins[0],
                            row.previousMargins[1],
                            row.previousMargins[2],
                            row.previousMargins[3],
                        )
                    }
                    previous.layoutParams = params
                }
            }
        }
        state.rows.firstOrNull()?.container?.parent?.let { (it as? View)?.requestLayout() }
    }
}
