package com.liquidglass.launcher.ui.components

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed

/** Result of a single press on a launcher item. */
sealed interface PressOutcome {
    data object Tap : PressOutcome
    data object LongPress : PressOutcome
    /** Finger moved past touch slop while dragging is allowed (jiggle mode). */
    data class DragStart(val position: Offset) : PressOutcome
    /** Scroll took over, pointer left, or the gesture was consumed elsewhere. */
    data object Cancel : PressOutcome
}

/**
 * Waits after [down] until the press resolves. Movement beyond touch slop cancels the press
 * (letting the pager or spotlight gesture take over) unless [allowDragStart] is set, in which
 * case the change is consumed and [PressOutcome.DragStart] is returned. Consumption by a parent
 * in the final pass also cancels, mirroring Compose's own tap detector.
 */
suspend fun AwaitPointerEventScope.awaitPressOutcome(
    down: PointerInputChange,
    allowDragStart: Boolean,
    longPressEnabled: Boolean,
    pass: PointerEventPass = PointerEventPass.Main,
    onMove: (Offset) -> Unit = {},
): PressOutcome {
    // In the Initial pass children have not seen the event yet, so consumption is meaningless.
    val checkConsumption = pass != PointerEventPass.Initial
    val slop = viewConfiguration.touchSlop
    val timeout = if (longPressEnabled) viewConfiguration.longPressTimeoutMillis else Long.MAX_VALUE
    var outcome: PressOutcome? = null
    withTimeoutOrNull(timeout) {
        while (true) {
            val event = awaitPointerEvent(pass)
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                outcome = PressOutcome.Cancel
                break
            }
            if (change.changedToUpIgnoreConsumed()) {
                outcome = if (checkConsumption && change.isConsumed) {
                    PressOutcome.Cancel
                } else {
                    // Consumed before the view underneath has seen it, the release would reach it as a cancel.
                    if (checkConsumption) change.consume()
                    PressOutcome.Tap
                }
                break
            }
            if (checkConsumption && change.isConsumed) {
                outcome = PressOutcome.Cancel
                break
            }
            onMove(change.position)
            if ((change.position - down.position).getDistance() > slop) {
                outcome = if (allowDragStart) {
                    change.consume()
                    PressOutcome.DragStart(change.position)
                } else {
                    PressOutcome.Cancel
                }
                break
            }
            if (checkConsumption) {
                val finalPass = awaitPointerEvent(PointerEventPass.Final)
                if (finalPass.changes.any { it.id == down.id && it.isConsumed }) {
                    outcome = PressOutcome.Cancel
                    break
                }
            }
        }
    }
    return outcome ?: PressOutcome.LongPress
}

/** Tells when a tap is the second of two quick ones at about the same spot. */
class DoubleTapDetector(private val timeoutMs: Long, private val slopPx: Float) {
    private var last: Pair<Long, Offset>? = null

    /** A tap that went down at [downMs] and up at [upMs]; true when it completes a double tap. */
    fun tap(downMs: Long, upMs: Long, position: Offset): Boolean {
        val first = last
        val second = first != null && downMs - first.first <= timeoutMs && (position - first.second).getDistance() <= slopPx
        // A third tap starts over instead of counting as another pair.
        last = if (second) null else upMs to position
        return second
    }

    fun reset() {
        last = null
    }
}

/** Everything the drag layer needs to take over a pointer from an item. */
@Immutable
data class DragStartInfo(
    val rootPosition: Offset,
    val grabOffset: Offset,
    val itemSize: IntSize,
    val pointerId: PointerId,
)

/**
 * Tap / long-press / edit-mode drag detection for launcher items (icons, folders, widgets).
 * Long press always hands the item to the drag layer, which tells a hold from a drag; in edit
 * mode a drag starts as soon as the finger passes touch slop. Use [pass] = Initial for hosts whose
 * children consume events themselves (Android widget views), or [overButtons] when they are
 * buttons that only take the tap. Screen readers open the item without a touch unless [opens] is
 * false, for items whose content has its own controls; [onMenu] is what holding the item does there.
 */
@Composable
fun Modifier.launcherItemGestures(
    key: Any?,
    allowDragStart: () -> Boolean,
    onTap: (Rect?) -> Unit,
    onDragStart: (DragStartInfo) -> Unit,
    pass: PointerEventPass = PointerEventPass.Main,
    enabled: Boolean = true,
    opens: Boolean = true,
    onMenu: (() -> Unit)? = null,
    overButtons: Boolean = false,
    /** What a tap does, for screen readers. */
    tapLabel: String = "Aç",
): Modifier {
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val currentTap by rememberUpdatedState(onTap)
    val currentDrag by rememberUpdatedState(onDragStart)
    val currentMenu by rememberUpdatedState(onMenu)
    val currentAllow by rememberUpdatedState(allowDragStart)
    val haptics = LocalHapticFeedback.current
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .then(
            if (enabled && opens) {
                Modifier.semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick(tapLabel) {
                        currentTap(coordinates[0]?.takeIf { it.isAttached }?.boundsInWindow())
                        true
                    }
                    if (onMenu != null) onLongClick("Menüyü aç") { currentMenu?.invoke(); true }
                }
            } else {
                Modifier
            },
        )
        .pointerInput(key, pass, enabled, overButtons) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = pass != PointerEventPass.Initial && !overButtons, pass = pass)
                val outcome = awaitPressOutcome(
                    down = down,
                    allowDragStart = currentAllow(),
                    longPressEnabled = true,
                    pass = pass,
                )
                val coords = coordinates[0]?.takeIf { it.isAttached }
                fun start(position: Offset) {
                    if (coords == null) return
                    currentDrag(
                        DragStartInfo(
                            rootPosition = coords.localToRoot(position),
                            grabOffset = down.position,
                            itemSize = coords.size,
                            pointerId = down.id,
                        ),
                    )
                }
                when (outcome) {
                    PressOutcome.Tap -> currentTap(coords?.boundsInWindow())
                    PressOutcome.LongPress -> {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        start(down.position)
                    }
                    is PressOutcome.DragStart -> start(outcome.position)
                    PressOutcome.Cancel -> Unit
                }
            }
        }
}
