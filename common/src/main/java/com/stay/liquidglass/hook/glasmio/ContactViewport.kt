package com.stay.liquidglass.hook.glasmio

import kotlin.math.ceil

internal fun contactHairlinePadding(density: Float): Int =
    (ceil(.30f * density + 1f).toInt() + 1) and -2

internal fun contactOutset(start: Float, end: Float, extent: Int, stepPx: Int): Int {
    val overflow = maxOf(-start, end - extent)
    if (extent <= 0 || overflow <= 0f || !overflow.isFinite()) return 0
    val step = (stepPx.coerceAtLeast(1) + 1) and -2
    return ceil(overflow / step).toInt() * step
}
