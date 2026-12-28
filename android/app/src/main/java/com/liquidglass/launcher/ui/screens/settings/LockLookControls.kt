package com.liquidglass.launcher.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockFont
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.model.LockClockSize
import com.liquidglass.launcher.model.LockClockStyle
import com.liquidglass.launcher.model.hexColorArgb
import com.liquidglass.launcher.ui.components.GlassActionRow
import com.liquidglass.launcher.ui.components.GlassSegmentedControl
import com.liquidglass.launcher.ui.components.GlassSliderRow
import com.liquidglass.launcher.ui.components.GlassSwitchRow
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.text.FieldEcho

/** Named swatches for the clock; any other "#RRGGBB" (for example one Claude picked) also works. */
private val ClockColors = listOf(
    "Beyaz" to "#FFFFFF",
    "Buz mavisi" to "#BFE3FF",
    "Lavanta" to "#D9C8FF",
    "Pembe" to "#FFC2D9",
    "Şeftali" to "#FFD3B0",
    "Altın" to "#FFE08A",
    "Nane" to "#BFF5D8",
)

private val TintColors = listOf(
    "Mavi" to "#0A84FF",
    "Mor" to "#8E44FF",
    "Pembe" to "#FF2D78",
    "Turuncu" to "#FF7A1A",
    "Yeşil" to "#20C35A",
    "Gece" to "#0B1A3A",
)

/** Look of the lock screen: clock, colors, what is shown and a short message. */
@Composable
internal fun LockLookControls(
    settings: LauncherSettings,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAskAssistant: (() -> Unit)?,
) {
    if (onAskAssistant != null) {
        GlassActionRow("Tini AI ile tarif ederek özelleştir", onAskAssistant, glyph = Glyph.Sparkle)
    }
    GlassSwitchRow(
        label = "Tarihi göster",
        checked = settings.lockShowDate,
        onCheckedChange = { v -> onUpdate { it.copy(lockShowDate = v) } },
    )
    GlassSwitchRow(
        label = "Şarj ve alarm bilgisi",
        checked = settings.lockShowInfoChips,
        onCheckedChange = { v -> onUpdate { it.copy(lockShowInfoChips = v) } },
    )
    GlassSwitchRow(
        label = "Ders ve bugünün işleri",
        subtitle = "Ana ekrandaki Ders Programı'ndan ders, Yapılacaklar'dan yalnızca sayı",
        checked = settings.lockShowToday,
        onCheckedChange = { v -> onUpdate { it.copy(lockShowToday = v) } },
    )
    GlassSwitchRow(
        label = "Fener ve kamera kısayolları",
        checked = settings.lockShowShortcuts,
        onCheckedChange = { v -> onUpdate { it.copy(lockShowShortcuts = v) } },
    )

    Label("Saat kalınlığı")
    val weights = LockClockStyle.entries
    GlassSegmentedControl(
        options = weights.map { it.displayName },
        selectedIndex = weights.indexOf(settings.lockClockStyle),
        onSelect = { i -> onUpdate { it.copy(lockClockStyle = weights[i]) } },
    )
    Label("Yazı tipi")
    val fonts = LockClockFont.entries
    GlassSegmentedControl(
        options = fonts.map { it.displayName },
        selectedIndex = fonts.indexOf(settings.lockClockFont),
        onSelect = { i -> onUpdate { it.copy(lockClockFont = fonts[i]) } },
    )
    Label("Saat boyutu")
    val sizes = LockClockSize.entries
    GlassSegmentedControl(
        options = sizes.map { it.displayName },
        selectedIndex = sizes.indexOf(settings.lockClockSize),
        onSelect = { i -> onUpdate { it.copy(lockClockSize = sizes[i]) } },
    )
    Label("Saat düzeni")
    val layouts = LockClockLayout.entries
    GlassSegmentedControl(
        options = layouts.map { it.displayName },
        selectedIndex = layouts.indexOf(settings.lockClockLayout),
        onSelect = { i -> onUpdate { it.copy(lockClockLayout = layouts[i]) } },
    )

    Label("Saat rengi")
    SwatchRow(
        swatches = ClockColors,
        selected = settings.lockClockColor,
        noneLabel = null,
        onSelect = { hex -> onUpdate { it.copy(lockClockColor = hex ?: LauncherSettings.DEFAULT_LOCK_CLOCK_COLOR) } },
    )
    Label("Renk tonu")
    SwatchRow(
        swatches = TintColors,
        selected = settings.lockTint,
        noneLabel = "Yok",
        onSelect = { hex -> onUpdate { it.copy(lockTint = hex) } },
    )
    GlassSliderRow(
        label = "Karartma",
        value = settings.lockDim,
        valueRange = 0f..LauncherSettings.MAX_LOCK_DIM,
        onValueChange = { v -> onUpdate { it.copy(lockDim = v) } },
    )

    Label("Saatin altındaki yazı")
    MessageField(settings.lockMessage) { text -> onUpdate { it.copy(lockMessage = text) } }

    GlassActionRow("Kilit ekranı görünümünü sıfırla", { onUpdate { it.withDefaultLockLook() } }, glyph = Glyph.LockClosed)
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = LocalGlassStyle.current.content,
        modifier = Modifier.padding(start = 18.dp, top = 6.dp),
    )
}

/** Color dots; [selected] may also be a custom color, shown as an extra dot at the end. */
@Composable
internal fun SwatchRow(
    swatches: List<Pair<String, String>>,
    selected: String?,
    noneLabel: String?,
    onSelect: (String?) -> Unit,
) {
    val style = LocalGlassStyle.current
    val custom = selected?.takeIf { s -> swatches.none { it.second.equals(s, ignoreCase = true) } }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (noneLabel != null) {
            val isSelected = selected == null
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(style.content.copy(alpha = if (isSelected) 0.28f else 0.1f))
                    .clickable { onSelect(null) }
                    .semantics { this.selected = isSelected }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(noneLabel, color = style.content, style = MaterialTheme.typography.labelMedium)
            }
        }
        val entries = swatches + listOfNotNull(custom?.let { "Özel renk $it" to it })
        entries.forEach { (name, hex) ->
            val isSelected = hex.equals(selected, ignoreCase = true)
            val color = Color(hexColorArgb(hex, 0xFFFFFFFF.toInt()))
            // A ring in the dot's own colour would not show.
            val ring = if (color == style.accent) style.content else style.accent
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(if (isSelected) 3.dp else 1.dp, if (isSelected) ring else style.content.copy(alpha = 0.25f), CircleShape)
                    .clickable { onSelect(hex) }
                    .semantics {
                        contentDescription = name
                        this.selected = isSelected
                    },
            )
        }
    }
}

/** Single-line text that follows outside changes (Claude, reset) unless the user is typing. */
@Composable
internal fun MessageField(value: String, onChange: (String) -> Unit) {
    val style = LocalGlassStyle.current
    var text by remember { mutableStateOf(value) }
    val echo = remember { FieldEcho(value) }
    LaunchedEffect(value) { if (echo.arrived(value)) text = value }
    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(style.content.copy(alpha = 0.08f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (text.isEmpty()) {
                Text("Ör. Bulursanız lütfen arayın", color = style.secondaryContent, fontSize = 15.sp)
            }
            BasicTextField(
                value = text,
                onValueChange = { v ->
                    text = v.replace('\n', ' ').take(LauncherSettings.MAX_LOCK_MESSAGE)
                    // The settings answer without the spaces around and between the words.
                    echo.typed(LauncherSettings.cleanLockMessage(text))
                    onChange(text)
                },
                singleLine = true,
                textStyle = TextStyle(color = style.content, fontSize = 15.sp),
                cursorBrush = SolidColor(style.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Kilit ekranı yazısı" },
            )
        }
    }
}
