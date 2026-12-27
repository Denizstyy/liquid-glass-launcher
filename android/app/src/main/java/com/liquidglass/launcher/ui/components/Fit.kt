package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Widest a sheet or a list of settings gets; past this, on a tablet, rows are hard to follow across. */
val MaxSheetWidth = 640.dp

/** As wide as the screen on a phone, a column on a tablet. The parent centers it. */
fun Modifier.sheetWidth(): Modifier = widthIn(max = MaxSheetWidth).fillMaxWidth()

/** How an icon and its label go into a cell of the home grid. */
data class CellFit(val iconSize: Dp, val showLabel: Boolean)

/**
 * Shrinks icons that are too big for their cell, so that labels are not cut in half on a small screen
 * or with a dense grid. A cell too small even for that shows the icon alone.
 */
fun fitCell(cellWidth: Dp, cellHeight: Dp, iconSize: Dp, labelHeight: Dp, wantLabel: Boolean): CellFit {
    val widest = minOf(iconSize, cellWidth - 4.dp)
    val withLabel = minOf(widest, cellHeight - labelHeight - IconLabelGap)
    if (wantLabel && withLabel >= minOf(widest, SmallestLabelledIcon)) return CellFit(withLabel, showLabel = true)
    return CellFit(minOf(widest, cellHeight - 4.dp).coerceAtLeast(16.dp), showLabel = false)
}

private val SmallestLabelledIcon = 36.dp
