package com.stay.liquidglass.hook

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.stay.core.Prefs
import com.stay.liquidglass.config.GlassConfig

/**
 * Reads the LiquidTab configuration from Stay's synced preference snapshot.
 * Stay pushes module preferences into the WeChat process, so both the glass
 * host and the WeChat page treatments can read config in-process.
 */
object HookConfigReader {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var lastConfigLog: String = ""
    @Volatile private var lastSnapshot: GlassConfig? = null

    fun readFreshAsync(context: Context, packageName: String, complete: (GlassConfig?) -> Unit) {
        val value = runCatching { readFresh(context, packageName) }.getOrNull()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            complete(value)
        } else {
            mainHandler.post { complete(value) }
        }
    }

    fun isAppEnabledAtProcessLoad(packageName: String): Boolean = Prefs.liquidGlassEnabled()

    fun read(context: Context, packageName: String): GlassConfig = readFresh(context, packageName)

    fun readFresh(context: Context, packageName: String): GlassConfig {
        val value = readFromPrefs()
        lastSnapshot = value
        return value
    }

    fun cachedSnapshot(packageName: String): GlassConfig? =
        lastSnapshot ?: runCatching { readFromPrefs() }.getOrNull()?.also { lastSnapshot = it }

    fun startupSnapshot(packageName: String): GlassConfig? = cachedSnapshot(packageName)

    fun readStartupConfig(context: Context, packageName: String): GlassConfig? = startupSnapshot(packageName)

    fun requestConfigSync(context: Context, packageName: String, complete: ((GlassConfig?) -> Unit)? = null) {
        val value = runCatching { cachedSnapshot(packageName) }.getOrNull()
        complete?.invoke(value)
    }

    fun acceptPushedConfig(packageName: String, config: GlassConfig, revision: Long = -1L): Boolean {
        lastSnapshot = config
        return true
    }

    fun reportActive(context: Context, packageName: String) {
    }

    fun readFromPrefs(): GlassConfig {
        val solid = Prefs.glassSolidBar()
        val summary = "enabled=${Prefs.liquidGlassEnabled()} solid=$solid outline=${Prefs.glassOutline()} " +
            "theme=${Prefs.glassThemeMode()} tabWidth=${Prefs.glassTabWidth()} barHeight=${Prefs.glassBarHeight()} " +
            "padding=${Prefs.glassBottomPadding()} blur=${Prefs.glassBlurRadius()} iconOnly=${Prefs.glassIconOnly()} " +
            "iconScale=${Prefs.glassIconScale()} textSize=${Prefs.glassTextSize()} accent=${Prefs.glassSelectedAccent()} " +
            "classic=${Prefs.glassClassicNavigation()} highlight=${Prefs.glassDarkHighlightStrength()}"
        if (summary != lastConfigLog) {
            lastConfigLog = summary
            runCatching { android.util.Log.i("StayLiquidGlass", "cfg $summary") }
        }
        return GlassConfig(
            enabled = Prefs.liquidGlassEnabled(),
            themeMode = Prefs.glassThemeMode(),
            tabWidth = Prefs.glassTabWidth(),
            bottomPadding = Prefs.glassBottomPadding(),
            blurRadius = Prefs.glassBlurRadius(),
            cornerRadiusPercent = 50f,
            cornerSmoothing = -1f,
            barHeight = Prefs.glassBarHeight(),
            glasmioBarHeight = Prefs.glassBarHeight(),
            lightAlpha = 0.80f,
            darkAlpha = 0.80f,
            darkBarHighlightStrength = Prefs.glassDarkHighlightStrength(),
            iconScale = Prefs.glassIconScale(),
            textSize = Prefs.glassTextSize(),
            iconOnly = Prefs.glassIconOnly(),
            bottomBarIconOnly = Prefs.glassIconOnly(),
            hiddenMask = 0,
            showPostButton = false,
            customAccentEnabled = false,
            customAccentColor = GlassConfig.DEFAULT_ACCENT,
            showChannel = false,
            backdropCapture = true,
            nativeBlur = false,
            selectedAccent = Prefs.glassSelectedAccent(),
            liquidGlassEnabled = !solid,
            bottomGradientBlurEnabled = false,
            solidBarEnabled = solid,
            outlineEnabled = Prefs.glassOutline(),
            classicNavigation = Prefs.glassClassicNavigation(),
            fullBarSideMarginPercent = Prefs.glassFullBarSideMargin(),
            bottomBarMarginPercent = Prefs.glassBottomBarMargin(),
            wechatRebuildMenu = Prefs.wechatRebuildMenu(),
            wechatDetachedFoldButton = Prefs.wechatDetachedFoldButton(),
            systemDark = false,
        ).normalized("com.tencent.mm")
    }
}
