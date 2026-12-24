package com.stay.liquidglass.rendering

internal fun indicatorHighlightAlpha(progress: Float, dark: Boolean): Float =
    progress.coerceIn(0f, 1f) * (if (dark) 0.48f else 1f) * 0.17f

internal fun indicatorChromaticAberration(progress: Float, resting: Float = 0.5f, active: Float = 0.40f): Float =
    resting + (active - resting) * progress.coerceIn(0f, 1f)
