package com.liquidglass.launcher.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.WorldCity
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val WidgetShape = RoundedCornerShape(26.dp)

/** Names of [WorldCity] shown by world clock widgets; provided by the home screen. */
val LocalWorldCities = staticCompositionLocalOf { WorldCity.DEFAULT }

/** The month of [today] in weeks from Monday; null for the places before its first and after its last day. */
fun monthWeeks(today: LocalDate): List<List<Int?>> {
    val first = today.withDayOfMonth(1)
    val before = first.dayOfWeek.value - DayOfWeek.MONDAY.value
    val days = List(before) { null } + (1..today.lengthOfMonth()).toList<Int?>()
    return days.chunked(7).map { week -> week + List(7 - week.size) { null } }
}

/** "+2 sa", "−5,5 sa", or "Aynı saat"; with "yarın" or "dün" when the date differs. */
fun zoneDifference(here: ZonedDateTime, there: ZonedDateTime): String {
    val minutes = (there.offset.totalSeconds - here.offset.totalSeconds) / 60
    val difference = when {
        minutes == 0 -> "Aynı saat"
        else -> {
            val hours = abs(minutes) / 60
            val part = when (abs(minutes) % 60) { 0 -> ""; 15 -> ",25"; 30 -> ",5"; else -> ",75" }
            "${if (minutes > 0) "+" else "−"}$hours$part sa"
        }
    }
    return when (ChronoUnit.DAYS.between(here.toLocalDate(), there.toLocalDate())) {
        0L -> difference
        1L -> "$difference, yarın"
        else -> "$difference, dün"
    }
}

private val WEEKDAYS = listOf("P", "S", "Ç", "P", "C", "C", "P")

@Composable
internal fun CalendarWidget(modifier: Modifier) {
    val style = LocalGlassStyle.current
    val now = rememberWallClock()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate() }
    val weeks = remember(today) { monthWeeks(today) }
    val title = remember(today) { today.format(DateTimeFormatter.ofPattern("LLLL yyyy", TurkishLocale)).replaceFirstChar { it.titlecase(TurkishLocale) } }
    val spoken = remember(today) { "Takvim, bugün " + today.format(DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", TurkishLocale)) }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                // Thirty numbers one by one help nobody.
                .clearAndSetSemantics { contentDescription = spoken },
        ) {
            // The title, the weekday letters and the weeks share the height.
            val rowHeight = maxHeight / (weeks.size + 2)
            val text = with(LocalDensity.current) { minOf(rowHeight * 0.62f, maxWidth / 7 * 0.6f).coerceIn(6.dp, 17.dp).toSp() }
            val line = MaterialTheme.typography.bodySmall.copy(fontSize = text, lineHeight = text)
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.height(rowHeight).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                    Text(title, color = style.accent, style = line, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.fillMaxWidth().height(rowHeight)) {
                    WEEKDAYS.forEach { DayCell(it, line, style.secondaryContent, Modifier.weight(1f)) }
                }
                weeks.forEach { week ->
                    Row(Modifier.fillMaxWidth().height(rowHeight)) {
                        week.forEachIndexed { index, day ->
                            val isToday = day == today.dayOfMonth
                            DayCell(
                                text = day?.toString().orEmpty(),
                                style = line,
                                color = if (isToday) Color.White else if (index >= 5) style.secondaryContent else style.content,
                                modifier = Modifier.weight(1f),
                                circle = if (isToday) style.accent else null,
                                circleSize = minOf(rowHeight, this@BoxWithConstraints.maxWidth / 7),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier,
    circle: Color? = null,
    circleSize: Dp = 0.dp,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (circle != null) Box(Modifier.size(circleSize).background(circle, CircleShape))
        Text(text, style = style, color = color, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun WorldClockWidget(modifier: Modifier) {
    val style = LocalGlassStyle.current
    val names = LocalWorldCities.current
    val cities = remember(names) { WorldCity.of(names) }
    val now = rememberWallClock()
    val context = LocalContext.current
    val clock = remember(now) { DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", TurkishLocale) }
    val here = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()) }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (cities.isEmpty()) {
                Text("Şehir seçmek için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
            } else if (maxWidth >= 220.dp && maxHeight >= 96.dp) {
                val face = minOf(maxWidth / cities.size - 14.dp, maxHeight - 58.dp).coerceIn(28.dp, 84.dp)
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    cities.forEach { city ->
                        val there = remember(now, city) { here.withZoneSameInstant(ZoneId.of(city.zone)) }
                        Column(
                            Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            ClockFace(there, Modifier.size(face))
                            Spacer(Modifier.height(1.dp))
                            CityText(city.displayName, style.content, FontWeight.Medium)
                            CityText(there.format(clock), style.content)
                            CityText(zoneDifference(here, there), style.secondaryContent)
                        }
                    }
                }
            } else {
                // Two lines to a city, so a small widget takes as many as stay readable.
                val room = (maxHeight / 36.dp).toInt().coerceAtLeast(1)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                    cities.take(room).forEach { city ->
                        val there = remember(now, city) { here.withZoneSameInstant(ZoneId.of(city.zone)) }
                        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                CityText(city.displayName, style.content, FontWeight.Medium)
                                CityText(zoneDifference(here, there), style.secondaryContent)
                            }
                            Text(there.format(clock), color = style.content, style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CityText(text: String, color: Color, weight: FontWeight = FontWeight.Normal) {
    Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A small analog clock: light by day (6 to 18 there), dark by night. */
@Composable
private fun ClockFace(time: ZonedDateTime, modifier: Modifier) {
    val day = time.hour in 6..17
    val face = if (day) Color.White.copy(alpha = 0.92f) else Color(0xE61C1E26)
    val hands = if (day) Color(0xFF16181D) else Color.White
    val accent = LocalGlassStyle.current.accent
    Canvas(modifier) {
        val r = size.minDimension / 2f
        drawCircle(face, r)
        for (i in 0 until 12) {
            val a = i * PI / 6
            val direction = Offset(sin(a).toFloat(), -cos(a).toFloat())
            drawLine(hands.copy(alpha = 0.45f), center + direction * (r * 0.82f), center + direction * (r * 0.92f), r * 0.04f)
        }
        fun hand(turn: Double, length: Float, width: Float) {
            val a = turn * 2 * PI
            drawLine(hands, center, center + Offset(sin(a).toFloat(), -cos(a).toFloat()) * (r * length), r * width, StrokeCap.Round)
        }
        hand((time.hour % 12 + time.minute / 60.0) / 12, 0.5f, 0.09f)
        hand(time.minute / 60.0, 0.74f, 0.06f)
        drawCircle(accent, r * 0.07f)
    }
}
