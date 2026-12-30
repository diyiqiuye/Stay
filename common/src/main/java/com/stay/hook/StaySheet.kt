package com.stay.hook

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import java.util.LinkedHashSet
import kotlin.math.max
import kotlin.math.min

 



internal object StaySheet {

    data class Palette(
        val dark: Boolean,
        val surface: Int,
        val surfaceAlt: Int,
        val onSurface: Int,
        val secondary: Int,
        val accent: Int,
        val onAccent: Int,
        val border: Int,
        val scrollbar: Int,
    )

    data class ChoiceItem(
        val symbol: String,
        val label: String,
    )

    data class ContactRow(
        val username: String,
        val display: String,
    )

    class LoadingHandle internal constructor(private val dialog: Dialog?) {
        fun close() {
            runCatching { dialog?.takeIf { it.isShowing }?.dismiss() }
        }
    }

    fun dp(ctx: Context, value: Float): Int =
        (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun palette(ctx: Context): Palette {
        val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val tv = TypedValue()
        val accent = runCatching {
            if (ctx.theme.resolveAttribute(android.R.attr.colorAccent, tv, true)) tv.data else 0
        }.getOrDefault(0).let { if (Color.alpha(it) == 0) 0xFF07C160.toInt() else it }
        return if (dark) {
            Palette(
                dark = true,
                surface = 0xFF1E2024.toInt(),
                surfaceAlt = 0xFF2A2D33.toInt(),
                onSurface = 0xFFF4F5F7.toInt(),
                secondary = 0xFF9AA0A8.toInt(),
                accent = accent,
                onAccent = 0xFFFFFFFF.toInt(),
                border = 0x33FFFFFF.toInt(),
                scrollbar = 0x44FFFFFF.toInt(),
            )
        } else {
            Palette(
                dark = false,
                surface = 0xFFFFFFFF.toInt(),
                surfaceAlt = 0xFFF3F4F6.toInt(),
                onSurface = 0xFF17181C.toInt(),
                secondary = 0xFF7B808A.toInt(),
                accent = accent,
                onAccent = 0xFFFFFFFF.toInt(),
                border = 0x1F000000.toInt(),
                scrollbar = 0x33000000.toInt(),
            )
        }
    }

    private fun roundedBg(color: Int, radius: Float, strokeColor: Int? = null, strokeWidth: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(color)
            if (strokeColor != null && strokeWidth > 0) setStroke(strokeWidth, strokeColor)
        }

    private fun buildSheet(
        activity: Activity,
        palette: Palette,
        widthMode: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
    ): Pair<Dialog, LinearLayout> {
        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18f), dp(activity, 10f), dp(activity, 18f), dp(activity, 18f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                val r = dp(activity, 28f).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setColor(palette.surface)
                setStroke(1, palette.border)
            }
        }
        val handle = View(activity).apply {
            background = roundedBg(palette.border, dp(activity, 3f).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(activity, 38f), dp(activity, 4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(activity, 12f)
            }
        }
        sheet.addView(handle)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(sheet)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        dialog.window?.let { w ->
            w.setGravity(Gravity.BOTTOM)
            w.setLayout(widthMode, height)
            w.decorView.setPadding(0, 0, 0, 0)
            val attrs = w.attributes
            attrs.width = widthMode
            attrs.height = height
            attrs.gravity = Gravity.BOTTOM
            w.attributes = attrs
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.attributes = w.attributes.also { it.dimAmount = 0.42f }
        }
        sheet.translationY = dp(activity, 36f).toFloat()
        sheet.alpha = 0f
        sheet.animate().translationY(0f).alpha(1f).setDuration(220L).start()
        return dialog to sheet
    }

    fun showLoading(activity: Activity, message: String): LoadingHandle {
        val p = palette(activity)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 20f), dp(activity, 16f), dp(activity, 20f), dp(activity, 16f))
            background = roundedBg(p.surface, dp(activity, 20f).toFloat(), p.border, 1)
        }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleSmall).apply {
            indeterminateTintList = ColorStateList.valueOf(p.accent)
            layoutParams = LinearLayout.LayoutParams(dp(activity, 26f), dp(activity, 26f)).apply {
                marginEnd = dp(activity, 12f)
            }
        }
        val tv = TextView(activity).apply {
            text = message
            setTextColor(p.onSurface)
            textSize = 14f
            maxLines = 2
        }
        box.addView(bar)
        box.addView(tv)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(box)
        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        dialog.window?.let { w ->
            w.setGravity(Gravity.CENTER)
            w.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.attributes = w.attributes.also { it.dimAmount = 0.32f }
        }
        return LoadingHandle(dialog)
    }

    fun showChoiceGrid(
        activity: Activity,
        title: String,
        subtitle: String,
        items: List<ChoiceItem>,
        onPick: (Int?) -> Unit,
    ) {
        val p = palette(activity)
        var picked: Int? = null
        var delivered = false
        val (dialog, sheet) = buildSheet(activity, p)
        dialog.setOnDismissListener {
            if (!delivered) {
                delivered = true
                onPick(picked)
            }
        }
        val titleTv = TextView(activity).apply {
            text = title
            setTextColor(p.onSurface)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val subTv = TextView(activity).apply {
            text = subtitle
            setTextColor(p.secondary)
            textSize = 13f
            setPadding(0, dp(activity, 4f), 0, dp(activity, 14f))
        }
        sheet.addView(titleTv)
        sheet.addView(subTv)
        val columns = if (items.size <= 3) items.size.coerceAtLeast(1) else 3
        var index = 0
        while (index < items.size) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(activity, 10f) }
            }
            for (col in 0 until columns) {
                val itemIndex = index + col
                if (itemIndex >= items.size) {
                    row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f).apply {
                        marginEnd = if (col < columns - 1) dp(activity, 10f) else 0
                    })
                    continue
                }
                val item = items[itemIndex]
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(activity, 8f), dp(activity, 12f), dp(activity, 8f), dp(activity, 10f))
                    background = roundedBg(p.surfaceAlt, dp(activity, 18f).toFloat(), p.border, 1)
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = if (col < columns - 1) dp(activity, 10f) else 0
                    }
                    setOnClickListener {
                        picked = itemIndex
                        delivered = true
                        onPick(itemIndex)
                        dialog.dismiss()
                    }
                }
                card.addView(TextView(activity).apply {
                    text = item.symbol
                    setTextColor(p.onSurface)
                    textSize = 30f
                    gravity = Gravity.CENTER
                    minHeight = dp(activity, 48f)
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ))
                card.addView(TextView(activity).apply {
                    text = item.label
                    setTextColor(p.secondary)
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(activity, 4f), 0, 0)
                })
                row.addView(card)
            }
            sheet.addView(row)
            index += columns
        }
    }

    fun showInputDialog(
        activity: Activity,
        title: String,
        subtitle: String,
        initialText: String,
        confirmLabel: String,
        neutralLabel: String? = null,
        onNeutral: (() -> Unit)? = null,
        onConfirm: (String) -> Boolean,
        onDismiss: () -> Unit = {},
    ) {
        val p = palette(activity)
        val (dialog, sheet) = buildSheet(activity, p)
        dialog.setOnDismissListener { onDismiss() }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(activity, 6f) }
        }
        val titleTv = TextView(activity).apply {
            text = title
            setTextColor(p.onSurface)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val cancelTv = TextView(activity).apply {
            text = "取消"
            setTextColor(p.secondary)
            textSize = 14f
            setPadding(dp(activity, 10f), dp(activity, 6f), dp(activity, 2f), dp(activity, 6f))
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(titleTv)
        header.addView(cancelTv)
        sheet.addView(header)

        if (subtitle.isNotBlank()) {
            sheet.addView(TextView(activity).apply {
                text = subtitle
                setTextColor(p.secondary)
                textSize = 12.5f
                setPadding(0, 0, 0, dp(activity, 10f))
            })
        }

        val input = EditText(activity).apply {
            setText(initialText)
            if (initialText.isNotEmpty()) setSelection(initialText.length)
            setTextColor(p.onSurface)
            setHintTextColor(p.secondary)
            textSize = 15f
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            maxLines = 8
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(activity, 14f), dp(activity, 12f), dp(activity, 14f), dp(activity, 12f))
            background = roundedBg(p.surfaceAlt, dp(activity, 14f).toFloat(), p.border, 1)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(activity, 14f) }
        }
        sheet.addView(input)

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        if (!neutralLabel.isNullOrBlank()) {
            val neutral = TextView(activity).apply {
                text = neutralLabel
                setTextColor(0xFFE64545.toInt())
                textSize = 14f
                gravity = Gravity.CENTER
                background = roundedBg(p.surfaceAlt, dp(activity, 16f).toFloat(), p.border, 1)
                setPadding(dp(activity, 16f), dp(activity, 10f), dp(activity, 16f), dp(activity, 10f))
                setOnClickListener {
                    dialog.dismiss()
                    onNeutral?.invoke()
                }
            }
            row.addView(neutral)
        }
        row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        val save = TextView(activity).apply {
            text = confirmLabel
            setTextColor(p.onAccent)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedBg(p.accent, dp(activity, 16f).toFloat())
            setPadding(dp(activity, 22f), dp(activity, 10f), dp(activity, 22f), dp(activity, 10f))
            setOnClickListener {
                val text = input.text?.toString().orEmpty()
                if (onConfirm(text)) dialog.dismiss()
            }
        }
        row.addView(save)
        sheet.addView(row)

        input.requestFocus()
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
        )
    }

    fun showFriendPicker(
        activity: Activity,
        title: String,
        contacts: List<ContactRow>,
        onConfirm: (List<String>) -> Unit,
        onDismiss: () -> Unit = {},
    ) {
        val p = palette(activity)
        val screenH = activity.resources.displayMetrics.heightPixels
        val sheetH = min((screenH * 0.82f).toInt(), dp(activity, 720f).toInt())
        val (dialog, sheet) = buildSheet(activity, p, ViewGroup.LayoutParams.MATCH_PARENT, sheetH)
        dialog.setOnDismissListener { onDismiss() }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(activity, 12f) }
        }
        val titleTv = TextView(activity).apply {
            text = title
            setTextColor(p.onSurface)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val cancelTv = TextView(activity).apply {
            text = "取消"
            setTextColor(p.secondary)
            textSize = 14f
            setPadding(dp(activity, 10f), dp(activity, 6f), dp(activity, 2f), dp(activity, 6f))
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(titleTv)
        header.addView(cancelTv)
        sheet.addView(header)

        val search = EditText(activity).apply {
            hint = "搜索好友或群聊"
            setHintTextColor(p.secondary)
            setTextColor(p.onSurface)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(activity, 14f), dp(activity, 10f), dp(activity, 14f), dp(activity, 10f))
            background = roundedBg(p.surfaceAlt, dp(activity, 14f).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 44f),
            ).apply { bottomMargin = dp(activity, 8f) }
        }
        sheet.addView(search)

        val selected = LinkedHashSet<String>()
        var filtered = contacts
        var updateConfirm: () -> Unit = {}
        val list = ListView(activity).apply {
            divider = null
            dividerHeight = 0
            setSelector(android.R.color.transparent)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = filtered.size
            override fun getItem(position: Int): Any = filtered[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = convertView as? LinearLayout ?: LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(activity, 4f), dp(activity, 9f), dp(activity, 4f), dp(activity, 9f))
                }
                row.removeAllViews()
                val item = filtered[position]
                val colorHash = item.display.hashCode()
                val hue = ((colorHash % 360) + 360) % 360
                val avatarColor = Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.42f, 0.78f))
                val avatar = TextView(activity).apply {
                    text = item.display.trim().firstOrNull()?.toString()?.uppercase() ?: "?"
                    setTextColor(Color.WHITE)
                    textSize = 16f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(avatarColor)
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(activity, 40f), dp(activity, 40f)).apply {
                        marginEnd = dp(activity, 12f)
                    }
                }
                val name = TextView(activity).apply {
                    text = if (item.username.endsWith("@chatroom")) "${item.display}" else item.display
                    setTextColor(p.onSurface)
                    textSize = 15f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val check = TextView(activity).apply {
                    val on = selected.contains(item.username)
                    text = if (on) "✓" else ""
                    setTextColor(p.onAccent)
                    textSize = 14f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    background = if (on) {
                        GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.accent) }
                    } else {
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.TRANSPARENT)
                            setStroke(dp(activity, 1.5f), p.secondary and 0x66FFFFFF)
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(activity, 24f), dp(activity, 24f))
                }
                row.addView(avatar)
                row.addView(name)
                row.addView(check)
                row.setOnClickListener {
                    if (selected.contains(item.username)) selected.remove(item.username)
                    else selected.add(item.username)
                    notifyDataSetChanged()
                    updateConfirm()
                }
                return row
            }
        }
        list.adapter = adapter
        sheet.addView(list)

        val confirm = TextView(activity).apply {
            text = "转发"
            setTextColor(p.onAccent)
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedBg(p.accent, dp(activity, 16f).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 48f),
            ).apply { topMargin = dp(activity, 12f) }
        }
        updateConfirm = {
            val count = selected.size
            confirm.isEnabled = count > 0
            confirm.alpha = if (count > 0) 1f else 0.38f
            confirm.text = if (count > 0) "转发 (${count})" else "请选择好友或群聊"
        }
        confirm.setOnClickListener {
            if (selected.isEmpty()) return@setOnClickListener
            val targets = selected.toList()
            dialog.dismiss()
            onConfirm(targets)
        }
        updateConfirm()
        sheet.addView(confirm)

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                filtered = if (q.isEmpty()) contacts else contacts.filter {
                    it.display.lowercase().contains(q) || it.username.lowercase().contains(q)
                }
                adapter.notifyDataSetChanged()
            }
        })
    }
}
