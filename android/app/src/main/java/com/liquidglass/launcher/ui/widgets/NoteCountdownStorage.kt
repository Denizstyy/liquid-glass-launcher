package com.liquidglass.launcher.ui.widgets

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private val WidgetShape = RoundedCornerShape(26.dp)
private val DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", TurkishLocale)

@Composable
internal fun NoteWidget(text: String, modifier: Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            val line = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
            val fitting = with(LocalDensity.current) { (maxHeight / line.lineHeight.toDp()).toInt().coerceAtLeast(1) }
            if (text.isBlank()) {
                Text("Not yazmak için dokun", color = style.secondaryContent, style = line, modifier = Modifier.align(Alignment.Center))
            } else {
                Text(text, color = style.content, style = line, maxLines = fitting, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The big part and the words after it: "12" and "gün kaldı", or "Bugün" alone. */
fun countdownText(today: LocalDate, day: LocalDate): Pair<String, String> {
    val days = ChronoUnit.DAYS.between(today, day)
    return when {
        days == 0L -> "Bugün" to ""
        days > 0 -> "$days" to "gün kaldı"
        else -> "${abs(days)}" to "gün geçti"
    }
}

@Composable
internal fun CountdownWidget(title: String, epochDay: Long?, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val now = rememberWallClock()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate() }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}) {
            if (epochDay == null) {
                Text("Gün seçmek için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            val day = LocalDate.ofEpochDay(epochDay)
            val (big, words) = countdownText(today, day)
            // Follows the widget's place on the grid and not the font size, like the clock.
            val size = with(LocalDensity.current) { minOf(maxHeight * 0.38f, maxWidth / (big.length * 0.62f + if (words.isEmpty()) 0f else 1.4f)).coerceIn(18.dp, 64.dp).toSp() }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Text(title.ifBlank { "Geri sayım" }, color = style.accent, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    Text(big, color = style.content, fontSize = size, lineHeight = size * 1.15f, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
                    if (words.isNotEmpty()) {
                        Text(" $words", color = style.content, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline())
                    }
                }
                Text(day.format(DAY), color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Bytes in use and in total. */
data class Usage(val used: Long, val total: Long) {
    val fraction: Float get() = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/** "41,2 / 128 GB", counted in thousands as Android's own storage page does. */
fun usageText(usage: Usage): String {
    fun gb(bytes: Long): String {
        val value = bytes / 1e9
        return if (value >= 100) "%.0f".format(TurkishLocale, value) else "%.1f".format(TurkishLocale, value).removeSuffix(",0")
    }
    return "${gb(usage.used)} / ${gb(usage.total)} GB"
}

private fun readStorage(): Usage? = try {
    StatFs(Environment.getDataDirectory().path).run { Usage(totalBytes - availableBytes, totalBytes) }.takeIf { it.total > 0 }
} catch (e: IllegalArgumentException) {
    null
}

private fun readMemory(context: Context): Usage? {
    val info = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info) ?: return null
    return Usage(info.totalMem - info.availMem, info.totalMem).takeIf { it.total > 0 }
}

@Composable
internal fun PhoneStateWidget(modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val now = rememberWallClock()
    val usage by produceState<Pair<Usage?, Usage?>?>(null, now) { value = withContext(Dispatchers.IO) { readStorage() to readMemory(context) } }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            UsageBar("Depolama", usage?.first)
            UsageBar("Bellek", usage?.second)
        }
    }
}

@Composable
private fun UsageBar(name: String, usage: Usage?) {
    val style = LocalGlassStyle.current
    val color = if (usage != null && usage.fraction >= 0.9f) GlassColors.SystemRed else style.accent
    BoxWithConstraints(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        val wide = maxWidth >= 200.dp
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = style.content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val amount = usage?.let { if (wide) usageText(it) else String.format(Locale.ROOT, "%%%d", (it.fraction * 100).toInt()) }
                Text(amount ?: "—", color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false)
            }
            Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)).background(style.content.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(usage?.fraction ?: 0f).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
            }
        }
    }
}
