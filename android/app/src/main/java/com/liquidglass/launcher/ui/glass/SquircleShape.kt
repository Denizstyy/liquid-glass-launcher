package com.liquidglass.launcher.ui.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Superellipse geometry |x/a|^n + |y/b|^n = 1. n ≈ 5 closely matches the iOS continuous-corner
 * icon mask. Points are generated in angle space with extra density near the corners.
 */
object SquirclePaths {
    const val DEFAULT_EXPONENT = 5f

    fun create(
        width: Float,
        height: Float,
        exponent: Float = DEFAULT_EXPONENT,
        steps: Int = 160,
    ): android.graphics.Path {
        val path = android.graphics.Path()
        if (width <= 0f || height <= 0f) return path
        val a = width / 2f
        val b = height / 2f
        val power = 2.0 / exponent
        for (i in 0 until steps) {
            val t = 2.0 * PI * i / steps
            val c = cos(t)
            val s = sin(t)
            val x = a + a * sign(c) * abs(c).pow(power)
            val y = b + b * sign(s) * abs(s).pow(power)
            if (i == 0) path.moveTo(x.toFloat(), y.toFloat()) else path.lineTo(x.toFloat(), y.toFloat())
        }
        path.close()
        return path
    }
}

/** Compose [Shape] for the squircle. Caches the last generated outline. */
@Immutable
class SquircleShape(private val exponent: Float = SquirclePaths.DEFAULT_EXPONENT) : Shape {

    private var cachedSize: Size = Size.Unspecified
    private var cachedPath: Path? = null

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cached = cachedPath
        val path = if (cached != null && cachedSize == size) {
            cached
        } else {
            SquirclePaths.create(size.width, size.height, exponent).asComposePath().also {
                cachedPath = it
                cachedSize = size
            }
        }
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is SquircleShape && other.exponent == exponent
    override fun hashCode(): Int = exponent.hashCode()
    override fun toString(): String = "SquircleShape(n=$exponent)"
}
