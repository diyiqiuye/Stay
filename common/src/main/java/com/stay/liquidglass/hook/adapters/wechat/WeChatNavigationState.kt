package com.stay.liquidglass.hook.adapters.wechat

import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import com.stay.liquidglass.hook.adapters.AppNavigationState
import com.stay.liquidglass.hook.adapters.AdapterBarLayout
import kotlin.math.roundToInt

internal class WeChatNavigationState : AppNavigationState {
    override val persistentRestingIndicatorFill = true
    override val retainHiddenSourceFillWhileExpanded = false
    private val tabsRenderer = WeChatTabsRenderer()
    private val sceneResume = WeChatGlassSceneResume()
    private var managerEnglishLabels = false
    private var selectedArtwork = false
    private var artworkDark = false
    private var artworkHost = java.lang.ref.WeakReference<com.stay.liquidglass.hook.GlassHostLayout>(null)

    override fun includeNavigationInIndicatorScene(surfaceActive: Boolean): Boolean = true

    override fun drawForeground(canvas: Canvas, frame: com.stay.liquidglass.hook.adapters.AdapterNavigationFrame,
        selectionPath: android.graphics.Path, drawSource: () -> Unit): Boolean {
        artworkDark = frame.darkGlass
        selectedArtwork = false
        if (selectionPath.isEmpty) { drawSource(); return true }
        val host = artworkHost.get()
        val opticalMix = if (canvas.isHardwareAccelerated && host?.hasUsableBackdrop() == true &&
            host.config.backdropCapture && !host.config.solidBarEnabled) frame.navigationOpticalMix else 0f
        val outside = canvas.save()
        try {
            canvas.clipOutPath(selectionPath)
            drawSource()
        } finally { canvas.restoreToCount(outside) }
        if (opticalMix < 1f) {
            val inside = canvas.save()
            try {
                selectedArtwork = true
                canvas.clipPath(selectionPath)
                if (opticalMix > 0f) canvas.saveLayerAlpha(0f, 0f, frame.width.toFloat(), frame.height.toFloat(),
                    ((1f - opticalMix) * 255f).toInt())
                drawSource()
            } finally {
                selectedArtwork = false
                canvas.restoreToCount(inside)
            }
        }
        return true
    }
    private val frostController = WeChatNativeFrostController()
    private val miniProgramDetector = WeChatMiniProgramDetector()
    private val foldController = WeChatFoldController()

    override fun animatedBarLayout(base: AdapterBarLayout?, width: Int, height: Int): AdapterBarLayout? =
        foldController.layout(width, height) ?: base
    private val contentTargetProbe = WeChatContentTargetProbe()
    private val veilController = WeChatVeilController()
    private val visualOrchestrator = WeChatVisualOrchestrator()
    private val contactsEndLayout = WeChatContactsEndLayout()
    private val recentDrawerDetector = WeChatRecentDrawerDetector()
    private var currentNavigationSource: ViewGroup? = null
    private var recentBackdropHeld = false
    private var recordedIndicatorDark: Boolean? = null
    private var recentVisible = false
    private var recentVisibleFraction = 0f
    private var recentGeometryMoving = false
    private var refreshBackdropUntil = 0L
    private var usePanelBackdrop = false

    override fun beforeHostDraw(host: View, source: ViewGroup?): Boolean {
        if (artworkHost.get() !== host) artworkHost = java.lang.ref.WeakReference(host as? com.stay.liquidglass.hook.GlassHostLayout)
        currentNavigationSource = source
        usePanelBackdrop = recentVisible ||
            (host as? com.stay.liquidglass.hook.GlassHostLayout)?.barVisibilityAnimating == true
        return true
    }

    override fun indicatorUsesPanelBackdrop(): Boolean = usePanelBackdrop

    override fun onHostPreDraw(
        host: View, source: ViewGroup?, selected: () -> Int,
        enabled: Boolean, density: Float,
        barHeightPx: Int,
        surfaceColor: () -> Int,
    ) {
        val glass = host as? com.stay.liquidglass.hook.GlassHostLayout
        val config = glass?.config
        glass?.let { sceneResume.update(it, enabled, source?.parent as? View) }
        managerEnglishLabels = config?.localizeNavigationLabels ?: managerEnglishLabels
        currentNavigationSource = source
        val page = selected()
        contactsEndLayout.update(host, source, enabled, density)
        var context = host.context
        while (context is android.content.ContextWrapper && context !is android.app.Activity) {
            context = context.baseContext
        }
        val visibleFraction = recentDrawerDetector.visibleHeightFraction(context as? android.app.Activity)
        recentBackdropHeld = visibleFraction >= 0.02f
        val open = visibleFraction >= 0.25f
        recentGeometryMoving = visibleFraction != recentVisibleFraction
        recentVisibleFraction = visibleFraction
        val now = android.os.SystemClock.uptimeMillis()
        if (open != recentVisible) {
            recentVisible = open
            refreshBackdropUntil = now + 800L
        }
        if (now < refreshBackdropUntil && host.isShown) host.postInvalidateOnAnimation()
        glass?.let { foldController.adjust(it, page, density, recentVisible) }
        visualOrchestrator.update(
            host, source, selected, enabled, density,
            foldController, contentTargetProbe, veilController, surfaceColor,
        )
    }

    override fun syncVisibilityCompanion(host: View, selectedIndex: Int): Boolean {
        if (host is com.stay.liquidglass.hook.GlassHostLayout) foldController.syncHost(host)
        return false
    }

    override fun onHostFocusLost() {
        HomeQuickPanel.dismissImmediate()
        foldController.restoreAllWeChatFoldBarTranslations()
        foldController.weChatFoldBarTarget = null
        foldController.weChatFoldBarTouchProxy?.hideWithHost()
    }

    override fun onHostWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) artworkHost.get()?.let(sceneResume::wake) else sceneResume.suspend()
    }

    override fun onHostDetached() {
        sceneResume.suspend()
        contactsEndLayout.clear()
        foldController.dispose()
        contentTargetProbe.clear()
        veilController.clearContacts()
        veilController.clearChatList()
        veilController.clearNavigationBlend()
    }

    override fun transientPageAllowsNavigation(activity: android.app.Activity?): Boolean =
        !recentDrawerDetector.isVisible(activity) && !miniProgramDetector.isVisible(activity)

    override fun deferThemeDetection(now: Long): Boolean = recentBackdropHeld
    override fun forceDarkMode(selectedIndex: Int): Boolean? =
        if (recentBackdropHeld) recordedIndicatorDark else null

    override fun forceLiveBackdropFrame(selectedIndex: Int): Boolean =
        recentGeometryMoving || android.os.SystemClock.uptimeMillis() < refreshBackdropUntil


    private var combinedRecordWidth = -1
    private var combinedRecordHeight = -1
    private var combinedRecordDark = false
    private var combinedRecordSignature = Long.MIN_VALUE
    private var combinedRecordBackdrop = 0
    private var combinedRecordNavigation = 0

    override fun reuseCombinedIndicatorScene(surfaceActive: Boolean): Boolean = true
    override fun combinedIndicatorSceneNeedsRecord(
        backdrop: android.graphics.Bitmap?, navigation: android.graphics.Bitmap?, signature: Long,
        width: Int, height: Int, dark: Boolean, hasDisplayList: Boolean,
    ): Boolean {
        if (!hasDisplayList) return true
        return width != combinedRecordWidth || height != combinedRecordHeight || dark != combinedRecordDark ||
            signature != combinedRecordSignature ||
            (backdrop?.let(System::identityHashCode) ?: 0) != combinedRecordBackdrop ||
            (navigation?.let(System::identityHashCode) ?: 0) != combinedRecordNavigation
    }

    override fun onCombinedIndicatorSceneRecorded(
        backdrop: android.graphics.Bitmap?, navigation: android.graphics.Bitmap?, signature: Long,
        width: Int, height: Int, dark: Boolean,
    ) {
        if (!recentBackdropHeld) recordedIndicatorDark = dark
        combinedRecordWidth = width
        combinedRecordHeight = height
        combinedRecordDark = dark
        combinedRecordSignature = signature
        combinedRecordBackdrop = backdrop?.let(System::identityHashCode) ?: 0
        combinedRecordNavigation = navigation?.let(System::identityHashCode) ?: 0
    }
    override fun suppressHostNativeChrome(source: ViewGroup?, root: View, selected: Int) {
        frostController.suppress(source, root, selected)
    }

    override fun drawNativeNavigation(canvas: Canvas, source: ViewGroup, density: Float): Boolean {
        tabsRenderer.draw(canvas, source, density, selectedArtwork = selectedArtwork, dark = artworkDark,
            managerEnglishLabels = managerEnglishLabels,
            iconOnly = artworkHost.get()?.config?.let { it.bottomBarIconOnly || it.iconOnly } == true)
        return true
    }

    override fun drawNativeNavigation(canvas: Canvas, source: ViewGroup, density: Float, forOptics: Boolean): Boolean {
        tabsRenderer.draw(canvas, source, density, selectedArtwork = forOptics || selectedArtwork, dark = artworkDark,
            managerEnglishLabels = managerEnglishLabels,
            iconOnly = artworkHost.get()?.config?.let { it.bottomBarIconOnly || it.iconOnly } == true)
        return true
    }

    override fun draw(canvas: Canvas, frame: com.stay.liquidglass.hook.adapters.AdapterNavigationFrame) {
        managerEnglishLabels = frame.managerEnglishLabels
        val source = currentNavigationSource ?: return
        canvas.save()
        val mainWidth = if (frame.glasmio) frame.width.toFloat()
            else frame.barLayout?.mainWidth ?: frame.width.toFloat()
        val inset = if (frame.glasmio) 4f * frame.density else 0f
        canvas.translate((frame.barLayout?.mainLeft ?: 0f) + inset, 0f)
        canvas.scale(frame.extraScale, frame.extraScale, mainWidth / 2f, frame.height / 2f)
        tabsRenderer.draw(canvas, source, frame.density, frame.iconScale * 1.15f,
            frame.hideSelectedForOptics || selectedArtwork, frame.darkGlass, frame.managerEnglishLabels,
            iconOnly = frame.iconOnly, hostHeight = frame.height.toFloat(), hostWidth = (mainWidth - 2f * inset).roundToInt(),
            iconPixels = if (frame.glasmio) frame.glasmioIconPx else null)
        canvas.restore()
    }
}
