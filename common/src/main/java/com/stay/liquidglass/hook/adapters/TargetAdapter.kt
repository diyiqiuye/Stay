package com.stay.liquidglass.hook.adapters

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.stay.liquidglass.hook.GlassHostLayout
import com.stay.liquidglass.compat.callbacks.XC_LoadPackage
import com.stay.liquidglass.hook.adapters.wechat.WeChatAdapter
import com.stay.liquidglass.hook.adapters.wechat.targetSpec
import com.stay.liquidglass.hook.NavigationCandidate
import com.stay.liquidglass.targets.TargetSpec
import com.stay.liquidglass.targets.TargetSpecRegistry
import com.stay.liquidglass.targets.HookSignal
import com.stay.liquidglass.config.GlassConfig

internal interface TargetAdapter {
    val reuseExactOpticalWork: Boolean get() = true
    val completeIndicatorRestingHandoff: Boolean get() = true
    fun installBootstrapHooks(param: XC_LoadPackage.LoadPackageParam) {}
    val supportsNativeEnglishLocale: Boolean get() = false
    fun onConfigurationReady(context: Context, param: XC_LoadPackage.LoadPackageParam) {}
    val acceptsVersionedStartupPreferences: Boolean get() = false
    val tiltRefractionStrength: Float get() = com.stay.liquidglass.rendering.PostureGlass.STRENGTH
    val flowingLiquidEnabled: Boolean get() = true
    val liquidMotionEnabled: Boolean get() = flowingLiquidEnabled
    val unifiedDropletPilot: Boolean get() = false
    val directionalRimPilot: Boolean get() = false
    val outerRefractionScale: Float get() = com.stay.liquidglass.rendering.PostureGlass.REFRACTION_SCALE
    val tiltShadowStrength: Float get() = com.stay.liquidglass.rendering.PostureGlass.SHADOW_STRENGTH
    fun barLayout(config: GlassConfig, width: Int, height: Int, density: Float, slots: Int): AdapterBarLayout? = null
    fun isNavigationEntryDisabled(index: Int, slots: Int): Boolean = false
    val key: String
    val menuCornerPercent: Int? get() = null
    val panelHighlightFollowsAllThemes: Boolean get() = false
    val featheredInnerPanelHighlight: Boolean get() = true
    val useBoundedContourSearch: Boolean get() = false
    val ownsNavigationFinding: Boolean get() = false
    val rendersBottomEdgeInPage: Boolean get() = false
    val recheckNavigationBindingOnLayout: Boolean get() = false

    val keepNavigationOverlayOnTop: Boolean get() = false
    val nativeSelectionReliable: Boolean? get() = null
    fun needsContinuousOpticalSurfaceFrames(selectedIndex: Int): Boolean = false
    val sourceIconScale: Float? get() = null
    val sourceTextTranslationDp: Float? get() = null
    val sourceIconTranslationDp: Float? get() = null
    val sourceContentOffsetDp: Float get() = 0f
    val sourceTextSizeSp: Float? get() = null
    val projectedNavigationScale: Float get() = 1f
    val glasmioTabLabels: List<String>? get() = null
    val staticGlasmioArtwork: Boolean get() = false
    val glasmioHostArtwork: Boolean get() = false

    val ownsNavigationDrawing: Boolean get() = false
    val navigationBehindIndicator: Boolean get() = false
    val ownsNavigationTap: Boolean get() = false
    fun isFirstVisitPage(source: ViewGroup, index: Int, slots: Int): Boolean = true
    val managesHostSiblingOrder: Boolean get() = false
    fun navigationHostContainer(content: ViewGroup): ViewGroup = content
    val commitSelectionAfterTap: Boolean get() = false
    val skipNavigationSnapshot: Boolean get() = false
    val stagedNavigationSnapshot: Boolean get() = false
    val ownsNavigationSnapshotCapturePolicy: Boolean get() = false
    val supportsScheduledNavigationSnapshotRefresh: Boolean get() = false
    val navigationSnapshotStableFrames: Int? get() = null
    val navigationSignatureMaxDepth: Int get() = 5
    val redrawSurfaceAfterNavigationCapture: Boolean get() = false
    val usesCommittedSelection: Boolean get() = false
    val reuseSettledCollapseScene: Boolean get() = false
    val usesContentDarkMode: Boolean get() = false
    val forceLightMode: Boolean get() = false
    val ownsHostNativeChrome: Boolean get() = false
    val keepNavigationSourceVisible: Boolean get() = false
    val hostLiftDp: Float? get() = null
    fun hostWidthSlotCount(slots: Int, config: GlassConfig): Int = slots
    val alwaysFullTabWidth: Boolean get() = false
    val useGlasmioContour: Boolean get() = false
    fun compactHostWidth(
        config: GlassConfig, density: Float, height: Int, tabRowWidth: (Int) -> Int,
    ): Int? = null
    val hasPerFrameScene: Boolean get() = false
    val navigationImmersionOverride: Boolean? get() = null
    val repeatImmersionRestoreWhileInactive: Boolean get() = false
    val suppressPlatformElevation: Boolean get() = false
    val contentAncestorMaxDepth: Int? get() = null
    val feedCollapseUsesDwell: Boolean get() = false
    fun pageFeedCollapseEnabled(config: GlassConfig): Boolean? = null
    val feedCollapseUsesStructuralScrollTarget: Boolean get() = false
    val sourceParentVisibilityOnly: Boolean get() = false
    val sourceSwapGraceMs: Long get() = 0L
    val panelShadowBlurDp: Float? get() = null
    val panelShadowAlphaScale: Float get() = 1f
    val synchronousConfigPolling: Boolean get() = false
    val nativeNavigationDrawsInSourceSpace: Boolean get() = false
    val indicatorInnerShadow: Boolean get() = false
    val continuousIndicatorMask: Boolean get() = true
    val indicatorInsetScale: Float get() = 1f
    val indicatorDragVerticalLimitDp: Float get() = 0f
    fun restingIndicatorTintScale(config: com.stay.liquidglass.config.GlassConfig): Float = 1f
    val indicatorCornerSmoothing: Float? get() = com.stay.liquidglass.rendering.BottomBarIndicatorStyle.CURVE
    val themeProbeIntervalMs: Long? get() = null
    val allowRenderNodeRefresh: Boolean get() = false
    val reuseOpticalBlur: Boolean get() = false
    val retainsLiveOpticalBlur: Boolean get() = false
    val keepsBackdropDuringTapTransition: Boolean get() = false
    val captureDuringLiveBackdrop: Boolean get() = true
    val hideRedrawnNavigationSource: Boolean get() = false
    val sourceCenterActionIndex: Int? get() = null
    val sourceDefaultTranslationDp: Float get() = 0f
    val sourceCenterTranslationDp: Float get() = 0f
    val sourceCenterClipRatio: Float get() = 1f
    val preserveNativeColorIndices: Set<Int> get() = emptySet()
    fun scrollStopHideDelayMs(selectedIndex: Int): Long = 1_000L
    val selectionSettleMs: Long get() = 0L
    fun scrollStopHideTab(selectedIndex: Int): Boolean = false
    fun resetScrollStopHideOnOtherTabs(): Boolean = false
    fun isBackPeekTab(selectedIndex: Int): Boolean = false
    fun isBackPeekActivity(activity: Activity): Boolean = false
    val backPeekDurationMs: Long get() = 0L
    val sceneVisibilityAnimation: Boolean
        get() = TargetSpecRegistry.byKey[key]?.sceneVisibilityAnimation == true
    val drawsNavigationInOptics: Boolean
        get() = TargetSpecRegistry.byKey[key]?.drawsNavigationInOptics == true
    val suppressSourceOnHostRebind: Boolean get() = false
    val snapIndicatorToSelectionOnRebind: Boolean get() = false
    val refreshHostGeometryOnRebind: Boolean get() = false
    val glasmioLabelInlineActions: Boolean get() = false
    val accentColor: Int? get() = TargetSpecRegistry.byKey[key]?.glassAccentColor
    val reverseVisualSlotOrder: Boolean get() = false
    val actionOnlyIndices: Set<Int> get() = emptySet()
    val updatesSceneDuringTapTransition: Boolean get() = false
    val floatingPillUsesSharedInsets: Boolean get() = false
    val preserveNativeParentBackground: Boolean get() = false
    val preserveNativeSourceMetrics: Boolean get() = false
    val managesNavigationSourceAppearance: Boolean get() = false
    val foregroundNavigationOverSelection: Boolean get() = false
    val usesNavigationOpticalMix: Boolean get() = false
    val persistentNavigationOpticalMix: Boolean get() = false
    val foregroundUsesRenderedSelectionOutline: Boolean get() = false
    val foregroundRequiresSubmittedIndicatorArtwork: Boolean get() = false
    val usesDetachedDirectSelectionFill: Boolean get() = false
    val defersColdTapUntilMotionSettles: Boolean get() = true
    val supportsInsetTapOutline: Boolean get() = true
    val insetTapArtworkForegroundOnly: Boolean get() = false
    val foregroundMaskInsetDp: Float get() = 1f
    val samplesPanelHighlightInIndicator: Boolean get() = true
    val pressedIndicatorScale: Float? get() = com.stay.liquidglass.rendering.BottomBarIndicatorStyle.PRESS_SCALE
    val indicatorInteractionPolicy: com.stay.liquidglass.rendering.IndicatorInteractionPolicy
        get() = com.stay.liquidglass.rendering.IndicatorInteractionPolicy.EXPANDING
    val concentricIndicatorExpansion: Boolean get() = true
    val concentricIndicatorExpansionGain: Float get() = 1.6f
    val activeIndicatorDispersion: Float get() = 0.40f
    val outerPanelPressScale: Float? get() = null
    val requestedFrameRateMax: Float? get() = null
    val continuousFramePump: Boolean get() = false
    val observeWindowTouches: Boolean get() = false
    fun onWindowTouch(host: View, event: android.view.MotionEvent) = Unit
    val opticalIconBandScale: Float get() = 1f
    val secondaryBlurScale: Float get() = 1f
    fun backdropBlurEffect(radius: Float): android.graphics.RenderEffect =
        com.stay.liquidglass.rendering.NativeBackdropBlur.effect(radius)
    fun liveBackdropTransform(parent: View, host: View, out: android.graphics.Matrix): Boolean = false
    val skipBackdropStableDelay: Boolean get() = false
    val forceCompositorFrames: Boolean get() = false
    val disablePlatformForceDark: Boolean get() = false
    val liveBackdropFramePump: Boolean get() = false
    val refreshOpticsOnBarShow: Boolean get() = false
    val releaseOutlineClipping: Boolean get() = false
    fun hiddenBarTranslationPx(hostHeight: Int, density: Float): Float? = null
    fun sceneExitTranslationPx(hostHeight: Int, density: Float): Float? = null
    val simpleSceneVisibilityAnimation: Boolean get() = false
    val usesOpticalSurfacePipeline: Boolean get() = false
    val keepsOpticalSurfaceDuringBarAnimation: Boolean get() = false
    val retainsOpticalSurfaceWhenBarHidden: Boolean get() = false
    val opticalSurfaceFollowsBarTransform: Boolean get() = true
    val usesDirectOpticalBackdropMode: Boolean get() = false
    val usesNativeOpticalBlur: Boolean get() = false
    val ownsOpticalSurfaceLayout: Boolean get() = false
    val ownsHostLayout: Boolean get() = false
    val opticalSurfaceOverflowDp: Float get() = 32f
    val deferCompanionRemovalOnDetach: Boolean get() = false
    fun opticalSurfaceLayout(
        contentWidth: Int, contentHeight: Int, hostLeft: Int, hostTop: Int,
        hostWidth: Int, hostHeight: Int, overflow: Int,
    ): OpticalSurfaceLayout? = null
    val allowsSystemBackgroundBlur: Boolean get() = true
    val countsOpticalCompositorCopies: Boolean get() = false
    val deferOpticalRenderDuringBarAnimation: Boolean get() = false
    val reuseSurfaceBlurDuringBarAnimation: Boolean get() = false
    val usesContentAlignedOpticalSurface: Boolean get() = false
    val retainsExistingBackdropRenderNode: Boolean get() = false
    fun isOpticalSurfaceTab(selectedIndex: Int): Boolean = false
    val restingOpticalMix: Float? get() = null
    val logNavigationHierarchy: Boolean get() = false
    val clearSourceSelectionSurfaces: Boolean get() = false
    val trackSourceDrawableIdentity: Boolean get() = false
    val trackSourceImageBackgroundIdentity: Boolean get() = false
    val managesNativeTabVisibility: Boolean get() = false
    val honorsBackdropCaptureSetting: Boolean get() = false
    fun normalizeConfig(config: GlassConfig): GlassConfig = config
    fun hostBottomMarginPx(view: View, defaultGap: Int): Int = defaultGap
    fun opticalCaptureGeometry(
        rootWidth: Int, rootHeight: Int, left: Int, top: Int, width: Int, height: Int, padding: Int,
    ): OpticalCaptureGeometry? = null
    fun createNavigationState(context: Context): AppNavigationState? = null
    fun createNavigationState(context: Context, host: com.stay.liquidglass.hook.GlassHostLayout): AppNavigationState? =
        createNavigationState(context)
    fun createNativeChromeController(): AppNativeChromeController? = null
    fun screenReferenceHeight(rootHeight: Int?, displayHeight: Int): Int? = null
    fun drawNavigation(canvas: Canvas, frame: AdapterNavigationFrame) = Unit
    val hasTransientPageVisibility: Boolean get() = false
    val homeOnlyNavigation: Boolean get() = false
    fun navigationSurfaceColor(activity: Activity?, source: View?, dark: Boolean): Int? = null
    val usesShortVideoTint: Boolean get() = false
    fun absoluteBarOpacity(config: GlassConfig): Float? = null
    fun surfaceOpacityScale(config: GlassConfig): Float = 1f
    fun glassSurfaceFillColor(dark: Boolean, selectedIndex: Int, defaultColor: Int): Int = defaultColor
    fun glassSurfaceFillBlendMode(dark: Boolean): android.graphics.BlendMode? = null
    val darkPanelHighlightColor: Int? get() = null
    fun dispatchNavigationTap(source: ViewGroup?, index: Int, slotCount: Int): Boolean = false
    fun configureNavigationInsets(decor: View, enabled: Boolean) = Unit
    fun immersionWasReset(immersiveStub: Any?): Boolean = false
    fun pushedConfig(): GlassConfig? = null
    fun acceptPushedConfig(config: GlassConfig): Boolean = false
    fun findNavigation(root: View, spec: TargetSpec): NavigationCandidate? = null
    fun estimateSlotCount(group: ViewGroup, spec: TargetSpec): Int? = null
    fun adjustNavigationScore(view: ViewGroup, idName: String?, score: Int): Int = score
    fun onNavigationCandidates(candidates: List<NavigationCandidate>) = Unit
    fun suppressNativeBottomChrome(navigation: ViewGroup) = Unit
    fun suppressNativeBottomChrome(host: View, navigation: ViewGroup) =
        suppressNativeBottomChrome(navigation)
    fun suppressNativeBottomChromeOnRebind(navigation: ViewGroup) = Unit
    fun prepareContentForInstall(content: ViewGroup) = Unit
    fun prepareNavigationSource(navigation: ViewGroup, density: Float) = Unit
    fun configureSourceText(view: TextView, config: GlassConfig, density: Float): Boolean = false
    fun configureSourceIcon(view: ImageView, config: GlassConfig, density: Float): Boolean = false
    fun resolveNestedNavigation(navigation: ViewGroup): Pair<ViewGroup, Int>? = null
    fun acceptsNavigationSource(navigation: ViewGroup): Boolean = true
    fun hookSignals(): List<TargetHookSignal> = emptyList()
    fun installHooks(lpparam: XC_LoadPackage.LoadPackageParam, spec: TargetSpec) = Unit
    fun beforeNavigationScan(activity: Activity) = Unit
    fun isBlockingOverlayActivity(activity: Activity): Boolean = false
    fun setBlockingOverlayVisible(visible: Boolean) = Unit
    fun isBlockingOverlayVisible(): Boolean = false
}

internal typealias TargetHookSignal = HookSignal

internal interface AdapterOwnedOverlay

internal data class AdapterBarLayout(
    val mainWidth: Float,
    val actionLeft: Float,
    val actionSize: Float,
    val actionIndex: Int,
    val navigationIndices: List<Int>,
    val actionFillColor: Int? = null,
    val localActionOptics: Boolean = false,
    val localMainOptics: Boolean = false,
    val actionHighlightScale: Float = 1f,
    val actionFillUsesOnlySurfaceOpacity: Boolean = false,
    val collapseProgress: Float = 0f,
    val mainHeight: Float? = null,
    val expandedMainWidth: Float = mainWidth,
    val compactMainWidth: Float = mainWidth,
    val collapsesToIconCircle: Boolean = false,
    val anchoredMainBottom: Float? = null,
    val anchoredActionBottom: Float? = null,
    val mainLeft: Float = 0f,
    val indicatorPressSlots: Int? = null,
) {
    val mainRight: Float get() = mainLeft + mainWidth
    val isSettledMainCircle: Boolean get() = collapsesToIconCircle && collapseProgress >= 1f
    val hidesAllCaptions: Boolean get() = collapsesToIconCircle && collapseProgress >= .5f
    fun mainBottomY(hostHeight: Float): Float = anchoredMainBottom ?: (hostHeight + (mainHeight ?: hostHeight)) / 2f
    fun mainCenterY(hostHeight: Float): Float = mainBottomY(hostHeight) - (mainHeight ?: hostHeight) / 2f
    fun actionBottomY(hostHeight: Float): Float = anchoredActionBottom ?: (hostHeight + actionSize) / 2f
    fun actionCenterY(hostHeight: Float): Float = actionBottomY(hostHeight) - actionSize / 2f
    fun containsAction(hostHeight: Float, x: Float, y: Float): Boolean {
        if (actionSize <= 0f || x < actionLeft || x > actionLeft + actionSize) return false
        val bottom = actionBottomY(hostHeight)
        return y in (bottom - actionSize)..bottom
    }
}

internal data class AdapterNavigationFrame(
    val context: Context,
    val extraScale: Float,
    val slotCount: Int,
    val width: Int,
    val height: Int,
    val slotWidth: Float,
    val density: Float,
    val iconScale: Float,
    val textSize: Float,
    val scaledDensity: Float,
    val selectedIndex: Int,
    val enabledIndices: List<Int>,
    val iconOnly: Boolean,
    val darkGlass: Boolean,
    val accentColor: Int,
    val barLayout: AdapterBarLayout? = null,
    val navigationOpticalMix: Float = 0f,
    val hideSelectedForOptics: Boolean = false,
    val targetKey: String = "",
    val managerEnglishLabels: Boolean = false,
    val detachedDirectSelection: Boolean = false,
    val topBarTabs: com.stay.liquidglass.hook.topbar.TopBarTabLayout? = null,
    val feedCollapseActive: Boolean = false,
    val drawSelectedArtworkDirectly: Boolean = false,
    val glasmio: Boolean = false,
    val badgeTopLimit: Float = Float.NEGATIVE_INFINITY,
) {
    val glasmioIconPx get() = height * (28f / 58f)

    fun usesSelectedArtwork(index: Int): Boolean =
        hideSelectedForOptics || (drawSelectedArtworkDirectly && index == selectedIndex)

    val feedCollapseLayout get() = barLayout?.takeIf { feedCollapseActive }
    fun labelFraction(index: Int): Float = com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse
        .labelFraction(feedCollapseLayout, index == selectedIndex)
    val artworkSlotWidth get() = com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse
        .artworkSlotWidth(feedCollapseLayout, enabledIndices.size, 4f * density, slotWidth)

    fun beginFeedArtwork(canvas: Canvas, visual: Int, index: Int, centerX: Float): Int =
        com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse.beginArtwork(
            canvas, feedCollapseLayout, visual, enabledIndices.size, index == selectedIndex,
            centerX, height / 2f, artworkSlotWidth, 4f * density,
        )

    inline fun drawFeedArtwork(canvas: Canvas, visual: Int, index: Int, centerX: Float, draw: () -> Unit) {
        if (!feedCollapseActive) { draw(); return }
        val save = beginFeedArtwork(canvas, visual, index, centerX)
        if (save < 0) return
        try { draw() } finally { canvas.restoreToCount(save) }
    }

    fun channelCenter(index: Int): Float =
        topBarTabs?.takeIf { index in 0 until it.size }?.center(index, width, 4f * density)
            ?: 4f * density + (index + .5f) * slotWidth
    fun channelEdge(index: Int): Float =
        topBarTabs?.takeIf { index in 0..it.size }?.edge(index, width, 4f * density)
            ?: 4f * density + index * slotWidth
}

internal fun AdapterNavigationFrame.localizeNavigationLabel(label: String): String =
    if (managerEnglishLabels) NavigationLabelLocalization.localize(targetKey, label) else label

internal data class RetainedNavigationBackdrop(val node: android.graphics.RenderNode, val toScreen: android.graphics.Matrix)

internal data class AppVideoBackdrop(
    val bitmap: android.graphics.Bitmap,
    val surfaceLeft: Int,
    val surfaceTop: Int,
    val surfaceWidth: Int,
    val surfaceHeight: Int,
    val epoch: Int,
)

internal data class NavigationCaptureLabels(
    val labels: List<TextView>,
    val retryDelayMs: Long = 0L,
)

internal data class OpticalCaptureGeometry(
    val sourceRect: android.graphics.Rect,
    val targetWidth: Int,
    val targetHeight: Int,
    val barSource: android.graphics.Rect,
)

internal data class OpticalSurfaceLayout(
    val width: Int, val height: Int, val left: Int, val top: Int,
    val right: Int, val bottom: Int, val gravity: Int,
)

internal interface NavigationColorSource {
    val navigationColors: NavigationColors?
}

internal data class NavigationColors(val panel: Int, val indicator: Int) {
    fun panelFill(configured: Int): Int =
        (panel and 0x00ffffff) or (configured and 0xff000000.toInt())

    fun indicatorFill(configured: Int, fraction: Float): Int {
        val alpha = Math.round((configured ushr 24) * fraction.coerceIn(0f, 1f))
        return (indicator and 0x00ffffff) or (alpha shl 24)
    }
}

internal interface AppNavigationState {
    val reserveContactHairline: Boolean get() = false
    val glasmioTabLabels: List<String>? get() = null
    fun glasmioSelectedAccent(): Int? = null
    fun glasmioArtworkNormal(index: Int, dark: Boolean): Int? = null
    fun glasmioArtworkAccent(index: Int, dark: Boolean): Int? = glasmioSelectedAccent()
    fun glasmioArtworkKey(): Any? = null
    fun drawGlasmioFoldArtwork(canvas: Canvas) = Unit
    val tracksGlasmioIconCenters: Boolean get() = false
    fun onGlasmioIconCenter(index: Int, x: Float, y: Float) = Unit
    fun isNavigationEntryAvailable(index: Int): Boolean? = null
    fun indicatorHorizontalGeometry(center: Float, width: Float): Pair<Float, Float>? = null
    fun uniformSlotTouchX(x: Float, hostWidth: Int, padding: Float): Float = x
    fun actionButtonPressProgress(): Float = 0f
    fun animatedBarLayout(base: AdapterBarLayout?, width: Int, height: Int): AdapterBarLayout? = base
    fun selectionVisibilityAlpha(): Float = 1f
    val ownsFeedCollapseGeometry: Boolean get() = false
    fun animatedPanelCornerExtent(): Float? = null
    fun panelCornerReferenceExtentPx(): Float? = null
    fun feedCollapseDwellPage(host: GlassHostLayout): Any? = null
    fun feedCollapsePage(host: GlassHostLayout): com.stay.liquidglass.hook.navigation.FeedCollapsePage? = null
    fun feedCollapseGestureScene(): View? = null
    fun feedCollapseCompactLabelWidth(scaledDensity: Float, english: Boolean): Float? = null
    fun feedCircleArtworkReady(): Boolean = true
    fun hostPanelWidth(defaultWidth: Int): Int = defaultWidth
    fun hostPanelHeight(defaultHeight: Int): Int = defaultHeight
    fun interceptNavigationTouch(host: View, event: android.view.MotionEvent): Boolean? = null
    val allowsSoftwareBackdropCapture: Boolean get() = true
    fun needsFreshSoftwareBackdrop(): Boolean = false
    fun onSoftwareBackdropRecorded() = Unit
    fun onHostFrame(host: View) = Unit
    fun firstVisitPresentation(host: View): com.stay.liquidglass.rendering.FirstVisitPresentation? = null
    fun onContentScroll() = Unit
    fun onNavigationTabSwitched(index: Int, slotCount: Int, now: Long) = Unit
    fun contentMotionHoldUntil(): Long = 0L
    fun onNavigationSelectionRequested(index: Int, slotCount: Int, now: Long): Boolean = false
    fun acceptNativeNavigationSelection(index: Int, now: Long): Boolean? = null
    fun followingNativeNavigationAnimation(now: Long): Boolean = false
    fun pendingNativeNavigationTarget(now: Long): Int? = null
    val readyForDrawing: Boolean get() = true
    val blocksBackdropSampling: Boolean get() = false
    fun prepare(source: ViewGroup?, schedule: (Long, () -> Unit) -> Unit) = Unit
    fun captureNavigation(source: ViewGroup, target: android.graphics.Bitmap): Boolean = false
    fun acceptCapturedNavigation(source: ViewGroup?, target: android.graphics.Bitmap, selectedIndex: Int): Boolean = true
    fun acceptAndCommitNavigationSnapshot(
        source: ViewGroup?, target: android.graphics.Bitmap, selectedIndex: Int, slotCount: Int,
        commit: (android.graphics.Bitmap) -> Unit,
    ): Boolean? = null
    fun inspectNavigationCaptureLabels(source: ViewGroup, hasSnapshot: Boolean): NavigationCaptureLabels? = null
    fun temporarilyHideNavigationLabels(labels: List<TextView>, selectedIndex: Int): List<Pair<TextView, Int>> = emptyList()
    fun skipNavigationSnapshotCapture(
        source: ViewGroup, snapshot: android.graphics.Bitmap?, touching: Boolean,
        visualAnimating: Boolean, slotCount: Int, now: Long,
    ): Boolean? = null
    fun replaceCapturedVideoSlot(target: android.graphics.Bitmap) = Unit
    fun drawFixedNavigationSlot(canvas: Canvas, index: Int, selectedIndex: Int, dark: Boolean,
                                centerX: Float, centerY: Float, boxSize: Float): Boolean = false
    fun sourceContentOffsetY(index: Int, selectedIndex: Int, hostHeight: Int,
                             transformDy: Float, transformScale: Float): Float? = null
    fun drawAppBadgeOverlay(canvas: Canvas, host: View, contentScale: Float) = Unit
    fun transformNavigationSnapshot(source: ViewGroup, snapshot: android.graphics.Bitmap, slotCount: Int): android.graphics.Bitmap? = null
    fun onNavigationSnapshotReady(snapshot: android.graphics.Bitmap, slotCount: Int) = Unit
    fun drawNavigationSnapshotOverlay(canvas: Canvas, frame: AdapterNavigationFrame,
                                      snapshot: android.graphics.Bitmap?) = Unit
    fun requiresSampledBackdrop(): Boolean = true
    val usesArtworkOnlyIndicatorLens: Boolean get() = false
    fun needsSurfaceBackdrop(): Boolean = false
    fun maintainsCompositorSamplingWithoutSurface(): Boolean = false
    fun allowsOpticalSurfacePipeline(): Boolean = true
    fun preparesOpticalSurfaceForWindowCapture(): Boolean = false
    fun opticalCaptureEpoch(): Long = 0L
    fun opticalSurfaceCopyHandler(): android.os.Handler? = null
    fun scheduleOpticalSurfaceCopy(root: View, copy: () -> Unit): Boolean = false
    fun onOpticalSurfaceCopyCompleted(root: View, nextCopy: () -> Unit) = Unit
    fun overlapsOpticalCopyAndRender(): Boolean = false
    fun deferOpticalCopyRenderToUi(): Boolean = false
    fun directOpticalBackdropActive(): Boolean = false
    fun opticalSurfaceVisibleDuringTransition(hostVisibility: Int, hostAlpha: Float): Boolean? = null
    fun enterDirectOpticalBackdrop(surface: android.view.SurfaceView, pipelineActive: Boolean): Boolean = false
    fun onOpticalSurfaceFrameInvalidated() = Unit
    fun onOpticalSurfacePipelineEnabled(wasActive: Boolean) = Unit
    fun onOpticalBackdropCaptured(barSource: android.graphics.Rect?) = Unit
    fun onOpticalBackdropChanged() = Unit
    fun onOpticalSurfaceFrameRendered(): Boolean = false
    fun onOpticalRendererConfigurationChanged() = Unit
    fun holdDirectBackdropUntilOpticalFrame(liveBackdropActive: Boolean, hasDisplayList: Boolean): Boolean = false
    fun shouldQueueOpticalRenderFromUi(animating: Boolean): Boolean? = null
    fun queueOpticalSurfaceRender(
        handler: android.os.Handler?, active: () -> Boolean, render: () -> Unit,
    ): Boolean = false
    fun syncNativeSurfaceOuterEffect(
        view: View, liquidGlassEnabled: Boolean, width: Int, height: Int, blurRadius: Float,
        cornerRadiusPercent: Float, density: Float, shaderFactory: () -> android.graphics.RuntimeShader?,
    ): Boolean = false
    fun retainBackdropDuringTransition(now: Long): Boolean = false
    fun retainHomeBackdrop(selectedIndex: Int): Boolean = false
    fun deferThemeDetection(now: Long): Boolean = false
    fun needsContinuousHomeFrames(selectedIndex: Int): Boolean = false
    fun pageRequiresScrollStopHide(selectedIndex: Int): Boolean = false
    fun retainNavigationWhenNativeRowHidden(selectedIndex: Int): Boolean = false
    fun retainNavigationWithoutNativeSource(selectedIndex: Int): Boolean =
        retainNavigationWhenNativeRowHidden(selectedIndex)
    fun onBarGesture(phase: Int, host: View) = Unit
    fun suppressNativeChrome(source: ViewGroup?) = Unit
    fun suppressNativeChromeEarly(source: ViewGroup?) = Unit
    fun suppressHostNativeChrome(source: ViewGroup?, root: View, selected: Int) = Unit
    fun drawNativeNavigation(canvas: Canvas, source: ViewGroup, density: Float): Boolean = false
    fun drawNativeNavigation(canvas: Canvas, source: ViewGroup, density: Float, forOptics: Boolean): Boolean =
        drawNativeNavigation(canvas, source, density)
    fun onHostPreDraw(
        host: View, source: ViewGroup?, selected: () -> Int,
        enabled: Boolean, density: Float,
        barHeightPx: Int,
        surfaceColor: () -> Int,
    ) = Unit
    fun updateBackdropRendererMode(host: com.stay.liquidglass.hook.GlassHostLayout): Boolean = false
    fun onHostFocusLost() = Unit
    fun onHostWindowFocusChanged(hasFocus: Boolean) = Unit
    fun onHostDetached() = Unit
    fun onHostPreDrawDuringTapTransition(host: View) = Unit
    fun syncVisibilityCompanion(host: View, selectedIndex: Int): Boolean = false
    fun beforeHostDraw(host: View, source: ViewGroup?): Boolean = true
    fun hostChromeAlpha(host: View, selectedIndex: Int): Float = 1f
    fun drawAdditionalAmbientShadow(canvas: Canvas, dark: Boolean, alphaScale: Float) = Unit
    fun drawsPanelAmbientShadow(): Boolean = true
    fun panelShadowOpacity(): Float = 1f
    fun drawPanelEdgeGlow(canvas: Canvas, path: android.graphics.Path, density: Float) = Unit
    fun drawSampledBackdrop(canvas: Canvas, bitmap: android.graphics.Bitmap,
                            destination: android.graphics.RectF, paint: android.graphics.Paint): Boolean = false
    fun reuseOuterBackdropForSurface(surfaceActive: Boolean): Boolean = false
    fun outerBackdropNeedsRecord(
        backdrop: android.graphics.Bitmap?, width: Int, height: Int, hasDisplayList: Boolean,
    ): Boolean? = null
    fun onOuterBackdropRecorded(backdrop: android.graphics.Bitmap?, width: Int, height: Int) = Unit
    fun reuseCombinedIndicatorScene(surfaceActive: Boolean): Boolean = false
    val retainsIndicatorReturnLayers: Boolean get() = false
    fun combinedIndicatorSceneNeedsRecord(
        backdrop: android.graphics.Bitmap?, navigation: android.graphics.Bitmap?, signature: Long,
        width: Int, height: Int, dark: Boolean, hasDisplayList: Boolean,
    ): Boolean? = null
    fun onCombinedIndicatorSceneRecorded(
        backdrop: android.graphics.Bitmap?, navigation: android.graphics.Bitmap?, signature: Long,
        width: Int, height: Int, dark: Boolean,
    ) = Unit
    fun drawHiddenTabsInIndicatorScene(hybridBackdrop: Boolean): Boolean? = null
    fun indicatorUsesPanelBackdrop(): Boolean = true
    val persistentRestingIndicatorFill: Boolean get() = true
    val retainHiddenSourceFillWhileExpanded: Boolean get() = true
    fun includeNavigationInIndicatorScene(surfaceActive: Boolean): Boolean? = null
    fun opticalBlurNodeNeedsRecord(
        prepared: Boolean, backdrop: android.graphics.Bitmap?, width: Int, height: Int,
        effect: android.graphics.RenderEffect?,
    ): Boolean? = null
    fun onOpticalBlurNodeRecorded(
        backdrop: android.graphics.Bitmap?, width: Int, height: Int,
        effect: android.graphics.RenderEffect?,
    ) = Unit
    fun emptyGlasmioSceneColor(dark: Boolean): Int? = null
    fun skipLiveBackdrop(selectedIndex: Int): Boolean = false
    fun canReuseLiveBackdrop(selectedIndex: Int): Boolean = false
    fun forceLiveBackdropFrame(selectedIndex: Int): Boolean = false
    fun onLiveBackdropRecorded(selectedIndex: Int) = Unit
    fun beginOverlayTouch(host: View, event: android.view.MotionEvent): Boolean = false
    fun hasActiveOverlayTouch(): Boolean = false
    fun forwardOverlayTouch(host: View, event: android.view.MotionEvent) = Unit
    fun clearOverlayTouch() = Unit
    fun navigationBarGeometry(): android.graphics.RectF? = null
    fun allowsHostTouch(): Boolean = true
    fun setNativeBarTouchable(view: View?, touchable: Boolean): Boolean = false
    fun onHostTouchDown(host: View, selectedIndex: Int) = Unit
    val pauseBackdropDuringBarExit: Boolean get() = false
    fun pauseBackdropWork(host: View): Boolean = false
    fun focusedOpticalWindow(host: View): View? = null
    fun pauseOpticalSurfaceProbe(): Boolean = false
    fun drawsNavigationContent(): Boolean = true

    fun navigationOpticalMixEnabled(): Boolean = true

    fun surfaceTintFraction(): Float = 1f
    val appliesPageTintToSolidFill: Boolean get() = false
    fun drawsSelectionFillOnly(): Boolean = false
    fun selectionOpticalFraction(): Float = 1f
    fun clipsSampledNavigationToIndicator(): Boolean = false
    fun suppressRedrawnSource(): Boolean? = null
    fun forceDarkMode(selectedIndex: Int): Boolean? = null
    fun resolveAutoDarkMode(host: View): Boolean? = null
    fun resolveBackdropScene(host: View): View? = null
    fun glasmioTextureRoot(host: View): View? = null
    val suppliesRetainedNavigationBackdrop: Boolean get() = false
    fun retainedNavigationBackdrop(): RetainedNavigationBackdrop? = null
    val backdropSceneViewsAreDescendants: Boolean get() = false
    fun backdropSceneViews(content: ViewGroup, hostIndex: Int): List<View>? = null
    fun enforceContentClipping() = Unit
    fun refreshNavigationSource(host: View): Boolean = false
    fun backdropSceneBaseColor(scene: View, fallback: Int): Int = android.graphics.Color.TRANSPARENT
    fun resolveSelectedIndex(source: ViewGroup?, slotCount: Int): Int? = null
    fun confirmCommittedSelection(source: ViewGroup?, slotCount: Int): Int? = null
    fun adjustFloatingActions(host: View, source: ViewGroup?) = Unit
    fun draw(canvas: Canvas, frame: AdapterNavigationFrame) = Unit
    fun logDiagnostic(message: String) = Unit
    fun requestVideoBackdrop(host: View, pageAllowed: Boolean) = Unit
    val hasVideoScene: Boolean get() = videoBackdrop() != null
    fun videoBackdrop(): AppVideoBackdrop? = null
    fun drawForeground(canvas: Canvas, frame: AdapterNavigationFrame, selectionPath: android.graphics.Path, drawSource: () -> Unit): Boolean = false
    fun drawSelectionBackdrop(canvas: Canvas, path: android.graphics.Path, selectedIndex: Int,
                              drawContent: () -> Unit): Boolean = false
    fun performTap(host: View, source: ViewGroup?, index: Int, slotCount: Int): Boolean = false
    fun dispatchNativeNavigationTap(
        host: com.stay.liquidglass.hook.GlassHostLayout, source: ViewGroup?, index: Int, slotCount: Int,
    ): Boolean = false
    fun onTapSucceeded(requestRefresh: (Long) -> Unit) = Unit
    fun pageAllowsNavigation(root: View?): Boolean? = null
    fun hostPageAllowsNavigation(host: com.stay.liquidglass.hook.GlassHostLayout, root: View?): Boolean? =
        pageAllowsNavigation(root)
    fun skipNavigationExitAnimation(root: View?): Boolean = false
    fun consumeImmediateNavigationEntrance(root: View?): Boolean = false
    fun forceNavigationBarImmersed(host: com.stay.liquidglass.hook.GlassHostLayout): Boolean? = null
    fun handleSystemBack(host: View): Boolean = false
    fun transientPageAllowsNavigation(activity: Activity?): Boolean = true
    fun dispose() = Unit
}


internal interface AppNativeChromeController {
    fun update(host: View, source: ViewGroup?)
}

internal object TargetAdapterRegistry {
    private val wechat: TargetAdapter = WeChatAdapter

    fun forSpec(spec: TargetSpec): TargetAdapter? = wechat.takeIf { spec.key == wechat.key }

    fun forKey(key: String): TargetAdapter? = wechat.takeIf { key == wechat.key }

    fun forPackage(packageName: String): TargetAdapter? =
        wechat.takeIf { packageName == targetSpec.packageName }
}

internal object AdapterNavigationSearch {
    fun findFirst(root: View, predicate: (ViewGroup) -> Boolean): ViewGroup? {
        val stack = ArrayDeque<Pair<View, Int>>()
        stack += root to 0
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 4_000) {
            val (view, depth) = stack.removeLast()
            if (view is ViewGroup && depth <= 14 && predicate(view)) return view
            if (view is ViewGroup && depth < 16) {
                for (index in view.childCount - 1 downTo 0) {
                    stack += view.getChildAt(index) to (depth + 1)
                }
            }
        }
        return null
    }

    fun resourceEntryName(view: View): String? = runCatching {
        if (view.id == View.NO_ID) null else view.resources.getResourceEntryName(view.id)
    }.getOrNull()
}



