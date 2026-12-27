package com.liquidglass.code

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** Shows the content inside a circle that grows from [origin] until it covers the whole area. */
fun Modifier.circleReveal(progress: () -> Float, origin: () -> Offset): Modifier {
    val path = Path()
    return drawWithContent {
        val p = progress()
        if (p >= 1f) {
            drawContent()
            return@drawWithContent
        }
        val from = origin().takeIf { it != Offset.Unspecified } ?: size.center
        val farthest = Offset(max(from.x, size.width - from.x), max(from.y, size.height - from.y)).getDistance()
        val radius = farthest * p
        path.reset()
        path.addOval(Rect(from, radius))
        clipPath(path) { this@drawWithContent.drawContent() }
        drawCircle(Color.White.copy(alpha = 0.55f * (1f - p)), radius, from, style = Stroke(2.dp.toPx()))
    }
}

/** Content scrolling under the bars above and below it dissolves instead of being cut off. */
fun Modifier.fadingEdges(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val from = top.toPx() / size.height
        val to = 1f - bottom.toPx() / size.height
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, from to Color.Black, to to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
