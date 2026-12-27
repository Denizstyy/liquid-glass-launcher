package com.liquidglass.desktop.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.liquidglass.desktop.dock.DockGeometry
import com.liquidglass.desktop.model.DockSettings
import kotlinx.coroutines.delay
import java.awt.Rectangle
import kotlin.math.roundToInt

/** How much of a hidden dock stays on screen for the pointer to touch. */
const val DOCK_PEEK = 1

/** A moment to come back after leaving the dock. */
private const val LEAVE_MS = 350L

/**
 * Slides the dock's window past the edge of the screen while [away] and back when [held] (the
 * pointer touches it, or one of its menus is open). Moving the window works the same on X11 and
 * Wayland, and what stays on screen reports the pointer without anything having to poll for it.
 */
@Composable
fun DockSlide(geometry: DockGeometry, dock: DockSettings, away: Boolean, held: Boolean, move: (Rectangle) -> Unit, onShown: () -> Unit) {
    val hidden = remember { Animatable(0f) }
    LaunchedEffect(geometry, away, held) {
        val target = if (away && !held) 1f else 0f
        if (hidden.value != target) {
            delay(if (target == 1f) LEAVE_MS else if (away) dock.showDelayMs.toLong() else 0L)
            if (target == 0f) onShown()
        }
        var last = -1
        fun place() {
            val visible = (geometry.thickness - (geometry.thickness - DOCK_PEEK) * hidden.value).roundToInt()
            if (visible != last) move(geometry.slid(visible))
            last = visible
        }
        hidden.animateTo(target, tween(dock.animationMs, easing = FastOutSlowInEasing)) { place() }
        place()
    }
}
