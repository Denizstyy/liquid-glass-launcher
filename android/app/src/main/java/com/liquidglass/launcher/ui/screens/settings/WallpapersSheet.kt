package com.liquidglass.launcher.ui.screens.settings

import com.liquidglass.launcher.ui.components.GlassSwitchRow
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.customize.GlassWallpaper
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.screens.home.GlassAlert
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

private const val PREVIEW_W = 60
private const val PREVIEW_H = 104

/** The launcher's own wallpapers. Nothing changes until one is chosen and agreed to: the present one is not kept. */
@Composable
fun WallpapersSheet(onUse: (GlassWallpaper) -> Unit, onDismiss: () -> Unit, daily: Boolean = false, onDaily: (Boolean) -> Unit = {}) {
    val style = LocalGlassStyle.current
    var chosen by rememberSaveable { mutableStateOf<GlassWallpaper?>(null) }
    GlassAlert(onDismiss) {
        Text("Hazır duvar kağıtları", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        GlassWallpaper.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { wallpaper ->
                    val picture = remember(wallpaper) {
                        Bitmap.createBitmap(PREVIEW_W, PREVIEW_H, Bitmap.Config.ARGB_8888).also { wallpaper.draw(Canvas(it), PREVIEW_W, PREVIEW_H) }.asImageBitmap()
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {
                                contentDescription = wallpaper.displayName
                                selected = wallpaper == chosen
                            }
                            .glassTapTarget { chosen = wallpaper },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val shape = RoundedCornerShape(16.dp)
                        Image(
                            picture,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.72f)
                                .clip(shape)
                                .border(if (wallpaper == chosen) 3.dp else 1.dp, if (wallpaper == chosen) style.accent else Color.White.copy(alpha = 0.25f), shape),
                        )
                        Text(wallpaper.displayName, style = MaterialTheme.typography.labelSmall, color = style.content, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        GlassSwitchRow(
            label = "Her gün başka biri",
            subtitle = "Duvar kağıdın her gün bunlardan biriyle değişir",
            checked = daily,
            onCheckedChange = onDaily,
        )
        val pick = chosen
        if (pick != null) {
            Text("Ana ekranda ve kilit ekranında şimdiki duvar kağıdının yerine geçer.", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
            GlassPillButton(onClick = { onUse(pick) }, text = "Duvar kağıdı yap", accent = true, modifier = Modifier.fillMaxWidth())
        }
        GlassPillButton(onClick = onDismiss, text = if (chosen == null) "Kapat" else "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}
