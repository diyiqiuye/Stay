package com.stay.ui

import android.content.SharedPreferences
import com.stay.core.Prefs
import java.util.Locale

internal data class LiquidGlassSettings(
    val solidBar: Boolean = false,
    val outline: Boolean = true,
    val classicNavigation: Boolean = false,
    val themeMode: Int = THEME_SYSTEM,
    val iconOnly: Boolean = false,
    val selectedAccent: Boolean = false,
    val tabWidth: Float = 76f,
    val bottomPadding: Float = 12f,
    val blurRadius: Float = 2f,
    val barHeight: Float = 56f,
    val iconScale: Float = 1f,
    val textSize: Float = 11f,
    val darkHighlightStrength: Float = 0.5f,
    val fullBarSideMarginPercent: Float = 100f,
    val bottomBarMarginPercent: Float = 100f,
    val wechatRebuildMenu: Boolean = false,
    val wechatDetachedFoldButton: Boolean = false,
) {
    companion object {
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
    }
}

internal fun loadLiquidGlassSettings(prefs: SharedPreferences): LiquidGlassSettings =
    LiquidGlassSettings(
        solidBar = prefs.getBoolean(Prefs.GLASS_SOLID_BAR, false),
        outline = prefs.getBoolean(Prefs.GLASS_OUTLINE, true),
        classicNavigation = prefs.getBoolean(Prefs.GLASS_CLASSIC_NAVIGATION, false),
        themeMode = prefs.getInt(Prefs.GLASS_THEME_MODE, LiquidGlassSettings.THEME_SYSTEM)
            .coerceIn(LiquidGlassSettings.THEME_SYSTEM, LiquidGlassSettings.THEME_DARK),
        iconOnly = prefs.getBoolean(Prefs.GLASS_ICON_ONLY, false),
        selectedAccent = prefs.getBoolean(Prefs.GLASS_SELECTED_ACCENT, false),
        tabWidth = prefs.getFloat(Prefs.GLASS_TAB_WIDTH, 76f),
        bottomPadding = prefs.getFloat(Prefs.GLASS_BOTTOM_PADDING, 12f),
        blurRadius = prefs.getFloat(Prefs.GLASS_BLUR_RADIUS, 2f),
        barHeight = prefs.getFloat(Prefs.GLASS_BAR_HEIGHT, 56f),
        iconScale = prefs.getFloat(Prefs.GLASS_ICON_SCALE, 1f),
        textSize = prefs.getFloat(Prefs.GLASS_TEXT_SIZE, 11f),
        darkHighlightStrength = prefs.getFloat(Prefs.GLASS_DARK_HIGHLIGHT_STRENGTH, 0.5f),
        fullBarSideMarginPercent = prefs.getFloat(Prefs.GLASS_FULL_BAR_SIDE_MARGIN, 100f),
        bottomBarMarginPercent = prefs.getFloat(Prefs.GLASS_BOTTOM_BAR_MARGIN, 100f),
        wechatRebuildMenu = prefs.getBoolean(Prefs.WECHAT_REBUILD_MENU, false),
        wechatDetachedFoldButton = prefs.getBoolean(Prefs.WECHAT_DETACHED_FOLD_BUTTON, false),
    )

internal fun saveLiquidGlassSettings(prefs: SharedPreferences, settings: LiquidGlassSettings) {
    prefs.edit()
        .putBoolean(Prefs.GLASS_SOLID_BAR, settings.solidBar)
        .putBoolean(Prefs.GLASS_OUTLINE, settings.outline)
        .putBoolean(Prefs.GLASS_CLASSIC_NAVIGATION, settings.classicNavigation)
        .putInt(Prefs.GLASS_THEME_MODE, settings.themeMode)
        .putBoolean(Prefs.GLASS_ICON_ONLY, settings.iconOnly)
        .putBoolean(Prefs.GLASS_SELECTED_ACCENT, settings.selectedAccent)
        .putFloat(Prefs.GLASS_TAB_WIDTH, settings.tabWidth.coerceIn(64f, 92f))
        .putFloat(Prefs.GLASS_BOTTOM_PADDING, settings.bottomPadding.coerceIn(4f, 28f))
        .putFloat(Prefs.GLASS_BLUR_RADIUS, settings.blurRadius.coerceIn(0f, 16f))
        .putFloat(Prefs.GLASS_BAR_HEIGHT, settings.barHeight.coerceIn(56f, 64f))
        .putFloat(Prefs.GLASS_ICON_SCALE, settings.iconScale.coerceIn(0.8f, 1.2f))
        .putFloat(Prefs.GLASS_TEXT_SIZE, settings.textSize.coerceIn(9f, 14f))
        .putFloat(Prefs.GLASS_DARK_HIGHLIGHT_STRENGTH, settings.darkHighlightStrength.coerceIn(0.5f, 1.7f))
        .putFloat(Prefs.GLASS_FULL_BAR_SIDE_MARGIN, settings.fullBarSideMarginPercent.coerceIn(50f, 200f))
        .putFloat(Prefs.GLASS_BOTTOM_BAR_MARGIN, settings.bottomBarMarginPercent.coerceIn(50f, 200f))
        .putBoolean(Prefs.WECHAT_REBUILD_MENU, settings.wechatRebuildMenu)
        .putBoolean(Prefs.WECHAT_DETACHED_FOLD_BUTTON, settings.wechatDetachedFoldButton)
        .apply()
}

internal fun formatGlassInt(value: Float): String = value.toInt().toString()

internal fun formatGlassPercent(value: Float): String =
    "${(value * 100f).toInt()}%"

internal fun formatGlassDecimal(value: Float): String =
    String.format(Locale.US, "%.1f", value)

internal fun formatGlassSp(value: Float): String =
    String.format(Locale.US, "%.1f", value)
