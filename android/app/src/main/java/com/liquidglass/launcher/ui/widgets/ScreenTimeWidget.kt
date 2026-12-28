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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.liquidglass.launcher.data.apps.ScreenTime
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Today's time on the screen in milliseconds; [allowed] null until it was looked up. [top] are the apps with most of it. */
@Immutable
data class ScreenTimeShown(
    val allowed: Boolean? = null,
    val today: Long = 0,
    val yesterday: Long = 0,
    val top: List<Pair<AppInfo, Long>> = emptyList(),
    val refresh: () -> Unit = {},
)

val LocalScreenTime = compositionLocalOf { ScreenTimeShown() }

@Composable
internal fun ScreenTimeWidget(modifier: Modifier) {
    val style = LocalGlassStyle.current
    val shown = LocalScreenTime.current
    LifecycleResumeEffect(Unit) {
        shown.refresh()
        onPauseOrDispose { }
    }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (shown.allowed == false) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Ekran süresi", color = style.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Kullanım erişimi için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                return@BoxWithConstraints
            }
            val row = maxOf(26.dp, with(LocalDensity.current) { MaterialTheme.typography.bodySmall.fontSize.toDp() } * 1.5f)
            val top = headingHeight()
            val number = with(LocalDensity.current) { MaterialTheme.typography.titleLarge.fontSize.toDp() } * 1.4f
            val wide = maxWidth >= 230.dp * LocalDensity.current.fontScale.coerceAtMost(1.5f)
            val room = ((maxHeight - (if (wide) 0.dp else top + number)) / row).toInt().coerceIn(0, 5)
            val sums: @Composable (Modifier) -> Unit = { place ->
                Column(place) {
                    Text("Ekran süresi", color = style.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(ScreenTime.written(shown.today), color = style.content, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (wide && shown.yesterday > 0) Text("Dün ${ScreenTime.written(shown.yesterday)}", color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val apps: @Composable (Modifier) -> Unit = { place ->
                Column(place) {
                    val most = shown.top.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
                    shown.top.take(room).forEach { (app, time) ->
                        Row(Modifier.fillMaxWidth().height(row).semantics(mergeDescendants = true) { contentDescription = app.label }, verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(app, 18.dp)
                            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Box(Modifier.fillMaxWidth(time.toFloat() / most).height(6.dp).clip(CircleShape).background(style.accent))
                            }
                            Text(ScreenTime.written(time), color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    sums(Modifier.weight(0.42f).padding(end = 8.dp))
                    apps(Modifier.weight(0.58f))
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    sums(Modifier)
                    apps(Modifier)
                }
            }
        }
    }
}
