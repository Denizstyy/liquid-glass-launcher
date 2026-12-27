package com.liquidglass.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.model.DockAction
import com.liquidglass.desktop.model.DockAppsButton
import com.liquidglass.desktop.model.DockDots
import com.liquidglass.desktop.model.DockHide
import com.liquidglass.desktop.model.DockPosition
import com.liquidglass.desktop.model.DockScroll
import com.liquidglass.desktop.model.DockSettings
import kotlin.math.roundToInt

/** The panel of the desktop session. */
@Composable
internal fun DockSection(dock: DockSettings, update: ((DockSettings) -> DockSettings) -> Unit) {
    Section("Dock") {
        Segmented("Ekrandaki konumu", DockPosition.entries.map { it.displayName }, dock.position.ordinal) { i -> update { it.copy(position = DockPosition.entries[i]) } }
        SwitchRow("Yüzen dock", "İçindekiler kadar uzun ve ortada; kapalıyken kenar boyunca uzanır", dock.floating) { v -> update { it.copy(floating = v) } }
        SliderRow("Simge boyutu", dock.iconSize.toFloat(), DockSettings.MIN_ICON.toFloat()..DockSettings.MAX_ICON.toFloat(), { "${it.roundToInt()} px" }) { v ->
            update { it.copy(iconSize = v.roundToInt()) }
        }
        SwitchRow("Pencere başlıklarını göster", if (dock.position.vertical) "Yalnızca dock alttayken" else "Kapalıyken yalnızca simgeler görünür", dock.showTitles) { v -> update { it.copy(showTitles = v) } }

        Choice("Kendiliğinden gizlen", DockHide.entries, dock.hide, { it.displayName }) { v -> update { it.copy(hide = v) } }
        if (dock.hides) {
            SliderRow("Görünme gecikmesi", dock.showDelayMs.toFloat(), 0f..1_000f, { "${it.roundToInt()} ms" }) { v -> update { it.copy(showDelayMs = v.roundToInt()) } }
            SliderRow("Kayma süresi", dock.animationMs.toFloat(), 0f..600f, { "${it.roundToInt()} ms" }) { v -> update { it.copy(animationMs = v.roundToInt()) } }
        } else {
            SwitchRow("Pencerelere yer ayır", "Büyütülen pencereler dock'un altına girmez", dock.reserveSpace) { v -> update { it.copy(reserveSpace = v) } }
        }

        SliderRow("Arka plan yoğunluğu", dock.opacity, 0f..1f, { "%" + (it * 100).roundToInt() }) { v -> update { it.copy(opacity = v) } }
        SwitchRow("Büyütülmüş pencerede koyulaş", null, dock.dynamicOpacity) { v -> update { it.copy(dynamicOpacity = v) } }
        ColorRow("Arka plan rengi", listOf(THEME to "") + DockColors, dock.color.orEmpty()) { hex -> update { it.copy(color = hex.ifEmpty { null }) } }
        SliderRow("Kenar boşluğu", dock.margin.toFloat(), 0f..20f, { "${it.roundToInt()} px" }) { v -> update { it.copy(margin = v.roundToInt()) } }
        SliderRow("Köşe yuvarlaklığı", dock.corner.toFloat(), 0f..32f, { "${it.roundToInt()} px" }) { v -> update { it.copy(corner = v.roundToInt()) } }

        Segmented("Pencere işaretleri", DockDots.entries.map { it.displayName }, dock.dots.ordinal) { i -> update { it.copy(dots = DockDots.entries[i]) } }
        ColorRow("İşaret rengi", listOf(THEME to "") + DotColors, dock.dotColor.orEmpty()) { hex -> update { it.copy(dotColor = hex.ifEmpty { null }) } }
    }
    Section("Dock davranışı") {
        Choice("Tıklayınca", DockAction.entries, dock.click, { it.displayName }) { v -> update { it.copy(click = v) } }
        Choice("Orta tuş", DockAction.entries, dock.middleClick, { it.displayName }) { v -> update { it.copy(middleClick = v) } }
        Choice("Shift ile tıklayınca", DockAction.entries, dock.shiftClick, { it.displayName }) { v -> update { it.copy(shiftClick = v) } }
        Choice("Shift ile orta tuş", DockAction.entries, dock.shiftMiddleClick, { it.displayName }) { v -> update { it.copy(shiftMiddleClick = v) } }
        Choice("Tekerlek", DockScroll.entries, dock.scroll, { it.displayName }) { v -> update { it.copy(scroll = v) } }
        SwitchRow("Super + rakam", "Super+1…9 uygulamaya geçer, Super+Q numaraları gösterir", dock.numberKeys) { v -> update { it.copy(numberKeys = v) } }
        Segmented("Uygulamalar düğmesi", DockAppsButton.entries.map { it.displayName }, dock.appsButton.ordinal) { i -> update { it.copy(appsButton = DockAppsButton.entries[i]) } }
        SwitchRow("Sabitlenen uygulamalar", null, dock.showPinned) { v -> update { it.copy(showPinned = v) } }
        SwitchRow("Çalışan uygulamalar", null, dock.showRunning) { v -> update { it.copy(showRunning = v) } }
        SwitchRow("Çöp kutusu", null, dock.showTrash) { v -> update { it.copy(showTrash = v) } }
        SwitchRow("Takılı diskler ve telefonlar", null, dock.showDrives) { v -> update { it.copy(showDrives = v) } }
        SwitchRow("Ağ sürücüleri", null, dock.showNetworkDrives) { v -> update { it.copy(showNetworkDrives = v) } }
        SwitchRow("Bildirim sayıları", "Uygulama bildirirse simgesinde görünür", dock.showBadges) { v -> update { it.copy(showBadges = v) } }
        SwitchRow("İlerleme çubuğu", "İndirme ve kopyalama gibi işlerde, uygulama bildirirse", dock.showProgress) { v -> update { it.copy(showProgress = v) } }
    }
}

private const val THEME = "Tema"

private val DockColors = listOf("Siyah" to "#000000", "Lacivert" to "#0B1A3A", "Patlıcan" to "#2C001E", "Orman" to "#0F2A1E", "Beyaz" to "#FFFFFF")
private val DotColors = listOf("Turuncu" to "#E95420", "Mavi" to "#0A84FF", "Yeşil" to "#30D158", "Pembe" to "#FF375F", "Beyaz" to "#FFFFFF")

/** One of several longer options, on as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = palette.content, fontSize = 15.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (option in options) {
                val chosen = option == selected
                Text(
                    name(option),
                    color = if (chosen) palette.content else palette.secondary,
                    fontSize = 13.sp,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(11.dp))
                        .background(palette.content.copy(alpha = if (chosen) 0.2f else 0.07f))
                        .clickable { onSelect(option) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
