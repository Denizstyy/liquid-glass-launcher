package com.liquidglass.launcher.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle

/** The day's lessons with the one that is on; after the last one, those of the next day. */
@Composable
internal fun TimetableWidget(text: String, modifier: Modifier) {
    val now = rememberWallClock()
    val time = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()) }
    TimetableCard(text, time, modifier)
}

/** What stands beside the day's name: what is left of the lesson, or until the next one. */
internal fun lessonStatus(text: String, day: DayOfWeek, now: ZonedDateTime): String {
    if (day != now.dayOfWeek) return if (day == now.dayOfWeek.plus(1)) "yarın" else ""
    val minute = now.hour * 60 + now.minute
    val lessons = Timetable.lessons(text, day)
    val on = lessons.indices.lastOrNull { i -> lessons[i].start?.let { it <= minute } == true && (Timetable.endOf(lessons, i) ?: 0) > minute }
    fun length(minutes: Int) = if (minutes < 60) "$minutes dk" else "${minutes / 60} sa" + if (minutes % 60 == 0) "" else " ${minutes % 60} dk"
    if (on != null) return "bitmesine ${length(Timetable.endOf(lessons, on)!! - minute)}"
    val next = lessons.firstOrNull { it.start != null && it.start > minute } ?: return ""
    return "başlamasına ${length(next.start!! - minute)}"
}

@Composable
internal fun TimetableCard(text: String, time: ZonedDateTime, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val minute = time.hour * 60 + time.minute
    val day = remember(text, time) { Timetable.shownDay(text, time.dayOfWeek, minute) }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (day == null) {
                Text("Ders programını yazmak için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            // The same day a week from now has not begun.
            val lessons = remember(text, day) { Timetable.lessons(text, day) }
            val isToday = day == time.dayOfWeek && lessons.indices.any { i -> (Timetable.endOf(lessons, i) ?: Int.MAX_VALUE) > minute }
            val row = maxOf(24.dp, with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() } * 1.5f)
            val top = headingHeight()
            val heading = maxHeight >= row * 2 + top
            val room = ((maxHeight - if (heading) top else 0.dp) / row).toInt().coerceAtLeast(1)
            fun isOver(index: Int) = isToday && (Timetable.endOf(lessons, index) ?: Int.MAX_VALUE) <= minute
            // Those that are over make way when there is no room for all.
            val first = lessons.indices.firstOrNull { !isOver(it) } ?: 0
            val from = minOf(first, (lessons.size - room).coerceAtLeast(0))
            Column(Modifier.fillMaxSize()) {
                if (heading) {
                    Row(Modifier.fillMaxWidth().height(top).semantics(mergeDescendants = true) {}) {
                        Text(
                            day.getDisplayName(TextStyle.FULL, TurkishLocale).replaceFirstChar { it.titlecase(TurkishLocale) },
                            color = style.accent,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (this@BoxWithConstraints.maxWidth >= maxOf(200.dp, 150.dp * LocalDensity.current.fontScale) && (isToday || day != time.dayOfWeek)) {
                            Text(lessonStatus(text, day, time), color = style.secondaryContent, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                lessons.withIndex().drop(from).take(room).forEach { (index, lesson) ->
                    val on = isToday && lesson.start != null && lesson.start <= minute && !isOver(index)
                    val color = if (isOver(index)) style.secondaryContent else style.content
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(row)
                            .clip(RoundedCornerShape(8.dp))
                            .background(style.accent.copy(alpha = if (on) 0.32f else 0f))
                            .semantics(mergeDescendants = true) { if (on) stateDescription = "Şimdi" }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (lesson.start != null) {
                            Text(Timetable.clock(lesson.start), color = if (on) style.content else style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false)
                            Box(Modifier.padding(start = 10.dp))
                        }
                        Text(
                            lesson.name,
                            color = color,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
