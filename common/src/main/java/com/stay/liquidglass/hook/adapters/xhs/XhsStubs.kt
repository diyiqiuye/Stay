package com.stay.liquidglass.hook.adapters.xhs

import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import com.stay.liquidglass.config.GlassConfig
import com.stay.liquidglass.hook.adapters.AppNavigationState
import com.stay.liquidglass.hook.glasmio.GlasmioPanel

/** Minimal XHS placeholders so shared LiquidTab UI infrastructure compiles in the WeChat-only build. */
internal object XhsGlassFace {
    var transparency: Float = 0f
    fun commit(face: Any?) {}
    fun commitBar(config: GlassConfig, shortVideoTint: Boolean, sharedNavigation: Boolean, absoluteBarOpacity: Float?) {}
    fun <T> probeFace(value: com.stay.liquidglass.config.GlasmioFace, block: () -> T): T = block()
}

internal object XhsSceneDamage {
    fun sourceDirty(view: View): Boolean = false
    fun dirty(view: View): Boolean = false
}

internal class XhsNavigationState : AppNavigationState {
    private var collapseProgressValue: Float = 0f
    val collapseProgress: Float get() = collapseProgressValue
    fun expandNavigation() {}
    fun expand() {}
    fun setCollapseProgress(value: Float) { collapseProgressValue = value }
    fun clearPendingPage() {}
    fun glasmioArtwork(source: ViewGroup?): Map<Int, Any>? = null
}

internal class XhsGlasmio(
    private val owner: ViewGroup,
    private val drawScene: (Canvas) -> Unit,
    private val onTap: (Int) -> Unit = {},
    val select: ((Int) -> Unit)? = null,
    val channel: Boolean = false,
    val topAction: View? = null,
    val shared: GlasmioPanel? = null,
) {
    val view: View get() = owner
    var expand: (() -> Unit)? = null
    var isDarkTheme: Boolean = false
    fun setCollapseProgress(value: Float) {}
    fun clearPendingPage() {}
    fun update(selectedIndex: Int, artwork: Any?, config: GlassConfig) {}
    fun awaitPageConfirmation() {}
    fun channelLens(center: Float, width: Float, press: Float) {}
    fun drawMaterial(canvas: Canvas) { runCatching { drawScene(canvas) } }
    fun refreshTheme() {}
    fun refreshTexture() {}
    fun setGeometry(config: GlassConfig) {}
    fun sceneReady(live: Boolean, signature: Long, changed: Boolean, retained: Boolean = false) {}
    fun dispose() {}
}
