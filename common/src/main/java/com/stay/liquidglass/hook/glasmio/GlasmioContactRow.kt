@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.stay.liquidglass.hook.glasmio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.neoruaa.glasmio.core.*
import io.github.neoruaa.glasmio.glass.*
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.rememberGlassMaterialContext
import kotlin.math.roundToInt

@Composable
internal fun DockGlass(scene: Backdrop, bounds: State<android.graphics.RectF?>) {
    val material = rememberGlassMaterialContext()
    val appearance = LocalGlassAppearance.current
    val shadows = rememberNavigationInnerShadows(appearance.usesBackdrop, renderScale = .5f)
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val contour = remember(bounds, density) {
        derivedStateOf<Shape> {
            val r = bounds.value ?: return@derivedStateOf CircleShape
            val rect = Rect(r.left, r.top, r.right, r.bottom)
            val capsule = LiquidContactCapsule(rect.size, rect)
            val union = NavigationNativeUnion.create(capsule, null, 6f * density)
                ?: return@derivedStateOf CircleShape
            LiquidContactShape(capsule, capsule, union.smoothness).withNativeUnion(union)
        }
    }
    val surface = remember(scene, material, appearance, shadows, contour) {
        Modifier.navigationGlassBackground(
            backdrop = scene, shape = { contour.value }, containerColor = material.colors.container,
            navigationMaterial = appearance.usesBackdrop, innerShadows = shadows,
            isDark = material.isDark, materialContext = material, appearance = appearance,
        )
    }
    Box(Modifier.fillMaxSize().then(surface))
}

internal class GlasmioContactRow : Shape by CircleShape {
    private var current by mutableStateOf<Shape>(CircleShape)
    private var width = 0
    private var height = 0
    private var density = 0f
    private var split: Shape? = null
    private val contours = object : LinkedHashMap<Int, Shape>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Shape>) = size > 64
    }
    private var lastKey = -1

    fun fixed(shape: Shape) {
        lastKey = -1
        current = shape
    }

    fun update(w: Int, h: Int, d: Float, progress: Float): Boolean {
        if (width != w || height != h || density != d) {
            width = w
            height = h
            density = d
            split = null
            contours.clear()
            lastKey = -1
        }
        val extent = h * (1f + GAP_RATIO)
        val key = if (progress <= 0f) Int.MAX_VALUE else
            (extent * (1f - progress * progress) * 2f).roundToInt().coerceAtLeast(0)
        if (key == lastKey) return false
        lastKey = key
        current = when (key) {
            0 -> CircleShape
            Int.MAX_VALUE -> split ?: shape(w.toFloat(), h.toFloat(), d, 0f).also { split = it }
            else -> contours.getOrPut(key) {
                shapeAtInset(w.toFloat(), h.toFloat(), d, minOf(extent, key * .5f))
            }
        }
        return true
    }

    @Composable
    fun Content(scene: Backdrop, modifier: Modifier) {
        val material = rememberGlassMaterialContext()
        val appearance = LocalGlassAppearance.current
        val shadows = rememberNavigationInnerShadows(appearance.usesBackdrop, renderScale = .5f)
        val background = remember(this, scene, material, appearance, shadows) {
            Modifier.navigationGlassBackground(
                backdrop = scene, shape = { current }, containerColor = material.colors.container,
                navigationMaterial = appearance.usesBackdrop, innerShadows = shadows,
                isDark = material.isDark, materialContext = material, appearance = appearance,
            )
        }
        Box(modifier.then(background))
    }

    companion object {
        const val GAP_RATIO = .18f

        fun shape(width: Float, height: Float, density: Float, progress: Float): Shape {
            if (progress >= 1f || width < height * 3.5f || height <= 0f) return CircleShape
            return shapeAtInset(width, height, density, height * (1f + GAP_RATIO) * (1f - progress * progress))
        }

        private fun shapeAtInset(width: Float, height: Float, density: Float, inset: Float): Shape {
            fun capsule(left: Float, right: Float): LiquidContactCapsule {
                val rect = Rect(left, 0f, right, height)
                return LiquidContactCapsule(rect.size, rect)
            }
            val left = capsule(0f, height)
            val middle = capsule(inset, width - inset)
            val right = capsule(width - height, width)
            val smoothness = 6f * density
            val regions = listOf(left, middle, right)
            if (inset - height >= smoothness) {
                return NavigationGlassUnionShape(SplitOutline(regions, height), regions, smoothness, height)
            }
            val pair = NavigationNativeUnion.create(left, middle, smoothness, false) ?: return CircleShape
            return NavigationGlassUnionShape(MirroredOutline(pair, width, regions, smoothness),
                regions, smoothness, height)
        }
    }

    private class SplitOutline(regions: List<LiquidContactCapsule>, height: Float) : Shape {
        private val contour by lazy(LazyThreadSafetyMode.NONE) {
            val radius = CornerRadius(height * .5f)
            Outline.Generic(Path().apply {
                for (region in regions) addRoundRect(RoundRect(region.bounds, radius))
            })
        }
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = contour
    }

    private class MirroredOutline(
        val pair: NavigationNativeUnion, val width: Float,
        val regions: List<LiquidContactCapsule>, val smoothness: Float,
    ) : Shape {
        private val contour by lazy(LazyThreadSafetyMode.NONE) {
            val first = pair.path.asAndroidPath()
            val reflected = android.graphics.Path()
            first.transform(android.graphics.Matrix().apply { setScale(-1f, 1f, width / 2f, 0f) }, reflected)
            val joined = android.graphics.Path()
            if (!joined.op(first, reflected, android.graphics.Path.Op.UNION)) {
                val full = NavigationNativeUnion.create(regions, smoothness)
                if (full != null) return@lazy Outline.Generic(full.path)
                joined.set(first)
            }
            Outline.Generic(joined.asComposePath())
        }
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = contour
    }
}
