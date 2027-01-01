package com.liquidglass.launcher.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.Cards
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Asks the cards that are due one after another; those not known come back at the end. */
@Composable
fun CardsSheet(widget: HomeItem.BuiltInWidget, today: Long, onChange: (String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val cards = remember(widget.text) { Cards.parse(widget.text) }
    var writing by remember(widget.id) { mutableStateOf(cards.isEmpty()) }
    // Lines of the cards still to be asked, null before the first answer. Only writing moves a card to another line.
    var asked by remember(widget.id) { mutableStateOf<List<Int>?>(null) }
    val queue = asked ?: Cards.due(cards, today).map { it.line }
    var shown by remember(widget.id) { mutableStateOf(false) }
    GlassAlert(onDismiss) {
        Text("Kelime Kartları", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        if (writing) {
            Writing(widget, onChange)
            GlassPillButton(
                onClick = {
                    if (cards.isEmpty()) {
                        onDismiss()
                    } else {
                        asked = null
                        shown = false
                        writing = false
                    }
                },
                text = if (cards.isEmpty()) "Bitti" else "Çalış (${cards.size} kart)",
                accent = true,
                modifier = Modifier.fillMaxWidth(),
            )
            return@GlassAlert
        }
        val card = queue.firstOrNull()?.let { line -> cards.firstOrNull { it.line == line } }
        Text(
            if (card == null) "${cards.size} kart" else "${queue.size} kart kaldı",
            style = MaterialTheme.typography.bodySmall,
            color = style.secondaryContent,
        )
        Box(
            Modifier.fillMaxWidth().heightIn(min = 150.dp).clip(RoundedCornerShape(20.dp)).background(style.content.copy(alpha = 0.10f))
                .clickable(enabled = card != null && !shown, onClickLabel = "Cevabı göster") { shown = true }
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Text(card?.question ?: "Bugünlük tamam", style = MaterialTheme.typography.titleLarge, color = style.content, textAlign = TextAlign.Center)
                if (card != null && shown) {
                    Text(card.answer, style = MaterialTheme.typography.titleMedium, color = style.accent, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (card == null) Text("Bildiğin kartlar her seferinde daha geç sorulur: 1, 3, 7, 14, 30 gün", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
            }
        }
        when {
            card == null -> GlassPillButton(onClick = { asked = cards.map { it.line }.shuffled(); shown = false }, text = "Hepsini baştan sor", modifier = Modifier.fillMaxWidth())
            !shown -> GlassPillButton(onClick = { shown = true }, text = "Cevabı göster", accent = true, modifier = Modifier.fillMaxWidth())
            else -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                fun next(knew: Boolean) {
                    onChange(Cards.answered(widget.text, card, knew, today))
                    asked = queue.drop(1) + if (knew) emptyList() else listOf(card.line)
                    shown = false
                }
                GlassPillButton(onClick = { next(false) }, text = "Bilemedim", modifier = Modifier.weight(1f))
                GlassPillButton(onClick = { next(true) }, text = "Bildim", accent = true, modifier = Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            GlassPillButton(onClick = { writing = true }, text = "Düzenle", modifier = Modifier.weight(1f))
            GlassPillButton(onClick = onDismiss, text = "Bitti", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Writing(widget: HomeItem.BuiltInWidget, onChange: (String) -> Unit) {
    val style = LocalGlassStyle.current
    // What is known of a card comes back with its line, also when that was changed for a moment.
    val before = remember(widget.id) { widget.text }
    val text = rememberTextFieldState(Cards.typed(before))
    val focus = remember { FocusRequester() }
    LaunchedEffect(widget.id) { focus.requestFocus() }
    KeepTyped(text) { onChange(Cards.edited(before, it)) }
    Text("Her satıra bir kart: soru = cevap. Tablodan yapıştırabilirsin.", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
    BasicTextField(
        state = text,
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 5, maxHeightInLines = 9),
        inputTransformation = InputTransformation.maxLengthTrim(Cards.MAX_TYPED),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
        cursorBrush = SolidColor(style.accent),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(style.content.copy(alpha = 0.10f))
            .padding(14.dp)
            .focusRequester(focus)
            .semantics { contentDescription = "Kartlar" },
        decorator = { inner ->
            Box {
                if (text.text.isEmpty()) Text("apple = elma\nMalazgirt = 1071\nH2O = su", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent)
                inner()
            }
        },
    )
}
