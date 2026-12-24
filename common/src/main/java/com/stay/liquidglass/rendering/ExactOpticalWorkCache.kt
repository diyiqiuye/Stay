package com.stay.liquidglass.rendering

import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import com.stay.liquidglass.hook.setBottomBarSquircle

internal class ExactOpticalGeometryCache(private val capacity: Int = 64) {
    private data class Key(val width: Float, val height: Float,
        val radius: Float, val smoothing: Float)
    private val paths = android.util.LruCache<Key, Path>(capacity)
    var builds = 0; private set
    var hits = 0; private set

    @Synchronized fun copyInto(destination: Path, rect: RectF, radius: Float, smoothing: Float) {
        val key = Key(rect.width(), rect.height(), radius, smoothing)
        val existing = paths.get(key)
        if (existing != null) hits++
        val path = existing ?: Path().also {
            it.setBottomBarSquircle(RectF(0f, 0f, key.width, key.height), radius, smoothing)
            paths.put(key, it)
            builds++
        }
        val fill = destination.fillType
        destination.set(path)
        destination.offset(rect.left, rect.top)
        destination.fillType = fill
    }
    @Synchronized fun clear() { paths.evictAll() }
}

internal class ExactOpticalUniformCache(private val shader: RuntimeShader) {
    private val floats = HashMap<String, FloatArray>()
    private val colors = HashMap<String, Int>()
    var updates = 0; private set
    fun floats(name: String, vararg values: Float) {
        array(name, values)
    }
    fun array(name: String, values: FloatArray) {
        if (floats[name]?.contentEquals(values) == true) return
        shader.setFloatUniform(name, values)
        floats[name] = values.copyOf()
        updates++
    }
    fun color(name: String, value: Int = Color.WHITE) {
        if (colors[name] == value) return
        shader.setColorUniform(name, value)
        colors[name] = value
        updates++
    }
}
