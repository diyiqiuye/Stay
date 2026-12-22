package com.stay.liquidglass.hook.glasmio

import android.view.View
import androidx.compose.ui.geometry.Size
import io.github.neoruaa.glasmio.glass.createProgressiveBackdropBlurRenderEffect

internal fun View.edgeGradientEffect(width: Int, height: Int, scale: Float = 1f, bottomEdge: Boolean = false) = runCatching {
    createProgressiveBackdropBlurRenderEffect(
        size = Size(width.toFloat(), height.toFloat()),
        maxRadius = 10f * resources.displayMetrics.density * scale,
        startYFraction = if (bottomEdge) 0f else .42f,
        endYFraction = if (bottomEdge) .58f else 1f,
        startIntensity = if (bottomEdge) 0f else 1f,
        endIntensity = if (bottomEdge) 1f else 0f,
    )?.asAndroidRenderEffect()
}.onFailure { android.util.Log.w("LiquidTabEdgeBlur", "Progressive effect unavailable", it) }.getOrNull()
