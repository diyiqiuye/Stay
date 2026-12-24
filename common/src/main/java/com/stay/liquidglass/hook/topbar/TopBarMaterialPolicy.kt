package com.stay.liquidglass.hook.topbar

import com.stay.liquidglass.config.GlassConfig
import com.stay.liquidglass.rendering.IndicatorInteractionPolicy

internal enum class TopBarRole { CHANNELS, ACTION, SEARCH, MENU }

internal data class TopBarMaterialPolicy(
    val role: TopBarRole,
    val heightDp: Float = 40f,
    val cornerRadiusPercent: Float = if (role == TopBarRole.MENU) 20f else 50f,
    val iconOnly: Boolean = false,
    val selectedAccent: Boolean? = null,
    val accentColor: Int? = null,
) {
    val menuCornerPercent: Int?
        get() = cornerRadiusPercent.toInt().takeIf { role == TopBarRole.MENU }

    val indicatorInteractionPolicy: IndicatorInteractionPolicy
        get() = if (role == TopBarRole.CHANNELS) IndicatorInteractionPolicy.FIXED_SIZE
            else IndicatorInteractionPolicy.EXPANDING

    init {
        require(heightDp.isFinite() && heightDp > 0f)
        require(cornerRadiusPercent.isFinite() && cornerRadiusPercent in 0f..50f)
    }

    fun apply(config: GlassConfig): GlassConfig = config.copy(
        detachedPublish = false,
        hiddenMask = 0,
        barHeight = heightDp,
        cornerRadiusPercent = cornerRadiusPercent,
        iconOnly = iconOnly,
        selectedAccent = selectedAccent ?: config.selectedAccent,
        customAccentEnabled = if (accentColor != null) true else config.customAccentEnabled,
        customAccentColor = accentColor ?: config.customAccentColor,
    )
}
