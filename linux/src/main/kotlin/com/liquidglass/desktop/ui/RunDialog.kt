package com.liquidglass.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.state.RunState

/** Alt+F2: runs what is typed. ↑ and ↓ bring back earlier commands. */
@Composable
internal fun RunDialog(run: RunState, actions: LauncherActions) {
    val palette = LocalPalette.current
    val focus = remember { FocusRequester() }
    val field = rememberTextFieldState()
    /** Place in the history; its size is the new line at the end. */
    var place by remember { mutableIntStateOf(run.history.size) }
    var typed by remember { mutableStateOf("") }
    fun walk(by: Int) {
        val next = (place + by).coerceIn(0, run.history.size)
        if (next == place) return
        if (place == run.history.size) typed = field.text.toString()
        place = next
        field.setTextAndPlaceCursorAtEnd(run.history.getOrNull(next) ?: typed)
    }
    // The search field asks for the focus when the window opens; the box takes it back.
    var focused by remember { mutableStateOf(false) }
    var lost by remember { mutableIntStateOf(0) }
    LaunchedEffect(lost) { focus.requestFocus() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.closeRun() },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.widthIn(max = 520.dp).fillMaxWidth(0.8f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(28.dp),
            tintBoost = 0.18f,
        ) {
            Column(Modifier.padding(24.dp)) {
                Text("Komut çalıştır", color = palette.content, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(14.dp))
                BasicTextField(
                    state = field,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = TextStyle(color = palette.content, fontSize = 16.sp, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.content.copy(alpha = 0.08f)).padding(14.dp)
                        .focusRequester(focus).onFocusChanged {
                            if (focused && !it.isFocused) lost++
                            focused = it.isFocused
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> walk(-1)
                                Key.DirectionDown -> walk(1)
                                Key.Enter, Key.NumPadEnter -> actions.runCommand(field.text.toString(), terminal = event.isCtrlPressed)
                                else -> return@onPreviewKeyEvent false
                            }
                            true
                        },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    run.error ?: "Enter: çalıştır · Ctrl+Enter: uçbirimde çalıştır · ↑↓: geçmiş · Esc: kapat",
                    color = if (run.error != null) Color(0xFFFF6B60) else palette.secondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
