package com.liquidglass.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.model.DesktopApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Theme icon of [app], or a glassy monogram tile while loading / when the theme has none. */
@Composable
fun AppIcon(app: DesktopApp, size: Dp, modifier: Modifier = Modifier) {
    val resolver = LocalIconResolver.current
    val image by produceState<ImageBitmap?>(initialValue = null, app.icon, resolver) {
        value = if (resolver == null) null else withContext(Dispatchers.IO) { resolver.load(app.icon) }
    }
    val current = image
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = app.name,
            modifier = modifier.size(size),
            filterQuality = FilterQuality.High,
        )
    } else {
        MonogramIcon(app.name, size, modifier)
    }
}

@Composable
fun MonogramIcon(name: String, size: Dp, modifier: Modifier = Modifier) {
    val hue = ((name.hashCode() and 0x7fffffff) % 360).toFloat()
    val top = Color.hsv(hue, 0.55f, 0.95f)
    val bottom = Color.hsv((hue + 40f) % 360f, 0.7f, 0.7f)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(Brush.linearGradient(listOf(top, bottom))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().take(1).uppercase(java.util.Locale.forLanguageTag("tr")),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value * 0.42f).sp,
        )
    }
}
