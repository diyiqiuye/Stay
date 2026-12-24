package com.stay.hook

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

object AutoViewOriginalHook {

    private val labels = listOf(
        "查看原图",
        "查看原视频",
        "Full Image",
        "View Full Image",
        "Original quality",
        "View Full Video",
    )

    private val liveBindings = WeakHashMap<Any, Any>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        var count = 0

        Symbols.autoViewImageAction?.let {
            hookAfter(it) { param -> scheduleButtonClick(param.thisObject, 1) }
            count++
        }
        Symbols.autoViewVideoAction?.let {
            hookAfter(it) { param -> scheduleButtonClick(param.thisObject, 1) }
            count++
        }
        Symbols.autoViewVideoBottomUpdate?.let {
            hookAfter(it) { param ->
                if (param.args.getOrNull(1) as? Boolean == true) return@hookAfter
                scheduleButtonClick(param.thisObject, 2)
            }
            count++
        }
        val mediaDownloadText = runCatching {
            Class.forName(
                "com.tencent.mm.plugin.media.view.download.MediaDownloadText",
                false,
                loader,
            )
        }.getOrNull()
        if (mediaDownloadText != null) {
            Symbols.autoViewLiveBind?.let {
                hookAfter(it) { param ->
                    val owner = param.thisObject ?: return@hookAfter
                    val context = param.args.getOrNull(0) ?: return@hookAfter
                    if (liveBindings[owner] === context) return@hookAfter
                    liveBindings[owner] = context
                    scheduleLiveClick(owner, context, mediaDownloadText)
                }
                count++
            }
        }

        Log2.i("自动查看原图 hook：$count 处")
    }

    private fun hookAfter(method: Method, action: (HookParam) -> Unit) {
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(method, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.autoViewOriginal()) return
                    runCatching { action(param) }.onFailure {
                        Log2.d { "自动查看原图异常：${it.message}" }
                    }
                }
            })
        }.onFailure { Log2.w("自动查看原图 hook 失败：${it.message}") }
    }

    private fun scheduleButtonClick(owner: Any?, depth: Int) {
        if (owner == null) return
        if (clickButtons(owner, depth)) return
        mainHandler.postDelayed({ clickButtons(owner, depth) }, 80L)
    }

    private fun clickButtons(owner: Any, depth: Int): Boolean {
        var clicked = false
        for (view in findViews(owner, Button::class.java, depth)) {
            val button = view as Button
            if (button.visibility == View.VISIBLE && button.isEnabled &&
                button.text.isOriginalLabel()
            ) {
                button.performClick()
                clicked = true
            }
        }
        return clicked
    }

    private fun scheduleLiveClick(owner: Any, context: Any, mediaClass: Class<*>) {
        for (view in findViews(owner, mediaClass, 3)) {
            view.post {
                if (!Prefs.autoViewOriginal()) return@post
                if (liveBindings[owner] !== context) return@post
                if (view.visibility == View.VISIBLE && view.isEnabled &&
                    view.hasOriginalLabel()
                ) {
                    view.performClick()
                }
            }
        }
    }

    private fun View.hasOriginalLabel(): Boolean {
        if (this is TextView && visibility == View.VISIBLE && text.isOriginalLabel()) return true
        if (this is ViewGroup) {
            for (i in 0 until childCount) {
                if (getChildAt(i).hasOriginalLabel()) return true
            }
        }
        var c: Class<*>? = javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (f.type != TextView::class.java) continue
                val textView = runCatching {
                    f.isAccessible = true
                    f.get(this) as? TextView
                }.getOrNull() ?: continue
                if (textView.visibility == View.VISIBLE && textView.text.isOriginalLabel()) {
                    return true
                }
            }
            c = c.superclass
        }
        return false
    }

    private fun findViews(owner: Any, target: Class<*>, depth: Int): List<View> {
        val out = ArrayList<View>()
        val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        fun walk(obj: Any?, remaining: Int) {
            if (obj == null || remaining < 0 || !seen.add(obj)) return
            if (target.isInstance(obj)) {
                out.add(obj as View)
                return
            }
            if (obj is View || obj is CharSequence || obj is Number || obj is Boolean ||
                obj.javaClass.isPrimitive || obj.javaClass.isArray || obj.javaClass.isEnum
            ) {
                return
            }
            val name = obj.javaClass.name
            if (name.startsWith("android.") || name.startsWith("androidx.") ||
                name.startsWith("java.") || name.startsWith("kotlin.")
            ) {
                return
            }
            var c: Class<*>? = obj.javaClass
            var levels = 0
            while (c != null && c != Any::class.java && levels < 4) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                    val value = runCatching {
                        f.isAccessible = true
                        f.get(obj)
                    }.getOrNull() ?: continue
                    walk(value, remaining - 1)
                }
                c = c.superclass
                levels++
            }
        }
        walk(owner, depth)
        return out
    }

    private fun CharSequence?.isOriginalLabel(): Boolean {
        if (this == null) return false
        val text = toString()
        if (text.isEmpty()) return false
        return labels.any { text.contains(it, ignoreCase = true) }
    }
}
