package com.stay.liquidglass.hook.glasmio

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

internal class GlasmioPanelContour(path: android.graphics.Path) : Shape {
    private val outline = Outline.Generic(android.graphics.Path(path).asComposePath())

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = outline
}
