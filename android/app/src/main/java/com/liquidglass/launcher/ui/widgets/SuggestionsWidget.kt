package com.liquidglass.launcher.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.NotificationBadge
import com.liquidglass.launcher.ui.components.opensApp
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.screens.home.LocalNotificationBadges
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** The apps likely wanted now, best first; [on] is false while the user does not want openings remembered. */
@Immutable
data class AppSuggestions(val apps: List<AppInfo> = emptyList(), val on: Boolean = true, val onTap: ((AppInfo, Rect?) -> Unit)? = null)

val LocalAppSuggestions = compositionLocalOf { AppSuggestions() }

/** Apps by the hour of the day; how many depends on the size of the widget. */
@Composable
internal fun SuggestionsWidget(modifier: Modifier) {
    val style = LocalGlassStyle.current
    val shown = LocalAppSuggestions.current
    val counts = LocalNotificationBadges.current
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            if (shown.apps.isEmpty()) {
                Text(
                    if (shown.on) "Uygulama açtıkça, o saatlerde en çok açtıkların burada durur" else "Öneriler için Ayarlar › Arama'dan “Son kullanılan uygulamalar”ı aç",
                    color = style.secondaryContent,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
                return@BoxWithConstraints
            }
            val columns = (maxWidth / 68.dp).toInt().coerceIn(1, 6)
            val needed = (shown.apps.size + columns - 1) / columns
            val rows = (maxHeight / 80.dp).toInt().coerceIn(1, 3).coerceAtMost(needed)
            val place = maxHeight / rows
            // Names only where they leave the icons their size.
            val named = place >= 76.dp
            val icon = minOf(maxWidth / columns - 14.dp, place - if (named) 28.dp else 10.dp).coerceIn(24.dp, 58.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (row in 0 until rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (column in 0 until columns) {
                            val app = shown.apps.getOrNull(row * columns + column)
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (app == null) {
                                    // Keeps its row as high as a full one.
                                    Spacer(Modifier.height(icon))
                                    return@Column
                                }
                                Box(if (shown.onTap == null) Modifier else Modifier.opensApp(app, shown.onTap)) {
                                    AppIconImage(app, icon)
                                    val count = counts[app.packageKey] ?: 0
                                    if (count > 0) NotificationBadge(count, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
                                }
                                if (named) {
                                    Text(
                                        app.label,
                                        color = style.content,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp).clearAndSetSemantics { },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
