package com.stay.liquidglass.rendering

internal enum class IndicatorInteractionPolicy(
    val expandsOnInteraction: Boolean,
    val rendersSelectionLens: Boolean,
) {
    EXPANDING(expandsOnInteraction = true, rendersSelectionLens = true),
    FIXED_SIZE(expandsOnInteraction = false, rendersSelectionLens = false),
}
