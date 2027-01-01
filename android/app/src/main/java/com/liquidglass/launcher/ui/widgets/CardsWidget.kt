package com.liquidglass.launcher.ui.widgets

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.Cards
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import java.time.Instant
import java.time.ZoneId

/** The next question; the answer is a tap away. */
@Composable
internal fun CardsWidget(text: String, modifier: Modifier) {
    val now = rememberWallClock()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
    val style = LocalGlassStyle.current
    val cards = remember(text) { Cards.parse(text) }
    val due = remember(cards, today) { Cards.due(cards, today) }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (cards.isEmpty()) {
                Text("Kartlarını yazmak için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            Text(
                if (due.isEmpty()) "Kartlar" else if (maxWidth < 130.dp * LocalDensity.current.fontScale) "${due.size} kart" else "Bugün ${due.size} kart",
                color = style.accent,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(Modifier.align(Alignment.Center).padding(top = headingHeight()), horizontalAlignment = Alignment.CenterHorizontally) {
                val question = due.firstOrNull()?.question ?: "Bugünlük tamam"
                Text(
                    question,
                    color = style.content,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    // A long word gets smaller rather than broken in two.
                    maxLines = if (' ' in question) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 11.dp.toSp() }, maxFontSize = MaterialTheme.typography.titleLarge.fontSize),
                )
            }
        }
    }
}
