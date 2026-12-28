package com.liquidglass.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.launcher.data.apps.PinnedItem
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.screens.home.GlassAlert
import com.liquidglass.launcher.ui.theme.LiquidGlassTheme
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.flow.update

/** Asks, over the app a text is shared from, whether it becomes something to do or a note on the home screen. */
class ShareTextActivity : ComponentActivity() {

    private val container get() = (application as LauncherApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val text = if (intent.action == Intent.ACTION_SEND) sharedText(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()) else ""
        if (text.isEmpty()) {
            finish()
            return
        }
        setContent {
            val settings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = LauncherSettings())
            val wallpaper by container.wallpaperRepository.state.collectAsStateWithLifecycle()
            // Dark, on a dimmed app: what is behind can be any colour.
            LiquidGlassTheme(settings = settings.copy(themeMode = GlassThemeMode.DARK_GLASS), palette = wallpaper.palette) {
                CompositionLocalProvider(LocalIconCache provides container.iconCache) {
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f))) {
                        GlassAlert(onDismiss = ::finish) {
                            val style = LocalGlassStyle.current
                            Text("Ana ekrana ekle", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
                            Text(text, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, maxLines = 6, overflow = TextOverflow.Ellipsis)
                            GlassPillButton(onClick = { add(BuiltInWidgetType.TODO, text) }, text = "Yapılacaklara ekle", glyph = Glyph.Check, accent = true, modifier = Modifier.fillMaxWidth())
                            GlassPillButton(onClick = { add(BuiltInWidgetType.NOTE, text) }, text = "Nota ekle", glyph = Glyph.Plus, modifier = Modifier.fillMaxWidth())
                            GlassPillButton(onClick = ::finish, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }

    private fun add(type: BuiltInWidgetType, text: String) {
        container.pinned.update { it + PinnedItem.Words(type, text) }
        Toast.makeText(this, if (type == BuiltInWidgetType.TODO) "Yapılacaklara eklendi" else "Nota eklendi", Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object {
        /** A shared page has its name in [subject] and only its address in [text]; the two belong on one line. */
        internal fun sharedText(subject: String?, text: String?): String {
            val words = text.orEmpty().trim()
            val name = subject.orEmpty().trim().lineSequence().firstOrNull().orEmpty()
            val all = if (name.isEmpty() || words.startsWith(name)) words else if (words.isEmpty()) name else if ('\n' in words) "$name\n$words" else "$name $words"
            return all.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").take(HomeItem.BuiltInWidget.MAX_NOTE).trim()
        }
    }
}
