package com.stay.liquidglass.hook.adapters.xhs.glasmio

internal class GlasmioColdRequest(
    val index: Int,
    private val onSettled: () -> Unit,
) {
    fun onSettledFrameDrawn() = onSettled()
}
