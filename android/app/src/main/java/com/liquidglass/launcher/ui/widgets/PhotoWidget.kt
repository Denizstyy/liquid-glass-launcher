package com.liquidglass.launcher.ui.widgets

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.Photos
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val LocalPhotos = staticCompositionLocalOf<Photos?> { null }

private class Frame(val photo: Bitmap?, val asked: Boolean)

/** A picture out of the gallery in a rim of glass; [id] is its name in [Photos]. */
@Composable
internal fun PhotoWidget(id: String, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val photos = LocalPhotos.current
    val shape = RoundedCornerShape(26.dp)
    val frame by produceState(photos?.ready(id).let { Frame(it, asked = it != null) }, id, photos) {
        value = Frame(withContext(Dispatchers.IO) { photos?.load(id) }, asked = true)
    }
    GlassSurface(modifier = modifier, shape = shape, pressScaleFactor = 1f) {
        val photo = frame.photo
        if (photo != null) {
            Image(
                remember(photo) { photo.asImageBitmap() },
                contentDescription = "Fotoğraf",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(23.dp)),
            )
        } else if (frame.asked) {
            Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                GlassGlyph(Glyph.Wallpaper, style.accent, size = 26.dp)
                Text("Fotoğraf seçmek için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
    }
}
