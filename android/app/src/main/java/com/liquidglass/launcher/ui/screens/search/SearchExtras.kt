package com.liquidglass.launcher.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.data.search.PhoneHit
import com.liquidglass.launcher.ui.components.GlassActionRow
import com.liquidglass.launcher.ui.components.GlassSection
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Sums, units and exchange rates: shown above the applications. */
internal fun LazyListScope.answerItems(hits: List<PhoneHit>, onOpen: (PhoneHit) -> Unit) {
    val results = hits.filterIsInstance<PhoneHit.Result>()
    if (results.isNotEmpty()) {
        item(key = "answers") {
            GlassSection(title = "Sonuç", modifier = Modifier.animateItem()) { results.forEach { AnswerRow(it, onOpen) } }
        }
    }
    if (PhoneHit.TurnOnCurrency in hits) {
        item(key = "currency") {
            GlassSection(title = "Kur çevirme", modifier = Modifier.animateItem()) {
                GlassActionRow("Kur çevirmeyi aç", { onOpen(PhoneHit.TurnOnCurrency) }, glyph = Glyph.Check)
                Text(
                    "Kapalı. Açarsan günlük kur internetten, Avrupa Merkez Bankası'ndan indirilir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalGlassStyle.current.secondaryContent,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
                )
            }
        }
    }
}

/** Settings pages and symbols: shown below the applications. */
internal fun LazyListScope.otherItems(hits: List<PhoneHit>, onOpen: (PhoneHit) -> Unit) {
    val pages = hits.filterIsInstance<PhoneHit.Page>()
    if (pages.isNotEmpty()) {
        item(key = "pages") {
            GlassSection(title = "Ayarlar", modifier = Modifier.animateItem()) {
                pages.forEach { page -> GlassActionRow(page.title, { onOpen(page) }, glyph = Glyph.Gear) }
            }
        }
    }
    val symbols = hits.filterIsInstance<PhoneHit.Emoji>()
    if (symbols.isNotEmpty()) {
        item(key = "symbols") {
            GlassSection(title = "Emoji ve semboller · dokununca kopyalanır", modifier = Modifier.animateItem()) {
                symbols.chunked(SYMBOLS_IN_ROW).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        row.forEach { hit ->
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).clickable(onClickLabel = "${hit.name}, kopyala") { onOpen(hit) },
                                contentAlignment = Alignment.Center,
                            ) { Text(hit.symbol, fontSize = 28.sp, color = LocalGlassStyle.current.content) }
                        }
                        repeat(SYMBOLS_IN_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private const val SYMBOLS_IN_ROW = 6

@Composable
private fun AnswerRow(hit: PhoneHit.Result, onOpen: (PhoneHit) -> Unit) {
    val style = LocalGlassStyle.current
    Row(Modifier.fillMaxWidth().clickable { onOpen(hit) }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(hit.answer.text, style = MaterialTheme.typography.headlineSmall, color = style.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(hit.answer.detail, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent)
        }
        Text("Kopyala", style = MaterialTheme.typography.labelLarge, color = style.accent)
    }
}
