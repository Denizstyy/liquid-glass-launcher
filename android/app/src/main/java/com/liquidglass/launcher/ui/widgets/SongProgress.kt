package com.liquidglass.launcher.ui.widgets

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.liquidglass.launcher.data.notifications.MediaState
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.delay

/** How far the song is, with the time gone and the time in all. A tap or a drag goes elsewhere in it. */
@Composable
internal fun SongProgress(media: MediaState, onSeek: ((Long) -> Unit)?, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    val owner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media, owner) {
        now = SystemClock.elapsedRealtime()
        // Nothing to redraw while the screen is off or the song stands still.
        if (media.speed != 0f) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    now = SystemClock.elapsedRealtime()
                    delay(1_000)
                }
            }
        }
    }
    // Where the finger holds the song, 0..1; below 0 while it doesn't.
    var held by remember { mutableFloatStateOf(-1f) }
    val position = if (held >= 0f) (held * media.duration).toLong() else media.positionAt(now)
    val seek by rememberUpdatedState(onSeek)
    val duration by rememberUpdatedState(media.duration)
    val canSeek = media.canSeek && onSeek != null
    val rtl = LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val text = MaterialTheme.typography.labelSmall
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(songTime(position), color = style.secondaryContent, style = text, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Canvas(
            Modifier
                .weight(1f)
                .height(20.dp)
                .semantics {
                    contentDescription = "Şarkının neresinde"
                    stateDescription = "${songTime(position)} / ${songTime(media.duration)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(position / media.duration.toFloat(), 0f..1f)
                    if (canSeek) {
                        setProgress { to ->
                            seek?.invoke((to.coerceIn(0f, 1f) * duration).toLong())
                            true
                        }
                    }
                }
                .then(
                    if (!canSeek) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(rtl) {
                                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
                                detectTapGestures { seek?.invoke((at(it.x) * duration).toLong()) }
                            }
                            .pointerInput(rtl) {
                                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
                                detectHorizontalDragGestures(
                                    onDragStart = { held = at(it.x) },
                                    onDragEnd = {
                                        if (held >= 0f) seek?.invoke((held * duration).toLong())
                                        held = -1f
                                    },
                                    onDragCancel = { held = -1f },
                                ) { change, _ ->
                                    change.consume()
                                    held = at(change.position.x)
                                }
                            }
                    },
                ),
        ) {
            val stroke = (if (held >= 0f) 6.dp else 4.dp).toPx()
            val y = size.height / 2
            val from = stroke / 2
            val to = size.width - stroke / 2
            val gone = from + (to - from) * (position / media.duration.toFloat()).coerceIn(0f, 1f)
            fun x(value: Float) = if (rtl) size.width - value else value
            drawLine(style.content.copy(alpha = 0.2f), Offset(x(from), y), Offset(x(to), y), stroke, StrokeCap.Round)
            drawLine(style.content.copy(alpha = 0.85f), Offset(x(from), y), Offset(x(gone), y), stroke, StrokeCap.Round)
        }
        Spacer(Modifier.width(8.dp))
        Text(songTime(media.duration), color = style.secondaryContent, style = text, maxLines = 1)
    }
}

/** 225000 -> "3:45", 3725000 -> "1:02:05". */
internal fun songTime(millis: Long): String {
    val seconds = millis / 1000
    val tail = (seconds % 60).toString().padStart(2, '0')
    return if (seconds < 3600) "${seconds / 60}:$tail" else "${seconds / 3600}:${(seconds / 60 % 60).toString().padStart(2, '0')}:$tail"
}
