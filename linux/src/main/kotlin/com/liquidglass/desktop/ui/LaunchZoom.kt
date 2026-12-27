package com.liquidglass.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.MotionLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A launched app's icon grows out of its place and fades, as in GNOME's dash and app grid. */
class LaunchZoom(private val scope: CoroutineScope, private val level: () -> MotionLevel) {
    internal var target by mutableStateOf<Pair<DesktopApp, Rect>?>(null)
        private set
    internal val progress = Animatable(0f)

    fun start(app: DesktopApp, from: Rect) {
        if (level() == MotionLevel.REDUCED || from.isEmpty) return
        scope.launch {
            progress.snapTo(0f)
            target = app to from
            progress.animateTo(1f, glide(level(), Timing.LAUNCH))
            target = null
        }
    }
}

/** Null where nothing draws the zoom, e.g. on the desktop. */
val LocalLaunchZoom = staticCompositionLocalOf<LaunchZoom?> { null }

@Composable
fun rememberLaunchZoom(motion: MotionLevel): LaunchZoom {
    val scope = rememberCoroutineScope()
    val level by rememberUpdatedState(motion)
    return remember { LaunchZoom(scope) { level } }
}

/** Put [origin] on the icon and call [start] on a click. */
class ZoomingLaunch(val origin: Modifier, val start: () -> Unit)

@Composable
fun launchWithZoom(app: DesktopApp, onLaunch: () -> Unit): ZoomingLaunch {
    val zoom = LocalLaunchZoom.current
    val launch by rememberUpdatedState(onLaunch)
    return remember(app, zoom) {
        var place: LayoutCoordinates? = null
        ZoomingLaunch(
            origin = Modifier.onGloballyPositioned { place = it },
            start = {
                place?.takeIf { it.isAttached }?.let { zoom?.start(app, it.boundsInRoot()) }
                launch()
            },
        )
    }
}

/** Draws the growing icon over everything else. */
@Composable
fun LaunchZoomLayer(zoom: LaunchZoom) {
    val (app, from) = zoom.target ?: return
    val size = with(LocalDensity.current) { from.width.toDp() }
    Box(
        Modifier.offset { from.topLeft.round().let { IntOffset(it.x, it.y) } }.graphicsLayer {
            val p = zoom.progress.value
            alpha = 1f - p
            val sc = 1f + 2f * p
            scaleX = sc
            scaleY = sc
        },
    ) { AppIcon(app, size) }
}

/** Swallows every click before anything underneath sees it. */
fun Modifier.ignoreClicks(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}
