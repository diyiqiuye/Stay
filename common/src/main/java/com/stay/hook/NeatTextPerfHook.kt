package com.stay.hook

import android.graphics.Paint
import android.os.Build
import android.text.TextPaint
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import java.lang.reflect.Field
import java.util.concurrent.ConcurrentHashMap

object NeatTextPerfHook {

    private class Cached(val g: FloatArray, val h: FloatArray, val map: Map<Char, Float>)

    private val cache = ConcurrentHashMap<String, Cached>()
    private val keyHolder = ThreadLocal<String>()
    private var gField: Field? = null
    private var hField: Field? = null
    private var iField: Field? = null

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        val cls = runCatching { Class.forName("b76.c", false, loader) }.getOrNull() ?: return
        val measure = cls.declaredMethods.firstOrNull {
            it.name == "u" && it.parameterTypes.size == 1 &&
                Paint::class.java.isAssignableFrom(it.parameterTypes[0])
        } ?: return
        val gf = runCatching { cls.getDeclaredField("g").apply { isAccessible = true } }.getOrNull() ?: return
        val hf = runCatching { cls.getDeclaredField("h").apply { isAccessible = true } }.getOrNull() ?: return
        val ifield = runCatching { cls.getDeclaredField("i").apply { isAccessible = true } }.getOrNull() ?: return
        gField = gf
        hField = hf
        iField = ifield
        measure.isAccessible = true
        runCatching {
            Hooks.hookMethod(measure, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    val paint = param.args.getOrNull(0) as? Paint ?: return
                    val key = buildKey(paint)
                    val hit = cache[key]
                    if (hit != null) {
                        applyCached(param.thisObject, hit)
                        param.result = null
                    } else {
                        keyHolder.set(key)
                    }
                }

                override fun afterHookedMethod(param: HookParam) {
                    val key = keyHolder.get() ?: return
                    keyHolder.remove()
                    runCatching {
                        val obj = param.thisObject ?: return
                        val g = (gField?.get(obj) as? FloatArray)?.copyOf() ?: return
                        val h = (hField?.get(obj) as? FloatArray)?.copyOf() ?: return
                        @Suppress("UNCHECKED_CAST")
                        val map = (iField?.get(obj) as? HashMap<Char, Float>)?.toMap() ?: emptyMap()
                        if (cache.size < 64) cache[key] = Cached(g, h, map)
                    }
                }
            })
            installed = true
            Log2.i("NeatText 测量缓存已安装")
        }.onFailure { Log2.w("NeatText 测量缓存安装失败：${it.message}") }
    }

    private fun applyCached(obj: Any?, cached: Cached) {
        if (obj == null) return
        runCatching {
            val g = gField?.get(obj) as? FloatArray
            if (g != null && g.size == cached.g.size) System.arraycopy(cached.g, 0, g, 0, g.size)
            val h = hField?.get(obj) as? FloatArray
            if (h != null && h.size == cached.h.size) System.arraycopy(cached.h, 0, h, 0, h.size)
            @Suppress("UNCHECKED_CAST")
            val map = iField?.get(obj) as? HashMap<Char, Float>
            if (map != null) {
                map.clear()
                map.putAll(cached.map)
            }
        }
    }

    private fun buildKey(paint: Paint): String {
        val sb = StringBuilder(96)
        val tf = paint.typeface
        sb.append(System.identityHashCode(tf)).append('|')
            .append(tf?.style ?: -1).append('|')
            .append(paint.textSize).append('|')
            .append(paint.textScaleX).append('|')
            .append(paint.letterSpacing).append('|')
            .append(paint.textSkewX).append('|')
            .append(paint.hinting).append('|')
            .append(paint.flags).append('|')
            .append((paint as? TextPaint)?.baselineShift ?: 0f).append('|')
            .append(paint.fontFeatureSettings).append('|')
            .append(paint.textLocale?.toLanguageTag()).append('|')
        if (Build.VERSION.SDK_INT >= 26) {
            sb.append(paint.fontVariationSettings).append('|')
        }
        return sb.toString()
    }
}
