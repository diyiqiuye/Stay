package com.stay.liquidglass.rendering

import android.graphics.Canvas
import android.graphics.RenderNode
import kotlin.math.ceil
import kotlin.math.floor

internal object CollapsedSyntheticLighting {
    fun begin(
        node: RenderNode, hostWidth: Int, hostHeight: Int, sourceLeft: Float, sourceRight: Float, blurRadius: Float,
    ): Canvas {
        val margin = ceil(8f * blurRadius + 8f).toInt()
        val neededLeft = (floor(sourceLeft).toInt() - margin).coerceIn(0, hostWidth - 1)
        val neededRight = (ceil(sourceRight).toInt() + margin).coerceIn(neededLeft + 1, hostWidth)
        val neededWidth = neededRight - neededLeft
        val width = (Integer.highestOneBit(neededWidth - 1).coerceAtLeast(16) * 2).coerceAtMost(hostWidth)
        val left = if (node.width == width && node.left >= 0 && node.right <= hostWidth &&
            node.left <= neededLeft && node.right >= neededRight) node.left
            else (neededLeft - (width - neededWidth) / 2).coerceIn(0, hostWidth - width)
        if (node.left != left || node.width != width || node.top != 0 || node.bottom != hostHeight)
            node.setPosition(left, 0, left + width, hostHeight)
        return node.beginRecording(width, hostHeight).apply { translate(-left.toFloat(), 0f) }
    }
}
