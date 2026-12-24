package com.stay.liquidglass.hook.adapters.wechat

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import com.stay.liquidglass.hook.HookConfigReader
import java.util.WeakHashMap

internal class WeChatBubbleArtworkOutline(
    private val radiusDp: Float,
    private val requireTail: Boolean = false,
) : ViewOutlineProvider() {
    private val nativeBounds = Rect()
    private val shape = Path()

    override fun getOutline(view: View, result: Outline) {
        result.setRect(0, 0, view.width, view.height)
        if (HookConfigReader.cachedSnapshot("com.tencent.mm")?.enabled != true) return
        val background = view.background ?: return
        val patch = (background.current as? NinePatchDrawable)?.let { contour(it, view.resources) }
        if (requireTail && patch?.tailSide(view.resources.displayMetrics.density) == null) return
        background.getOutline(result)
        if (background.current is NinePatchDrawable && patch == null) return
        if (!result.getRect(nativeBounds) || nativeBounds.isEmpty) {
            nativeBounds.set(0, 0, view.width, view.height)
        }
        val left = patch?.left?.inset?.toFloat() ?: nativeBounds.left.toFloat()
        val right = patch?.let { view.width - it.right.inset.toFloat() } ?: nativeBounds.right.toFloat()
        val top = nativeBounds.top.toFloat()
        val bottom = nativeBounds.bottom.toFloat()
        val radius = minOf(radiusDp * view.resources.displayMetrics.density, (right - left) / 2, (bottom - top) / 2)
        if (radius <= 0) return
        if (patch == null || (patch.left.tail == null && patch.right.tail == null)) {
            result.setRoundRect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt(), radius)
            return
        }
        shape.rewind()
        shape.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW)
        patch.left.tail?.let { addTail(it, 0f, left + 1f, view.height.toFloat(), radius) }
        patch.right.tail?.let { addTail(it, right - 1f, view.width.toFloat(), view.height.toFloat(), radius) }
        result.setPath(shape)
    }

    private fun addTail(tail: Tail, left: Float, right: Float, height: Float, radius: Float) {
        val top = (tail.top - 1f).coerceIn(0f, radius)
        val bottom = height - (tail.bottomInset - 1f).coerceIn(0f, radius)
        if (bottom > top) shape.addRect(left, top, right, bottom, Path.Direction.CW)
    }

    private data class Tail(val top: Int, val bottomInset: Int, val depth: Int)
    private data class Edge(val inset: Int, val tail: Tail?)

    private data class PatchContour(val height: Int, val left: Edge, val right: Edge) {
        fun tailSide(density: Float): Int? {
            val l = left.tail
            val r = right.tail
            val tail = if (l == null) r else if (r == null) l else null
            if (tail == null || tail.depth.toFloat() !in density..(12f * density)) return null
            if (tail.top <= 0 || tail.bottomInset <= 0 ||
                height - tail.top - tail.bottomInset > height / 2) return null
            return if (l != null) Gravity.LEFT else Gravity.RIGHT
        }
    }

    private data class CachedPatch(val width: Int, val height: Int, val contour: PatchContour?)

    companion object {
        private val contours = WeakHashMap<Drawable.ConstantState, CachedPatch>()

        fun tailSide(view: View): Int? {
            val patch = view.background?.current as? NinePatchDrawable ?: return null
            return contour(patch, view.resources)?.tailSide(view.resources.displayMetrics.density)
        }

        private fun contour(patch: NinePatchDrawable, resources: Resources): PatchContour? {
            val state = patch.constantState ?: return null
            val width = patch.intrinsicWidth
            val height = patch.intrinsicHeight
            if (width !in 1..256 || height !in 1..256) return null
            contours[state]?.let { if (it.width == width && it.height == height) return it.contour }
            val contour = runCatching { sample(state.newDrawable(resources), width, height) }.getOrNull()
            contours[state] = CachedPatch(width, height, contour)
            return contour
        }

        private fun sample(drawable: Drawable, width: Int, height: Int): PatchContour? {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * height)
            try {
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(bitmap))
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            } finally {
                bitmap.recycle()
            }
            val alpha = pixels.maxOf { it ushr 24 }
            if (alpha == 0) return null
            val threshold = (alpha + 1) / 2
            val left = IntArray(height)
            val right = IntArray(height)
            for (y in 0 until height) {
                var first = 0
                var last = width - 1
                while (first <= last && (pixels[y * width + first] ushr 24) < threshold) first++
                while (last >= first && (pixels[y * width + last] ushr 24) < threshold) last--
                left[y] = first
                right[y] = width - 1 - last
            }
            return PatchContour(height, straightEdge(left, width), straightEdge(right, width))
        }

        private fun straightEdge(rows: IntArray, width: Int): Edge {
            val frequency = IntArray(width)
            for (inset in rows) if (inset < width) frequency[inset]++
            val edge = frequency.indices.maxBy { frequency[it] }
            val start = rows.indexOfFirst { it < edge }
            val end = rows.indexOfLast { it < edge }
            val tail = if (start >= 0) Tail(start, rows.lastIndex - end, edge - rows.min()) else null
            return Edge(edge, tail)
        }
    }
}


internal object WeChatBubbleTailSampler {
    private data class Key(
        val state: android.graphics.drawable.Drawable.ConstantState,
        val width: Int,
        val height: Int,
        val tailPx: Int,
        val leftTail: Boolean,
    )

    private data class Span(val top: Int, val bottom: Int)

    private val cache = object : LinkedHashMap<Key, Span?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Span?>?): Boolean = size > 48
    }

    fun verticalSpan(view: View, patch: NinePatchDrawable, tailPx: Int, leftTail: Boolean): IntRange? {
        if (tailPx <= 0 || view.height <= 0) return null
        val state = patch.constantState ?: return null
        val sampleWidth = patch.intrinsicWidth.coerceIn(1, 512)
        val height = view.height.coerceIn(1, 2048)
        val key = Key(state, sampleWidth, height, tailPx.coerceAtMost(sampleWidth), leftTail)
        synchronized(cache) { if (cache.containsKey(key)) return cache[key]?.let { it.top..it.bottom } }
        val span = runCatching {
            val drawable = state.newDrawable(view.resources)
            val bitmap = Bitmap.createBitmap(sampleWidth, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(sampleWidth * height)
            try {
                drawable.setBounds(0, 0, sampleWidth, height)
                drawable.draw(Canvas(bitmap))
                bitmap.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, height)
            } finally {
                bitmap.recycle()
            }
            var maxAlpha = 0
            for (pixel in pixels) maxAlpha = maxOf(maxAlpha, pixel ushr 24)
            if (maxAlpha == 0) return@runCatching null
            val threshold = (maxAlpha + 1) / 2
            val bodyEdge = if (leftTail) key.tailPx else sampleWidth - key.tailPx
            val from = if (leftTail) 0 else (bodyEdge + 1).coerceIn(0, sampleWidth)
            val to = if (leftTail) (bodyEdge - 1).coerceIn(-1, sampleWidth - 1) else sampleWidth - 1
            if (to < from) return@runCatching null
            var top = -1
            var bottom = -1
            for (y in 0 until height) {
                var hit = false
                val row = y * sampleWidth
                for (x in from..to) {
                    if ((pixels[row + x] ushr 24) >= threshold) { hit = true; break }
                }
                if (hit) {
                    if (top < 0) top = y
                    bottom = y
                }
            }
            if (top < 0) null else Span(top, bottom)
        }.getOrNull()
        synchronized(cache) { cache[key] = span }
        return span?.let { it.top..it.bottom }
    }
}
