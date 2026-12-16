package com.stay.group

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.stay.core.Log2

object GroupEditorDialog {

    fun create(context: Context, onSaved: () -> Unit) {
        inputText(context, title = "新建分组", initial = "", hint = "分组名称") { name ->
            if (name.isBlank()) {
                toast(context, "请填写分组名称")
                return@inputText
            }
            val group = ConversationGroup(id = GroupStore.newGroupId(), name = name, type = GroupType.MANUAL)
            pickMembers(context, group, onSaved)
        }
    }

    fun rename(context: Context, group: ConversationGroup, onSaved: () -> Unit) {
        inputText(context, title = "重命名", initial = group.name.ifBlank { builtInName(group) }, hint = "分组名称") { name ->
            val updated = group.copy(name = name)
            save(updated, onSaved)
        }
    }

    fun editMembers(context: Context, group: ConversationGroup, onSaved: () -> Unit) {
        pickMembers(context, group, onSaved)
    }

    fun editRule(context: Context, group: ConversationGroup, onSaved: () -> Unit) {
        val ctx = context
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 20), dp(ctx, 8), dp(ctx, 20), 0)
        }

        val typeField = EditText(ctx).apply {
            hint = "类型：手动 / 未读 / 群聊 / 好友 / 公众号 / SQL"
            setText(typeName(group.type))
        }
        val selectField = EditText(ctx).apply {
            hint = "SQL 取列，默认 r.username"
            setText(group.selectFields)
        }
        val whereField = EditText(ctx).apply {
            hint = "SQL 条件，例如 r.username LIKE '%@chatroom'"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(group.whereClause)
        }
        layout.addView(typeField)
        layout.addView(selectField)
        layout.addView(whereField)

        AlertDialog.Builder(ctx)
            .setTitle("编辑规则")
            .setView(layout)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val type = parseType(typeField.text.toString())
                val updated = group.copy(
                    type = type,
                    selectFields = selectField.text.toString().trim(),
                    whereClause = whereField.text.toString().trim(),

                    members = if (type == GroupType.MANUAL) group.members else emptyList(),
                )
                save(updated, onSaved)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickMembers(context: Context, group: ConversationGroup, onSaved: () -> Unit) {
        val selected = LinkedHashSet(group.members)
        showCategoryPage(context, group, selected, onSaved)
    }

    private fun showCategoryPage(
        context: Context,
        group: ConversationGroup,
        selected: LinkedHashSet<String>,
        onSaved: () -> Unit,
    ) {
        val kinds = GroupResolver.MemberGroup.values()
        val labels = kinds.map { kind ->
            val picked = selected.count { GroupResolver.categoryOf(it) == kind }
            if (picked > 0) "${kind.label}（已选 $picked）" else kind.label
        }.toTypedArray()

        AlertDialog.Builder(context)
            .setTitle("选择会话：${group.name.ifBlank { builtInName(group) }}（共 ${selected.size} 项）")
            .setItems(labels) { _, which ->
                showMembersPage(context, group, selected, kinds[which], onSaved)
            }
            .setPositiveButton("保存") { _, _ ->
                save(group.copy(type = GroupType.MANUAL, members = selected.toList()), onSaved)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showMembersPage(
        context: Context,
        group: ConversationGroup,
        selected: LinkedHashSet<String>,
        kind: GroupResolver.MemberGroup,
        onSaved: () -> Unit,
    ) {
        val rows = GroupResolver.membersOfCategory(kind)
        if (rows.isEmpty()) {
            toast(context, "读不到${kind.label}列表（数据库尚未就绪），请稍后再试")
            showCategoryPage(context, group, selected, onSaved)
            return
        }
        val checked = BooleanArray(rows.size) { rows[it].username in selected }

        AlertDialog.Builder(context)
            .setTitle("${kind.label}（共 ${rows.size}，已选 ${checked.count { it }}）")

            .setMultiChoiceItems(rows.map { it.display }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
                if (isChecked) selected.add(rows[which].username) else selected.remove(rows[which].username)
            }
            .setPositiveButton("完成") { _, _ ->
                showCategoryPage(context, group, selected, onSaved)
            }
            .show()
    }

    private fun inputText(
        context: Context,
        title: String,
        initial: String,
        hint: String,
        onOk: (String) -> Unit,
    ) {
        val field = EditText(context).apply {
            this.hint = hint
            setText(initial)
            setSelection(text.length)
        }
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 8), dp(context, 20), 0)
            addView(field, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(wrapper)
            .setPositiveButton(android.R.string.ok) { _, _ -> onOk(field.text.toString().trim()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun save(group: ConversationGroup, onSaved: () -> Unit) {
        runCatching {
            GroupStore.upsert(group)
            onSaved()
        }.onFailure { Log2.e("保存分组失败", it) }
    }

    private fun builtInName(group: ConversationGroup): String = when (group.builtIn) {
        BuiltInLabel.UNREAD -> "未读"
        BuiltInLabel.GROUPS -> "群聊"
        BuiltInLabel.FRIENDS -> "好友"
        BuiltInLabel.OFFICIALS -> "公众号"
        null -> if (group.isAll) "全部" else group.id
    }

    private fun typeName(type: GroupType): String = when (type) {
        GroupType.MANUAL -> "手动"
        GroupType.PRESET_UNREAD -> "未读"
        GroupType.PRESET_GROUPS -> "群聊"
        GroupType.PRESET_FRIENDS -> "好友"
        GroupType.PRESET_OFFICIALS -> "公众号"
        GroupType.SQL -> "SQL"
    }

    private fun parseType(raw: String): GroupType = when (raw.trim()) {
        "未读" -> GroupType.PRESET_UNREAD
        "群聊" -> GroupType.PRESET_GROUPS
        "好友" -> GroupType.PRESET_FRIENDS
        "公众号" -> GroupType.PRESET_OFFICIALS
        "SQL", "sql" -> GroupType.SQL
        else -> GroupType.MANUAL
    }

    private fun toast(context: Context, text: String) {
        runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    }

    private fun dp(ctx: Context, value: Int): Int = (value * ctx.resources.displayMetrics.density + 0.5f).toInt()
}
