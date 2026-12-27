package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/** Ripple-free tap handling (glass provides its own feedback) with button semantics. */
fun Modifier.glassTapTarget(onTap: () -> Unit): Modifier = composed {
    val current by rememberUpdatedState(onTap)
    this
        .semantics(mergeDescendants = true) {
            role = Role.Button
            onClick { current(); true }
        }
        .pointerInput(Unit) { detectTapGestures { current() } }
}
