package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Name of the built-in assistant, as the launcher shows it. */
const val ASSISTANT_NAME = "Tını AI"

/** The home screen's Tını AI pill, beside the page dots: one tap opens the assistant. */
@Composable
fun TiniAiButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(30.dp)
            .pressBounce(0.88f)
            .clip(RoundedCornerShape(15.dp))
            .background(Brush.linearGradient(AURORA))
            .clickable(role = Role.Button, onClickLabel = "$ASSISTANT_NAME'ı aç", onClick = onClick)
            .semantics { contentDescription = ASSISTANT_NAME }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(14.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                GlassGlyph(Glyph.Sparkle, Color.White, size = 14.dp, strokeWidth = 1.8.dp)
            }
            Text(ASSISTANT_NAME, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
