package com.liquidglass.launcher.ui.glass

import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.liquidglass.launcher.model.IconShape

/** Corner of the square, and of the drop's point, as a part of the icon's side. */
private const val SMALL_CORNER = 0.12f

/** The mask of an icon [size] pixels wide. */
fun IconShape.iconPath(size: Float): Path {
    val round = size / 2f
    val small = size * SMALL_CORNER
    return when (this) {
        IconShape.SQUIRCLE -> SquirclePaths.create(size, size)
        IconShape.CIRCLE -> roundedPath(size, round, round)
        IconShape.SQUARE -> roundedPath(size, small, small)
        IconShape.TEARDROP -> roundedPath(size, round, small)
    }
}

/** [point] is the radius of the bottom right corner, [others] of the rest. */
private fun roundedPath(size: Float, others: Float, point: Float) = Path().apply {
    val radii = floatArrayOf(others, others, others, others, point, point, others, others)
    addRoundRect(RectF(0f, 0f, size, size), radii, Path.Direction.CW)
}

private val Squircle = SquircleShape()
private val Square = RoundedCornerShape((SMALL_CORNER * 100).toInt())

/** Not a RoundedCornerShape: the glass shader would light it as a full circle, and flood the point. */
private object Teardrop : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(IconShape.TEARDROP.iconPath(size.minDimension).asComposePath())
}

/** The same outline as [iconPath], for glass tiles and placeholders. */
val IconShape.outline: Shape
    get() = when (this) {
        IconShape.SQUIRCLE -> Squircle
        IconShape.CIRCLE -> CircleShape
        IconShape.SQUARE -> Square
        IconShape.TEARDROP -> Teardrop
    }
