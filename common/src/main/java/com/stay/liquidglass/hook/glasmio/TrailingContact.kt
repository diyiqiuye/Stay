package com.stay.liquidglass.hook.glasmio

import kotlin.math.abs

internal fun trailingContactGap(gap: Float, centerDelta: Float, height: Float): Float? =
    gap.takeIf { height > 0f && it in 0f..(height * .5f) && abs(centerDelta) <= height * .25f }

internal fun trailingContactProgress(press: Float, center: Float, end: Float, tabWidth: Float): Float {
    val distance = (end - center).coerceAtLeast(0f)
    val proximity = (1f - distance / (tabWidth * .5f).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return press.coerceIn(0f, 1f) * proximity
}

internal fun opticalContactProgress(press: Float): Float = press.coerceIn(1f / 1024f, 1f)

internal fun trailingContactReach(gap: Float, density: Float, progress: Float): Float =
    (gap - 8f * density).coerceAtLeast(0f) * progress
