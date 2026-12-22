package com.stay.liquidglass.hook.glasmio

import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.RenderNode
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.graphics.Shape
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.LocalBottomControlContact
import io.github.neoruaa.glasmio.glass.GlassPressHighlight
import io.github.neoruaa.glasmio.glass.rememberBottomControlContactMember
import io.github.neoruaa.glasmio.glass.GlassSurface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import com.stay.liquidglass.hook.adapters.AdapterBarLayout
import com.stay.liquidglass.hook.adapters.xhs.XhsGlasmio
import kotlin.math.roundToInt

internal interface GlasmioCustomItem {
    @Composable fun Content(selected: Boolean)
}

/** Stable tab identity. Both layers replay the adapter's original graphics, including unmasked artwork. */
internal class GlasmioSlot(val index: Int, val action: Boolean, private val panel: GlasmioPanel) {
    val normal get() = panel.normalTint
    val accent get() = panel.accentColor
    val supportsLabel get() = !action || panel.labelInlineActions
    val restingTint get() = panel.restingTint
    @Composable fun Artwork(selected: Boolean, modifier: Modifier, reportCenter: Boolean) {
        // XhsCanvasLayer paints the Compose root at the Android owner's origin.
        // Window coordinates instead follow the attached overlay and can include
        // a different translation from the one used in host.dispatchDraw().
        val placed = if (reportCenter && panel.tracksIconCenters) modifier.onGloballyPositioned {
            val center = it.localToRoot(Offset(it.size.width * .5f, it.size.height * .5f))
            panel.reportIconCenter(index, center)
        } else modifier
        androidx.compose.foundation.Canvas(placed) {
            panel.paintSlot(drawContext.canvas.nativeCanvas, index, selected && !action, size.width, size.height)
        }
    }
}

internal val LocalNavigationPalette = compositionLocalOf<com.stay.liquidglass.hook.adapters.NavigationColors?> { null }

private data class Row(
    val indices: List<Int>, val actions: Set<Int>, val selected: Int, val labels: List<String>, val accent: Int,
    val bounds: RectF, val artworkBounds: RectF, val compact: Float, val action: RectF?, val color: Int?,
    val surfaceOnly: Boolean, val opacity: Float, val iconOnly: Boolean,
    val palette: com.stay.liquidglass.hook.adapters.NavigationColors?,
)

/** Render in the same window and through the same retained input as the pilot.
 * The Android owner remains responsible for routing all native actions and gestures. */
internal class GlasmioPanel(
    private val owner: ViewGroup,
    var dark: Boolean,
    drawScene: (Canvas) -> Unit,
    private val onTabSelected: (Int) -> Unit = {},
    private val onIconCenter: ((Int, Float, Float) -> Unit)? = null,

    val labelInlineActions: Boolean = false,
    initialContour: Shape? = null,
) {
    private val base = RenderNode("LiquidTab tab content")
    private val accent = RenderNode("LiquidTab tab optics")
    private var row by mutableStateOf<Row?>(null)
    var sceneGeneration by mutableIntStateOf(0)
        private set

    fun restoreNavigation() {
        sceneGeneration++
        invalidateArtwork()
    }

    fun invalidateArtwork() {
        recorded = null
        recordedKey = null
        owner.invalidate()
    }
    // Only this transform changes while the detached button folds. The application
    // renders into the expanded slot; the glass and glyph move as one layer.
    private var actionTarget by mutableStateOf<RectF?>(null)
    private var recorded: Row? = null
    private var recordedKey: Any? = null
    private val verticalShift = mutableFloatStateOf(0f)
    private val foldedSurface = mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private var recordedWidth = 0
    private var recordedHeight = 0
    private var recordedPress = Float.NaN
    private var recordedDark = false
    private val fold = mutableFloatStateOf(0f)
    private var channel by mutableStateOf(false)
    private val lens = mutableStateOf(ChannelLens(0f, 1f, 0f))
    var buttons by mutableStateOf<GlasmioButtons?>(null)
    private val dockBounds = mutableStateOf<RectF?>(null)
    private var buttonBounds by dockBounds
    private val hasDockBounds = derivedStateOf(structuralEqualityPolicy()) { buttonBounds != null }
    private var buttonShape by mutableStateOf<Shape?>(
        initialContour ?: (owner as? com.stay.liquidglass.hook.GlassHostLayout)?.glasmioSurfaceShape
    )


    fun sceneReady(live: Boolean, signature: Long, changed: Boolean, retained: Boolean = false) {
        if (renderer.isInitialized() || (owner.width > 0 && owner.height > 0 && owner.isShown))
            layer.sceneReady(live, signature, changed, retained)
    }
    fun refreshTexture() {
        if (renderer.isInitialized()) layer.refreshTexture()
    }
    fun setTheme(value: Boolean) {
        if (value == dark) return
        dark = value
        if (renderer.isInitialized()) layer.refreshTheme()
    }
    fun button(
        bounds: RectF? = null,
        cornerRadiusPx: Float? = null,
        smoothing: Float = 0f,
        contour: Shape? = null,
    ) {
        row = null
        channel = false
        buttonBounds = bounds
        buttonShape = contour ?: cornerRadiusPx?.let { androidx.compose.foundation.shape.RoundedCornerShape(CornerSize(it)) }
    }
    fun channel(center: Float, width: Float, press: Float) {
        row = null
        channel = true
        lens.value = ChannelLens(center, width, press, restingTint)
    }
    fun navigation(
        layout: AdapterBarLayout?, sourceLayout: AdapterBarLayout?, indices: List<Int>, actions: Set<Int>, selected: Int, labels: List<String>, accent: Int,
        iconOnly: Boolean, actionColor: Int?, opacity: Float,
        palette: com.stay.liquidglass.hook.adapters.NavigationColors?,
        artworkInHostCoordinates: Boolean,
    ) {
        channel = false
        val h = owner.height.toFloat()
        val w = owner.width.toFloat()
        val folding = layout != null && (layout.collapsesToIconCircle ||
            (layout.collapseProgress > 0f && layout.expandedMainWidth > layout.compactMainWidth))
        val expanded = if (folding) sourceLayout?.takeIf { it.collapseProgress == 0f } else layout
        val left = expanded?.mainLeft ?: 0f
        val bottom = expanded?.mainBottomY(h) ?: h
        val height = expanded?.mainHeight ?: h
        val mainWidth = if (folding) layout.expandedMainWidth else layout?.mainWidth ?: w
        val expandedCenterY = bottom - height * .5f
        verticalShift.floatValue = if (folding) layout.mainCenterY(h) - expandedCenterY else 0f
        foldedSurface.value = if (folding) {
            val currentHeight = layout.mainHeight ?: h
            val currentBottom = layout.mainBottomY(h)
            androidx.compose.ui.geometry.Rect(
                layout.mainLeft - left, currentBottom - currentHeight,
                layout.mainRight - left, currentBottom,
            )
        } else null
        fun RectF.matches(l: Float, t: Float, r: Float, b: Float) =
            this.left == l && this.top == t && this.right == r && this.bottom == b
        // Never mutate a rectangle held by a previous Compose snapshot.
        fun actionBounds(bar: AdapterBarLayout?, previous: RectF?): RectF? =
            bar?.takeIf { it.actionSize > 0f }?.run {
                val y = actionBottomY(h)
                if (previous != null && previous.matches(actionLeft, y - actionSize, actionLeft + actionSize, y))
                    previous else RectF(actionLeft, y - actionSize, actionLeft + actionSize, y)
            }
        val old = row
        val target = actionBounds(layout, actionTarget)
        actionTarget = target
        // A tab can become a detached button only during the fold. Sample its
        // expanded cell, never the destination (which may contain another icon).
        val slot = if (target != null && folding && layout != null) indices.indexOf(layout.actionIndex) else -1
        val action = when {
            target == null -> null
            slot >= 0 && sourceLayout?.actionIndex != layout?.actionIndex -> {
                val inset = 4f * owner.resources.displayMetrics.density
                val step = ((if (artworkInHostCoordinates) w else mainWidth) - 2f * inset) / indices.size
                val cx = (if (artworkInHostCoordinates) 0f else left) + inset + (slot + .5f) * step
                val cy = if (artworkInHostCoordinates) h * .5f else expandedCenterY
                val r = minOf(height, step) * .5f
                old?.action?.takeIf { it.matches(cx-r, cy-r, cx+r, cy+r) } ?: RectF(cx-r, cy-r, cx+r, cy+r)
            }
            else -> actionBounds(sourceLayout, old?.action) ?: target
        }
        fold.floatValue = if (folding) layout.collapseProgress else 0f
        val compact = if (folding) layout.compactMainWidth else height
        val surfaceOnly = layout?.actionFillUsesOnlySurfaceOpacity == true
        val bounds = old?.bounds?.takeIf { it.matches(left, bottom - height, left + mainWidth, bottom) }
            ?: RectF(left, bottom - height, left + mainWidth, bottom)
        val artworkBounds = if (artworkInHostCoordinates)
            old?.artworkBounds?.takeIf { it.matches(0f, 0f, w, h) } ?: RectF(0f, 0f, w, h) else bounds
        if (old != null && old.bounds === bounds && old.artworkBounds == artworkBounds &&
            old.action == action && old.compact == compact && old.selected == selected &&
            old.accent == accent && old.iconOnly == iconOnly && old.color == actionColor &&
            old.opacity == opacity && old.surfaceOnly == surfaceOnly && old.palette == palette &&
            old.indices == indices && old.actions == actions && old.labels == labels) return
        row = Row(indices, actions, selected, labels, accent, bounds, artworkBounds,
            compact, action, actionColor, surfaceOnly, opacity, iconOnly, palette)
    }

    // The accent pass receives the finished base of this pair, never an older frame.
    fun record(artworkKey: Any?, press: Float, draw: (Canvas, RenderNode?) -> Unit) {
        val model = row ?: return
        if (owner.width <= 0 || owner.height <= 0) return
        if (artworkKey != null && recordedKey == artworkKey && recorded === model &&
            recordedDark == dark && recordedPress == press &&
            recordedWidth == owner.width && recordedHeight == owner.height &&
            base.hasDisplayList() && accent.hasDisplayList()) return
        fun displayList(node: RenderNode, baseArtwork: RenderNode?) {
            node.setPosition(0, 0, owner.width, owner.height)
            val canvas = node.beginRecording()
            try { draw(canvas, baseArtwork) } finally { node.endRecording() }
        }
        displayList(base, null)
        displayList(accent, base)
        recorded = if (artworkKey != null) model else null
        recordedKey = artworkKey
        recordedDark = dark
        recordedPress = press
        recordedWidth = owner.width
        recordedHeight = owner.height
    }

    var normalTint by mutableStateOf<Color?>(null)
    var restingTint by mutableStateOf(Color.Transparent)
    val accentColor get() = Color(row?.accent ?: 0)
    val tracksIconCenters get() = onIconCenter != null

    fun reportIconCenter(index: Int, center: Offset) {
        if (fold.floatValue == 0f &&
            center.x > 0f && center.x < owner.width && center.y > 0f && center.y < owner.height) {
            onIconCenter?.invoke(index, center.x, center.y)
        }
    }

    fun paintSlot(canvas: Canvas, index: Int, selected: Boolean, w: Float, h: Float) {
        val model = row ?: return
        val position = model.indices.indexOf(index)
        if (position < 0) return
        val inset = 4f * owner.resources.displayMetrics.density
        val step = (model.artworkBounds.width() - 2f * inset) / model.indices.size
        val x = model.artworkBounds.left + inset + (position + .5f) * step
        val save = canvas.save()
        // The rendered cell can be wider than the distance between tab centers.
        // Keep its neighbors out, including in the refracted selection layer.
        val halfCell = minOf(w, step) * .5f
        canvas.clipRect(w * .5f - halfCell, -h, w * .5f + halfCell, 2f * h)
        canvas.translate(w * .5f - x, h * .5f - owner.height * .5f)
        canvas.drawRenderNode(if (selected) accent else base)
        canvas.restoreToCount(save)
    }

    var pageTint by mutableFloatStateOf(1f)

    @Composable fun Content(scene: Backdrop) {
        val appearance = io.github.neoruaa.glasmio.core.LocalGlassAppearance.current
        CompositionLocalProvider(io.github.neoruaa.glasmio.core.LocalGlassAppearance provides
            appearance.copy(glassDiffusion = appearance.glassDiffusion * pageTint)) {
            PanelContent(scene)
        }
    }

    @Composable private fun PanelContent(scene: Backdrop) {
        buttons?.let { it.Content(); return }
        if (channel || row != null) return
        val density = LocalDensity.current
        val modifier = Modifier.offset {
            val bounds = buttonBounds
            if (bounds == null) IntOffset.Zero else IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt())
        }.layout { measurable, constraints ->
            val bounds = buttonBounds
            val width = bounds?.width()?.roundToInt()?.coerceAtLeast(1) ?: constraints.maxWidth
            val height = bounds?.height()?.roundToInt()?.coerceAtLeast(1) ?: constraints.maxHeight
            val child = measurable.measure(Constraints.fixed(width, height))
            layout(width, height) { child.place(0, 0) }
        }
        val shape = buttonShape
        if (shape is GlasmioContactRow) {
            shape.Content(scene, modifier)
        } else if (shape == null && hasDockBounds.value) {
            DockGlass(scene, dockBounds)
        } else if (shape == null) {
            GlasmioIconButton(onClick = {}, modifier = modifier, backdrop = scene,
                style = GlassSurfaceStyle.Navigation, nativeNavigationFlex = true) {}
        } else {
            GlassSurface(modifier = modifier, backdrop = scene, shape = shape,
                style = GlassSurfaceStyle.Navigation, nativeNavigationFlex = true, onClick = {}) {}
        }
    }
    fun gesture(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            row?.bounds?.contains(event.x, event.y) != true) return false
        return layer.view.dispatchTouchEvent(event)
    }
    fun drawMaterial(canvas: Canvas, chrome: Float = 1f) {
        if (chrome >= 1f || row == null || !base.hasDisplayList()) {
            layer.drawMaterial(canvas)
            return
        }
        // Keep the original text pass fully visible when the idle timer expires.
        canvas.drawRenderNode(base)
        if (chrome <= 0f) return
        val save = canvas.saveLayerAlpha(0f, 0f, owner.width.toFloat(), owner.height.toFloat(),
            (255 * chrome).roundToInt())
        layer.drawMaterial(canvas)
        canvas.restoreToCount(save)
    }
    // Mount synchronously measures the overlay. Wait for the actual row, channel
    // or button model instead of first composing a temporary full-width button.
    private val renderer = lazy(LazyThreadSafetyMode.NONE) {
        XhsGlasmio(owner, drawScene, {}, shared = this)
    }
    private val layer by renderer

    fun prepareMaterial() {
        if (!renderer.isInitialized() && owner.isShown && owner.width > 0 && owner.height > 0)
            renderer.value
    }

    fun dispose() {
        if (renderer.isInitialized()) layer.dispose()
        base.discardDisplayList()
        accent.discardDisplayList()
    }
}
