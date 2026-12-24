package com.stay.liquidglass.hook.glasmio

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent

internal fun glasmioLensWeight(lift: Float): Float {
    val t = lift.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun liftedGlasmioLayer(lift: State<Float>): Modifier {
    val visible = derivedStateOf { lift.value > 0f }
    return Modifier.drawWithContent { if (visible.value) drawContent() }
}
