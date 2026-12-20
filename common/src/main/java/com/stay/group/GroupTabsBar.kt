package com.stay.group

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.stay.core.Log2
import com.stay.core.Prefs

@SuppressLint("ViewConstructor")
class GroupTabsBar(
    context: Context,
    private val onSelect: (String) -> Unit,
    private val onGroupsChanged: () -> Unit,
) : HorizontalScrollView(context) {

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private var selectedId: String = ALL_TAB_ID
    private var unread: Map<String, GroupResolver.Unread> = emptyMap()
    private var lastUnreadAt = 0L

    init {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(dp(10), dp(6), dp(10), dp(6))
        addView(
            row,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        rebuild()
    }

    fun setSelected(groupId: String) {
        selectedId = groupId
        rebuild()
    }

    fun refreshUnread(force: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastUnreadAt < 1000) return
        lastUnreadAt = now
        val next = runCatching {
            val groups = GroupStore.groups()
            val table = GroupResolver.unreadByUsername()
            GroupResolver.unreadFor(groups, table, Prefs.includeOfficialUnread())
        }.onFailure { Log2.d { "未读统计失败：${it.message}" } }.getOrNull() ?: return

        if (next == unread) return
        unread = next
        rebuild()
    }

    fun rebuild() {
        runCatching { rebuildInternal() }.onFailure { Log2.e("标签栏构建失败", it) }
    }

    private fun rebuildInternal() {
        row.removeAllViews()
        val groups = GroupStore.groups()
        for (group in groups) {
            row.addView(buildTab(group))
        }
        row.addView(buildAddTab())
    }

    private fun buildTab(group: ConversationGroup): View {
        val label = TextView(context).apply {
            text = displayName(group)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(7), dp(16), dp(7))
        }

        val count = unread[group.id]?.normal ?: 0L
        val hasMuted = unread[group.id]?.muted == true
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            tag = group.id
            setOnClickListener { select(group.id) }
            setOnLongClickListener { showTabMenu(group); true }
        }
        container.addView(label)
        if (Prefs.showGroupUnread()) {

            when {
                count > 0L -> container.addView(buildBadge(count))
                hasMuted -> container.addView(buildDot())
            }
        }
        applyTabStyle(container, group.id == selectedId)

        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.marginEnd = dp(4)
        container.layoutParams = lp
        return container
    }

    private fun applyTabStyle(container: View, selected: Boolean) {
        val label = ((container as? ViewGroup)?.getChildAt(0) as? TextView) ?: return
        val dark = isDark(context)
        label.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        label.setTextColor(
            if (selected) (if (dark) 0xFF0A0A0A.toInt() else 0xFFFFFFFF.toInt())
            else (if (dark) 0xFFB0B0B0.toInt() else 0xFF666666.toInt())
        )
        label.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(
                if (selected) (if (dark) 0xFFE0E0E0.toInt() else 0xFF1A1A1A.toInt())
                else Color.TRANSPARENT
            )
        }
    }

    private fun updateSelection() {
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i)
            val id = child.tag as? String ?: continue
            applyTabStyle(child, id == selectedId)
        }
    }

    private fun buildBadge(count: Long): View {
        val text = if (count > 99) "99+" else count.toString()
        return TextView(context).apply {
            this.text = text
            textSize = 10f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minWidth = dp(16)
            setPadding(dp(4), dp(1), dp(4), dp(1))
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(0xFFFA5151.toInt())
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.marginStart = dp(4)
            layoutParams = lp
        }
    }

    private fun buildDot(): View = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFFA5151.toInt())
        }
        val lp = LinearLayout.LayoutParams(dp(8), dp(8))
        lp.marginStart = dp(5)
        layoutParams = lp
    }

    private fun buildAddTab(): View = TextView(context).apply {
        text = "＋"
        textSize = 17f
        setTextColor(if (isDark(context)) 0xFFB0B0B0.toInt() else 0xFF666666.toInt())
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(6), dp(14), dp(6))
        isClickable = true
        setOnClickListener { GroupEditorDialog.create(context) { afterChange() } }
    }

    private fun select(groupId: String) {
        selectedId = groupId
        updateSelection()
        runCatching { onSelect(groupId) }.onFailure { Log2.e("切换分组失败", it) }
    }

    private fun showTabMenu(group: ConversationGroup) {
        val items = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        items += "重命名"
        actions += { GroupEditorDialog.rename(context, group) { afterChange() } }

        if (!group.isAll && group.type == GroupType.MANUAL) {
            items += "编辑成员"
            actions += { GroupEditorDialog.editMembers(context, group) { afterChange() } }
        }
        if (!group.isAll) {
            items += "编辑规则"
            actions += { GroupEditorDialog.editRule(context, group) { afterChange() } }
        }

        items += "左移"
        actions += { move(group, -1) }

        items += "右移"
        actions += { move(group, +1) }

        if (!group.isAll) {
            items += "删除"
            actions += { confirmDelete(group) }
        }

        AlertDialog.Builder(context)
            .setTitle(displayName(group))
            .setItems(items.toTypedArray()) { _, which -> runCatching { actions[which]() } }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun move(group: ConversationGroup, delta: Int) {
        val ids = GroupStore.groups().map { it.id }.toMutableList()
        val from = ids.indexOf(group.id)
        val to = from + delta
        if (from < 0 || to < 0 || to >= ids.size) return
        ids[from] = ids[to].also { ids[to] = ids[from] }
        GroupStore.reorder(ids)
        afterChange()
    }

    private fun confirmDelete(group: ConversationGroup) {
        AlertDialog.Builder(context)
            .setTitle("删除分组")
            .setMessage("确定删除「${displayName(group)}」？")
            .setPositiveButton("删除") { _, _ ->
                runCatching {
                    GroupStore.delete(group.id)
                    if (selectedId == group.id) {
                        selectedId = ALL_TAB_ID
                        onSelect(ALL_TAB_ID)
                    }
                }.onFailure { Log2.e("删除分组失败", it) }
                afterChange()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun afterChange() {
        unread = emptyMap()
        rebuild()
        refreshUnread(force = true)
        runCatching { onGroupsChanged() }.onFailure { Log2.d { "分组变更回调失败：${it.message}" } }
    }

    private fun displayName(group: ConversationGroup): String {
        if (group.name.isNotBlank()) return group.name
        if (group.isAll) return Prefs.allTabLabel()
        return when (group.builtIn) {
            BuiltInLabel.UNREAD -> "未读"
            BuiltInLabel.GROUPS -> "群聊"
            BuiltInLabel.FRIENDS -> "好友"
            BuiltInLabel.OFFICIALS -> "公众号"
            null -> group.id
        }
    }

    private fun isDark(ctx: Context): Boolean {
        val mode = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
