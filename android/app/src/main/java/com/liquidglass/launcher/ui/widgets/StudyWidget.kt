package com.liquidglass.launcher.ui.widgets

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.StudyTime
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.delay

/** Until when there is work to do (0 for none), how many apps ask first meanwhile, and what the buttons do. */
@Immutable
data class Study(val until: Long = 0, val apps: Int = 0, val onStart: (minutes: Int) -> Unit = {}, val onStop: () -> Unit = {}, val onApps: () -> Unit = {}, val studied: Map<Long, Int> = emptyMap())

val LocalStudy = compositionLocalOf { Study() }

/** Some time to work in: the clock app rings at its end, and until then the apps of the focus mode ask before they open. */
@Composable
internal fun StudyWidget(modifier: Modifier) {
    val style = LocalGlassStyle.current
    val study = LocalStudy.current
    val works = LocalControlsWork.current
    var left by remember(study.until) { mutableIntStateOf(StudyTime.minutesLeft(study.until, System.currentTimeMillis())) }
    LaunchedEffect(study.until) {
        while (left > 0) {
            // Until the number changes.
            delay((study.until - System.currentTimeMillis()).mod(60_000L) + 50L)
            left = StudyTime.minutesLeft(study.until, System.currentTimeMillis())
        }
    }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            val wide = maxWidth >= 210.dp * LocalDensity.current.fontScale
            val roomy = maxWidth >= 120.dp * LocalDensity.current.fontScale
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                val summary = StudyTime.summary(study.studied, left, java.time.LocalDate.now().toEpochDay())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (left > 0) "Çalışıyorsun" else if (summary != null) "Çalışma" else "Çalışma · dakika", color = style.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    summary?.takeIf { wide || roomy && left <= 0 }?.let {
                        // A small one only has room for today.
                        Text(if (wide) it else it.substringBefore(',').substringAfter(' '), Modifier.weight(1f).padding(start = 10.dp), color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                    }
                }
                if (left > 0) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("$left dk", Modifier.weight(1f), color = style.content, style = MaterialTheme.typography.headlineMedium, maxLines = 1, softWrap = false)
                        Box(
                            Modifier
                                .pressBounce(0.92f)
                                .clip(CircleShape)
                                .background(style.content.copy(alpha = 0.14f))
                                .glassTapTarget { if (works) study.onStop() }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text("Bitir", color = style.content, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                    }
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        StudyTime.LENGTHS.forEach { minutes ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .pressBounce(0.88f)
                                        .clip(CircleShape)
                                        .background(style.content.copy(alpha = 0.14f))
                                        .semantics { contentDescription = "$minutes dakika çalış" }
                                        .glassTapTarget { if (works) study.onStart(minutes) },
                                    contentAlignment = Alignment.Center,
                                ) { Text("$minutes", color = style.content, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
                Text(
                    if (study.apps == 0) "Dikkat dağıtanları seç ›" else "${study.apps} uygulama açılmadan sorar",
                    color = style.secondaryContent,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.glassTapTarget { if (works) study.onApps() },
                )
            }
        }
    }
}
