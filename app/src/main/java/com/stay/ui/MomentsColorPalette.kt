package com.stay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal data class MomentColorTarget(val key: String, val dark: Boolean)

internal val MOMENTS_COLOR_PALETTE_ROWS: List<List<String>> = listOf(
    listOf("#FF000000", "#FF424242", "#FF757575", "#FFBDBDBD", "#FFFFFFFF", "#FFEEEEEE"),
    listOf("#FFF44336", "#FFFF9800", "#FFFFC107", "#FF4CAF50", "#FF00BCD4", "#FF2196F3"),
    listOf("#FFB71C1C", "#FFE65100", "#FF7B1FA2", "#FF1B5E20", "#FF006064", "#FF283593"),
    listOf("#FFE91E63", "#FFF8BBD0", "#FFBBDEFB", "#FFC8E6C9", "#FFFFF9C4", "#FFE1BEE7"),
)

internal fun parseMomentColor(value: String?): Color? {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return null
    return runCatching { Color(android.graphics.Color.parseColor(raw)) }.getOrNull()
}

@Composable
internal fun MomentColorPreview(
    value: String,
    outline: Color,
    modifier: Modifier = Modifier,
) {
    val color = parseMomentColor(value)
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(color ?: Color.Transparent)
            .border(1.dp, outline, CircleShape),
    )
}

@Composable
internal fun MomentColorSwatchGrid(
    selected: String,
    outline: Color,
    accent: Color,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = selected.trim()
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MOMENTS_COLOR_PALETTE_ROWS.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { value ->
                    val color = parseMomentColor(value) ?: Color.Transparent
                    val isSelected = current.equals(value, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) accent else outline,
                                shape = CircleShape,
                            )
                            .clickable { onPick(value) },
                    )
                }
            }
        }
    }
}
