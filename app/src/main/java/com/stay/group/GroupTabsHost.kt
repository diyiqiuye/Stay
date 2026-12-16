package com.stay.group

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RelativeLayout
import com.stay.core.Log2
import java.util.Collections
import java.util.WeakHashMap

object GroupTabsHost {

    private val installed = Collections.synchronizedMap(WeakHashMap<View, Boolean>())

    fun installOnList(listView: ListView) {
        if (installed.containsKey(listView)) return
        installed[listView] = true

        listView.post {
            runCatching { inject(listView) }.onFailure { Log2.e("注入分组标签栏失败", it) }
        }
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
        ConversationGroupHook.onTabsDirty = { bar.refreshUnread() }
        ConversationGroupHook.installFooterGuard(anchor)
        bar.setSelected(ConversationGroupHook.activeFilter.group.id)
        bar.refreshUnread(force = true)
        Log2.i("分组标签栏已注入（方式=$how，锚点=${anchor.javaClass.name}）")
    }

    private const val TAG = "shanhai_group_tabs"
}
