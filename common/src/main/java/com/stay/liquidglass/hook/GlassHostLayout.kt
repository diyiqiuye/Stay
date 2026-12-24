package com.stay.liquidglass.hook

import com.stay.liquidglass.hook.adapters.xhs.glasmio.GlasmioColdRequest
import com.stay.liquidglass.rendering.setFloatUniformExact
import com.stay.liquidglass.hook.setBottomBarSquircle as buildCanonicalSquircle
import com.stay.liquidglass.hook.adapters.setGlasmioContour
import com.stay.liquidglass.rendering.InsetIndicatorOutline


import android.animation.Animator

import android.animation.AnimatorListenerAdapter

import android.animation.TimeInterpolator

import android.animation.ValueAnimator

import android.app.Activity

import android.content.Context

import android.content.ContextWrapper

import android.content.res.Configuration

import android.graphics.Bitmap

import android.graphics.BitmapFactory

import android.graphics.BlendMode

import android.graphics.BlendModeColorFilter

import android.graphics.Canvas

import android.graphics.Color

import android.graphics.ColorMatrix

import android.graphics.ColorMatrixColorFilter

import android.graphics.LinearGradient

import android.graphics.Paint

import android.graphics.Path

import android.graphics.PixelFormat

import android.graphics.PorterDuff

import android.graphics.PorterDuffXfermode

import android.graphics.RadialGradient

import android.graphics.Rect

import android.graphics.RectF

import android.graphics.RenderEffect

import android.graphics.RenderNode

import android.graphics.RuntimeShader

import android.graphics.Shader

import android.graphics.Typeface

import android.graphics.drawable.ColorDrawable

import android.graphics.drawable.GradientDrawable

import android.graphics.drawable.Drawable

import android.hardware.Sensor

import android.hardware.SensorEvent

import android.hardware.SensorEventListener

import android.hardware.SensorManager

import java.lang.ref.WeakReference

import android.os.Handler


import android.os.Build

import android.os.Looper

import android.os.SystemClock

import android.util.Log

import android.util.TypedValue

import android.view.Choreographer

import android.view.MotionEvent


import android.view.Surface
import android.view.SurfaceControl

import android.view.SurfaceHolder

import android.view.SurfaceView
import com.stay.liquidglass.hook.glasmio.SurfaceSafeScene


import android.view.View

import android.view.ViewGroup
import com.stay.liquidglass.hook.adapters.AdapterNavigationFrame
import com.stay.liquidglass.hook.adapters.AppNavigationState
import com.stay.liquidglass.hook.adapters.NavigationLabelLocalization
import com.stay.liquidglass.hook.adapters.TargetAdapterRegistry
import com.stay.liquidglass.hook.adapters.AdapterOwnedOverlay

import android.view.ViewConfiguration

import android.view.ViewOutlineProvider

import android.view.ViewTreeObserver

import android.view.WindowInsets

import android.view.animation.PathInterpolator

import android.widget.FrameLayout

import android.widget.ImageView

import android.widget.RelativeLayout

import android.widget.SeekBar

import android.widget.TextView


import androidx.graphics.shapes.CornerRounding

import androidx.graphics.shapes.RoundedPolygon

import androidx.graphics.shapes.toPath
import androidx.graphics.shapes.transformed

import com.stay.liquidglass.compat.XposedBridge

import com.stay.liquidglass.compat.XposedHelpers

import com.stay.liquidglass.compat.XC_MethodHook

import com.stay.liquidglass.config.GlassConfig

import kotlin.math.abs

import kotlin.math.ceil

import kotlin.math.cos

import kotlin.math.floor

import kotlin.math.max

import kotlin.math.min

import kotlin.math.roundToInt

import kotlin.math.sin

import kotlin.math.sqrt











private val extendedCornerPaths = android.util.LruCache<List<Float>, Path>(12)

private inline fun <T> traceOutlineStage(enabled: Boolean, name: String, block: () -> T): T {
    if (!enabled) return block()
    android.os.Trace.beginSection(name)
    return try { block() } finally { android.os.Trace.endSection() }
}

internal class SquircleReference {
    private var side = Float.NaN
    private var radius = Float.NaN
    private var polygon: RoundedPolygon? = null
    private val bounds = RectF()
    private val matrix = android.graphics.Matrix()

    fun transformed(size: Float, cornerRadius: Float, rect: RectF): RoundedPolygon {
        val existing = polygon
        val inner = if (existing != null && side == size && radius == cornerRadius) existing else {
            val next = RoundedPolygon(
                vertices = floatArrayOf(0f, 0f, size, 0f, size, size, 0f, size),
                rounding = CornerRounding(cornerRadius, 1f),
                centerX = size / 2f, centerY = size / 2f,
            )
            next.toPath().computeBounds(bounds, true)
            side = size
            radius = cornerRadius
            polygon = next
            next
        }
        matrix.setRectToRect(bounds, rect, android.graphics.Matrix.ScaleToFit.FILL)
        return inner.transformed(matrix)
    }
}

internal fun checkFixedOutlinePairing(rect: RectF, radius: Float): String {
    val side = min(rect.width(), rect.height())
    val r = radius.coerceIn(0f, side / 2f)
    val source = RoundedPolygon(
        vertices = floatArrayOf(rect.left, rect.top, rect.right, rect.top,
            rect.right, rect.bottom, rect.left, rect.bottom),
        rounding = CornerRounding(r, 1f), centerX = rect.centerX(), centerY = rect.centerY(),
    )
    val target = SquircleReference().transformed(side, r, rect)
    val progress = (-com.stay.liquidglass.rendering.BottomBarIndicatorStyle.CURVE - 1f).coerceIn(0f, 1f)
    val expected = androidx.graphics.shapes.Morph(source, target).asCubics(progress)
    if (source.cubics.size != target.cubics.size || source.cubics.size != expected.size)
        return "segments:${source.cubics.size}/${target.cubics.size}->${expected.size}"
    fun coordinates(c: androidx.graphics.shapes.Cubic) = floatArrayOf(
        c.anchor0X, c.anchor0Y, c.control0X, c.control0Y,
        c.control1X, c.control1Y, c.anchor1X, c.anchor1Y,
    )
    for (shift in target.cubics.indices) {
        if (expected.indices.all { i ->
            val a = coordinates(source.cubics[i])
            val b = coordinates(target.cubics[(i + shift) % expected.size])
            val e = coordinates(expected[i])
            a.indices.all { j -> (a[j] + (b[j] - a[j]) * progress).toBits() == e[j].toBits() }
        }) return "equal"
    }
    return "controlPoints"
}

internal fun Path.setBottomBarSquircle(
    rect: RectF, radius: Float, smoothing: Float = 0.5f, reference: SquircleReference? = null,
    useSharedCache: Boolean = true,
    traceStages: Boolean = false,
) {

    reset()

    if (rect.isEmpty) return

    val strength = smoothing.coerceIn(-2f, 1f)

    val cornerRadius = max(0f, radius).coerceAtMost(min(rect.width(), rect.height()) * 0.5f)

    if (cornerRadius <= 0f) {

        addRect(rect, Path.Direction.CW)

        return

    }

    if (strength < 0f) {
        val extendedKey = if (strength < -1f && useSharedCache)
            listOf(rect.left, rect.top, rect.right, rect.bottom, cornerRadius, strength) else null
        extendedKey?.let { key ->
            extendedCornerPaths.get(key)?.let { cached -> set(cached); return }
        }





        val measure = traceStages && false && android.os.Trace.isEnabled()
        val continuous = traceOutlineStage(measure, "LiquidTab.Outline.Source") { RoundedPolygon(

            vertices = floatArrayOf(

                rect.left, rect.top,

                rect.right, rect.top,

                rect.right, rect.bottom,

                rect.left, rect.bottom,

            ),

            rounding = CornerRounding(cornerRadius, (-strength).coerceAtMost(1f)),

            centerX = rect.centerX(),

            centerY = rect.centerY(),

        ) }
        if (strength < -1f) {
            val side = min(rect.width(), rect.height())
            val target = traceOutlineStage(measure, "LiquidTab.Outline.Target") {
            reference?.transformed(side, cornerRadius, rect) ?: run {
            val inner = RoundedPolygon(
                vertices = floatArrayOf(0f, 0f, side, 0f, side, side, 0f, side),
                rounding = CornerRounding(cornerRadius, 1f),
                centerX = side / 2f, centerY = side / 2f,
            )
            val innerBounds = RectF()
            inner.toPath().computeBounds(innerBounds, true)
            val boundsMatrix = android.graphics.Matrix().apply {
                setRectToRect(innerBounds, rect, android.graphics.Matrix.ScaleToFit.FILL)
            }
            inner.transformed(boundsMatrix)
            }
            }
            val morph = traceOutlineStage(measure, "LiquidTab.Outline.Match") {
                androidx.graphics.shapes.Morph(continuous, target)
            }
            traceOutlineStage(measure, "LiquidTab.Outline.Write") {
                morph.toPath(progress = (-strength - 1f).coerceIn(0f, 1f), path = this)
            }
            extendedKey?.let { extendedCornerPaths.put(it, Path(this)) }
        } else {
            continuous.toPath(this)
        }

        return

    }

    val extent = max(0f, radius * (1f + 0.2f * strength))

        .coerceAtMost(min(rect.width(), rect.height()) * 0.5f)

    if (extent <= 0f) {

        addRect(rect, Path.Direction.CW)

        return

    }



    val controlRatio = 0.448f - 0.182f * strength

    val control = extent * controlRatio

    moveTo(rect.left + extent, rect.top)

    lineTo(rect.right - extent, rect.top)

    cubicTo(rect.right - control, rect.top, rect.right, rect.top + control, rect.right, rect.top + extent)

    lineTo(rect.right, rect.bottom - extent)

    cubicTo(rect.right, rect.bottom - control, rect.right - control, rect.bottom, rect.right - extent, rect.bottom)

    lineTo(rect.left + extent, rect.bottom)

    cubicTo(rect.left + control, rect.bottom, rect.left, rect.bottom - control, rect.left, rect.bottom - extent)

    lineTo(rect.left, rect.top + extent)

    cubicTo(rect.left, rect.top + control, rect.left + control, rect.top, rect.left + extent, rect.top)

    close()

}



internal fun android.graphics.drawable.Drawable.toBitmapSafely(w: Int, h: Int): Bitmap? {

    if (w <= 0 || h <= 0) return null

    return runCatching {

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        val canvas = Canvas(bmp)

        val oldBounds = bounds

        setBounds(0, 0, w, h)

        try {

            draw(canvas)

        } finally {

            bounds = oldBounds

        }

        bmp

    }.getOrNull()

}












internal object BloomTiltTracker {


    @Volatile

    var gravityX = 0f

        private set



    @Volatile

    var gravityY = 0f

        private set



    const val GRAVITY_DIR_THRESHOLD_SQ = 0.01f

    private const val SMOOTHING = 0.15f

    private const val INVALIDATE_DELTA_SQ = 0.0007f



    private val clients = java.util.concurrent.CopyOnWriteArrayList<WeakReference<View>>()

    private val rotationMatrix = FloatArray(9)

    private var sensorManager: SensorManager? = null

    private var listener: SensorEventListener? = null

    private var smoothX = 0f

    private var smoothY = 0f

    private var initialized = false
    var refractionX = 0f
        private set
    var refractionY = 0f
        private set
    var refractionZ = 0f
        private set
    private var lastRefractionZ = 0f

    private var lastDirX = 0f

    private var lastDirY = -1f
    private var lastRefractionX = 0f
    private var lastRefractionY = 0f



    fun register(view: View) {

        clients.removeAll { it.get() === view || it.get() == null }

        clients.add(WeakReference(view))

        ensureListening(view)

    }



    fun unregister(view: View) {

        clients.removeAll { it.get() === view || it.get() == null }

        if (clients.isEmpty()) stopListening()

    }



    private fun ensureListening(view: View) {

        if (listener != null) return

        val manager = runCatching {

            view.context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

        }.getOrNull() ?: return

        val rotationSensor = manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

            ?: manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

            ?: return

        val sensorListener = object : SensorEventListener {

            override fun onSensorChanged(event: SensorEvent) {

                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)


                val gx = -rotationMatrix[6]

                val gy = -rotationMatrix[7]
                val gz = -rotationMatrix[8]

                if (!initialized) {

                    smoothX = gx

                    smoothY = gy
                    refractionX = gx
                    refractionY = gy
                    refractionZ = gz

                    initialized = true

                } else {

                    smoothX += (gx - smoothX) * SMOOTHING

                    smoothY += (gy - smoothY) * SMOOTHING
                    refractionX += (gx - refractionX) * 0.55f
                    refractionY += (gy - refractionY) * 0.55f
                    refractionZ += (gz - refractionZ) * 0.55f

                }

                gravityX = smoothX

                gravityY = smoothY

                invalidateTiltedClients()

            }



            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        }

        val registered = runCatching {

            manager.registerListener(sensorListener, rotationSensor, SensorManager.SENSOR_DELAY_GAME)

        }.getOrDefault(false)

        if (!registered) return

        sensorManager = manager

        listener = sensorListener

    }



    private fun stopListening() {

        listener?.let { sensorManager?.unregisterListener(it) }

        sensorManager = null

        listener = null

        initialized = false

    }



    private fun invalidateTiltedClients() {

        val magSq = smoothX * smoothX + smoothY * smoothY

        val dirX: Float

        val dirY: Float

        if (magSq > GRAVITY_DIR_THRESHOLD_SQ) {

            val invMag = 1f / sqrt(magSq)

            dirX = smoothX * invMag

            dirY = smoothY * invMag

        } else {

            dirX = 0f

            dirY = -1f

        }

        val deltaSq = (dirX - lastDirX) * (dirX - lastDirX) + (dirY - lastDirY) * (dirY - lastDirY)

        val directionChanged = deltaSq >= INVALIDATE_DELTA_SQ
        val refractionChanged = (refractionX - lastRefractionX) * (refractionX - lastRefractionX) +
            (refractionY - lastRefractionY) * (refractionY - lastRefractionY) +
            (refractionZ - lastRefractionZ) * (refractionZ - lastRefractionZ) >= 0.00000625f
        if (!directionChanged && !refractionChanged) return
        com.stay.liquidglass.rendering.PostureCompose.update()
        if (refractionChanged) {
            lastRefractionX = refractionX; lastRefractionY = refractionY; lastRefractionZ = refractionZ
        }

        if (directionChanged) lastDirX = dirX

        if (directionChanged) lastDirY = dirY

        for (client in clients) {

            val view = client.get() ?: continue

            if (view.isAttachedToWindow && view.isShown && view.windowVisibility == View.VISIBLE) {

                if (directionChanged || (refractionChanged &&
                    ((view is GlassHostLayout && view.tiltRefractionEnabled) ||
                        com.stay.liquidglass.rendering.PostureGlass.isTracking(view))))
                    view.postInvalidateOnAnimation()

            }

        }

    }

}








class GlassHostLayout internal constructor(

    context: Context,

    rawConfig: GlassConfig,

    private var slotCount: Int,

    nonSelectableIndices: Set<Int> = emptySet(),

    private val nativeSelectionReliable: Boolean = true,

    navigationSource: ViewGroup? = null,

    suppressedOriginalChrome: List<View> = emptyList(),


    sliderEnabled: Boolean = true,

    adapterOverride: com.stay.liquidglass.hook.adapters.TargetAdapter? = null,

    private val primaryNavigationHost: Boolean = false,

    private val ownsNavigationEdge: Boolean = false,
    private val managesWindowNavigationInsets: Boolean = true,
    private val adjustsBottomBarMargins: Boolean = false,
    private val externalNavigationConfig: Boolean = false,

) : FrameLayout(context) {
    private val targetAdapter by lazy(LazyThreadSafetyMode.NONE) {
        adapterOverride ?: TargetAdapterRegistry.forPackage(context.packageName)
    }
    private val followsBottomBarMaterial = adapterOverride == null || externalNavigationConfig
    @Volatile private var topBarTabs: com.stay.liquidglass.hook.topbar.TopBarTabLayout? = null
    internal fun updateTopBarTabs(layout: com.stay.liquidglass.hook.topbar.TopBarTabLayout?) {
        val old = topBarTabs
        if (old === layout || old != null && layout != null && old.sameSlots(layout)) return
        topBarTabs = layout
        invalidate()
    }
    private fun activeTopBarTabs() = topBarTabs?.takeIf { it.size == slotCount }
    private val boundedContourShaders = if (targetAdapter?.useBoundedContourSearch == true)
        java.util.WeakHashMap<RuntimeShader, Long>() else null
    private val boundedContourBounds = if (boundedContourShaders != null)
        com.stay.liquidglass.rendering.ContourSearchBounds() else null
    private var boundedContourRevision = 0L
    private val configuredIndicatorInteractionPolicy = targetAdapter?.indicatorInteractionPolicy
        ?: com.stay.liquidglass.rendering.IndicatorInteractionPolicy.EXPANDING
    private val indicatorInteractionPolicy
        get() = if (followsBottomBarMaterial && !config.liquidGlassEnabled)
            com.stay.liquidglass.rendering.IndicatorInteractionPolicy.FIXED_SIZE
        else configuredIndicatorInteractionPolicy
    private val exactGeometryWork by lazy {
        if (targetAdapter?.reuseExactOpticalWork == true)
            com.stay.liquidglass.rendering.ExactOpticalGeometryCache() else null
    }
    private val exactBloomWork by lazy {
        if (targetAdapter?.reuseExactOpticalWork == true)
            java.util.IdentityHashMap<RuntimeShader, com.stay.liquidglass.rendering.ExactOpticalUniformCache>() else null
    }
    private fun Path.setBottomBarSquircle(rect: RectF, radius: Float, smoothing: Float = 0.5f) {
        if (targetAdapter?.useGlasmioContour == true) return setGlasmioContour(rect, radius)
        val cache = exactGeometryWork
        if (cache == null) buildCanonicalSquircle(rect, radius, smoothing)
        else cache.copyInto(this, rect, radius, smoothing)
    }
    internal val appNavigationState: AppNavigationState? by lazy(LazyThreadSafetyMode.NONE) {
        targetAdapter?.createNavigationState(context, this)
    }
    private val firstVisitPageSwitch by lazy(LazyThreadSafetyMode.NONE) {
        targetAdapter?.takeIf { primaryNavigationHost }?.let { owner ->
            com.stay.liquidglass.rendering.FirstVisitPageSwitch(
                this, owner, { isBarVisualStateAnimating() },
                { actual ->
                    if (actual != null && actual in 0 until slotCount && !isNavigationEntryDisabled(actual)) {
                        selectedIndex = actual
                        dragTarget = visualPositionForNavigationIndex(actual)
                        positionSpring.animateTo(dragTarget)
                    }
                    postInvalidateOnAnimation()
                },
                createPresentation = { appNavigationState?.firstVisitPresentation(this) },
            )
        }
    }
    private val appNativeChromeController by lazy(LazyThreadSafetyMode.NONE) {
        targetAdapter?.createNativeChromeController()
    }




    private var nonSelectableIndices: Set<Int> = nonSelectableIndices + (targetAdapter?.actionOnlyIndices ?: emptySet())

    private var sliderEnabled: Boolean = sliderEnabled


    private fun adapterSurfaceOpacity(color: Int): Int {
        targetAdapter?.absoluteBarOpacity(config)?.let {
            return (color and 0xffffff) or ((255f * it.coerceIn(0f, 1f)).roundToInt() shl 24)
        }
        if (config.shortVideoBarCustom && targetAdapter?.key?.substringBefore('-') == "spotify" && Color.alpha(color) != 0) {
            val alpha = (255f * config.shortVideoBarOpacity * pageTintFraction()).roundToInt().coerceIn(0, 255)
            return (color and 0xffffff) or (alpha shl 24)
        }
        val base = config.withSurfaceOpacity(color)
        val scale = (targetAdapter?.surfaceOpacityScale(config)?.coerceIn(0f, 1f) ?: 1f) * pageTintFraction()
        if (scale == 1f) return base
        return (base and 0x00ffffff) or ((Color.alpha(base) * scale).roundToInt().coerceIn(0, 255) shl 24)
    }

    private val isXhsBottomBar: Boolean
        get() = adjustsBottomBarMargins && followsBottomBarMaterial && targetAdapter?.key == "xhs"
    internal val isGlasmioNavigation: Boolean get() = config.glassmioEnabled && isXhsBottomBar
    internal var xhsChannelGlass = false
    internal var xhsTopAction: View? = null
    private val isXhsTopGlass get() = xhsChannelGlass || xhsTopAction != null

    internal fun dispatchXhsButton(event: MotionEvent): Boolean =
        xhsTopAction != null && useGlasmio && glasmio?.view?.dispatchTouchEvent(event) == true
    private val useGlasmio: Boolean get() = isGlasmioNavigation ||
        (isXhsTopGlass && config.glassmioEnabled && config.liquidGlassEnabled && !config.solidBarEnabled)
    private val usesSharedGlasmio: Boolean get() = !useGlasmio && config.glassmioEnabled &&
        config.liquidGlassEnabled && !config.solidBarEnabled &&
        !com.stay.liquidglass.config.GlassMaterialMode.usesIndependentSettings(context.packageName)
    private var glasmio: com.stay.liquidglass.hook.adapters.xhs.XhsGlasmio? = null

    private var sharedGlass: com.stay.liquidglass.hook.glasmio.GlasmioPanel? = null
    private var sharedPanelVisible = true
    private var sharedSceneUsesRetainedNode = false
    private var sharedTabTouch = false
    internal val glasmioColdRequest = androidx.compose.runtime.mutableStateOf<GlasmioColdRequest?>(null)
    private var requestedGlasmioTab: Int? = null
    private val expireGlasmioRequest = Runnable {
        requestedGlasmioTab = null
        invalidate()
    }
    private var glasmioFirstContent: com.stay.liquidglass.hook.glasmio.GlasmioFirstContent? = null
    private var recordingGlasmioTabs = false
    private var glasmioArtworkLayout: com.stay.liquidglass.hook.adapters.AdapterBarLayout? = null
    private var separateGlasmioLabels = false
    internal fun glasmioBadgeTopLimit(): Float =
        if (!recordingGlasmioTabs) Float.NEGATIVE_INFINITY
        else 6f * density + (if (separateGlasmioLabels) height * .125f else 0f)

    private val textureWindow = IntArray(2)
    private val barWindow = IntArray(2)
    internal fun onGlasmioTextureFrame() {
        if (isShown && windowVisibility == View.VISIBLE) sharedGlass?.refreshTexture()
    }
    private var glasmioArtworkAccent = 0
    internal val sharedNavigation get() = sliderEnabled && slotCount > 1 &&
        (primaryNavigationHost || adjustsBottomBarMargins || followsBottomBarMaterial) && activeTopBarTabs() == null

    private fun updateSharedGlass(panel: com.stay.liquidglass.hook.glasmio.GlasmioPanel) {
        if (width <= 0 || height <= 0) return
        val dark = isDarkGlass()
        panel.setTheme(dark)
        panel.pageTint = pageTintFraction()
        if (sliderEnabled && slotCount > 1) {
            val scale = (targetAdapter?.restingIndicatorTintScale(config) ?: 1f).coerceIn(0f, 1f)
            panel.restingTint = androidx.compose.ui.graphics.Color(indicatorFill(dark, selectedNavigationAccent(), .10f * scale))
        }
        if (sharedNavigation) {
            val layout = adapterBarLayout()
            val color = layout?.actionFillColor?.let {
                if (layout.actionFillUsesOnlySurfaceOpacity) it else androidx.core.graphics.ColorUtils.blendARGB(
                    it, Color.WHITE, .25f * (appNavigationState?.actionButtonPressProgress() ?: 0f))
            }
            val indices = enabledNavigationIndices(layout)
            if (indices.isEmpty()) {
                panel.button()
                return
            }
            val selection = requestedGlasmioTab?.takeIf { it in indices } ?: selectedIndex
            val iconOnly = config.iconOnly || config.bottomBarIconOnly
            val labels = if (iconOnly) emptyList() else {
                val titles = appNavigationState?.glasmioTabLabels ?: targetAdapter?.glasmioTabLabels ?: emptyList()
                if (indices.all { it in nonSelectableIndices || !titles.getOrNull(it).isNullOrBlank() })
                    if (!config.localizeNavigationLabels) titles else titles.map {
                        NavigationLabelLocalization.localize(targetAdapter?.key.orEmpty(), it)
                    }
                else emptyList()
            }
            separateGlasmioLabels = labels.isNotEmpty()
            val sourceLayout = if (layout != null && layout.collapseProgress != 0f)
                baseAdapterBarLayout() else layout
            val artworkInHostCoordinates = targetAdapter?.glasmioHostArtwork == true
            glasmioArtworkLayout = if (artworkInHostCoordinates) null else sourceLayout
            panel.normalTint = appNavigationState?.glasmioArtworkNormal(selectedIndex, dark)?.let { androidx.compose.ui.graphics.Color(it) }
            glasmioArtworkAccent = appNavigationState?.glasmioArtworkAccent(selectedIndex, dark)
                ?: selectedNavigationAccent()
            panel.navigation(layout, sourceLayout, indices, nonSelectableIndices, selection, labels,
                glasmioArtworkAccent,
                config.iconOnly || config.bottomBarIconOnly, color,
                (if (targetAdapter?.usesShortVideoTint == true || config.spotifyBarOpacity != 1f) 1f else targetAdapter?.surfaceOpacityScale(config) ?: 1f) *
                    pageTintFraction(), navigationColors, artworkInHostCoordinates)
        } else if (sliderEnabled && slotCount > 1) {
            val inset = 4f * density
            val slot = (width - 2 * inset) / slotCount
            val center = inset + (indicatorPosition + .5f) * slot
            val adaptive = activeTopBarTabs()?.indicator(center, slot, width, inset)
            val rect = appNavigationState?.indicatorHorizontalGeometry(
                adaptive?.first ?: center, adaptive?.second ?: slot) ?: adaptive
            panel.channel(rect?.first ?: center, rect?.second ?: slot, pressProgress)
        } else {
            val layout = adapterBarLayout()
            val bounds = layout?.takeIf { it.mainWidth > 0f }?.let {
                val bottom = it.mainBottomY(height.toFloat())
                RectF(it.mainLeft, bottom - (it.mainHeight ?: height.toFloat()), it.mainRight, bottom)
            }
            val halfExtent = if (bounds != null) min(bounds.width(), bounds.height()) * .5f
                else min(width, height) * .5f
            val radius = outerCornerRadiusPx().coerceIn(0f, halfExtent)
            panel.button(bounds, radius.takeIf { it < halfExtent }, config.cornerSmoothing,
                if (bounds == null) glasmioSurfaceShape else glasmioMenuShape)
        }
        panel.prepareMaterial()
    }

    private fun recordGlasmioTabs(canvas: Canvas, baseArtwork: RenderNode?) {
        val accent = baseArtwork != null
        recordingGlasmioTabs = true
        drawingHiddenNavigationForOptics = accent && targetAdapter?.usesNavigationOpticalMix == true
        try {
            fun drawSource() {
                if (baseArtwork != null && !drawingHiddenNavigationForOptics &&
                    context.packageName != QQ_PACKAGE && baseArtwork.hasDisplayList()
                ) canvas.drawRenderNode(baseArtwork) else drawNavigationSource(canvas)
            }
            if (accent && targetAdapter?.drawsNavigationInOptics != true &&
                !(context.packageName == QQ_PACKAGE && hasQqStaticIcons())) {
                hiddenTabsTintPaint.colorFilter = BlendModeColorFilter(glasmioArtworkAccent, BlendMode.SRC_IN)
                val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), hiddenTabsTintPaint)
                drawSource()
                canvas.restoreToCount(save)
                appNavigationState?.drawNavigationSnapshotOverlay(canvas, adapterNavigationFrame(1f), navigationSnapshot)
            } else drawSource()
            if (context.packageName == QQ_PACKAGE) drawQqBadgeOverlay(canvas)
        } finally {
            drawingHiddenNavigationForOptics = false
            recordingGlasmioTabs = false
        }
    }

    private fun syncGlasmio() {
        if (isAttachedToWindow && usesSharedGlasmio) {
            com.stay.liquidglass.hook.adapters.xhs.XhsGlassFace.commitBar(config, targetAdapter?.usesShortVideoTint == true,
                sharedNavigation, targetAdapter?.absoluteBarOpacity(config))
            if (sharedGlass == null) {
                glasmioFirstContent = com.stay.liquidglass.hook.glasmio.GlasmioFirstContent()
                sharedGlass = com.stay.liquidglass.hook.glasmio.GlasmioPanel(this, isDarkGlass(), drawScene = scene@{ canvas ->
                    val textureRoot = appNavigationState?.glasmioTextureRoot(this)
                    if (textureRoot != null && canvas.isHardwareAccelerated) {
                        val textureNode = retainedBackdropNodeForAdapter(textureRoot)
                        if (textureNode != null) {
                            textureRoot.getLocationInWindow(textureWindow)
                            getLocationInWindow(barWindow)
                            val checkpoint = canvas.save()
                            canvas.translate((textureWindow[0] - barWindow[0] - textureNode.left).toFloat(),
                                (textureWindow[1] - barWindow[1] - textureNode.top).toFloat())
                            canvas.drawRenderNode(textureNode)
                            canvas.restoreToCount(checkpoint)
                            return@scene
                        }
                    }
                    val padding = backdropPaddingPx().roundToInt().toFloat()
                    val save = canvas.save()
                    canvas.translate(-padding, -padding)
                    val destination = RectF(0f, 0f, width + 2f * padding, height + 2f * padding)
                    val backing = if (hasUsableBackdrop()) null else appNavigationState?.emptyGlasmioSceneColor(isDarkGlass())
                    if (backing != null) canvas.drawColor(backing) else {
                        drawBackdropContent(canvas, destination)
                        val base = appNavigationState?.emptyGlasmioSceneColor(isDarkGlass())
                            ?: if (targetAdapter?.usesShortVideoTint == true || appNavigationState?.hasVideoScene == true) {
                                if (isDarkGlass()) Color.BLACK else Color.WHITE
                            } else liveSceneBackgroundColor(parent as? View ?: this)
                        canvas.drawColor(base, android.graphics.PorterDuff.Mode.DST_OVER)
                    }
                    canvas.restoreToCount(save)
                }, onTabSelected = ::selectSharedGlasmioTab,

                    labelInlineActions = targetAdapter?.glasmioLabelInlineActions == true,
                    onIconCenter = appNavigationState?.let { state ->
                        if (state.tracksGlasmioIconCenters) state::onGlasmioIconCenter else null
                    })
            }
            sharedGlass?.let(::updateSharedGlass)
        } else {
            sharedGlass?.dispose()
            sharedGlass = null
            lastSharedVideo = null
            sharedSceneUsesRetainedNode = false
            clearGlasmioTabRequest()
            sharedTabTouch = false
        }
        if (!useGlasmio) {
            if (sharedGlass == null) coldTapMotionGate?.cancel()
            glasmio?.dispose()
            glasmio = null
        } else if (isAttachedToWindow && glasmio == null) {
            glasmio = com.stay.liquidglass.hook.adapters.xhs.XhsGlasmio(this,
                drawScene = { canvas ->
                    val padding = backdropPaddingPx().roundToInt().toFloat()
                    val saved = canvas.save()
                    canvas.translate(-padding, -padding)
                    drawBackdropContent(canvas, RectF(0f, 0f, width + 2f * padding, height + 2f * padding))
                    canvas.restoreToCount(saved)
                },
                select = ::selectSharedGlasmioTab,
                channel = xhsChannelGlass,
                topAction = xhsTopAction,
            ).apply {
                    expand = {
                        (appNavigationState as? com.stay.liquidglass.hook.adapters.xhs.XhsNavigationState)
                            ?.expandNavigation()
                    }
                    setCollapseProgress((appNavigationState as?
                        com.stay.liquidglass.hook.adapters.xhs.XhsNavigationState)?.collapseProgress ?: 0f)
                }
        }
    }

    private fun packageConfig(raw: GlassConfig): GlassConfig {

        NavigationLabelLocalization.language = raw.managerLanguage
        if (raw.glassmioEnabled && raw.liquidGlassEnabled && !raw.solidBarEnabled && isXhsBottomBar) {
            return GlassConfig(enabled = raw.enabled, glassmioEnabled = true,
                topGradientBlurEnabled = raw.topGradientBlurEnabled,
                bottomGradientBlurEnabled = raw.bottomGradientBlurEnabled,
                feedScrollCollapse = raw.feedScrollCollapse, bottomBarIconOnly = raw.bottomBarIconOnly,
                hiddenMask = raw.hiddenMask, entryOrder = raw.entryOrder,
                detachedPublish = raw.detachedPublish,
                xhsDetachedSearch = raw.xhsDetachedSearch,
                barHeight = raw.glasmioBarHeight,
                glasmioBarHeight = raw.glasmioBarHeight,
                glasmioTransparency = raw.glasmioTransparency,
                glasmioDiffusionFill = raw.glasmioDiffusionFill,
                glasmioBlendWeight = raw.glasmioBlendWeight,
                glasmioDarkRollOff = raw.glasmioDarkRollOff,
                glasmioBlurRadius = raw.glasmioBlurRadius,
                fullBarSideMarginPercent = raw.fullBarSideMarginPercent,
                bottomBarMarginPercent = raw.bottomBarMarginPercent,
                postureEffectsEnabled = false,
                managerLanguage = raw.managerLanguage)
        }
        val normalized = raw.normalized().copy(
            backdropCapture = if (targetAdapter?.honorsBackdropCaptureSetting == true) raw.backdropCapture else true,
            nativeBlur = false,
        )

        val adapted = targetAdapter?.normalizeConfig(normalized) ?: normalized
        return com.stay.liquidglass.config.GlassMaterialMode.forHost(normalized, adapted, context.packageName)

    }



internal var config = packageConfig(rawConfig)

    internal var compositorBlurBehind: Boolean = false






    init {

        if (targetAdapter?.disablePlatformForceDark == true && android.os.Build.VERSION.SDK_INT >= 29) {




            runCatching { setForceDarkAllowed(false) }

        }

    }

    internal var navigationSource: ViewGroup? = navigationSource

    internal fun invalidateNavigationSnapshot() {
        navigationSnapshotSignature = Long.MIN_VALUE
        pendingNavigationSignature = Long.MIN_VALUE
        pendingNavigationStableFrames = 0
        postInvalidateOnAnimation()
    }

    private var suppressedOriginalChrome: List<View> = suppressedOriginalChrome

    private val qqRecreatedBottomChrome = ArrayList<View>(4)

    private var lastQqBottomChromeProbe = 0L


private var barVisibilityInitialized = false

internal var barVisibilityTarget = true

    private var barVisibilityGeneration = 0

internal var barVisibilityAnimating = false

    private var barVisibilityAnimator: ValueAnimator? = null



    internal var adapterMsgHideTime = 0L

    internal var adapterMsgPeekUntil = 0L



    fun snapToNavigationIndex(index: Int) {

        selectedIndex = index

        appNavigationState?.onNavigationTabSwitched(index, slotCount, SystemClock.uptimeMillis())

        dragTarget = visualPositionForNavigationIndex(index)

        positionSpring.snapTo(dragTarget)

        postInvalidateOnAnimation()

    }








    internal fun isAdapterBackPeekTab(): Boolean =

        targetAdapter?.isBackPeekTab(selectedIndex) == true
























    fun refreshFileManagerNavigationSource(): Boolean {

        if (context.packageName != FILE_MANAGER_PACKAGE) return false

        val current = navigationSource

        val currentId = current?.takeIf {

            it.isAttachedToWindow && it.width > 0 && it.height > 0

        }?.let { viewResourceEntryName(it) }

        val currentIsAuthoritative = currentId == FILE_MANAGER_ACTION_BAR_ID ||

            currentId == FILE_MANAGER_BOTTOM_NAV_ID

        if (currentIsAuthoritative) {

            val content = parent as? ViewGroup ?: return false

            val rect = if (currentId == FILE_MANAGER_BOTTOM_NAV_ID) {

                GlassInstaller.fileManagerMainPillRect(current as ViewGroup, content)

            } else {

                GlassInstaller.floatingPillRect(current as ViewGroup, content)

            } ?: return false

            val params = layoutParams as? FrameLayout.LayoutParams ?: return false

            val targetRight = (content.width - rect.right).coerceAtLeast(0)

            val nativeBottom = (content.height - rect.bottom).coerceAtLeast(0)
            if (adjustsBottomBarMargins) nativeBottomBarGap = nativeBottom
            val targetBottom = adjustNativeBottomBarMargin(nativeBottom)

            val targetHeight = if (currentId == FILE_MANAGER_BOTTOM_NAV_ID) {
                glassHostHeightPx(density, config, context.packageName, 3)
            } else rect.height()

            if (params.width == rect.width() &&

                params.height == targetHeight &&

                params.leftMargin == rect.left &&

                params.rightMargin == targetRight &&

                params.bottomMargin == targetBottom

            ) return false

            params.width = rect.width()

            params.height = targetHeight

            params.leftMargin = rect.left

            params.rightMargin = targetRight

            params.bottomMargin = targetBottom

            layoutParams = params

            requestLayout()

            navigationSnapshotSignature = Long.MIN_VALUE

            pendingNavigationSignature = Long.MIN_VALUE

            pendingNavigationStableFrames = 0

            postInvalidateOnAnimation()

            return true

        }

        val root = rootView as? ViewGroup ?: return false

        var fresh: ViewGroup? = null

        val stack = ArrayDeque<Pair<View, Int>>()

        stack += root to 0

        var visited = 0

        while (stack.isNotEmpty() && visited++ < 800) {

            val (view, depth) = stack.removeLast()

            if (view is ViewGroup && view !== current && view.isAttachedToWindow &&

                view.width > 0 && view.height > 0 && view.visibility == View.VISIBLE &&

                viewResourceEntryName(view) == FILE_MANAGER_ACTION_BAR_ID

            ) {

                fresh = view

                break

            }

            if (view is ViewGroup && depth < 12) {

                for (index in 0 until view.childCount) {

                    stack += view.getChildAt(index) to (depth + 1)

                }

            }

        }

        if (fresh == null) {

            val fallback = ArrayDeque<Pair<View, Int>>()

            fallback += root to 0

            visited = 0

            while (fallback.isNotEmpty() && visited++ < 800) {

                val (view, depth) = fallback.removeLast()

                if (view is ViewGroup && view !== current && view.isAttachedToWindow &&

                    view.width > 0 && view.height > 0 && view.visibility == View.VISIBLE &&

                    viewResourceEntryName(view) == FILE_MANAGER_BOTTOM_NAV_ID

                ) {

                    fresh = view

                    break

                }

                if (view is ViewGroup && depth < 12) {

                    for (index in 0 until view.childCount) {

                        fallback += view.getChildAt(index) to (depth + 1)

                    }

                }

            }

        }

        val navigation = fresh ?: return false

        val content = parent as? ViewGroup

        val isActionBar = viewResourceEntryName(navigation) == FILE_MANAGER_ACTION_BAR_ID

        navigationSource = navigation

        if (navigation.alpha != 0f) navigation.alpha = 0f

        if (navigation.background != null) navigation.background = null

        sliderEnabled = !isActionBar

        nonSelectableIndices = if (isActionBar) emptySet() else setOf(2)

        if (isActionBar) {




            var pill: ViewGroup? = null

            if (content != null) {

                val rect = GlassInstaller.floatingPillRect(navigation, content)

                if (rect != null) {

                    pill = GlassInstaller.floatingPillSource(navigation, content, rect)

                    val params = layoutParams as? FrameLayout.LayoutParams

                    if (params != null) {

                        params.width = rect.width()

                        params.height = rect.height()

                        params.leftMargin = rect.left

                        params.rightMargin = (content.width - rect.right).coerceAtLeast(0)

                        val nativeBottom = (content.height - rect.bottom).coerceAtLeast(0)
                        if (adjustsBottomBarMargins) nativeBottomBarGap = nativeBottom
                        params.bottomMargin = adjustNativeBottomBarMargin(nativeBottom)

                        layoutParams = params

                        requestLayout()

                    }

                }

            }

            if (pill == null) {

                pill = (0 until navigation.childCount)

                    .mapNotNull { navigation.getChildAt(it) as? ViewGroup }

                    .firstOrNull { it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }

            }

            if (pill != null) {

                navigationSource = pill

                slotCount = pill.childCount.coerceIn(2, 7)

            }

        } else {




            slotCount = 3

            if (content != null) {

                val rect = GlassInstaller.fileManagerMainPillRect(navigation, content)

                if (rect != null) {

                    val params = layoutParams as? FrameLayout.LayoutParams

                    if (params != null) {

                        params.width = rect.width()

                        params.height = glassHostHeightPx(density, config, context.packageName, slotCount)

                        params.leftMargin = rect.left

                        params.rightMargin = (content.width - rect.right).coerceAtLeast(0)

                        val nativeBottom = (content.height - rect.bottom).coerceAtLeast(0)
                        if (adjustsBottomBarMargins) nativeBottomBarGap = nativeBottom
                        params.bottomMargin = adjustNativeBottomBarMargin(nativeBottom)

                        layoutParams = params

                        requestLayout()

                    }

                }

            }

        }



        fmStaticIconsPopulated = false

        fmLastCaptureSignature = Long.MIN_VALUE

        fmStableFrames = 0

        navigationSnapshotSignature = Long.MIN_VALUE

        pendingNavigationSignature = Long.MIN_VALUE

        pendingNavigationStableFrames = 0

        postInvalidateOnAnimation()

        XposedBridge.log(

            "[OfflineGlass][FileManager] re-bound " +

                (if (isActionBar) "action-bar" else "main-tab-row") +

                " slots=$slotCount slider=$sliderEnabled",

        )

        return true

    }



    private var configSyncBroadcastRegistered = false


    private val msgScrollHideRunnable: Runnable = Runnable {

        if (msgUserTouching) {

            postDelayed(msgScrollHideRunnable, 200L)

            return@Runnable

        }

        msgScrolledToStop = true

        postInvalidateOnAnimation()

    }

    internal var msgScrolledToStop = false

    private var msgScrollListenerAttached = false

    private var msgUserTouching = false

    internal val navigationIndex: Int get() = selectedIndex


internal val density = resources.displayMetrics.density

internal val clipPath = Path()


internal val outerRect = RectF()

    private val expandedBackdropRect = RectF()

    private val selectionRect = RectF()

    private val selectionPath = Path()
    private val renderedSelectionOutline = Path()
    private var indicatorArtworkSubmitted = false
    private val renderedSelectionTransform = android.graphics.Matrix()
    private val expandedIndicatorRimPaint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.BLACK
        }
    }
    private data class RestingOutline(val path: Path, val bounds: RectF, val radius: Float, val curve: Float,
        val panelWidth: Float, val panelHeight: Float, val panelRadius: Float)
    private var restingOutline: RestingOutline? = null
    private var measuredRestingOutline: RestingOutline? = null
    private var submittedRestingOutline: RestingOutline? = null
    private var insetIndicatorDragSequence = false
    private var insetBaseWidth = 0f
    private var insetBaseHeight = 0f
    private var insetActiveOutset = 0f
    private val activeInsetStroke = Path()
    private val activeInsetStrokePaint = InsetIndicatorOutline.strokePaint()
    private val insetOutlineMatrix = android.graphics.Matrix()
    private val preparedInsetBounds = RectF()
    private val localExpandedInset by lazy(LazyThreadSafetyMode.NONE) { Path() }
    private var localExpandedBase: RestingOutline? = null
    private var localExpandedOutset = Float.NaN
    private var preparedInsetOutline: RestingOutline? = null
    private var preparedCircleOutline = false
    private val collapseOutlineScratch by lazy(LazyThreadSafetyMode.NONE) { InsetIndicatorOutline.Scratch() }

    private fun prepareSelectionOutline(radius: Float) {
        if (compoundCircleProgress >= 1f) {
            if (!preparedCircleOutline || preparedInsetBounds != selectionRect) {
                selectionPath.rewind()
                selectionPath.addOval(selectionRect, Path.Direction.CW)
                preparedInsetBounds.set(selectionRect)
                preparedInsetOutline = null
                preparedCircleOutline = true
            }
            return
        }
        preparedCircleOutline = false
        val collapsingPanel = compoundCollapseProgress > 0f && animatedPanelCornerExtent == null
        val curve = if (collapsingPanel) compoundMainSmoothing() else indicatorSmoothing()
        if (!collapsingPanel && !usesInsetRestingIndicator()) {
            preparedInsetOutline = null
            selectionPath.setBottomBarSquircle(selectionRect, radius, curve)
            return
        }
        val cached = restingOutline
        val panelWidth = if (collapsingPanel) compoundMainRect.width() else
            adapterBarLayout()?.mainWidth ?: width.toFloat()
        val panelHeight = if (collapsingPanel || animatedPanelCornerExtent != null)
            compoundMainRect.height() else height.toFloat()
        val panelRadius = outerCornerRadiusPx()
        val baseRadius = (panelRadius.coerceAtMost(min(panelWidth, panelHeight) / 2f) -
            (panelHeight - insetBaseHeight) / 2f).coerceIn(0f, min(insetBaseWidth, insetBaseHeight) / 2f)
        val outline = if (cached != null && cached.bounds.width() == insetBaseWidth &&
            cached.bounds.height() == insetBaseHeight && cached.radius == baseRadius && cached.curve == curve &&
            cached.panelWidth == panelWidth && cached.panelHeight == panelHeight && cached.panelRadius == panelRadius) {
            cached
        } else {
            val base = RectF(0f, 0f, insetBaseWidth, insetBaseHeight)
            val path = Path()
            if (!InsetIndicatorOutline.resting(path, base, panelWidth, panelHeight, panelRadius, curve,
                    allowWholePanelInset = collapsingPanel,
                    scratch = if (collapsingPanel) collapseOutlineScratch else null) { panel, rect, r, smoothing ->
                    if (collapsingPanel) {
                        panel.set(compoundMainPath)
                        panel.offset(-compoundMainRect.left, -compoundMainRect.top)
                    } else panel.setBottomBarSquircle(rect, r, smoothing)
                })
                path.setBottomBarSquircle(base, max(baseRadius, min(base.width(), base.height()) / 4f), curve)
            RestingOutline(path, base, baseRadius, curve, panelWidth, panelHeight, panelRadius).also { restingOutline = it }
        }
        if (preparedInsetOutline === outline && preparedInsetBounds == selectionRect) return
        if (insetActiveOutset > 0.001f) {
            if (indicatorVerticalSpring != null) {
                if (localExpandedBase !== outline || localExpandedOutset != insetActiveOutset) {
                    localExpandedBase = null
                    if (InsetIndicatorOutline.expand(localExpandedInset, outline.path, insetActiveOutset,
                            activeInsetStroke, activeInsetStrokePaint)) {
                        localExpandedBase = outline
                        localExpandedOutset = insetActiveOutset
                    }
                }
                if (localExpandedBase === outline) {
                    selectionPath.set(localExpandedInset)
                    selectionPath.offset(selectionRect.left + insetActiveOutset, selectionRect.top + insetActiveOutset)
                } else selectionPath.setBottomBarSquircle(selectionRect, radius + insetActiveOutset, curve)
            } else if (!InsetIndicatorOutline.expand(selectionPath, outline.path, insetActiveOutset,
                    activeInsetStroke, activeInsetStrokePaint)) {
                selectionPath.setBottomBarSquircle(selectionRect, radius + insetActiveOutset, curve)
            } else {
                selectionPath.offset(selectionRect.left + insetActiveOutset,
                    selectionRect.top + insetActiveOutset)
            }
        } else {
            insetOutlineMatrix.setRectToRect(outline.bounds, selectionRect, android.graphics.Matrix.ScaleToFit.FILL)
            outline.path.transform(insetOutlineMatrix, selectionPath)
        }
        preparedInsetBounds.set(selectionRect)
        preparedInsetOutline = outline
    }

    private val lightingPath = Path()

    private val lightingRect = RectF()

    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val navigationPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val snapshotCopyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val outerRenderNode = RenderNode("OfflineGlassOuter")

    private val tabsBackdropNode = RenderNode("OfflineGlassTabsBackdrop")

    private val indicatorCombinedNode = RenderNode("OfflineGlassIndicatorCombined")
    private var indicatorReturnLayers: IndicatorReturnLayers? = null

    private class IndicatorReturnLayers {
        val panel = RenderNode("OfflineGlassIndicatorReturnPanel").apply {
            setUseCompositingLayer(true, null)
        }
        val lift = RenderNode("OfflineGlassIndicatorReturnLift")
        var panelPadding = -1
        private var appliedHiddenEffect: RenderEffect? = null

        fun updateHiddenEffect(hidden: RenderNode, effect: RenderEffect?) {
            if (appliedHiddenEffect === effect) return
            appliedHiddenEffect = effect
            hidden.setRenderEffect(effect)
        }

        fun release() {
            panel.discardDisplayList()
            lift.discardDisplayList()
        }

        fun applyMix(hidden: RenderNode, panelMix: Float, liftMix: Float): Boolean {
            val panelAlpha = ((panelMix * 255f).toInt()) / 255f
            val hiddenAlpha = (((1f - panelMix) * 255f).toInt()) / 255f
            val liftAlpha = ((0.10f * liftMix * 255f).toInt()) / 255f
            val changed = panel.alpha != panelAlpha || hidden.alpha != hiddenAlpha || lift.alpha != liftAlpha
            if (panel.alpha != panelAlpha) panel.alpha = panelAlpha
            if (hidden.alpha != hiddenAlpha) hidden.alpha = hiddenAlpha
            if (lift.alpha != liftAlpha) lift.alpha = liftAlpha
            return changed
        }
    }

    private val indicatorRenderNode = RenderNode("OfflineGlassIndicator")
    private val sampledSpecularSource = RenderNode("OfflineGlassSampledSpecularSource")
    private val sampledSpecularLens = RenderNode("OfflineGlassSampledSpecularLens")

    private val indicatorShadowNode = RenderNode("OfflineGlassIndicatorShadow")

    private val indicatorCausticsNode = RenderNode("OfflineGlassIndicatorCaustics")

    private val liveBackdropNode = RenderNode("OfflineGlassLiveBackdrop")
    internal val liveBackdropNodeForAdapter: RenderNode get() = liveBackdropNode
    internal val liveBackdropActiveForAdapter: Boolean get() = liveBackdropActive
    internal val outerRefractionActiveForAdapter: Boolean
        get() = liveBackdropActive && config.liquidGlassEnabled && outerLensShader != null && outerGlassEffect != null



    private val sceneNodesScratch = ArrayList<RenderNode>()

    private val sceneViewsScratch = ArrayList<View>()

    private val sceneContentLocation = IntArray(2)

    private val sceneHostLocation = IntArray(2)
    private val sceneChildLocation = IntArray(2)
    private var lastSharedVideo: com.stay.liquidglass.hook.adapters.AppVideoBackdrop? = null
    private var lastSharedVideoGeneration = 0
    private var lastSharedVideoBlocked = false
    private var lastSharedVideoX = 0
    private var lastSharedVideoY = 0
    private val preciseSceneTransform = android.graphics.Matrix()
    private val sceneMatrixValues = FloatArray(9)

    private var sceneSweepInProgress = false

    private var innerShadowBlurRadius = Float.NaN

    private var innerShadowBlurEffect: RenderEffect? = null

    private val navigationContentNode = RenderNode("OfflineGlassNavigationContent")

internal val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)


    private val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.PLUS }
    private val panelHairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private fun refractionMultiplier(): Float =
        if (context.packageName == "com.miui.home") 1f else config.refractionScale

    private val lightingPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    internal val panelShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val directionalShadowMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        blendMode = BlendMode.DST_IN
    }
    private var shadowReferenceX = Float.NaN
    private var shadowReferencePitch = Float.NaN
    private val actionPanelShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val actionDirectionalShadowMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        blendMode = BlendMode.DST_IN
    }
    private val directionalShadowMask by lazy { createDirectionalShadowMask() }
    private val actionDirectionalShadowMask by lazy { createDirectionalShadowMask() }
    private fun createDirectionalShadowMask() = createRuntimeShader("""
        uniform float4 bounds;
        uniform float2 tilt;
        half4 main(float2 coord) {
            float2 center = (bounds.xy + bounds.zw) * 0.5;
            float2 halfSize = max((bounds.zw - bounds.xy) * 0.5, float2(1.0));
            float2 side = clamp((coord - center) / halfSize, -1.0, 1.0);
            float horizontal = 1.0 - max(tilt.x, 0.0) * max(-side.x, 0.0)
                - max(-tilt.x, 0.0) * max(side.x, 0.0);
            float vertical = 1.0 - max(tilt.y, 0.0) * max(-side.y, 0.0)
                - max(-tilt.y, 0.0) * max(side.y, 0.0);
            return half4(1.0, 1.0, 1.0, clamp(horizontal * vertical, 0.0, 1.0));
        }
    """, "directional-shadow")

    private val hiddenTabsTintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var drawingHiddenNavigationForOptics = false
    private var lastAppVideoBackdropEpoch = -1

    private val qqStaticIconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val qqStaticLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {

        textAlign = Paint.Align.CENTER

        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)

    }

    private val qqNormalIconBitmaps by lazy(LazyThreadSafetyMode.NONE) {

        QQ_NORMAL_ICON_FILES.map(::loadQqTabBitmap)

    }

    private val qqSelectedIconBitmaps by lazy(LazyThreadSafetyMode.NONE) {

        QQ_SELECTED_ICON_FILES.map(::loadQqTabBitmap)

    }




    private var outerLensShader: RuntimeShader? = null
    private var combinedOuterLensShader: RuntimeShader? = null
    private var opticalSurfaceOuterLensShader: RuntimeShader? = null
    private var indicatorLensShader: RuntimeShader? = null

    private fun createBloomShader() =
        runCatching { com.stay.liquidglass.rendering.GlassEdgeHighlight.shader() }.getOrNull()
    private val outerBloomShader by lazy(LazyThreadSafetyMode.NONE) { createBloomShader() }
    private val animatedMainBloomShader by lazy(LazyThreadSafetyMode.NONE) { createAnimatedPanelEdge() }
    private val animatedActionBloomShader by lazy(LazyThreadSafetyMode.NONE) { createAnimatedPanelEdge() }

    private fun createAnimatedPanelEdge(): RuntimeShader? =
        runCatching { com.stay.liquidglass.rendering.GlassEdgeHighlight.animatedPanelShader() }
            .onFailure { Log.w(DIAGNOSTIC_TAG, "Animated panel highlight unavailable", it) }
            .getOrNull()
    private val sampledPanelBloomShader by lazy(LazyThreadSafetyMode.NONE) {
        if (configuredIndicatorInteractionPolicy.rendersSelectionLens) createBloomShader() else null
    }
    private val indicatorBloomShader by lazy(LazyThreadSafetyMode.NONE) { createBloomShader() }

    private var bloomTiltRegistered = false



    internal fun hasOpticalWindowFocus(): Boolean =
        hasWindowFocus() || appNavigationState?.focusedOpticalWindow(this)?.hasWindowFocus() == true

    internal fun refreshOpticalWindowFocus() {
        updateBloomTiltRegistration()
        if (hasOpticalWindowFocus()) postInvalidateOnAnimation()
    }


    private fun updateBloomTiltRegistration() {

        val want = !useGlasmio && sharedGlass == null && isAttachedToWindow &&

            isShown && hasOpticalWindowFocus() &&

            windowVisibility == View.VISIBLE &&

            config.liquidGlassEnabled &&
            config.postureEffectsEnabled &&

            !config.solidBarEnabled &&
            (config.outlineEnabled || tiltRefractionEnabled)

        if (want == bloomTiltRegistered) return

        bloomTiltRegistered = want

        if (want) BloomTiltTracker.register(this) else BloomTiltTracker.unregister(this)

    }

    private var outerGlassEffect: RenderEffect? = null
    private var postureBackdropBlurEffect: RenderEffect? = null
    internal val tiltRefractionEnabled: Boolean
        get() = config.postureEffectsEnabled &&
            (targetAdapter?.tiltRefractionStrength ?: com.stay.liquidglass.rendering.PostureGlass.STRENGTH) > 0f
    private var lastTiltOpticsAt = 0L
    private var lastTiltOpticsX = Float.NaN
    private var lastTiltOpticsY = Float.NaN
    private var lastTiltOpticsZ = Float.NaN
    private var lastIndicatorGestureExpanded = false
    private var lastIndicatorPostureBlend = Float.NaN
    private var lastLiquidMotionActive = false

    private fun updateTiltRefractionEffects() {
        if (!tiltRefractionEnabled || !config.liquidGlassEnabled || config.solidBarEnabled) return
        val now = SystemClock.uptimeMillis()
        val gestureExpanded = isIndicatorGestureExpanded()
        val gestureStateChanged = gestureExpanded != lastIndicatorGestureExpanded
        val postureBlend = indicatorPostureBlend()
        val postureBlendChanged = !lastIndicatorPostureBlend.isFinite() ||
            kotlin.math.abs(postureBlend - lastIndicatorPostureBlend) > 0.0005f
        combinedOuterLensShader?.setFloatUniform("fullSurfaceWeight",
            if (targetAdapter?.flowingLiquidEnabled == true) postureBlend else 0f)
        val flowing = targetAdapter?.flowingLiquidEnabled == true
        val liquidMotion = if (targetAdapter?.liquidMotionEnabled == true)
            com.stay.liquidglass.rendering.LiquidMotion.sample(this, config.liquidViscosity) else null
        val motionChanged = liquidMotion?.active == true || lastLiquidMotionActive
        lastLiquidMotionActive = liquidMotion?.active == true
        if (!flowing && !gestureStateChanged && !postureBlendChanged && now - lastTiltOpticsAt < 16L) return
        var x = BloomTiltTracker.refractionX
        var y = BloomTiltTracker.refractionY
        val z = BloomTiltTracker.refractionZ
        when (display?.rotation) {
            android.view.Surface.ROTATION_90 -> { val previous = x; x = -y; y = previous }
            android.view.Surface.ROTATION_180 -> { x = -x; y = -y }
            android.view.Surface.ROTATION_270 -> { val previous = x; x = y; y = -previous }
        }
        if (flowing) {
            val pose = liquidMotion?.pose ?: com.stay.liquidglass.rendering.FlowingLiquid.poseForFrame(this)
            x = -pose[0] / com.stay.liquidglass.rendering.PostureGlass.STRENGTH
            y = -pose[1] / com.stay.liquidglass.rendering.PostureGlass.STRENGTH
        }
        if (lastTiltOpticsX.isFinite() && lastTiltOpticsY.isFinite() &&
            kotlin.math.abs(x - lastTiltOpticsX) + kotlin.math.abs(y - lastTiltOpticsY) +
            kotlin.math.abs(z - lastTiltOpticsZ) < (if (flowing) 0.0008f else 0.004f) &&
            !gestureStateChanged && !postureBlendChanged && !motionChanged) return
        lastTiltOpticsAt = now
        lastTiltOpticsX = x
        lastTiltOpticsY = y
        lastTiltOpticsZ = z
        lastIndicatorGestureExpanded = gestureExpanded
        lastIndicatorPostureBlend = postureBlend
        val strength = targetAdapter?.tiltRefractionStrength ?: com.stay.liquidglass.rendering.PostureGlass.STRENGTH
        val biasX = -x * strength
        val biasY = -y * strength
        outerLensShader?.setFloatUniform("tiltBias", biasX, biasY)
        combinedOuterLensShader?.setFloatUniform(
            "tiltBias",
            biasX * postureBlend,
            biasY * postureBlend,
        )
        opticalSurfaceOuterLensShader?.setFloatUniform("tiltBias", biasX, biasY)
        if (targetAdapter?.liquidMotionEnabled == true) {
            val amplitude = liquidMotion?.rippleAmplitude ?: 0f
            val age = liquidMotion?.rippleAge ?: 0f
            val directionX = liquidMotion?.rippleX ?: 1f
            val directionY = liquidMotion?.rippleY ?: 0f
            outerLensShader?.setFloatUniform("flowRipple", amplitude, age, directionX, directionY)
            combinedOuterLensShader?.setFloatUniform("flowRipple", amplitude * postureBlend, age, directionX, directionY)
            opticalSurfaceOuterLensShader?.setFloatUniform("flowRipple", amplitude, age, directionX, directionY)
            val reboundX = liquidMotion?.reboundX ?: 0f
            val reboundY = liquidMotion?.reboundY ?: 0f
            outerLensShader?.setFloatUniform("flowRebound", reboundX, reboundY)
            combinedOuterLensShader?.setFloatUniform("flowRebound", reboundX * postureBlend, reboundY * postureBlend)
            opticalSurfaceOuterLensShader?.setFloatUniform("flowRebound", reboundX, reboundY)
        }
        rebuildPostureEffectSnapshots(!flowing || postureBlend > 0f ||
            postureBlendChanged || gestureStateChanged)
    }

    private fun rebuildPostureEffectSnapshots(rebuildTabs: Boolean = true) {
        val blur = postureBackdropBlurEffect ?: return
        outerLensShader?.let { shader ->
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            outerGlassEffect = if (reuseOpticalBlur) lens else RenderEffect.createChainEffect(lens, blur)
        }
        combinedOuterLensShader?.takeIf { rebuildTabs }?.let { shader ->
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            tabsBackdropEffect = if (reuseOpticalBlur) lens else RenderEffect.createChainEffect(lens, blur)
        }
        opticalSurfaceOuterLensShader?.takeIf {
            targetAdapter?.flowingLiquidEnabled != true || usesOpticalSurfaceHybridBackdrop()
        }?.let { shader ->
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            opticalSurfaceOuterGlassEffect = RenderEffect.createChainEffect(lens, blur)
        }
    }

    private var opticalSurfaceOuterGlassEffect: RenderEffect? = null

    private var tabsBackdropEffect: RenderEffect? = null



internal var selectedIndex = 0
    internal val adapterSlotCount: Int get() = slotCount
    internal val adapterSelectedIndex: Int get() = selectedIndex
    internal val drawingNavigationForIndicatorOptics: Boolean get() = drawingHiddenNavigationForOptics
    internal fun isNavigationSlotInsideIndicator(x: Float, y: Float): Boolean =
        selectionRect.contains(x, y)
    internal val adapterNavigationAnimationRunning: Boolean get() = isBarVisualStateAnimating()
    internal val adapterOpticalStateForDiagnostics: String get() =
        "hostAlpha=$alpha pipeline=$opticalSurfaceSurfacePipelineActive surfaceReady=$opticalSurfaceSurfaceReady " +
            "surfaceVisibility=${opticalSurfaceSurfaceView?.visibility} surfaceSize=${opticalSurfaceSurfaceView?.width}x${opticalSurfaceSurfaceView?.height} live=$liveBackdropActive"
    override fun toString(): String = super.toString() + " " + adapterOpticalStateForDiagnostics
    internal val opticalSurfaceRunningForAdapter: Boolean get() =
        opticalSurfaceSurfacePipelineActive && opticalSurfaceSurfaceReady &&
            opticalSurfaceSurfaceView?.holder?.surface?.isValid == true
    internal fun adapterShowDuringScroll() {
        removeCallbacks(msgScrollHideRunnable)
        if (msgScrolledToStop) {
            msgScrolledToStop = false
            postInvalidateOnAnimation()
        }
    }
    internal fun adapterHideAfter(delayMs: Long) {
        removeCallbacks(msgScrollHideRunnable)
        postDelayed(msgScrollHideRunnable, delayMs)
    }
    internal fun updateAdapterSlotCount(count: Int, selected: Int) {
        if (count !in 1..7 || count == slotCount) return
        slotCount = count
        selectedIndex = selected.coerceIn(0, count - 1)
        dragTarget = selectedIndex.toFloat()
        indicatorPosition = dragTarget
        positionSpring.snapTo(dragTarget)
        indicatorVerticalSpring?.snapTo(0f)
        updateHostLayoutForConfig()
        invalidate()
    }
    internal fun adapterResolvedSelection(): Int? = resolveSelectedFromViewState()
    internal fun setAdapterSelectionVisible(visible: Boolean) {
        if (sliderEnabled == visible) return
        sliderEnabled = visible
        invalidate()
    }

    private var selectionInitialized = false

    private var dragTarget = 0f

    private var indicatorPosition = 0f

    private var indicatorVelocity = 0f
    private var indicatorVerticalOffset = 0f
    private var indicatorDragSampleTime = 0L
    private var indicatorDragSampleX = 0f
    private var indicatorDragSampleY = 0f
    private var indicatorDragSpeed = 0f

    private var pressProgress = 0f
    private var restingTintClock = 1f
    private var restingTintStartScaleX = 0f
    private var restingTintStartScaleY = 0f
    private var returningRestingTint = false

    private val restingTintProgress: Float
        get() {
            if (!returningRestingTint) return restingTintClock
            val remainingX = if (restingTintStartScaleX > 0.001f)
                abs(indicatorScaleX - 1f) / restingTintStartScaleX else 0f
            val remainingY = if (restingTintStartScaleY > 0.001f)
                abs(indicatorScaleY - 1f) / restingTintStartScaleY else 0f
            val contraction = 1f - maxOf(remainingX, remainingY).coerceIn(0f, 1f)
            return minOf(restingTintClock, contraction)
        }
    private var restingTintAnimator: android.animation.ValueAnimator? = null

    private fun indicatorPostureBlend(): Float = when {
        !indicatorInteractionPolicy.expandsOnInteraction -> 1f
        touching -> 0f
        returningRestingTint -> restingTintProgress.coerceIn(0f, 1f)
        isIndicatorGestureExpanded() -> 0f
        else -> 1f
    }

    private fun resetRestingTint() {
        restingTintAnimator?.cancel()
        restingTintAnimator = null
        restingTintClock = 0f
        returningRestingTint = false
    }

    private fun updateRestingTint() {
        if (!indicatorInteractionPolicy.expandsOnInteraction) return
        if (touching || (pressProgress > 0.001f && !returningRestingTint)) {
            if (restingTintProgress != 0f || restingTintAnimator != null) resetRestingTint()
            return
        }
        startRestingTintReturn()
    }

    private fun startRestingTintReturn() {
        if (!indicatorInteractionPolicy.expandsOnInteraction) return
        if (touching) return
        if (returningRestingTint) return
        returningRestingTint = true
        restingTintStartScaleX = abs(indicatorScaleX - 1f)
        restingTintStartScaleY = abs(indicatorScaleY - 1f)
        if (restingTintClock < 1f && restingTintAnimator == null) {
            restingTintAnimator = android.animation.ValueAnimator.ofFloat(restingTintClock, 1f).apply {
                duration = com.stay.liquidglass.rendering.BottomBarIndicatorStyle.RESTING_TINT_RETURN_MS
                interpolator = android.view.animation.PathInterpolator(0.45f, 0f, 0.55f, 1f)
                addUpdateListener {
                    restingTintClock = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }
    private var combinedIndicatorTintSuppressed = false
    private var combinedIndicatorRestingTint = 1f
    private var combinedIndicatorNavigationIncluded = true
    private var combinedIndicatorNavigationClipped = false
    private var combinedIndicatorContinuousSample = false
    private var combinedIndicatorNavigationMix = Float.NaN
    private var combinedIndicatorGestureExpanded = false
    private var combinedIndicatorPanelMix = Float.NaN
    private var combinedRetainedReturn = false
    private fun continuousIndicatorReturnEnabled(): Boolean =
        indicatorInteractionPolicy.rendersSelectionLens &&
        targetAdapter?.completeIndicatorRestingHandoff == true && config.liquidGlassEnabled && !config.solidBarEnabled && hasUsableBackdrop()
    private val opticalSettleGate = com.stay.liquidglass.rendering.OpticalSettleGate()
    private var lastIndicatorOpticsFailureAt = 0L

    private var outerPanelScale = 1f

    private var indicatorScaleX = 1f

    private var indicatorScaleY = 1f


    private var touchX = 0f

    private var touchY = 0f

    private var lastTouchX = 0f

    private var gestureStartX = 0f

    private var gestureStartY = 0f

    private var touching = false

    private var indicatorGestureActive = false

    private var pendingTapIndex = -1

    private var pendingTapMoved = false

internal val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private var panelDragOffset = 0f

    private var releaseGeneration = 0

    private val easeOut = PathInterpolator(0f, 0f, 0.58f, 1f)



    private var backdrop: Bitmap? = null

    private var liveBackdropActive = false

    private var liveBackdropSignature = Long.MIN_VALUE
    private var videoTreeRevision = Long.MIN_VALUE
    private var hasSplitVideoScene = false

    private fun checkVideoTree() {
        if (glasmio == null && sharedGlass == null) return
        val revision = SurfaceSafeScene.revision()
        if (videoTreeRevision == revision) return
        videoTreeRevision = revision
        liveBackdropSignature = Long.MIN_VALUE
        liveBackdropActive = false
        if (liveBackdropNode.hasDisplayList()) liveBackdropNode.discardDisplayList()
    }

    private var pendingBackdropSignature = Long.MIN_VALUE

    private var pendingBackdropStableFrames = 0

    private var liveBackdropStableOffsetX = Int.MIN_VALUE

    private var liveBackdropStableOffsetY = Int.MIN_VALUE

    private var opticalRefreshGeneration = 0

    private var liveBackdropLogged = false

    private var captureListener: ViewTreeObserver.OnPreDrawListener? = null

    private var sourceVisibilityListener: ViewTreeObserver.OnPreDrawListener? = null

    private var lastCapture = 0L

    private var capturing = false

    private var qqStaticBackdropRefreshPending = context.packageName == QQ_PACKAGE

    private var qqStaticBackdropRefreshGeneration = 0

    private var detectedContentDark: Boolean? = null

    private var lastThemeProbe = 0L
    private var glasmioThemeProbeSource: WeakReference<ViewGroup>? = null
    private var glasmioThemeProbeTab = -1

    private var lastConfigPoll = 0L

    private var configPollPending = false

    private var configPollGeneration = 0L

    private var lastConfigDiagLog = 0L

    private var nativeBlurActive = false

    private var lastPageVisibilityCheck = 0L

    private var pageAllowsNavigation = true

    private var adapterLastReadySourceAt = 0L

    private val originalChromeVisibility = LinkedHashMap<View, Int>().apply {

        suppressedOriginalChrome.forEach { put(it, it.visibility) }

    }

    private var lastQqLayerSignature = ""






    private var opticalSurfaceBackdropPadding = 0f

    private var opticalSurfaceNativeBlurView: View? = null

    private var opticalSurfaceNativeBlurActive = false

    private var opticalSurfaceNativeIndicatorView: View? = null

    private var opticalSurfaceNativeIndicatorActive = false

    private val opticalSurfaceNativeIndicatorShader by lazy(LazyThreadSafetyMode.NONE) {
        if (configuredIndicatorInteractionPolicy.rendersSelectionLens)
            createRuntimeShader(ROUNDED_RECT_DISPERSION_SHADER, "optical-surface-native-indicator") else null
    }

    private var opticalSurfaceNativeIndicatorEffectSignature = Long.MIN_VALUE

    private var opticalSurfaceSurfaceView: SurfaceView? = null
    internal val opticalSurfaceViewForAdapter: SurfaceView? get() = opticalSurfaceSurfaceView

    private var opticalSurfaceSurfaceReady = false

    private var opticalSurfaceSurfacePipelineActive = false

    private var lastAppVideoDiagLog = 0L









    private val surfaceRenderLock = Any()

    private val fallbackOpticalSurfaceRenderQueue by lazy(LazyThreadSafetyMode.NONE) {
        com.stay.liquidglass.hook.adapters.OpticalSurfaceRenderQueue()
    }

    private val sharedOpticalBlurNode = RenderNode("LiquidTab-SharedOpticalBlur").apply {

        setClipToBounds(false)

    }

    private var sharedOpticalBlurEffect: RenderEffect? = null

    private var sharedOpticalBlurPrepared = false

    private val reuseOpticalBlur = targetAdapter?.reuseOpticalBlur == true

    private val opticalLightingBlurRadii = floatArrayOf(Float.NaN, Float.NaN)

    private val opticalLightingBlurEffects = arrayOfNulls<RenderEffect>(2)




















    private var themeTransitionUntil = 0L

    private var sourceSizingGeneration = 0

    private var navigationRefreshGeneration = 0

    private var navigationSnapshot: Bitmap? = null

    private var navigationCaptureScratch: Bitmap? = null

    private var navigationSnapshotSignature = Long.MIN_VALUE

    private var pendingNavigationSignature = Long.MIN_VALUE

    private var pendingNavigationStableFrames = 0

    private var navigationSnapshotFrozenUntil = 0L

    private var barAnimationPriorityUntil = 0L
    private var lastPriorityNavigationProbeAt = 0L





    private val fmStaticSlots = arrayOfNulls<Bitmap>(3)

    private var fmStaticIconsPopulated = false

    private var fmLastCaptureSignature = Long.MIN_VALUE

    private var fmStableFrames = 0

    private val fmIconPaint = Paint(Paint.ANTI_ALIAS_FLAG)







    private var navigationContentRecordedBitmap: Bitmap? = null

    private var navigationContentRecordedWidth = 0

    private var navigationContentRecordedHeight = 0

    private var lastNavigationNormalization = "none"

    private var lastGeometryLogSignature = ""



    private var directSelectionSlide = false
    private var directTapSliderOnly = false
    private val coldTapMotionGate by lazy(LazyThreadSafetyMode.NONE) {
        if (primaryNavigationHost && targetAdapter?.defersColdTapUntilMotionSettles == true)
            com.stay.liquidglass.rendering.ColdTapMotionGate(this) else null
    }
    private val motionSprings = com.stay.liquidglass.rendering.BottomBarMotionSprings(
        initialPosition = 0f,
        slotCount = { visualSlotCount() },
        tracking = { touching && indicatorInteractionPolicy.expandsOnInteraction },
        onPosition = { value, _ ->
            indicatorPosition = value
            if (directSelectionSlide && abs(value - dragTarget) <= 0.001f) directSelectionSlide = false
            invalidate()
        },
        onVelocity = { value -> indicatorVelocity = value; invalidate() },
        onPress = { value -> pressProgress = value; updateOuterScale(); invalidate() },
        onScaleX = { value -> indicatorScaleX = value; invalidate() },
        onScaleY = { value -> indicatorScaleY = value; invalidate() },
        onPanelOffset = { value -> panelDragOffset = value; updatePanelTranslation(); invalidate() },
    )
    private val positionSpring get() = motionSprings.position
    private val velocitySpring get() = motionSprings.velocity
    private val pressSpring get() = motionSprings.press
    private val scaleXSpring get() = motionSprings.scaleX
    private val scaleYSpring get() = motionSprings.scaleY
    private val panelOffsetSpring get() = motionSprings.panelOffset
    private val indicatorVerticalLimitDp = if (primaryNavigationHost && followsBottomBarMaterial)
        targetAdapter?.indicatorDragVerticalLimitDp ?: 0f else 0f
    private val indicatorVerticalSpring = if (indicatorVerticalLimitDp > 0f)
        SpringFloat(0f, 450f, 1f, 0.01f) { value, _ ->
            val limit = density * indicatorVerticalLimitDp
            val offset = value.coerceIn(-limit, limit)
            if (offset != indicatorVerticalOffset) {
                indicatorVerticalOffset = offset
                invalidate()
            }
        } else null

    private fun sampleIndicatorDrag(event: MotionEvent, reset: Boolean = false) {
        if (indicatorVerticalSpring == null) return
        val elapsed = event.eventTime - indicatorDragSampleTime
        if (reset) indicatorDragSpeed = 0f
        else if (elapsed > 0L) {
            val dx = event.rawX - indicatorDragSampleX
            val dy = event.rawY - indicatorDragSampleY
            val speed = sqrt(dx * dx + dy * dy) * 1000f / (elapsed * density)
            val blend = elapsed.toFloat() / (elapsed + 24f)
            indicatorDragSpeed += (speed.coerceAtMost(4000f) - indicatorDragSpeed) * blend
        } else return
        indicatorDragSampleTime = event.eventTime
        indicatorDragSampleX = event.rawX
        indicatorDragSampleY = event.rawY
    }

    private fun updateIndicatorVerticalDrag(y: Float) {
        if (indicatorVerticalSpring == null || !insetIndicatorDragSequence ||
            !config.liquidGlassEnabled || config.solidBarEnabled ||
            !indicatorInteractionPolicy.expandsOnInteraction) return
        val axisY = appNavigationState?.navigationBarGeometry()?.centerY() ?: height / 2f
        val target = com.stay.liquidglass.rendering.BottomBarDynamics.dragVerticalOffset(
            y - axisY, density, indicatorVerticalLimitDp, indicatorDragSpeed)
        if (!indicatorVerticalSpring.isRunning && abs(target - indicatorVerticalOffset) <= 0.001f) return
        indicatorVerticalSpring.animateTo(target)
    }



    init {

        setWillNotDraw(false)






        isClickable = targetAdapter?.ownsNavigationTap == true

        isFocusable = false

        clipChildren = false

        clipToPadding = false

        outlineProvider = BottomBarSquircleOutlineProvider(

            radius = { outerCornerRadiusPx() },

            smoothing = { config.cornerSmoothing },
            animatedPath = { compoundMainPath.takeIf { animatedPanelCornerExtent != null } },
            shadowOpacity = ::panelShadowOpacity,
            glasmio = targetAdapter?.useGlasmioContour == true,

        )

        clipToOutline = false

    }




    fun adoptRuntimeStateFrom(previous: GlassHostLayout) {

        selectedIndex = previous.selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))

        selectionInitialized = previous.selectionInitialized

        dragTarget = if (targetAdapter?.snapIndicatorToSelectionOnRebind == true) {

            visualPositionForNavigationIndex(selectedIndex)

        } else {

            previous.indicatorPosition.coerceIn(0f, (slotCount - 1).coerceAtLeast(0).toFloat())

        }

        indicatorPosition = dragTarget

        positionSpring.snapTo(dragTarget)

        velocitySpring.snapTo(0f)

        pressSpring.snapTo(0f)

        scaleXSpring.snapTo(1f)

        scaleYSpring.snapTo(1f)

        panelOffsetSpring.snapTo(0f)
        indicatorVerticalSpring?.snapTo(0f)

    }



    internal fun onAdapterBlockingOverlayVisibilityChanged(visible: Boolean) {

        post {

            if (!isAttachedToWindow) return@post

            updateAnimatedVisibility(!visible)

        }

    }









    fun rebindNavigationSource(

        source: ViewGroup,

        chrome: List<View>,

        rawConfig: GlassConfig,

    ) {

        if (targetAdapter?.usesOpticalSurfacePipeline == true && navigationSource !== source) {




        }

        if (navigationSource !== source && glasmioColdRequest.value != null) {
            clearGlasmioTabRequest()
            glasmio?.clearPendingPage()
        }
        navigationSource = source

        suppressNativeQqBottomChrome(source, forceProbe = true)

        if (targetAdapter?.ownsHostNativeChrome == true) {
            appNavigationState?.suppressHostNativeChrome(source, rootView, resolveSelectedFromViewState() ?: -1)
        }

        if (source != null && targetAdapter?.suppressSourceOnHostRebind == true) {
            targetAdapter?.suppressNativeBottomChromeOnRebind(source)
        }

        appNavigationState?.suppressNativeChromeEarly(source)


        source?.let { targetAdapter?.suppressNativeBottomChrome(this, it) }

        appNavigationState?.suppressNativeChrome(source)

        source?.let { targetAdapter?.suppressNativeBottomChrome(this, it) }


        suppressNativeRedrawnBottomBar(source)

        chrome.forEach { view ->

            originalChromeVisibility.putIfAbsent(view, view.visibility)

            view.visibility = View.INVISIBLE

        }

        suppressedOriginalChrome = chrome

        val updated = packageConfig(rawConfig)

        if (updated != config) applyLiveConfig(updated)




        if (targetAdapter?.refreshHostGeometryOnRebind == true) updateHostLayoutForConfig()

        beginThemeTransition(resizeSourceAfterSettle = false)

        scheduleNavigationSnapshotRefresh(longArrayOf(240L, 720L, 1_500L))

        requestQqStaticBackdropRefresh(160L)

        visibility = View.VISIBLE

        bringToFront()

        post { logGeometryIfChanged("rebind") }

        invalidate()

    }













    private fun releaseAncestorClipping() {

        if (targetAdapter?.releaseOutlineClipping == true) {

            clipToOutline = false

            outlineProvider = null

        }

        val contentRoot = rootView.findViewById<View>(android.R.id.content)

        val maxDepth = targetAdapter?.contentAncestorMaxDepth ?: 12

        var ancestor = parent as? ViewGroup ?: return

        var guard = 0

        while (contentRoot != null && guard < maxDepth && ancestor !== contentRoot && !ancestor.isWindowClipBoundary()) {

            ancestor.clipChildren = false

            ancestor.clipToPadding = false

            val next = ancestor.parent as? ViewGroup ?: break

            if (next === ancestor) break

            ancestor = next

            guard++

        }

        appNavigationState?.enforceContentClipping()

    }



    override fun onAttachedToWindow() {



        super.onAttachedToWindow()
        if (useGlasmio || config.glassmioEnabled) syncGlasmio()
        if (useGlasmio) {
            updateHostLayoutForConfig()
        }

        targetAdapter?.requestedFrameRateMax?.takeIf { Build.VERSION.SDK_INT >= 35 }?.let { maximum ->
            val requestedRate = display?.supportedModes
                ?.maxOfOrNull { it.refreshRate }
                ?.coerceAtMost(maximum)
                ?: maximum
            setRequestedFrameRate(requestedRate)
            appNavigationState?.logDiagnostic("requested frame rate=$requestedRate")
        }

        if (managesWindowNavigationInsets) context.findActivity()?.let { activity ->

            if (appNavigationState?.forceNavigationBarImmersed(this) == false) {
                GlassInstaller.setNavigationBarImmersion(activity, false)
            } else if (targetAdapter?.navigationImmersionOverride != null) {

                GlassInstaller.updateAdapterNavigationBarForPage(activity)

            } else {

                GlassInstaller.ensureNavigationBarImmersion(activity)

            }

        }

        releaseAncestorClipping()

        navigationSource?.let {

            val root = rootView

            sourceVisibilityListener = ViewTreeObserver.OnPreDrawListener {

                maybeReloadConfig()

                if (context.packageName == MI_THEME_PACKAGE ||

                    context.packageName == MI_THEME_PROXY_PACKAGE

                ) {

                    suppressThemePillNativeIndicator()

                }





                if (managesWindowNavigationInsets) context.findActivity()?.let { activity ->

                    val forceNavigationBarImmersed = appNavigationState?.forceNavigationBarImmersed(this)

                    if (forceNavigationBarImmersed == false) {

                        GlassInstaller.setNavigationBarImmersion(activity, false)

                    } else if (targetAdapter?.navigationImmersionOverride != null) {

                        GlassInstaller.updateAdapterNavigationBarForPage(activity)

                    } else {

                        GlassInstaller.ensureNavigationBarImmersion(activity)

                    }

                }

                for (view in suppressedOriginalChrome) {

                    if (view.visibility != View.INVISIBLE) view.visibility = View.INVISIBLE

                }




                if (targetAdapter?.ownsNavigationTap == true) {

                    appNavigationState?.refreshNavigationSource(this)

                }






                if (context.packageName == FILE_MANAGER_PACKAGE) {

                    refreshFileManagerNavigationSource()

                    populateFileManagerStaticIcons()

                }

                val source = navigationSource

                suppressNativeQqBottomChrome(source)

                if (targetAdapter?.ownsHostNativeChrome == true) {
                    appNavigationState?.suppressHostNativeChrome(source, rootView, resolveSelectedFromViewState() ?: -1)
                }

                if (source != null && targetAdapter?.suppressSourceOnHostRebind == true) {
                    targetAdapter?.suppressNativeBottomChromeOnRebind(source)
                }

                val prioritizeTapTransition = SystemClock.uptimeMillis() < barAnimationPriorityUntil

                if (!prioritizeTapTransition && targetAdapter?.hasPerFrameScene == true) {
                    stabilizeLiftedHostPosition()
                    glasmio?.takeUnless { isXhsTopGlass }?.let { bar ->
                        val page = resolveSelectedFromViewState() ?: selectedIndex
                        if (page in 0..4 && page != 2) {
                            selectedIndex = page
                            if (isFirstVisitPage(page)) firstVisitPageSwitch?.observe(page, slotCount)
                        }
                        val artwork = (appNavigationState as?
                            com.stay.liquidglass.hook.adapters.xhs.XhsNavigationState)
                            ?.glasmioArtwork(navigationSource).orEmpty()
                        bar.update(selectedIndex, artwork, config)
                    }
                    appNavigationState?.onHostPreDraw(
                        this, navigationSource,
                        { (resolveSelectedFromViewState() ?: selectedIndex).coerceIn(0, (slotCount - 1).coerceAtLeast(0)) },
                        config.enabled, density,
                        glassHostHeightPx(density, config, context.packageName, visualSlotCount()),
                        { adapterNavigationSurfaceColor() },
                    )
                } else if (prioritizeTapTransition && targetAdapter?.updatesSceneDuringTapTransition == true) {
                    appNavigationState?.onHostPreDrawDuringTapTransition(this)
                }

                appNavigationState?.suppressNativeChromeEarly(source)

                appNavigationState?.refreshNavigationSource(this)
                appNavigationState?.suppressNativeChrome(navigationSource ?: source)

                appNavigationState?.adjustFloatingActions(this, navigationSource)



                if (!prioritizeTapTransition || targetAdapter?.updatesSceneDuringTapTransition == true)
                    dispatchHostFrame()
                updateFeedNavigationCollapse()



                appNavigationState?.refreshNavigationSource(this)
                source?.let { targetAdapter?.suppressNativeBottomChrome(this, it) }

                appNavigationState?.suppressNativeChrome(source)

                appNavigationState?.adjustFloatingActions(this, navigationSource)





                appNativeChromeController?.update(this, source)





                suppressNativeRedrawnBottomBar(source)

                val now = SystemClock.uptimeMillis()

                releaseAncestorClipping()

                if (context.packageName != QQ_PACKAGE) {

                    maybeRefreshNavigationSnapshot()

                }

                val sourceReady = source != null && source.isAttachedToWindow &&

                    source.width > 0 && source.height > 0 &&

                    if (targetAdapter?.sourceParentVisibilityOnly == true) {

                        (source.parent as? View)?.ancestorsAreVisible() != false

                    } else {

                        source.ancestorsAreVisible()

                    }

                if (targetAdapter?.sourceSwapGraceMs != 0L && sourceReady) {

                    adapterLastReadySourceAt = now

                }






                val adapterSourceSwapGrace = (targetAdapter?.sourceSwapGraceMs ?: 0L) > 0L &&

                    adapterLastReadySourceAt > 0L &&

                    now - adapterLastReadySourceAt <= (targetAdapter?.sourceSwapGraceMs ?: 0L)

                val sourceBeingRebuilt = source != null && now < themeTransitionUntil

                if (targetAdapter?.ownsNavigationTap == true) {




                    if (!isClickable) isClickable = true

                    if (!isEnabled) isEnabled = true




                    val hostParent = parent as? ViewGroup

                    if (targetAdapter?.managesHostSiblingOrder != true && hostParent != null &&

                        hostParent.getChildAt(hostParent.childCount - 1) !== this

                    ) bringToFront()

                }

                if (sourceReady && targetAdapter?.keepNavigationOverlayOnTop == true) {
                    val hostParent = parent as? ViewGroup
                    if (hostParent != null &&
                        hostParent.getChildAt(hostParent.childCount - 1) !== this
                    ) bringToFront()
                }





                val retainsHiddenNavigation = appNavigationState?.retainNavigationWhenNativeRowHidden(
                    selectedIndex,
                ) == true

                val shouldShow = config.enabled &&

                    (sourceReady || sourceBeingRebuilt || adapterSourceSwapGrace ||
                        appNavigationState?.retainNavigationWithoutNativeSource(selectedIndex) == true ||
                        retainsHiddenNavigation) &&

                    currentPageAllowsNavigation()

                if (usesSceneVisibilityAnimation()) {

                    updateAnimatedVisibility(
                        shouldShow,
                        skipExitAnimation = !shouldShow && appNavigationState?.skipNavigationExitAnimation(rootView) == true,
                        skipEntranceAnimation = shouldShow &&
                            appNavigationState?.consumeImmediateNavigationEntrance(rootView) == true,
                    )

                    syncOpticalVisibilityCompanions()

                } else {

                    val wanted = if (shouldShow) View.VISIBLE else View.GONE

                    if (visibility != wanted) visibility = wanted

                }


                true

            }.also { root.viewTreeObserver.addOnPreDrawListener(it) }

        }




        nativeBlurActive = targetAdapter?.allowsSystemBackgroundBlur != false && shouldUseNativeBackgroundBlur() &&

            enableMiuiBackgroundBlur()

        if (targetAdapter?.usesDirectOpticalBackdropMode == true) {

            post {

                if (!isAttachedToWindow) return@post

                syncBackdropRendererMode()

            }

        }

        if (config.backdropCapture) installCaptureLoop()

        if (context.packageName == QQ_PACKAGE) {

            scheduleNavigationSnapshotRefresh(longArrayOf(120L, 360L, 900L, 1_500L))

            requestQqStaticBackdropRefresh(96L)

        }

        if (!externalNavigationConfig) registerConfigSyncBroadcast()
        syncBottomEdge()




        scheduleOpticalPipelineRefresh(longArrayOf(0L, 32L, 96L), "attached")

        updateBloomTiltRegistration()

    }



    override fun onWindowVisibilityChanged(visibility: Int) {

        super.onWindowVisibilityChanged(visibility)

        updateBloomTiltRegistration()
        com.stay.liquidglass.rendering.PostureGlass.visibilityChanged(this)

    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        updateBloomTiltRegistration()
        com.stay.liquidglass.rendering.PostureGlass.visibilityChanged(this)
    }



    private fun removeCompanionAfterDetach(view: View) {
        val owner = view.parent as? ViewGroup ?: return
        if (targetAdapter?.deferCompanionRemovalOnDetach == true) {
            Handler(Looper.getMainLooper()).post {
                if (view.parent === owner) owner.removeView(view)
            }
        } else owner.removeView(view)
    }

    private var bottomEdge: com.stay.liquidglass.hook.glasmio.BottomEdgeBlur? = null

    private fun syncBottomEdge() {
        if (!ownsNavigationEdge || targetAdapter?.rendersBottomEdgeInPage == true) return
        if (isAttachedToWindow && config.enabled && config.bottomGradientBlurEnabled &&
            com.stay.liquidglass.config.supportsBottomEdgeBlur(targetAdapter?.key)) {
            if (bottomEdge == null) bottomEdge = com.stay.liquidglass.hook.glasmio.BottomEdgeBlur(this)
        } else {
            bottomEdge?.dispose()
            bottomEdge = null
        }
    }

    override fun onDetachedFromWindow() {
        bottomEdge?.dispose()
        bottomEdge = null
        glasmio?.dispose()
        glasmio = null
        sharedGlass?.dispose()
        sharedGlass = null
        lastSharedVideo = null
        sharedSceneUsesRetainedNode = false
        sharedTabTouch = false
        clearGlasmioTabRequest()
        feedNavigationCollapse?.suspend()
        feedNavigationCollapse = null
        directSelectionSlide = false
        opticalSettleGate.reset()
        exactGeometryWork?.clear()
        exactBloomWork?.clear()
        restingTintAnimator?.cancel()
        restingTintAnimator = null

        if (targetAdapter?.requestedFrameRateMax != null && Build.VERSION.SDK_INT >= 35) {
            setRequestedFrameRate(0f)
        }



        configPollGeneration++

        configPollPending = false

        bloomTiltRegistered = false

        BloomTiltTracker.unregister(this)

        opticalRefreshGeneration++

        navigationRefreshGeneration++

        qqStaticBackdropRefreshGeneration++

        qqStaticBackdropRefreshPending = false

        val root = rootView

        captureListener?.let { listener ->

            if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnPreDrawListener(listener)

        }

        captureListener = null

        sourceVisibilityListener?.let { listener ->

            if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnPreDrawListener(listener)

        }

        sourceVisibilityListener = null

        if (configSyncBroadcastRegistered) unregisterConfigSyncBroadcast()

        firstVisitPageSwitch?.dispose()
        coldTapMotionGate?.cancel()
        appNavigationState?.onHostDetached()



        if (usesSceneVisibilityAnimation()) {

            barVisibilityGeneration++

            barVisibilityAnimating = false

            barVisibilityAnimator?.cancel()

            barVisibilityAnimator = null

            animate().cancel()

            alpha = 1f

            scaleX = 1f

            scaleY = 1f

            translationY = 0f

        }

        originalChromeVisibility.forEach { (view, visibility) -> view.visibility = visibility }

        listOf(

            positionSpring,

            velocitySpring,

            pressSpring,

            scaleXSpring,

            scaleYSpring,

            panelOffsetSpring,

        )

            .forEach(SpringFloat::cancel)

        indicatorVerticalSpring?.snapTo(0f)

        translationX = 0f

        scaleX = 1f

        scaleY = 1f

        backdrop?.recycle()

        backdrop = null






        opticalSurfaceBackdropPadding = 0f

        opticalSurfaceNativeBlurView?.let { blur ->

            disableOpticalSurfaceNativeBlur(blur)

            removeCompanionAfterDetach(blur)

        }

        opticalSurfaceNativeBlurView = null

        opticalSurfaceNativeBlurActive = false

        opticalSurfaceNativeIndicatorView?.let { indicator ->

            disableOpticalSurfaceNativeBlur(indicator)

            indicator.setRenderEffect(null)

            removeCompanionAfterDetach(indicator)

        }

        opticalSurfaceNativeIndicatorView = null

        opticalSurfaceNativeIndicatorActive = false

        opticalSurfaceNativeIndicatorEffectSignature = Long.MIN_VALUE

        opticalSurfaceSurfaceView?.let { surface ->

            surface.visibility = View.GONE

            removeCompanionAfterDetach(surface)

        }

        opticalSurfaceSurfaceView = null

        opticalSurfaceSurfaceReady = false

        opticalSurfaceSurfacePipelineActive = false













        navigationSnapshot?.recycle()

        navigationSnapshot = null

        navigationContentRecordedBitmap = null

        navigationCaptureScratch?.recycle()

        navigationCaptureScratch = null

        appNavigationState?.dispose()

        fmStaticSlots.forEach { it?.takeUnless(Bitmap::isRecycled)?.recycle() }

        fmStaticSlots.fill(null)

        fmStaticIconsPopulated = false

        fmLastCaptureSignature = Long.MIN_VALUE


        outerRenderNode.setRenderEffect(null)
        actionGlassNode.setRenderEffect(null)
        actionGlassNode.discardDisplayList()
        actionGlassShader = null
        actionGlassEffect = null
        actionGlassKey = null
        mainGlassNode.setRenderEffect(null)
        mainGlassNode.discardDisplayList()
        mainGlassShader = null
        mainGlassEffect = null
        mainGlassKey = null

        tabsBackdropNode.setRenderEffect(null)

        indicatorCombinedNode.setRenderEffect(null)

        indicatorRenderNode.setRenderEffect(null)

        indicatorShadowNode.setRenderEffect(null)

        indicatorCausticsNode.setRenderEffect(null)

        liveBackdropNode.setRenderEffect(null)

        navigationContentNode.setRenderEffect(null)

        outerRenderNode.discardDisplayList()

        tabsBackdropNode.discardDisplayList()

        indicatorCombinedNode.discardDisplayList()
        indicatorReturnLayers?.release()
        indicatorReturnLayers = null
        sampledSpecularSource.discardDisplayList()
        sampledFinishInputs.clear()
        sampledSpecularLens.setRenderEffect(null)
        sampledSpecularLens.discardDisplayList()
        clearIndicatorEffectCache()
        indicatorInputRecording.clear()
        specularInputRecording.clear()
        localMainInputRecording.clear()
        collapseBlurInputRecording.clear()
        collapseBlurEffect = null
        collapseHiddenInputRecording.clear()
        collapseHiddenEffect = null
        settledCollapseSceneInputs.clear()
        settledCollapseTabsEffect = null
        settledCollapseBlurEffect = null
        localActionInputRecording.clear()

        indicatorRenderNode.discardDisplayList()

        indicatorShadowNode.discardDisplayList()

        indicatorCausticsNode.discardDisplayList()

        liveBackdropNode.discardDisplayList()

        navigationContentNode.discardDisplayList()

        liveBackdropActive = false

        liveBackdropSignature = Long.MIN_VALUE

        pendingBackdropSignature = Long.MIN_VALUE

        pendingBackdropStableFrames = 0

        liveBackdropStableOffsetX = Int.MIN_VALUE

        liveBackdropStableOffsetY = Int.MIN_VALUE

        outerGlassEffect = null

        opticalSurfaceOuterGlassEffect = null

        tabsBackdropEffect = null

        disableMiuiBackgroundBlur()

        super.onDetachedFromWindow()

    }



    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {

        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) glasmio?.refreshTheme()
        if (!hasWindowFocus) feedNavigationCollapse?.suspend()
        if (!hasWindowFocus) firstVisitPageSwitch?.cancel()
        if (!hasWindowFocus) {
            coldTapMotionGate?.cancel()
            glasmio?.clearPendingPage()
            clearGlasmioTabRequest()
        }
        updateBloomTiltRegistration()
        com.stay.liquidglass.rendering.PostureGlass.visibilityChanged(this)
        appNavigationState?.onHostWindowFocusChanged(hasWindowFocus)

        if (hasWindowFocus && managesWindowNavigationInsets) {

            context.findActivity()?.let { activity ->

                if (appNavigationState?.forceNavigationBarImmersed(this) == false) {

                    GlassInstaller.setNavigationBarImmersion(activity, false)

                } else if (targetAdapter?.navigationImmersionOverride != null) {

                    GlassInstaller.updateAdapterNavigationBarForPage(activity)

                } else {

                    GlassInstaller.ensureNavigationBarImmersion(activity)

                }

            }

        }

        if (!hasWindowFocus && targetAdapter?.hasPerFrameScene == true) {






            appNavigationState?.onHostFocusLost()

        }

        if (targetAdapter?.liveBackdropFramePump != true && targetAdapter?.continuousFramePump != true &&
            appNavigationState?.needsContinuousHomeFrames(selectedIndex) != true) return

        if (hasWindowFocus) {

            postInvalidateOnAnimation()

        }

    }








    private fun usesSceneVisibilityAnimation(): Boolean =

        targetAdapter?.sceneVisibilityAnimation == true ||
            context.packageName in SCENE_VISIBILITY_ANIMATION_PACKAGES








internal fun updateAnimatedVisibility(shouldShow: Boolean, skipExitAnimation: Boolean = false,
                                     skipEntranceAnimation: Boolean = false) {

        if (shouldShow && barVisibilityInitialized && !barVisibilityTarget && sharedNavigation) {
            sharedGlass?.let { panel ->
                if (feedCollapseProgress > 0f && feedCollapseProgress < 1f) {
                    feedNavigationCollapse?.deactivate()
                }
                clearLiveBackdropForAdapter()
                updateSharedGlass(panel)
                panel.restoreNavigation()
            }
        }

        if (!barVisibilityInitialized) {

            barVisibilityInitialized = true

            barVisibilityTarget = shouldShow

            barVisibilityAnimating = false

            barVisibilityAnimator?.cancel()

            barVisibilityAnimator = null

            animate().cancel()

            alpha = if (shouldShow) 1f else 0f

            scaleX = if (shouldShow || APP_BAR_EXIT_ANIMATION_SCHEME == "A") 1f else OPTICAL_BAR_HIDDEN_SCALE_X

            scaleY = if (shouldShow || APP_BAR_EXIT_ANIMATION_SCHEME == "A") 1f else OPTICAL_BAR_HIDDEN_SCALE_Y

            translationY = if (shouldShow) 0f else activeBarHiddenTranslationY()

            visibility = if (shouldShow) View.VISIBLE else View.GONE

            return

        }

        if (!shouldShow && skipExitAnimation &&
            (barVisibilityTarget || barVisibilityAnimating || visibility == View.VISIBLE)
        ) {
            barVisibilityTarget = false
            val generation = ++barVisibilityGeneration
            releaseAncestorClipping()
            barVisibilityAnimator?.cancel()
            barVisibilityAnimator = null
            animate().cancel()
            alpha = 0f
            setNativeBarTouchable(navigationSource, false)
            finishBarExit(generation)
            return
        }
        if (shouldShow && skipEntranceAnimation) {
            barVisibilityTarget = true
            ++barVisibilityGeneration
            barVisibilityAnimator?.cancel()
            barVisibilityAnimator = null
            animate().cancel()
            barVisibilityAnimating = false
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
            visibility = View.VISIBLE
            setNativeBarTouchable(navigationSource, true)
            syncOpticalVisibilityCompanions()
            invalidate()
            return
        }
        if (barVisibilityTarget == shouldShow) return



        barVisibilityTarget = shouldShow

        barVisibilityAnimating = true

        val generation = ++barVisibilityGeneration

        releaseAncestorClipping()

        barVisibilityAnimator?.cancel()

        barVisibilityAnimator = null

        animate().cancel()

        if (context.packageName == QQ_PACKAGE) {




            bringToFront()




            translationZ = 0f

        }

        if (targetAdapter?.simpleSceneVisibilityAnimation == true) {
            scaleX = 1f
            scaleY = 1f
            if (shouldShow) visibility = View.VISIBLE
            setNativeBarTouchable(navigationSource, shouldShow)
            animate().alpha(if (shouldShow) 1f else 0f)
                .translationY(if (shouldShow) 0f else activeBarHiddenTranslationY())
                .setDuration(240L)
                .setInterpolator(android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f))
                .setUpdateListener { syncOpticalVisibilityCompanions(); invalidate() }
                .withEndAction {
                    if (generation == barVisibilityGeneration) {
                        animate().setUpdateListener(null)
                        if (shouldShow) {
                            barVisibilityAnimating = false
                            syncOpticalVisibilityCompanions()
                        } else finishBarExit(generation)
                    }
                }.start()
            return
        }






        if (isOpticalSurfaceSelected()) {

            updateOpticalSurfaceSurfaceRenderer(false)

            updateOpticalSurfaceNativeBlur(true)

            invalidate()

        }

        pivotX = width * 0.5f

        pivotY = height.toFloat()

        if (shouldShow) {

            if (visibility != View.VISIBLE) visibility = View.VISIBLE


            setNativeBarTouchable(navigationSource, true)



            if (alpha <= 0.001f) {

                scaleX = if (APP_BAR_EXIT_ANIMATION_SCHEME == "A") 1f else OPTICAL_BAR_HIDDEN_SCALE_X

                scaleY = if (APP_BAR_EXIT_ANIMATION_SCHEME == "A") 1f else OPTICAL_BAR_HIDDEN_SCALE_Y

                translationY = activeBarHiddenTranslationY()

            }

            if (targetAdapter?.refreshOpticsOnBarShow == true) {

                scheduleOpticalPipelineRefresh(longArrayOf(0L, 16L, 48L, 96L), "weibo-show")

                scheduleNavigationSnapshotRefresh(longArrayOf(0L, 48L, 120L))

            }

            animateVisibilityFrameDriven(

                targetAlpha = 1f,

                targetScaleX = OPTICAL_BAR_SHOW_OVERSHOOT_X,

                targetScaleY = OPTICAL_BAR_SHOW_OVERSHOOT_Y,

                targetTranslationY = -OPTICAL_BAR_SHOW_LIFT_DP * density,

                duration = OPTICAL_BAR_SHOW_EXPAND_MS,

                interpolator = OPTICAL_BAR_SHOW_INTERPOLATOR,

                generation = generation,

            ) {

                if (generation == barVisibilityGeneration && barVisibilityTarget) {

                    animateVisibilityFrameDriven(

                        targetAlpha = 1f,

                        targetScaleX = 1f,

                        targetScaleY = 1f,

                        targetTranslationY = 0f,

                        duration = OPTICAL_BAR_SHOW_SETTLE_MS,

                        interpolator = OPTICAL_BAR_SETTLE_INTERPOLATOR,

                        generation = generation,

                    ) {

                        if (generation == barVisibilityGeneration && barVisibilityTarget) {

                            alpha = 1f

                            scaleX = 1f

                            scaleY = 1f

                            translationY = 0f

                            barVisibilityAnimating = false

                            restoreQqSteadyStateZ()

                            syncOpticalVisibilityCompanions()

                            postInvalidateOnAnimation()

                        }

                    }

                }

            }

        } else {

            if (visibility != View.VISIBLE) visibility = View.VISIBLE



            setNativeBarTouchable(navigationSource, false)

            if (APP_BAR_EXIT_ANIMATION_SCHEME == "A") {
                animateVisibilityFrameDriven(
                    targetAlpha = 0f,
                    targetScaleX = 1f,
                    targetScaleY = 1f,
                    targetTranslationY = activeBarHiddenTranslationY(),
                    duration = OPTICAL_BAR_SCHEME_A_EXIT_MS,
                    interpolator = OPTICAL_BAR_SCHEME_A_EXIT_INTERPOLATOR,
                    generation = generation,
                ) {
                    finishBarExit(generation)
                }
            } else {
                animateVisibilityFrameDriven(
                    targetAlpha = 0f,
                    targetScaleX = OPTICAL_BAR_HIDDEN_SCALE_X,
                    targetScaleY = OPTICAL_BAR_HIDDEN_SCALE_Y,
                    targetTranslationY = visibilityHiddenTranslationY(),
                    duration = OPTICAL_BAR_VISIBILITY_DURATION_MS,
                    interpolator = OPTICAL_BAR_HIDE_INTERPOLATOR,
                    generation = generation,
                ) {
                    finishBarExit(generation)
                }
            }

        }

    }



    private fun finishBarExit(generation: Int) {
        if (generation != barVisibilityGeneration || barVisibilityTarget) return
        barVisibilityAnimating = false
        visibility = View.INVISIBLE
        liveBackdropSignature = Long.MIN_VALUE
        pendingBackdropSignature = Long.MIN_VALUE
        pendingBackdropStableFrames = 0

        restoreQqSteadyStateZ()
        syncOpticalVisibilityCompanions()
    }






    private fun animateVisibilityFrameDriven(

        targetAlpha: Float,

        targetScaleX: Float,

        targetScaleY: Float,

        targetTranslationY: Float,

        duration: Long,

        interpolator: TimeInterpolator,

        generation: Int,

        onEnd: () -> Unit,

    ) {

        val startAlpha = alpha

        val startScaleX = scaleX

        val startScaleY = scaleY

        val startTranslationY = translationY

        val animator = ValueAnimator.ofFloat(0f, 1f).apply {

            this.duration = duration

            this.interpolator = interpolator

            addUpdateListener { valueAnimator ->

                if (generation != barVisibilityGeneration) return@addUpdateListener

                val progress = valueAnimator.animatedValue as Float

                alpha = lerp(startAlpha, targetAlpha, progress)

                scaleX = lerp(startScaleX, targetScaleX, progress)

                scaleY = lerp(startScaleY, targetScaleY, progress)

                translationY = lerp(startTranslationY, targetTranslationY, progress)

                if (targetAdapter?.releaseOutlineClipping == true) releaseAncestorClipping()

                syncOpticalVisibilityCompanions()

                postInvalidateOnAnimation()


                if (targetAdapter?.usesNativeOpticalBlur == true) {

                    opticalSurfaceNativeBlurView?.postInvalidateOnAnimation()

                    rootView.postInvalidateOnAnimation()

                }

            }

            addListener(object : AnimatorListenerAdapter() {

                private var cancelled = false



                override fun onAnimationCancel(animation: Animator) {

                    cancelled = true

                }



                override fun onAnimationEnd(animation: Animator) {

                    if (barVisibilityAnimator === this@apply) {

                        barVisibilityAnimator = null

                    }

                    if (!cancelled && generation == barVisibilityGeneration) onEnd()

                }

            })

        }

        barVisibilityAnimator = animator

        animator.start()

    }



    private fun opticalHiddenTranslationY(): Float =

        max(height * OPTICAL_BAR_HIDDEN_TRANSLATION_FRACTION, 48f * density)






    private fun visibilityHiddenTranslationY(): Float =

        targetAdapter?.hiddenBarTranslationPx(height, density) ?: opticalHiddenTranslationY()

    private fun activeBarHiddenTranslationY(): Float =
        targetAdapter?.sceneExitTranslationPx(height,density) ?:
        if (APP_BAR_EXIT_ANIMATION_SCHEME == "A") height.toFloat() else visibilityHiddenTranslationY()



    private fun restoreQqSteadyStateZ() {

        if (context.packageName != QQ_PACKAGE) return

        translationZ = 0f

    }




internal fun syncOpticalVisibilityCompanions() {
        if (appNavigationState?.syncVisibilityCompanion(this, selectedIndex) == true) return

        if (targetAdapter?.usesOpticalSurfacePipeline != true &&
            targetAdapter?.usesDirectOpticalBackdropMode != true &&
            targetAdapter?.retainsOpticalSurfaceWhenBarHidden != true &&

            context.packageName != MEITUAN_TAKEOUT_PACKAGE

        ) return

        val visibleDuringTransition = appNavigationState?.opticalSurfaceVisibleDuringTransition(
            visibility, alpha,
        ) ?: (barVisibilityTarget || barVisibilityAnimating)

        opticalSurfaceSurfaceView?.let { surface ->

            val overflow = opticalSurfaceSurfaceOverflowPx().toFloat()

            surface.pivotX = surface.width * 0.5f

            surface.pivotY = (surface.height - overflow).coerceAtLeast(0f)







            if (targetAdapter?.opticalSurfaceFollowsBarTransform == false) {

                surface.scaleX = 1f

                surface.scaleY = 1f

                surface.translationY = 0f

            } else {

                surface.scaleX = scaleX

                surface.scaleY = scaleY

                surface.translationY = translationY

            }

            surface.alpha = alpha

            if (appNavigationState?.directOpticalBackdropActive() == true) {





                if (surface.visibility != View.VISIBLE) surface.visibility = View.VISIBLE

                return@let

            }





            val wantsOpticalSurface = wantsRootSurfaceOpticalPipeline() &&
                appNavigationState?.allowsOpticalSurfacePipeline() != false &&

                (visibleDuringTransition || targetAdapter?.retainsOpticalSurfaceWhenBarHidden == true)

            if (wantsOpticalSurface && !opticalSurfaceSurfacePipelineActive &&

                !opticalSurfaceSurfaceReady && !barVisibilityAnimating

            ) {










                if (surface.visibility != View.VISIBLE) surface.visibility = View.VISIBLE

            } else {

                surface.visibility = if (

                    wantsOpticalSurface && opticalSurfaceSurfacePipelineActive

                ) View.VISIBLE else View.GONE

            }

        }

        opticalSurfaceNativeBlurView?.let { blur ->

            blur.pivotX = blur.width * 0.5f

            blur.pivotY = blur.height.toFloat()

            blur.scaleX = scaleX

            blur.scaleY = scaleY

            blur.translationY = translationY

            blur.alpha = alpha

            if (!visibleDuringTransition) blur.visibility = View.INVISIBLE

        }

    }



    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {



        super.onSizeChanged(w, h, oldw, oldh)

        liveBackdropActive = false

        liveBackdropSignature = Long.MIN_VALUE

        outerRect.set(0f, 0f, w.toFloat(), h.toFloat())

        rebuildBarPath()

        invalidateOutline()

        configureGlassEffects()

        if (targetAdapter?.usesDirectOpticalBackdropMode == true) {

            post {

                if (!isAttachedToWindow) return@post

                syncBackdropRendererMode()

            }

        }

        requestQqStaticBackdropRefresh(64L)

        logGeometryIfChanged("size")

    }



    override fun onConfigurationChanged(newConfig: Configuration) {

        super.onConfigurationChanged(newConfig)
        glasmio?.refreshTheme()

        if (managesWindowNavigationInsets) context.findActivity()?.let { activity ->
            if (appNavigationState?.forceNavigationBarImmersed(this) != false) {
                GlassInstaller.ensureNavigationBarImmersion(activity)
            }
        }




        detectedContentDark = null

        lastThemeProbe = 0L

        beginThemeTransition(resizeSourceAfterSettle = false)

        scheduleOpticalPipelineRefresh(longArrayOf(0L, 48L, 160L, 360L), "config")

        scheduleNavigationSnapshotRefresh(longArrayOf(240L, 720L, 1_500L))

        requestQqStaticBackdropRefresh(220L)

        logGeometryIfChanged("config-now", force = true)

        listOf(16L, 80L, 180L, 360L, 720L).forEach { delay ->

            postDelayed({ logGeometryIfChanged("config+$delay", force = true) }, delay)

        }

        invalidate()

    }



    private fun scheduleOpticalPipelineRefresh(delays: LongArray, reason: String) {

        val generation = ++opticalRefreshGeneration

        for (delay in delays) {

            postDelayed({

                if (!isAttachedToWindow || generation != opticalRefreshGeneration) return@postDelayed






                liveBackdropSignature = Long.MIN_VALUE

                pendingBackdropSignature = Long.MIN_VALUE

                pendingBackdropStableFrames = 0

                configureGlassEffects()

                invalidate()

                logGeometryIfChanged("$reason+$delay", force = true)

            }, delay)

        }

    }



    internal fun scheduleNavigationSnapshotRefresh(delays: LongArray) {





        if (context.packageName != QQ_PACKAGE && targetAdapter?.supportsScheduledNavigationSnapshotRefresh != true) return

        val generation = ++navigationRefreshGeneration

        for (delay in delays) {

            postDelayed({

                if (!isAttachedToWindow || generation != navigationRefreshGeneration) return@postDelayed

                navigationSnapshotSignature = Long.MIN_VALUE

                pendingNavigationSignature = Long.MIN_VALUE

                pendingNavigationStableFrames = 0

                invalidate()

            }, delay)

        }

    }



    private fun requestQqStaticBackdropRefresh(delayMs: Long = 0L) {

        if (context.packageName != QQ_PACKAGE) return

        val generation = ++qqStaticBackdropRefreshGeneration

        liveBackdropSignature = Long.MIN_VALUE

        pendingBackdropSignature = Long.MIN_VALUE

        pendingBackdropStableFrames = 0

        if (delayMs <= 0L) {

            qqStaticBackdropRefreshPending = false

            postInvalidateOnAnimation()

            return

        }

        postDelayed({

            if (!isAttachedToWindow || generation != qqStaticBackdropRefreshGeneration) return@postDelayed

            qqStaticBackdropRefreshPending = false

            liveBackdropSignature = Long.MIN_VALUE

            pendingBackdropSignature = Long.MIN_VALUE

            pendingBackdropStableFrames = 0

            postInvalidateOnAnimation()

        }, delayMs)

    }



    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {

        super.onLayout(changed, left, top, right, bottom)

        if (changed) logGeometryIfChanged("layout")

    }



    override fun onDraw(canvas: Canvas) {
        if (useGlasmio) return



        if (capturing) return

        super.onDraw(canvas)
        if (sharedGlass == null) updateTiltRefractionEffects()

        if (opticalSurfaceSurfacePipelineActive &&
            appNavigationState?.holdDirectBackdropUntilOpticalFrame(
                liveBackdropActive, liveBackdropNode.hasDisplayList(),
            ) != true) return

        if (targetAdapter?.retainsLiveOpticalBlur != true || !liveBackdropActive)
            sharedOpticalBlurPrepared = false

        val appWantsHostPanel = appNavigationState?.beforeHostDraw(
            this, navigationSource as? ViewGroup,
        ) ?: true

        if (canvas.isHardwareAccelerated && !config.solidBarEnabled &&
            (SystemClock.uptimeMillis() >= barAnimationPriorityUntil ||
                targetAdapter?.keepsBackdropDuringTapTransition == true) &&
            !compositorBlurBehind && appNavigationState?.maintainsCompositorSamplingWithoutSurface() != true &&

            !(captureListener != null && liveBackdropActive)

        ) {

            prepareLiveBackdropScene()

        }

        if (context.packageName != QQ_PACKAGE) {

            updateDetectedContentTheme()

        }






        sharedPanelVisible = appWantsHostPanel
        if (!appWantsHostPanel) {

            return

        }

        if (sharedGlass == null) drawGlassPanel(canvas, isDarkGlass())








        if (targetAdapter?.liveBackdropFramePump == true &&

            liveBackdropActive && isShown && hasWindowFocus() && windowVisibility == View.VISIBLE && alpha > 0.001f

        ) {

            postInvalidateOnAnimation()

        }


        if (appNavigationState?.needsContinuousHomeFrames(selectedIndex) == true &&

            liveBackdropActive && isShown && hasWindowFocus() && windowVisibility == View.VISIBLE && alpha > 0.001f

        ) {

            postInvalidateOnAnimation()

        }




        if (targetAdapter?.continuousFramePump == true &&

            liveBackdropActive && isShown && hasWindowFocus() && windowVisibility == View.VISIBLE && alpha > 0.001f

        ) {

            postInvalidateOnAnimation()

        }

    }




    private fun outerCornerRadiusPx(): Float {
        val radiusFraction = config.cornerRadiusPercent / 100f
        animatedPanelCornerExtent?.let { return it * radiusFraction }
        val extent = min(width.toFloat(), height.toFloat())
        val reference = appNavigationState?.panelCornerReferenceExtentPx()
        val expanded = (reference?.coerceIn(0f, extent) ?: extent) * radiusFraction
        if (compoundCollapseProgress == 0f) return expanded
        return expanded + (compoundMainRect.height() / 2f - expanded) * compoundCollapseProgress
    }














    private inline fun <T> traceOpticalWork(name: String, block: () -> T): T {
        if (!false || !android.os.Trace.isEnabled()) return block()
        android.os.Trace.beginSection(name)
        return try { block() } finally { android.os.Trace.endSection() }
    }

    private val navigationColors
        get() = (appNavigationState as? com.stay.liquidglass.hook.adapters.NavigationColorSource)?.navigationColors

    private fun indicatorFill(dark: Boolean, accent: Int, alpha: Float): Int {
        return navigationColors?.indicatorFill(config.surfaceTintColor(dark), alpha / 0.10f)
            ?: com.stay.liquidglass.rendering.BottomBarIndicatorStyle.restingFill(
                dark, config.selectedAccent, accent, alpha)
    }

    private fun drawRestingIndicatorFill(canvas: Canvas, path: Path, dark: Boolean) {
        val blend = if (config.liquidGlassEnabled && !config.solidBarEnabled)
            targetAdapter?.glassSurfaceFillBlendMode(dark) else null
        val color = fillPaint.color
        if (blend != null) {
            fillPaint.color = (color and 0xff000000.toInt()) or (surfaceContainerColor(dark) and 0x00ffffff)
            fillPaint.blendMode = blend
        }
        canvas.drawPath(path, fillPaint)
        if (blend != null) {
            fillPaint.blendMode = null
            fillPaint.color = color
        }
    }

    private fun drawGlassPanel(canvas: Canvas, dark: Boolean) =
        traceOpticalWork("LiquidTab.PanelCPU") { drawGlassPanelContent(canvas, dark) }

    private fun drawGlassPanelContent(canvas: Canvas, dark: Boolean) {
        val panelScaleX = 1f + (outerPanelScale - 1f) *
            (if (followsBottomBarMaterial) 0.65f else 1f)
        val layout = adapterBarLayout()
        if (layout == null) {
            drawGlassPanelSurface(canvas, dark, outerPanelScale, width / 2f, scaleX = panelScaleX)
            return
        }
        val left = canvas.save()
        canvas.translate(panelFollowOffset(layout.mainWidth), 0f)
        if (compoundCollapseProgress > 0f || animatedPanelCornerExtent != null) clipPath.set(compoundMainPath)
        else clipPath.setBottomBarSquircle(compoundMainRect, outerCornerRadiusPx(), config.cornerSmoothing)
        drawGlassPanelSurface(canvas, dark, outerPanelScale, compoundMainRect.centerX(), compoundMainRect, panelScaleX)
        canvas.restoreToCount(left)
        if (layout.actionSize > 0f) {
            val right = canvas.save()
            clipPath.reset()
            clipPath.addOval(compoundActionRect, Path.Direction.CW)
            drawGlassPanelSurface(canvas, dark, 1f + 0.08f * (appNavigationState?.actionButtonPressProgress() ?: 0f), layout.actionLeft + layout.actionSize / 2f, compoundActionRect)
            canvas.restoreToCount(right)
        }
        if (compoundCollapseProgress > 0f || animatedPanelCornerExtent != null) {
            clipPath.set(compoundMainPath)
            clipPath.addPath(compoundActionPath)
        } else rebuildBarPath()
    }

    private fun drawGlassPanelSurface(canvas: Canvas, dark: Boolean, panelScale: Float, pivotX: Float,
        panelBounds: RectF = outerRect, scaleX: Float = panelScale) {

        val appVideoBackdrop = appNavigationState?.videoBackdrop()
        if (appVideoBackdrop != null) {

            val now = SystemClock.uptimeMillis()

            if (now - lastAppVideoDiagLog >= 1000L) {

                lastAppVideoDiagLog = now

                appNavigationState?.logDiagnostic(

                    "glass dark=$dark live=$liveBackdropActive " +

                        "bmp=${!appVideoBackdrop.bitmap.isRecycled} hw=${canvas.isHardwareAccelerated} " +

                        "eff=${outerGlassEffect != null} shared=${sharedOpticalBlurEffect != null} " +

                        "reuse=$reuseOpticalBlur blurBehind=$compositorBlurBehind",

                )

            }

        }

        val appChromeFade = appNavigationState?.hostChromeAlpha(this, selectedIndex) ?: 1f




        val appChromeLayer = if (appChromeFade < 1f) {

            canvas.saveLayerAlpha(

                0f,

                0f,

                width.toFloat(),

                height.toFloat(),

                (appChromeFade * 255).roundToInt().coerceIn(0, 255),

            )

        } else {

            -1

        }

        canvas.save()

        val pivotY = if ((compoundCollapseProgress > 0f || animatedPanelCornerExtent != null) && panelBounds !== outerRect)
            panelBounds.centerY() else height / 2f
        canvas.scale(scaleX, panelScale, pivotX, pivotY)

        if (appNavigationState?.drawsPanelAmbientShadow() != false) {
            traceOpticalWork("LiquidTab.Panel.Shadow") { drawPanelAmbientShadow(canvas, dark, appChromeFade, panelBounds) }
        }
        appNavigationState?.drawAdditionalAmbientShadow(canvas, dark, appChromeFade)

        val inverseContour = panelContourInverse.takeIf { panelBounds === outerRect }
        val materialSave = if (inverseContour == null) canvas.save() else canvas.saveLayer(panelBounds, null)
        if (inverseContour == null) canvas.clipPath(clipPath)





        if (animatedPanelCornerExtent != null && panelBounds === compoundMainRect) canvas.clipRect(panelBounds)
        else canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())




        if (hasUsableBackdrop() && !config.solidBarEnabled) {
            traceOpticalWork("LiquidTab.Panel.Backdrop") {
                if (panelBounds === compoundActionRect && adapterBarLayout()?.localActionOptics == true)
                    drawLocalActionGlass(canvas, panelBounds)
                else if (panelBounds === compoundMainRect && adapterBarLayout()?.localMainOptics == true)
                    drawLocalActionGlass(canvas, panelBounds, mainPanel = true)
                else drawOuterGlass(canvas)
            }
        }








        val isExiting = barVisibilityAnimating && !barVisibilityTarget

        if (!isExiting || alpha > 0.7f) {

            val configuredFillColor = surfaceContainerColor(dark)

            val baseFillColor = if (config.solidBarEnabled) {

                Color.argb(

                    255,

                    Color.red(configuredFillColor),

                    Color.green(configuredFillColor),

                    Color.blue(configuredFillColor),

                )

            } else {

                configuredFillColor

            }

            val action = if (panelBounds === compoundActionRect) adapterBarLayout() else null
            val actionColor = action?.actionFillColor
            val styledFill = if (actionColor != null && action?.actionFillUsesOnlySurfaceOpacity == true) {
                (actionColor and 0x00ffffff) or (Color.alpha(surfaceContainerColor(false)) shl 24)
            } else adapterSurfaceOpacity(
                actionColor?.let {
                    androidx.core.graphics.ColorUtils.blendARGB(it, Color.WHITE,
                        0.25f * (appNavigationState?.actionButtonPressProgress() ?: 0f))
                } ?: targetAdapter?.glassSurfaceFillColor(dark, selectedIndex, baseFillColor) ?: baseFillColor)
            val fillColor = if (!config.solidBarEnabled || targetAdapter?.absoluteBarOpacity(config) != null) styledFill else {
                val solidAlpha = if (appNavigationState?.appliesPageTintToSolidFill == true)
                    (255f * pageTintFraction()).roundToInt() else 255
                (styledFill and 0x00ffffff) or (solidAlpha shl 24)
            }
            val effectiveFillAlpha = if (isExiting) {

                val fadeProgress = ((0.7f - alpha) / 0.7f).coerceIn(0f, 1f)

                (Color.alpha(fillColor) * (1f - fadeProgress)).toInt().coerceIn(0, 255)

            } else {

                Color.alpha(fillColor)

            }

            fillPaint.color = Color.argb(

                effectiveFillAlpha,

                Color.red(fillColor),

                Color.green(fillColor),

                Color.blue(fillColor),

            )

            val fillBlend = if (config.solidBarEnabled) null else targetAdapter?.glassSurfaceFillBlendMode(dark)
            if (fillBlend != null) fillPaint.blendMode = fillBlend
            if (inverseContour == null) canvas.drawPath(clipPath, fillPaint) else canvas.drawRect(panelBounds, fillPaint)
            if (fillBlend != null) fillPaint.blendMode = null

            if (config.outlineEnabled) {

                val innerHighlight = targetAdapter?.featheredInnerPanelHighlight != false
                val action = panelBounds === compoundActionRect
                val movingEdge = if (innerHighlight && (action || panelBounds === compoundMainRect) &&
                    compoundCollapseProgress > 0f && compoundCollapseProgress < 1f) {
                    traceOpticalWork("LiquidTab.Panel.MovingEdge") {
                        if (action) animatedActionBloomShader else animatedMainBloomShader
                    }
                } else null
                traceOpticalWork("LiquidTab.Panel.Highlight") { drawBloomStroke(

                    canvas,

                    panelBounds,

                    outerCornerRadiusPx(),

                    com.stay.liquidglass.rendering.GlassEdgeHighlight.panelLightAlpha(
                        dark, config.darkBarHighlightStrength, usesOpticalSurfaceHybridBackdrop()),

                    -45f,

                    outerBloomShader,

                    featherInside = innerHighlight,
                    featherEdgePath = if (innerHighlight) clipPath else null,
                    animatedShader = movingEdge,
                    circle = action,
                    darkTint = targetAdapter?.darkPanelHighlightColor,

                ) }
                if (innerHighlight) {
                    com.stay.liquidglass.rendering.GlassEdgeHighlight.drawPanelHairline(
                        canvas, clipPath, panelHairlinePaint, density, dark)
                }

            }

        }

        if (inverseContour != null) canvas.drawPath(inverseContour, contourErasePaint)
        canvas.restoreToCount(materialSave)

        if (appNavigationState?.drawsPanelAmbientShadow() != false) {
            appNavigationState?.drawPanelEdgeGlow(canvas, clipPath, density)
        }

        canvas.restore()

        if (appChromeLayer >= 0) canvas.restoreToCount(appChromeLayer)

    }









    internal fun drawAdapterAmbientShadow(canvas: Canvas) {
        if (config.glassmioEnabled) return
        val animated = compoundCollapseProgress > 0f || animatedPanelCornerExtent != null
        drawPanelAmbientShadow(canvas, isDarkGlass(), shadowBounds = if (animated) compoundMainRect else outerRect)
        appNavigationState?.drawPanelEdgeGlow(canvas, if (animated) compoundMainPath else clipPath, density)
    }

    internal fun drawAdapterAmbientShadow(canvas: Canvas, bounds: RectF, outline: Path, opacity: Float) {
        if (config.glassmioEnabled) return
        drawPanelAmbientShadow(canvas, isDarkGlass(), opacity, bounds, outline)
    }

    private fun panelShadowOpacity(): Float =
        (appNavigationState?.panelShadowOpacity() ?: 1f).let {
            if (it.isFinite()) it.coerceIn(0f, 1f) else 1f
        }

    private fun drawPanelAmbientShadow(
        canvas: Canvas, dark: Boolean, alphaScale: Float = 1f,
        shadowBounds: RectF = outerRect, outline: Path? = null,
    ) {

        if (shadowBounds.isEmpty || !canvas.isHardwareAccelerated) return

        val action = shadowBounds === compoundActionRect
        val independentPath = adapterBarLayout()?.localMainOptics == true
        val shadowPath = outline ?: if ((compoundCollapseProgress > 0f || animatedPanelCornerExtent != null) &&
            shadowBounds === compoundMainRect) {
            compoundMainPath
        } else if (compoundCollapseProgress > 0f && action) {
            compoundActionPath
        } else if (independentPath) {
            if (action) actionAmbientOutline.apply {
                reset(); addOval(shadowBounds, Path.Direction.CW)
            } else mainAmbientOutline.apply {
                setBottomBarSquircle(shadowBounds, outerCornerRadiusPx(), config.cornerSmoothing)
            }
        } else clipPath
        val panelShadowPaint = if (action) actionPanelShadowPaint else this.panelShadowPaint
        val directionalShadowMaskPaint = if (action) actionDirectionalShadowMaskPaint
            else this.directionalShadowMaskPaint
        panelShadowPaint.color = Color.TRANSPARENT


        val blurDp = targetAdapter?.panelShadowBlurDp ?: PANEL_SHADOW_BLUR_DP
        val panelShadowAlpha = alphaScale.coerceIn(0f, 1f) *
            (targetAdapter?.panelShadowAlphaScale ?: 1f).coerceIn(0f, 1f) * panelShadowOpacity()
        val postureShadow = tiltRefractionEnabled && config.liquidGlassEnabled &&
            !config.solidBarEnabled && lastTiltOpticsX.isFinite() && lastTiltOpticsY.isFinite()
        if (postureShadow && !shadowReferenceX.isFinite()) {
            shadowReferenceX = lastTiltOpticsX
            shadowReferencePitch = kotlin.math.atan2(-lastTiltOpticsY, -lastTiltOpticsZ)
        }
        val shadowTiltX = if (postureShadow)
            ((lastTiltOpticsX - shadowReferenceX) * 2.4f).coerceIn(-1f, 1f) else 0f
        val pitchDelta = if (postureShadow)
            kotlin.math.atan2(-lastTiltOpticsY, -lastTiltOpticsZ) - shadowReferencePitch else 0f
        val shadowTiltY = (kotlin.math.atan2(kotlin.math.sin(pitchDelta),
            kotlin.math.cos(pitchDelta)) * 3f).coerceIn(-1f, 1f)
        val postureMagnitude = if (postureShadow)
            sqrt(lastTiltOpticsX * lastTiltOpticsX + lastTiltOpticsY * lastTiltOpticsY).coerceIn(0f, 1f)
            else 0f
        val shadowStrength = if (postureShadow) targetAdapter?.tiltShadowStrength ?: 1f else 1f

        panelShadowPaint.setShadowLayer(

            blurDp * density * (1f + 0.12f * postureMagnitude),

            0f,

            0f,

            Color.argb(

                ((if (dark) PANEL_SHADOW_ALPHA else PANEL_LIGHT_SHADOW_ALPHA) *

                    255f * panelShadowAlpha * shadowStrength).toInt().coerceIn(0, 255),

                0,

                0,

                0,

            ),

        )

        val mask = if (postureShadow &&
            (kotlin.math.abs(shadowTiltX) + kotlin.math.abs(shadowTiltY) > 0.004f))
            (if (action) actionDirectionalShadowMask else directionalShadowMask) else null
        val shadowPadding = blurDp * density * 3.5f
        val antialiasContour = panelContourInverse != null && outline == null && shadowBounds === outerRect
        val contourSave = if (antialiasContour) canvas.saveLayer(
            shadowBounds.left - shadowPadding, shadowBounds.top - shadowPadding,
            shadowBounds.right + shadowPadding, shadowBounds.bottom + shadowPadding, null,
        ) else -1
        val shadowSave = if (mask != null) canvas.saveLayer(
            shadowBounds.left - shadowPadding, shadowBounds.top - shadowPadding,
            shadowBounds.right + shadowPadding, shadowBounds.bottom + shadowPadding, null
        ) else canvas.save()

        if (!antialiasContour) canvas.clipOutPath(shadowPath)

        canvas.drawPath(shadowPath, panelShadowPaint)
        if (mask != null) {
            mask.setFloatUniform("bounds", shadowBounds.left, shadowBounds.top, shadowBounds.right, shadowBounds.bottom)
            mask.setFloatUniform("tilt", shadowTiltX, shadowTiltY)
            directionalShadowMaskPaint.shader = mask
            canvas.drawRect(shadowBounds.left - shadowPadding, shadowBounds.top - shadowPadding,
                shadowBounds.right + shadowPadding, shadowBounds.bottom + shadowPadding, directionalShadowMaskPaint)
        }

        canvas.restoreToCount(shadowSave)

        if (dark) {
            panelShadowPaint.setShadowLayer(
                10f * density, 0f, 0f,
                Color.argb((0.08f * 255f * panelShadowAlpha).toInt(), 255, 255, 255),
            )
            canvas.save()
            if (!antialiasContour) canvas.clipOutPath(shadowPath)
            canvas.drawPath(shadowPath, panelShadowPaint)
            canvas.restore()
        }
        if (contourSave >= 0) {
            canvas.drawPath(shadowPath, contourErasePaint)
            canvas.restoreToCount(contourSave)
        }

    }












    override fun draw(canvas: Canvas) {
        if (capturing) return
        super.draw(canvas)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (isGlasmioNavigation || (xhsTopAction != null && useGlasmio)) {
            if (!capturing && canvas.isHardwareAccelerated) glasmio?.drawMaterial(canvas)
            return
        }

        if (capturing) return

        (if (nativeSelectionReliable) resolveSelectedFromViewState() else null)?.let { resolved ->

            if (firstVisitPageSwitch?.waiting == true || coldTapMotionGate?.waiting == true) return@let
            if (appNavigationState?.acceptNativeNavigationSelection(
                    resolved, SystemClock.uptimeMillis(),
                ) == false
            ) return@let

            val effectiveResolved = if (isNavigationEntryDisabled(resolved)) {

                nearestSelectableIndex(resolved)

            } else {

                resolved

            }

            if (effectiveResolved == requestedGlasmioTab) clearGlasmioTabRequest()

            if (isFirstVisitPage(effectiveResolved)) {
                firstVisitPageSwitch?.observe(effectiveResolved, slotCount)
            }

            if (!selectionInitialized) {

                selectionInitialized = true

                selectedIndex = effectiveResolved

                dragTarget = visualPositionForNavigationIndex(effectiveResolved)

                positionSpring.snapTo(dragTarget)

            } else if (effectiveResolved != selectedIndex) {

                selectedIndex = effectiveResolved

                animateToIndex(
                    effectiveResolved,
                    includePress = !touching,
                    prioritizePageTransition = false,
                )

                requestQqStaticBackdropRefresh(120L)

            }

        }

        if (!isBarVisualStateAnimating() && navigationSource?.isAttachedToWindow == true &&
            isFirstVisitPage(selectedIndex)) {
            firstVisitPageSwitch?.seed(selectedIndex, slotCount)
        }

        if (opticalSurfaceSurfacePipelineActive) {

            val holdForOpticalFrame = appNavigationState?.holdDirectBackdropUntilOpticalFrame(
                liveBackdropActive, liveBackdropNode.hasDisplayList(),
            ) == true

            if (holdForOpticalFrame) {



            } else {



            val animating = isBarVisualStateAnimating()
            val terminalFrame = opticalSettleGate.shouldRender(animating, false) && !animating
            when (appNavigationState?.shouldQueueOpticalRenderFromUi(animating)) {
                true -> queueOpticalSurfaceRender()
                false -> if (terminalFrame) queueOpticalSurfaceRender()
                null -> renderOpticalSurfaceSurface()
            }

            if (targetAdapter?.needsContinuousOpticalSurfaceFrames(selectedIndex) == true) {
                postInvalidateOnAnimation()
            }

            return

            }

        }

        if (xhsChannelGlass && useGlasmio) {
            val inset = 4f * density
            val slot = (width - 2 * inset) / slotCount
            val center = inset + (indicatorPosition + .5f) * slot
            val adaptive = activeTopBarTabs()?.indicator(center, slot, width, inset)
            val rect = appNavigationState?.indicatorHorizontalGeometry(
                adaptive?.first ?: center, adaptive?.second ?: slot) ?: adaptive
            glasmio?.let {
                it.channelLens(rect?.first ?: center, rect?.second ?: slot, pressProgress)
                it.drawMaterial(canvas)
            }
            return
        }
        sharedGlass?.let { panel ->
            if (!sharedPanelVisible || capturing || !canvas.isHardwareAccelerated) {
                super.dispatchDraw(canvas)
                return
            }
            if (captureListener == null) updateSharedGlass(panel)
            val drawArtwork = appNavigationState?.drawsNavigationContent() != false
            if (sharedNavigation && drawArtwork) {
                val key = appNavigationState?.glasmioArtworkKey()
                    ?: true.takeIf { targetAdapter?.staticGlasmioArtwork == true }
                panel.record(key, appNavigationState?.actionButtonPressProgress() ?: 0f, ::recordGlasmioTabs)
            }
            val chrome = if (sharedNavigation && drawArtwork)
                appNavigationState?.hostChromeAlpha(this, selectedIndex) ?: 1f else 1f
            panel.drawMaterial(canvas, chrome)
            super.dispatchDraw(canvas)
            if (drawArtwork) {
                if (sharedNavigation) appNavigationState?.drawGlasmioFoldArtwork(canvas)
                else drawNavigationSource(canvas)
            }
            return
        }
        super.dispatchDraw(canvas)







        if (appNavigationState?.drawsNavigationContent() != false) {

            if (usesOpticalSurfaceHybridBackdrop() || !config.liquidGlassEnabled ||
                targetAdapter?.foregroundNavigationOverSelection == true) {

                drawSelectionWithFade(canvas, isDarkGlass())

                val customForeground = appNavigationState?.drawForeground(
                    canvas,
                    adapterNavigationFrame(1f),
                    foregroundNavigationClipPath(),
                ) { drawNavigationSource(canvas) } == true
                if (!customForeground) {
                    drawNavigationSource(canvas)
                }

            } else {

                drawNavigationSource(canvas)

                drawSelectionWithFade(canvas, isDarkGlass())

            }

        }

        if (context.packageName == QQ_PACKAGE) drawQqBadgeOverlay(canvas)

    }



    fun invalidateProjectionCache() {

        navigationSnapshotSignature = Long.MIN_VALUE

        liveBackdropSignature = Long.MIN_VALUE

        pendingNavigationSignature = Long.MIN_VALUE

        postInvalidateOnAnimation()

    }



    private fun suppressThemePillNativeIndicator() {

        val pill = navigationSource as? ViewGroup ?: return

        if (pill.width <= 0) return

        var suppressed = false

        for (i in 0 until pill.childCount) {

            val child = pill.getChildAt(i)

            if (child.javaClass.simpleName == "OverlayView" &&

                child.width >= pill.width / 5f &&

                child.visibility != View.INVISIBLE

            ) {

                child.visibility = View.INVISIBLE

                suppressed = true

            }

        }

        if (suppressed) {




            invalidateProjectionCache()

        }

    }



    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            (isGlasmioNavigation || (sharedGlass != null && sharedNavigation))) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        if (isGlasmioNavigation) return glasmio?.view?.dispatchTouchEvent(event) ?: false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) glasmioFirstContent = null



        if (sharedTabTouch && event.actionMasked != MotionEvent.ACTION_DOWN) {
            val finished = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL
            if (finished) sharedTabTouch = false
            appNavigationState?.onBarGesture(if (finished) 2 else 1, this)
            sharedGlass?.gesture(event)
            return true
        }
        if (slotCount <= 0 || width <= 0) return super.dispatchTouchEvent(event)

        if (appNavigationState?.allowsHostTouch() == false) return false
        if (feedNavigationCollapse?.intercept(event) == true) return true
        appNavigationState?.interceptNavigationTouch(this, event)?.let { return it }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            appNavigationState?.onHostTouchDown(this, selectedIndex)
        }

        val compound = adapterBarLayout()
        if (compound != null) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                compoundActionTouch = compound.containsAction(height.toFloat(), event.x, event.y)
                if (!compoundActionTouch && (event.x < compound.mainLeft || event.x > compound.mainRight ||
                    (compound.mainHeight != null && !com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse
                        .containsMain(compound, height, event.x, event.y)))) return false
            }
            if (compoundActionTouch) {
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    compoundActionTouch = false
                    if (compound.containsAction(height.toFloat(), event.x, event.y)) {
                        performNavigationSelection(compound.actionIndex)
                    }
                } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) compoundActionTouch = false
                return true
            }
        }
        val slotWidth = tabWidthPx()

        val visualSlots = visualSlotCount()

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {

                if (appNavigationState?.beginOverlayTouch(this, event) == true) {

                    return true

                }

                if (sharedPanelVisible && sharedGlass?.gesture(event) == true) {
                    sharedTabTouch = true
                    appNavigationState?.onBarGesture(0, this)
                    return true
                }

                appNavigationState?.onBarGesture(0, this)



                appNavigationState?.onHostTouchDown(this, selectedIndex)



                if (targetAdapter?.resetScrollStopHideOnOtherTabs() == true) {

                    adapterMsgPeekUntil = 0L

                    adapterMsgHideTime = 0L

                }

                indicatorGestureActive = sliderEnabled && selectionRect.contains(event.x, event.y)
                touching = indicatorGestureActive

                lastTouchX = event.x

                gestureStartX = event.x

                gestureStartY = event.y

                touchX = event.x

                touchY = event.y

                dragTarget = indicatorPosition

                pendingTapMoved = false
                insetIndicatorDragSequence = false
                indicatorVerticalSpring?.resumeOscillation()
                sampleIndicatorDrag(event, reset = true)

                pendingTapIndex = if (indicatorGestureActive) {

                    -1

                } else {

                    navigationIndexForVisualIndex(

                        ((uniformSlotTouchX(event.x) - 4f * density) / slotWidth).toInt()

                            .coerceIn(0, visualSlots - 1),

                    ).takeUnless(::isNavigationEntryDisabled) ?: -1

                }

                if (indicatorGestureActive) {

                    releaseGeneration++

                    press()

                }

            }



            MotionEvent.ACTION_MOVE -> {

                if (appNavigationState?.hasActiveOverlayTouch() == true) {
                    appNavigationState?.forwardOverlayTouch(this, event)

                    return true

                }

                appNavigationState?.onBarGesture(1, this)

                if (!indicatorGestureActive) {

                    if (abs(event.x - gestureStartX) > touchSlop ||

                        abs(event.y - gestureStartY) > touchSlop

                    ) {

                        pendingTapMoved = true

                    }

                } else {

                    touchX = event.x
                    if (supportsInsetTapOutline() && abs(event.x - gestureStartX) > touchSlop) {
                        insetIndicatorDragSequence = true
                    }


                    touchY = event.y
                    sampleIndicatorDrag(event)
                    updateIndicatorVerticalDrag(event.y)

                    val delta = event.x - lastTouchX

                    if ((!supportsInsetTapOutline() || insetIndicatorDragSequence) &&
                        event.x in 0f..width.toFloat() && lastTouchX in 0f..width.toFloat()) {

                        val slotDelta = uniformSlotTouchX(event.x) - uniformSlotTouchX(lastTouchX)
                        dragTarget = (dragTarget + slotDelta / slotWidth)

                            .coerceIn(0f, (visualSlots - 1).toFloat())

                        positionSpring.animateTo(dragTarget)

                        if (indicatorInteractionPolicy.expandsOnInteraction)
                            panelOffsetSpring.snapTo(panelDragOffset + delta)

                    }

                    lastTouchX = event.x

                }

            }



            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {

                if (appNavigationState?.hasActiveOverlayTouch() == true) {
                    appNavigationState?.forwardOverlayTouch(this, event)
                    appNavigationState?.clearOverlayTouch()

                    return true

                }

                appNavigationState?.onBarGesture(2, this)
                indicatorVerticalSpring?.let {
                    if (abs(indicatorVerticalOffset) > 0.001f || it.isRunning) it.returnTo(0f)
                }

                if (indicatorGestureActive) {

                    touching = false

                    val generation = ++releaseGeneration

                    val rawTarget = navigationIndexForVisualIndex(

                        dragTarget.roundToInt().coerceIn(0, visualSlots - 1),

                    )

                    val actionTarget = event.actionMasked == MotionEvent.ACTION_UP &&

                        rawTarget in nonSelectableIndices && !isNavigationEntryDisabled(rawTarget)

                    val target = if (actionTarget) {

                        selectedIndex

                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {

                        nearestSelectableIndex(rawTarget)

                    } else {

                        selectedIndex

                    }

                    selectedIndex = target

                    dragTarget = visualPositionForNavigationIndex(target)

                    positionSpring.animateTo(dragTarget)

                    if (indicatorInteractionPolicy.expandsOnInteraction) {
                        velocitySpring.animateTo(0f)
                        panelOffsetSpring.animateTo(0f)
                    }

                    if (event.actionMasked == MotionEvent.ACTION_UP) {

                        performNavigationSelection(if (actionTarget) rawTarget else target)

                    }

                    releaseWhenSettled(generation)

                } else if (event.actionMasked == MotionEvent.ACTION_UP && !pendingTapMoved) {

                    val upIndex = navigationIndexForVisualIndex(

                        ((uniformSlotTouchX(event.x) - 4f * density) / slotWidth).toInt()

                            .coerceIn(0, visualSlots - 1),

                    )

                    val tapped = pendingTapIndex.takeIf { it == upIndex } ?: -1

                    if (tapped in nonSelectableIndices && !isNavigationEntryDisabled(tapped)) {

                        performNavigationSelection(tapped)

                    } else if (tapped >= 0) {






                        if (coldTapMotionGate != null) firstVisitPageSwitch?.seed(selectedIndex, slotCount)
                        selectedIndex = tapped

                        if (sliderEnabled) animateToIndex(tapped, includePress = true, directSelection = true)

                        performNavigationSelection(tapped, directTap = true)

                    }

                }

                indicatorGestureActive = false

                pendingTapIndex = -1

                pendingTapMoved = false

            }

        }



        return true

    }













    private fun press(sliderOnly: Boolean = false) {
        if (!indicatorInteractionPolicy.expandsOnInteraction) return
        coldTapMotionGate?.cancel()
        directTapSliderOnly = sliderOnly
        directSelectionSlide = false
        resetRestingTint()

        if (!config.liquidGlassEnabled) {

            motionSprings.resetPress()

            return

        }

        val pressedScale = targetAdapter?.pressedIndicatorScale ?: PRESSED_SCALE
        val layout = adapterBarLayout()
        motionSprings.press(if (followsBottomBarMaterial) 1f + (pressedScale - 1f) *
            com.stay.liquidglass.rendering.BottomBarIndicatorStyle.PRESS_GROWTH_GAIN else pressedScale,
            layout?.indicatorPressSlots ?: if (layout != null) slotCount else visualSlotCount())

    }



    private fun release() {
        if (!indicatorInteractionPolicy.expandsOnInteraction) return
        startRestingTintReturn()

        motionSprings.release()

    }



    private fun releaseWhenSettled(generation: Int) {
        if (!indicatorInteractionPolicy.expandsOnInteraction) return

        if (generation != releaseGeneration || touching) return

        if (abs(indicatorPosition - dragTarget) <= visualSlotCount().coerceAtLeast(1) * 0.025f) {

            release()

        } else {

            postOnAnimationDelayed({ releaseWhenSettled(generation) }, 16L)

        }

    }



    private fun animateToIndex(
        index: Int,
        includePress: Boolean,
        prioritizePageTransition: Boolean = true,
        directSelection: Boolean = false,
    ) {

        if (prioritizePageTransition) {
            barAnimationPriorityUntil = SystemClock.uptimeMillis() + 240L
        }

        val target = visualPositionForNavigationIndex(index)

        dragTarget = target

        val richDirectTap = followsBottomBarMaterial && directSelection && !config.simplifyTabSwitch &&
            config.liquidGlassEnabled && !config.solidBarEnabled && abs(target - indicatorPosition) > 0.001f
        val animatePress = includePress && (!followsBottomBarMaterial || richDirectTap) &&
            indicatorInteractionPolicy.expandsOnInteraction
        if (animatePress) press(sliderOnly = richDirectTap)

        if (directSelection) directSelectionSlide = followsBottomBarMaterial &&
            abs(target - indicatorPosition) > 0.001f
        positionSpring.animateTo(target)

        if (indicatorInteractionPolicy.expandsOnInteraction) velocitySpring.animateTo(0f)

        if (animatePress) releaseWhenSettled(++releaseGeneration)

    }



    private fun updateOuterScale() {

        if (!config.liquidGlassEnabled || !indicatorInteractionPolicy.expandsOnInteraction) {

            outerPanelScale = 1f

            return

        }

        val panelWidth = adapterBarLayout()?.mainWidth ?: width.toFloat()
        val grow = targetAdapter?.outerPanelPressScale?.minus(1f)
            ?: if (panelWidth > 0f) 16f * density / panelWidth else 0f

        val panelPressProgress = if (directTapSliderOnly) 0f
            else if (followsBottomBarMaterial) pressProgress * 0.8f else pressProgress
        outerPanelScale = 1f + grow * panelPressProgress

        invalidate()

    }

    private fun suppressDirectSelectionLens(): Boolean =
        appNavigationState?.drawsSelectionFillOnly() == true

    private fun usesDetachedDirectSelectionFill(): Boolean =
        targetAdapter?.usesDetachedDirectSelectionFill == true &&
            config.simplifyTabSwitch &&
            config.liquidGlassEnabled && !config.solidBarEnabled &&
            !touching && pressProgress <= 0.001f &&
            ((directSelectionSlide && abs(indicatorPosition - dragTarget) > 0.001f) ||
                coldTapMotionGate?.waiting == true)


    private fun updatePanelTranslation() {

        if (!indicatorInteractionPolicy.expandsOnInteraction || width <= 0 || adapterBarLayout() != null) {

            translationX = 0f

            return

        }

        translationX = panelFollowOffset(width.toFloat())

    }

    private fun panelFollowOffset(panelWidth: Float): Float {
        return com.stay.liquidglass.rendering.BottomBarMotionSprings.panelTranslation(panelDragOffset, panelWidth, density)
    }



    private data class SourceTransform(val scale: Float, val dx: Float, val dy: Float)



    private fun sourceTransform(source: View): SourceTransform {

        return sourceTransform(source.width, source.height)

    }



    private fun sourceTransform(sourceWidthPx: Int, sourceHeightPx: Int): SourceTransform {

        val sourceWidth = sourceWidthPx.coerceAtLeast(1).toFloat()

        val sourceHeight = sourceHeightPx.coerceAtLeast(1).toFloat()

        val horizontalPadding = 4f * density

        val contentWidth = (width - horizontalPadding * 2f).coerceAtLeast(1f)

        val scale = min(contentWidth / sourceWidth, height / sourceHeight).coerceAtLeast(0.0001f)

        return SourceTransform(

            scale = scale,

            dx = horizontalPadding + (contentWidth - sourceWidth * scale) / 2f,

            dy = (height - sourceHeight * scale) / 2f,

        )

    }




    private fun sourceTransformForSlot(

        sourceWidthPx: Int,

        sourceHeightPx: Int,

        nativeIndex: Int,

        visualIndex: Int,

        visualSlotWidth: Float = tabWidthPx(),
    ): SourceTransform {

        val sourceWidth = sourceWidthPx.coerceAtLeast(1).toFloat()

        val sourceHeight = sourceHeightPx.coerceAtLeast(1).toFloat()

        val nativeSlotWidth = sourceWidth / slotCount.coerceAtLeast(1)

        val scale = min(visualSlotWidth / nativeSlotWidth, height / sourceHeight)

            .coerceAtLeast(0.0001f)

        val sourceCenterX = (nativeIndex + 0.5f) * nativeSlotWidth

        val targetCenterX = 4f * density + (visualIndex + 0.5f) * visualSlotWidth

        return SourceTransform(

            scale = scale,

            dx = targetCenterX - sourceCenterX * scale,

            dy = (height - sourceHeight * scale) / 2f,

        )

    }

    internal fun adapterTabTransform(index: Int): FloatArray? {
        val source = navigationSource ?: return null
        if (isNavigationEntryDisabled(index)) return null
        val visualIndex = enabledNavigationIndices().indexOf(index)
        if (visualIndex < 0) return null
        val transform = sourceTransformForSlot(source.width, source.height, index, visualIndex)
        return floatArrayOf(transform.scale, transform.dx, transform.dy, sourceTransform(source).scale, density)
    }

    internal val adapterNavigationSource: ViewGroup? get() = navigationSource

    internal fun adapterScheduleBackdropRefresh(delayMs: Long) {
        postDelayed({
            if (isAttachedToWindow && appNavigationState?.deferThemeDetection(SystemClock.uptimeMillis()) != true) {
                liveBackdropSignature = Long.MIN_VALUE
                navigationSnapshotSignature = Long.MIN_VALUE
                pendingNavigationSignature = Long.MIN_VALUE
                pendingNavigationStableFrames = 0
                postInvalidateOnAnimation()
            }
        }, delayMs)
    }

    internal fun adapterOnScrollStopHidePageEntered(delayMs: Long) {
        msgScrolledToStop = false
        removeCallbacks(msgScrollHideRunnable)
        ensureMsgScrollStopHideListener()
        postDelayed(msgScrollHideRunnable, delayMs)
        if (visibility != View.VISIBLE) visibility = View.VISIBLE
        alpha = 1f
    }

    internal fun adapterOnScrollStopHidePageExited() {
        postInvalidateOnAnimation()
    }

    internal fun adapterCancelScrollStopHide() {
        removeCallbacks(msgScrollHideRunnable)
        msgScrolledToStop = false
    }



    private var feedNavigationCollapse: com.stay.liquidglass.hook.navigation.FeedNavigationCollapse? = null
    private val feedCollapseProgress: Float
        get() = if (feedCollapseEnabled() && sliderEnabled && slotCount > 1 &&
            resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE)
            feedNavigationCollapse?.progress ?: 0f else 0f

    private fun feedCollapseEnabled(): Boolean =
        primaryNavigationHost && followsBottomBarMaterial && config.enabled &&
            config.feedScrollCollapse &&
            appNavigationState?.ownsFeedCollapseGeometry != true

    private fun canCollapseFeedNavigation(): Boolean =
        sliderEnabled && (selectedIndex == 0 || targetAdapter?.feedCollapseUsesDwell == true ||
            targetAdapter?.pageFeedCollapseEnabled(config) != null) &&
            slotCount > 1 && alpha > 0.01f && !isNavigationEntryDisabled(selectedIndex) &&
            resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE &&
            appNavigationState?.feedCircleArtworkReady() != false &&
            appNavigationState?.allowsHostTouch() != false

    private var foldFrameTime = Long.MIN_VALUE

    private fun dispatchHostFrame() {
        val state = appNavigationState ?: return
        if (sharedGlass != null) {
            val frame = drawingTime
            if (frame > 0L && frame == foldFrameTime) return
            foldFrameTime = frame
        } else foldFrameTime = Long.MIN_VALUE
        state.onHostFrame(this)
    }

    private fun updateFeedNavigationCollapse() {
        val perPage = targetAdapter?.pageFeedCollapseEnabled(config) != null
        if (feedNavigationCollapse == null && feedCollapseEnabled() &&
            (perPage || targetAdapter?.feedCollapseUsesDwell == true ||
                com.stay.liquidglass.config.FeedScrollCollapseTargets.supports(targetAdapter?.key))) {
            feedNavigationCollapse = com.stay.liquidglass.hook.navigation.FeedNavigationCollapse(
                this, ::feedCollapseEnabled, ::canCollapseFeedNavigation,
                geometryChanged = {
                    appNavigationState?.onOpticalSurfaceFrameInvalidated()
                    refreshAnimatedBarGeometry()
                },
                dwellPage = if (targetAdapter?.feedCollapseUsesDwell == true) {
                    { appNavigationState?.feedCollapseDwellPage(this) }
                } else null,
                dwellDelayMs = { config.douyinCollapseSeconds.coerceIn(15, 120) * 1_000L },
                pageMode = if (perPage) { { appNavigationState?.feedCollapsePage(this) } } else null,
                gestureScene = if (perPage && targetAdapter?.feedCollapseUsesStructuralScrollTarget != true) {
                    { appNavigationState?.feedCollapseGestureScene() }
                } else null,
                compactLabelWidth = if (perPage) {
                    {
                        appNavigationState?.feedCollapseCompactLabelWidth(
                            resources.displayMetrics.scaledDensity, config.localizeNavigationLabels,
                        )
                    }
                } else null,
            )
        }
        feedNavigationCollapse?.update()
    }

    private fun baseAdapterBarLayout(): com.stay.liquidglass.hook.adapters.AdapterBarLayout? {
        val collapse = feedNavigationCollapse
        val base = if (collapse != null && feedCollapseProgress > 0f)
            collapse.reuseExpandedLayout(config, width, height, slotCount, density) {
                targetAdapter?.barLayout(config, width, height, density, slotCount)
            }
        else targetAdapter?.barLayout(config, width, height, density, slotCount)
        return base?.takeUnless { appNavigationState?.isNavigationEntryAvailable(it.actionIndex) == false }
    }

    private fun adapterBarLayout(): com.stay.liquidglass.hook.adapters.AdapterBarLayout? {
        if (recordingGlasmioTabs) return glasmioArtworkLayout
        val base = baseAdapterBarLayout()
        val layout = appNavigationState?.animatedBarLayout(base, width, height) ?: base
        val collapse = feedNavigationCollapse
        return if (collapse != null && feedCollapseProgress > 0f) collapse.layout(layout, width, height, slotCount)
            else layout
    }

    internal fun refreshAnimatedBarGeometry(xhsProgress: Float? = null) {
        if (xhsProgress != null) {
            glasmio?.let {
                it.setCollapseProgress(xhsProgress)
                return
            }
        }
        syncBottomBarMarginsForCollapse()
        if (sharedGlass != null && sharedNavigation &&
            (adapterBarLayout()?.collapseProgress ?: 0f).let { it > 0f && it < 1f }) {
            invalidate()
            return
        }
        rebuildBarPath()
        if (compoundCollapseProgress == 0f && opticsConfiguredDuringCollapse) {
            configureGlassEffects()
        }
        invalidate()
    }

    internal fun animatedNavigationLayout() = adapterBarLayout()
    internal val usesFeedCollapseGeometry: Boolean get() = feedCollapseProgress > 0f
    internal fun feedCompactActionSize(): Float = com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse
        .compactHeight(baseAdapterBarLayout()?.actionSize ?: 0f, resources.displayMetrics.density)

    internal fun adapterDetachedActionBounds(out: RectF): Boolean {
        val layout = adapterBarLayout() ?: return false
        val bottom = layout.actionBottomY(height.toFloat())
        out.set(layout.actionLeft, bottom - layout.actionSize, layout.actionLeft + layout.actionSize, bottom)
        return !out.isEmpty
    }

    private val compoundMainRect = RectF()
    private var panelContour: Path? = null
    private var panelPointer: com.stay.liquidglass.rendering.PanelPointer? = null
    private var panelContourInverse: Path? = null
    private val contourErasePaint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.DST_OUT }
    }
    private var panelContourGeneration = 0
    private var panelRefractionDepthScale = 1f
    private val compoundMainPath = Path()
    private var animatedPanelCornerExtent: Float? = null
    private val compoundActionRect = RectF()
    private val compoundActionPath = Path()
    private var compoundActionTouch = false
    private var compoundCollapseProgress = 0f
    private var compoundCircleProgress = 0f
    private var opticsConfiguredDuringCollapse = false

    private fun compoundMainSmoothing() = config.cornerSmoothing * (1f - compoundCircleProgress)

    internal val glasmioMenuShape by lazy(LazyThreadSafetyMode.NONE) {
        targetAdapter?.menuCornerPercent?.let { com.kyant.capsule.ContinuousRoundedRectangle(it) }
    }
    private var glasmioPanelContour: androidx.compose.ui.graphics.Shape? = null
    private var accessoryShape: androidx.compose.ui.graphics.Shape? = null
    internal fun setAccessoryShape(value: androidx.compose.ui.graphics.Shape?) {
        if (accessoryShape === value) return
        accessoryShape = value
        sharedGlass?.let(::updateSharedGlass)
        invalidate()
    }
    internal var fixedPanelBlurDp: Float? = null
    internal val glasmioSurfaceShape get() = glasmioPanelContour ?: accessoryShape ?: glasmioMenuShape

    internal fun setPanelContour(contour: Path?, pointer: com.stay.liquidglass.rendering.PanelPointer?, refractionDepthScale: Float) {
        val generation = contour?.generationId ?: 0
        if (panelContour === contour && panelContourGeneration == generation &&
            panelPointer == pointer && panelRefractionDepthScale == refractionDepthScale) return
        if ((panelPointer == null) != (pointer == null)) outerLensShader = null
        panelContour = contour
        panelPointer = pointer
        panelContourInverse = contour?.let { path ->
            (panelContourInverse ?: Path()).apply {
                set(path)
                toggleInverseFillType()
            }
        }
        panelContourGeneration = generation
        glasmioPanelContour = contour?.let {
            io.github.neoruaa.glasmio.glass.NavigationGlassOutlineShape(
                com.stay.liquidglass.hook.glasmio.GlasmioPanelContour(it)
            )
        }
        panelRefractionDepthScale = refractionDepthScale
        rebuildBarPath()
        sharedGlass?.let(::updateSharedGlass)
        invalidateOutline()
        if (width > 0 && height > 0) configureGlassEffects()
        invalidate()
    }

    private fun rebuildBarPath() {
        val layout = adapterBarLayout()
        animatedPanelCornerExtent = layout?.let { appNavigationState?.animatedPanelCornerExtent() }
        compoundCollapseProgress = layout?.collapseProgress ?: 0f
        compoundCircleProgress = if (layout?.collapsesToIconCircle == true) compoundCollapseProgress else 0f
        if (layout == null) {
            val contour = panelContour
            if (contour == null) clipPath.setBottomBarSquircle(outerRect, outerCornerRadiusPx(), config.cornerSmoothing)
            else clipPath.set(contour)
            return
        }
        val mainHeight = layout.mainHeight ?: height.toFloat()
        val bottom = layout.mainBottomY(height.toFloat())
        compoundMainRect.set(layout.mainLeft, bottom - mainHeight, layout.mainRight, bottom)
        if (compoundCircleProgress >= 1f) {
            clipPath.rewind()
            clipPath.addOval(compoundMainRect, Path.Direction.CW)
        } else clipPath.setBottomBarSquircle(compoundMainRect, outerCornerRadiusPx(), compoundMainSmoothing())
        if (compoundCollapseProgress > 0f || animatedPanelCornerExtent != null) compoundMainPath.set(clipPath)
        adapterDetachedActionBounds(compoundActionRect)
        compoundActionPath.reset()
        compoundActionPath.addOval(compoundActionRect, Path.Direction.CW)
        clipPath.addPath(compoundActionPath)
    }

    private fun tabWidthPx(): Float =

        (((adapterBarLayout()?.mainWidth ?: width.toFloat()) - 8f * density).coerceAtLeast(1f) / visualSlotCount().coerceAtLeast(1))



    private fun logGeometryIfChanged(reason: String, force: Boolean = false) {

        if (context.packageName != QQ_PACKAGE) return

        val hostLocation = IntArray(2).also { runCatching { getLocationInWindow(it) } }

        val source = navigationSource

        val sourceLocation = IntArray(2).also { location ->

            source?.let { runCatching { it.getLocationInWindow(location) } }

        }

        val params = layoutParams as? FrameLayout.LayoutParams

        val transform = source?.takeIf { it.width > 0 && it.height > 0 }?.let(::sourceTransform)

        val snapshot = navigationSnapshot?.takeUnless(Bitmap::isRecycled)

        val uiNight = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK

        val signature = buildString {

            append("reason=").append(reason)

            append(" ui=").append(uiNight)

            append(" host=").append(hostLocation[0]).append(',').append(hostLocation[1])

                .append(' ').append(width).append('x').append(height)

            append(" frame=").append(left).append(',').append(top).append(',').append(right).append(',').append(bottom)

            append(" lp=").append(params?.width).append('x').append(params?.height)

                .append(" bm=").append(params?.bottomMargin)

            append(" source=").append(source?.javaClass?.name)

                .append('@').append(sourceLocation[0]).append(',').append(sourceLocation[1])

                .append(' ').append(source?.width).append('x').append(source?.height)

                .append(" attached=").append(source?.isAttachedToWindow)

            append(" snapshot=").append(snapshot?.width).append('x').append(snapshot?.height)

            append(" navNorm=").append(lastNavigationNormalization)

            append(" transform=").append(transform?.scale).append(',').append(transform?.dx).append(',').append(transform?.dy)

            append(" indicator=").append(indicatorPosition).append('/').append(selectedIndex)

            append(" live=").append(liveBackdropActive).append('/').append(liveBackdropNode.hasDisplayList())

            append(" effects=").append(outerGlassEffect != null).append('/').append(tabsBackdropEffect != null)

            append(" shaders=").append(outerLensShader != null).append('/')

                .append(combinedOuterLensShader != null).append('/').append(indicatorLensShader != null)

        }

        val stableSignature = signature.substringAfter(' ')

        if (!force && stableSignature == lastGeometryLogSignature) return

        lastGeometryLogSignature = stableSignature

    }



    private fun maybeReloadConfig() {

        if (!isAttachedToWindow || !hasWindowFocus() || windowVisibility != View.VISIBLE) return

        val now = SystemClock.uptimeMillis()

        if (configPollPending || now - lastConfigPoll < CONFIG_POLL_INTERVAL_MS) return

        lastConfigPoll = now


        if (targetAdapter?.synchronousConfigPolling == true) {

            val updated = packageConfig(HookConfigReader.readFresh(context, context.packageName))



            if (updated != config) applyLiveConfig(updated)

            return

        }

        configPollPending = true

        val generation = configPollGeneration

        val startingConfig = config

        val hostRef = WeakReference(this)

        HookConfigReader.readFreshAsync(context, context.packageName) { result ->

            val host = hostRef.get()

            if (host != null && host.configPollGeneration == generation) {

                host.configPollPending = false


                if (result != null && host.isAttachedToWindow && host.config === startingConfig) {

                    val updated = host.packageConfig(result)

                    if (updated != host.config) host.applyLiveConfig(updated)

                }

            }

        }

    }



    private fun beginThemeTransition(resizeSourceAfterSettle: Boolean) {

        val transitionStart = SystemClock.uptimeMillis()

        themeTransitionUntil = transitionStart + THEME_TRANSITION_GRACE_MS

        navigationSnapshotFrozenUntil = transitionStart + SOURCE_RESIZE_DELAY_MS

        pendingNavigationSignature = Long.MIN_VALUE

        pendingNavigationStableFrames = 0

        val generation = ++sourceSizingGeneration

        if (!resizeSourceAfterSettle || context.packageName != QQ_PACKAGE) return







        var previousSignature = Long.MIN_VALUE

        var stableFrames = 0

        fun awaitStableSource() {

            if (generation != sourceSizingGeneration || !isAttachedToWindow) return

            val signature = navigationLayoutSignature(navigationSource)

            if (signature != Long.MIN_VALUE && signature == previousSignature) {

                stableFrames++

            } else {

                previousSignature = signature

                stableFrames = if (signature == Long.MIN_VALUE) 0 else 1

            }

            if (stableFrames >= SOURCE_STABLE_FRAMES &&

                SystemClock.uptimeMillis() - transitionStart >= SOURCE_RESIZE_DELAY_MS

            ) {

                applyLiveNavigationSizing()



                postOnAnimation {

                    pendingBackdropSignature = Long.MIN_VALUE

                    pendingBackdropStableFrames = 0

                    navigationSnapshotFrozenUntil = SystemClock.uptimeMillis() + SOURCE_POST_RESIZE_SETTLE_MS

                    pendingNavigationSignature = Long.MIN_VALUE

                    pendingNavigationStableFrames = 0

                    invalidate()

                }

            } else {

                postOnAnimation { awaitStableSource() }

            }

        }

        postOnAnimation { awaitStableSource() }

    }



    private val signatureWorkspace = com.stay.liquidglass.rendering.ReusableDepthStack<View>()
    private var signatureWorkspaceInUse = false

    private fun navigationLayoutSignature(source: ViewGroup?): Long {

        source ?: return Long.MIN_VALUE

        if (!source.isAttachedToWindow || source.width <= 0 || source.height <= 0) return Long.MIN_VALUE

        var signature = 17L

        val wasInUse = signatureWorkspaceInUse
        val stack = if (wasInUse) com.stay.liquidglass.rendering.ReusableDepthStack<View>() else signatureWorkspace
        signatureWorkspaceInUse = true
        try {
        stack.push(source,0)

        var laidOutViews = 0

        while (stack.isNotEmpty()) {

            val view = stack.pop()
            val depth = stack.poppedDepth

            signature = signature * 31L + System.identityHashCode(view)

            signature = signature * 31L + view.left

            signature = signature * 31L + view.top

            signature = signature * 31L + view.width

            signature = signature * 31L + view.height

            signature = signature * 31L + view.visibility




            signature = signature * 31L + view.alpha.toRawBits()

            if (view.width > 0 && view.height > 0) laidOutViews++

            if (view is TextView) {

                signature = signature * 31L + view.currentTextColor

                signature = signature * 31L + view.textSize.toRawBits()





                signature = signature * 31L + (view.text?.hashCode() ?: 0)

            }





            if (view is ImageView && targetAdapter?.trackSourceDrawableIdentity == true) {

                val drawable = view.drawable

                signature = signature * 31L + (drawable?.let { System.identityHashCode(it) } ?: 0)

            }

            if (view is ImageView && targetAdapter?.trackSourceImageBackgroundIdentity == true) {
                val background = view.background
                signature = signature * 31L + (background?.let { System.identityHashCode(it) } ?: 0)
            }

            signature = signature * 31L + view.drawableState.contentHashCode()

            signature = signature * 31L + if (view.isSelected) 1 else 0

            signature = signature * 31L + if (view.isActivated) 1 else 0




            if (view is ViewGroup && depth < (targetAdapter?.navigationSignatureMaxDepth ?: 5)) {

                signature = signature * 31L + view.childCount

                for (index in 0 until view.childCount) stack.push(view.getChildAt(index),depth+1)

            }

        }

        return signature.takeIf { laidOutViews >= slotCount * 2 } ?: Long.MIN_VALUE
        } finally { stack.clear();signatureWorkspaceInUse=wasInUse }
    }










    private fun maybeRefreshNavigationSnapshot() {

        val probeTime = SystemClock.uptimeMillis()
        if (navigationSnapshot?.isRecycled == false &&
            probeTime < barAnimationPriorityUntil
        ) return
        val limitProbeCadence = config.solidBarEnabled || probeTime < barAnimationPriorityUntil
        if (limitProbeCadence && lastPriorityNavigationProbeAt != 0L &&
            probeTime - lastPriorityNavigationProbeAt < 48L
        ) return
        if (limitProbeCadence) lastPriorityNavigationProbeAt = probeTime

        if (targetAdapter?.skipNavigationSnapshot == true) return

        if (context.packageName == FILE_MANAGER_PACKAGE && fmStaticIconsPopulated) {




            pendingNavigationSignature = Long.MIN_VALUE

            pendingNavigationStableFrames = 0

            return

        }

        if (appNavigationState?.retainBackdropDuringTransition(SystemClock.uptimeMillis()) == true &&

            navigationSnapshot?.let { !it.isRecycled } == true

        ) return

        val now = SystemClock.uptimeMillis()

        if (now < navigationSnapshotFrozenUntil) return

        val source = navigationSource ?: return

        if (targetAdapter?.ownsNavigationSnapshotCapturePolicy == true &&
            appNavigationState?.skipNavigationSnapshotCapture(
                source, navigationSnapshot, touching, isBarVisualStateAnimating(), slotCount, now,
            ) == true
        ) return

        val signature = navigationLayoutSignature(source)

        val followingNativeAnimation = appNavigationState?.followingNativeNavigationAnimation(now) == true

        val pendingNativeTarget = appNavigationState?.pendingNativeNavigationTarget(now)
        if (pendingNativeTarget != null) {




            val nativeSelection = if (nativeSelectionReliable) {

                resolveSelectedFromViewState()

            } else {

                pendingNativeTarget

            }

            if (nativeSelection != pendingNativeTarget) {

                pendingNavigationSignature = Long.MIN_VALUE

                pendingNavigationStableFrames = 0

                return

            }

        }

        if (signature == Long.MIN_VALUE ||

            (signature == navigationSnapshotSignature && !followingNativeAnimation)

        ) {

            pendingNavigationSignature = Long.MIN_VALUE

            pendingNavigationStableFrames = 0

            return

        }

        if (signature == pendingNavigationSignature) {

            pendingNavigationStableFrames++

        } else {

            pendingNavigationSignature = signature

            pendingNavigationStableFrames = 1

        }

        val requiredFrames = targetAdapter?.navigationSnapshotStableFrames
            ?: NAVIGATION_SNAPSHOT_STABLE_FRAMES

        if (pendingNavigationStableFrames < requiredFrames) return



        val captureLabels = appNavigationState?.inspectNavigationCaptureLabels(
            source, navigationSnapshot != null,
        )
        if ((captureLabels?.retryDelayMs ?: 0L) > 0L) {
            navigationSnapshotFrozenUntil = SystemClock.uptimeMillis() + captureLabels!!.retryDelayMs
            return
        }



        runCatching {

            val snapshotHeight = if (context.packageName == QQ_PACKAGE) {

                min(source.height, (QQ_SOURCE_ROW_HEIGHT_DP * density).roundToInt().coerceAtLeast(1))

            } else {

                source.height

            }

            val stagedCapture = targetAdapter?.stagedNavigationSnapshot == true

            var target = if (stagedCapture) {




                navigationCaptureScratch

                    ?.takeIf { !it.isRecycled && it.width == source.width && it.height == snapshotHeight }

                    ?: Bitmap.createBitmap(source.width, snapshotHeight, Bitmap.Config.ARGB_8888).also {

                        navigationCaptureScratch?.takeUnless(Bitmap::isRecycled)?.recycle()

                        navigationCaptureScratch = it

                    }

            } else {

                navigationSnapshot

                    ?.takeIf { !it.isRecycled && it.width == source.width && it.height == snapshotHeight }

                    ?: Bitmap.createBitmap(source.width, snapshotHeight, Bitmap.Config.ARGB_8888).also {

                        navigationSnapshot?.recycle()

                        navigationSnapshot = it

                    }

            }

            val captureAccepted = if (context.packageName == QQ_PACKAGE) {

                captureNormalizedQqNavigation(source, target)

                true

            } else if (appNavigationState?.captureNavigation(source, target) == true) {

                true

            } else if (targetAdapter?.nativeNavigationDrawsInSourceSpace == true) {



                true

            } else {

                val recording = Canvas(target)

                recording.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)

                val savedAlpha = source.alpha

                if (savedAlpha < 0.01f) source.alpha = 1f

                val localizedLabels = if (config.localizeNavigationLabels) {
                    NavigationLabelLocalization.snapshotLabels(
                        targetAdapter?.key.orEmpty(), source, captureLabels?.labels.orEmpty(),
                    )
                } else emptyList()
                val localizedVisibility = localizedLabels.associate { it.view to it.view.visibility }
                localizedLabels.forEach { if (it.view.visibility == View.VISIBLE) it.view.visibility = View.INVISIBLE }

                val hiddenLabels = appNavigationState?.temporarilyHideNavigationLabels(
                    captureLabels?.labels.orEmpty(), selectedIndex,
                ).orEmpty()

                try {

                    source.draw(recording)

                } finally {

                    if (savedAlpha < 0.01f) source.alpha = savedAlpha

                    hiddenLabels.forEach { (view, visibility) -> view.visibility = visibility }

                    localizedVisibility.forEach { (view, visibility) -> view.visibility = visibility }

                }

                NavigationLabelLocalization.drawSnapshotLabels(recording, source, localizedLabels)

                true

            }

            if (!captureAccepted) return@runCatching

            val transformedSnapshot = appNavigationState?.transformNavigationSnapshot(source, target, slotCount)
            if (transformedSnapshot != null && transformedSnapshot !== target) {
                if (target === navigationSnapshot) navigationSnapshot = transformedSnapshot
                if (target === navigationCaptureScratch) navigationCaptureScratch = transformedSnapshot
                target.recycle()
                target = transformedSnapshot
            }

            appNavigationState?.replaceCapturedVideoSlot(target)

            val appAccepted = appNavigationState?.acceptAndCommitNavigationSnapshot(
                navigationSource, target, selectedIndex, slotCount, ::commitNavigationSnapshot,
            )
            if (appAccepted == false) return@runCatching
            if (appAccepted == null &&
                appNavigationState?.acceptCapturedNavigation(navigationSource, target, selectedIndex) == false
            ) return@runCatching

            if (targetAdapter?.stagedNavigationSnapshot == true) {


                val previous = navigationSnapshot

                navigationSnapshot = target

                navigationCaptureScratch = previous

            }

            navigationSnapshotSignature = signature

            pendingNavigationSignature = Long.MIN_VALUE

            pendingNavigationStableFrames = 0



            navigationContentRecordedBitmap = null

            navigationSnapshot?.takeUnless(Bitmap::isRecycled)?.let {
                appNavigationState?.onNavigationSnapshotReady(it, slotCount)
            }

            logGeometryIfChanged("snapshot", force = true)

            if (targetAdapter?.redrawSurfaceAfterNavigationCapture == true &&
                opticalSurfaceSurfacePipelineActive
            ) {



                queueOpticalSurfaceRender()

            }

            invalidate()

        }.onFailure { error ->

            XposedBridge.log("[OfflineGlass][QQNavSnapshot] capture failed: $error")

        }

    }



















    private fun populateFileManagerStaticIcons() {

        if (fmStaticIconsPopulated || context.packageName != FILE_MANAGER_PACKAGE) return

        val source = navigationSource as? ViewGroup ?: return

        if (!source.isAttachedToWindow || source.width <= 0 || source.height <= 0) return

        if (viewResourceEntryName(source) != FILE_MANAGER_BOTTOM_NAV_ID) {

            fmStableFrames = 0

            return

        }

        val tabs = (0 until source.childCount).mapNotNull { source.getChildAt(it) as? ViewGroup }

            .filter { it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }

        val search = (0 until source.childCount).mapNotNull { source.getChildAt(it) as? ImageView }

            .filter { it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }

            .maxByOrNull { it.width * it.height }

        if (tabs.size < 2 || search == null) {

            fmStableFrames = 0

            return

        }

        var signature = search.width * 31L + search.height

        for (tab in tabs) signature = signature * 31 + tab.width * 31L + tab.height

        if (signature != fmLastCaptureSignature) {

            fmLastCaptureSignature = signature

            fmStableFrames = 0

            return

        }

        if (fmStableFrames < 2) {

            fmStableFrames++

            return

        }

        runCatching {

            val captured = ArrayList<Bitmap>(3)

            for (view in tabs + search) {

                val savedAlpha = view.alpha

                if (savedAlpha < 0.01f) view.alpha = 1f

                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)

                view.draw(Canvas(bitmap))

                if (savedAlpha < 0.01f) view.alpha = savedAlpha

                captured += bitmap

            }

            for (index in 0 until minOf(captured.size, fmStaticSlots.size)) {

                fmStaticSlots[index]?.takeUnless(Bitmap::isRecycled)?.recycle()

                fmStaticSlots[index] = captured[index]

            }

            fmStaticIconsPopulated = true

            postInvalidateOnAnimation()

            XposedBridge.log(

                "[OfflineGlass][FileManager] populated main-bar icons " +

                    "tabs=${tabs.size} search=${search.width}x${search.height}",

            )

        }

    }





    private fun drawFileManagerNavigation(canvas: Canvas, extraScale: Float) {

        if (!fmStaticIconsPopulated || slotCount <= 0 || width <= 0 || height <= 0) return

        val slotWidth = tabWidthPx()

        val horizontalPadding = 4f * density

        val contentCenterY = height / 2f

        for (visualIndex in 0 until minOf(slotCount, fmStaticSlots.size)) {

            val bitmap = fmStaticSlots[visualIndex]?.takeUnless(Bitmap::isRecycled) ?: continue

            val centerX = horizontalPadding + (visualIndex + 0.5f) * slotWidth

            val bmpWidth = bitmap.width.toFloat().coerceAtLeast(1f)

            val bmpHeight = bitmap.height.toFloat().coerceAtLeast(1f)

            val drawScale = min(slotWidth / bmpWidth, height / bmpHeight) * extraScale

            val drawWidth = bmpWidth * drawScale

            val drawHeight = bmpHeight * drawScale

            val iconRect = RectF(

                centerX - drawWidth / 2f,

                contentCenterY - drawHeight / 2f,

                centerX + drawWidth / 2f,

                contentCenterY + drawHeight / 2f,

            )

            canvas.save()

            if (visualIndex == slotCount - 1) {

                val radius = min(drawWidth, drawHeight) / 2f

                val circle = Path().apply {

                    addCircle(centerX, contentCenterY, radius, Path.Direction.CW)

                }

                canvas.clipPath(circle)

            }

            canvas.drawBitmap(bitmap, null, iconRect, fmIconPaint)

            canvas.restore()

        }

    }







    private fun commitNavigationSnapshot(candidate: Bitmap) {

        val previous = navigationSnapshot

        navigationSnapshot = candidate

        navigationCaptureScratch = previous?.takeIf {

            !it.isRecycled && it.width == candidate.width && it.height == candidate.height

        }

        if (previous !== navigationCaptureScratch) {

            previous?.takeUnless(Bitmap::isRecycled)?.recycle()

        }

    }



    private fun sampledBitmapSignature(bitmap: Bitmap): Long {

        var signature = 17L

        val step = 4

        var y = 0

        while (y < bitmap.height) {

            var x = 0

            while (x < bitmap.width) {

                val color = bitmap.getPixel(x, y)



                val quantized = (Color.alpha(color) shr 5 shl 15) or

                    (Color.red(color) shr 5 shl 10) or

                    (Color.green(color) shr 5 shl 5) or

                    (Color.blue(color) shr 5)

                signature = signature * 31L + quantized

                x += step

            }

            y += step

        }

        return signature

    }













    private fun captureNormalizedQqNavigation(source: ViewGroup, target: Bitmap) {

        val scratch = navigationCaptureScratch

            ?.takeIf { !it.isRecycled && it.width == source.width && it.height == source.height }

            ?: Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {

                navigationCaptureScratch?.recycle()

                navigationCaptureScratch = it

            }

        val rawCanvas = Canvas(scratch)

        rawCanvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)

        source.draw(rawCanvas)



        val recording = Canvas(target)

        recording.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)

        val splitY = (QQ_ICON_LABEL_SPLIT_DP * density).roundToInt()

            .coerceIn(1, scratch.height)

        val iconBand = findNavigationContentBand(scratch, 0, splitY)

        val labelBand = findNavigationContentBand(scratch, splitY, scratch.height)

        if (iconBand != null && labelBand != null) {

            val iconShift = QQ_CANONICAL_ICON_CENTER_DP * density -

                (iconBand.first + iconBand.second + 1) / 2f

            val labelShift = QQ_CANONICAL_LABEL_CENTER_DP * density -

                (labelBand.first + labelBand.second + 1) / 2f

            recording.drawBitmap(

                scratch,

                Rect(0, 0, scratch.width, splitY),

                RectF(0f, iconShift, scratch.width.toFloat(), splitY + iconShift),

                snapshotCopyPaint,

            )

            recording.drawBitmap(

                scratch,

                Rect(0, splitY, scratch.width, scratch.height),

                RectF(

                    0f,

                    splitY + labelShift,

                    scratch.width.toFloat(),

                    scratch.height + labelShift,

                ),

                snapshotCopyPaint,

            )

            lastNavigationNormalization =

                "i${iconBand.first}-${iconBand.second}:$iconShift," +

                    "l${labelBand.first}-${labelBand.second}:$labelShift/${source.height}"

        } else {

            val contentBand = findNavigationContentBand(scratch, 0, scratch.height, 0.8f)

            val shiftY = contentBand?.let { (top, bottom) ->

                target.height / 2f - (top + bottom + 1) / 2f

            }?.coerceIn(-source.height / 2f, source.height / 2f) ?: 0f

            recording.save()

            recording.translate(0f, shiftY)

            recording.drawBitmap(scratch, 0f, 0f, snapshotCopyPaint)

            recording.restore()

            lastNavigationNormalization = contentBand?.let { (top, bottom) ->

                "$top-$bottom/${source.height}:$shiftY"

            } ?: "raw/${source.height}:0"

        }

    }



    private fun findNavigationContentBand(

        bitmap: Bitmap,

        startY: Int,

        endY: Int,

        maximumRowFraction: Float = 0.22f,

    ): Pair<Int, Int>? {

        val width = bitmap.width

        val height = bitmap.height

        if (width <= 0 || height <= 0) return null

        val pixels = IntArray(width * height)

        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val maximumContentPixelsPerRow = (width * maximumRowFraction).toInt().coerceAtLeast(3)

        var top = height

        var bottom = -1

        for (y in startY.coerceAtLeast(0) until endY.coerceAtMost(height)) {

            var visiblePixels = 0

            val row = y * width

            for (x in 0 until width) {

                if ((pixels[row + x] ushr 24) >= 12) visiblePixels++

            }



            if (visiblePixels in 2 until maximumContentPixelsPerRow) {

                if (top == height) top = y

                bottom = y

            }

        }

        return if (bottom >= top) top to bottom else null

    }



    internal fun refreshAdapterDerivedConfig() {
        val updated = packageConfig(config)
        if (updated != config) applyLiveConfig(updated)
        rebuildBarPath()
        invalidateOutline()
        opticalSurfaceNativeBlurView?.invalidateOutline()
        opticalSurfaceNativeIndicatorView?.invalidateOutline()
        configureGlassEffects()
        invalidateProjectionCache()
        invalidateNavigationSnapshot()
    }

    private fun applyLiveConfig(updated: GlassConfig) {

        val old = config
        val oldPanelLayout = adapterBarLayout()

        config = packageConfig(updated)
        syncBottomEdge()
        if (old.glassmioEnabled != config.glassmioEnabled ||
            (config.glassmioEnabled && old.liquidGlassEnabled != config.liquidGlassEnabled)) {
            syncGlasmio()
            updateHostLayoutForConfig()
        }
        if (config.glassmioEnabled && (old.glasmioFace != config.glasmioFace ||
                old.spotifyBarOpacity != config.spotifyBarOpacity ||
                old.shortVideoBarOpacity != config.shortVideoBarOpacity || old.shortVideoBarCustom != config.shortVideoBarCustom))
            com.stay.liquidglass.hook.adapters.xhs.XhsGlassFace.commitBar(config, targetAdapter?.usesShortVideoTint == true,
                sharedNavigation, targetAdapter?.absoluteBarOpacity(config))
        val compoundLayoutChanged = oldPanelLayout != adapterBarLayout()



        detectedContentDark = null

        lastThemeProbe = 0L




        pendingBackdropSignature = Long.MIN_VALUE

        pendingBackdropStableFrames = 0

        if (old.managerLanguage != config.managerLanguage || old.managerEnglishNavigationLabels != config.managerEnglishNavigationLabels ||
            old.bottomBarIconOnly != config.bottomBarIconOnly) {
            navigationSnapshotSignature = Long.MIN_VALUE
            pendingNavigationSignature = Long.MIN_VALUE
            pendingNavigationStableFrames = 0
        }



        if (adjustsBottomBarMargins &&
            (old.fullBarSideMarginPercent != config.fullBarSideMarginPercent ||
                old.bottomBarMarginPercent != config.bottomBarMarginPercent)) {
            marginCollapseProgress = adapterBarLayout()?.collapseProgress?.coerceIn(0f, 1f) ?: 0f
        }
        if (compoundLayoutChanged || old.classicNavigation != config.classicNavigation ||
            old.fullBarSideMarginPercent != config.fullBarSideMarginPercent ||
            old.bottomBarMarginPercent != config.bottomBarMarginPercent ||
            old.tabWidth != config.tabWidth || old.bottomPadding != config.bottomPadding ||

            old.entryOrder != config.entryOrder || old.hiddenMask != config.hiddenMask || old.detachedPublish != config.detachedPublish || old.blurRadius != config.blurRadius ||

            old.cornerRadiusPercent != config.cornerRadiusPercent ||

            old.cornerSmoothing != config.cornerSmoothing || old.barHeight != config.barHeight || old.detachedPublish != config.detachedPublish

        ) {

            updateHostLayoutForConfig()

        }

        if (compoundLayoutChanged || old.cornerRadiusPercent != config.cornerRadiusPercent ||

            old.cornerSmoothing != config.cornerSmoothing || old.barHeight != config.barHeight || old.detachedPublish != config.detachedPublish

        ) {

            rebuildBarPath()

            invalidateOutline()

            opticalSurfaceNativeBlurView?.invalidateOutline()

            opticalSurfaceNativeIndicatorView?.invalidateOutline()

        }

        if (old.entryOrder != config.entryOrder || old.hiddenMask != config.hiddenMask || old.detachedPublish != config.detachedPublish) {






            if (targetAdapter?.managesNativeTabVisibility != true) {
                findSlotContainer()?.let { container ->
                    for (index in 0 until min(container.childCount, slotCount)) {
                        container.getChildAt(index).visibility =
                            if (isNavigationEntryDisabled(index)) View.INVISIBLE else View.VISIBLE
                    }
                }
            }

            val target = selectedIndex.takeUnless(::isNavigationEntryDisabled)

                ?: enabledNavigationIndices().firstOrNull()

            if (target != null) {

                val selectionChanged = target != selectedIndex

                selectedIndex = target

                dragTarget = visualPositionForNavigationIndex(target)

                indicatorPosition = dragTarget

                positionSpring.snapTo(dragTarget)

                if (selectionChanged) performNavigationSelection(target)

            }

            pendingNavigationSignature = Long.MIN_VALUE

            pendingNavigationStableFrames = 0

        }

        applyLiveNavigationSizing()

        if (!config.liquidGlassEnabled) {
            if (followsBottomBarMaterial) {
                ++releaseGeneration
                resetRestingTint()
                restingTintClock = 1f
                velocitySpring.snapTo(0f)
                motionSprings.panelOffset.snapTo(0f)
                indicatorVerticalSpring?.snapTo(0f)
                translationX = 0f
            }

            pressSpring.snapTo(0f)

            scaleXSpring.snapTo(1f)

            scaleYSpring.snapTo(1f)

            outerPanelScale = 1f

        }

        configureGlassEffects()

        if (old.backdropCapture != config.backdropCapture) {

            if (config.backdropCapture) installCaptureLoop() else removeCaptureLoop()

        }

        if (old.nativeBlur != config.nativeBlur || old.solidBarEnabled != config.solidBarEnabled ||
            old.themeMode != config.themeMode ||

            old.blurRadius != config.blurRadius

        ) {

            if (nativeBlurActive) disableMiuiBackgroundBlur()

            nativeBlurActive = targetAdapter?.allowsSystemBackgroundBlur != false && shouldUseNativeBackgroundBlur() &&

                enableMiuiBackgroundBlur()

            if (targetAdapter?.usesDirectOpticalBackdropMode == true) {

                opticalSurfaceNativeBlurView?.let(::disableOpticalSurfaceNativeBlur)

                opticalSurfaceNativeIndicatorView?.let(::disableOpticalSurfaceNativeBlur)

                opticalSurfaceNativeBlurActive = false

                opticalSurfaceNativeIndicatorActive = false

                appNavigationState?.onOpticalRendererConfigurationChanged()

                opticalSurfaceNativeIndicatorEffectSignature = Long.MIN_VALUE

                syncBackdropRendererMode()

            }

        }

        invalidate()

        updateBloomTiltRegistration()

    }



    internal var nativeBottomBarGap: Int? = null
    private var bottomBarWidthReduction = 0
    private var marginCollapseProgress = 0f

    private fun expandedMarginDelta(delta: Int): Int =
        (delta * (1f - marginCollapseProgress)).roundToInt()

    private fun syncBottomBarMarginsForCollapse() {
        if (!adjustsBottomBarMargins || targetAdapter?.ownsHostLayout == true ||
            config.fullBarSideMarginPercent == 100f && config.bottomBarMarginPercent == 100f) return
        val progress = adapterBarLayout()?.collapseProgress?.coerceIn(0f, 1f) ?: 0f
        if (progress != marginCollapseProgress) {
            marginCollapseProgress = progress
            updateHostLayoutForConfig()
        }
    }

    internal val bottomBarReferenceWidth: Int get() = width + bottomBarWidthReduction
    internal val bottomBarReferenceLeftOffset: Int get() = -bottomBarWidthReduction / 2

    internal fun bottomBarMarginIncrease(view: View): Int {
        if (!adjustsBottomBarMargins) return 0
        if (config.glassmioEnabled) {
            val inset = view.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.navigationBars() or
                android.view.WindowInsets.Type.displayCutout())?.bottom ?: 0
            val reference = maxOf(inset, (20f * density).roundToInt()) * if (config.classicNavigation) 2 else 1
            val original = globalGlassBottomGapPx(view) * if (config.classicNavigation) 2 else 1
            return reference - original + expandedMarginDelta(
                scaleBottomBarMarginPx(reference, config.bottomBarMarginPercent) - reference)
        }
        return expandedMarginDelta(bottomBarMarginIncreasePx(view, config))
    }

    internal fun adjustNativeBottomBarMargin(base: Int): Int =
        if (adjustsBottomBarMargins) base + expandedMarginDelta(
            scaleBottomBarMarginPx(base, config.bottomBarMarginPercent) - base,
        ) else base

    internal fun fitBottomBarWidth(
        parent: View, baseline: Int, visibleSlots: Int, compound: com.stay.liquidglass.hook.adapters.AdapterBarLayout? = null,
    ): Int {
        val referenceSlots = targetAdapter?.hostWidthSlotCount(visibleSlots, config) ?: visibleSlots
        val fullWidth = targetAdapter?.alwaysFullTabWidth == true ||
            (if (compound != null) compound.navigationIndices.size >= 3 else referenceSlots >= 4)
        val percent = config.fullBarSideMarginPercent
        val available = parent.width.takeIf { it > 0 } ?: parent.resources.displayMetrics.widthPixels
        val width = if (adjustsBottomBarMargins && fullWidth)
            fullBottomBarAdjustedWidthPx(
                if (config.glassmioEnabled) (available - 2 * (20f * density).roundToInt()).coerceAtLeast(1) else baseline,
                available, density, percent, marginCollapseProgress)
        else baseline
        bottomBarWidthReduction = baseline - width
        return width
    }

    private fun updateHostLayoutForConfig() {
        if (useGlasmio) {
            if (!isXhsTopGlass) glasmio?.setGeometry(config)
            return
        }
        if (targetAdapter?.ownsHostLayout == true) return

        val content = parent as? ViewGroup ?: return

        val params = layoutParams as? FrameLayout.LayoutParams ?: return

        nativeBottomBarGap?.let { gap ->
            val base = gap * if (config.classicNavigation) 2 else 1
            val margin = adjustNativeBottomBarMargin(base)
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin
                layoutParams = params
            }
            return
        }

        val sizingLayout = if (usesFeedCollapseGeometry || marginCollapseProgress > 0f) baseAdapterBarLayout()
            else adapterBarLayout()
        val layoutSlots = sizingLayout?.let { it.navigationIndices.size + if (it.actionIndex >= 0) 1 else 0 }
            ?: visualSlotCount()
        val baseHeight = glassHostHeightPx(density, config, context.packageName, layoutSlots)
        val desiredHeight = appNavigationState?.hostPanelHeight(baseHeight) ?: baseHeight




        val symmetricFloatingLayout = layoutSlots <= 4

        val baseBottom = if (symmetricFloatingLayout) {

            glassHostBottomMarginPx(content, config) + if (targetAdapter?.hostLiftDp != null) {


                ((targetAdapter?.hostLiftDp ?: 0f) * density).toInt()

            } else {

                0

            }

        } else {

            glassHostBottomMarginPx(content, config)

        }

        val baseWidth = if (symmetricFloatingLayout) {

            symmetricGlassHostWidthPx(content, density, config, layoutSlots, sizingLayout)

        } else {

            glassHostWidthPx(content, layoutSlots, config, density)

        }

        val desiredBottom = baseBottom + bottomBarMarginIncrease(content)
        val panelWidth = appNavigationState?.hostPanelWidth(baseWidth) ?: baseWidth
        val desiredWidth = fitBottomBarWidth(content, panelWidth, layoutSlots, sizingLayout)
        if (params.width != desiredWidth || params.height != desiredHeight ||

            params.bottomMargin != desiredBottom

        ) {

            params.width = desiredWidth

            params.height = desiredHeight

            params.bottomMargin = desiredBottom

            layoutParams = params

            requestLayout()

        }

    }



    private fun applyLiveNavigationSizing() {



        if (context.packageName == QQ_PACKAGE) invalidate()

    }



    private fun drawNavigationSource(canvas: Canvas) {

        val heightScale = if (recordingGlasmioTabs) 1f else (height / (64f * density)).coerceIn(0.875f, 1f)

        appNavigationState?.prepare(navigationSource) { delay, action -> postDelayed(action, delay) }

        if (context.packageName == QQ_PACKAGE && hasQqStaticIcons()) {

            drawQqStaticNavigation(canvas, extraScale = heightScale)

        } else if ((targetAdapter?.ownsNavigationDrawing == true ||
                (recordingGlasmioTabs && targetAdapter?.glasmioHostArtwork == true)) &&
            appNavigationState?.readyForDrawing != false) {
            drawAdapterNavigation(canvas, extraScale = heightScale)

        } else if (context.packageName == FILE_MANAGER_PACKAGE && fmStaticIconsPopulated) {

            drawFileManagerNavigation(canvas, extraScale = heightScale)

        } else {

            drawNavigationContent(

                canvas,

                extraScale = heightScale,





                tintBySelection = context.packageName == QQ_PACKAGE,

            )

        }

        appNavigationState?.drawAppBadgeOverlay(canvas, this, heightScale)

    }

    internal fun drawOriginalNavigationForAdapter(canvas: Canvas, extraScale: Float) =
        drawNavigationContent(canvas, extraScale, tintBySelection = false)




    private fun drawScaledNavigationSource(canvas: Canvas, contentScale: Float) {

        val scaledContent = contentScale * (height / (64f * density)).coerceIn(0.875f, 1f)

        if (context.packageName == QQ_PACKAGE && hasQqStaticIcons()) {

            drawQqStaticNavigation(canvas, extraScale = scaledContent)

        } else if (targetAdapter?.ownsNavigationDrawing == true && appNavigationState?.readyForDrawing != false) {

            drawAdapterNavigation(
                canvas,
                extraScale = scaledContent,
                selectedSlot = navigationIndexForVisualIndex(
                    indicatorPosition.roundToInt().coerceIn(0, visualSlotCount() - 1),
                ),
            )

        } else if (context.packageName == FILE_MANAGER_PACKAGE && fmStaticIconsPopulated) {

            drawFileManagerNavigation(canvas, extraScale = scaledContent)

        } else {

            drawNavigationContent(

                canvas,

                extraScale = scaledContent,




                tintBySelection = false,

            )

        }

        appNavigationState?.drawAppBadgeOverlay(canvas, this, scaledContent)

    }




    private fun drawQqStaticNavigation(canvas: Canvas, extraScale: Float) {

        if (slotCount != 3 || width <= 0 || height <= 0) return

        val slotWidth = tabWidthPx()

        val horizontalPadding = 4f * density

        val iconSize = 28f * density

        val iconCenterY = if (config.bottomBarIconOnly) height / 2f else 20f * density

        val labelBaseline = 53f * density

        val unselectedColor = if (isDarkGlass()) Color.WHITE else QQ_DEFAULT_DARK_COLOR

        val itemScale = config.iconScale * extraScale

        qqStaticLabelPaint.textSize = 12f * resources.displayMetrics.scaledDensity



        for ((visualIndex, index) in enabledNavigationIndices().withIndex()) {

            val selected = index == selectedIndex

            val bitmap = (if (selected) qqSelectedIconBitmaps else qqNormalIconBitmaps)[index] ?: continue

            val centerX = horizontalPadding + (visualIndex + 0.5f) * slotWidth

            val color = if (selected) QQ_DEFAULT_ACCENT_COLOR else unselectedColor

            canvas.save()

            canvas.scale(itemScale, itemScale, centerX, height / 2f)



            qqStaticIconPaint.colorFilter = BlendModeColorFilter(color, BlendMode.SRC_IN)

            qqStaticIconPaint.alpha = if (selected) 255 else 235

            val iconRect = RectF(

                centerX - iconSize / 2f,

                iconCenterY - iconSize / 2f,

                centerX + iconSize / 2f,

                iconCenterY + iconSize / 2f,

            )

            canvas.drawBitmap(bitmap, null, iconRect, qqStaticIconPaint)



            qqStaticLabelPaint.color = color

            qqStaticLabelPaint.alpha = if (selected) 255 else 235

            if (!config.bottomBarIconOnly) canvas.drawText(QQ_TAB_LABELS[index], centerX, labelBaseline, qqStaticLabelPaint)

            canvas.restore()

        }

        qqStaticIconPaint.colorFilter = null

        qqStaticIconPaint.alpha = 255

        qqStaticLabelPaint.alpha = 255

    }



    private fun hasQqStaticIcons(): Boolean =

        qqNormalIconBitmaps.size == 3 && qqSelectedIconBitmaps.size == 3 &&

            qqNormalIconBitmaps.all { it != null } && qqSelectedIconBitmaps.all { it != null }



    private fun loadQqTabBitmap(fileName: String): Bitmap? = runCatching {

        javaClass.classLoader

            ?.getResourceAsStream("qq_icons/$fileName")

            ?.use(BitmapFactory::decodeStream)

    }.onFailure { error ->

        XposedBridge.log("[OfflineGlass][QQStaticIcons] $fileName: $error")

    }.getOrNull()





















    private fun drawAdapterNavigation(canvas: Canvas, extraScale: Float, selectedSlot: Int = selectedIndex) {
        appNavigationState?.prepare(navigationSource) { delay, action -> postDelayed(action, delay) }
        val frame = adapterNavigationFrame(extraScale, selectedSlot)
        appNavigationState?.draw(canvas, frame) ?: targetAdapter?.drawNavigation(canvas, frame)
    }

    private fun adapterNavigationFrame(extraScale: Float, selectedSlot: Int = selectedIndex) = AdapterNavigationFrame(
            context = context,
            extraScale = extraScale,
            slotCount = slotCount,
            width = width,
            height = height,
            slotWidth = tabWidthPx(),
            density = density,
            iconScale = if (recordingGlasmioTabs) height / (58f * density) else config.iconScale,
            textSize = if (recordingGlasmioTabs) 10f * height / (58f * density) else config.textSize,
            scaledDensity = resources.displayMetrics.scaledDensity,
            selectedIndex = selectedSlot,
            enabledIndices = enabledNavigationIndices(),
            barLayout = adapterBarLayout(),
            glasmio = recordingGlasmioTabs,
            badgeTopLimit = glasmioBadgeTopLimit(),
            iconOnly = config.iconOnly || config.bottomBarIconOnly || (recordingGlasmioTabs && separateGlasmioLabels),
            darkGlass = isDarkGlass(),
            accentColor = if (recordingGlasmioTabs) glasmioArtworkAccent else selectedNavigationAccent(),
            navigationOpticalMix = if (recordingGlasmioTabs) 1f else navigationOpticalMix(),
            hideSelectedForOptics = drawingHiddenNavigationForOptics,
            targetKey = targetAdapter?.key.orEmpty(),
            managerEnglishLabels = config.localizeNavigationLabels,
            detachedDirectSelection = usesDetachedDirectSelectionFill(),
            topBarTabs = activeTopBarTabs(),
            feedCollapseActive = !recordingGlasmioTabs && usesFeedCollapseGeometry,
            drawSelectedArtworkDirectly = recordingGlasmioTabs || followsBottomBarMaterial && !config.liquidGlassEnabled &&
                (config.solidBarEnabled || config.blurRadius > 0f),
        )

    private fun foregroundNavigationClipPath(): Path {
        if (usesDetachedDirectSelectionFill()) return renderedSelectionOutline
        if (compoundCollapseProgress > 0f) return renderedSelectionOutline
        if (targetAdapter?.foregroundUsesRenderedSelectionOutline == true)
            return if (targetAdapter?.foregroundRequiresSubmittedIndicatorArtwork == true && !indicatorArtworkSubmitted)
                Path() else renderedSelectionOutline
        val maskInset = density * (targetAdapter?.foregroundMaskInsetDp ?: 1f)
        val cutout = RectF(selectionRect).apply { inset(-maskInset, -maskInset) }
        return Path().apply {
            setBottomBarSquircle(
                cutout,
                cutout.height() * (config.cornerRadiusPercent / 100f),
                config.cornerSmoothing,
            )
        }
    }

    private fun navigationOpticalMix(): Float =
        (if (!indicatorInteractionPolicy.rendersSelectionLens ||
            (targetAdapter?.insetTapArtworkForegroundOnly == true && usesInsetRestingIndicator()) ||
            targetAdapter?.usesNavigationOpticalMix != true || appNavigationState?.navigationOpticalMixEnabled() == false ||
            !config.liquidGlassEnabled || !sliderEnabled) 0f
        else if (targetAdapter?.persistentNavigationOpticalMix == true) 1f
        else if (touching) 1f
        else pressProgress.coerceIn(0f, 1f)) *
            (appNavigationState?.selectionOpticalFraction() ?: 1f).coerceIn(0f, 1f)





















    private fun drawNavigationContent(canvas: Canvas, extraScale: Float, tintBySelection: Boolean) {

        val source = navigationSource?.takeIf { it.width > 0 && it.height > 0 }



        val snapshot = when {

            targetAdapter?.nativeNavigationDrawsInSourceSpace == true -> null

            else -> navigationSnapshot?.takeUnless(Bitmap::isRecycled)

        }

        if (snapshot == null && source == null) return

        val sourceWidth = snapshot?.width ?: source!!.width

        val sourceHeight = snapshot?.height ?: source!!.height

        val indices = enabledNavigationIndices()
        val firstEnabled = indices.firstOrNull() ?: return
        val feedLayout = if (usesFeedCollapseGeometry) adapterBarLayout() else null
        val edge = com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse
        val horizontalPadding = 4f * density
        val slotWidth = edge.artworkSlotWidth(feedLayout, indices.size, horizontalPadding, tabWidthPx())
        val transform = sourceTransformForSlot(sourceWidth, sourceHeight, firstEnabled, 0, slotWidth)

        val projectionCompensation = when (context.packageName) {

            QQ_PACKAGE -> (QQ_TARGET_ICON_DP / QQ_NATIVE_ICON_DP) * config.iconScale /

                transform.scale.coerceAtLeast(0.0001f)

            context.packageName.takeIf { targetAdapter?.nativeNavigationDrawsInSourceSpace == true } ->
                config.iconScale / transform.scale.coerceAtLeast(0.0001f)

            MEITUAN_TAKEOUT_PACKAGE -> config.iconScale / transform.scale.coerceAtLeast(0.0001f)

            context.packageName.takeIf { targetAdapter?.projectedNavigationScale != 1f } ->
                (config.iconScale * (targetAdapter?.projectedNavigationScale ?: 1f)) /
                    transform.scale.coerceAtLeast(0.0001f)

            else -> 1f

        }

        val finalScale = projectionCompensation * extraScale



        if (canvas.isHardwareAccelerated && targetAdapter?.nativeNavigationDrawsInSourceSpace != true) {

            if (snapshot != null) {

                if (snapshot !== navigationContentRecordedBitmap ||

                    sourceWidth != navigationContentRecordedWidth ||

                    sourceHeight != navigationContentRecordedHeight

                ) {

                    val navigationCanvas = navigationContentNode.beginRecording(sourceWidth, sourceHeight)

                    navigationCanvas.drawBitmap(snapshot, 0f, 0f, navigationPaint)

                    navigationContentNode.endRecording()

                    navigationContentNode.setPosition(0, 0, sourceWidth, sourceHeight)

                    navigationContentRecordedBitmap = snapshot

                    navigationContentRecordedWidth = sourceWidth

                    navigationContentRecordedHeight = sourceHeight

                }

            } else {

                val navigationCanvas = navigationContentNode.beginRecording(sourceWidth, sourceHeight)

                val src = source!!

                val saved = src.alpha; if (saved < 0.01f) src.alpha = 1f

                src.draw(navigationCanvas)

                if (saved < 0.01f) src.alpha = saved

                navigationContentNode.endRecording()

                navigationContentNode.setPosition(0, 0, sourceWidth, sourceHeight)

                navigationContentRecordedBitmap = null

            }

        }



        val dark = isDarkGlass()

        for ((visualIndex, index) in indices.withIndex()) {
            val left = horizontalPadding + visualIndex * slotWidth
            val right = left + slotWidth
            val centerX = (left + right) / 2f
            val savedSlot = edge.beginArtwork(canvas, feedLayout, visualIndex, indices.size,
                index == selectedIndex, centerX, height / 2f, slotWidth, horizontalPadding)
            if (savedSlot < 0) continue

            val slotTransform = sourceTransformForSlot(

                sourceWidth,

                sourceHeight,

                index,

                visualIndex,

                slotWidth,
            )

            canvas.clipRect(left, 0f, right, height.toFloat())

            if (appNavigationState?.drawFixedNavigationSlot(

                    canvas = canvas,

                    index = index,

                    selectedIndex = selectedIndex,

                    dark = dark,

                    centerX = centerX,

                    centerY = height / 2f +

                        (slotTransform.dy + sourceHeight * slotTransform.scale / 2f - height / 2f) *

                        finalScale,

                    boxSize = min(sourceWidth / 5f, sourceHeight.toFloat()) *

                        slotTransform.scale * finalScale,

                ) == true

            ) {




                canvas.restoreToCount(savedSlot)

                continue

            }

            val tintLayer = if (tintBySelection) {

                val tint = if (index == selectedIndex) {

                    selectedNavigationAccent()

                } else if (dark) {

                    Color.WHITE

                } else {

                    Color.BLACK

                }

                navigationPaint.colorFilter = BlendModeColorFilter(tint, BlendMode.SRC_IN)

                navigationPaint.alpha = if (index == selectedIndex) 255 else 235

                canvas.saveLayer(left, 0f, right, height.toFloat(), navigationPaint)

            } else {

                -1

            }

            canvas.scale(finalScale, finalScale, centerX, height / 2f)

            val centerAction = targetAdapter?.sourceCenterActionIndex
            if (centerAction != null && index == centerAction) {
                canvas.translate(0f, height * 0.13f + (targetAdapter?.sourceCenterTranslationDp ?: 0f) * density)
                canvas.clipRect(left, 0f, right, height * (targetAdapter?.sourceCenterClipRatio ?: 1f))
            } else {
                canvas.translate(0f, (targetAdapter?.sourceDefaultTranslationDp ?: 0f) * density)
            }

            val contentOffsetY = appNavigationState?.sourceContentOffsetY(
                index, selectedIndex, height, slotTransform.dy, slotTransform.scale
            ) ?: (targetAdapter?.sourceContentOffsetDp ?: 0f) * density

            canvas.translate(slotTransform.dx, slotTransform.dy + contentOffsetY)

            canvas.scale(slotTransform.scale, slotTransform.scale)

            if (targetAdapter?.nativeNavigationDrawsInSourceSpace == true) {


                appNavigationState?.drawNativeNavigation(canvas, source!!, density, drawingHiddenNavigationForOptics)

            } else if (canvas.isHardwareAccelerated) {

                canvas.drawRenderNode(navigationContentNode)

            } else if (snapshot != null) {

                canvas.drawBitmap(snapshot, 0f, 0f, navigationPaint)

            } else {

                val src = source!!

                val saved = src.alpha; if (saved < 0.01f) src.alpha = 1f

                src.draw(canvas)

                if (saved < 0.01f) src.alpha = saved

            }

            if (targetAdapter?.opticalIconBandScale != 1f) {
                val iconBandBottom = height * 0.48f
                canvas.save()
                canvas.clipRect(left, 0f, right, iconBandBottom)
                canvas.scale(targetAdapter?.opticalIconBandScale ?: 1f, targetAdapter?.opticalIconBandScale ?: 1f, centerX, 22f * density)
                if (canvas.isHardwareAccelerated) {
                    canvas.drawRenderNode(navigationContentNode)
                } else if (snapshot != null) {
                    canvas.drawBitmap(snapshot, 0f, 0f, navigationPaint)
                }
                canvas.restore()
            }

            if (tintLayer >= 0) canvas.restoreToCount(tintLayer)

            canvas.restoreToCount(savedSlot)

        }

        navigationPaint.colorFilter = null

        navigationPaint.alpha = 255

    }









    private fun drawQqBadgeOverlay(canvas: Canvas) {

        if (slotCount != 3) return

        val source = navigationSource?.takeIf { it.width > 0 && it.height > 0 } ?: return

        val container = findSlotContainer() ?: return

        val sourceLocation = IntArray(2).also(source::getLocationInWindow)

        for (index in 0 until min(container.childCount, slotCount)) {

            if (isNavigationEntryDisabled(index)) continue

            val visualIndex = enabledNavigationIndices().indexOf(index)

            if (visualIndex < 0) continue

            val transform = sourceTransformForSlot(

                source.width,

                source.height,

                index,

                visualIndex,

            )

            val item = container.getChildAt(index)

            val stack = ArrayDeque<Pair<View, Int>>()

            stack += item to 0

            while (stack.isNotEmpty()) {

                val (candidate, depth) = stack.removeLast()

                if (candidate.javaClass.name == QQ_BADGE_CLASS &&

                    candidate.visibility == View.VISIBLE && candidate.width > 0 && candidate.height > 0

                ) {

                    val badgeLocation = IntArray(2).also(candidate::getLocationInWindow)

                    val centerX = transform.dx +

                        (badgeLocation[0] - sourceLocation[0] + candidate.width / 2f) * transform.scale

                    val centerY = transform.dy +

                        (badgeLocation[1] - sourceLocation[1] + candidate.height / 2f) * transform.scale

                    val badgeScale = max(

                        transform.scale,

                        QQ_BADGE_MIN_HEIGHT_DP * density / candidate.height.coerceAtLeast(1),

                    )

                    val save = canvas.save()

                    canvas.translate(

                        centerX - candidate.width * badgeScale / 2f,

                        centerY - candidate.height * badgeScale / 2f,

                    )

                    canvas.scale(badgeScale, badgeScale)

                    val oldAlpha = candidate.alpha

                    candidate.alpha = 1f

                    candidate.draw(canvas)

                    candidate.alpha = oldAlpha

                    canvas.restoreToCount(save)

                    break

                }

                if (candidate is ViewGroup && depth < 6) {

                    for (childIndex in candidate.childCount - 1 downTo 0) {

                        stack += candidate.getChildAt(childIndex) to (depth + 1)

                    }

                }

            }

        }

    }



    private fun readInstanceField(instance: Any, name: String): Any? {

        var type: Class<*>? = instance.javaClass

        while (type != null) {

            val field = runCatching { type.getDeclaredField(name) }.getOrNull()

            if (field != null) {

                field.isAccessible = true

                return runCatching { field.get(instance) }.getOrNull()

            }

            type = type.superclass

        }

        return null

    }



    private fun uniformSlotTouchX(x: Float): Float =
        activeTopBarTabs()?.toUniform(x, width, 4f * density)
            ?: appNavigationState?.uniformSlotTouchX(x, width, 4f * density) ?: x

    private fun nearestSelectableIndex(rawIndex: Int): Int {

        val clamped = rawIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))

        if (clamped !in nonSelectableIndices && !isNavigationEntryDisabled(clamped)) return clamped

        val direction = if (dragTarget >= selectedIndex) 1 else -1

        for (distance in 1 until slotCount) {

            val preferred = clamped + distance * direction

            if (preferred in 0 until slotCount && preferred !in nonSelectableIndices &&

                !isNavigationEntryDisabled(preferred)

            ) return preferred

            val alternate = clamped - distance * direction

            if (alternate in 0 until slotCount && alternate !in nonSelectableIndices &&

                !isNavigationEntryDisabled(alternate)

            ) return alternate

        }

        return selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))

    }



    private fun isNavigationEntryDisabled(index: Int): Boolean =

        index in 0 until slotCount &&

            (config.hiddenMask and (1 shl index) != 0 || targetAdapter?.isNavigationEntryDisabled(index, slotCount) == true ||
                appNavigationState?.isNavigationEntryAvailable(index) == false)



    private var cachedOrder = ""
    private var cachedSlots = emptyList<Int>()
    private var orderedSlots = emptyList<Int>()
    private fun orderedNavigationSlots(slots: List<Int>): List<Int> {
        if (config.entryOrder.isEmpty()) return slots
        if (cachedOrder != config.entryOrder || cachedSlots != slots) {
            cachedOrder = config.entryOrder
            cachedSlots = slots.toList()
            orderedSlots = com.stay.liquidglass.config.orderedEntries(cachedSlots, cachedOrder)
        }
        return orderedSlots
    }

    private var allSlotIndices: List<Int> = emptyList()

    private fun enabledNavigationIndices(layout: com.stay.liquidglass.hook.adapters.AdapterBarLayout? = adapterBarLayout()): List<Int> {
        val indices = layout?.navigationIndices ?: run {
            if (allSlotIndices.size != slotCount) allSlotIndices = List(slotCount) { it }
            allSlotIndices
        }
        for (i in indices.indices) if (isNavigationEntryDisabled(indices[i])) {
            return orderedNavigationSlots(indices.filterNot(::isNavigationEntryDisabled))
        }
        return orderedNavigationSlots(indices)
    }



    private fun visualSlotCount(): Int = enabledNavigationIndices().size.coerceAtLeast(1)









    private fun setNativeBarTouchable(view: View?, touchable: Boolean) {

        if (view == null) return

        if (appNavigationState?.setNativeBarTouchable(view, touchable) == true) return

        view.isClickable = touchable
        view.isFocusable = touchable

        if (view is ViewGroup) {

            for (i in 0 until view.childCount) {

                setNativeBarTouchable(view.getChildAt(i), touchable)

            }

        }

    }



    private fun visualPositionForNavigationIndex(index: Int): Float {

        val enabled = enabledNavigationIndices().let {
            if (targetAdapter?.reverseVisualSlotOrder == true) it.asReversed() else it
        }

        val position = enabled.indexOf(index).takeIf { it >= 0 } ?: 0

        return position.toFloat()

    }



    private fun navigationIndexForVisualIndex(visualIndex: Int): Int {

        val enabled = enabledNavigationIndices().let {
            if (targetAdapter?.reverseVisualSlotOrder == true) it.asReversed() else it
        }

        return enabled.getOrElse(visualIndex.coerceIn(0, enabled.lastIndex.coerceAtLeast(0))) {

            selectedIndex.coerceIn(0, (slotCount - 1).coerceAtLeast(0))

        }

    }



    private fun clearGlasmioTabRequest() {
        if (glasmioColdRequest.value != null) {
            coldTapMotionGate?.cancel()
            glasmioColdRequest.value = null
        }
        requestedGlasmioTab = null
        removeCallbacks(expireGlasmioRequest)
    }

    private fun selectSharedGlasmioTab(index: Int) {
        if (isNavigationEntryDisabled(index)) return
        clearGlasmioTabRequest()
        val gate = coldTapMotionGate
        gate?.cancel()
        val shared = sharedGlass != null && sharedNavigation
        if (shared && index !in nonSelectableIndices) requestedGlasmioTab = index

        if (gate != null && index != selectedIndex && isFirstVisitPage(index)) {
            firstVisitPageSwitch?.seed(selectedIndex, slotCount)
            if (firstVisitPageSwitch?.isCommitted(index, slotCount) == false) {
                lateinit var request: GlasmioColdRequest
                request = GlasmioColdRequest(index) {
                    if (glasmioColdRequest.value === request) gate.onSettledFrameDrawn()
                }
                if (gate.begin(900L) {
                    glasmioColdRequest.value = null
                    if (!shared) glasmio?.awaitPageConfirmation()
                    dispatchGlasmioTab(index)
                }) {
                    glasmioColdRequest.value = request
                    invalidate()
                    return
                }
            }
        }
        dispatchGlasmioTab(index)
    }

    private fun dispatchGlasmioTab(index: Int) {
        if (requestedGlasmioTab == index) postDelayed(expireGlasmioRequest, 300L)
        performNavigationSelectionNow(index)
        invalidate()
    }

    private fun performNavigationSelection(index: Int, directTap: Boolean = false) {

        if (isNavigationEntryDisabled(index)) return
        if (sharedGlass != null && sharedNavigation) {
            selectSharedGlasmioTab(index)
            return
        }
        val gate = coldTapMotionGate
        gate?.cancel()
        if (gate != null && directTap && directSelectionSlide && config.liquidGlassEnabled &&
            !config.solidBarEnabled &&
            isFirstVisitPage(index) && firstVisitPageSwitch?.isCommitted(index, slotCount) == false &&
            gate.begin(if (!config.simplifyTabSwitch) 900L else 500L) {
                performNavigationSelectionNow(index)
                postInvalidateOnAnimation()
            }) return
        performNavigationSelectionNow(index)
    }

    private fun isFirstVisitPage(index: Int): Boolean =
        primaryNavigationHost && sliderEnabled && index in 0 until slotCount && index !in nonSelectableIndices &&
            navigationSource?.let { targetAdapter?.isFirstVisitPage(it, index, slotCount) } == true

    private fun markFirstVisitDispatched(index: Int) {
        if (isFirstVisitPage(index)) {
            firstVisitPageSwitch?.dispatched(index, slotCount)
        }
    }

    private fun performNavigationSelectionNow(index: Int) {

        if (isNavigationEntryDisabled(index)) return

        if (!indicatorGestureActive) {
            barAnimationPriorityUntil = SystemClock.uptimeMillis() + 240L
        }

        if (index >= slotCount && targetAdapter?.ownsNavigationTap != true &&
            adapterBarLayout()?.actionIndex == index) {
            appNavigationState?.performTap(this, navigationSource, index, slotCount)
            return
        }

        if (targetAdapter?.ownsNavigationTap == true) {
            if (traceOpticalWork("LiquidTab.NativeTapCPU") {
                    appNavigationState?.performTap(this, navigationSource, index, slotCount)
                } == true) {
                if (targetAdapter?.commitSelectionAfterTap == true) {
                    selectedIndex = index.coerceIn(0, slotCount - 1)
                    selectionInitialized = true
                }
                markFirstVisitDispatched(index)
                afterNativeNavigationClick()
                appNavigationState?.onTapSucceeded { delay ->
                    if (delay <= 0L) postInvalidateOnAnimation()
                    else postDelayed({ postInvalidateOnAnimation() }, delay)
                }
            }
            return
        }

        if (appNavigationState?.onNavigationSelectionRequested(
                index, slotCount, SystemClock.uptimeMillis(),
            ) == true
        ) {
            pendingNavigationSignature = Long.MIN_VALUE
            pendingNavigationStableFrames = 0
            navigationSnapshotFrozenUntil = 0L
            postInvalidateOnAnimation()
        }

        if (appNavigationState?.dispatchNativeNavigationTap(this, navigationSource, index, slotCount) == true ||
            targetAdapter?.dispatchNavigationTap(navigationSource, index, slotCount) == true
        ) {
                markFirstVisitDispatched(index)
                selectedIndex = index.coerceIn(0, slotCount - 1)

                selectionInitialized = true

                postInvalidateOnAnimation()

                postDelayed({ postInvalidateOnAnimation() }, 80L)

                return

        }








        if (context.packageName == MI_THEME_PACKAGE ||

            context.packageName == MI_THEME_PROXY_PACKAGE

        ) {

            val source = navigationSource

            if (source != null && source.isAttachedToWindow && source.width > 0 &&

                source.height > 0

            ) {

                val x = source.width * (index + 0.5f) / slotCount

                val y = source.height / 2f

                val now = SystemClock.uptimeMillis()

                listOf(

                    MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0),

                    MotionEvent.obtain(now, now + 48L, MotionEvent.ACTION_UP, x, y, 0),

                ).forEach { event ->

                    runCatching { source.dispatchTouchEvent(event) }

                    event.recycle()

                }

                selectedIndex = index.coerceIn(0, slotCount - 1)

                selectionInitialized = true

                markFirstVisitDispatched(index)
                postInvalidateOnAnimation()

                postDelayed({ postInvalidateOnAnimation() }, 80L)

                return

            }

        }

        if (context.packageName == FILE_MANAGER_PACKAGE && sliderEnabled) {





            val fmSource = navigationSource as? ViewGroup ?: return

            val target = if (index < 2) {

                fmSource.getChildAtOrNull(index)

            } else if (index == 2) {

                (0 until fmSource.childCount).mapNotNull { fmSource.getChildAt(it) as? ImageView }

                    .firstOrNull { it.width > 0 && it.height > 0 }

            } else {

                null

            }

            if (target?.performClick() == true) {

                markFirstVisitDispatched(index)
                afterNativeNavigationClick()

                return

            }

        }

        val container = findSlotContainer() ?: return

        val item = container.getChildAtOrNull(index) ?: return

        if (item.performClick()) {

            markFirstVisitDispatched(index)
            afterNativeNavigationClick()

            return

        }

        val stack = ArrayDeque<Pair<View, Int>>()

        stack += item to 0

        while (stack.isNotEmpty()) {

            val (view, depth) = stack.removeLast()

            if (view !== item && view.isShown && view.isClickable && view.performClick()) {

                markFirstVisitDispatched(index)
                afterNativeNavigationClick()

                return

            }

            if (view is ViewGroup && depth < 5) {

                for (childIndex in 0 until view.childCount) {

                    stack += view.getChildAt(childIndex) to (depth + 1)

                }

            }

        }

    }









    private fun afterNativeNavigationClick() {

        if (context.packageName == QQ_PACKAGE) {

            requestQqStaticBackdropRefresh(120L)

            return

        }

        val settleMs = if (context.packageName == MEITUAN_TAKEOUT_PACKAGE) MEITUAN_SELECTION_SETTLE_MS
            else targetAdapter?.selectionSettleMs ?: 0L
        if (settleMs <= 0L) return

        navigationSnapshotFrozenUntil = SystemClock.uptimeMillis() + settleMs

        postDelayed({

            navigationSnapshotSignature = Long.MIN_VALUE

            pendingNavigationSignature = Long.MIN_VALUE

            pendingNavigationStableFrames = 0

            invalidate()

        }, settleMs)

        postDelayed({ invalidate() }, settleMs + 32L)

        postDelayed({ invalidate() }, settleMs + 64L)

    }



    private fun createRuntimeShader(source: String, name: String): RuntimeShader? {
        if (boundedContourShaders != null &&
            (source == ROUNDED_RECT_REFRACTION_SHADER || source == ROUNDED_RECT_DISPERSION_SHADER)) {
            val specialized = com.stay.liquidglass.rendering.BoundedContourShader.specialize(source)
            if (specialized != null) {
                runCatching { RuntimeShader(specialized) }
                    .onSuccess { shader -> boundedContourShaders[shader] = -1L; return shader }
                    .onFailure { error ->
                        Log.w(DIAGNOSTIC_TAG, "bounded contour $name unavailable; keeping original shader", error)
                    }
            }
        }
        return runCatching { RuntimeShader(source) }

            .onFailure { error ->

                Log.e(DIAGNOSTIC_TAG, "shader $name creation failed", error)

                XposedBridge.log("[$DIAGNOSTIC_TAG] shader $name creation failed: $error")

            }

            .getOrNull()
    }



    private fun configureGlassEffects() {
        if (useGlasmio || usesSharedGlasmio || sharedGlass != null) return
        opticsConfiguredDuringCollapse = (adapterBarLayout()?.collapseProgress ?: 0f) > 0f
        clearIndicatorEffectCache()
        com.stay.liquidglass.rendering.LiquidMotion.configure(this,
            config.flowHorizontalStrength, config.flowVerticalStrength)
        lastTiltOpticsX = Float.NaN
        lastTiltOpticsY = Float.NaN

        appNavigationState?.onOpticalRendererConfigurationChanged()

        if (config.solidBarEnabled) {
            postureBackdropBlurEffect = null
            outerGlassEffect = null
            tabsBackdropEffect = null
            opticalSurfaceOuterGlassEffect = null
            sharedOpticalBlurEffect = null
            sharedOpticalBlurPrepared = false
            outerLensShader = null
            combinedOuterLensShader = null
            opticalSurfaceOuterLensShader = null
            indicatorLensShader = null
            return
        }


        val blurRadius = config.blurRadius * density * (targetAdapter?.secondaryBlurScale ?: 1f)

        val blurred = targetAdapter?.backdropBlurEffect(blurRadius)
            ?: com.stay.liquidglass.rendering.NativeBackdropBlur.effect(blurRadius)

        postureBackdropBlurEffect = blurred

        sharedOpticalBlurPrepared = false

        sharedOpticalBlurEffect = blurred

        if (!config.liquidGlassEnabled) {

            outerLensShader = null
            combinedOuterLensShader = null
            opticalSurfaceOuterLensShader = null
            indicatorLensShader = null

            val blurOnly = config.blurRadius > 0f
            outerGlassEffect = blurred.takeIf { blurOnly }

            tabsBackdropEffect = blurred.takeIf { blurOnly }

            opticalSurfaceOuterGlassEffect = blurred.takeIf { blurOnly }

            return

        }

        if (outerLensShader == null) {

            val source = if (panelPointer != null) com.stay.liquidglass.rendering.PanelPointer.source
                else ROUNDED_RECT_REFRACTION_SHADER
            outerLensShader = createRuntimeShader(source, "outer")

        }

        if (indicatorInteractionPolicy.rendersSelectionLens && combinedOuterLensShader == null) {

            combinedOuterLensShader = createRuntimeShader(ROUNDED_RECT_REFRACTION_SHADER, "tabs")

        }

        if (opticalSurfaceOuterLensShader == null) {

            opticalSurfaceOuterLensShader =

                createRuntimeShader(ROUNDED_RECT_REFRACTION_SHADER, "optical-surface-outer")

        }

        if (indicatorInteractionPolicy.rendersSelectionLens && indicatorLensShader == null) {

            indicatorLensShader = createRuntimeShader(ROUNDED_RECT_DISPERSION_SHADER, "indicator")

        }

        val outer = outerLensShader

        val combinedOuter = combinedOuterLensShader

        val opticalSurfaceOuter = opticalSurfaceOuterLensShader

        val indicator = indicatorLensShader

        if (outer == null || width <= 0 || height <= 0 ||
            (indicatorInteractionPolicy.rendersSelectionLens && (combinedOuter == null || indicator == null))) return



        setOuterLensUniforms(outer, refractionHeightDp = 24f * panelRefractionDepthScale)
        panelPointer?.bind(outer, width, height, backdropPaddingPx())

        combinedOuter?.let(::setTabsBackdropLensUniforms)

        opticalSurfaceOuter?.let {

            setOuterLensUniforms(

                it,

                refractionHeightDp = 10f,

                refractionAmountDp = -26f,

            )

        }




        val outerLensEffect = RenderEffect.createRuntimeShaderEffect(outer, "content")

        outerGlassEffect = if (reuseOpticalBlur) outerLensEffect else
            RenderEffect.createChainEffect(outerLensEffect, blurred)




        opticalSurfaceOuterGlassEffect = opticalSurfaceOuter?.let {

            RenderEffect.createChainEffect(

                RenderEffect.createRuntimeShaderEffect(it, "content"),

                blurred,

            )

        }



        tabsBackdropEffect = combinedOuter?.let {
            val tabLensEffect = RenderEffect.createRuntimeShaderEffect(it, "content")
            if (reuseOpticalBlur) tabLensEffect else RenderEffect.createChainEffect(tabLensEffect, blurred)
        }





    }



    private fun setOuterLensUniforms(

        shader: RuntimeShader,

        refractionHeightDp: Float = 24f,

        refractionAmountDp: Float = -24f,

    ) {

        val corner = outerCornerRadiusPx()

        val padding = backdropPaddingPx()

        shader.setFloatUniform("size", width.toFloat(), height.toFloat())
        val compound = adapterBarLayout()
        shader.setFloatUniform("detachedGeometry", compound?.mainWidth ?: 0f,
            compound?.let { it.actionLeft + it.actionSize / 2f } ?: 0f,
            compound?.let { it.actionSize / 2f } ?: 0f)

        shader.setFloatUniform("offset", -padding, -padding)
        shader.setFloatUniform("safeSampleBounds", padding + 0.5f, padding + 0.5f,
            padding + width - 0.5f, padding + height - 0.5f)

        shader.setFloatUniform("cornerRadii", corner, corner, corner, corner)

        setOuterLensMaterialUniforms(shader, refractionHeightDp, refractionAmountDp)
    }

    private fun setOuterLensMaterialUniforms(
        shader: RuntimeShader, refractionHeightDp: Float = 24f, refractionAmountDp: Float = -24f,
    ) {
        shader.setFloatUniform("refractionHeight",
            com.stay.liquidglass.rendering.BottomBarRefraction.depthPx(
                refractionHeightDp * density, height.toFloat(), density))

        val refraction = refractionMultiplier()
        shader.setFloatUniform("refractionAmount", refractionAmountDp * density *
            (targetAdapter?.outerRefractionScale ?: 1f) * refraction)
        shader.setFloatUniform("refractionReduction", 1f - refraction)

        shader.setFloatUniform("depthEffect", 0f)
        shader.setFloatUniform("tiltBias", 0f, 0f)
        shader.setFloatUniformExact("flowingLiquidEnabled", if (targetAdapter?.flowingLiquidEnabled == true) 1f else 0f)
        shader.setFloatUniform("fullSurfaceWeight",
            if (tiltRefractionEnabled && targetAdapter?.flowingLiquidEnabled == true) 1f else 0f)
        shader.setFloatUniformExact("unifiedDropletPilot", if (targetAdapter?.unifiedDropletPilot == true) 1f else 0f)
        shader.setFloatUniformExact("directionalRimPilot", if (targetAdapter?.directionalRimPilot == true) 1f else 0f)
        shader.setFloatUniformExact("monotoneFlowPilot", if (targetAdapter?.directionalRimPilot == true) 1f else 0f)
        shader.setFloatUniform("flowRipple", 0f, 0f, 1f, 0f)
        shader.setFloatUniform("flowRebound", 0f, 0f)
        shader.setFloatUniformExact("flowMotionEnabled", if (targetAdapter?.liquidMotionEnabled == true) 1f else 0f)

    }



    private fun setTabsBackdropLensUniforms(shader: RuntimeShader) {

        val rowHeight = (height - 8f * density).coerceAtLeast(1f)

        val rowTop = (height - rowHeight) / 2f

        val rowLeft = 4f * density

        val rowWidth = ((adapterBarLayout()?.mainWidth ?: width.toFloat()) - 8f * density).coerceAtLeast(1f)

        val corner = rowHeight / 2f

        val padding = backdropPaddingPx()






        shader.setFloatUniform("size", rowWidth, rowHeight)
        shader.setFloatUniform("detachedGeometry", 0f, 0f, 0f)

        shader.setFloatUniform("offset", -(padding + rowLeft), -(padding + rowTop))
        shader.setFloatUniform("safeSampleBounds", padding + rowLeft + 0.5f, padding + rowTop + 0.5f,
            padding + rowLeft + rowWidth - 0.5f, padding + rowTop + rowHeight - 0.5f)

        shader.setFloatUniform("cornerRadii", corner, corner, corner, corner)

        val hiddenRefractionHeight = com.stay.liquidglass.rendering.BottomBarRefraction.depthPx(
            24f * density, rowHeight, density)
        shader.setFloatUniform("refractionHeight", hiddenRefractionHeight)

        shader.setFloatUniform("refractionAmount", -24f * density *
            (targetAdapter?.outerRefractionScale ?: 1f) * refractionMultiplier())
        shader.setFloatUniform("refractionReduction", 1f - refractionMultiplier())

        shader.setFloatUniform("depthEffect", 0f)
        shader.setFloatUniform("tiltBias", 0f, 0f)
        shader.setFloatUniformExact("flowingLiquidEnabled", if (targetAdapter?.flowingLiquidEnabled == true) 1f else 0f)
        shader.setFloatUniform("fullSurfaceWeight",
            if (tiltRefractionEnabled && targetAdapter?.flowingLiquidEnabled == true) indicatorPostureBlend() else 0f)
        shader.setFloatUniformExact("unifiedDropletPilot", if (targetAdapter?.unifiedDropletPilot == true) 1f else 0f)
        shader.setFloatUniformExact("directionalRimPilot", if (targetAdapter?.directionalRimPilot == true) 1f else 0f)
        shader.setFloatUniformExact("monotoneFlowPilot", if (targetAdapter?.directionalRimPilot == true) 1f else 0f)
        shader.setFloatUniform("flowRipple", 0f, 0f, 1f, 0f)
        shader.setFloatUniform("flowRebound", 0f, 0f)
        shader.setFloatUniformExact("flowMotionEnabled", if (targetAdapter?.liquidMotionEnabled == true) 1f else 0f)

    }



internal fun hasUsableBackdrop(): Boolean =

        appNavigationState?.requiresSampledBackdrop() != false && !compositorBlurBehind && (

            (liveBackdropActive && liveBackdropNode.hasDisplayList()) ||

                appNavigationState?.videoBackdrop()?.bitmap?.let { !it.isRecycled } == true ||

                backdrop?.let { !it.isRecycled } == true

            )



    private fun drawBackdropContent(canvas: Canvas, destination: RectF) {

        val appVideoBackdrop = appNavigationState?.videoBackdrop()
        if (appVideoBackdrop != null) {

            appVideoBackdrop.bitmap.takeUnless(Bitmap::isRecycled).takeUnless { appNavigationState?.blocksBackdropSampling == true }?.let { bmp ->
                if (appVideoBackdrop.surfaceWidth > 0 && appVideoBackdrop.surfaceHeight > 0) {
                    val hostLoc = IntArray(2).also(::getLocationInWindow)
                    val padX = ((destination.width() - width) / 2f).roundToInt()
                    val padY = ((destination.height() - height) / 2f).roundToInt()
                    hostLoc[0] -= padX
                    hostLoc[1] -= padY
                    val hostRight = hostLoc[0] + destination.width().roundToInt()
                    val hostBottom = hostLoc[1] + destination.height().roundToInt()
                    val sLeft = appVideoBackdrop.surfaceLeft
                    val sTop = appVideoBackdrop.surfaceTop
                    val sRight = sLeft + appVideoBackdrop.surfaceWidth
                    val sBottom = sTop + appVideoBackdrop.surfaceHeight
                    val cropLeft = maxOf(hostLoc[0], sLeft)
                    val cropTop = maxOf(hostLoc[1], sTop)
                    val cropRight = minOf(hostRight, sRight)
                    val cropBottom = minOf(hostBottom, sBottom)
                    if (cropRight > cropLeft && cropBottom > cropTop) {
                        val sx = bmp.width.toFloat() / appVideoBackdrop.surfaceWidth
                        val sy = bmp.height.toFloat() / appVideoBackdrop.surfaceHeight
                        val src = Rect(
                            ((cropLeft - sLeft) * sx).roundToInt(),
                            ((cropTop - sTop) * sy).roundToInt(),
                            ((cropRight - sLeft) * sx).roundToInt(),
                            ((cropBottom - sTop) * sy).roundToInt(),
                        )
                        val dstLeft = (cropLeft - hostLoc[0]) +
                            destination.left
                        val dstTop = (cropTop - hostLoc[1]) +
                            destination.top
                        val dstRight = (cropRight - hostLoc[0]) +
                            destination.left
                        val dstBottom = (cropBottom - hostLoc[1]) +
                            destination.top
                        if (src.width() > 0 && src.height() > 0) {
                            canvas.drawBitmap(
                                bmp, src,
                                RectF(dstLeft, dstTop, dstRight, dstBottom),
                                indicatorPaint,
                            )
                        }
                    } else {
                    }
                } else {
                    canvas.drawBitmap(bmp, null, destination, indicatorPaint)
                }
            }

            if (canvas.isHardwareAccelerated && liveBackdropActive &&

                liveBackdropNode.hasDisplayList()

            ) {

                val overlaySave = canvas.saveLayer(destination, null)
                canvas.drawRenderNode(liveBackdropNode)
                canvas.restoreToCount(overlaySave)

            }

            return

        }

        val compositorBackdropReady = targetAdapter?.usesDirectOpticalBackdropMode == true &&

            opticalSurfaceSurfacePipelineActive && backdrop?.let { !it.isRecycled } == true

        if (!compositorBackdropReady && canvas.isHardwareAccelerated &&

            liveBackdropActive && liveBackdropNode.hasDisplayList()

        ) {

            canvas.drawRenderNode(liveBackdropNode)

            return

        }

        backdrop?.takeUnless(Bitmap::isRecycled)?.let {
            if (appNavigationState?.drawSampledBackdrop(canvas, it, destination, indicatorPaint) != true) {
                canvas.drawBitmap(it, null, destination, indicatorPaint)
            }
        }

    }








    private fun prepareLiveBackdropScene(): Boolean =
        traceOpticalWork("LiquidTab.SceneCPU") { prepareLiveBackdropSceneContent() }

    private val retainedSceneValues = FloatArray(9)
    private fun prepareRetainedNavigationBackdrop(
        state: com.stay.liquidglass.hook.adapters.AppNavigationState,
    ): Boolean {
        val scene = state.retainedNavigationBackdrop()
        if (scene == null || !scene.node.hasDisplayList()) {
            clearLiveBackdropForAdapter()
            return false
        }
        val padding = backdropPaddingPx().roundToInt()
        val expandedWidth = width + padding * 2
        val expandedHeight = height + padding * 2
        val location = sceneHostLocation.also(::getLocationOnScreen)
        val base = if (isDarkGlass()) Color.BLACK else Color.WHITE
        scene.toScreen.getValues(retainedSceneValues)
        var signature = System.identityHashCode(scene.node).toLong()
        signature = signature * 31 + retainedSceneValues.contentHashCode()
        signature = signature * 31 + location[0]
        signature = signature * 31 + location[1]
        signature = signature * 31 + expandedWidth
        signature = signature * 31 + expandedHeight
        signature = signature * 31 + padding
        signature = signature * 31 + base
        if (signature != liveBackdropSignature || !liveBackdropNode.hasDisplayList()) {
            liveBackdropNode.setPosition(0, 0, expandedWidth, expandedHeight)
            val recording = liveBackdropNode.beginRecording(expandedWidth, expandedHeight)
            try {
                recording.drawColor(base)
                recording.translate((padding - location[0]).toFloat(), (padding - location[1]).toFloat())
                recording.concat(scene.toScreen)
                recording.drawRenderNode(scene.node)
            } finally {
                liveBackdropNode.endRecording()
            }
            liveBackdropSignature = signature
            pendingBackdropSignature = Long.MIN_VALUE
            pendingBackdropStableFrames = 0
        }
        liveBackdropActive = true
        if (sharedGlass == null && !useGlasmio && outerGlassEffect == null) configureGlassEffects()
        return true
    }

    private fun prepareLiveBackdropSceneContent(): Boolean {
        checkVideoTree()
        if (!config.backdropCapture || config.solidBarEnabled) {
            liveBackdropActive = false
            sharedOpticalBlurPrepared = false
            return false
        }
        if (appNavigationState?.requiresSampledBackdrop() == false) return false

        if (appNavigationState?.skipLiveBackdrop(selectedIndex) == true) {



            liveBackdropActive = false

            return false

        }

        if (!hasSplitVideoScene && appNavigationState?.canReuseLiveBackdrop(selectedIndex) == true &&
            liveBackdropNode.hasDisplayList() && liveBackdropSignature != Long.MIN_VALUE &&
            liveBackdropNode.width == width + backdropPaddingPx().roundToInt() * 2 &&
            liveBackdropNode.height == height + backdropPaddingPx().roundToInt() * 2
        ) {





            liveBackdropActive = true

            return true

        }


        if (appNavigationState?.needsSurfaceBackdrop() == true) {

            liveBackdropActive = false

            return false

        }

        if (appNavigationState?.retainBackdropDuringTransition(SystemClock.uptimeMillis()) == true &&

            liveBackdropNode.hasDisplayList()

        ) {




            liveBackdropActive = true

            return true

        }




        if (targetAdapter?.usesOpticalSurfacePipeline == true && !isOpticalSurfaceSelected()) {



            if (opticalSurfaceBackdropPadding != 0f) {

                opticalSurfaceBackdropPadding = 0f

                configureGlassEffects()

            }

        }


        if (isOpticalSurfaceSelected()) {

            liveBackdropActive = false

            return false

        }








        if (context.packageName == MEITUAN_TAKEOUT_PACKAGE) {

            if (liveBackdropActive || liveBackdropNode.hasDisplayList()) {



                liveBackdropActive = false

                liveBackdropNode.setRenderEffect(null)

                liveBackdropNode.discardDisplayList()

                liveBackdropSignature = Long.MIN_VALUE

                pendingBackdropSignature = Long.MIN_VALUE

                pendingBackdropStableFrames = 0

                configureGlassEffects()

                invalidate()

            }

            return false

        }

        if (!isHardwareAccelerated || width <= 0 || height <= 0) return false

        appNavigationState?.takeIf { it.suppliesRetainedNavigationBackdrop }?.let {
            return prepareRetainedNavigationBackdrop(it)
        }

        if (appNavigationState?.retainHomeBackdrop(selectedIndex) == true && liveBackdropNode.hasDisplayList()

        ) {





            liveBackdropActive = true

            return true

        }

        val adapterScene = appNavigationState?.resolveBackdropScene(this)
        val content = (adapterScene?.parent ?: parent) as? ViewGroup ?: return false
        val hostIndex = if (adapterScene != null) content.childCount else

            content.indexOfChild(this).takeIf { it >= 0 } ?: return false





        if (sceneSweepInProgress) return liveBackdropActive

        sceneSweepInProgress = true

        val nodes = sceneNodesScratch

        val views = sceneViewsScratch

        try {

        var glasmioSourceDirty = false
        var directChildren = true
        val safeSceneViews = appNavigationState?.backdropSceneViews(content, hostIndex)
        for (index in 0 until (safeSceneViews?.size ?: hostIndex)) {
            val child = safeSceneViews?.get(index) ?: content.getChildAt(index)


            if (adapterScene != null && child !== adapterScene &&
                !(safeSceneViews != null && appNavigationState?.backdropSceneViewsAreDescendants == true)) continue

            if (child === opticalSurfaceSurfaceView || child is com.stay.liquidglass.hook.glasmio.BottomEdgeBlur) continue
            if (sharedGlass != null && safeSceneViews == null && adapterScene == null &&
                (child is GlassHostLayout || child is AdapterOwnedOverlay)) continue

            if (child.visibility != View.VISIBLE || child.alpha <= 0.001f || child.width <= 0 || child.height <= 0) continue

            if ((glasmio != null || sharedGlass != null) && com.stay.liquidglass.hook.adapters.xhs.XhsSceneDamage.sourceDirty(child))
                glasmioSourceDirty = true
            val node = viewRenderNode(child) ?: continue

            if (!node.hasDisplayList()) continue

            views += child

            nodes += node

        }

        if (nodes.isEmpty()) {

            if (safeSceneViews != null) {
                clearLiveBackdropForAdapter()
                return false
            }

            liveBackdropActive = liveBackdropNode.hasDisplayList()

            return liveBackdropActive

        }



        val padding = backdropPaddingPx().roundToInt()

        val expandedWidth = width + padding * 2

        val expandedHeight = height + padding * 2

        val contentLocation = sceneContentLocation
        val hostLocation = sceneHostLocation
        if (content.rootView !== rootView) {
            content.getLocationOnScreen(contentLocation)
            getLocationOnScreen(hostLocation)
        } else {
            content.getLocationInWindow(contentLocation)
            getLocationInWindow(hostLocation)
        }

        val rawOffsetX = contentLocation[0] - hostLocation[0] + padding

        val rawOffsetY = contentLocation[1] - hostLocation[1] + padding





        if (liveBackdropStableOffsetX == Int.MIN_VALUE ||

            abs(rawOffsetX - liveBackdropStableOffsetX) > 1

        ) liveBackdropStableOffsetX = rawOffsetX

        if (liveBackdropStableOffsetY == Int.MIN_VALUE ||

            abs(rawOffsetY - liveBackdropStableOffsetY) > 1

        ) liveBackdropStableOffsetY = rawOffsetY

        val offsetX = liveBackdropStableOffsetX

        val offsetY = liveBackdropStableOffsetY

        var signature = 17L

        val adapterSceneBase = adapterScene?.let {
            appNavigationState?.backdropSceneBaseColor(it, surfaceContainerColor(isDarkGlass()))
        } ?: liveSceneBackgroundColor(content)
        signature = signature * 31L + adapterSceneBase

        signature = signature * 31L + expandedWidth

        signature = signature * 31L + expandedHeight

        signature = signature * 31L + offsetX

        signature = signature * 31L + offsetY

        for (index in nodes.indices) {

            val view = views[index]

            signature = signature * 31L + System.identityHashCode(nodes[index])

            signature = signature * 31L + view.width

            signature = signature * 31L + view.height

            if (safeSceneViews != null) {
                if (view.parent !== content) directChildren = false
                val location = sceneChildLocation.also(view::getLocationInWindow)
                signature = signature * 31L + location[0]
                signature = signature * 31L + location[1]
            }

        }








        val skipStableDelay = glasmio != null || sharedGlass != null || barVisibilityAnimating || targetAdapter?.skipBackdropStableDelay == true



        val hasRetainedScene = liveBackdropNode.hasDisplayList()

        if (!skipStableDelay && signature != liveBackdropSignature && hasRetainedScene) {

            if (signature == pendingBackdropSignature) {

                pendingBackdropStableFrames++

            } else {

                pendingBackdropSignature = signature

                pendingBackdropStableFrames = 1

            }

            if (pendingBackdropStableFrames < BACKDROP_STABLE_FRAMES) {

                liveBackdropActive = true

                return true

            }

        }









        val forceCompositorFrame =

            (targetAdapter?.forceCompositorFrames == true ||
                appNavigationState?.forceLiveBackdropFrame(selectedIndex) == true) &&

                isShown && alpha > 0.001f

        val inspectTransform = sharedGlass != null && directChildren &&
            (adapterScene != null || content.background == null ||
                content.background is android.graphics.drawable.ColorDrawable)
        val customTransform = inspectTransform &&
            targetAdapter?.liveBackdropTransform(content, this, preciseSceneTransform) == true
        if (customTransform) {
            preciseSceneTransform.getValues(sceneMatrixValues)
            for (v in sceneMatrixValues) signature = signature * 31L + v.toRawBits()
        }
        val retainCommands = inspectTransform
        if (retainCommands) {
            signature = signature * 31 + content.scrollX
            signature = signature * 31 + content.scrollY
            signature = signature * 31 + System.identityHashCode(content)
            if (adapterScene == null) {
                val background = content.background as? android.graphics.drawable.ColorDrawable
                signature = signature * 31 + (background?.color ?: 0)
                signature = signature * 31 + (background?.alpha ?: 0)
                signature = signature * 31 + System.identityHashCode(background)
            }
        }
        val surfacePath = if (sharedGlass != null || glasmio != null) SurfaceSafeScene.paths(this) else null
        val splitScene = surfacePath != null && views.any { it in surfacePath }
        hasSplitVideoScene = splitScene
        signature = signature * 31 + if (splitScene) 1 else 0
        if (splitScene && surfacePath != null) {
            for (v in surfacePath) {
                signature = signature * 31 + System.identityHashCode(v)
                signature = signature * 31 + v.scrollX
                signature = signature * 31 + v.scrollY
                signature = signature * 31 + v.left
                signature = signature * 31 + v.top
                if (!v.matrix.isIdentity) {
                    v.matrix.getValues(sceneMatrixValues)
                    for (value in sceneMatrixValues) signature = signature * 31 + value.toRawBits()
                }
            }
        }
        val sceneChanged = signature != liveBackdropSignature || !hasRetainedScene ||
            (splitScene && (glasmioSourceDirty || content.isLayoutRequested))

        if (sceneChanged || (forceCompositorFrame && !retainCommands)) {


            val recording = liveBackdropNode.beginRecording(expandedWidth, expandedHeight)

            recording.drawColor(adapterSceneBase)

            recording.clipRect(0f, 0f, expandedWidth.toFloat(), expandedHeight.toFloat())

            if (customTransform || (!inspectTransform &&
                targetAdapter?.liveBackdropTransform(content, this, preciseSceneTransform) == true)) {
                recording.translate(padding.toFloat(), padding.toFloat())
                recording.concat(preciseSceneTransform)
            } else {
                recording.translate(offsetX.toFloat(), offsetY.toFloat())
            }

            if (adapterScene == null) {
                content.background?.let { background ->
                    recording.save()
                    recording.translate(content.scrollX.toFloat(), content.scrollY.toFloat())
                    background.draw(recording)
                    recording.restore()
                }
            }

            for (index in nodes.indices) {
                if (safeSceneViews == null) {
                    if (surfacePath == null) recording.drawRenderNode(nodes[index])
                    else SurfaceSafeScene.draw(recording, views[index], nodes[index], surfacePath)
                } else {
                    recording.save()
                    val ancestors = ArrayList<View>()
                    var ancestor = views[index].parent as? View
                    while (ancestor != null && ancestor !== content) {
                        ancestors += ancestor
                        ancestor = ancestor.parent as? View
                    }
                    recording.translate(-content.scrollX.toFloat(), -content.scrollY.toFloat())
                    for (parentView in ancestors.asReversed()) {
                        recording.translate(parentView.left.toFloat(), parentView.top.toFloat())
                        recording.concat(parentView.matrix)
                        if (parentView is ViewGroup && parentView.clipChildren) {
                            if (parentView.clipToPadding) {
                                recording.clipRect(parentView.paddingLeft, parentView.paddingTop,
                                    parentView.width - parentView.paddingRight,
                                    parentView.height - parentView.paddingBottom)
                            } else recording.clipRect(0, 0, parentView.width, parentView.height)
                        }
                        recording.translate(-parentView.scrollX.toFloat(), -parentView.scrollY.toFloat())
                    }
                    if (surfacePath == null) recording.drawRenderNode(nodes[index])
                    else SurfaceSafeScene.draw(recording, views[index], nodes[index], surfacePath)
                    recording.restore()
                }
            }

            liveBackdropNode.endRecording()

            liveBackdropNode.setPosition(0, 0, expandedWidth, expandedHeight)

            liveBackdropSignature = signature

            appNavigationState?.onLiveBackdropRecorded(selectedIndex)





            if (sharedGlass == null && !useGlasmio && outerGlassEffect == null) configureGlassEffects()

        }

        pendingBackdropSignature = Long.MIN_VALUE

        pendingBackdropStableFrames = 0

        if (!liveBackdropLogged) {

            liveBackdropLogged = true

            val sourceDescription = views.joinToString("|") { view ->

                if (view.parent !== content) directChildren = false
                val location = sceneChildLocation.also(view::getLocationInWindow)

                "${view.javaClass.name}@${location[0]},${location[1]} frame=${view.left},${view.top},${view.width}x${view.height}"

            }

            XposedBridge.log(

                "[OfflineGlass][LiveBackdrop] host=${hostLocation[0]},${hostLocation[1]} ${width}x$height " +

                    "content=${contentLocation[0]},${contentLocation[1]} ${content.width}x${content.height} " +

                    "offset=$offsetX,$offsetY pad=$padding sources=$sourceDescription",

            )

        }

        liveBackdropActive = true
        glasmio?.sceneReady(true, signature, sceneChanged || glasmioSourceDirty || forceCompositorFrame)
        sharedGlass?.let { panel ->
            val video = appNavigationState?.videoBackdrop()
            val generation = video?.bitmap?.takeUnless { it.isRecycled }?.generationId ?: 0
            val blocked = video != null && appNavigationState?.blocksBackdropSampling == true
            val videoChanged = video != lastSharedVideo || generation != lastSharedVideoGeneration ||
                blocked != lastSharedVideoBlocked || (video != null && (sceneChanged ||
                    hostLocation[0] != lastSharedVideoX || hostLocation[1] != lastSharedVideoY))
            lastSharedVideoX = hostLocation[0]
            lastSharedVideoY = hostLocation[1]
            lastSharedVideo = video
            lastSharedVideoGeneration = generation
            lastSharedVideoBlocked = blocked
            val usesRetainedNode = targetAdapter?.usesDirectOpticalBackdropMode != true
            val sourceChanged = videoChanged || usesRetainedNode != sharedSceneUsesRetainedNode
            panel.sceneReady(true, signature, sourceChanged || sceneChanged || glasmioSourceDirty || forceCompositorFrame,
                retained = !sourceChanged && !sceneChanged && !glasmioSourceDirty &&
                    hasRetainedScene && usesRetainedNode)
            sharedSceneUsesRetainedNode = usesRetainedNode
        }



        backdrop?.recycle()
        backdrop = null

        return true

        } finally {

            nodes.clear()

            views.clear()

            sceneSweepInProgress = false

        }

    }



    private val retainedRenderNodeField by lazy(LazyThreadSafetyMode.NONE) {
        runCatching {
            View::class.java.getDeclaredField("mRenderNode").apply { isAccessible = true }
        }.getOrNull()
    }

    internal fun retainedBackdropNodeForAdapter(view: View): RenderNode? =
        runCatching { retainedRenderNodeField?.get(view) as? RenderNode }
            .getOrNull()?.takeIf { it.hasDisplayList() }

    private fun viewRenderNode(view: View): RenderNode? {

        if (sharedGlass != null || targetAdapter?.allowRenderNodeRefresh != true || !view.isDirty) {










            val retained = runCatching {
                retainedRenderNodeField?.get(view) as? RenderNode
            }.getOrNull()
            if (retained?.hasDisplayList() == true || targetAdapter?.retainsExistingBackdropRenderNode == true) {
                return retained
            }

        }

        return runCatching {

            XposedHelpers.callMethod(view, "updateDisplayListIfDirty") as? RenderNode

        }.getOrNull()

    }



    private var outerRecordedWidth = 0
    private var outerRecordedHeight = 0

    private val actionGlassNode = RenderNode("OfflineGlassDetachedAction")
    private var actionGlassShader: RuntimeShader? = null
    private var actionGlassEffect: RenderEffect? = null
    private class LocalGlassEffectKey(val config: GlassConfig, val width: Float, val height: Float,
        val padding: Int, val tiltAt: Long, val mainRadius: Float, val hostHeight: Int, val blur: RenderEffect?)
    private var actionGlassKey: LocalGlassEffectKey? = null
    private val mainGlassNode = RenderNode("OfflineGlassDetachedMain")
    private val mainAmbientOutline = Path()
    private val actionAmbientOutline = Path()
    private val hiddenMainOutline = Path()
    private val hiddenMaterialFillOutline = Path()
    private var mainGlassShader: RuntimeShader? = null
    private var mainGlassEffect: RenderEffect? = null
    private var mainGlassKey: LocalGlassEffectKey? = null

    private fun drawLocalActionGlass(canvas: Canvas, bounds: RectF, mainPanel: Boolean = false) {
        if (!canvas.isHardwareAccelerated || !config.liquidGlassEnabled) {
            drawOuterGlass(canvas)
            return
        }
        val node = if (mainPanel) mainGlassNode else actionGlassNode
        val shader = (if (mainPanel) mainGlassShader else actionGlassShader)
            ?: createRuntimeShader(ROUNDED_RECT_REFRACTION_SHADER,
                if (mainPanel) "detached-main" else "detached-action")?.also {
                    if (mainPanel) mainGlassShader = it else actionGlassShader = it
                }
        if (shader == null) { drawOuterGlass(canvas); return }
        val padding = backdropPaddingPx().roundToInt()
        val w = (bounds.width().roundToInt() + padding * 2).coerceAtLeast(1)
        val h = (bounds.height().roundToInt() + padding * 2).coerceAtLeast(1)
        expandedBackdropRect.set(0f, 0f, (width + padding * 2).toFloat(), (height + padding * 2).toFloat())
        val inputs = if (mainPanel) localMainInputRecording else localActionInputRecording
        val pureLiveInput = liveBackdropActive && liveBackdropNode.hasDisplayList() &&
            appNavigationState?.videoBackdrop() == null &&
            !(targetAdapter?.usesDirectOpticalBackdropMode == true && opticalSurfaceSurfacePipelineActive &&
                backdrop?.let { !it.isRecycled } == true)
        if (pureLiveInput) {
            recordIndicatorInput(node, liveBackdropNode, inputs, w, h,
                -bounds.left, -bounds.top, 1f, 1f, 0f, 0f)
        } else {
            inputs.clear()
            val recording = node.beginRecording(w, h)
            try {
                recording.translate(-bounds.left, -bounds.top)
                drawBackdropContent(recording, expandedBackdropRect)
            } finally { node.endRecording() }
        }
        node.setPosition((bounds.left - padding).roundToInt(), (bounds.top - padding).roundToInt(),
            (bounds.left - padding).roundToInt() + w, (bounds.top - padding).roundToInt() + h)
        val mainRadius = if (mainPanel) outerCornerRadiusPx() else 0f
        val oldKey = if (mainPanel) mainGlassKey else actionGlassKey
        val boundsWidth = bounds.width()
        val boundsHeight = bounds.height()
        var effect = if (mainPanel) mainGlassEffect else actionGlassEffect
        val blur = sharedOpticalBlurEffect
        val materialChanged = oldKey == null || oldKey.config != config || oldKey.hostHeight != height
        if (effect == null || materialChanged || oldKey == null || oldKey.width != boundsWidth ||
            oldKey.height != boundsHeight || oldKey.padding != padding || oldKey.tiltAt != lastTiltOpticsAt ||
            oldKey.mainRadius != mainRadius || oldKey.blur !== blur) {
            val key = LocalGlassEffectKey(config, boundsWidth, boundsHeight, padding, lastTiltOpticsAt, mainRadius, height, blur)
            if (compoundCollapseProgress == 0f || materialChanged || effect == null) {
                setOuterLensMaterialUniforms(shader)
                shader.setFloatUniform("detachedGeometry", 0f, 0f, 0f)
            }
            shader.setFloatUniform("size", boundsWidth, boundsHeight)
            if (oldKey?.padding != padding || effect == null)
                shader.setFloatUniform("offset", -padding.toFloat(), -padding.toFloat())
            val radius = if (mainPanel) mainRadius else min(boundsWidth, boundsHeight) / 2f
            shader.setFloatUniform("cornerRadii", radius, radius, radius, radius)
            shader.setFloatUniform("safeSampleBounds", padding + 0.5f, padding + 0.5f,
                padding + boundsWidth - 0.5f, padding + boundsHeight - 0.5f)
            if (compoundCollapseProgress == 0f || materialChanged || oldKey?.tiltAt != lastTiltOpticsAt || effect == null) {
                val strength = targetAdapter?.tiltRefractionStrength ?: com.stay.liquidglass.rendering.PostureGlass.STRENGTH
                shader.setFloatUniform("tiltBias",
                    if (tiltRefractionEnabled && lastTiltOpticsX.isFinite()) -lastTiltOpticsX * strength else 0f,
                    if (tiltRefractionEnabled && lastTiltOpticsY.isFinite()) -lastTiltOpticsY * strength else 0f)
                com.stay.liquidglass.rendering.PostureGlass.sync(shader, this, tiltRefractionEnabled)
            }
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            effect = blur?.let {
                RenderEffect.createChainEffect(lens, it)
            } ?: lens
            if (mainPanel) { mainGlassEffect = effect; mainGlassKey = key }
            else { actionGlassEffect = effect; actionGlassKey = key }
            node.setRenderEffect(effect)
        }
        canvas.drawRenderNode(node)
    }

internal fun drawOuterGlass(canvas: Canvas) {

        if (!canvas.isHardwareAccelerated || outerGlassEffect == null) {

            backdrop?.takeUnless(Bitmap::isRecycled)?.let {

                canvas.drawBitmap(it, null, outerRect, glassPaint)

            }

            return

        }

        val rendered = runCatching {

            val padding = backdropPaddingPx().roundToInt()

            val expandedWidth = width + padding * 2

            val expandedHeight = height + padding * 2

            expandedBackdropRect.set(0f, 0f, expandedWidth.toFloat(), expandedHeight.toFloat())

            outerRenderNode.setPosition(-padding, -padding, width + padding, height + padding)





            val reusable = liveBackdropActive ||
                appNavigationState?.reuseOuterBackdropForSurface(opticalSurfaceSurfacePipelineActive) == true
            val stateNeedsRecord = appNavigationState?.outerBackdropNeedsRecord(
                backdrop, expandedWidth, expandedHeight, outerRenderNode.hasDisplayList(),
            )
            val needsRecord = appNavigationState?.forceLiveBackdropFrame(selectedIndex) == true ||
                (reuseOpticalBlur && config.liquidGlassEnabled && !sharedOpticalBlurPrepared) ||
                outerRecordedWidth != expandedWidth || outerRecordedHeight != expandedHeight ||
                (stateNeedsRecord ?: (!reusable || !outerRenderNode.hasDisplayList()))

            if (needsRecord) {


                val recordingCanvas = outerRenderNode.beginRecording(expandedWidth, expandedHeight)

                drawSharedOpticalBackdrop(recordingCanvas, expandedBackdropRect)

                outerRenderNode.endRecording()

                outerRecordedWidth = expandedWidth
                outerRecordedHeight = expandedHeight

                if (reusable) appNavigationState?.onOuterBackdropRecorded(backdrop, expandedWidth, expandedHeight)

            }

            val hybridBackdrop = usesOpticalSurfaceHybridBackdrop()

            outerRenderNode.setRenderEffect(

                if (hybridBackdrop) opticalSurfaceOuterGlassEffect else outerGlassEffect,

            )

            outerRenderNode.alpha = if (hybridBackdrop) 0.34f else 1f

            canvas.drawRenderNode(outerRenderNode)

            val appVideoEpoch = appNavigationState?.videoBackdrop()?.epoch ?: -1
            if (appVideoEpoch >= 0 && appVideoEpoch != lastAppVideoBackdropEpoch) {
                lastAppVideoBackdropEpoch = appVideoEpoch
                if (appVideoEpoch % 15 == 0) {
                    appNavigationState?.logDiagnostic("optical draw epoch=$appVideoEpoch liquid=${config.liquidGlassEnabled} lens=${outerLensShader != null} effect=${outerGlassEffect != null}")
                }
            }

        }.isSuccess

        if (!rendered) {

            backdrop?.takeUnless(Bitmap::isRecycled)?.let {

                canvas.drawBitmap(it, null, outerRect, glassPaint)

            }

        }

    }




    private fun drawSelectionWithFade(canvas: Canvas, dark: Boolean) {

        val navigation = appNavigationState
        val selectionAlpha = navigation?.selectionVisibilityAlpha() ?: 1f
        if (selectionAlpha <= 0f) {
            renderedSelectionOutline.rewind()
            indicatorArtworkSubmitted = false
            return
        }
        val fade = (navigation?.hostChromeAlpha(this, selectedIndex) ?: 1f) * selectionAlpha

        if (fade >= 1f) {

            drawSelection(canvas, dark)

            return

        }

        val saved = canvas.saveLayerAlpha(

            0f,

            0f,

            width.toFloat(),

            height.toFloat(),

            (fade * 255).roundToInt().coerceIn(0, 255),

        )

        drawSelection(canvas, dark)

        if (saved >= 0) canvas.restoreToCount(saved)

    }



    private val indicatorMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        blendMode = BlendMode.DST_OUT
    }
    private val indicatorOutsidePath = Path()
    private val indicatorMaskBounds = RectF()
    private val indicatorInteractionLight = com.stay.liquidglass.rendering.IndicatorInteractionLight(
        reuseOutline = targetAdapter?.key == "xhs" || targetAdapter?.key == "taobao",
    )
    private fun supportsInsetTapOutline(): Boolean =
        followsBottomBarMaterial && targetAdapter?.supportsInsetTapOutline != false &&
            indicatorInteractionPolicy.expandsOnInteraction &&
            indicatorInteractionPolicy.rendersSelectionLens && config.liquidGlassEnabled &&
            !config.solidBarEnabled

    private fun usesInsetRestingIndicator(): Boolean =
        supportsInsetTapOutline()

    private fun indicatorSmoothing(): Float = if (usesInsetRestingIndicator()) {
        config.cornerSmoothing
    }
        else if (targetAdapter?.concentricIndicatorExpansion == true) -1f else com.stay.liquidglass.rendering.BottomBarIndicatorStyle.indicatorCurve(
        visualSlotCount(), pressProgress, targetAdapter?.indicatorCornerSmoothing ?:
        if (targetAdapter?.continuousIndicatorMask == true)
            -kotlin.math.abs(config.cornerSmoothing) else config.cornerSmoothing)

    private fun isIndicatorGestureExpanded(): Boolean =
        indicatorInteractionPolicy.expandsOnInteraction && (touching || pressProgress > 0.001f)

    private fun usesSharpExpandedIndicator(): Boolean =
        followsBottomBarMaterial && config.liquidGlassEnabled && isIndicatorGestureExpanded()

    private var indicatorLensContourWidth = Float.NaN
    private var indicatorLensContourHeight = Float.NaN
    private var indicatorLensContourRadius = Float.NaN
    private var indicatorLensContourSmoothing = Float.NaN
    private val indicatorLensContour = FloatArray(128)
    private var indicatorLensContourOrientation = 1f
    private val indicatorEffectInputs = com.stay.liquidglass.rendering.ExactRenderInputs(13)
    private var retainedIndicatorLensEffect: RenderEffect? = null
    private var retainedIndicatorBlur: RenderEffect? = null
    private var retainedIndicatorBlurLens: RenderEffect? = null
    private var retainedIndicatorBlurChain: RenderEffect? = null
    private val indicatorInputRecording = com.stay.liquidglass.rendering.ExactRenderInputs(8)
    private var collapseIndicatorEffectTracked = false
    private var collapseIndicatorEffect: RenderEffect? = null
    private val specularInputRecording = com.stay.liquidglass.rendering.ExactRenderInputs(8)
    private val localMainInputRecording = com.stay.liquidglass.rendering.ExactRenderInputs(8)
    private val localActionInputRecording = com.stay.liquidglass.rendering.ExactRenderInputs(8)
    private val collapseBlurInputRecording = com.stay.liquidglass.rendering.ExactRenderInputs(8)
    private val collapseHiddenInputRecording = com.stay.liquidglass.rendering.ExactRenderInputs(8)
    private val settledCollapseSceneInputs = com.stay.liquidglass.rendering.ExactRenderInputs(9)
    private var settledCollapseTabsEffect: RenderEffect? = null
    private var settledCollapseBlurEffect: RenderEffect? = null
    private var collapseHiddenEffect: RenderEffect? = null
    private var collapseTabsCompositing: Boolean? = null
    private var collapseBlurEffect: RenderEffect? = null

    private fun clearIndicatorEffectCache() {
        indicatorEffectInputs.clear()
        submittedRestingOutline = null
        retainedIndicatorLensEffect = null
        retainedIndicatorBlur = null
        retainedIndicatorBlurLens = null
        retainedIndicatorBlurChain = null
        collapseIndicatorEffectTracked = false
        collapseIndicatorEffect = null
    }

    private fun recordIndicatorInput(node: RenderNode, source: RenderNode,
        inputs: com.stay.liquidglass.rendering.ExactRenderInputs,
        w: Int, h: Int, centerX: Float, centerY: Float,
        scaleX: Float, scaleY: Float, sourceX: Float, sourceY: Float,
        foldIdentityTranslationKey: Boolean = false) {
        inputs.set(0, w.toFloat()); inputs.set(1, h.toFloat())
        inputs.set(4, scaleX); inputs.set(5, scaleY)
        if (foldIdentityTranslationKey && scaleX == 1f && scaleY == 1f) {
            com.stay.liquidglass.rendering.FeedCollapseScene.stageTranslationKey(
                inputs, centerX, centerY, sourceX, sourceY,
            )
        } else {
            inputs.set(2, centerX); inputs.set(3, centerY)
            inputs.set(6, sourceX); inputs.set(7, sourceY)
        }
        if (node.hasDisplayList() && inputs.matches(source)) return
        inputs.clear()
        val recording = node.beginRecording(w, h)
        try {
            recording.translate(centerX, centerY)
            recording.scale(1f / scaleX, 1f / scaleY)
            recording.translate(-sourceX, -sourceY)
            recording.drawRenderNode(source)
        } finally {
            node.endRecording()
        }
        inputs.commit(source)
    }

    private fun submitIndicatorEffect(effect: RenderEffect?) {
        val collapsing = compoundCollapseProgress > 0f
        if (!collapsing || !collapseIndicatorEffectTracked || collapseIndicatorEffect !== effect)
            indicatorRenderNode.setRenderEffect(effect)
        collapseIndicatorEffectTracked = collapsing
        collapseIndicatorEffect = if (collapsing) effect else null
    }

    private fun syncIndicatorLensContour(shader: RuntimeShader, w: Float, h: Float, radius: Float) {
        com.stay.liquidglass.rendering.PostureGlass.sync(shader, this, tiltRefractionEnabled)
        val matchesSelection = w == selectionRect.width() && h == selectionRect.height()
        val settledCircle = compoundCircleProgress >= 1f && matchesSelection
        val smoothing = if (settledCircle) 0f else indicatorSmoothing()
        val rest = if (usesInsetRestingIndicator() && matchesSelection && !settledCircle) {
            prepareSelectionOutline(radius)
            restingOutline
        } else null
        val local = rest != null && indicatorVerticalSpring != null && insetActiveOutset > 0.001f &&
            localExpandedBase === rest && localExpandedOutset == insetActiveOutset
        val contourWidth = if (local) insetBaseWidth + 2f * insetActiveOutset else w
        val contourHeight = if (local) insetBaseHeight + 2f * insetActiveOutset else h
        if (indicatorLensContourWidth != contourWidth || indicatorLensContourHeight != contourHeight ||
            indicatorLensContourRadius != radius || indicatorLensContourSmoothing != smoothing ||
            measuredRestingOutline !== rest) {
            val path = Path().apply {
                if (local) {
                    set(localExpandedInset)
                    offset(insetActiveOutset, insetActiveOutset)
                } else if (settledCircle) {
                    addOval(0f, 0f, w, h, Path.Direction.CW)
                } else if (rest != null) {
                    set(selectionPath)
                    offset(-selectionRect.left, -selectionRect.top)
                } else setBottomBarSquircle(RectF(0f, 0f, w, h), radius, smoothing)
            }
            measuredRestingOutline = rest
            val measure = android.graphics.PathMeasure(path, true)
            val point = FloatArray(2)
            for (i in 0 until 64) {
                measure.getPosTan(measure.length * i / 64f, point, null)
                indicatorLensContour[i * 2] = point[0]
                indicatorLensContour[i * 2 + 1] = point[1]
            }
            var area = 0f
            for (i in 0 until 64) {
                val j = (i + 1) % 64
                area += indicatorLensContour[i * 2] * indicatorLensContour[j * 2 + 1] -
                    indicatorLensContour[j * 2] * indicatorLensContour[i * 2 + 1]
            }
            indicatorLensContourOrientation = if (area >= 0f) 1f else -1f
            boundedContourBounds?.update(indicatorLensContour)
            boundedContourRevision++
            indicatorLensContourWidth = contourWidth
            indicatorLensContourHeight = contourHeight
            indicatorLensContourRadius = radius
            indicatorLensContourSmoothing = smoothing
        }
        val uniforms = exactBloomWork?.getOrPut(shader) {
            com.stay.liquidglass.rendering.ExactOpticalUniformCache(shader)
        }
        if (uniforms != null) {
            uniforms.floats("continuousShape", 1f)
            uniforms.floats("shapeOrientation", indicatorLensContourOrientation)
            uniforms.array("shapePoints", indicatorLensContour)
        } else {
            shader.setFloatUniform("continuousShape", 1f)
            shader.setFloatUniform("shapeOrientation", indicatorLensContourOrientation)
            shader.setFloatUniform("shapePoints", indicatorLensContour)
        }
        val submitted = boundedContourShaders?.get(shader)
        if (boundedContourShaders != null && boundedContourBounds != null &&
            submitted != null && submitted != boundedContourRevision) {
            shader.setFloatUniform("contourSearchEnabled", 0f)
            shader.setFloatUniform("contourGroupBounds", boundedContourBounds.boxes)
            shader.setFloatUniform("contourSearchEnabled", if (boundedContourBounds.isEnabled) 1f else 0f)
        }
    }

    private fun drawSelection(canvas: Canvas, dark: Boolean) =
        traceOpticalWork("LiquidTab.SelectionCPU") { drawSelectionContent(canvas, dark) }

    private fun drawSelectionContent(canvas: Canvas, dark: Boolean) {
        renderedSelectionOutline.rewind()
        indicatorArtworkSubmitted = false

        val reuseSelectionOutline = targetAdapter?.key == "xhs" ||
            (targetAdapter?.foregroundUsesRenderedSelectionOutline == true && usesInsetRestingIndicator())
        var selectionOutlineReady = false
        updateRestingTint()



        if (!sliderEnabled) return

        if (slotCount <= 0 || width <= 0) return

        val horizontalPadding = 4f * density * (targetAdapter?.indicatorInsetScale ?: 1f)

        val naturalSlotWidth = if (targetAdapter?.foregroundUsesRenderedSelectionOutline == true &&
            horizontalPadding == 4f * density) tabWidthPx() else
            (((adapterBarLayout()?.mainWidth ?: width.toFloat()) - 2f * horizontalPadding).coerceAtLeast(1f) /
                visualSlotCount().coerceAtLeast(1))

        val position = if (adapterBarLayout() != null) indicatorPosition.coerceIn(0f, (visualSlotCount() - 1).toFloat()) else indicatorPosition
        val naturalCenter = horizontalPadding + (position + 0.5f) * naturalSlotWidth
        val feedLayout = if (usesFeedCollapseGeometry) adapterBarLayout() else null
        val indicatorGeometry = traceOpticalWork("LiquidTab.Selection.GeometryLookup") {
            if (feedLayout != null) {
                val slots = visualSlotCount().coerceAtLeast(1).toFloat()
                val edge = com.stay.liquidglass.hook.navigation.EdgeNavigationCollapse
                return@traceOpticalWork edge.selectedCenter(feedLayout, (position + .5f) / slots, horizontalPadding) to
                    edge.selectedWidth(feedLayout, slots, horizontalPadding)
            }
            val adaptive = activeTopBarTabs()?.indicator(naturalCenter, naturalSlotWidth, width, horizontalPadding)
            appNavigationState?.indicatorHorizontalGeometry(adaptive?.first ?: naturalCenter,
                adaptive?.second ?: naturalSlotWidth) ?: adaptive
        }
        val slotWidth = indicatorGeometry?.second ?: naturalSlotWidth
        val centerX = indicatorGeometry?.first ?: naturalCenter

        val navCenterY: Float

        val navHeight: Float

        val adapterNavigationGeometry = traceOpticalWork("LiquidTab.Selection.GeometryLookup") {
            appNavigationState?.navigationBarGeometry()
        }
        if (adapterNavigationGeometry != null && (compoundCollapseProgress == 0f || animatedPanelCornerExtent != null)) {
            navCenterY = adapterNavigationGeometry.centerY()
            navHeight = adapterNavigationGeometry.height()
        } else if (compoundCollapseProgress > 0f) {
            navCenterY = compoundMainRect.centerY()
            navHeight = compoundMainRect.height()

        } else {

            navCenterY = height / 2f

            navHeight = adapterBarLayout()?.mainHeight ?: height.toFloat()

        }

        val expandedFraction = 1f - compoundCollapseProgress
        val dragVerticalOffset = if (config.liquidGlassEnabled && !config.solidBarEnabled)
            indicatorVerticalOffset * expandedFraction else 0f
        val verticalExtension = dragVerticalOffset * 0.5f
        val centerY = navCenterY + dragVerticalOffset + verticalExtension * 0.5f
        if (indicatorVerticalSpring != null && false &&
            android.os.Trace.isEnabled()) {
            android.os.Trace.setCounter("LiquidTab.Selection.VerticalOffsetMilliPx",
                (dragVerticalOffset * 1000f).toLong())
        }

        var baseHalfWidth = slotWidth.coerceAtLeast(1f) / 2f

        var baseHalfHeight = (navHeight - 2f * horizontalPadding).coerceAtLeast(1f) / 2f
        insetBaseWidth = baseHalfWidth * 2f
        insetBaseHeight = baseHalfHeight * 2f

        val expands = indicatorInteractionPolicy.expandsOnInteraction
        val velocity = if (expands) indicatorVelocity / 10f else 0f

        var scaleX = if (expands) indicatorScaleX / (1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f)) else 1f

        var scaleY = if (expands) indicatorScaleY * (1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f)) else 1f
        insetActiveOutset = if (expands && usesInsetRestingIndicator())
            com.stay.liquidglass.rendering.BottomBarDynamics.indicatorOutset(insetBaseHeight, indicatorScaleY) *
                expandedFraction else 0f
        if (expands && (usesInsetRestingIndicator() || targetAdapter?.concentricIndicatorExpansion == true)) {
            val outset = if (usesInsetRestingIndicator()) insetActiveOutset else
                baseHalfHeight * (indicatorScaleY - 1f) * (targetAdapter?.concentricIndicatorExpansionGain ?: 1f) *
                    expandedFraction
            baseHalfWidth += outset
            baseHalfHeight += outset
            scaleX = com.stay.liquidglass.rendering.BottomBarDynamics.stretchX(indicatorVelocity)
            scaleY = com.stay.liquidglass.rendering.BottomBarDynamics.stretchY(indicatorVelocity)
        } else if (expands && followsBottomBarMaterial && targetAdapter?.supportsInsetTapOutline == false) {
            val outset = (baseHalfHeight * (indicatorScaleY - 1f)).coerceAtLeast(0f)
            scaleX = (1f + outset / baseHalfWidth) *
                com.stay.liquidglass.rendering.BottomBarDynamics.stretchX(indicatorVelocity)
            scaleY = (1f + outset / baseHalfHeight) *
                com.stay.liquidglass.rendering.BottomBarDynamics.stretchY(indicatorVelocity)
        }

        if (compoundCollapseProgress > 0f) {
            scaleX = 1f + (scaleX - 1f) * expandedFraction
            scaleY = 1f + (scaleY - 1f) * expandedFraction
        }
        scaleY += abs(verticalExtension) / (2f * baseHalfHeight)

        val visualLeft = centerX - baseHalfWidth * scaleX

        val visualTop = centerY - baseHalfHeight * scaleY

        val visualRight = centerX + baseHalfWidth * scaleX

        val visualBottom = centerY + baseHalfHeight * scaleY









        selectionRect.set(

            centerX - baseHalfWidth,

            centerY - baseHalfHeight,

            centerX + baseHalfWidth,

            centerY + baseHalfHeight,

        )

        val radius = if (usesInsetRestingIndicator()) {
            val panelWidth = adapterBarLayout()?.mainWidth ?: width.toFloat()
            val panelRadius = outerCornerRadiusPx().coerceAtMost(min(panelWidth, navHeight) / 2f)
            (panelRadius - horizontalPadding).coerceIn(0f, min(selectionRect.width(), selectionRect.height()) / 2f)
        } else selectionRect.height() * (config.cornerRadiusPercent / 100f)

        if (glasmioColdRequest.value == null && !touching && abs(indicatorPosition - dragTarget) <= 0.001f &&
            !pressSpring.isRunning && !scaleXSpring.isRunning && !scaleYSpring.isRunning)
            coldTapMotionGate?.onSettledFrameDrawn()

        if (usesDetachedDirectSelectionFill()) {
            opticalSurfaceNativeIndicatorView?.visibility = View.INVISIBLE
            prepareSelectionOutline(radius)
            renderedSelectionTransform.setScale(scaleX, scaleY, centerX, centerY)
            selectionPath.transform(renderedSelectionTransform, renderedSelectionOutline)
            val accent = if (config.customAccentEnabled) config.customAccentColor else Color.WHITE
            val tintScale = (targetAdapter?.restingIndicatorTintScale(config) ?: 1f).coerceIn(0f, 1f)
            fillPaint.color = indicatorFill(dark, accent, 0.10f * tintScale)
            drawRestingIndicatorFill(canvas, renderedSelectionOutline, dark)
            selectionRect.set(visualLeft, visualTop, visualRight, visualBottom)
            return
        }

        syncOpticalSurfaceNativeIndicator(

            centerX,

            centerY,

            baseHalfWidth,

            baseHalfHeight,

            scaleX,

            scaleY,

            radius,

        )

        val transformedLayer = canvas.save()

        val clipSampledNavigation = appNavigationState?.clipsSampledNavigationToIndicator() == true &&
            usesInsetRestingIndicator()
        if (clipSampledNavigation) {
            prepareSelectionOutline(radius)
            renderedSelectionTransform.setScale(scaleX, scaleY, centerX, centerY)
            selectionPath.transform(renderedSelectionTransform, renderedSelectionOutline)
        }

        canvas.scale(scaleX, scaleY, centerX, centerY)
        val fillOnly = appNavigationState?.drawsSelectionFillOnly() == true
        val opticalFraction = if (fillOnly) 0f else
            (appNavigationState?.selectionOpticalFraction() ?: 1f).coerceIn(0f, 1f)
        if (opticalFraction < 1f) {
            val accent = if (config.customAccentEnabled) config.customAccentColor else Color.WHITE
            val tintScale = (targetAdapter?.restingIndicatorTintScale(config) ?: 1f).coerceIn(0f, 1f)
            fillPaint.color = indicatorFill(dark, accent, 0.10f * tintScale * (1f - opticalFraction))
            prepareSelectionOutline(radius)
            drawRestingIndicatorFill(canvas, selectionPath, dark)
            if (opticalFraction <= 0f) {
                canvas.restoreToCount(transformedLayer)
                return
            }
        }
        val opticalLayer = if (opticalFraction < 1f)
            canvas.saveLayerAlpha(
                selectionRect.left - 32f * density, selectionRect.top - 32f * density,
                selectionRect.right + 32f * density, selectionRect.bottom + 32f * density,
                (opticalFraction * 255f).roundToInt(),
            ) else -1
        val drawInteractionLighting = config.indicatorInteractionLightEnabled ||
            !isIndicatorGestureExpanded()
        if (config.indicatorInteractionLightEnabled) traceOpticalWork("LiquidTab.Selection.OuterLight") {
            val outline = if (usesInsetRestingIndicator() && pressProgress > 0.001f) {
                prepareSelectionOutline(radius)
                selectionPath
            } else null
            indicatorInteractionLight.outer(canvas, selectionRect, radius, density, dark, pressProgress, outline)
        }
        val continuousMask = indicatorInteractionPolicy.rendersSelectionLens &&
            targetAdapter?.continuousIndicatorMask == true
        val indicatorLayer = if (continuousMask) traceOpticalWork("LiquidTab.Selection.MaskLayer") {
            indicatorMaskBounds.set(selectionRect)
            indicatorMaskBounds.inset(-2f, -2f)
            canvas.clipRect(indicatorMaskBounds)
            canvas.saveLayer(indicatorMaskBounds, null)
        } else -1




        val runtime = indicatorLensShader
        val hybridScene = usesOpticalSurfaceHybridBackdrop()
        val pageBackdropAvailable = hasUsableBackdrop()
        val artworkOnlyLens = !pageBackdropAvailable && config.liquidGlassEnabled &&
            appNavigationState?.usesArtworkOnlyIndicatorLens == true
        val continuousReturn = continuousIndicatorReturnEnabled()
        val showHiddenTabs = appNavigationState?.drawHiddenTabsInIndicatorScene(hybridScene) ?: !hybridScene
        val continuousGlassSource = continuousReturn && showHiddenTabs && !hybridScene &&
            !opticalSurfaceSurfacePipelineActive

        if (indicatorInteractionPolicy.rendersSelectionLens &&
            !config.solidBarEnabled && (pageBackdropAvailable || artworkOnlyLens) && canvas.isHardwareAccelerated &&

            (!usesOpticalSurfaceHybridBackdrop() || targetAdapter?.usesDirectOpticalBackdropMode == true ||
                targetAdapter?.samplesPanelHighlightInIndicator == true)

        ) {

            runCatching {

                val scenePadding = backdropPaddingPx()

                val scenePaddingInt = scenePadding.roundToInt()

                val sceneWidth = (adapterBarLayout()?.mainRight?.roundToInt() ?: width) + scenePaddingInt * 2

                val sceneHeight = height + scenePaddingInt * 2

                expandedBackdropRect.set(0f, 0f, sceneWidth.toFloat(), sceneHeight.toFloat())





                indicatorCombinedNode.setPosition(0, 0, sceneWidth, sceneHeight)

                val reusableScene = appNavigationState?.reuseCombinedIndicatorScene(
                    opticalSurfaceSurfacePipelineActive,
                ) == true
                val stateNeedsRecord = appNavigationState?.combinedIndicatorSceneNeedsRecord(
                    backdrop, navigationSnapshot, navigationSnapshotSignature, sceneWidth, sceneHeight,
                    dark, indicatorCombinedNode.hasDisplayList(),
                )
                val suppressSampleTint = touching || (pressProgress > 0.001f && !returningRestingTint)
                val gestureExpandedForScene = isIndicatorGestureExpanded()
                val continuousSample = continuousGlassSource ||
                    (usesInsetRestingIndicator() && targetAdapter?.insetTapArtworkForegroundOnly == true)
                val sharpExpandedIndicator = usesSharpExpandedIndicator()
                val sharpUnderlay = sharpExpandedIndicator ||
                    (followsBottomBarMaterial && (gestureExpandedForScene || continuousReturn) && !continuousSample)
                val trialPanelMix = if (continuousReturn)
                    com.stay.liquidglass.rendering.IndicatorReturnPolicy.mix(
                        restingTintProgress, touching, returningRestingTint,
                        outerRenderNode.hasDisplayList())
                    else 0f
                val retainReturn = !continuousSample && reusableScene && continuousReturn && showHiddenTabs &&
                    returningRestingTint && !touching && restingTintProgress < 1f &&
                    tabsBackdropEffect != null && appNavigationState?.retainsIndicatorReturnLayers == true
                val returnLayers = if (retainReturn) {
                    indicatorReturnLayers ?: IndicatorReturnLayers().also { indicatorReturnLayers = it }
                } else null
                val includeNavigationInIndicator = showHiddenTabs &&
                    (appNavigationState?.includeNavigationInIndicatorScene(
                        opticalSurfaceSurfacePipelineActive,
                    ) ?: !opticalSurfaceSurfacePipelineActive)
                val cacheSettledCollapse = targetAdapter?.reuseSettledCollapseScene == true &&
                    compoundCollapseProgress == 1f && liveBackdropActive && liveBackdropNode.hasDisplayList() &&
                    !opticalSurfaceSurfacePipelineActive && appNavigationState?.videoBackdrop() == null &&
                    !artworkOnlyLens && !touching && pressProgress <= 0.001f && !gestureExpandedForScene &&
                    !clipSampledNavigation && !retainReturn && tabsBackdropEffect != null
                val settledSceneMatches = if (cacheSettledCollapse) {
                    settledCollapseSceneInputs.set(0, sceneWidth.toFloat())
                    settledCollapseSceneInputs.set(1, sceneHeight.toFloat())
                    settledCollapseSceneInputs.set(2, compoundMainRect.width())
                    settledCollapseSceneInputs.set(3, compoundMainRect.height())
                    settledCollapseSceneInputs.set(4, if (dark) 1f else 0f)
                    settledCollapseSceneInputs.set(5, selectedIndex.toFloat())
                    settledCollapseSceneInputs.set(6, resources.displayMetrics.scaledDensity)
                    settledCollapseSceneInputs.set(7, if (sharpUnderlay) 1f else 0f)
                    settledCollapseSceneInputs.set(8, navigationOpticalMix())
                    settledCollapseSceneInputs.matches(config) && indicatorCombinedNode.hasDisplayList() &&
                        settledCollapseTabsEffect === tabsBackdropEffect &&
                        settledCollapseBlurEffect === sharedOpticalBlurEffect
                } else {
                    settledCollapseSceneInputs.clear()
                    settledCollapseTabsEffect = null
                    settledCollapseBlurEffect = null
                    false
                }
                val combinedNeedsRecord = if (clipSampledNavigation ||
                    combinedIndicatorContinuousSample != continuousSample ||
                    combinedIndicatorNavigationClipped != clipSampledNavigation ||
                    (!reusableScene && !settledSceneMatches) || combinedRetainedReturn != retainReturn ||
                    (followsBottomBarMaterial &&
                        combinedIndicatorGestureExpanded != gestureExpandedForScene) ||
                    (!retainReturn && continuousReturn && combinedIndicatorPanelMix != trialPanelMix) ||
                    combinedIndicatorTintSuppressed != suppressSampleTint ||
                    (!retainReturn && combinedIndicatorRestingTint != restingTintProgress) ||
                    combinedIndicatorNavigationIncluded != includeNavigationInIndicator ||
                    (targetAdapter?.insetTapArtworkForegroundOnly == true &&
                        combinedIndicatorNavigationMix != navigationOpticalMix())) true
                    else if (settledSceneMatches) false else stateNeedsRecord ?: !indicatorCombinedNode.hasDisplayList()

                if (combinedNeedsRecord) {
                    if (false && targetAdapter?.key == "xhs" && android.os.Trace.isEnabled()) {
                        val reason = if (!reusableScene) "ReuseDisabled" else "Invalidation"
                        traceOpticalWork("LiquidTab.Selection.RecordReason." + reason) {}
                    }
                    traceOpticalWork("LiquidTab.Selection.BackgroundRecord") {

                    val combinedCanvas = indicatorCombinedNode.beginRecording(sceneWidth, sceneHeight)

                    val panelBackdropMix = if (continuousSample) {
                        0f
                    } else if (continuousReturn) {
                        trialPanelMix
                    } else if (!touching && returningRestingTint &&
                        appNavigationState?.indicatorUsesPanelBackdrop() == true &&
                        outerRenderNode.hasDisplayList()) {
                        restingTintProgress * (1f - pressProgress.coerceIn(0f, 1f))
                    } else 0f
                    if (!artworkOnlyLens && (continuousReturn || panelBackdropMix < 1f)) {
                        val layer = if (continuousReturn ||
                            (compoundCollapseProgress > 0f && panelBackdropMix == 0f)) -1 else combinedCanvas.saveLayerAlpha(0f, 0f,
                            sceneWidth.toFloat(), sceneHeight.toFloat(),
                            ((1f - panelBackdropMix) * 255f).toInt())
                        drawSharedOpticalBackdrop(combinedCanvas, expandedBackdropRect,
                            forceBlur = config.blurRadius > 0f,
                            skipBlur = sharpUnderlay)
                        if (layer >= 0) combinedCanvas.restoreToCount(layer)
                    }
                    if (tabsBackdropNode.alpha != 1f) tabsBackdropNode.alpha = 1f
                    if (collapseTabsCompositing != retainReturn) {
                        tabsBackdropNode.setUseCompositingLayer(retainReturn, null)
                        collapseTabsCompositing = retainReturn
                    }
                    if (returnLayers != null) {
                        val panel = returnLayers.panel
                        if (!panel.hasDisplayList() || panel.width != sceneWidth ||
                            panel.height != sceneHeight || returnLayers.panelPadding != scenePaddingInt) {
                            returnLayers.panelPadding = scenePaddingInt
                            panel.setPosition(0, 0, sceneWidth, sceneHeight)
                            val panelCanvas = panel.beginRecording(sceneWidth, sceneHeight)
                            panelCanvas.translate(scenePaddingInt.toFloat(), scenePaddingInt.toFloat())
                            panelCanvas.drawRenderNode(outerRenderNode)
                            panel.endRecording()
                        }
                        combinedCanvas.drawRenderNode(panel)
                    } else if (panelBackdropMix > 0f) {
                        val layer = combinedCanvas.saveLayerAlpha(0f, 0f,
                            sceneWidth.toFloat(), sceneHeight.toFloat(),
                            (panelBackdropMix * 255f).toInt())
                        combinedCanvas.save()
                        combinedCanvas.translate(scenePaddingInt.toFloat(), scenePaddingInt.toFloat())
                        combinedCanvas.drawRenderNode(outerRenderNode)
                        combinedCanvas.restore()
                        combinedCanvas.restoreToCount(layer)
                    }




        if (showHiddenTabs || targetAdapter?.samplesPanelHighlightInIndicator == true) {

            drawHiddenTabsBackdrop(

                combinedCanvas,

                dark,

                scenePadding,

                sceneWidth,

                sceneHeight,

                includeNavigation = includeNavigationInIndicator,
                includeBackdrop = !artworkOnlyLens && showHiddenTabs &&
                    (continuousGlassSource || (!continuousSample && (retainReturn || panelBackdropMix < 1f))),
                backdropAlpha = 1f - panelBackdropMix,
                returnLayers = returnLayers,
                preserveRestingTint = continuousReturn || appNavigationState?.persistentRestingIndicatorFill == true,
                navigationInputClip = if (clipSampledNavigation) renderedSelectionOutline else null,
                continuousSample = continuousSample,
                boundedMaterialFill = continuousGlassSource,
                boundHiddenBlur = continuousGlassSource && sharpExpandedIndicator && config.blurRadius > 0f,

            )

        }

                    indicatorCombinedNode.endRecording()
                    }
                    if (cacheSettledCollapse) {
                        settledCollapseSceneInputs.commit(config)
                        settledCollapseTabsEffect = tabsBackdropEffect
                        settledCollapseBlurEffect = sharedOpticalBlurEffect
                    }
                    combinedIndicatorTintSuppressed = suppressSampleTint
                    combinedIndicatorRestingTint = restingTintProgress
                    combinedIndicatorNavigationIncluded = includeNavigationInIndicator
                    combinedIndicatorNavigationClipped = clipSampledNavigation
                    combinedIndicatorContinuousSample = continuousSample
                    combinedIndicatorNavigationMix = navigationOpticalMix()
                    combinedIndicatorGestureExpanded = gestureExpandedForScene
                    combinedIndicatorPanelMix = trialPanelMix
                    combinedRetainedReturn = retainReturn

                    if (reusableScene) {
                        appNavigationState?.onCombinedIndicatorSceneRecorded(
                            backdrop, navigationSnapshot, navigationSnapshotSignature, sceneWidth, sceneHeight, dark,
                        )
                    }

                }
                if (returnLayers != null) {
                    returnLayers.updateHiddenEffect(tabsBackdropNode, tabsBackdropEffect)
                    val mixChanged = returnLayers.applyMix(tabsBackdropNode, trialPanelMix,
                        com.stay.liquidglass.rendering.IndicatorReturnPolicy.mix(
                            restingTintProgress, touching, returningRestingTint, true))
                }



                val separateSpecular = (followsBottomBarMaterial || targetAdapter?.samplesPanelHighlightInIndicator == true) &&
                    config.liquidGlassEnabled && config.outlineEnabled && pressProgress > .001f &&
                    recordSampledIndicatorFinish(scenePadding, sceneWidth, sceneHeight, dark)





                val nodeLeft = floor(selectionRect.left - scenePadding).toInt()

                val nodeTop = floor(selectionRect.top - scenePadding).toInt()

                val nodeRight = ceil(selectionRect.right + scenePadding).toInt()

                val nodeBottom = ceil(selectionRect.bottom + scenePadding).toInt()

                val nodeWidth = (nodeRight - nodeLeft).coerceAtLeast(1)

                val nodeHeight = (nodeBottom - nodeTop).coerceAtLeast(1)

                val localPaddingX = selectionRect.left - nodeLeft

                val localPaddingY = selectionRect.top - nodeTop










                val localCenterX = centerX - nodeLeft

                val localCenterY = centerY - nodeTop


                if (separateSpecular) {
                    sampledSpecularLens.setPosition(nodeLeft, nodeTop, nodeRight, nodeBottom)
                    recordIndicatorInput(sampledSpecularLens, sampledSpecularSource, specularInputRecording,
                        nodeWidth, nodeHeight, localCenterX, localCenterY, scaleX, scaleY,
                        centerX + scenePaddingInt, centerY + scenePaddingInt)
                }

                val hybridBackdrop = usesOpticalSurfaceHybridBackdrop()





                val lensProgress = if (!config.liquidGlassEnabled || suppressDirectSelectionLens()) {

                    0f

                } else if (config.simplifyTabSwitch && directSelectionSlide && !touching && !hybridBackdrop) {
                    0.35f

                } else if (hybridBackdrop) {

                    pressProgress.coerceAtLeast(0.72f)

                } else if (targetAdapter?.restingOpticalMix != null) {

                    targetAdapter?.restingOpticalMix ?: 0f

                } else {

                    pressProgress

                }

                traceOpticalWork("LiquidTab.Selection.InputPrepare") {
                    indicatorRenderNode.setPosition(nodeLeft, nodeTop, nodeRight, nodeBottom)
                    recordIndicatorInput(indicatorRenderNode, indicatorCombinedNode, indicatorInputRecording,
                        nodeWidth, nodeHeight, localCenterX, localCenterY, scaleX, scaleY,
                        centerX + scenePaddingInt, centerY + scenePaddingInt,
                        foldIdentityTranslationKey = compoundCollapseProgress > 0f)
                }

                traceOpticalWork("LiquidTab.Selection.EffectPrepare") {
                if (runtime != null && lensProgress > 0.001f) {

                    val refractionHeight = if (hybridBackdrop) {

                        lerp(5.5f, 8f, pressProgress) * density

                    } else {

                        10f * density * lensProgress

                    }

                    val refractionAmount = if (hybridBackdrop) {

                        -lerp(16f, 20f, pressProgress) * density

                    } else {

                        -14f * density * lensProgress

                    }

                    val effectiveAmount = refractionAmount * refractionMultiplier()

                    val depthEffect = if (targetAdapter?.concentricIndicatorExpansion == true) 0f else 1f
                    val chromaticAberration = com.stay.liquidglass.rendering.indicatorChromaticAberration(
                        pressProgress, active = targetAdapter?.activeIndicatorDispersion ?: 0.40f)

                    val postureX: Float
                    val postureY: Float
                    val postureBlend = indicatorPostureBlend()
                    val lensPostureBlend = postureBlend * if (!hybridBackdrop &&
                        targetAdapter?.restingOpticalMix == null) {
                        lensProgress.coerceIn(0f, 1f)
                    } else 1f
                    if (lensPostureBlend <= 0f || !tiltRefractionEnabled ||
                        !config.liquidGlassEnabled || config.solidBarEnabled) {
                        postureX = 0f
                        postureY = 0f
                    } else {
                        var tiltX = BloomTiltTracker.refractionX
                        var tiltY = BloomTiltTracker.refractionY
                        when (display?.rotation) {
                            android.view.Surface.ROTATION_90 -> { val previous = tiltX; tiltX = -tiltY; tiltY = previous }
                            android.view.Surface.ROTATION_180 -> { tiltX = -tiltX; tiltY = -tiltY }
                            android.view.Surface.ROTATION_270 -> { val previous = tiltX; tiltX = tiltY; tiltY = -previous }
                        }
                        val strength = targetAdapter?.tiltRefractionStrength
                            ?: com.stay.liquidglass.rendering.PostureGlass.STRENGTH
                        postureX = -tiltX * strength * lensPostureBlend
                        postureY = -tiltY * strength * lensPostureBlend
                    }
                    indicatorEffectInputs.set(0, selectionRect.width())
                    indicatorEffectInputs.set(1, selectionRect.height())
                    indicatorEffectInputs.set(2, -localPaddingX)
                    indicatorEffectInputs.set(3, -localPaddingY)
                    indicatorEffectInputs.set(4, radius)
                    indicatorEffectInputs.set(5, indicatorSmoothing())
                    indicatorEffectInputs.set(6, refractionHeight)
                    indicatorEffectInputs.set(7, effectiveAmount)
                    indicatorEffectInputs.set(8, depthEffect)
                    indicatorEffectInputs.set(9, chromaticAberration)
                    indicatorEffectInputs.set(10, postureX)
                    indicatorEffectInputs.set(11, postureY)
                    indicatorEffectInputs.set(12, if (usesInsetRestingIndicator()) 1f else 0f)
                    com.stay.liquidglass.rendering.PostureGlass.track(this, tiltRefractionEnabled)
                    var lensEffect = retainedIndicatorLensEffect
                    val synchronizedOutline = if (targetAdapter?.foregroundUsesRenderedSelectionOutline == true &&
                        usesInsetRestingIndicator()) {
                        prepareSelectionOutline(radius)
                        restingOutline
                    } else null
                    if (lensEffect == null || !indicatorEffectInputs.matches(runtime) ||
                        submittedRestingOutline !== synchronizedOutline) {
                        indicatorEffectInputs.clear()
                        runtime.setFloatUniform("size", selectionRect.width(), selectionRect.height())
                        runtime.setFloatUniform("offset", -localPaddingX, -localPaddingY)
                        runtime.setFloatUniform("cornerRadii", radius, radius, radius, radius)
                        syncIndicatorLensContour(runtime, selectionRect.width(), selectionRect.height(), radius)
                        runtime.setFloatUniform("refractionHeight", refractionHeight)
                        runtime.setFloatUniform("refractionAmount", effectiveAmount)
                        runtime.setFloatUniform("depthEffect", depthEffect)
                        runtime.setFloatUniform("chromaticAberration", chromaticAberration)
                        runtime.setFloatUniform("postureTilt", postureX, postureY)
                         lensEffect = traceOpticalWork("LiquidTab.Selection.EffectBuild") {
                             RenderEffect.createRuntimeShaderEffect(runtime, "content")
                         }
                        retainedIndicatorLensEffect = lensEffect
                        submittedRestingOutline = synchronizedOutline
                        indicatorEffectInputs.commit(runtime)
                    }
                    if (separateSpecular) sampledSpecularLens.setRenderEffect(lensEffect)

                    submitIndicatorEffect(

                        if (hybridBackdrop && !usesSharpExpandedIndicator()) {
                            val blur = targetAdapter?.backdropBlurEffect(
                                config.blurRadius * density * (targetAdapter?.secondaryBlurScale ?: 1f),
                            ) ?: com.stay.liquidglass.rendering.NativeBackdropBlur.effect(
                                config.blurRadius * density,
                            )
                            if (retainedIndicatorBlurChain == null || retainedIndicatorBlur !== blur ||
                                retainedIndicatorBlurLens !== lensEffect) {
                                retainedIndicatorBlurChain = RenderEffect.createChainEffect(lensEffect, blur)
                                retainedIndicatorBlur = blur
                                retainedIndicatorBlurLens = lensEffect
                            }
                            retainedIndicatorBlurChain
                        } else {

                            lensEffect

                        },

                    )

                } else {



                    submitIndicatorEffect(null)
                    if (compoundCollapseProgress == 0f || separateSpecular) sampledSpecularLens.setRenderEffect(null)

                }

                }
                val indicatorAlpha = if (hybridBackdrop) 0.34f else 1f
                if (indicatorRenderNode.alpha != indicatorAlpha) indicatorRenderNode.alpha = indicatorAlpha

                prepareSelectionOutline(radius)
                selectionOutlineReady = true

                traceOpticalWork("LiquidTab.Selection.Submit") {
                val composed = appNavigationState?.drawSelectionBackdrop(
                    canvas, selectionPath, selectedIndex,
                ) { canvas.drawRenderNode(indicatorRenderNode) } == true
                if (!composed) {
                    canvas.save()
                    if (!continuousMask) canvas.clipPath(selectionPath)
                    canvas.drawRenderNode(indicatorRenderNode)
                    canvas.restore()
                }
                if (separateSpecular) {
                    canvas.save()
                    if (!continuousMask) canvas.clipPath(selectionPath)
                    canvas.drawRenderNode(sampledSpecularLens)
                    canvas.restore()
                }
                }
                indicatorArtworkSubmitted = includeNavigationInIndicator && navigationOpticalMix() > 0f

            }.onFailure { error ->
                runCatching { indicatorCombinedNode.endRecording() }
                runCatching { indicatorRenderNode.endRecording() }
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastIndicatorOpticsFailureAt > 2_000L) {
                    lastIndicatorOpticsFailureAt = now
                    android.util.Log.e("LiquidTabOptics", "Indicator recording failed: ${context.packageName}", error)
                }
            }

        }



        val idleAlpha = when {
            !indicatorInteractionPolicy.expandsOnInteraction -> 0.10f
            continuousReturn && !continuousGlassSource -> 0f
            touching || (pressProgress > 0.001f && !returningRestingTint) -> 0f
            else -> 0.10f * restingTintProgress
        }

        val accent = if (config.customAccentEnabled) config.customAccentColor else Color.WHITE

        fillPaint.color = indicatorFill(dark, accent,
            idleAlpha * (targetAdapter?.restingIndicatorTintScale(config) ?: 1f).coerceIn(0f, 1f))

        traceOpticalWork("LiquidTab.Selection.ShapeFill") {
        if (!reuseSelectionOutline || !selectionOutlineReady) {
            prepareSelectionOutline(radius)
        }

        drawRestingIndicatorFill(canvas, selectionPath, dark)
        }




        if (config.liquidGlassEnabled && drawInteractionLighting) {

            if (config.outlineEnabled) {





                traceOpticalWork("LiquidTab.Selection.Bloom") {
                val indicatorBloomAlpha = com.stay.liquidglass.rendering.indicatorHighlightAlpha(
                    pressProgress, dark) * (2f * config.darkBarHighlightStrength)
                if (!reuseSelectionOutline || !selectionOutlineReady) {
                    prepareSelectionOutline(radius)
                    selectionOutlineReady = true
                }
                val bloomClip = canvas.save()
                canvas.clipPath(selectionPath)

                drawBloomStroke(

                    canvas,

                    selectionRect,

                    radius,

                    indicatorBloomAlpha,

                    90f,

                    indicatorBloomShader,
                    featherInside = true,
                    featherEdgePath = selectionPath,

                )
                canvas.restoreToCount(bloomClip)
                }

            }

            if (!touching && (pressProgress <= 0.001f || returningRestingTint) &&
                (context.packageName == QQ_PACKAGE || targetAdapter?.indicatorInnerShadow == true)) {
                val tintLayer = if (restingTintProgress < 1f) canvas.saveLayerAlpha(
                    selectionRect.left - 8f * density, selectionRect.top - 8f * density,
                    selectionRect.right + 8f * density, selectionRect.bottom + 8f * density,
                    (restingTintProgress * 255f).roundToInt(),
                ) else -1
                traceOpticalWork("LiquidTab.Selection.InnerShadow") {
                    drawIndicatorInnerShadow(canvas, radius)
                }
                if (tintLayer >= 0) canvas.restoreToCount(tintLayer)
            } else {
                traceOpticalWork("LiquidTab.Selection.LiquidLighting") {
                    drawLiquidIndicatorLighting(canvas, dark, radius, restingTintProgress)
                }
            }

        }


        if (dark) {
            canvas.save()
            canvas.clipPath(selectionPath)
            if (config.indicatorInteractionLightEnabled) traceOpticalWork("LiquidTab.Selection.InnerLight") {
                indicatorInteractionLight.inner(canvas, selectionRect, pressProgress)
            }
            canvas.restore()
        }
        if (continuousMask) traceOpticalWork("LiquidTab.Selection.MaskLayer") {
            if (!reuseSelectionOutline) {
                prepareSelectionOutline(radius)
            }
            indicatorOutsidePath.reset()
            indicatorOutsidePath.fillType = Path.FillType.EVEN_ODD
            indicatorOutsidePath.addRect(
                indicatorMaskBounds.left - 8f,
                indicatorMaskBounds.top - 8f,
                indicatorMaskBounds.right + 8f,
                indicatorMaskBounds.bottom + 8f,
                Path.Direction.CW,
            )
            indicatorOutsidePath.addPath(selectionPath)
            canvas.drawPath(indicatorOutsidePath, indicatorMaskPaint)
            canvas.restoreToCount(indicatorLayer)
        }
        if (targetAdapter?.foregroundUsesRenderedSelectionOutline == true || compoundCollapseProgress > 0f) {
            renderedSelectionTransform.setScale(scaleX, scaleY, centerX, centerY)
            selectionPath.transform(renderedSelectionTransform, renderedSelectionOutline)
        }
        if (opticalLayer >= 0) canvas.restoreToCount(opticalLayer)
        canvas.restoreToCount(transformedLayer)

        if (followsBottomBarMaterial && config.liquidGlassEnabled &&
            config.outlineEnabled && !config.solidBarEnabled && pressProgress > 0.001f) {
            if (targetAdapter?.foregroundUsesRenderedSelectionOutline != true) {
                renderedSelectionTransform.setScale(scaleX, scaleY, centerX, centerY)
                selectionPath.transform(renderedSelectionTransform, renderedSelectionOutline)
            }
            expandedIndicatorRimPaint.strokeWidth =
                com.stay.liquidglass.rendering.BottomBarIndicatorStyle.expandedRimStrokeDp(dark) * density
            expandedIndicatorRimPaint.alpha =
                com.stay.liquidglass.rendering.BottomBarIndicatorStyle.expandedRimAlpha(dark, pressProgress)
            canvas.drawPath(renderedSelectionOutline, expandedIndicatorRimPaint)
        }




        selectionRect.set(visualLeft, visualTop, visualRight, visualBottom)

    }



    private fun drawHiddenTabsBackdrop(

        combinedCanvas: Canvas,

        dark: Boolean,

        padding: Float,

        expandedWidth: Int,

        expandedHeight: Int,

        includeNavigation: Boolean = true,

        includeBackdrop: Boolean = true,
        backdropAlpha: Float = 1f,
        returnLayers: IndicatorReturnLayers? = null,
        preserveRestingTint: Boolean = false,
        navigationInputClip: Path? = null,
        continuousSample: Boolean = false,
        boundedMaterialFill: Boolean = false,
        boundHiddenBlur: Boolean = false,

    ) {

        if (includeBackdrop) {
            val effect = tabsBackdropEffect ?: return
            val rowOffset = hiddenMaterialOffsetY()
            val liveInput = if (returnLayers == null) collapseLiveInput(expandedBackdropRect) else null
            if (tabsBackdropNode.width != expandedWidth || tabsBackdropNode.height != expandedHeight)
                tabsBackdropNode.setPosition(0, 0, expandedWidth, expandedHeight)
            if (liveInput != null) {
                recordIndicatorInput(tabsBackdropNode, liveInput, collapseHiddenInputRecording,
                    expandedWidth, expandedHeight, 0f, -rowOffset, 1f, 1f, 0f, 0f)
                if (collapseHiddenEffect !== effect) tabsBackdropNode.setRenderEffect(effect)
                collapseHiddenEffect = effect
            } else {
                collapseHiddenInputRecording.clear()
                collapseHiddenEffect = null
                val tabsCanvas = tabsBackdropNode.beginRecording(expandedWidth, expandedHeight)
                try {
                    tabsCanvas.translate(0f, -rowOffset)
                    drawSharedOpticalBackdrop(tabsCanvas, expandedBackdropRect)
                } finally { tabsBackdropNode.endRecording() }
                tabsBackdropNode.setRenderEffect(effect)
            }
            if (tabsBackdropNode.translationY != rowOffset) tabsBackdropNode.translationY = rowOffset
        }



        val horizontalInset = 4f * density





        val hiddenMaterialBounds = RectF().also { setHiddenMaterialBounds(it, padding) }
        val rowRect = if (continuousSample) RectF(0f, 0f, expandedWidth.toFloat(), expandedHeight.toFloat())
            else hiddenMaterialBounds
        val hiddenOutline = hiddenMainOutline
        if (continuousSample) {
            hiddenOutline.rewind()
            hiddenOutline.addRect(rowRect, Path.Direction.CW)
        } else setHiddenMaterialContour(hiddenOutline, hiddenMaterialBounds)

        val materialFillOutline = if (boundedMaterialFill) {
            setHiddenMaterialContour(hiddenMaterialFillOutline, hiddenMaterialBounds)
            hiddenMaterialFillOutline
        } else hiddenOutline

        combinedCanvas.save()

        combinedCanvas.clipPath(hiddenOutline)

        val backdropLayer = if (returnLayers == null && includeBackdrop && backdropAlpha < 1f)
            combinedCanvas.saveLayerAlpha(rowRect, (backdropAlpha * 255f).toInt()) else -1
        if (includeBackdrop) {
            val blurClip = if (boundHiddenBlur) combinedCanvas.save() else -1
            if (boundHiddenBlur) combinedCanvas.clipPath(materialFillOutline)
            combinedCanvas.drawRenderNode(tabsBackdropNode)
            if (blurClip >= 0) combinedCanvas.restoreToCount(blurClip)
        }



        val defaultFill = surfaceContainerColor(dark)
        fillPaint.color = adapterSurfaceOpacity(
            targetAdapter?.glassSurfaceFillColor(dark, selectedIndex, defaultFill) ?: defaultFill)

        if (!preserveRestingTint && includeBackdrop && !touching && (pressProgress <= 0.001f || returningRestingTint)) {
            fillPaint.alpha = (fillPaint.alpha * restingTintProgress).toInt()
            drawRestingIndicatorFill(combinedCanvas, hiddenOutline, dark)
        }
        if (backdropLayer >= 0) combinedCanvas.restoreToCount(backdropLayer)
        val expanded = isIndicatorGestureExpanded()
        val retainExpandedFill = appNavigationState?.retainHiddenSourceFillWhileExpanded != false
        val sourceFill = when {
            continuousSample && preserveRestingTint && !retainExpandedFill -> 1f
            (preserveRestingTint && !expanded) || (expanded && retainExpandedFill) -> 1f
            else -> 0f
        }
        if (sourceFill > 0f) {
            fillPaint.color = adapterSurfaceOpacity(
                targetAdapter?.glassSurfaceFillColor(dark, selectedIndex, defaultFill) ?: defaultFill)
            fillPaint.alpha = (fillPaint.alpha * sourceFill).roundToInt()
            drawRestingIndicatorFill(combinedCanvas, materialFillOutline, dark)
        }
        if (returnLayers != null) {
            val lift = returnLayers.lift
            lift.setPosition(0, 0, expandedWidth, expandedHeight)
            val liftCanvas = lift.beginRecording(expandedWidth, expandedHeight)
            fillPaint.color = com.stay.liquidglass.rendering.BottomBarIndicatorStyle.restingFill(
                dark, config.selectedAccent,
                if (config.customAccentEnabled) config.customAccentColor else Color.WHITE, 1f)
            if (!config.solidBarEnabled && targetAdapter?.glassSurfaceFillBlendMode(dark) != null) {
                fillPaint.color = surfaceContainerColor(dark) or Color.BLACK
            }
            liftCanvas.drawPath(hiddenOutline, fillPaint)
            lift.endRecording()
            combinedCanvas.drawRenderNode(lift)
        } else if (!boundedMaterialFill && continuousIndicatorReturnEnabled() && !touching) {
            val lift = com.stay.liquidglass.rendering.IndicatorReturnPolicy.mix(
                restingTintProgress, touching, returningRestingTint, true)
            if (lift > 0f) {
                fillPaint.color = indicatorFill(dark,
                    if (config.customAccentEnabled) config.customAccentColor else Color.WHITE, 0.10f * lift)
                drawRestingIndicatorFill(combinedCanvas, materialFillOutline, dark)
            }
        }

        combinedCanvas.save()
        combinedCanvas.translate(padding, padding)

        if (includeNavigation) {
            if (navigationInputClip != null) combinedCanvas.clipPath(navigationInputClip)

            drawingHiddenNavigationForOptics = targetAdapter?.usesNavigationOpticalMix == true

            if (targetAdapter?.drawsNavigationInOptics == true ||

                (context.packageName == QQ_PACKAGE && hasQqStaticIcons())

            ) {





                if (targetAdapter?.usesNavigationOpticalMix == true) {
                    val opticalMix = navigationOpticalMix()
                    if (opticalMix > 0f) {
                        val layer = if (compoundCollapseProgress > 0f && opticalMix >= 1f) -1 else combinedCanvas.saveLayerAlpha(
                            0f, 0f, width.toFloat(), height.toFloat(),
                            (opticalMix * 255f).roundToInt().coerceIn(0, 255),
                        )
                        drawScaledNavigationSource(combinedCanvas, 1f)
                        if (layer >= 0) combinedCanvas.restoreToCount(layer)
                    }
                } else {
                    drawScaledNavigationSource(combinedCanvas, 1f)
                }

            } else {

                hiddenTabsTintPaint.colorFilter = BlendModeColorFilter(

                    selectedNavigationAccent(),

                    BlendMode.SRC_IN,

                )

                val tintLayer = combinedCanvas.saveLayer(

                    0f,

                    0f,

                    width.toFloat(),

                    height.toFloat(),

                    hiddenTabsTintPaint,

                )

                drawScaledNavigationSource(combinedCanvas, 1f)

                combinedCanvas.restoreToCount(tintLayer)

                appNavigationState?.drawNavigationSnapshotOverlay(
                    combinedCanvas,
                    adapterNavigationFrame(1f + 0.2f * pressProgress),
                    navigationSnapshot,
                )

            }

            drawingHiddenNavigationForOptics = false

        }

        combinedCanvas.restore()

        combinedCanvas.restore()

    }

    private fun hiddenMaterialOffsetY(): Float =
        if (compoundCollapseProgress > 0f || animatedPanelCornerExtent != null)
            compoundMainRect.centerY() - height / 2f else 0f

    private fun setHiddenMaterialBounds(row: RectF, padding: Float) {
        val inset = 4f * density
        val panelHeight = if (animatedPanelCornerExtent != null) compoundMainRect.height() else height.toFloat()
        val rowHeight = (panelHeight - 8f * density).coerceAtLeast(1f)
        val rowTop = (height - rowHeight) / 2f + hiddenMaterialOffsetY()
        val layout = adapterBarLayout()
        row.set(padding + (layout?.mainLeft ?: 0f) + inset, padding + rowTop,
            padding + (layout?.mainRight ?: width.toFloat()) - inset,
            padding + rowTop + rowHeight)
        val materialBleed = 1.5f * density
        row.inset(-materialBleed, -materialBleed)
    }

    private fun hiddenMaterialRadius(bounds: RectF): Float =
        bounds.height() * (config.cornerRadiusPercent / 100f)

    private val collapseHiddenContour by lazy(LazyThreadSafetyMode.NONE) { Path() }
    private val collapseHiddenContourBounds by lazy(LazyThreadSafetyMode.NONE) { RectF() }
    private var collapseHiddenContourRadius = Float.NaN
    private var collapseHiddenContourSmoothing = Float.NaN

    private fun setHiddenMaterialContour(path: Path, bounds: RectF) {
        val radius = hiddenMaterialRadius(bounds)
        val smoothing = config.cornerSmoothing
        if (compoundCollapseProgress == 0f) {
            path.setBottomBarSquircle(bounds, radius, smoothing)
            return
        }
        if (collapseHiddenContourBounds != bounds || collapseHiddenContourRadius != radius ||
            collapseHiddenContourSmoothing != smoothing) {
            collapseHiddenContour.setBottomBarSquircle(bounds, radius, smoothing)
            collapseHiddenContourBounds.set(bounds)
            collapseHiddenContourRadius = radius
            collapseHiddenContourSmoothing = smoothing
        }
        path.set(collapseHiddenContour)
    }

    private val sampledFinishRow = RectF()
    private val sampledFinishContour = Path()
    private val sampledFinishInputs = com.stay.liquidglass.rendering.ExactRenderInputs(14)

    private fun recordSampledIndicatorFinish(padding: Float,
        expandedWidth: Int, expandedHeight: Int, dark: Boolean): Boolean {
        val row = sampledFinishRow
        setHiddenMaterialBounds(row, padding)
        if (row.isEmpty) return false
        val ink = com.stay.liquidglass.rendering.GlassEdgeHighlight
        val progress = pressProgress.coerceIn(0f, 1f)
        val alpha = ink.panelLightAlpha(dark, config.darkBarHighlightStrength, usesOpticalSurfaceHybridBackdrop())
        val transparency = ink.hiddenTransparency(ink.transparency, progress)
        val radius = hiddenMaterialRadius(row)
        val key = sampledFinishInputs
        key.set(0, row.left); key.set(1, row.top); key.set(2, row.right); key.set(3, row.bottom)
        key.set(4, radius); key.set(5, config.cornerSmoothing); key.set(6, alpha); key.set(7, transparency)
        key.set(8, progress); key.set(9, if (dark) 1f else 0f); key.set(10, displayRotationCompat().toFloat())
        key.set(11, if (config.postureEffectsEnabled) BloomTiltTracker.gravityX else 0f)
        key.set(12, if (config.postureEffectsEnabled) BloomTiltTracker.gravityY else 0f)
        key.set(13, density)
        if (sampledSpecularSource.hasDisplayList() && sampledSpecularSource.width == expandedWidth &&
            sampledSpecularSource.height == expandedHeight && key.matches(sampledSpecularSource)) return true
        traceOpticalWork("LiquidTab.Selection.HighlightRecord") {
            sampledSpecularSource.setPosition(0, 0, expandedWidth, expandedHeight)
            setHiddenMaterialContour(sampledFinishContour, row)
            val specularCanvas = sampledSpecularSource.beginRecording(expandedWidth, expandedHeight)
            try {
                specularCanvas.clipPath(sampledFinishContour)
                drawBloomStroke(specularCanvas, row, radius, alpha, -45f, sampledPanelBloomShader,
                    featherInside = true, featherEdgePath = sampledFinishContour, edgeTransparency = transparency)
                ink.drawPanelHairline(specularCanvas, sampledFinishContour, panelHairlinePaint,
                    density, dark, progress, strokeDp = ink.HIDDEN_BLACK_HAIRLINE_STROKE_DP)
            } finally {
                sampledSpecularSource.endRecording()
            }
            key.commit(sampledSpecularSource)
        }
        return true
    }



    private val transparentDrawable by lazy {

        android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)

    }






    private fun stabilizeLiftedHostPosition() {

        if (targetAdapter?.hostLiftDp == null) return

        val content = parent as? View ?: return

        val params = layoutParams as? FrameLayout.LayoutParams ?: return





        val wanted = glassHostBottomMarginPx(content, config) + ((targetAdapter?.hostLiftDp ?: 0f) * density).toInt() +
            bottomBarMarginIncrease(content)



        val baseWidth = symmetricGlassHostWidthPx(

            content,

            density,

            config,

            visualSlotCount(),

        )

        val panelWidth = appNavigationState?.hostPanelWidth(baseWidth) ?: baseWidth
        val wantedWidth = fitBottomBarWidth(content, panelWidth, visualSlotCount())
        if (params.bottomMargin != wanted || params.width != wantedWidth) {

            params.bottomMargin = wanted

            params.width = wantedWidth

            layoutParams = params

            requestLayout()

        }

    }













    private fun adapterNavigationSurfaceColor(): Int {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        return targetAdapter?.navigationSurfaceColor(context.findActivity(), navigationSource, dark)
            ?: Color.TRANSPARENT
    }





























    private fun collapseLiveInput(
        destination: RectF, forceBlur: Boolean = false, skipBlur: Boolean = false,
    ): RenderNode? {
        if (compoundCollapseProgress <= 0f || !liveBackdropActive || !liveBackdropNode.hasDisplayList() ||
            destination.left != 0f || destination.top != 0f ||
            opticalSurfaceSurfacePipelineActive || appNavigationState?.videoBackdrop() != null) return null
        val effect = sharedOpticalBlurEffect
        if (skipBlur || (!reuseOpticalBlur && !forceBlur) || !config.liquidGlassEnabled || effect == null)
            return liveBackdropNode
        val w = (width + (destination.height() - height).coerceAtLeast(0f)).roundToInt().coerceAtLeast(1)
        val h = destination.height().roundToInt().coerceAtLeast(1)
        recordIndicatorInput(sharedOpticalBlurNode, liveBackdropNode, collapseBlurInputRecording,
            w, h, 0f, 0f, 1f, 1f, 0f, 0f)
        if (sharedOpticalBlurNode.width != w || sharedOpticalBlurNode.height != h)
            sharedOpticalBlurNode.setPosition(0, 0, w, h)
        if (collapseBlurEffect !== effect) {
            sharedOpticalBlurNode.setRenderEffect(effect)
            collapseBlurEffect = effect
        }
        sharedOpticalBlurPrepared = false
        return sharedOpticalBlurNode
    }

    private fun drawSharedOpticalBackdrop(canvas: Canvas, destination: RectF, forceBlur: Boolean = false, skipBlur: Boolean = false) {
        if (canvas.isHardwareAccelerated) {
            val liveInput = collapseLiveInput(destination, forceBlur, skipBlur)
            if (liveInput != null) {
                canvas.drawRenderNode(liveInput)
                return
            }
        }
        val sampledDestination = if (adapterBarLayout() != null) RectF(
            destination.left, destination.top,
            destination.left + width + (destination.height() - height).coerceAtLeast(0f),
            destination.bottom,
        ) else destination

        val effect = sharedOpticalBlurEffect

        if (skipBlur || (!reuseOpticalBlur && !forceBlur) || !config.liquidGlassEnabled || effect == null || !canvas.isHardwareAccelerated) {

            drawBackdropContent(canvas, sampledDestination)

            return

        }

        val w = sampledDestination.width().roundToInt().coerceAtLeast(1)

        val h = destination.height().roundToInt().coerceAtLeast(1)

        val currentBackdrop = backdrop
        val needsRecord = appNavigationState?.opticalBlurNodeNeedsRecord(
            sharedOpticalBlurPrepared, currentBackdrop, w, h, effect,
        ) ?: !sharedOpticalBlurPrepared

        if (needsRecord) {
            collapseBlurInputRecording.clear()
            collapseBlurEffect = null

            val recording = sharedOpticalBlurNode.beginRecording(w, h)

            drawBackdropContent(recording, sampledDestination)

            sharedOpticalBlurNode.endRecording()

            sharedOpticalBlurNode.setPosition(0, 0, w, h)

            sharedOpticalBlurNode.setRenderEffect(effect)

            sharedOpticalBlurPrepared = true

            appNavigationState?.onOpticalBlurNodeRecorded(currentBackdrop, w, h, effect)

        }

        canvas.drawRenderNode(sharedOpticalBlurNode)

    }













    internal fun onAdapterContentScroll() {
        appNavigationState?.onContentScroll()
    }









































    private val configSyncReceiver = object : android.content.BroadcastReceiver() {

        override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {

            if (intent?.action != com.stay.liquidglass.config.ConfigContract.ACTION_CONFIG_RESPONSE) return

            val extras = intent.extras ?: return

            val packageName = extras.getString(com.stay.liquidglass.config.ConfigContract.KEY_PACKAGE).orEmpty()

            if (packageName != context.packageName) return

            val pushed = GlassConfig.fromBundle(extras)

            if (!HookConfigReader.acceptPushedConfig(packageName, pushed,
                revision = extras.getLong(com.stay.liquidglass.config.ConfigContract.KEY_REVISION, -1L))) return

            val updated = packageConfig(pushed)

            if (updated != config) applyLiveConfig(updated)

        }

    }



    private fun registerConfigSyncBroadcast() {

        if (configSyncBroadcastRegistered) return

        runCatching {

            context.registerReceiver(

                configSyncReceiver,

                android.content.IntentFilter(

                    com.stay.liquidglass.config.ConfigContract.ACTION_CONFIG_RESPONSE,

                ),

                com.stay.liquidglass.config.ConfigContract.CONFIG_SYNC_PERMISSION,

                null,

                Context.RECEIVER_EXPORTED,

            )

            configSyncBroadcastRegistered = true

            val hostRef = WeakReference(this)
            HookConfigReader.requestConfigSync(context, context.packageName) { snapshot ->
                val host = hostRef.get()
                if (host != null && host.isAttachedToWindow && snapshot != null) {
                    val updated = host.packageConfig(snapshot)
                    if (updated != host.config) host.applyLiveConfig(updated)
                }
            }

            context.sendBroadcast(

                android.content.Intent(

                    com.stay.liquidglass.config.ConfigContract.ACTION_CONFIG_REQUEST,

                )

                    .setComponent(

                        android.content.ComponentName(

                            MODULE_PACKAGE,

                            "$MODULE_PACKAGE.config.ConfigRequestReceiver",

                        ),

                    )

                    .putExtra(

                        com.stay.liquidglass.config.ConfigContract.EXTRA_REQUEST_PACKAGE,

                        context.packageName,

                    ),

            )

        }.onFailure {

            XposedBridge.log("[OfflineGlass][ConfigSync] register/request failed: $it")

        }

    }



    private fun unregisterConfigSyncBroadcast() {

        runCatching { context.unregisterReceiver(configSyncReceiver) }

        configSyncBroadcastRegistered = false

    }
























    internal fun updateOpticalSurfacePipeline(enabled: Boolean) {
        val renderBackdrop = enabled && !config.solidBarEnabled && config.backdropCapture
        updateOpticalSurfaceSurfaceRenderer(renderBackdrop)
        updateOpticalSurfaceNativeBlur(renderBackdrop && !opticalSurfaceSurfacePipelineActive)
    }



    internal fun viewResourceEntryName(view: View): String? = runCatching {

        if (view.id == View.NO_ID) null else view.resources.getResourceEntryName(view.id)

    }.getOrNull()

    internal fun findViewByClassName(root: View, className: String): View? {
        if (root.javaClass.name.endsWith(className)) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findViewByClassName(root.getChildAt(index), className)?.let { return it }
            }
        }
        return null
    }

    internal fun isDescendantOf(view: View, ancestor: View?): Boolean {
        if (ancestor == null) return false
        var parent = view.parent
        while (parent is View) {
            if (parent === ancestor) return true
            parent = parent.parent
        }
        return false
    }



    internal fun findScrollableList(root: ViewGroup): View? {


        val cn = root.javaClass.name

        val sn = root.javaClass.simpleName

        if (sn == "RecyclerView" || sn == "ListView" || sn == "AbsListView" ||

            cn.contains("RecyclerView") || cn.contains("AbsListView") ||

            cn.contains("ListView") || cn.contains("ScrollableList")

        ) return root

        for (i in 0 until root.childCount) {

            val child = root.getChildAt(i) ?: continue

            if (child is ViewGroup) {

                val found = findScrollableList(child)

                if (found != null) return found

            }

        }

        return null

    }






    private fun updateOpticalSurfaceSurfaceRenderer(enabled: Boolean) {

        if (targetAdapter?.usesOpticalSurfacePipeline != true && targetAdapter?.usesDirectOpticalBackdropMode != true &&

            context.packageName != MEITUAN_TAKEOUT_PACKAGE

        ) return

        val preparesWindowCapture = appNavigationState?.preparesOpticalSurfaceForWindowCapture() == true
        val compositorEnabled = enabled && sharedGlass == null && !config.solidBarEnabled && config.backdropCapture &&
            (preparesWindowCapture || appNavigationState?.videoBackdrop()?.bitmap?.isRecycled == false) &&
            appNavigationState?.allowsOpticalSurfacePipeline() != false &&
            (targetAdapter?.keepsOpticalSurfaceDuringBarAnimation == true || !barVisibilityAnimating)

        val content = parent as? FrameLayout ?: return

        var surface = opticalSurfaceSurfaceView

        if (!compositorEnabled && surface == null) return

        if (surface == null) {

            surface = SurfaceView(context).apply {

                isClickable = false

                isFocusable = false

                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

                setZOrderOnTop(true)

                holder.setFormat(PixelFormat.TRANSLUCENT)

                visibility = View.GONE

                holder.addCallback(object : SurfaceHolder.Callback {

                    override fun surfaceCreated(holder: SurfaceHolder) {

                        opticalSurfaceSurfaceReady = true

                        if (wantsRootSurfaceOpticalPipeline() &&
                            appNavigationState?.allowsOpticalSurfacePipeline() != false &&
                            (targetAdapter?.keepsOpticalSurfaceDuringBarAnimation == true || !barVisibilityAnimating) &&
                            appNavigationState?.directOpticalBackdropActive() != true

                        ) {

                            appNavigationState?.onOpticalSurfaceFrameInvalidated()

                            opticalSurfaceSurfacePipelineActive = true

                            visibility = View.VISIBLE

                            updateOpticalSurfaceNativeBlur(false)

                            queueOpticalSurfaceRender()

                        }

                    }



                    override fun surfaceChanged(

                        holder: SurfaceHolder,

                        format: Int,

                        width: Int,

                        height: Int,

                    ) {

                        if (opticalSurfaceSurfacePipelineActive) {

                            queueOpticalSurfaceRender()

                        }

                    }



                    override fun surfaceDestroyed(holder: SurfaceHolder) {

                        opticalSurfaceSurfaceReady = false

                        opticalSurfaceSurfacePipelineActive = false

                        appNavigationState?.onOpticalSurfaceFrameInvalidated()


                    }

                })

            }

            val hostIndex = content.indexOfChild(this).coerceAtLeast(0)

            content.addView(surface, hostIndex, copyHostLayoutParams())

            opticalSurfaceSurfaceView = surface

        }

        syncOpticalSurfaceSurfaceLayout(surface)

        if (compositorEnabled) {

            appNavigationState?.onOpticalSurfacePipelineEnabled(opticalSurfaceSurfacePipelineActive)

            surface.visibility = View.VISIBLE

            if (opticalSurfaceSurfaceReady) {

                val wasActive = opticalSurfaceSurfacePipelineActive
                opticalSurfaceSurfacePipelineActive = true

                updateOpticalSurfaceNativeBlur(false)

                if (!preparesWindowCapture || !wasActive) queueOpticalSurfaceRender()

            }

        } else {

            if (targetAdapter?.usesDirectOpticalBackdropMode == true) {
                if (appNavigationState?.enterDirectOpticalBackdrop(
                        surface, opticalSurfaceSurfacePipelineActive,
                    ) == true) {
                    opticalSurfaceSurfacePipelineActive = false
                    invalidate()
                    return
                }

            }

            if (!opticalSurfaceSurfacePipelineActive && surface.visibility == View.GONE) return

            opticalSurfaceSurfacePipelineActive = false


            surface.visibility = View.GONE

            if (!preparesWindowCapture) surface.holder.surface.takeIf(Surface::isValid)?.let {

                runCatching {

                    val canvas = surface.holder.lockCanvas()

                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

                    surface.holder.unlockCanvasAndPost(canvas)

                }

            }

        }

    }



    private fun syncOpticalSurfaceSurfaceLayout(surface: SurfaceView) {

        val host = layoutParams as? FrameLayout.LayoutParams ?: return

        val target = surface.layoutParams as? FrameLayout.LayoutParams ?: copyHostLayoutParams()

        val overflow = opticalSurfaceSurfaceOverflowPx()

        if (targetAdapter?.ownsOpticalSurfaceLayout == true) {
            val content = parent as? FrameLayout ?: return
            val layout = targetAdapter?.opticalSurfaceLayout(
                content.width, content.height, left, top, width, height, overflow,
            ) ?: return
            if (target.width == layout.width && target.height == layout.height &&
                target.leftMargin == layout.left && target.topMargin == layout.top &&
                target.rightMargin == layout.right && target.bottomMargin == layout.bottom &&
                target.gravity == layout.gravity
            ) return
            target.width = layout.width
            target.height = layout.height
            target.gravity = layout.gravity
            target.leftMargin = layout.left
            target.topMargin = layout.top
            target.rightMargin = layout.right
            target.bottomMargin = layout.bottom
            surface.layoutParams = target
            return
        }

        val hostWidth = if (host.width > 0) host.width else width.coerceAtLeast(1)

        val hostHeight = if (host.height > 0) host.height else height.coerceAtLeast(1)

        val targetWidth = hostWidth + overflow * 2

        val targetHeight = hostHeight + overflow * 2

        val targetBottomMargin = host.bottomMargin - overflow

        if (target.width == targetWidth && target.height == targetHeight &&

            target.gravity == host.gravity && target.leftMargin == host.leftMargin &&

            target.topMargin == host.topMargin && target.rightMargin == host.rightMargin &&

            target.bottomMargin == targetBottomMargin

        ) return

        target.width = targetWidth

        target.height = targetHeight

        target.gravity = host.gravity

        target.leftMargin = host.leftMargin

        target.topMargin = host.topMargin

        target.rightMargin = host.rightMargin



        target.bottomMargin = targetBottomMargin

        surface.layoutParams = target

    }



    private fun opticalSurfaceSurfaceOverflowPx(): Int =

        ((targetAdapter?.opticalSurfaceOverflowDp ?: 32f) * density).roundToInt()







    private fun isBarVisualStateAnimating(): Boolean =

        touching || pressProgress > 0.001f || restingTintAnimator?.isRunning == true ||

            barVisibilityAnimating || abs(panelDragOffset) > 0.001f ||
            abs(indicatorVerticalOffset) > 0.001f ||

            abs(indicatorPosition - dragTarget) > 0.001f ||

            abs(indicatorScaleX - 1f) > 0.001f || abs(indicatorScaleY - 1f) > 0.001f


    internal fun isSelectionMotionRunning(): Boolean =
        isBarVisualStateAnimating() || positionSpring.isRunning || velocitySpring.isRunning ||
            pressSpring.isRunning || scaleXSpring.isRunning || scaleYSpring.isRunning ||
            panelOffsetSpring.isRunning || indicatorVerticalSpring?.isRunning == true

    internal fun queueOpticalSurfaceRender() {
        val renderHandler = appNavigationState?.opticalSurfaceCopyHandler()
        if (appNavigationState?.queueOpticalSurfaceRender(
                renderHandler,
                active = { opticalSurfaceSurfacePipelineActive },
                render = ::renderOpticalSurfaceSurface,
            ) == true
        ) return
        fallbackOpticalSurfaceRenderQueue.request(
            renderHandler, active = { opticalSurfaceSurfacePipelineActive },
            render = ::renderOpticalSurfaceSurface,
        )
    }



    private fun renderOpticalSurfaceSurface() {

        if (!opticalSurfaceSurfacePipelineActive || !hasUsableBackdrop()) return

        val surface = opticalSurfaceSurfaceView ?: return

        if (!surface.holder.surface.isValid) return



        synchronized(surfaceRenderLock) {






            if (targetAdapter?.reuseSurfaceBlurDuringBarAnimation != true) sharedOpticalBlurPrepared = false


            runCatching {

            val canvas = surface.holder.lockHardwareCanvas()

            try {

                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

                val contentAlignedOpticalSurface = targetAdapter?.usesContentAlignedOpticalSurface == true

                val overflow = opticalSurfaceSurfaceOverflowPx().toFloat()

                val surfaceParams = surface.layoutParams as? FrameLayout.LayoutParams

                val barOffsetX = if (contentAlignedOpticalSurface) {

                    (left - (surfaceParams?.leftMargin ?: surface.left)).toFloat()

                } else {

                    overflow

                }

                val barOffsetY = if (contentAlignedOpticalSurface) {

                    (top - (surfaceParams?.topMargin ?: surface.top)).toFloat()

                } else {

                    overflow

                }

                canvas.save()

                if (contentAlignedOpticalSurface) {



                    val pivotX = barOffsetX + width * 0.5f

                    val pivotY = barOffsetY + height

                    canvas.translate(pivotX, pivotY + translationY)

                    canvas.scale(scaleX, scaleY)

                    canvas.translate(-pivotX, -pivotY)

                }

                canvas.translate(barOffsetX, barOffsetY)




                updateDetectedContentTheme()

                val dark = isDarkGlass()


                drawGlassPanel(canvas, dark)

                if (targetAdapter?.navigationBehindIndicator == true) {




                    drawNavigationSource(canvas)

                    drawSelection(canvas, dark)

                } else {

                    drawSelection(canvas, dark)

                    val customForeground = appNavigationState?.drawForeground(
                        canvas,
                        adapterNavigationFrame(1f),
                        foregroundNavigationClipPath(),
                    ) { drawNavigationSource(canvas) } == true
                    if (!customForeground) {
                        drawNavigationSource(canvas)
                    }

                }

                canvas.restore()

            } finally {

                surface.holder.unlockCanvasAndPost(canvas)


                if (appNavigationState?.onOpticalSurfaceFrameRendered() == true) postInvalidateOnAnimation()

            }

        }.onFailure { error ->

            Log.e(DIAGNOSTIC_TAG, "Optical surface render failed", error)

        }

        }

    }














    private fun updateOpticalSurfaceNativeBlur(enabled: Boolean) {

        if (targetAdapter?.usesNativeOpticalBlur != true) return

        if (!enabled && opticalSurfaceNativeBlurView == null && opticalSurfaceNativeIndicatorView == null) return
        if (enabled && !nativeBlurMethodsAvailable()) return

        val content = parent as? FrameLayout ?: return

        var blur = opticalSurfaceNativeBlurView

        if (blur == null) {

            blur = View(context).apply {

                isClickable = false

                isFocusable = false

                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

                background = GradientDrawable().apply {

                    shape = GradientDrawable.RECTANGLE

                    cornerRadius = height * (config.cornerRadiusPercent / 100f)

                    setColor(Color.TRANSPARENT)

                }

                outlineProvider = BottomBarSquircleOutlineProvider(

                    radius = { outerCornerRadiusPx() },

                    smoothing = { indicatorSmoothing() },

                )

                clipToOutline = true

                setLayerType(View.LAYER_TYPE_HARDWARE, null)

                visibility = View.INVISIBLE

            }

            val hostIndex = content.indexOfChild(this).coerceAtLeast(0)

            content.addView(blur, hostIndex, copyHostLayoutParams())

            opticalSurfaceNativeBlurView = blur

        }

        var indicator = opticalSurfaceNativeIndicatorView

        if (indicator == null) {

            indicator = View(context).apply {

                isClickable = false

                isFocusable = false

                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

                background = GradientDrawable().apply {

                    shape = GradientDrawable.RECTANGLE

                    cornerRadius = height * (config.cornerRadiusPercent / 100f)

                    setColor(Color.TRANSPARENT)

                }

                outlineProvider = BottomBarSquircleOutlineProvider(

                    radius = { height * (config.cornerRadiusPercent / 100f) },

                    smoothing = { config.cornerSmoothing },
                    glasmio = targetAdapter?.useGlasmioContour == true,

                )

                clipToOutline = true

                setLayerType(View.LAYER_TYPE_HARDWARE, null)

                visibility = View.INVISIBLE

            }



            val hostIndex = content.indexOfChild(this).coerceAtLeast(0)

            content.addView(

                indicator,

                hostIndex,

                FrameLayout.LayoutParams(1, 1).apply {

                    gravity = android.view.Gravity.NO_GRAVITY

                },

            )

            opticalSurfaceNativeIndicatorView = indicator

        }

        syncOpticalSurfaceBlurLayout(blur)

        appNavigationState?.syncNativeSurfaceOuterEffect(
            blur, config.liquidGlassEnabled, width, height, config.blurRadius,
            config.cornerRadiusPercent, density,
        ) { createRuntimeShader(ROUNDED_RECT_REFRACTION_SHADER, "adapter-native-outer-retry") }

        if (enabled && !opticalSurfaceNativeBlurActive) {

            opticalSurfaceNativeBlurActive = enableOpticalSurfaceNativeBlur(blur)

            blur.visibility = if (opticalSurfaceNativeBlurActive) View.VISIBLE else View.INVISIBLE

        } else if (!enabled && opticalSurfaceNativeBlurActive) {

            disableOpticalSurfaceNativeBlur(blur)

            opticalSurfaceNativeBlurActive = false

            blur.visibility = View.INVISIBLE

        }

        if (enabled && opticalSurfaceNativeBlurActive && !opticalSurfaceNativeIndicatorActive) {

            opticalSurfaceNativeIndicatorActive = enableOpticalSurfaceNativeBlur(indicator, 0.62f)

            indicator.visibility =

                if (opticalSurfaceNativeIndicatorActive) View.VISIBLE else View.INVISIBLE

        } else if ((!enabled || !opticalSurfaceNativeBlurActive) && opticalSurfaceNativeIndicatorActive) {

            disableOpticalSurfaceNativeBlur(indicator)

            indicator.setRenderEffect(null)

            opticalSurfaceNativeIndicatorActive = false

            opticalSurfaceNativeIndicatorEffectSignature = Long.MIN_VALUE

            indicator.visibility = View.INVISIBLE

        }

    }








    private fun syncOpticalSurfaceNativeIndicator(

        centerX: Float,

        centerY: Float,

        baseHalfWidth: Float,

        baseHalfHeight: Float,

        scaleX: Float,

        scaleY: Float,

        radius: Float,

    ) {

        val indicator = opticalSurfaceNativeIndicatorView ?: return
        if (!indicatorInteractionPolicy.rendersSelectionLens || usesSharpExpandedIndicator() ||
            (targetAdapter?.samplesPanelHighlightInIndicator == true && hasUsableBackdrop())) {
            indicator.visibility = View.INVISIBLE
            return
        }

        if (!usesOpticalSurfaceHybridBackdrop() || !opticalSurfaceNativeIndicatorActive) {

            indicator.visibility = View.INVISIBLE

            return

        }

        val baseWidth = (baseHalfWidth * 2f).roundToInt().coerceAtLeast(1)

        val baseHeight = (baseHalfHeight * 2f).roundToInt().coerceAtLeast(1)

        val params = indicator.layoutParams as? FrameLayout.LayoutParams ?: return

        if (params.width != baseWidth || params.height != baseHeight) {

            params.width = baseWidth

            params.height = baseHeight

            indicator.layoutParams = params

        }

        indicator.pivotX = baseWidth / 2f

        indicator.pivotY = baseHeight / 2f

        val hostPivotX = width * 0.5f

        val hostPivotY = height.toFloat()

        val transformedCenterX = hostPivotX + (centerX - hostPivotX) * this.scaleX

        val transformedCenterY = hostPivotY + (centerY - hostPivotY) * this.scaleY + translationY

        indicator.x = x + transformedCenterX - baseHalfWidth

        indicator.y = y + transformedCenterY - baseHalfHeight

        indicator.scaleX = scaleX * this.scaleX

        indicator.scaleY = scaleY * this.scaleY

        indicator.alpha = alpha

        indicator.visibility = View.VISIBLE



        if (!config.liquidGlassEnabled || suppressDirectSelectionLens()) {

            indicator.setRenderEffect(null)

            opticalSurfaceNativeIndicatorEffectSignature = Long.MIN_VALUE

            indicator.invalidate()

            return

        }

        val shader = opticalSurfaceNativeIndicatorShader ?: return
        syncIndicatorLensContour(shader, baseWidth.toFloat(), baseHeight.toFloat(), radius)

        val effectSignature =

            (baseWidth.toLong() shl 32) xor

                (baseHeight.toLong() shl 16) xor

                (pressProgress * 100f).roundToInt().toLong() xor

                ((radius * 100f).roundToInt().toLong() shl 8) xor
                (refractionMultiplier().toRawBits().toLong() shl 24)

        if (effectSignature == opticalSurfaceNativeIndicatorEffectSignature) return

        opticalSurfaceNativeIndicatorEffectSignature = effectSignature

        val lensProgress = pressProgress.coerceAtLeast(0.72f)

        shader.setFloatUniform("size", baseWidth.toFloat(), baseHeight.toFloat())

        shader.setFloatUniform("offset", 0f, 0f)

        shader.setFloatUniform("cornerRadii", radius, radius, radius, radius)
        shader.setFloatUniform(

            "refractionHeight",

            lerp(5.5f, 8f, pressProgress) * density,

        )

        shader.setFloatUniform(

            "refractionAmount",

            -lerp(14f, 19f, pressProgress) * density * lensProgress * refractionMultiplier(),

        )

        shader.setFloatUniform("depthEffect", 1f)

        shader.setFloatUniform("chromaticAberration",
            com.stay.liquidglass.rendering.indicatorChromaticAberration(pressProgress, 0.42f))

        indicator.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))

        indicator.invalidate()

    }












    private fun copyHostLayoutParams(): FrameLayout.LayoutParams {

        val source = layoutParams as? FrameLayout.LayoutParams

        return FrameLayout.LayoutParams(

            source?.width ?: width.coerceAtLeast(1),

            source?.height ?: height.coerceAtLeast(1),

        ).apply {

            gravity = source?.gravity ?: android.view.Gravity.NO_GRAVITY

            leftMargin = source?.leftMargin ?: 0

            topMargin = source?.topMargin ?: 0

            rightMargin = source?.rightMargin ?: 0

            bottomMargin = source?.bottomMargin ?: 0

        }

    }



    private fun syncOpticalSurfaceBlurLayout(blur: View) {

        val host = layoutParams as? FrameLayout.LayoutParams ?: return

        val target = blur.layoutParams as? FrameLayout.LayoutParams ?: copyHostLayoutParams()

        if (target.width == host.width && target.height == host.height &&

            target.gravity == host.gravity && target.leftMargin == host.leftMargin &&

            target.topMargin == host.topMargin && target.rightMargin == host.rightMargin &&

            target.bottomMargin == host.bottomMargin

        ) return

        target.width = host.width

        target.height = host.height

        target.gravity = host.gravity

        target.leftMargin = host.leftMargin

        target.topMargin = host.topMargin

        target.rightMargin = host.rightMargin

        target.bottomMargin = host.bottomMargin

        blur.layoutParams = target

    }



    private fun enableOpticalSurfaceNativeBlur(view: View, radiusScale: Float = 1f): Boolean {

        fun call(name: String, vararg args: Any): Boolean = runCatching {

            XposedHelpers.callMethod(view, name, *args)

            true

        }.getOrDefault(false)

        val baseRadius = if (isDarkGlass()) {

            (config.blurRadius * 4f).toInt().coerceIn(1, 36)

        } else {

            (config.blurRadius * 2.75f).toInt().coerceIn(1, 24)

        }

        val radius = (baseRadius * radiusScale).roundToInt().coerceAtLeast(1)

        val mode = call("setMiBackgroundBlurMode", 1)

        val blurRadius = call("setMiBackgroundBlurRadius", radius)

        val viewMode = call("setMiViewBlurMode", 1)

        runCatching { XposedHelpers.callMethod(view, "clearMiBackgroundBlendColor") }

        view.invalidate()

        return mode && blurRadius && viewMode

    }



internal fun disableOpticalSurfaceNativeBlur(view: View) {

        runCatching { XposedHelpers.callMethod(view, "clearMiBackgroundBlendColor") }

        runCatching { XposedHelpers.callMethod(view, "setMiBackgroundBlurRadius", 0) }

        runCatching { XposedHelpers.callMethod(view, "setMiViewBlurMode", 0) }

        runCatching { XposedHelpers.callMethod(view, "setMiBackgroundBlurMode", 0) }

    }








    private fun suppressNativeQqBottomChrome(source: ViewGroup?, forceProbe: Boolean = false) {

        if (context.packageName != QQ_PACKAGE || source == null) return

        if (source.alpha != 0f) source.alpha = 0f

        source.background = null

        source.backgroundTintList = null



        val iterator = qqRecreatedBottomChrome.iterator()

        while (iterator.hasNext()) {

            val view = iterator.next()

            if (!view.isAttachedToWindow) {

                iterator.remove()

            } else {

                view.visibility = View.INVISIBLE

                view.alpha = 0f

                view.background = null

                view.backgroundTintList = null

            }

        }



        val now = SystemClock.uptimeMillis()

        if (!forceProbe && now - lastQqBottomChromeProbe < QQ_BOTTOM_CHROME_PROBE_INTERVAL_MS) return

        lastQqBottomChromeProbe = now

        val root = rootView

        val stack = ArrayDeque<Pair<View, Int>>()

        stack += root to 0

        while (stack.isNotEmpty()) {

            val (view, depth) = stack.removeLast()

            if (view.javaClass.name == QQ_BOTTOM_BLUR_CLASS) {

                view.visibility = View.INVISIBLE

                view.alpha = 0f

                view.background = null

                view.backgroundTintList = null

                if (view !in qqRecreatedBottomChrome) qqRecreatedBottomChrome += view

            }

            if (view is ViewGroup && depth < 14) {

                for (index in view.childCount - 1 downTo 0) {

                    stack += view.getChildAt(index) to (depth + 1)

                }

            }

        }

    }




    private fun suppressNativeRedrawnBottomBar(source: ViewGroup?) {

        if (source == null) return

        val usesStaticRenderer =

            (context.packageName == QQ_PACKAGE && hasQqStaticIcons()) ||

                targetAdapter?.ownsNavigationDrawing == true ||

                targetAdapter?.hideRedrawnNavigationSource == true ||

                context.packageName == MEITUAN_TAKEOUT_PACKAGE ||

                targetAdapter?.usesOpticalSurfacePipeline == true ||

                targetAdapter?.ownsNavigationDrawing == true

        if (!usesStaticRenderer) return

        if (appNavigationState?.suppressRedrawnSource() == false) return

        if (source.alpha != 0f) source.alpha = 0f

        source.background = null

    }


















    private fun drawIndicatorInnerShadow(canvas: Canvas, radius: Float) {

        val progress = pressProgress.coerceIn(0f, 1f)

        if (progress <= 0.001f || !canvas.isHardwareAccelerated) return

        val blurRadius = 8f * density * progress

        prepareSelectionOutline(radius)

        runCatching {

            indicatorShadowNode.setPosition(0, 0, width, height)

            val recording = indicatorShadowNode.beginRecording(width, height)

            val layer = recording.saveLayer(selectionRect, null)

            lightingPaint.blendMode = BlendMode.SRC_OVER

            lightingPaint.color = Color.argb((0.15f * 255f).toInt(), 0, 0, 0)

            recording.drawPath(selectionPath, lightingPaint)

            recording.save()

            recording.translate(0f, blurRadius)

            lightingPaint.blendMode = BlendMode.CLEAR

            recording.drawPath(selectionPath, lightingPaint)

            recording.restore()

            recording.restoreToCount(layer)

            lightingPaint.blendMode = null

            indicatorShadowNode.endRecording()

            indicatorShadowNode.setAlpha(progress)

            if (innerShadowBlurRadius != blurRadius || innerShadowBlurEffect == null) {

                innerShadowBlurEffect = RenderEffect.createBlurEffect(

                    blurRadius, blurRadius, Shader.TileMode.DECAL,

                )

                innerShadowBlurRadius = blurRadius

            }

            indicatorShadowNode.setRenderEffect(

                innerShadowBlurEffect,

            )

            canvas.save()

            canvas.clipPath(selectionPath)

            canvas.drawRenderNode(indicatorShadowNode)

            canvas.restore()

        }

    }










    private fun drawLiquidIndicatorLighting(canvas: Canvas, dark: Boolean, radius: Float, opacity: Float) {
        if (opacity <= 0f) return
        if (indicatorInteractionPolicy.expandsOnInteraction &&
            (touching || (pressProgress > 0.001f && !returningRestingTint))) return

        val progress = if (returningRestingTint) 0f else pressProgress.coerceIn(0f, 1f)

        prepareSelectionOutline(radius)

        canvas.save()

        canvas.clipPath(selectionPath)



        lightingPaint.shader = null

        lightingPaint.blendMode = BlendMode.PLUS

        val liftAlpha = if (dark) {

            com.stay.liquidglass.rendering.BottomBarIndicatorStyle.idleLiftAlpha(true) + 0.024f * progress

        } else {

            com.stay.liquidglass.rendering.BottomBarIndicatorStyle.idleLiftAlpha(false) + 0.022f * progress

        }

        lightingPaint.color = Color.argb((liftAlpha * opacity * 255f).roundToInt(), 255, 255, 255)

        canvas.drawPath(selectionPath, lightingPaint)





        val blackAlpha = if (dark) {

            com.stay.liquidglass.rendering.BottomBarIndicatorStyle.idleShadeAlpha(true) + 0.14f * progress

        } else {

            com.stay.liquidglass.rendering.BottomBarIndicatorStyle.idleShadeAlpha(false) + 0.08f * progress

        }

        val blackBlur = lerp(0.55f, 0.9f, progress) * density

        lightingPaint.blendMode = BlendMode.SRC_OVER

        lightingPaint.color = Color.argb((blackAlpha * opacity * 255f).roundToInt(), 0, 0, 0)
        val boundedSyntheticLight = compoundCollapseProgress > 0f &&
            width > 0 && height > 0 && !selectionRect.isEmpty

        if (canvas.isHardwareAccelerated) {

            val shadowCanvas = if (boundedSyntheticLight) {
                com.stay.liquidglass.rendering.CollapsedSyntheticLighting.begin(
                    indicatorShadowNode, width, height, selectionRect.left, selectionRect.right, blackBlur,
                )
            } else {
                indicatorShadowNode.setPosition(0, 0, width, height)
                indicatorShadowNode.beginRecording(width, height)
            }

            shadowCanvas.drawPath(selectionPath, lightingPaint)

            indicatorShadowNode.endRecording()

            indicatorShadowNode.setRenderEffect(

                opticalLightingBlur(0, blackBlur),

            )

            canvas.drawRenderNode(indicatorShadowNode)

        } else {

            canvas.drawPath(selectionPath, lightingPaint)

        }

        val colorBlur = lerp(0.3f, 0.6f, progress) * density

        val offset = lerp(0.25f, 1.1f, progress) * density

        val negativeOffset = -lerp(0.15f, 0.55f, progress) * density

        lightingPaint.blendMode = BlendMode.PLUS

        val causticsCanvas = if (canvas.isHardwareAccelerated) {

            if (boundedSyntheticLight) {
                com.stay.liquidglass.rendering.CollapsedSyntheticLighting.begin(
                    indicatorCausticsNode, width, height, selectionRect.left - offset,
                    selectionRect.right + offset * 0.9f, colorBlur,
                )
            } else {
                indicatorCausticsNode.setPosition(0, 0, width, height)
                indicatorCausticsNode.beginRecording(width, height)
            }

        } else {

            canvas

        }

        val blueAlpha = 0.035f * progress + com.stay.liquidglass.rendering.BottomBarIndicatorStyle.idleBlueAlpha(dark)

        lightingPaint.color = Color.argb((blueAlpha * opacity * 255f).roundToInt(), 0x64, 0xC8, 0xFF)

        lightingRect.set(selectionRect)

        lightingRect.offset(-offset, negativeOffset)

        lightingPath.setBottomBarSquircle(lightingRect, radius, indicatorSmoothing())

        causticsCanvas.drawPath(lightingPath, lightingPaint)



        val pinkAlpha = 0.03f * progress + com.stay.liquidglass.rendering.BottomBarIndicatorStyle.idlePinkAlpha(dark)

        lightingPaint.color = Color.argb((pinkAlpha * opacity * 255f).roundToInt(), 0xFF, 0xA0, 0xD8)

        lightingRect.set(selectionRect)

        lightingRect.offset(offset * 0.9f, negativeOffset * 0.5f)

        lightingPath.setBottomBarSquircle(lightingRect, radius, indicatorSmoothing())

        causticsCanvas.drawPath(lightingPath, lightingPaint)

        if (canvas.isHardwareAccelerated) {

            indicatorCausticsNode.endRecording()

            indicatorCausticsNode.setRenderEffect(

                opticalLightingBlur(1, colorBlur),

            )

            canvas.drawRenderNode(indicatorCausticsNode)

        }



        lightingPaint.blendMode = null

        canvas.restore()

    }



    private fun opticalLightingBlur(slot: Int, radius: Float): RenderEffect {

        if (opticalLightingBlurRadii[slot] == radius) {

            opticalLightingBlurEffects[slot]?.let { return it }

        }

        val effect = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)

        opticalLightingBlurRadii[slot] = radius

        opticalLightingBlurEffects[slot] = effect

        return effect

    }



    internal fun drawAccessoryPanelHighlight(canvas: Canvas, target: RectF, radius: Float, edge: Path) {
        if (!config.outlineEnabled) return
        val save = canvas.save()
        canvas.clipPath(edge)
        drawBloomStroke(canvas, target, radius,
            (0.58f * config.darkBarHighlightStrength).coerceAtMost(1f),
            -45f, outerBloomShader, featherInside = true, featherEdgePath = edge)
        com.stay.liquidglass.rendering.GlassEdgeHighlight.drawPanelHairline(
            canvas, edge, panelHairlinePaint, density, isDarkGlass())
        canvas.restoreToCount(save)
    }

    private fun drawBloomStroke(

        canvas: Canvas,

        target: RectF,

        radius: Float,

        alpha: Float,

        rotation: Float,

        restingShader: RuntimeShader?,

        strokeWidthDp: Float = 1f,

        featherInside: Boolean = false,
        featherEdgePath: Path? = null,
        edgeTransparency: Float = com.stay.liquidglass.rendering.GlassEdgeHighlight.transparency,
        animatedShader: RuntimeShader? = null,
        circle: Boolean = false,
        darkTint: Int? = null,

    ) {
        if (target === outerRect && adapterBarLayout() != null) {
            drawBloomStroke(canvas, compoundMainRect, radius, alpha, rotation, restingShader, strokeWidthDp,
                featherInside, featherEdgePath, edgeTransparency, darkTint = darkTint)
            drawBloomStroke(canvas, compoundActionRect, compoundActionRect.height() / 2f, alpha, rotation, restingShader, strokeWidthDp,
                edgeTransparency = edgeTransparency, darkTint = darkTint)
            return
        }

        val highlightAlpha = if (target === compoundActionRect)
            alpha * (adapterBarLayout()?.actionHighlightScale ?: 1f) else alpha
        if (highlightAlpha <= 0f || target.isEmpty || restingShader == null || !canvas.isHardwareAccelerated) return

        runCatching {

            val width = target.width()

            val height = target.height()

            val halfWidth = width / 2f

            val halfHeight = height / 2f

            if (featherEdgePath != null) {
                lightingPath.set(featherEdgePath)
                lightingPath.offset(-target.left, -target.top)
            } else {
                lightingRect.set(0f, 0f, width, height)
                if (target === compoundMainRect && compoundCircleProgress >= 1f) {
                    lightingPath.rewind()
                    lightingPath.addOval(lightingRect, Path.Direction.CW)
                } else lightingPath.setBottomBarSquircle(lightingRect, radius, when {
                    restingShader === indicatorBloomShader -> indicatorSmoothing()
                    target === compoundMainRect -> compoundMainSmoothing()
                    else -> config.cornerSmoothing
                })
            }
            val reach = 4.25f * density * strokeWidthDp
            val shader = animatedShader?.takeIf {
                runCatching {
                    com.stay.liquidglass.rendering.GlassEdgeHighlight.prepareAnimatedPanelEdge(
                        it, lightingPath, reach, circle
                    )
                }.getOrDefault(false)
            } ?: restingShader

            val uniformCache = exactBloomWork?.let { caches ->
                synchronized(caches) { caches.getOrPut(shader) {
                    com.stay.liquidglass.rendering.ExactOpticalUniformCache(shader)
                } }
            }
            if (uniformCache == null) {
                shader.setFloatUniform("halfView", halfWidth, halfHeight)
                shader.setFloatUniform("highlightAlpha", highlightAlpha)
                shader.setColorUniform("strokeColor", Color.WHITE)
                shader.setFloatUniform("strokeAlphaMul", 0.12f)
            } else {
                uniformCache.floats("halfView", halfWidth, halfHeight)
                uniformCache.floats("highlightAlpha", highlightAlpha)
                uniformCache.color("strokeColor", Color.WHITE)
                uniformCache.floats("strokeAlphaMul", 0.12f)
            }
            setBloomLight(shader, "1", rotation, primary = true, uniformCache)
            setBloomLight(shader, "2", rotation, primary = false, uniformCache)



            bloomPaint.shader = shader

            bloomPaint.style = Paint.Style.STROKE

            bloomPaint.strokeWidth = density * strokeWidthDp

            val save = canvas.save()
            val originalBloomAlpha = bloomPaint.alpha
            try {
                canvas.translate(target.left, target.top)
                val dark = isDarkGlass()
                val drawn = if (shader === animatedShader) {
                    traceOpticalWork("LiquidTab.Panel.AnimatedEdge") {
                        com.stay.liquidglass.rendering.GlassEdgeHighlight.drawContinuousLight(
                            canvas, lightingPath, bloomPaint, shader, reach, dark, edgeTransparency, circle, darkTint
                        )
                    }
                } else {
                    com.stay.liquidglass.rendering.GlassEdgeHighlight.drawContinuousLight(
                        canvas, lightingPath, bloomPaint, shader, reach, dark, edgeTransparency, darkTint = darkTint
                    )
                }
                if (drawn) return@runCatching
                bloomPaint.alpha = com.stay.liquidglass.rendering.GlassEdgeHighlight.fallbackLightAlpha(originalBloomAlpha, dark, edgeTransparency)
                if (dark && darkTint != null) bloomPaint.colorFilter = android.graphics.LightingColorFilter(darkTint, 0)
                shader.setFloatUniform("whiteLight", if (dark) 0f else 1f)
                if (featherInside) {
                    if (featherEdgePath == null) canvas.clipPath(lightingPath)
                    val widthPx = 2f * density * strokeWidthDp
                    bloomPaint.strokeWidth = 2.25f * widthPx
                    shader.setFloatUniform("featherBand", 4f)
                    canvas.drawPath(lightingPath, bloomPaint)
                    bloomPaint.strokeWidth = 1.65f * widthPx
                    shader.setFloatUniform("featherBand", 3f)
                    canvas.drawPath(lightingPath, bloomPaint)
                    bloomPaint.strokeWidth = 1.15f * widthPx
                    shader.setFloatUniform("featherBand", 2f)
                    canvas.drawPath(lightingPath, bloomPaint)
                    bloomPaint.strokeWidth = .65f * widthPx
                    shader.setFloatUniform("featherBand", 1f)
                }
                canvas.drawPath(lightingPath, bloomPaint)
            } finally {
                canvas.restoreToCount(save)
                bloomPaint.alpha = originalBloomAlpha
                bloomPaint.colorFilter = null
                bloomPaint.shader = null
                bloomPaint.style = Paint.Style.FILL
                if (featherInside) shader.setFloatUniform("featherBand", 0f)
            }

        }

    }



    private fun setBloomLight(shader: RuntimeShader, suffix: String, rotation: Float, primary: Boolean,
        cache: com.stay.liquidglass.rendering.ExactOpticalUniformCache? = null) {

        val dx: Float

        val dy: Float

        val dz: Float

        val intensity: Float

        if (primary) {






            var gx = if (config.postureEffectsEnabled) BloomTiltTracker.gravityX else 0f

            var gy = if (config.postureEffectsEnabled) BloomTiltTracker.gravityY else 0f

            when (displayRotationCompat()) {

                Surface.ROTATION_90 -> { val remap = gx; gx = -gy; gy = remap }

                Surface.ROTATION_180 -> { gx = -gx; gy = -gy }

                Surface.ROTATION_270 -> { val remap = gx; gx = gy; gy = -remap }

            }

            val gMagSq = gx * gx + gy * gy

            val lx0: Float

            val ly0: Float

            if (gMagSq > BloomTiltTracker.GRAVITY_DIR_THRESHOLD_SQ) {

                val invMag = 1f / sqrt(gMagSq)

                lx0 = gx * invMag

                ly0 = gy * invMag

            } else {

                lx0 = 0f

                ly0 = -1f

            }

            val radians = Math.toRadians(rotation.toDouble())

            val c = cos(radians).toFloat()

            val s = sin(radians).toFloat()

            dx = c * lx0 - s * ly0

            dy = s * lx0 + c * ly0

            dz = -0.05f

            intensity = 1f

        } else {

            dx = 0f

            dy = 0.1f

            dz = -0.5f

            intensity = 0.4f

        }

        val length = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.000001f)

        if (cache == null) {
            shader.setFloatUniform("lightDir$suffix", dx / length, dy / length, dz / length)
            shader.setColorUniform("lightColor$suffix", Color.WHITE)
            shader.setFloatUniform("lightIntensity$suffix", intensity)
        } else {
            cache.floats("lightDir$suffix", dx / length, dy / length, dz / length)
            cache.color("lightColor$suffix", Color.WHITE)
            cache.floats("lightIntensity$suffix", intensity)
        }

    }



    private fun displayRotationCompat(): Int =

        runCatching { display?.rotation ?: Surface.ROTATION_0 }.getOrDefault(Surface.ROTATION_0)



    private fun pageTintFraction(): Float =
        (appNavigationState?.surfaceTintFraction() ?: 1f).let {
            if (it.isFinite()) it.coerceIn(0f, 1f) else 1f
        }

internal fun surfaceContainerColor(dark: Boolean): Int {
        val configured = config.surfaceTintColor(dark)
        val color = navigationColors?.panelFill(configured) ?: configured
        if (targetAdapter?.absoluteBarOpacity(config) != null) return adapterSurfaceOpacity(color)
        return (color and 0x00ffffff) or ((Color.alpha(color) * pageTintFraction()).roundToInt() shl 24)

    }



    private fun resolveSelectedFromViewState(): Int? {

        if (slotCount <= 0) return null

        if (targetAdapter?.reverseVisualSlotOrder == true) {
            return if (selectionInitialized) selectedIndex.coerceIn(0, slotCount - 1)
                else (slotCount - 1).coerceAtLeast(0)
        }

        if (targetAdapter?.usesCommittedSelection == true) {
            appNavigationState?.confirmCommittedSelection(navigationSource, slotCount)?.let { return it }
            return selectedIndex.coerceIn(0, slotCount - 1)
        }





        appNavigationState?.resolveSelectedIndex(navigationSource, slotCount)?.let { return it }

        if (context.packageName == FILE_MANAGER_PACKAGE && sliderEnabled) {





            val fmSource = navigationSource as? ViewGroup ?: return null

            val indicator = (0 until fmSource.childCount).mapNotNull { fmSource.getChildAt(it) }

                .firstOrNull {

                    it !is ViewGroup && it !is ImageView && it.visibility == View.VISIBLE &&

                        it.width > 0 && it.height > 0

                } ?: return null

            val indicatorLocation = IntArray(2).also(indicator::getLocationInWindow)

            val hostLocation = IntArray(2).also(::getLocationInWindow)

            val center = indicatorLocation[0] - hostLocation[0] + indicator.width / 2f

            val index = ((center - 4f * density) / tabWidthPx()).toInt().coerceIn(0, slotCount - 1)

            if (index !in nonSelectableIndices) return index

        }

        findSlotContainer()?.let { container ->

            var bestIndex = -1

            var bestScore = 0

            for (index in 0 until minOf(container.childCount, slotCount)) {

                if (index in nonSelectableIndices) continue

                val score = selectionStateScore(container.getChildAt(index))

                if (score > bestScore) {

                    bestScore = score

                    bestIndex = index

                }

            }

            return bestIndex.takeIf { it >= 0 }

        }



        val candidates = ArrayList<View>()

        val stack = ArrayDeque<Pair<View, Int>>()

        if (childCount > 0) stack += getChildAt(0) to 0

        while (stack.isNotEmpty()) {

            val (view, depth) = stack.removeLast()

            if (view.isShown && (view.isSelected || view.isActivated)) candidates += view

            if (view is ViewGroup && depth < 6) {

                for (index in 0 until view.childCount) stack += view.getChildAt(index) to (depth + 1)

            }

        }

        val hostLocation = IntArray(2).also(::getLocationInWindow)

        return candidates

            .asSequence()

            .map { selected ->

                val viewLocation = IntArray(2).also(selected::getLocationInWindow)

                val center = viewLocation[0] - hostLocation[0] + selected.width / 2f

                val index = ((center - 4f * density) / tabWidthPx()).toInt().coerceIn(0, slotCount - 1)

                Triple(index, selectionStateScore(selected), selected.width * selected.height)

            }

            .filter { (index) -> index !in nonSelectableIndices }

            .maxWithOrNull(compareBy<Triple<Int, Int, Int>> { it.second }.thenBy { it.third })

            ?.first

    }



    private fun selectionStateScore(root: View): Int {

        var score = 0

        val stack = ArrayDeque<Pair<View, Int>>()

        stack += root to 0

        while (stack.isNotEmpty()) {

            val (view, depth) = stack.removeLast()

            if (view.isShown) {

                if (view.isSelected) score += 100 - depth.coerceAtMost(20)

                if (view.isActivated) score += 80 - depth.coerceAtMost(20)

                if (view.isPressed) score += 20 - depth.coerceAtMost(10)

            }

            if (view is ViewGroup && depth < 6) {

                for (index in 0 until view.childCount) stack += view.getChildAt(index) to (depth + 1)

            }

        }

        return score

    }



    internal fun navigationSlotForAdapter(index: Int): View? = findSlotContainer()?.getChildAtOrNull(index)

    private fun findSlotContainer(): ViewGroup? {

        val root = navigationSource?.takeIf { it.isAttachedToWindow }

            ?: (getChildAtOrNull(0) as? ViewGroup)

        if (root != null) {

            val found = findSlotContainerFrom(root)

            if (found != null) return found

        }

        if (appNavigationState?.refreshNavigationSource(this) == true) {
            navigationSource?.let { refreshed ->
                findSlotContainerFrom(refreshed)?.let { return it }
            }
        }

        return null

    }



    private fun findSlotContainerFrom(root: ViewGroup): ViewGroup? {

        var best: ViewGroup? = null

        var bestDepth = Int.MAX_VALUE

        val stack = ArrayDeque<Pair<ViewGroup, Int>>()

        stack += root to 0

        while (stack.isNotEmpty()) {

            val (group, depth) = stack.removeLast()

            if (group.childCount in (slotCount - 1).coerceAtLeast(2)..(slotCount + 1) && depth < bestDepth) {

                val laidOut = (0 until group.childCount).count {

                    val child = group.getChildAt(it)

                    child.width > 0 && child.height > 0

                }

                if (laidOut >= 2) {

                    best = group

                    bestDepth = depth

                }

            }

            if (depth < 6) {

                for (index in 0 until group.childCount) {

                    (group.getChildAt(index) as? ViewGroup)?.let { stack += it to (depth + 1) }

                }

            }

        }

        return best

    }



    private fun removeCaptureLoop() {

        val root = rootView

        captureListener?.let { listener ->

            if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnPreDrawListener(listener)

        }

        captureListener = null

        backdrop?.recycle()

        backdrop = null

    }



    private fun installCaptureLoop() {

        if (config.solidBarEnabled || !config.backdropCapture) return

        if (captureListener != null) return

        val root = rootView

        captureListener = ViewTreeObserver.OnPreDrawListener {
            checkVideoTree()
            if (sharedGlass != null && isShown && width > 0 && height > 0) {
                sharedGlass?.let(::updateSharedGlass)
                val first = glasmioFirstContent
                if (first != null) {
                    val list = appNavigationState?.resolveBackdropScene(this) as? ViewGroup
                    glasmioFirstContent = null
                    if (list != null && list.isScrollContainer && first.needsLayout(list, this)) {
                        postInvalidateOnAnimation()
                    }
                }
            }

            val now = SystemClock.uptimeMillis()

            if (now < barAnimationPriorityUntil &&
                targetAdapter?.keepsBackdropDuringTapTransition != true) {
                if (isShown && hasOpticalWindowFocus() && windowVisibility == View.VISIBLE &&
                    !compositorBlurBehind && targetAdapter?.usesDirectOpticalBackdropMode != true &&
                    !isOpticalSurfaceSelected() && appNavigationState?.pauseBackdropWork(this) != true) {
                    prepareLiveBackdropScene()
                }
                return@OnPreDrawListener true
            }

            if (targetAdapter?.usesDirectOpticalBackdropMode == true) syncBackdropRendererMode()

            if (appNavigationState?.pauseBackdropDuringBarExit == true &&
                barVisibilityAnimating && !barVisibilityTarget
            ) {

                return@OnPreDrawListener true

            }

            val animating = touching || pressProgress > 0.001f ||

                abs(indicatorPosition - dragTarget) > 0.001f

            if (appNavigationState?.pauseBackdropWork(this) == true) return@OnPreDrawListener true

            if (context.packageName != QQ_PACKAGE &&

                appNavigationState?.deferThemeDetection(now) != true

            ) updateDetectedContentTheme()

            dispatchHostFrame()
            if (!isShown || !hasOpticalWindowFocus() || windowVisibility != View.VISIBLE) return@OnPreDrawListener true
            if (config.solidBarEnabled) {
                return@OnPreDrawListener true
            }

            if (!compositorBlurBehind) {
                appNavigationState?.requestVideoBackdrop(this, currentPageAllowsNavigation())
            }

            if (!compositorBlurBehind && prepareLiveBackdropScene()) return@OnPreDrawListener true

            if (opticalSurfaceSurfacePipelineActive) return@OnPreDrawListener true

            val freshSoftwareInput = appNavigationState?.needsFreshSoftwareBackdrop() == true
            val interval = when {

                freshSoftwareInput -> 0L

                backdrop == null -> 0L

                barVisibilityAnimating ->

                    OPTICAL_BAR_APPEAR_CAPTURE_INTERVAL_MS

                else -> CAPTURE_IDLE_INTERVAL_MS

            }

            if ((!animating || freshSoftwareInput) && !capturing && isShown &&

                width > 0 && height > 0 && now - lastCapture >= interval

            ) {

                lastCapture = now

                val captureSource = (if (freshSoftwareInput) appNavigationState?.resolveBackdropScene(this) else null)
                    ?: parent as? View

                captureBackdrop(captureSource ?: root)

            }

            true

        }.also { root.viewTreeObserver.addOnPreDrawListener(it) }

    }






    private fun captureBackdrop(root: View) {
        if (appNavigationState?.requiresSampledBackdrop() == false ||
            appNavigationState?.allowsSoftwareBackdropCapture == false) return

        val padding = backdropPaddingPx()

        val captureWidth = width + padding * 2f

        val captureHeight = height + padding * 2f

        val scaledWidth = max(1, (captureWidth / CAPTURE_DOWNSCALE).toInt())

        val scaledHeight = max(1, (captureHeight / CAPTURE_DOWNSCALE).toInt())

        val target = backdrop?.takeIf { it.width == scaledWidth && it.height == scaledHeight && !it.isRecycled }

            ?: Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888).also {

                backdrop?.recycle()

                backdrop = it

            }



        val rootLocation = IntArray(2)

        val hostLocation = IntArray(2)

        root.getLocationInWindow(rootLocation)

        getLocationInWindow(hostLocation)

        val x = hostLocation[0] - rootLocation[0]

        val y = hostLocation[1] - rootLocation[1]

        capturing = true

        try {

            val bitmapCanvas = Canvas(target)

            bitmapCanvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)

            bitmapCanvas.scale(1f / CAPTURE_DOWNSCALE, 1f / CAPTURE_DOWNSCALE)

            bitmapCanvas.translate(-x.toFloat() + padding, -y.toFloat() + padding)

            root.draw(bitmapCanvas)
            glasmio?.sceneReady(false, 0L, true)
            sharedSceneUsesRetainedNode = false
            lastSharedVideo = null
            sharedGlass?.sceneReady(false, 0L, true)
            appNavigationState?.onSoftwareBackdropRecorded()

        } finally {

            capturing = false

        }

        if (targetAdapter?.needsContinuousOpticalSurfaceFrames(selectedIndex) != true) invalidate()

    }



    private fun isOpticalSurfaceSelected(): Boolean =

        sharedGlass == null && targetAdapter?.isOpticalSurfaceTab(selectedIndex) == true



    private fun wantsRootSurfaceOpticalPipeline(): Boolean =

        sharedGlass == null && (targetAdapter?.usesDirectOpticalBackdropMode == true || isOpticalSurfaceSelected() ||

            context.packageName == MEITUAN_TAKEOUT_PACKAGE)









    internal fun disableOpticalSurfaceNativeBlurForAdapter() = updateOpticalSurfaceNativeBlur(false)
    internal fun enableOpticalSurfaceRendererForAdapter() =
        updateOpticalSurfaceSurfaceRenderer(!config.solidBarEnabled && config.backdropCapture)
    internal fun disableOpticalSurfaceRendererForAdapter() = updateOpticalSurfaceSurfaceRenderer(false)
    internal fun publishHardwareOpticalFrameForAdapter(frame: Bitmap, barSource: Rect, epoch: Long): Boolean {
        val state = appNavigationState ?: return false
        if (frame.config != Bitmap.Config.HARDWARE || !isAttachedToWindow || !hasWindowFocus() ||
            !opticalSurfaceRunningForAdapter || state.opticalCaptureEpoch() != epoch) return false
        val retired = backdrop
        state.onOpticalBackdropCaptured(barSource)
        backdrop = frame
        queueOpticalSurfaceRender()
        if (retired != null && retired !== frame && retired.config == Bitmap.Config.HARDWARE)
            state.opticalSurfaceCopyHandler()?.post { retired.recycle() }
        return true
    }
    internal fun invalidateLiveSceneOnReturn() {
        liveBackdropSignature = Long.MIN_VALUE
        pendingBackdropSignature = Long.MIN_VALUE
        pendingBackdropStableFrames = 0
        invalidate()
    }

    internal fun clearLiveBackdropForAdapter() {
        liveBackdropActive = false
        liveBackdropSignature = Long.MIN_VALUE
        sharedOpticalBlurPrepared = false
    }
    internal fun invalidateOpticalSceneForAdapter() {
        liveBackdropNodeForAdapter.discardDisplayList()
        outerRenderNode.discardDisplayList()
        tabsBackdropNode.discardDisplayList()
        indicatorCombinedNode.discardDisplayList()
        indicatorRenderNode.discardDisplayList()
        sharedOpticalBlurNode.discardDisplayList()
        clearLiveBackdropForAdapter()
        invalidateProjectionCache()
    }
    internal fun restoreOpticalSceneForAdapter() {
        invalidateOpticalSceneForAdapter()
        actionGlassNode.setRenderEffect(null)
        actionGlassNode.discardDisplayList()
        actionGlassShader = null
        actionGlassEffect = null
        actionGlassKey = null
        mainGlassNode.setRenderEffect(null)
        mainGlassNode.discardDisplayList()
        mainGlassShader = null
        mainGlassEffect = null
        mainGlassKey = null
        configureGlassEffects()
        postInvalidateOnAnimation()
    }
    internal fun invalidateOpticalBackdropForAdapter() {
        backdrop?.takeUnless(Bitmap::isRecycled)?.recycle()
        backdrop = null
        clearLiveBackdropForAdapter()
        postInvalidateOnAnimation()
    }

    private fun syncBackdropRendererMode() {
        if (appNavigationState?.updateBackdropRendererMode(this) == true) return
        if (targetAdapter?.usesDirectOpticalBackdropMode == true) updateOpticalSurfaceSurfaceRenderer(true)
    }






    private fun usesOpticalSurfaceHybridBackdrop(): Boolean =

        opticalSurfaceNativeBlurActive &&

            (isOpticalSurfaceSelected() || targetAdapter?.usesDirectOpticalBackdropMode == true)



    private fun liveSceneBackgroundColor(content: View): Int {
        var current: View? = content
        while (current != null) {
            val color = (current.background as? ColorDrawable)?.color
            if (color != null && Color.alpha(color) == 255) return color
            current = current.parent as? View
        }
        val value = android.util.TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.colorBackground, value, true) &&
            value.type in android.util.TypedValue.TYPE_FIRST_COLOR_INT..android.util.TypedValue.TYPE_LAST_COLOR_INT &&
            Color.alpha(value.data) == 255) return value.data
        return if (isDarkGlass()) Color.BLACK else Color.WHITE
    }

    private fun backdropPaddingPx(): Float {
        val radius = config.blurRadius * density * (targetAdapter?.secondaryBlurScale ?: 1f)
        val filterPadding = com.stay.liquidglass.rendering.NativeBackdropBlur.padding(
            radius, 24f * density * refractionMultiplier().coerceAtLeast(1f))
        return if (isOpticalSurfaceSelected() && opticalSurfaceBackdropPadding > 0f) {
            opticalSurfaceBackdropPadding
        } else {
            filterPadding
        }
    }



    private fun updateDetectedContentTheme() {
        if (glasmio != null) return

        if (config.themeMode != GlassConfig.THEME_SYSTEM) return

        val now = SystemClock.uptimeMillis()

        val probeInterval = targetAdapter?.themeProbeIntervalMs ?: THEME_PROBE_INTERVAL_MS

        if (detectedContentDark != null && now - lastThemeProbe < probeInterval) return

        val source = navigationSource ?: return
        if (sharedGlass != null && detectedContentDark == null) {
            val sameSource = glasmioThemeProbeSource?.get() === source
            if (sameSource && glasmioThemeProbeTab == selectedIndex &&
                !source.isLayoutRequested && !source.isDirty &&
                now - lastThemeProbe < minOf(probeInterval, 100L)) return
            if (!sameSource) glasmioThemeProbeSource = WeakReference(source)
            glasmioThemeProbeTab = selectedIndex
        }
        lastThemeProbe = now

        val luminances = ArrayList<Float>(slotCount)

        val stack = ArrayDeque<Pair<View, Int>>()

        stack += source to 0

        while (stack.isNotEmpty()) {

            val (view, depth) = stack.removeLast()

            if (view.visibility != View.VISIBLE) continue

            if (view is TextView) {

                val label = view.text?.toString().orEmpty()

                if (label.any(Char::isLetter)) {

                    val color = view.currentTextColor

                    if (Color.alpha(color) > 32) {

                        luminances += (

                            0.2126f * Color.red(color) +

                                0.7152f * Color.green(color) +

                                0.0722f * Color.blue(color)

                            )

                    }

                }

            }

            if (view is ViewGroup && depth < 6) {

                for (index in 0 until view.childCount) stack += view.getChildAt(index) to (depth + 1)

            }

        }

        if (luminances.isNotEmpty()) {

            luminances.sort()

            detectedContentDark = luminances[luminances.size / 2] >= DARK_LABEL_LUMINANCE

        }

    }



internal fun isDarkGlass(): Boolean {
        glasmio?.let { return it.isDarkTheme }

        appNavigationState?.forceDarkMode(selectedIndex)?.let { return it }

        if (targetAdapter?.forceLightMode == true || context.packageName == MEITUAN_TAKEOUT_PACKAGE) return false

        return when (config.themeMode) {

        GlassConfig.THEME_LIGHT -> false

        GlassConfig.THEME_DARK -> true

        else -> appNavigationState?.resolveAutoDarkMode(this) ?: if (

            targetAdapter?.usesContentDarkMode == true ||

            targetAdapter?.hideRedrawnNavigationSource == true

        ) {

            detectedContentDark ?: systemNightMode()

        } else {

            systemNightMode()

        }

    }

    }









    internal fun adapterContentOrSystemDark(): Boolean =
        systemNightMode() || config.systemDark || detectedContentDark == true

    private fun systemNightMode(): Boolean {


        if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==

            Configuration.UI_MODE_NIGHT_YES) return true


        if (android.content.res.Resources.getSystem().configuration.uiMode and

            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) return true


        val umm = context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager

        if (umm?.nightMode == android.app.UiModeManager.MODE_NIGHT_YES) return true


        return try {

            android.provider.Settings.Global.getInt(

                context.contentResolver, "dark_mode", 0

            ) == 1

        } catch (e: Exception) {

            false

        }

    }



    private fun selectedNavigationAccent(): Int = when {

        config.customAccentEnabled -> config.customAccentColor

        targetAdapter?.accentColor != null -> targetAdapter!!.accentColor!!

        else -> KERNEL_SU_ACCENT_COLOR

    }



    private fun enableMiuiBackgroundBlur(): Boolean {
        if (!nativeBlurMethodsAvailable()) return false

        fun call(name: String, vararg args: Any): Boolean = runCatching {

            XposedHelpers.callMethod(this, name, *args)

            true

        }.getOrDefault(false)



        val dark = isDarkGlass()

        val mappedRadius = if (dark) {

            (config.blurRadius * 4f).toInt().coerceIn(1, 36)

        } else {

            (config.blurRadius * 2.75f).toInt().coerceIn(1, 24)

        }

        val viewMode = call("setMiViewBlurMode", 1)

        val backgroundMode = call("setMiBackgroundBlurMode", 1)

        val radius = call("setMiBackgroundBlurRadius", mappedRadius)

        return viewMode && backgroundMode && radius

    }

    private var nativeBlurMethodsPresent: Boolean? = null
    private fun nativeBlurMethodsAvailable(): Boolean {
        nativeBlurMethodsPresent?.let { return it }
        return runCatching {
            XposedHelpers.hasMethod(View::class.java, "setMiViewBlurMode", 1) &&
                XposedHelpers.hasMethod(View::class.java, "setMiBackgroundBlurMode", 1) &&
                XposedHelpers.hasMethod(View::class.java, "setMiBackgroundBlurRadius", 1)
        }.onSuccess { nativeBlurMethodsPresent = it }.getOrDefault(false)
    }



    private fun disableMiuiBackgroundBlur() {

        if (!nativeBlurActive) return

        runCatching { XposedHelpers.callMethod(this, "setMiBackgroundBlurMode", 0) }

        runCatching { XposedHelpers.callMethod(this, "setMiViewBlurMode", 0) }

        nativeBlurActive = false

    }



    private fun ViewGroup.getChildAtOrNull(index: Int): View? =

        if (index in 0 until childCount) getChildAt(index) else null



    private fun View.ancestorsAreVisible(): Boolean {

        var current: View? = this

        repeat(16) {

            val view = current ?: return true

            if (view.visibility != View.VISIBLE) return false

            current = view.parent as? View

        }

        return true

    }











    private fun shouldUseNativeBackgroundBlur(): Boolean =

        config.nativeBlur && !config.backdropCapture && !config.solidBarEnabled









    internal fun onAdapterScrollHideTimerChanged(active: Boolean, delayMs: Long) {
        removeCallbacks(msgScrollHideRunnable)
        msgScrolledToStop = false
        if (active) postDelayed(msgScrollHideRunnable, delayMs)
        postInvalidateOnAnimation()
    }

    internal fun onSystemBackPressed() {
        appNavigationState?.handleSystemBack(this)
    }

    private fun currentPageAllowsNavigation(): Boolean {

        appNavigationState?.hostPageAllowsNavigation(this, rootView)?.let { return it }

        if (targetAdapter?.isBlockingOverlayVisible() == true) return false






        if (targetAdapter?.resetScrollStopHideOnOtherTabs() == true) {

            if (targetAdapter?.scrollStopHideTab(selectedIndex) == true) {

                ensureMsgScrollStopHideListener()

                return !msgScrolledToStop

            }

            if (msgScrolledToStop) {

                msgScrolledToStop = false

                removeCallbacks(msgScrollHideRunnable)

            }

            return true

        }





        if (context.packageName == MEITUAN_TAKEOUT_PACKAGE &&

            selectedIndex == MEITUAN_TAKEOUT_PROFILE_INDEX

        ) {

            ensureMsgScrollStopHideListener()

            return !msgScrolledToStop

        }

        if (context.packageName == MEITUAN_TAKEOUT_PACKAGE && msgScrolledToStop) {

            msgScrolledToStop = false

            removeCallbacks(msgScrollHideRunnable)

        }




        if (appNavigationState?.pageRequiresScrollStopHide(selectedIndex) == true) {

            ensureMsgScrollStopHideListener()

            return !msgScrolledToStop

        }

        if (context.packageName != QQ_PACKAGE && targetAdapter?.hasTransientPageVisibility != true &&
            targetAdapter?.homeOnlyNavigation != true
        ) return true

        val now = SystemClock.uptimeMillis()

        if (now - lastPageVisibilityCheck < PAGE_VISIBILITY_INTERVAL_MS) return pageAllowsNavigation

        lastPageVisibilityCheck = now

        val activity = context.findActivity()

        pageAllowsNavigation = when (context.packageName) {

            QQ_PACKAGE -> !containsActiveQqChatFragment(activity) && !hasQqForegroundPageLayer(activity)

            else -> if (targetAdapter?.homeOnlyNavigation == true) {
                activity?.let { current ->
                    val activityContent = current.findViewById<ViewGroup>(android.R.id.content)
                    activityContent?.let { content ->
                        var found = false
                        val stack = ArrayDeque<View>()
                        stack += content
                        while (stack.isNotEmpty() && !found) {
                            val view = stack.removeLast()
                            if (targetAdapter?.acceptsNavigationSource(view as? ViewGroup ?: continue) == true) {
                                found = view.isAttachedToWindow && view.isShown && view.width > 0 && view.height > 0
                                break
                            }
                            if (view is ViewGroup) for (index in 0 until view.childCount) stack += view.getChildAt(index)
                        }
                        found
                    } ?: false
                } ?: false
            } else appNavigationState?.transientPageAllowsNavigation(activity) ?: true

        }

        return pageAllowsNavigation

    }








    internal fun resetMessageScrollStopState() {
        if (!msgScrolledToStop) return
        msgScrolledToStop = false
        removeCallbacks(msgScrollHideRunnable)
    }

    internal fun ensureMsgScrollStopHideListener() {

        if (msgScrollListenerAttached) return

        val root = rootView ?: return

        root.viewTreeObserver.addOnScrollChangedListener {

            val isMessageTab = (targetAdapter?.scrollStopHideTab(selectedIndex) == true) ||
                (appNavigationState?.pageRequiresScrollStopHide(selectedIndex) == true) ||

                (context.packageName == MEITUAN_TAKEOUT_PACKAGE &&

                    (selectedIndex == MEITUAN_TAKEOUT_ORDER_INDEX || selectedIndex == MEITUAN_TAKEOUT_PROFILE_INDEX))

            if (isMessageTab) {

                removeCallbacks(msgScrollHideRunnable)

                if (msgScrolledToStop) {

                    msgScrolledToStop = false

                }

                postDelayed(msgScrollHideRunnable,

                    if (targetAdapter?.scrollStopHideTab(selectedIndex) == true)
                        targetAdapter?.scrollStopHideDelayMs(selectedIndex) ?: 1_000L
                    else if (context.packageName == MEITUAN_TAKEOUT_PACKAGE && selectedIndex == MEITUAN_TAKEOUT_ORDER_INDEX) 800L

                    else if (context.packageName == MEITUAN_TAKEOUT_PACKAGE && selectedIndex == MEITUAN_TAKEOUT_PROFILE_INDEX) 1500L

                    else 1000L)

            }

        }


        root.setOnTouchListener { _, event ->

            msgUserTouching = event.actionMasked != android.view.MotionEvent.ACTION_UP &&

                event.actionMasked != android.view.MotionEvent.ACTION_CANCEL

            false

        }

        msgScrollListenerAttached = true

    }




















    private fun hasQqForegroundPageLayer(activity: Activity?): Boolean {

        val source = navigationSource ?: return false

        val content = activity?.findViewById<ViewGroup>(android.R.id.content) ?: return false

        val contentRect = Rect()

        if (!content.getGlobalVisibleRect(contentRect) || contentRect.isEmpty) return false

        val descriptions = ArrayList<String>()

        var branch: View = source

        repeat(12) {

            val parent = branch.parent as? ViewGroup ?: return@repeat

            val branchIndex = parent.indexOfChild(branch)

            for (index in (branchIndex + 1).coerceAtLeast(0) until parent.childCount) {

                val sibling = parent.getChildAt(index)

                if (sibling === this || sibling in suppressedOriginalChrome) continue

                val group = sibling as? ViewGroup

                val visibleRect = Rect()

                val visiblyOnScreen = sibling.getGlobalVisibleRect(visibleRect) &&

                    !visibleRect.isEmpty && visibleRect.width() > 2f * density

                val fullScreenLayer = sibling.visibility == View.VISIBLE && sibling.alpha > 0.01f &&

                    visiblyOnScreen && visibleRect.height() >= contentRect.height() * 0.72f

                if (fullScreenLayer) {

                    descriptions += "${sibling.javaClass.name}#${sibling.id}:children=${group?.childCount ?: -1}"

                    if (sibling.containsViewClass(QQ_SETTING_ME_LAYOUT_CLASS, 5)) {

                        logQqLayerSignature(descriptions)

                        return true

                    }

                }

            }

            if (parent === content) {

                logQqLayerSignature(descriptions)

                return false

            }

            branch = parent

        }

        logQqLayerSignature(descriptions)

        return false

    }



    private fun View.containsViewClass(className: String, maxDepth: Int): Boolean {

        val stack = ArrayDeque<Pair<View, Int>>()

        stack += this to 0

        while (stack.isNotEmpty()) {

            val (view, depth) = stack.removeLast()

            if (view.javaClass.name == className && view.visibility == View.VISIBLE && view.alpha > 0.01f) return true

            if (view is ViewGroup && depth < maxDepth) {

                for (index in 0 until view.childCount) stack += view.getChildAt(index) to (depth + 1)

            }

        }

        return false

    }



    private fun logQqLayerSignature(descriptions: List<String>) {

        val signature = descriptions.joinToString("|").ifEmpty { "home" }

        if (signature == lastQqLayerSignature) return

        lastQqLayerSignature = signature

        XposedBridge.log("[OfflineGlass][QQLayers] $signature")

    }



    private fun containsActiveQqChatFragment(activity: Activity?): Boolean {

        if (activity == null) return false

        val manager = runCatching { XposedHelpers.callMethod(activity, "getSupportFragmentManager") }

            .getOrElse {

                runCatching { XposedHelpers.callMethod(activity, "getFragmentManager") }.getOrNull()

            } ?: return false

        return containsActiveQqChatFragment(manager, 0)

    }



    private fun containsActiveQqChatFragment(manager: Any, depth: Int): Boolean {

        if (depth > 5) return false

        val fragments = runCatching { XposedHelpers.callMethod(manager, "getFragments") as? Iterable<*> }

            .getOrNull() ?: return false

        for (fragment in fragments) {

            fragment ?: continue

            val hidden = runCatching { XposedHelpers.callMethod(fragment, "isHidden") as? Boolean }

                .getOrNull() == true

            if (hidden) continue

            val active = runCatching { XposedHelpers.callMethod(fragment, "isResumed") as? Boolean }

                .getOrNull() == true ||

                runCatching { XposedHelpers.callMethod(fragment, "isVisible") as? Boolean }

                    .getOrNull() == true ||

                ((runCatching { XposedHelpers.callMethod(fragment, "getView") }.getOrNull() as? View)?.isShown == true)

            if (!active) continue

            val name = fragment.javaClass.name

            if (

                name == "com.tencent.mobileqq.activity.ChatFragment" ||

                name.endsWith("AIOFragment") ||

                (name.contains(".aio.") && name.endsWith("Fragment"))

            ) {

                return true

            }

            val childManager = runCatching {

                XposedHelpers.callMethod(fragment, "getChildFragmentManager")

            }.getOrNull()

            if (childManager != null && containsActiveQqChatFragment(childManager, depth + 1)) return true

        }

        return false

    }



    internal fun Context.findActivity(): Activity? {

        var current: Context? = this

        repeat(12) {

            when (current) {

                is Activity -> return current as Activity

                is ContextWrapper -> current = (current as ContextWrapper).baseContext

                else -> return null

            }

        }

        return null

    }

    internal fun activityForAdapter(): Activity? = context.findActivity()



    companion object {

        fun lerp(start: Float, stop: Float, progress: Float): Float =

            start + (stop - start) * progress



        const val CORNER_RADIUS_DP = 32f

        const val PANEL_SHADOW_BLUR_DP = 10f

        const val PANEL_SHADOW_ALPHA = 0.14f

        const val PANEL_LIGHT_SHADOW_ALPHA = 0.19f

        const val PRESSED_SCALE = 78f / 56f

        const val CAPTURE_DOWNSCALE = 3f


        const val CAPTURE_IDLE_INTERVAL_MS = 0L



        const val CONFIG_POLL_INTERVAL_MS = 1_000L

        const val THEME_PROBE_INTERVAL_MS = 500L

        const val THEME_TRANSITION_GRACE_MS = 900L

        const val SOURCE_RESIZE_DELAY_MS = 180L

        const val SOURCE_POST_RESIZE_SETTLE_MS = 64L

        const val SOURCE_STABLE_FRAMES = 3

        const val BACKDROP_STABLE_FRAMES = 2

        const val NAVIGATION_SNAPSHOT_STABLE_FRAMES = 3

        const val DARK_LABEL_LUMINANCE = 145f




        const val PAGE_VISIBILITY_INTERVAL_MS = 16L

        const val QQ_PACKAGE = "com.tencent.mobileqq"

        const val QQ_BOTTOM_BLUR_CLASS = "com.tencent.qui.quiblurview.QQBlurViewWrapper"

        const val QQ_BADGE_CLASS = "com.tencent.mobileqq.quibadge.QUIBadge"

        const val QQ_BADGE_MIN_HEIGHT_DP = 16f

        const val QQ_BOTTOM_CHROME_PROBE_INTERVAL_MS = 80L

        const val QQ_VISIBILITY_ANIMATION_Z_DP = 64f

        const val QQ_STEADY_TRANSLATION_Z_DP = 2f





        const val MI_THEME_PACKAGE = "com.miui.themestore"

        const val MI_THEME_PROXY_PACKAGE = "com.android.thememanager"


        const val FILE_MANAGER_PACKAGE = "com.android.fileexplorer"

        const val FILE_MANAGER_ACTION_BAR_ID = "split_action_bar"

        const val FILE_MANAGER_BOTTOM_NAV_ID = "bottom_navigation_container"

        const val MODULE_PACKAGE = "com.stay.liquidglass"

        const val MEITUAN_TAKEOUT_PACKAGE = "com.sankuai.meituan.takeoutnew"


        const val MI_MESSAGES_PACKAGE = "com.android.mms"

        val SCENE_VISIBILITY_ANIMATION_PACKAGES = setOf(

            QQ_PACKAGE,

            MI_MESSAGES_PACKAGE,

        )

        const val APP_BAR_EXIT_ANIMATION_SCHEME = "A"
        const val OPTICAL_BAR_SCHEME_A_EXIT_MS = 220L
        val OPTICAL_BAR_SCHEME_A_EXIT_INTERPOLATOR = PathInterpolator(0.4f, 0f, 1f, 1f)

        const val OPTICAL_BAR_VISIBILITY_DURATION_MS = 300L

        const val OPTICAL_BAR_SHOW_EXPAND_MS = 300L

        const val OPTICAL_BAR_SHOW_SETTLE_MS = 300L

        const val OPTICAL_BAR_APPEAR_CAPTURE_INTERVAL_MS = 16L

        const val OPTICAL_BAR_HIDDEN_SCALE_X = 1f / 3f

        const val OPTICAL_BAR_HIDDEN_SCALE_Y = 0.72f

        const val OPTICAL_BAR_SHOW_OVERSHOOT_X = 1.018f

        const val OPTICAL_BAR_SHOW_OVERSHOOT_Y = 1.01f

        const val OPTICAL_BAR_SHOW_LIFT_DP = 1f

        const val OPTICAL_BAR_HIDDEN_TRANSLATION_FRACTION = 0.72f

        val OPTICAL_BAR_SHOW_INTERPOLATOR = PathInterpolator(0.16f, 0.82f, 0.24f, 1f)

        val OPTICAL_BAR_SETTLE_INTERPOLATOR = PathInterpolator(0.22f, 0f, 0.18f, 1f)

        val OPTICAL_BAR_HIDE_INTERPOLATOR = PathInterpolator(0.4f, 0f, 1f, 1f)

        const val MEITUAN_SELECTION_SETTLE_MS = 220L

        const val MEITUAN_TAKEOUT_ORDER_INDEX = 3

        const val MEITUAN_TAKEOUT_PROFILE_INDEX = 4










        const val QQ_TARGET_ICON_DP = 28f

        const val QQ_NATIVE_ICON_DP = 27f

        const val QQ_SOURCE_ROW_HEIGHT_DP = 54f

        const val QQ_ICON_LABEL_SPLIT_DP = 31.5f

        const val QQ_CANONICAL_ICON_CENTER_DP = 19.25f

        const val QQ_CANONICAL_LABEL_CENTER_DP = 40f

        const val DIAGNOSTIC_TAG = "OfflineGlassGeom"

        const val QQ_SETTING_ME_LAYOUT_CLASS = "com.tencent.mobileqq.widget.QQSettingMeRelativeLayout"

        const val KERNEL_SU_ACCENT_COLOR = 0xFF0A84FF.toInt()








        const val QQ_DEFAULT_ACCENT_COLOR = 0xFF0099FF.toInt()

        const val QQ_DEFAULT_DARK_COLOR = 0xFF191919.toInt()

        val QQ_TAB_LABELS = arrayOf("消息", "联系人", "动态")

        val QQ_NORMAL_ICON_FILES = arrayOf(

            "message_normal.png",

            "contact_normal.png",

            "dynamic_normal.png",

        )

        val QQ_SELECTED_ICON_FILES = arrayOf(

            "message_selected.png",

            "contact_selected.png",

            "dynamic_selected.png",

        )

        val MEITUAN_TAKEOUT_LABELS = arrayOf("首页", "神券", "活动", "订单", "我的")



        const val ROUNDED_RECT_SDF = """

            uniform float continuousShape;
            uniform float shapeOrientation;
            uniform float2 shapePoints[64];

            float3 continuousContour(float2 p) {
                float best = 1.0e20;
                float2 delta = float2(0.0);
                float2 winningEdge = float2(-1.0, 0.0);
                for (int i = 0; i < 64; i++) {
                    float2 a = shapePoints[i];
                    float2 b = shapePoints[i == 63 ? 0 : i + 1];
                    float2 edge = b - a;
                    float t = clamp(dot(p - a, edge) / max(dot(edge, edge), 0.0001), 0.0, 1.0);
                    float2 v = p - (a + edge * t);
                    float d2 = dot(v, v);
                    if (d2 < best) {
                        best = d2;
                        delta = v;
                        winningEdge = edge;
                    }
                }
                float2 outward = shapeOrientation * normalize(float2(winningEdge.y, -winningEdge.x));
                float distance = sqrt(best);
                float side = dot(delta, outward) >= 0.0 ? 1.0 : -1.0;
                float2 normal = distance > 0.001 ? delta * side / distance : outward;
                return float3(distance * side, normal);
            }

            float radiusAt(float2 coord, float4 radii) {

                if (coord.x >= 0.0) {

                    if (coord.y <= 0.0) return radii.y;

                    else return radii.z;

                } else {

                    if (coord.y <= 0.0) return radii.x;

                    else return radii.w;

                }

            }



            float sdRoundedRect(float2 coord, float2 halfSize, float radius) {

                float2 cornerCoord = abs(coord) - (halfSize - float2(radius));

                float outside = length(max(cornerCoord, 0.0)) - radius;

                float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);

                return outside + inside;

            }



            float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {

                float2 cornerCoord = abs(coord) - (halfSize - float2(radius));

                if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {

                    return sign(coord) * normalize(max(cornerCoord, 0.0));

                } else {

                    float gradX = step(cornerCoord.y, cornerCoord.x);

                    return sign(coord) * float2(gradX, 1.0 - gradX);

                }

            }

        """



        const val ROUNDED_RECT_REFRACTION_SHADER = """

            uniform shader content;
            uniform float4 safeSampleBounds;

            half4 sampleScene(float2 p) {
                if (safeSampleBounds.z > safeSampleBounds.x &&
                    safeSampleBounds.w > safeSampleBounds.y) {
                    p = clamp(p, safeSampleBounds.xy, safeSampleBounds.zw);
                }
                return content.eval(p);
            }

            uniform float2 size;

            uniform float2 offset;
            uniform float3 detachedGeometry;
            uniform float2 tiltBias;
            uniform float flowingLiquidEnabled;
            uniform float fullSurfaceWeight;
            uniform float unifiedDropletPilot;
            uniform float directionalRimPilot;
            uniform float monotoneFlowPilot;

            uniform float4 cornerRadii;

            uniform float refractionHeight;

            uniform float refractionAmount;
            uniform float refractionReduction;

            uniform float depthEffect;



            $ROUNDED_RECT_SDF
            ${com.stay.liquidglass.rendering.FlowingLiquid.FIELD}
            ${com.stay.liquidglass.rendering.LiquidMotion.RIPPLE_FIELD}



            float circleMap(float x) {

                return 1.0 - sqrt(1.0 - x * x);

            }



            half4 main(float2 coord) {

                float2 halfSize = size * 0.5;

                float2 origin = halfSize;
                if (detachedGeometry.z > 0.0) {
                    if (coord.x + offset.x <= detachedGeometry.x) {
                        halfSize.x = detachedGeometry.x * 0.5;
                        origin = halfSize;
                    } else {
                        halfSize.x = detachedGeometry.z;
                        origin = float2(detachedGeometry.y, halfSize.y);
                    }
                }
                float2 centeredCoord = (coord + offset) - origin;

                float radius = radiusAt(centeredCoord, cornerRadii);

                float sd = sdRoundedRect(centeredCoord, halfSize, radius);
                float3 contour = float3(sd, 0.0, 0.0);
                if (continuousShape > 0.5) {
                    contour = continuousContour(coord + offset);
                    sd = contour.x;
                }

                float2 normalizedPosition = centeredCoord / max(halfSize, float2(1.0));
                float lensDepth = clamp(1.0 - 0.3 * dot(normalizedPosition, normalizedPosition), 0.4, 1.0);
                float2 angularShift = float2(0.0);
                if (dot(tiltBias, tiltBias) > 0.000001) {
                float3 waterNormal = normalize(float3(normalizedPosition * 0.55, 1.0));
                float3 incident = normalize(float3(tiltBias, -1.0));
                float eta = 0.75;
                float cosIncident = dot(waterNormal, incident);
                float cosFront = -waterNormal.z;
                float3 transmitted = eta * incident -
                    (eta * cosIncident + sqrt(max(1.0 - eta * eta *
                    (1.0 - cosIncident * cosIncident), 0.0))) * waterNormal;
                float3 frontRay = float3(0.0, 0.0, -eta) -
                    (eta * cosFront + sqrt(max(1.0 - eta * eta *
                    (1.0 - cosFront * cosFront), 0.0))) * waterNormal;
                angularShift = transmitted.xy / max(-transmitted.z, 0.15) -
                    frontRay.xy / max(-frontRay.z, 0.15);
                }
                float2 viewShift = angularShift * min(halfSize.x, halfSize.y) * 0.95 * lensDepth;
                if (flowingLiquidEnabled > 0.5) {
                    viewShift = angularShift * min(halfSize.x, halfSize.y) * 0.25 * lensDepth +
                        flowingLiquidOffset(normalizedPosition, tiltBias, halfSize);
                    viewShift += flowingReboundOffset(normalizedPosition, halfSize);
                }
                viewShift *= 1.0 - refractionReduction;
                float flowGain = flowingLiquidEnabled > 0.5 ?
                    flowingRimGain(normalizedPosition, tiltBias, halfSize) : 1.0;
                if (flowingLiquidEnabled > 0.5) flowGain = flowingRippleGain(flowGain, normalizedPosition);
                float localRefractionHeight = flowingLiquidEnabled > 0.5 ?
                    min(refractionHeight * (flowMotionEnabled > 0.5 ? max(sqrt(flowGain), 0.70) : sqrt(flowGain)),
                        min(halfSize.x, halfSize.y) * 0.92) :
                    refractionHeight;
                float2 interiorShift = flowingInteriorRefraction(normalizedPosition,
                    refractionAmount, flowGain) * fullSurfaceWeight;
                if (-sd >= localRefractionHeight) return sampleScene(coord + viewShift + interiorShift);

                sd = min(sd, 0.0);

                float lensT = clamp(1.0 - -sd / max(localRefractionHeight, 0.001), 0.0, 1.0);
                float d = (flowMotionEnabled > 0.5 ? flowingMotionCurve(lensT) : circleMap(lensT)) * refractionAmount;

                float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));

                float2 grad = normalize(
                    (continuousShape > 0.5 ? contour.yz : gradSdRoundedRect(centeredCoord, halfSize, gradRadius)) +
                    depthEffect * normalize(centeredCoord));

                float2 tiltedGrad = grad + angularShift * 1.3;
                float tiltedAmount = d * (1.0 + dot(grad, tiltBias));
                if (flowingLiquidEnabled > 0.5) {
                    tiltedAmount *= flowGain;
                }
                float rimWeight = smoothstep(0.0, 1.0, lensT);
                return sampleScene(coord + viewShift + tiltedAmount * tiltedGrad +
                    interiorShift * (1.0 - rimWeight));

            }

        """



        val ROUNDED_RECT_DISPERSION_SHADER by lazy {
            com.stay.liquidglass.rendering.PostureGlass.wrap(ROUNDED_RECT_DISPERSION_BASE, flowing = false)
        }
        private const val ROUNDED_RECT_DISPERSION_BASE = """

            uniform shader content;

            uniform float2 size;

            uniform float2 offset;

            uniform float4 cornerRadii;

            uniform float refractionHeight;

            uniform float refractionAmount;

            uniform float depthEffect;

            uniform float chromaticAberration;



            $ROUNDED_RECT_SDF



            float circleMap(float x) {

                return 1.0 - sqrt(1.0 - x * x);

            }



            half4 main(float2 coord) {

                float2 halfSize = size * 0.5;

                float2 centeredCoord = (coord + offset) - halfSize;

                float radius = radiusAt(centeredCoord, cornerRadii);

                float sd = sdRoundedRect(centeredCoord, halfSize, radius);
                float3 contour = float3(sd, 0.0, 0.0);
                if (continuousShape > 0.5) {
                    contour = continuousContour(coord + offset);
                    sd = contour.x;
                }

                if (-sd >= refractionHeight) return content.eval(coord);

                sd = min(sd, 0.0);



                float t = clamp(1.0 + sd / refractionHeight, 0.0, 1.0);
                float d = circleMap(t) * refractionAmount;

                float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));

                float2 grad = normalize(

                    (continuousShape > 0.5 ? contour.yz : gradSdRoundedRect(centeredCoord, halfSize, gradRadius)) +

                    depthEffect * normalize(centeredCoord)

                );

                float2 refractedCoord = coord + d * grad;

                float dispersionIntensity = chromaticAberration *

                    ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));

                float2 dispersedCoord = d * grad * dispersionIntensity;



                half4 color = half4(0.0);

                half4 red = content.eval(refractedCoord + dispersedCoord);

                color.r += red.r / 3.5;

                color.a += red.a / 7.0;

                half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));

                color.r += orange.r / 3.5;

                color.g += orange.g / 7.0;

                color.a += orange.a / 7.0;

                half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));

                color.r += yellow.r / 3.5;

                color.g += yellow.g / 3.5;

                color.a += yellow.a / 7.0;

                half4 green = content.eval(refractedCoord);

                color.g += green.g / 3.5;

                color.a += green.a / 7.0;

                half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));

                color.g += cyan.g / 3.5;

                color.b += cyan.b / 3.0;

                color.a += cyan.a / 7.0;

                half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));

                color.b += blue.b / 3.0;

                color.a += blue.a / 7.0;

                half4 purple = content.eval(refractedCoord - dispersedCoord);

                color.r += purple.r / 7.0;

                color.b += purple.b / 3.0;

                color.a += purple.a / 7.0;

                return color;

            }

        """



        const val BLOOM_STROKE_DUAL_SHADER = """

            uniform float2 halfView;

            uniform float highlightAlpha;



            layout(color) uniform half4 strokeColor;

            uniform float strokeAlphaMul;
            uniform float featherBand;
            uniform float whiteLight;



            uniform float3 lightDir1;

            layout(color) uniform half4 lightColor1;

            uniform float lightIntensity1;



            uniform float3 lightDir2;

            layout(color) uniform half4 lightColor2;

            uniform float lightIntensity2;



            half4 main(float2 fragCoord) {




                float2 delta = fragCoord - halfView;

                float2 n = delta / max(length(delta), 0.001);

                half3 rgb = strokeColor.rgb * half(strokeAlphaMul);

                float l1 = dot(n, normalize(lightDir1.xy));

                rgb += half(l1 * l1 * lightIntensity1) * lightColor1.rgb;

                float l2 = dot(n, normalize(lightDir2.xy));

                rgb += half(l2 * l2 * lightIntensity2) * lightColor2.rgb;

                float lightEnergy = float(dot(rgb, half3(0.2126, 0.7152, 0.0722)));
                float gain = 1.0;
                float band = abs(featherBand);
                if (band > 0.5) {
                    float brightness = clamp(lightEnergy * highlightAlpha / 0.75, 0.0, 1.0);
                    float spread = brightness * brightness;
                    float inner = 0.27 * spread;
                    float middle = 0.17 * spread * brightness;
                    float outer = 0.08 * spread * spread;
                    if (featherBand < 0.0) {
                        inner = 0.28 * smoothstep(0.08, 0.35, brightness);
                        middle = 0.22 * smoothstep(0.20, 0.56, brightness);
                        outer = 0.16 * smoothstep(0.38, 0.80, brightness);
                    }
                    if (band < 1.5) gain = 1.0 - inner - middle - outer;
                    else if (band < 2.5) gain = inner;
                    else if (band < 3.5) gain = middle;
                    else gain = outer;
                }
                half a = half(highlightAlpha * gain);
                half whiteAlpha = half(clamp(float(a) * lightEnergy, 0.0, 1.0));
                half4 result = whiteLight > 0.5 ? half4(whiteAlpha) : half4(rgb * a, a);
                return result;

            }

        """

    }

}







internal class SpringFloat(

    initialValue: Float,

    private val stiffness: Float,

    dampingRatio: Float,

    private val threshold: Float,

    private val update: (value: Float, velocity: Float) -> Unit,

) : Choreographer.FrameCallback {

    private val damping = 2f * dampingRatio * sqrt(stiffness)
    private var monotonicReturn = false

    internal fun returnTo(newTarget: Float) {
        monotonicReturn = true
        if (velocity * (newTarget - value) <= 0f) velocity = 0f
        animateTo(newTarget)
    }

    internal fun resumeOscillation() {
        monotonicReturn = false
    }

    private val choreographer = Choreographer.getInstance()

    private var value = initialValue

    private var target = initialValue

    private var lastFrameNanos = 0L

    private var running = false

    internal val isRunning: Boolean get() = running

    var velocity = 0f

        private set



    fun animateTo(newTarget: Float) {

        target = newTarget

        if (!running) {

            running = true

            lastFrameNanos = 0L

            choreographer.postFrameCallback(this)

        }

    }



    fun snapTo(newValue: Float) {

        cancel()

        value = newValue

        target = newValue

        velocity = 0f

        update(value, velocity)

    }



    fun cancel() {

        if (running) choreographer.removeFrameCallback(this)

        running = false

        lastFrameNanos = 0L

    }



    override fun doFrame(frameTimeNanos: Long) {

        if (!running) return

        if (lastFrameNanos == 0L) {

            lastFrameNanos = frameTimeNanos

            update(value, velocity)

            choreographer.postFrameCallback(this)

            return

        }

        val totalDt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 1f / 20f)

        lastFrameNanos = frameTimeNanos

        val steps = ceil(totalDt / (1f / 120f)).toInt().coerceAtLeast(1)

        val dt = totalDt / steps

        repeat(steps) {

            val distance = target - value
            val acceleration = stiffness * distance -
                (if (monotonicReturn) 2f * sqrt(stiffness) else damping) * velocity
            velocity += acceleration * dt
            val delta = velocity * dt
            if (monotonicReturn && (delta * distance < 0f || abs(delta) >= abs(distance))) {
                if (delta * distance >= 0f) value = target
                velocity = 0f
            } else value += delta

        }

        update(value, velocity)

        if (abs(value - target) <= threshold && abs(velocity) <= threshold * 10f) {

            value = target

            velocity = 0f

            running = false

            lastFrameNanos = 0L

            update(value, velocity)

        } else {

            choreographer.postFrameCallback(this)

        }

    }

}













internal class BottomBarSquircleOutlineProvider(

    private val radius: () -> Float,

    private val smoothing: () -> Float = { 0.5f },
    private val animatedPath: () -> Path? = { null },
    private val shadowOpacity: () -> Float = { 1f },
    private val glasmio: Boolean = false,

) : android.view.ViewOutlineProvider() {

    private val rect = RectF()

    private val path = Path()



    override fun getOutline(view: View, outline: android.graphics.Outline) {

        val currentPath = animatedPath()
        if (currentPath != null && !currentPath.isEmpty) {
            outline.setPath(currentPath)
            outline.alpha *= shadowOpacity()
            return
        }

        rect.set(0f, 0f, view.width.toFloat(), view.height.toFloat())

        if (glasmio) path.setGlasmioContour(rect, radius())
        else path.buildCanonicalSquircle(rect, radius(), smoothing())

        if (!path.isEmpty) {
            outline.setPath(path)
            outline.alpha *= shadowOpacity()
        }

    }

}







