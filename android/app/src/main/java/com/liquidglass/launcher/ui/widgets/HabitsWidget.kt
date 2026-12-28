package com.liquidglass.launcher.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.Habits
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import java.time.Instant
import java.time.ZoneId

/** What to do every day: a tap on one ticks it off for today, one anywhere else opens the list. */
@Composable
internal fun HabitsWidget(id: String, text: String, modifier: Modifier) {
    val now = rememberWallClock()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
    val style = LocalGlassStyle.current
    val change = LocalWidgetText.current
    val habits = remember(text) { Habits.parse(text) }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (habits.isEmpty()) {
                Text("Alışkanlıklarını yazmak için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            val row = maxOf(32.dp, with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() } * 1.4f + 8.dp)
            val heading = maxHeight >= row * 3
            val top = headingHeight()
            val room = ((maxHeight - if (heading) top else 0.dp) / row).toInt().coerceAtLeast(1)
            val week = maxWidth >= 230.dp
            // Beside large letters the name needs all of a small widget.
            val counted = week || maxWidth >= 120.dp * LocalDensity.current.fontScale
            Column(Modifier.fillMaxSize()) {
                if (heading) {
                    val done = habits.count { today in it.days }
                    val hidden = habits.size - room
                    Text(
                        (if (done == habits.size) "Bugün hepsi tamam" else "Bugün $done / ${habits.size}") + if (hidden > 0 && counted) " · $hidden tane daha" else "",
                        color = style.accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.height(top),
                    )
                }
                habits.take(room).forEachIndexed { index, habit ->
                    val done = today in habit.days
                    val streak = habit.streak(today)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier
                                .weight(1f)
                                .height(row)
                                .semantics { toggleableState = if (done) ToggleableState.On else ToggleableState.Off }
                                .glassTapTarget { change(id, Habits.toggled(text, index, today)) }
                                .semantics { role = Role.Checkbox },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(20.dp).clip(CircleShape).then(if (done) Modifier.background(style.accent) else Modifier.border(1.5.dp, style.secondaryContent, CircleShape)),
                                contentAlignment = Alignment.Center,
                            ) { if (done) GlassGlyph(Glyph.Check, Color.White, size = 11.dp) }
                            Text(
                                habit.name,
                                color = style.content,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp),
                            )
                        }
                        if (week) {
                            // The last seven days, today at the end.
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                (6L downTo 0L).forEach { ago ->
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (today - ago in habit.days) style.accent else style.content.copy(alpha = 0.18f)))
                                }
                            }
                        }
                        if (week || counted && streak > 0) {
                            Text(
                                if (streak > 0) "$streak gün" else "",
                                color = style.secondaryContent,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                // As wide in every row, so that the days stand under each other.
                                modifier = Modifier.padding(start = 8.dp).widthIn(min = if (week) 44.dp else 0.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
