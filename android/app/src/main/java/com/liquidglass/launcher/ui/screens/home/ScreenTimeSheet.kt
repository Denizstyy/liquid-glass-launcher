package com.liquidglass.launcher.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.apps.ScreenTime
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.GlassSegmentedControl
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.TurkishLocale
import java.time.LocalDate
import java.time.format.TextStyle

/** The last seven days, today last. [apps] are the ones used most in them, with today's time of each. */
@Immutable
data class ScreenWeek(val days: List<Pair<LocalDate, Long>> = emptyList(), val apps: List<Pair<AppInfo, Long>> = emptyList())

/** [limits] are minutes a day by app key; [onPhonePage] null where the phone has no page of its own. */
@Composable
fun ScreenTimeSheet(week: ScreenWeek?, limits: Map<String, Int>, onLimit: (AppInfo, Int) -> Unit, onPhonePage: (() -> Unit)?, onUnused: () -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    var open by remember { mutableStateOf<String?>(null) }
    GlassAlert(onDismiss) {
        Text("Ekran süresi", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        if (week == null) {
            Text("Bakılıyor…", style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent)
        } else {
            Bars(week.days)
            if (week.apps.isEmpty()) {
                Text("Son bir haftada bir uygulama açılmamış görünüyor", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
            } else {
                Text("Uygulamaya dokunup günlük sınır koy; dolunca açmadan önce sorarım", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                items(week.apps, key = { it.first.key }) { (app, today) ->
                    val limit = limits[app.key] ?: 0
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Günlük sınır") { open = if (open == app.key) null else app.key }
                                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIconImage(app, 28.dp)
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (limit > 0) Text("Sınır ${ScreenTime.written(limit * 60_000L)}", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent)
                            }
                            Text(ScreenTime.written(today), style = MaterialTheme.typography.bodyMedium, color = if (limit > 0 && today >= limit * 60_000L) MaterialTheme.colorScheme.error else style.content)
                        }
                        if (open == app.key) {
                            // One that came from elsewhere stays to be seen.
                            val choices = remember(limit) { (LIMITS + limit).distinct().sorted() }
                            GlassSegmentedControl(
                                options = choices.map { if (it == 0) "Yok" else ScreenTime.written(it * 60_000L) },
                                selectedIndex = choices.indexOf(limit),
                                onSelect = { onLimit(app, choices[it]) },
                            )
                        }
                    }
                }
            }
        }
        GlassPillButton(onClick = onUnused, text = "Açmadığın uygulamalar", modifier = Modifier.fillMaxWidth())
        if (onPhonePage != null) GlassPillButton(onClick = onPhonePage, text = "Telefonun kendi sayfası", modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

/** Minutes a day; 0 is none. */
private val LIMITS = listOf(0, 15, 30, 60, 120)

@Composable
private fun Bars(days: List<Pair<LocalDate, Long>>) {
    val style = LocalGlassStyle.current
    val most = days.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: return
    val today = days.last()
    val known = days.dropLast(1).filter { it.second > 0 }
    Text("Bugün ${ScreenTime.written(today.second)}", style = MaterialTheme.typography.titleLarge, color = style.content)
    if (known.isNotEmpty()) {
        Text("Önceki günlerde ortalama ${ScreenTime.written(known.sumOf { it.second } / known.size)}", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { (day, time) ->
            val spoken = "${day.dayOfWeek.getDisplayName(TextStyle.FULL, TurkishLocale)}: ${ScreenTime.written(time)}"
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(72.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier.fillMaxWidth().fillMaxHeight((time.toFloat() / most).coerceAtLeast(0.03f)).clip(RoundedCornerShape(6.dp))
                            .background(if (day == today.first) style.accent else style.accent.copy(alpha = 0.45f)),
                    )
                }
                Text(DAY_LETTERS[day.dayOfWeek.value - 1], style = MaterialTheme.typography.labelSmall, color = style.secondaryContent, maxLines = 1, softWrap = false)
            }
        }
    }
}
