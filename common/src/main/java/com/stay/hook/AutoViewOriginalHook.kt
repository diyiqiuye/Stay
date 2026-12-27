package com.stay.hook

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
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

    // 8.0.81 中文界面下图片按钮点击后会被 c1 改成「原图 1.2MB」，视频按钮是「查看原视频 1.2MB」，
    // 所以必须同时匹配「原图 / 原视频」，不能只匹配「查看原图 / 查看原视频」。
    private val labels = listOf(
        "查看原图",
        "原图",
        "查看原视频",
        "原视频",
        "Full Image",
        "View Full Image",
        "Full Video",
        "View Full Video",
        "Original quality",
    )

    private val rejectWords = listOf("过期", "失效", "失败", "已压缩", "expired", "fail")

    private val liveBindings = WeakHashMap<Any, Any>()
    private val lastTrigger = WeakHashMap<Any, Long>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private const val CLICK_THROTTLE_MS = 800L

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        var count = 0

        Symbols.autoViewImageAction?.let {
            hookAfter(it) { param -> scheduleClick(param.thisObject) }
            count++
        }
        Symbols.autoViewVideoAction?.let {
            hookAfter(it) { param -> scheduleClick(param.thisObject) }
            count++
        }
        Symbols.autoViewVideoBottomUpdate?.let {
            hookAfter(it) { param ->
                if (param.args.getOrNull(1) as? Boolean == true) return@hookAfter
                scheduleClick(param.thisObject)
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

    private fun scheduleClick(owner: Any?) {
        if (owner == null) return
        val now = SystemClock.elapsedRealtime()
        val last = synchronized(lastTrigger) { lastTrigger[owner] ?: 0L }
        if (now - last < CLICK_THROTTLE_MS) return
        synchronized(lastTrigger) { lastTrigger[owner] = now }

        if (clickOriginal(owner)) return
        mainHandler.postDelayed({
            if (!Prefs.autoViewOriginal()) return@postDelayed
            if (clickOriginal(owner)) return@postDelayed
            mainHandler.postDelayed({
                if (Prefs.autoViewOriginal()) clickOriginal(owner)
            }, 120L)
        }, 60L)
    }

    private fun clickOriginal(owner: Any): Boolean {
        val roots = ArrayList<View>()
        collectFieldViews(owner, roots)
        (owner as? Activity)?.window?.decorView?.let { roots.add(it) }
        val seen = Collections.newSetFromMap(IdentityHashMap<View, Boolean>())
        for (root in roots) {
            val target = findOriginalTarget(root, seen) ?: continue
            if (target.performClick()) {
                Log2.i("自动查看原图：已点击 ${target.javaClass.simpleName}")
                return true
            }
        }
        return false
    }

    private fun collectFieldViews(owner: Any, out: MutableList<View>) {
        var c: Class<*>? = owner.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || !View::class.java.isAssignableFrom(f.type)) continue
                val value = runCatching {
                    f.isAccessible = true
                    f.get(owner) as? View
                }.getOrNull() ?: continue
                out.add(value)
            }
            c = c.superclass
        }
    }

    private fun findOriginalTarget(root: View, seen: MutableSet<View>): View? {
        if (!seen.add(root)) return null
        if (root.visibility != View.VISIBLE) return null
        if (root.isEnabled) {
            val matched = (root is TextView && root.text.isOriginalLabel()) ||
                (root.isClickable && root !is TextView && root.hasOriginalLabel())
            if (matched) {
                val target = clickableTarget(root)
                if (target != null && target.visibility == View.VISIBLE && target.isEnabled) {
                    return target
                }
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findOriginalTarget(root.getChildAt(i), seen)
                if (found != null) return found
            }
        }
        return null
    }

    private fun clickableTarget(view: View): View? {
        var cur: View? = view
        var depth = 0
        while (cur != null && depth < 4) {
            if (cur.isClickable) return cur
            cur = cur.parent as? View
            depth++
        }
        return null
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
        val text = toString().trim()
        if (text.isEmpty()) return false
        if (rejectWords.any { text.contains(it, ignoreCase = true) }) return false
        return labels.any { label ->
            if (!text.startsWith(label, ignoreCase = true)) return@any false
            text.length == label.length || !text[label.length].isLetterOrDigit()
        }
    }
}
