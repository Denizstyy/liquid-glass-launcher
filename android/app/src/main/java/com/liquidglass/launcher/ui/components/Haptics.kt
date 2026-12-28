package com.liquidglass.launcher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

private object Still : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/** The phone's vibrations, or none when the user turned them off. */
@Composable
fun hapticsIf(on: Boolean): HapticFeedback = if (on) LocalHapticFeedback.current else Still
