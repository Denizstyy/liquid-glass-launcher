package com.liquidglass.launcher.ui.widgets

import com.liquidglass.launcher.model.Habits
import com.liquidglass.launcher.model.Cards
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.model.TodoList
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.screens.lock.formatAlarm
import com.liquidglass.launcher.ui.screens.lock.rememberNextAlarm
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** The launcher's own widgets that are on the home screen, for the one that sums them up. */
val LocalHomeLists = compositionLocalOf<List<HomeItem.BuiltInWidget>> { emptyList() }

/** One line of the day: [about] is how far away it is; [presses] when it is due today or was before. */
internal data class DayLine(val glyph: Glyph, val text: String, val about: String, val presses: Boolean = false)

private val HEADING = DateTimeFormatter.ofPattern("d MMMM EEEE", TurkishLocale)
private val SHORT_HEADING = DateTimeFormatter.ofPattern("d MMM EEE", TurkishLocale)
private const val SHORT_ABOUT = 6
private const val NEAR_DAYS = 60L

/** The lesson, what is to be done by tomorrow, [alarm], what is left of the daily things and the days counted down to, in that order. */
internal fun dayLines(widgets: List<HomeItem.BuiltInWidget>, now: ZonedDateTime, alarm: String?): List<DayLine> {
    val today = now.toLocalDate()
    fun of(type: BuiltInWidgetType) = widgets.filter { it.type == type }

    val lessons = listOfNotNull(lessonLine(widgets, now))
    val open = of(BuiltInWidgetType.TODO).flatMap { TodoList.parse(it.text) }.filterNot { it.done }
    val todos = TodoList.ordered(open, today).mapNotNull { todo ->
        val (name, day) = TodoList.due(todo.text, today)
        if (day == null || day > today.plusDays(1)) null else DayLine(Glyph.Check, name, TodoList.until(day, today), presses = day <= today)
    }
    val days = of(BuiltInWidgetType.COUNTDOWN).mapNotNull { count ->
        val day = count.day?.let(LocalDate::ofEpochDay)?.takeIf { it >= today && it <= today.plusDays(NEAR_DAYS) } ?: return@mapNotNull null
        day to DayLine(Glyph.Sparkle, count.text.ifBlank { "Geri sayım" }, TodoList.until(day, today))
    }.sortedBy { it.first }.map { it.second }
    val epochDay = today.toEpochDay()
    val cards = of(BuiltInWidgetType.CARDS).sumOf { Cards.due(Cards.parse(it.text), epochDay).size }
    val habits = of(BuiltInWidgetType.HABITS).flatMap { Habits.parse(it.text) }.count { epochDay !in it.days }
    val daily = listOfNotNull(
        if (cards > 0) DayLine(Glyph.List, "Kelime kartları", "$cards kart") else null,
        if (habits > 0) DayLine(Glyph.Check, "Alışkanlıklar", "$habits kaldı") else null,
    )
    return lessons + todos + listOfNotNull(alarm?.let { DayLine(Glyph.Alarm, "Alarm", it) }) + daily + days
}

/** The lesson that is on, or else the next one today. */
internal fun lessonLine(widgets: List<HomeItem.BuiltInWidget>, now: ZonedDateTime): DayLine? =
    widgets.filter { it.type == BuiltInWidgetType.TIMETABLE }.firstNotNullOfOrNull { table ->
        val day = now.dayOfWeek
        val minute = now.hour * 60 + now.minute
        val lesson = Timetable.current(table.text, day, minute)
            ?: Timetable.lessons(table.text, day).firstOrNull { it.start != null && it.start > minute }
        lesson?.let { DayLine(Glyph.List, it.name, lessonStatus(table.text, day, now)) }
    }

/** How many things of the to-do lists are due today or were before. */
internal fun dueCount(widgets: List<HomeItem.BuiltInWidget>, today: LocalDate): Int =
    widgets.filter { it.type == BuiltInWidgetType.TODO }.flatMap { TodoList.parse(it.text) }
        .count { todo -> !todo.done && TodoList.due(todo.text, today).second?.let { it <= today } == true }

/** The day at a glance, put together from the other widgets. */
@Composable
internal fun TodayWidget(modifier: Modifier) {
    val context = LocalContext.current
    val widgets = LocalHomeLists.current
    val now = rememberWallClock()
    val time = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()) }
    // One further away than tomorrow is no news.
    val alarm = rememberNextAlarm()?.takeIf { Instant.ofEpochMilli(it).atZone(time.zone).toLocalDate() <= time.toLocalDate().plusDays(1) }
    TodayCard(time, dayLines(widgets, time, alarm?.let { formatAlarm(context, it, now) }), modifier)
}

@Composable
internal fun TodayCard(time: ZonedDateTime, lines: List<DayLine>, modifier: Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            val row = maxOf(26.dp, with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() } * 1.6f)
            val heading = maxHeight >= row * 2
            val short = maxWidth < 170.dp * LocalDensity.current.fontScale
            val aboutWidth = maxWidth * 0.5f
            val room = ((maxHeight - if (heading) row else 0.dp) / row).toInt().coerceAtLeast(1)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                if (heading) {
                    val hidden = (lines.size - room).coerceAtLeast(0)
                    Row(Modifier.fillMaxWidth().height(row), verticalAlignment = Alignment.CenterVertically) {
                        Text(time.format(if (short) SHORT_HEADING else HEADING), Modifier.weight(1f), color = style.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (hidden > 0) Text("+$hidden", color = style.secondaryContent, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                if (lines.isEmpty()) {
                    Text(
                        "Bugün için bir şey yok. Ders programın, günü olan işlerin, alarmın ve geri sayımların burada toplanır.",
                        color = style.secondaryContent,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (heading) room.coerceAtMost(4) else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                lines.take(room).forEach { line ->
                    Row(Modifier.fillMaxWidth().height(row).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        GlassGlyph(line.glyph, style.secondaryContent, size = 15.dp)
                        Text(
                            line.text,
                            Modifier.weight(1f).padding(horizontal = 10.dp),
                            color = style.content,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // The name comes first where there is little room.
                        if (!short || line.about.length <= SHORT_ABOUT) Text(line.about, color = if (line.presses) GlassColors.SystemOrange else style.secondaryContent, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = aboutWidth))
                    }
                }
            }
        }
    }
}
