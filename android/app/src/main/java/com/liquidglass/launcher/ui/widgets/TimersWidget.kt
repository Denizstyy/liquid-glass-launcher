package com.liquidglass.launcher.ui.widgets

import androidx.compose.ui.platform.LocalDensity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.data.search.DirectAction
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** In minutes; a small widget shows as many of the first as fit, in the order of their length. */
private val TIMERS = listOf(5, 10, 25, 45, 15, 60, 30, 90)

internal fun timersFor(places: Int): List<Int> = TIMERS.take(places).sorted()

/** Lengths to set the clock app's timer to with one tap. It keeps the time and rings, not the launcher. */
@Composable
internal fun TimersWidget(modifier: Modifier) {
    val style = LocalGlassStyle.current
    val context = LocalContext.current
    val works = LocalControlsWork.current
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
            val titled = maxHeight >= 88.dp
            val height = maxHeight - if (titled) headingHeight() else 0.dp
            val (columns, rows) = controlGrid(maxWidth.value, height.value, TIMERS.size)
            val button = minOf(maxWidth / columns - 8.dp, height / rows - 6.dp).coerceIn(30.dp, 58.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                if (titled) {
                    Text(
                        if (this@BoxWithConstraints.maxWidth < 170.dp * LocalDensity.current.fontScale) "Dakika" else "Zamanlayıcı · dakika",
                        color = style.accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                timersFor(columns * rows).chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { minutes ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .size(button)
                                        .pressBounce(0.88f)
                                        .clip(CircleShape)
                                        .background(style.content.copy(alpha = 0.14f))
                                        .semantics { contentDescription = "$minutes dakikalık zamanlayıcı" }
                                        .glassTapTarget { if (works) start(context, minutes) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText(
                                        "$minutes",
                                        style = MaterialTheme.typography.titleMedium.copy(color = style.content, fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 20.sp),
                                        modifier = Modifier.padding(4.dp),
                                    )
                                }
                            }
                        }
                        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun start(context: Context, minutes: Int) {
    val timer = DirectAction.Timer(minutes * 60)
    try {
        context.startActivity(timer.intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, timer.failure, Toast.LENGTH_SHORT).show()
    } catch (e: SecurityException) {
        Toast.makeText(context, timer.failure, Toast.LENGTH_SHORT).show()
    }
}
