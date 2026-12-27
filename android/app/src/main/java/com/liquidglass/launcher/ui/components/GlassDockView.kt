package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.DockStyle
import com.liquidglass.launcher.ui.glass.GlassSurface

/**
 * The floating glass dock. Slots are laid out with equal weights so drop index math in the
 * drag layer (evenly spaced centers) matches what is drawn.
 */
@Composable
fun GlassDockView(
    height: Dp,
    onSlotsBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    style: DockStyle = DockStyle.FLOATING,
    content: @Composable RowScope.() -> Unit,
) {
    val slots = @Composable {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .padding(horizontal = 10.dp)
                .onGloballyPositioned { onSlotsBoundsChanged(it.boundsInRoot()) },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
    when (style) {
        DockStyle.FLOATING -> GlassSurface(
            modifier = modifier.padding(horizontal = 12.dp).sheetWidth(),
            shape = RoundedCornerShape(34.dp),
            borderHighlightWidth = 1.2.dp,
        ) { slots() }
        // Down to the edge of the screen, under the navigation bar.
        DockStyle.WIDE -> GlassSurface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            borderHighlightWidth = 1.2.dp,
        ) { Box(Modifier.navigationBarsPadding()) { slots() } }
        DockStyle.CLEAR -> Box(modifier.padding(horizontal = 12.dp).sheetWidth()) { slots() }
    }
}
