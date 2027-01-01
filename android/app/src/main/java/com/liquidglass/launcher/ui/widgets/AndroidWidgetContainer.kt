package com.liquidglass.launcher.ui.widgets

import com.liquidglass.launcher.data.LocalCarefulStart
import androidx.compose.foundation.layout.FlowRow
import com.liquidglass.launcher.model.TodoList
import androidx.compose.foundation.text.input.maxLengthTrim
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.data.widgets.WidgetPreview
import com.liquidglass.launcher.data.apps.AppSearchEngine
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.produceState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.imePadding
import android.widget.FrameLayout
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
import com.liquidglass.launcher.model.AppInfo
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
fun AndroidWidgetContainer(item: HomeItem.AndroidWidget, interactive: Boolean, onSetUp: (HomeItem.AndroidWidget) -> Unit, modifier: Modifier = Modifier) {
    val host = LocalWidgetHost.current
    var available by remember(item.appWidgetId) { mutableStateOf(host.providerInfo(item.appWidgetId) != null) }
    // The widget's app may have been updated or installed again meanwhile.
    LifecycleResumeEffect(item.appWidgetId) {
        available = host.providerInfo(item.appWidgetId) != null
        onPauseOrDispose { }
    }
    GlassSurface(modifier = modifier, shape = WidgetShape, pressScaleFactor = 1f) {
        if (LocalCarefulStart.current) {
            WidgetHeldBack()
        } else if (!available) {
            UnavailableWidget(item, onSetUp = if (interactive) ({ onSetUp(item) }) else null)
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

/** Another app's widget may be what crashed the launcher. */
@Composable
private fun WidgetHeldBack() {
    val style = LocalGlassStyle.current
    Column(
        Modifier.fillMaxSize().semantics(mergeDescendants = true) { }.padding(10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassGlyph(Glyph.Widget, style.secondaryContent, size = 22.dp)
        Spacer(Modifier.height(6.dp))
        Text("Widget kapalı", color = style.content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** [onSetUp] is only for screen readers: the cell around the widget takes the taps. */
@Composable
private fun UnavailableWidget(item: HomeItem.AndroidWidget, onSetUp: (() -> Unit)?) {
    val style = LocalGlassStyle.current
    val host = LocalWidgetHost.current
    val app = remember(item.provider) { ComponentName.unflattenFromString(item.provider)?.let(host::appLabel) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .semantics(mergeDescendants = true) { if (app != null && onSetUp != null) onClick("Kur") { onSetUp(); true } }
            .padding(10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassGlyph(Glyph.Widget, style.secondaryContent, size = 22.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            app ?: "Widget kullanılamıyor",
            color = style.content,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (app != null) "Kurmak için dokun" else "Uygulaması yüklü değil",
            color = style.secondaryContent,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/* ------------------------------------------------------------------ picker */

/** Glass sheet listing built-in widgets (with size options) and installed Android widget providers. */
@Composable
fun WidgetPickerSheet(
    providers: List<WidgetProviderEntry>,
    onAddBuiltIn: (BuiltInWidgetType, Int, Int) -> Unit,
    onAddAndroid: (WidgetProviderEntry) -> Unit,
    cellsOf: (WidgetProviderEntry) -> Pair<Int, Int>,
    onDismiss: () -> Unit,
    /** Offers only the widgets of this app. */
    of: AppInfo? = null,
) {
    val style = LocalGlassStyle.current
    val filterState = rememberTextFieldState()
    val filter = AppSearchEngine.normalize(filterState.text.toString())
    fun fits(vararg texts: String) = texts.any { filter in AppSearchEngine.normalize(it) }
    val builtIn = remember(filter) { if (of != null) emptyList() else BuiltInWidgetType.entries.filter { fits(it.displayName, it.description) } }
    val grouped = remember(providers, filter) {
        providers.filter { (of == null || it.provider.packageName == of.packageName) && fits(it.appLabel, it.label) }.groupBy { it.appLabel }.entries.sortedWith(compareBy(turkishOrder()) { it.key })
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
                    Text(of?.let { "${it.label} Widget'ları" } ?: "Widget Ekle", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall, color = style.content, modifier = Modifier.weight(1f))
                    GlassPillButton(onClick = onDismiss, text = "Kapat")
                }
                if (of == null) PickerSearchField(filterState, "Widget ara", "Widget ya da uygulama ara")
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                ) {
                    if (builtIn.isNotEmpty()) item(key = "builtin_header") { SectionHeader("LIQUID GLASS") }
                    items(builtIn, key = { "builtin_${it.name}" }) { type ->
                        BuiltInPickerCard(type, onAddBuiltIn)
                    }
                    if (of == null && (filter.isEmpty() || grouped.isNotEmpty())) item(key = "android_header") { SectionHeader("Uygulama Widget'ları") }
                    if (grouped.isEmpty() && (filter.isEmpty() || builtIn.isEmpty())) {
                        item(key = "android_empty") {
                            Text(
                                if (filter.isEmpty()) "Yüklü uygulama widget'ı bulunamadı ya da liste yükleniyor." else "Eşleşen widget yok",
                                color = style.secondaryContent,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                    grouped.forEach { (appLabel, entries) ->
                        if (of == null) item(key = "app_$appLabel") {
                            Text(appLabel, color = style.content, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp, top = 4.dp))
                        }
                        items(entries, key = { it.provider.flattenToString() }) { entry ->
                            AndroidProviderCard(entry, cellsOf(entry), onAddAndroid)
                        }
                    }
                }
            }
        }
    }
}

internal suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapOutside(onTap: () -> Unit) {
    detectTapGestures(onTap = { onTap() })
}

internal suspend fun androidx.compose.ui.input.pointer.PointerInputScope.consumeTaps() {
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

/** What the picker sums up in the preview of the day. */
private val SAMPLES = listOf(BuiltInWidgetType.TIMETABLE, BuiltInWidgetType.COUNTDOWN).map { sample(it, 4) } +
    HomeItem.BuiltInWidget("preview_today", BuiltInWidgetType.TODO, text = TodoList.withDue("Fizik ödevi", 0, java.time.LocalDate.now().plusDays(1), java.time.LocalDate.now()).first)

/** What the picker shows of a widget that the user fills in. */
private fun sample(type: BuiltInWidgetType, spanX: Int): HomeItem.BuiltInWidget {
    val widget = HomeItem.BuiltInWidget("preview_${type.name}_$spanX", type, spanX = spanX, spanY = 2)
    return when (type) {
        BuiltInWidgetType.NOTE -> widget.copy(text = "Süt, ekmek\nKitabı geri ver\n19.00 antrenman")
        BuiltInWidgetType.COUNTDOWN -> widget.copy(text = "Tatil", day = java.time.LocalDate.now().toEpochDay() + 12)
        BuiltInWidgetType.TODO -> widget.copy(text = "Ödevi bitir\nMarkete uğra\n✓ Kitabı geri ver")
        BuiltInWidgetType.PEOPLE -> widget.copy(text = "Anne\t1\nAli Kaya\t2\nZeynep\t3")
        BuiltInWidgetType.CARDS -> widget.copy(text = "apple = elma\nbook = kitap\nriver = nehir")
        BuiltInWidgetType.MARKS -> widget.copy(text = "Matematik 85 90\nFizik 45x40 ?x60\nTarih 72")
        BuiltInWidgetType.HABITS -> java.time.LocalDate.now().toEpochDay().let { today ->
            widget.copy(text = "Kitap oku\t$today,${today - 1},${today - 2},${today - 3}\nSu iç\t${today - 1},${today - 2}\nYürüyüş")
        }
        BuiltInWidgetType.TIMETABLE -> widget.copy(
            text = java.time.DayOfWeek.entries.joinToString("\n") { "#${it.value}\n00.00-10.00 Matematik\n10.00-13.00 Fizik\n13.00-23.59 Tarih" },
        )
        else -> widget
    }
}

/** Before it may look, the picker shows what it would look like. */
@Composable
private fun ScreenTimeShown.sample() = if (allowed == true) copy(refresh = {}) else ScreenTimeShown(
    allowed = true,
    today = 7_500_000,
    yesterday = 9_000_000,
    top = LocalAppSuggestions.current.apps.take(3).mapIndexed { i, app -> app to 3_000_000L / (i + 1) },
)

@Composable
private fun BuiltInPickerCard(type: BuiltInWidgetType, onAdd: (BuiltInWidgetType, Int, Int) -> Unit) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), pressScaleFactor = 1f) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(type.displayName, color = style.content, style = MaterialTheme.typography.titleMedium)
            Text(type.description, color = style.secondaryContent, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            // Scaled glass would look up the wallpaper at the wrong place, so the previews go without it.
            CompositionLocalProvider(LocalGlassBackdrop provides GlassBackdrop.None, LocalAppSuggestions provides LocalAppSuggestions.current.copy(onTap = null), LocalControlsWork provides false, LocalScreenTime provides LocalScreenTime.current.sample(), LocalHomeLists provides SAMPLES) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.miniature(DpSize(150.dp, 150.dp), 96.dp)) {
                        BuiltInGlassWidget(sample(type, 2), onOpenSearch = {}, modifier = Modifier.fillMaxSize())
                    }
                    Box(Modifier.weight(1f, fill = false).miniature(DpSize(300.dp, 150.dp), 96.dp)) {
                        BuiltInGlassWidget(sample(type, 4), onOpenSearch = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassPillButton(onClick = { onAdd(type, 2, 2) }, text = "Küçük 2×2", glyph = Glyph.Plus)
                GlassPillButton(onClick = { onAdd(type, 4, 2) }, text = "Orta 4×2", glyph = Glyph.Plus, accent = true)
            }
        }
    }
}

@Composable
internal fun PickerSearchField(state: TextFieldState, name: String, hint: String) {
    val style = LocalGlassStyle.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(style.content.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassGlyph(Glyph.Search, style.secondaryContent, size = 16.dp)
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            state = state,
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation.maxLengthTrim(60),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
            cursorBrush = SolidColor(style.accent),
            modifier = Modifier.weight(1f).semantics { contentDescription = name },
            decorator = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        if (state.text.isNotEmpty()) {
            Box(Modifier.semantics { contentDescription = "Aramayı temizle" }.glassTapTarget { state.clearText() }) { GlassGlyph(Glyph.Close, style.secondaryContent, size = 15.dp) }
        }
    }
}

private val PreviewHeight = 120.dp

@Composable
private fun AndroidProviderCard(entry: WidgetProviderEntry, cells: Pair<Int, Int>, onAdd: (WidgetProviderEntry) -> Unit) {
    val style = LocalGlassStyle.current
    val host = LocalWidgetHost.current
    val density = LocalDensity.current
    val context = LocalContext.current
    var preview by remember(entry.provider) { mutableStateOf<WidgetPreview?>(null) }
    LaunchedEffect(entry.provider) { preview = host.loadPreview(entry.provider, (density.density * 160f).roundToInt()) }
    // Its layout is the other app's; one that cannot be shown here is left out.
    val live = remember(preview) {
        (preview as? WidgetPreview.Live)?.let { shown ->
            try {
                shown.views.apply(context, FrameLayout(context))
            } catch (e: RuntimeException) {
                null
            }
        }
    }
    val still = (preview as? WidgetPreview.Live)?.other ?: preview
    val image by produceState<ImageBitmap?>(null, still) {
        val drawable = when (val shown = still) {
            is WidgetPreview.Picture -> shown.image
            is WidgetPreview.Icon -> shown.image
            else -> null
        }
        value = drawable?.let { withContext(Dispatchers.Default) { it.toPicture(with(density) { 260.dp.roundToPx() }) } }
    }
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        onClick = { onAdd(entry) },
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            val picture = image?.takeIf { still is WidgetPreview.Picture }
            if (live != null || picture != null) {
                Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
                    if (live != null) {
                        Box(Modifier.miniature(DpSize(80.dp * cells.first, 90.dp * cells.second), PreviewHeight).clip(RoundedCornerShape(20.dp))) {
                            AndroidView(factory = { live }, modifier = Modifier.fillMaxSize())
                        }
                        // The sample's own buttons do nothing; the card takes the tap.
                        Box(Modifier.matchParentSize().pointerInput(Unit) { })
                    } else if (picture != null) {
                        Image(picture, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.height(PreviewHeight))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (live == null && picture == null) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                            ?: GlassGlyph(Glyph.Widget, style.secondaryContent, size = 26.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(entry.label, color = style.content, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${cells.first}×${cells.second}" + if (entry.needsConfiguration) " · Eklerken ayarları açılır" else "",
                        color = style.secondaryContent,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                GlassGlyph(Glyph.Plus, style.accent, size = 20.dp)
            }
        }
    }
}

/** At most [maxPx] on its longer side; null when it cannot be drawn. */
private fun Drawable.toPicture(maxPx: Int): ImageBitmap? = try {
    val w = intrinsicWidth.takeIf { it > 0 } ?: maxPx
    val h = intrinsicHeight.takeIf { it > 0 } ?: maxPx
    val scale = minOf(1f, maxPx.toFloat() / maxOf(w, h))
    toBitmap((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1)).asImageBitmap()
} catch (e: RuntimeException) {
    null
} catch (e: OutOfMemoryError) {
    null
}
