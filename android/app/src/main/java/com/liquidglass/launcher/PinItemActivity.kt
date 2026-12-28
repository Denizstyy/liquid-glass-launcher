package com.liquidglass.launcher

import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.launcher.data.apps.PinnedItem
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.screens.home.GlassAlert
import com.liquidglass.launcher.ui.theme.LiquidGlassTheme
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.flow.update

/**
 * Asks, over the app in front, whether what it offers may go on the home screen: a web page from the
 * browser, a chat, a widget. Android starts this only in the default launcher.
 */
class PinItemActivity : ComponentActivity() {

    private val container get() = (application as LauncherApplication).container

    private class Offer(val item: PinnedItem, val label: String, val from: String, val picture: ImageBitmap?)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val service = getSystemService(LauncherApps::class.java)
        val request = service?.getPinItemRequest(intent)?.takeIf { it.isValid }
        val offer = if (request == null) null else read(service, request)
        if (request == null || offer == null) {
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
                            offer.picture?.let {
                                Image(it, contentDescription = null, modifier = Modifier.widthIn(max = 200.dp).heightIn(max = 120.dp))
                            }
                            Text(
                                "“${offer.label}” ana ekrana eklensin mi?",
                                style = MaterialTheme.typography.titleMedium,
                                color = style.content,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                if (offer.item is PinnedItem.Widget) "${offer.from} widget'ı" else "${offer.from} kısayolu",
                                style = MaterialTheme.typography.bodyMedium,
                                color = style.secondaryContent,
                                textAlign = TextAlign.Center,
                            )
                            GlassPillButton(
                                onClick = { accept(request, offer) },
                                text = "Ana Ekrana Ekle",
                                glyph = Glyph.Plus,
                                accent = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            GlassPillButton(onClick = ::finish, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }

    private fun read(service: LauncherApps, request: LauncherApps.PinItemRequest): Offer? = try {
        when (request.requestType) {
            LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> request.shortcutInfo?.let { info ->
                val from = appLabel(info.`package`)
                val label = info.shortLabel?.toString()?.trim().orEmpty().ifEmpty { from }
                Offer(PinnedItem.Shortcut(info.`package`, info.id, label), label, from, picture(service.getShortcutIconDrawable(info, DisplayMetrics.DENSITY_XXHIGH)))
            }
            LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> request.getAppWidgetProviderInfo(this)?.let { info ->
                val density = resources.displayMetrics.densityDpi
                Offer(
                    PinnedItem.Widget(info.provider, request),
                    info.loadLabel(packageManager).orEmpty().ifBlank { "Widget" },
                    appLabel(info.provider.packageName),
                    picture(info.loadPreviewImage(this, density) ?: info.loadIcon(this, density)),
                )
            }
            else -> null
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "The offer could not be read", e)
        null
    }

    private fun appLabel(packageName: String): String =
        container.appRepository.state.value.apps.firstOrNull { it.packageName == packageName }?.label ?: try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
            packageName
        }

    private fun picture(drawable: Drawable?): ImageBitmap? {
        drawable ?: return null
        val side = (64 * resources.displayMetrics.density).toInt()
        val scale = (MAX_PICTURE_PX / maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight, 1).toFloat()).coerceAtMost(1f)
        val w = if (drawable.intrinsicWidth > 0) (drawable.intrinsicWidth * scale).toInt().coerceAtLeast(1) else side
        val h = if (drawable.intrinsicHeight > 0) (drawable.intrinsicHeight * scale).toInt().coerceAtLeast(1) else side
        return drawable.toBitmap(w, h).asImageBitmap()
    }

    private fun accept(request: LauncherApps.PinItemRequest, offer: Offer) {
        when (offer.item) {
            // Accepting pins it; the home screen only has to give it a place.
            is PinnedItem.Shortcut -> {
                val pinned = try {
                    request.isValid && request.accept()
                } catch (e: RuntimeException) {
                    Log.w(TAG, "The shortcut was not accepted", e)
                    false
                }
                if (pinned) container.pinned.update { it + offer.item }
                Toast.makeText(this, if (pinned) "“${offer.label}” ana ekrana eklendi" else "Kısayol eklenemedi", Toast.LENGTH_SHORT).show()
            }
            // Comes from ShareTextActivity only.
            is PinnedItem.Words -> Unit
            // The home screen asks for what a widget needs, so it comes to the front.
            is PinnedItem.Widget -> {
                container.pinned.update { it + offer.item }
                startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        finish()
    }

    private companion object {
        const val TAG = "PinItem"
        const val MAX_PICTURE_PX = 720
    }
}
