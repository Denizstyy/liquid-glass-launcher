package com.liquidglass.launcher.ui.widgets

import com.liquidglass.launcher.ui.glass.LocalGlassBackdrop
import com.liquidglass.launcher.ui.glass.GlassBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import com.liquidglass.launcher.ui.components.sheetWidth
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import android.appwidget.AppWidgetHostView
import android.content.ComponentName
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.liquidglass.launcher.data.apps.turkishOrder
import com.liquidglass.launcher.data.widgets.LauncherWidgetHostManager
import com.liquidglass.launcher.data.widgets.WidgetProviderEntry
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The process-wide widget host, provided by the home screen. */
val LocalWidgetHost = staticCompositionLocalOf<LauncherWidgetHostManager> {
    error("LocalWidgetHost not provided")
}

private val WidgetShape = RoundedCornerShape(26.dp)

/**
 * Hosts a real [AppWidgetHostView] inside a glass frame. When [interactive] is false
 * (jiggle mode) a transparent layer swallows touches so the provider never receives them.
 */
@Composable
fun AndroidWidgetContainer(item: HomeItem.AndroidWidget, interactive: Boolean, modifier: Modifier = Modifier) {
    val host = LocalWidgetHost.current
    val available = remember(item.appWidgetId) { host.providerInfo(item.appWidgetId) != null }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        if (!available) {
            UnavailableWidget(item)
        } else {
            BoxWithConstraints(Modifier.fillMaxSize().clip(WidgetShape)) {
                val widthDp = maxWidth.value.roundToInt()
                val heightDp = maxHeight.value.roundToInt()
                key(item.appWidgetId) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        host.createView(ctx, item.appWidgetId)?.apply {
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        } ?: android.widget.FrameLayout(ctx)
                    },
                    update = { view ->
                        if (view is AppWidgetHostView && widthDp > 0 && heightDp > 0) {
                            host.updateSize(view, widthDp, heightDp)
                        }
                    },
                )
                }
                if (!interactive) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Final)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun UnavailableWidget(item: HomeItem.AndroidWidget) {
    val style = LocalGlassStyle.current
    val label = remember(item.provider) {
        ComponentName.unflattenFromString(item.provider)?.packageName ?: item.provider
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassGlyph(Glyph.Widget, style.secondaryContent, size = 22.dp)
        Spacer(Modifier.height(6.dp))
        Text("Widget kullanılamıyor", color = style.content, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Text(label, color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/* ------------------------------------------------------------------ picker */

/** Glass sheet listing built-in widgets (with size options) and installed Android widget providers. */
@Composable
fun WidgetPickerSheet(
    providers: List<WidgetProviderEntry>,
    onAddBuiltIn: (BuiltInWidgetType, Int, Int) -> Unit,
    onAddAndroid: (WidgetProviderEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val grouped = remember(providers) {
        providers.groupBy { it.appLabel }.entries.sortedWith(compareBy(turkishOrder()) { it.key })
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.25f))
            .pointerInput(Unit) { detectTapOutside(onDismiss) },
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassSurface(
            modifier = Modifier
                .sheetWidth()
                .statusBarsPadding()
                .padding(top = 48.dp)
                .pointerInput(Unit) { consumeTaps() },
            shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
            pressScaleFactor = 1f,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Widget Ekle", style = MaterialTheme.typography.headlineSmall, color = style.content, modifier = Modifier.weight(1f))
                    GlassPillButton(onClick = onDismiss, text = "Kapat")
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                ) {
                    item(key = "builtin_header") { SectionHeader("LIQUID GLASS") }
                    items(BuiltInWidgetType.entries, key = { "builtin_${it.name}" }) { type ->
                        BuiltInPickerCard(type, onAddBuiltIn)
                    }
                    item(key = "android_header") { SectionHeader("Uygulama Widget'ları") }
                    if (grouped.isEmpty()) {
                        item(key = "android_empty") {
                            Text(
                                "Yüklü uygulama widget'ı bulunamadı ya da liste yükleniyor.",
                                color = style.secondaryContent,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                    grouped.forEach { (appLabel, entries) ->
                        item(key = "app_$appLabel") {
                            Text(appLabel, color = style.content, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp, top = 4.dp))
                        }
                        items(entries, key = { it.provider.flattenToString() }) { entry ->
                            AndroidProviderCard(entry, onAddAndroid)
                        }
                    }
                }
            }
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapOutside(onTap: () -> Unit) {
    detectTapGestures(onTap = { onTap() })
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.consumeTaps() {
    detectTapGestures { }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(TurkishLocale),
        color = LocalGlassStyle.current.secondaryContent,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp),
    )
}

/** Lays the content out at its [real] size and shows it scaled down to [height], or smaller where the room is narrow. */
private fun Modifier.miniature(real: DpSize, height: Dp): Modifier = layout { measurable, constraints ->
    val width = real.width.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(width, real.height.roundToPx()))
    val scale = minOf(height / real.height, constraints.maxWidth.toFloat() / width)
    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = scale
            scaleY = scale
        }
    }
}

@Composable
private fun BuiltInPickerCard(type: BuiltInWidgetType, onAdd: (BuiltInWidgetType, Int, Int) -> Unit) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), pressScaleFactor = 1f) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(type.displayName, color = style.content, style = MaterialTheme.typography.titleMedium)
            Text(type.description, color = style.secondaryContent, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            // Scaled glass would look up the wallpaper at the wrong place, so the previews go without it.
            CompositionLocalProvider(LocalGlassBackdrop provides GlassBackdrop.None) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.miniature(DpSize(150.dp, 150.dp), 96.dp)) {
                        BuiltInGlassWidget(HomeItem.BuiltInWidget("preview_s_${type.name}", type, spanX = 2, spanY = 2), onOpenSearch = {}, modifier = Modifier.fillMaxSize())
                    }
                    Box(Modifier.weight(1f, fill = false).miniature(DpSize(300.dp, 150.dp), 96.dp)) {
                        BuiltInGlassWidget(HomeItem.BuiltInWidget("preview_m_${type.name}", type, spanX = 4, spanY = 2), onOpenSearch = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassPillButton(onClick = { onAdd(type, 2, 2) }, text = "Küçük 2×2", glyph = Glyph.Plus)
                GlassPillButton(onClick = { onAdd(type, 4, 2) }, text = "Orta 4×2", glyph = Glyph.Plus, accent = true)
            }
        }
    }
}

@Composable
private fun AndroidProviderCard(entry: WidgetProviderEntry, onAdd: (WidgetProviderEntry) -> Unit) {
    val style = LocalGlassStyle.current
    val host = LocalWidgetHost.current
    val density = LocalDensity.current
    var preview by remember(entry.provider) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.provider) {
        val dpi = (density.density * 160f).roundToInt()
        val drawable: Drawable? = host.loadPreview(entry.provider, dpi)
        preview = drawable?.let { d ->
            withContext(Dispatchers.Default) {
                try {
                    val maxPx = with(density) { 220.dp.roundToPx() }
                    val w = d.intrinsicWidth.takeIf { it > 0 } ?: maxPx
                    val h = d.intrinsicHeight.takeIf { it > 0 } ?: maxPx
                    val scale = minOf(1f, maxPx.toFloat() / maxOf(w, h))
                    d.toBitmap((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1)).asImageBitmap()
                } catch (e: RuntimeException) {
                    null
                } catch (e: OutOfMemoryError) {
                    null
                }
            }
        }
    }
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        onClick = { onAdd(entry) },
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                val bitmap = preview
                if (bitmap != null) {
                    Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                } else {
                    GlassGlyph(Glyph.Widget, style.secondaryContent, size = 26.dp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.label, color = style.content, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val dpW = with(density) { entry.minWidthPx.toDp().value.roundToInt() }
                val dpH = with(density) { entry.minHeightPx.toDp().value.roundToInt() }
                Text(
                    text = buildString {
                        append("${dpW}×${dpH} dp")
                        if (entry.needsConfiguration) append(" · Yapılandırma gerekir")
                    },
                    color = style.secondaryContent,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            GlassGlyph(Glyph.Plus, style.accent, size = 20.dp)
        }
    }
}
