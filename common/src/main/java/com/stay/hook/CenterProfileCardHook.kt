package com.stay.hook

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import java.util.Collections
import java.util.WeakHashMap

object CenterProfileCardHook {

    private const val CARD_TAG = "stay_center_profile_card"

    private val originals = Collections.synchronizedMap(WeakHashMap<ViewGroup, IntArray>())

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        val cls = runCatching {
            Class.forName("com.tencent.mm.pluginsdk.ui.preference.AccountInfoPreference", false, loader)
        }.getOrNull()
        if (cls == null) {
            Log2.w("资料卡居中：未找到 AccountInfoPreference")
            return
        }
        val m = cls.declaredMethods.firstOrNull {
            it.name == "u" && it.parameterTypes.size == 1 && it.parameterTypes[0] == View::class.java
        } ?: cls.declaredMethods.firstOrNull {
            it.parameterTypes.size == 1 && it.parameterTypes[0] == View::class.java
        }
        if (m == null) {
            Log2.w("资料卡居中：未找到绑定方法")
            return
        }
        runCatching {
            m.isAccessible = true
            Hooks.hookMethod(m, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    Log2.d { "资料卡：u 回调 root=${param.args.getOrNull(0)?.javaClass?.name} this=${param.thisObject?.javaClass?.name} enabled=${Prefs.centerProfileCardEnabled()}" }
                    runCatching { onBind(param) }
                        .onFailure { Log2.w("资料卡居中异常：${it.message}", it) }
                }
            })
            Log2.i("资料卡居中 hook 已安装：${m.declaringClass.name}.${m.name}")
        }.onFailure { Log2.w("资料卡居中 hook 安装失败：${it.message}") }
    }

    private fun onBind(param: HookParam) {
        val root = param.args.getOrNull(0) as? ViewGroup ?: return
        val pref = param.thisObject ?: return
        if (!Prefs.centerProfileCardEnabled()) {
            restore(root)
            return
        }
        apply(root, pref)
    }

    private fun apply(root: ViewGroup, pref: Any) {
        root.findViewWithTag<View>(CARD_TAG)?.let { root.removeView(it) }
        if (!originals.containsKey(root)) {
            originals[root] = IntArray(root.childCount) { root.getChildAt(it).visibility }
        }
        for (i in 0 until root.childCount) {
            root.getChildAt(i).visibility = View.VISIBLE
        }
        val source = collectSource(root, pref)
        for (i in 0 until root.childCount) {
            root.getChildAt(i).visibility = View.GONE
        }

        val context = root.context
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bgValue = if (dark) Prefs.centerProfileDarkBg() else Prefs.centerProfileLightBg()
        val fallbackBg = if (dark) Prefs.DEFAULT_PROFILE_DARK_BG else Prefs.DEFAULT_PROFILE_LIGHT_BG
        val avatarTopMarginDp = Prefs.centerProfileAvatarTopMargin().coerceIn(0, 200)
        val card = RelativeLayout(context).apply {
            tag = CARD_TAG
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setPadding(
                dp(context, 20),
                dp(context, 12),
                dp(context, 20),
                dp(context, 12 + avatarTopMarginDp),
            )
            setBackgroundColor(parseColor(bgValue, parseColor(fallbackBg, Color.TRANSPARENT)))
            setOnClickListener { openPersonalInfoSettings(context) }
        }

        val avatarFrameId = View.generateViewId()
        val nameId = View.generateViewId()
        val aliasId = View.generateViewId()
        val avatarFrame = FrameLayout(context).apply {
            id = avatarFrameId
            layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                addRule(RelativeLayout.CENTER_HORIZONTAL)
                topMargin = dp(context, avatarTopMarginDp)
            }
        }
        val avatarPx = dp(context, Prefs.centerProfileAvatarSize().coerceIn(1, 200))
        avatarFrame.addView(ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(avatarPx, avatarPx)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(source.avatar ?: ColorDrawable(Color.TRANSPARENT))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
        })
        card.addView(avatarFrame)

        val nameText = source.name
        val aliasText = source.alias
        val signatureText = source.signature
        card.addView(
            newTextView(
                context = context,
                dark = dark,
                id = nameId,
                anchorId = avatarFrameId,
                topMarginDp = Prefs.centerProfileNameTopMargin().coerceIn(0, 200),
                textSizeSp = 18f,
                text = nameText,
                visible = Prefs.centerProfileShowName() && nameText.isNotBlank(),
                maxLines = 1,
                bold = true,
            )
        )
        card.addView(
            newTextView(
                context = context,
                dark = dark,
                id = aliasId,
                anchorId = nameId,
                topMarginDp = Prefs.centerProfileAliasTopMargin().coerceIn(0, 200),
                textSizeSp = 16f,
                text = aliasText,
                visible = Prefs.centerProfileShowAlias() && aliasText.isNotBlank(),
                maxLines = Int.MAX_VALUE,
                bold = false,
            )
        )
        card.addView(
            newTextView(
                context = context,
                dark = dark,
                id = View.generateViewId(),
                anchorId = aliasId,
                topMarginDp = Prefs.centerProfileSignatureTopMargin().coerceIn(0, 200),
                textSizeSp = 14f,
                text = signatureText,
                visible = Prefs.centerProfileShowSignature() && signatureText.isNotBlank(),
                maxLines = Int.MAX_VALUE,
                bold = false,
            )
        )
        root.addView(card)
    }

    private fun restore(root: ViewGroup) {
        root.findViewWithTag<View>(CARD_TAG)?.let { root.removeView(it) }
        val saved = originals.remove(root) ?: return
        val count = minOf(saved.size, root.childCount)
        for (i in 0 until count) {
            root.getChildAt(i).visibility = saved[i]
        }
    }

    private fun collectSource(root: ViewGroup, pref: Any): Source {
        val name = Prefs.centerProfileNameText().ifBlank {
            queryUserInfo(4).ifBlank {
                Refl.stringField(pref, "J").orEmpty()
            }
        }
        val rawAlias = Prefs.centerProfileAliasText().ifBlank {
            queryUserInfo(42)
        }
        val alias = if (rawAlias.isNotBlank()) "微信号：$rawAlias" else ""
        val signature = Prefs.centerProfileSignatureText().ifBlank {
            queryUserInfo(12291).ifBlank { "（暂时无法自动获取签名，请手动在功能设置内填写）" }
        }
        return Source(
            avatar = largestAvatar(root),
            name = name,
            alias = alias,
            signature = signature,
        )
    }

    private fun queryUserInfo(id: Int): String = runCatching {
        Db.queryStrings("SELECT value FROM userinfo WHERE id = ? LIMIT 1", arrayOf(id.toString()))
            .firstOrNull()
            .orEmpty()
    }.getOrDefault("")

    private fun largestAvatar(root: ViewGroup): Drawable? {
        val candidates = ArrayList<ImageView>()
        fun walk(v: View) {
            if (v is ImageView && v.visibility == View.VISIBLE && v.drawable != null) {
                candidates.add(v)
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        return candidates.maxByOrNull { visibleArea(it) }?.drawable
    }

    private fun visibleArea(view: View): Int {
        val width = view.width.takeIf { it > 0 } ?: view.layoutParams?.width?.takeIf { it > 0 } ?: 0
        val height = view.height.takeIf { it > 0 } ?: view.layoutParams?.height?.takeIf { it > 0 } ?: 0
        return width * height
    }

    private fun newTextView(
        context: Context,
        dark: Boolean,
        id: Int,
        anchorId: Int,
        topMarginDp: Int,
        textSizeSp: Float,
        text: String,
        visible: Boolean,
        maxLines: Int,
        bold: Boolean,
    ): TextView = TextView(context).apply {
        this.id = id
        layoutParams = RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            addRule(RelativeLayout.CENTER_HORIZONTAL)
            addRule(RelativeLayout.BELOW, anchorId)
            topMargin = dp(context, topMarginDp)
        }
        gravity = Gravity.CENTER
        textSize = textSizeSp
        setText(text)
        this.maxLines = maxLines
        setTypeface(typeface, if (bold) Typeface.BOLD else Typeface.NORMAL)
        visibility = if (visible) View.VISIBLE else View.GONE
        setTextColor(if (dark) Color.WHITE else Color.BLACK)
    }

    private fun openPersonalInfoSettings(context: Context) {
        runCatching {
            val intent = Intent().setClassName(
                context,
                "com.tencent.mm.plugin.setting.ui.setting.SettingsPersonalInfoUI",
            )
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure { Log2.d { "资料卡居中：打开个人信息失败 ${it.message}" } }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun parseColor(value: String, fallback: Int): Int =
        runCatching { Color.parseColor(value.trim()) }.getOrDefault(fallback)

    private data class Source(
        val avatar: Drawable?,
        val name: String,
        val alias: String,
        val signature: String,
    )
}
