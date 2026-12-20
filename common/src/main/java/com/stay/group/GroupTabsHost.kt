package com.stay.group

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RelativeLayout
import com.stay.core.Log2
import com.stay.core.Prefs
import java.util.Collections
import java.util.WeakHashMap

object GroupTabsHost {

    private val installed = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    private val installedRecycler = Collections.synchronizedMap(WeakHashMap<Any, Boolean>())

    fun installOnList(listView: ListView) {
        if (!Prefs.groupingEnabled()) return
        if (installed.containsKey(listView)) return
        installed[listView] = true

        listView.post {
            runCatching { inject(listView) }.onFailure { Log2.e("注入分组标签栏失败", it) }
        }
    }

    fun installOnRecycler(recycler: View) {
        if (!Prefs.groupingEnabled()) return
        val adapter = recyclerAdapterOf(recycler) ?: return
        synchronized(installedRecycler) {
            if (installedRecycler.containsKey(adapter)) return
            installedRecycler[adapter] = true
        }
        recycler.post {
            runCatching { injectRecyclerOverlay(recycler) }.onFailure {
                installedRecycler.remove(adapter)
                Log2.e("注入分组标签栏失败", it)
            }
        }
    }

    private fun recyclerAdapterOf(recycler: View): Any? = runCatching {
        recycler.javaClass.methods.firstOrNull {
            it.name == "getAdapter" && it.parameterTypes.isEmpty()
        }?.invoke(recycler)
    }.getOrNull()

    private fun injectRecyclerOverlay(recycler: View) {
        val parent = recycler.parent as? ViewGroup ?: return
        if (parent.findViewWithTag<View>(TAG) != null) return
        val addHeader = recycler.javaClass.methods.firstOrNull {
            it.name == "addHeaderView" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == View::class.java
        } ?: runCatching {
            recycler.javaClass.getMethod("addHeaderView", View::class.java)
        }.getOrNull() ?: run {
            Log2.w("RecyclerView 不支持 addHeaderView：${recycler.javaClass.name}")
            return
        }

        val context = recycler.context
        val bar = createBar(context)
        val width = recycler.width.coerceAtLeast(1)
        runCatching {
            bar.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
        }
        val barHeight = bar.measuredHeight.coerceAtLeast(1)

        val spacer = View(context)
        val header = FrameLayout(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(spacer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight))
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight)
        }

        val overlay = FrameLayout(context).apply {
            tag = TAG
            isClickable = true
            visibility = View.INVISIBLE
            addView(
                bar,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        runCatching { addHeader.invoke(recycler, header) }.onFailure {
            Log2.w("RecyclerView addHeaderView 调用失败：${it.message}")
            return
        }
        parent.addView(overlay, overlayParams(parent, barHeight))

        val parentLoc = IntArray(2)
        val headerLoc = IntArray(2)
        val recyclerLoc = IntArray(2)
        var baseHeaderY = Int.MIN_VALUE
        val offsetGetter = runCatching {
            recycler.javaClass.methods.firstOrNull {
                it.name == "getScrollOffset" && it.parameterTypes.isEmpty()
            }?.also { it.isAccessible = true }
        }.getOrNull()
        val offsetField = if (offsetGetter == null) runCatching {
            recycler.javaClass.getDeclaredField("x2").apply { isAccessible = true }
        }.getOrNull() else null
        val listener = ViewTreeObserver.OnPreDrawListener {
            runCatching {
                if (!Prefs.groupingEnabled()) {
                    if (overlay.visibility != View.INVISIBLE) overlay.visibility = View.INVISIBLE
                    if (spacer.layoutParams.height != 0) {
                        spacer.layoutParams = spacer.layoutParams.apply { height = 0 }
                        header.layoutParams = header.layoutParams.apply { height = 0 }
                        header.requestLayout()
                    }
                    return@OnPreDrawListener true
                }
                val targetHeight = if (overlay.height > 0) overlay.height else barHeight
                if (spacer.layoutParams.height != targetHeight) {
                    spacer.layoutParams = spacer.layoutParams.apply { height = targetHeight }
                    header.layoutParams = header.layoutParams.apply { height = targetHeight }
                    header.requestLayout()
                }
                val attached = header.isAttachedToWindow && header.isShown && header.height > 0
                if (!recycler.isShown || !attached) {
                    if (overlay.visibility != View.INVISIBLE) overlay.visibility = View.INVISIBLE
                    return@OnPreDrawListener true
                }
                header.getLocationInWindow(headerLoc)
                recycler.getLocationInWindow(recyclerLoc)
                parent.getLocationInWindow(parentLoc)
                val scrollOffset = when {
                    offsetGetter != null -> (runCatching { offsetGetter.invoke(recycler) }.getOrNull() as? Int) ?: -1
                    offsetField != null -> runCatching { offsetField.getInt(recycler) }.getOrDefault(-1)
                    else -> -1
                }
                if (scrollOffset >= 0) {
                    baseHeaderY = recyclerLoc[1] + scrollOffset
                } else if (baseHeaderY == Int.MIN_VALUE) {
                    baseHeaderY = headerLoc[1]
                }
                if (headerLoc[1] < baseHeaderY - 1) {
                    if (overlay.visibility != View.INVISIBLE) overlay.visibility = View.INVISIBLE
                    return@OnPreDrawListener true
                }
                val w = recycler.width
                if (w > 0 && overlay.layoutParams.width != w) {
                    val lp = overlay.layoutParams
                    lp.width = w
                    overlay.layoutParams = lp
                }
                overlay.x = (recyclerLoc[0] - parentLoc[0] + parent.scrollX).toFloat()
                overlay.y = (headerLoc[1] - parentLoc[1] + parent.scrollY).toFloat()
                if (overlay.visibility != View.VISIBLE) overlay.visibility = View.VISIBLE
            }.onFailure { Log2.d { "分组标签栏布局异常：${it.message}" } }
            true
        }
        overlay.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val observer = recycler.viewTreeObserver
                if (observer.isAlive) observer.addOnPreDrawListener(listener)
            }

            override fun onViewDetachedFromWindow(v: View) {
                val observer = recycler.viewTreeObserver
                if (observer.isAlive) observer.removeOnPreDrawListener(listener)
            }
        })
        if (overlay.isAttachedToWindow) {
            val observer = recycler.viewTreeObserver
            if (observer.isAlive) observer.addOnPreDrawListener(listener)
        }

        ConversationGroupHook.onTabsDirty = { bar.refreshUnread() }
        bar.setSelected(ConversationGroupHook.activeFilter.group.id)
        bar.refreshUnread(force = true)
        Log2.i("分组标签栏已注入（RecyclerView 覆盖层，锚点=${recycler.javaClass.simpleName}）")
    }

    private fun overlayParams(parent: ViewGroup, height: Int): ViewGroup.LayoutParams = when (parent) {
        is FrameLayout -> FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
        is RelativeLayout -> RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            height,
        ).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
            addRule(RelativeLayout.ALIGN_PARENT_START)
        }
        else -> ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
    }

    private fun inject(listView: ListView) {
        if (listView.findViewWithTag<View>(TAG) != null) return
        val bar = createBar(listView.context)
        val header = wrap(bar)

        val added = runCatching {
            listView.addHeaderView(header)
            true
        }.getOrElse {
            Log2.w("列表 addHeaderView 失败（${it.javaClass.simpleName}: ${it.message}），改挂父容器")
            false
        }

        if (added) {
            finish(bar, listView, "header")
        } else if (insertSiblingAbove(listView, bar)) {
            finish(bar, listView, "sibling")
        } else {
            Log2.w("两种注入方式都失败，标签栏不可用（列表=${listView.javaClass.name}）")
        }
    }

    private fun insertSiblingAbove(listView: ListView, bar: View): Boolean {
        val parent = listView.parent as? ViewGroup ?: return false
        val index = parent.indexOfChild(listView).coerceAtLeast(0)
        val barLp: ViewGroup.LayoutParams
        when (parent) {
            is LinearLayout -> {
                barLp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            is RelativeLayout -> {
                barLp = RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
                bar.id = View.generateViewId()
                (listView.layoutParams as? RelativeLayout.LayoutParams)?.let { lp ->
                    lp.removeRule(RelativeLayout.ALIGN_PARENT_TOP)
                    lp.addRule(RelativeLayout.BELOW, bar.id)
                    listView.layoutParams = lp
                }
            }

            else -> {
                barLp = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
                bar.elevation = 8f
            }
        }
        bar.layoutParams = barLp
        return runCatching {
            parent.addView(bar, index)
            true
        }.getOrElse {
            Log2.w("挂到父容器失败：${it.message}")
            false
        }
    }

    private fun createBar(context: android.content.Context): GroupTabsBar =
        GroupTabsBar(
            context = context,
            onSelect = { ConversationGroupHook.select(it) },
            onGroupsChanged = { ConversationGroupHook.onGroupsChanged() },
        ).apply { tag = TAG }

    private fun wrap(bar: GroupTabsBar): FrameLayout = FrameLayout(bar.context).apply {
        addView(
            bar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    private fun finish(bar: GroupTabsBar, anchor: ListView, how: String) {
        GroupVisibilityBinder.bind(bar, anchor)
        ConversationGroupHook.onTabsDirty = { bar.refreshUnread() }
        ConversationGroupHook.installFooterGuard(anchor)
        bar.setSelected(ConversationGroupHook.activeFilter.group.id)
        bar.refreshUnread(force = true)
        Log2.i("分组标签栏已注入（方式=$how，锚点=${anchor.javaClass.name}）")
    }

    private object GroupVisibilityBinder {
        fun bind(bar: View, anchor: View) {
            val apply = {
                val target = if (Prefs.groupingEnabled()) View.VISIBLE else View.GONE
                if (bar.visibility != target) bar.visibility = target
            }
            val listener = ViewTreeObserver.OnPreDrawListener {
                apply()
                true
            }
            anchor.viewTreeObserver.addOnPreDrawListener(listener)
            anchor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    anchor.viewTreeObserver.addOnPreDrawListener(listener)
                }

                override fun onViewDetachedFromWindow(v: View) {
                    if (anchor.viewTreeObserver.isAlive) {
                        anchor.viewTreeObserver.removeOnPreDrawListener(listener)
                    }
                }
            })
            apply()
        }
    }

    private const val TAG = "shanhai_group_tabs"
}
