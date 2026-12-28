package com.liquidglass.launcher.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.apps.AppSearchEngine
import com.liquidglass.launcher.data.apps.IconPackInfo
import com.liquidglass.launcher.data.apps.OwnIcon
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.sheetWidth
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.PickerSearchField
import com.liquidglass.launcher.ui.widgets.consumeTaps
import com.liquidglass.launcher.ui.widgets.detectTapOutside

/** Another icon for one app: a picture of the user's own, or any drawing of an installed icon pack. */
@Composable
fun IconPickerSheet(
    app: AppInfo,
    chosen: OwnIcon?,
    packs: List<IconPackInfo>,
    onPick: (OwnIcon?) -> Unit,
    onPicture: () -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val cache = LocalIconCache.current
    val query = rememberTextFieldState()
    var picked by remember { mutableStateOf((chosen as? OwnIcon.FromPack)?.pack) }
    val pack = packs.firstOrNull { it.packageName == picked } ?: packs.firstOrNull()
    val icons by produceState<List<OwnIcon.FromPack>?>(null, pack, app.key) {
        value = null
        value = pack?.let { cache.packIcons(it.packageName, app) }
    }
    val wanted = AppSearchEngine.normalize(query.text.toString())
    val shown = remember(icons, wanted) { icons.orEmpty().filter { wanted.isEmpty() || wanted in AppSearchEngine.normalize(it.title) } }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .pointerInput(Unit) { detectTapOutside(onDismiss) },
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassSurface(
            modifier = Modifier
                .sheetWidth()
                .statusBarsPadding()
                .padding(top = 48.dp)
                .pointerInput(Unit) { consumeTaps() },
            shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
            pressScaleFactor = 1f,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconImage(app, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("İkonu Değiştir", style = MaterialTheme.typography.titleLarge, color = style.content)
                        Text(app.label, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GlassPillButton(onClick = onDismiss, text = "Kapat")
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPillButton(onClick = onPicture, text = "Fotoğraflardan seç", modifier = Modifier.fillMaxWidth())
                    if (chosen != null) GlassPillButton(onClick = { onPick(null) }, text = "Kendi ikonuna dön", modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.padding(top = 12.dp))
                if (pack == null) {
                    Text(
                        "Play Store'dan bir ikon paketi (Nova ya da ADW uyumlu) yüklersen bütün ikonları burada görünür.",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.secondaryContent,
                        modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 24.dp),
                    )
                    return@Column
                }
                if (packs.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        packs.forEach {
                            GlassPillButton(
                                onClick = { picked = it.packageName },
                                text = it.label,
                                accent = it == pack,
                                modifier = Modifier.semantics { selected = it == pack },
                            )
                        }
                    }
                }
                PickerSearchField(query, "İkon ara", "${pack.label} içinde ara")
                if (shown.isEmpty()) {
                    Text(
                        when {
                            icons == null -> "İkonlar okunuyor…"
                            wanted.isEmpty() -> "Bu paketin ikonları okunamadı"
                            else -> "Eşleşen ikon yok"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = style.secondaryContent,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(68.dp),
                    modifier = Modifier.fillMaxWidth().imePadding(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                ) {
                    items(shown, key = { it.name }) { icon -> PackIcon(icon, icon == chosen) { onPick(icon) } }
                }
            }
        }
    }
}

/** File names of drawings, readable: "google_maps" is "google maps". */
private val OwnIcon.FromPack.title: String get() = name.replace('_', ' ').trim()

@Composable
private fun PackIcon(icon: OwnIcon.FromPack, chosen: Boolean, onClick: () -> Unit) {
    val style = LocalGlassStyle.current
    val cache = LocalIconCache.current
    val epoch by cache.epoch.collectAsState()
    val px = with(LocalDensity.current) { 52.dp.roundToPx() }
    val image by produceState<ImageBitmap?>(null, icon, px, epoch) { value = cache.packIcon(icon, px) }
    // One the pack only names cannot be chosen.
    val shown = image ?: return Spacer(Modifier.size(72.dp))
    Box(
        Modifier
            .size(72.dp)
            .then(if (chosen) Modifier.border(2.dp, style.accent, RoundedCornerShape(20.dp)) else Modifier)
            .glassTapTarget(onClick)
            .semantics { contentDescription = icon.title; selected = chosen },
        contentAlignment = Alignment.Center,
    ) { Image(shown, contentDescription = null, modifier = Modifier.size(52.dp)) }
}
