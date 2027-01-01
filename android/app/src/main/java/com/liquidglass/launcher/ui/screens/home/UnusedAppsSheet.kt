package com.liquidglass.launcher.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.UnusedApp
import com.liquidglass.launcher.model.UnusedApps
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** [unused] is null while it is looked up. Android itself asks before an app goes. */
@Composable
fun UnusedAppsSheet(unused: List<UnusedApp>?, onRemove: (AppInfo) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val now = remember { System.currentTimeMillis() }
    GlassAlert(onDismiss) {
        Text("Açmadığın uygulamalar", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        val total = unused?.sumOf { it.bytes ?: 0 } ?: 0
        Text(
            when {
                unused == null -> "Bakılıyor…"
                unused.isEmpty() -> "Yüklediğin her uygulamayı son ${UnusedApps.DAYS} günde açmışsın"
                else -> (if (total > 0) "Hepsi ${UnusedApps.size(total)} yer tutuyor. " else "") + "Klavye ya da widget gibi açılmadan işe yarayanlar da burada olabilir."
            },
            style = MaterialTheme.typography.bodySmall,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
            items(unused.orEmpty(), key = { it.app.key }) { one ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    AppIconImage(one.app, 32.dp)
                    Column(Modifier.weight(1f)) {
                        Text(one.app.label, style = MaterialTheme.typography.bodyMedium, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(UnusedApps.written(one.last, now), one.bytes?.let(UnusedApps::size)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = style.secondaryContent,
                        )
                    }
                    GlassPillButton(onClick = { onRemove(one.app) }, text = "Kaldır", contentDescription = "${one.app.label}: kaldır")
                }
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}
