package com.stay.liquidglass.hook.glasmio

import androidx.compose.ui.graphics.Color

internal data class ChannelLens(
    val center: Float,
    val width: Float,
    val press: Float,
    val restingTint: Color? = null,
)
