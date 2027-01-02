package com.liquidglass.launcher.ui.widgets

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.registerSystemReceiver
import com.liquidglass.launcher.data.unregisterSystemReceiver
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val WidgetShape = RoundedCornerShape(26.dp)
internal val TurkishLocale: Locale = Locale.forLanguageTag("tr-TR")

/** Dispatches a built-in widget item to its glass implementation. */
@Composable
fun BuiltInGlassWidget(item: HomeItem.BuiltInWidget, onOpenSearch: () -> Unit, modifier: Modifier = Modifier) {
    when (item.type) {
        BuiltInWidgetType.CLOCK_DATE -> ClockDateWidget(modifier)
        BuiltInWidgetType.BATTERY_SEARCH -> BatterySearchWidget(onOpenSearch, modifier)
        BuiltInWidgetType.MEDIA -> MediaHomeWidget(modifier)
        BuiltInWidgetType.CALENDAR -> CalendarWidget(modifier)
        BuiltInWidgetType.WORLD_CLOCK -> WorldClockWidget(modifier)
        BuiltInWidgetType.NOTE -> NoteWidget(item.text, modifier)
        BuiltInWidgetType.PHOTO -> PhotoWidget(item.text, modifier)
        BuiltInWidgetType.COUNTDOWN -> CountdownWidget(item.text, item.day, modifier)
        BuiltInWidgetType.PHONE_STATE -> PhoneStateWidget(modifier)
        BuiltInWidgetType.HABITS -> HabitsWidget(item.id, item.text, modifier)
        BuiltInWidgetType.PEOPLE -> PeopleWidget(item.id, item.text, modifier)
        BuiltInWidgetType.TODO -> TodoWidget(item.id, item.text, modifier)
        BuiltInWidgetType.SUGGESTIONS -> SuggestionsWidget(modifier)
        BuiltInWidgetType.TODAY -> TodayWidget(modifier)
        BuiltInWidgetType.STUDY -> StudyWidget(modifier)
        BuiltInWidgetType.TIMERS -> TimersWidget(modifier)
        BuiltInWidgetType.CONTROLS -> ControlsWidget(modifier)
        BuiltInWidgetType.TIMETABLE -> TimetableWidget(item.text, modifier)
        BuiltInWidgetType.SCREEN_TIME -> ScreenTimeWidget(modifier)
        BuiltInWidgetType.CARDS -> CardsWidget(item.text, modifier)
        BuiltInWidgetType.MARKS -> MarksWidget(item.text, modifier)
    }
}

/* ------------------------------------------------------------------ clock */

/** Current wall time; ticks on minute boundaries and on time/zone changes. */
@Composable
internal fun rememberWallClock(): Long {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var zoneTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_TIMEZONE_CHANGED) {
                    TimeZone.setDefault(null)
                }
                now = System.currentTimeMillis()
                zoneTick++
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
        }
        context.registerSystemReceiver(receiver, filter)
        onDispose { context.unregisterSystemReceiver(receiver) }
    }
    LaunchedEffect(zoneTick) {
        while (true) {
            val current = System.currentTimeMillis()
            now = current
            delay(60_000L - current % 60_000L + 50L)
        }
    }
    return now
}

@Composable
private fun ClockDateWidget(modifier: Modifier) {
    val context = LocalContext.current
    val style = LocalGlassStyle.current
    val now = rememberWallClock()
    val is24h = remember(now) { DateFormat.is24HourFormat(context) }
    val time = remember(now, is24h) {
        SimpleDateFormat(if (is24h) "HH:mm" else "h:mm", TurkishLocale).format(Date(now))
    }
    val amPm = remember(now, is24h) { if (is24h) null else SimpleDateFormat("a", TurkishLocale).format(Date(now)) }
    val dayName = remember(now) { SimpleDateFormat("EEEE", TurkishLocale).format(Date(now)).replaceFirstChar { it.titlecase(TurkishLocale) } }
    val dateText = remember(now) { SimpleDateFormat("d MMMM yyyy", TurkishLocale).format(Date(now)) }

    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
            val compact = maxWidth < 220.dp
            // The widget has a fixed place on the grid, so its clock follows that and not the font size.
            val roomForTime = if (compact) maxWidth.value - (if (amPm != null) 26f else 0f) else maxWidth.value * 0.58f / LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
            val fitting = roomForTime / 2.6f
            val byHeight = if (compact) (maxHeight.value * 0.36f).coerceIn(26f, 48f) else (maxHeight.value * 0.5f).coerceIn(34f, 72f).coerceAtMost(maxHeight.value / 1.25f)
            // On a phone held sideways the rows are low.
            val roomForDate = maxHeight >= 46.dp * LocalDensity.current.fontScale
            val timeSize = with(LocalDensity.current) { minOf(byHeight, fitting).dp.toSp() }
            if (compact) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    Text(dayName, color = style.accent, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row {
                        Text(time, color = style.content, fontSize = timeSize, lineHeight = timeSize * 1.2f, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
                        if (amPm != null) Text(" $amPm", color = style.secondaryContent, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
                    }
                    // The year goes first where there is little room.
                    val date = if (this@BoxWithConstraints.maxWidth < 100.dp * LocalDensity.current.fontScale) dateText.substringBeforeLast(' ') else dateText
                    Text(date, color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row {
                        Text(time, color = style.content, fontSize = timeSize, lineHeight = timeSize * 1.2f, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
                        if (amPm != null) Text(" $amPm", color = style.secondaryContent, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
                    }
                    Column(Modifier.weight(1f).padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                        Text(dayName, color = style.accent, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (roomForDate) Text(dateText, color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, maxLines = 2)
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- battery */

@Immutable
internal data class BatteryStatus(val percent: Int, val charging: Boolean, val known: Boolean)

@Composable
internal fun rememberBatteryStatus(): BatteryStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(BatteryStatus(0, charging = false, known = false)) }
    DisposableEffect(context) {
        fun parse(intent: Intent?): BatteryStatus? {
            intent ?: return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return null
            val state = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            val charging = state == BatteryManager.BATTERY_STATUS_CHARGING || state == BatteryManager.BATTERY_STATUS_FULL
            return BatteryStatus((level * 100f / scale).toInt().coerceIn(0, 100), charging, known = true)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                parse(intent)?.let { status = it }
            }
        }
        val sticky = context.registerSystemReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        parse(sticky)?.let { status = it }
        onDispose { context.unregisterSystemReceiver(receiver) }
    }
    return status
}

@Composable
private fun BatterySearchWidget(onOpenSearch: () -> Unit, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val battery = rememberBatteryStatus()
    val ringColor = when {
        battery.charging -> GlassColors.SystemGreen
        battery.percent <= 15 -> GlassColors.SystemRed
        battery.percent <= 30 -> GlassColors.SystemOrange
        else -> style.content
    }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
            val compact = maxWidth < 220.dp
            val ringSize = (if (compact) minOf(maxWidth, maxHeight) * 0.62f else maxHeight).coerceAtMost(110.dp)
            val ring: @Composable () -> Unit = {
                Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
                    BatteryRing(battery.percent / 100f, ringColor, style.content.copy(alpha = 0.18f), Modifier.fillMaxSize())
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (battery.charging) GlassGlyph(Glyph.Bolt, GlassColors.SystemGreen, size = 14.dp)
                        Text(
                            text = if (battery.known) "%${battery.percent}" else "—",
                            color = style.content,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            val searchPill: @Composable (Modifier) -> Unit = { m ->
                GlassSurface(
                    modifier = m,
                    shape = RoundedCornerShape(50),
                    onClick = onOpenSearch,
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassGlyph(Glyph.Search, style.secondaryContent, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Ara", color = style.secondaryContent, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    }
                }
            }
            if (compact) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                    ring()
                    searchPill(Modifier.fillMaxWidth().padding(top = 8.dp).height(38.dp))
                }
            } else {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    ring()
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                        Text(
                            text = when {
                                !battery.known -> "Pil durumu alınamadı"
                                battery.charging && battery.percent >= 100 -> "Tam dolu"
                                battery.charging -> "Şarj oluyor"
                                battery.percent <= 15 -> "Pil zayıf"
                                else -> "Pil"
                            },
                            color = style.content,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        searchPill(Modifier.fillMaxWidth().height(42.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryRing(
    fraction: Float,
    color: androidx.compose.ui.graphics.Color,
    track: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.1f
        val arcSize = Size(size.minDimension - stroke, size.minDimension - stroke)
        val topLeft = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f)
        drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * fraction.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}
