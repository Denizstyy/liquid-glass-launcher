package com.liquidglass.launcher.ui.screens.search

import com.liquidglass.launcher.data.search.HomeNote
import com.liquidglass.launcher.ui.screens.home.ShortcutRow
import com.liquidglass.launcher.data.apps.AppShortcut
import com.liquidglass.launcher.ui.components.sheetWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import com.liquidglass.launcher.ui.components.ASSISTANT_NAME
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.liquidglass.launcher.ui.components.AURORA
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.components.glint
import com.liquidglass.launcher.ui.components.staggeredEntrance
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.apps.SearchResults
import com.liquidglass.launcher.data.search.DirectAction
import com.liquidglass.launcher.data.search.LauncherSetting
import com.liquidglass.launcher.data.search.PhoneSetting
import com.liquidglass.launcher.data.search.SearchAnswer
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.AppIconView
import com.liquidglass.launcher.ui.components.GlassActionRow
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.GlassSection
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.launcherItemGestures
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.text.FieldEcho
import kotlinx.coroutines.delay

/**
 * Spotlight: a glass search field that auto-focuses, instant ranked results with the best
 * match highlighted, and web / store fallbacks. [progress] drives the reveal (pull-down
 * gesture follows the finger), read only in the layer block.
 */
@Composable
fun SpotlightSearchOverlay(
    progress: () -> Float,
    isOpen: Boolean,
    query: String,
    results: SearchResults,
    iconSize: Dp,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onAppTap: (AppInfo, Rect?) -> Unit,
    onAppLongPress: (AppInfo) -> Unit,
    onWebSearch: () -> Unit,
    onStoreSearch: () -> Unit,
    onDismiss: () -> Unit,
    recentApps: List<AppInfo> = emptyList(),
    webEnabled: Boolean = true,
    onCopyAnswer: (SearchAnswer) -> Unit = {},
    onDirect: (DirectAction) -> Unit = {},
    onShortcut: (AppShortcut) -> Unit = {},
    onNote: (HomeNote) -> Unit = {},
    onPhoneSetting: (PhoneSetting) -> Unit = {},
    onLauncherSetting: (LauncherSetting) -> Unit = {},
    assistantEnabled: Boolean = false,
    onAskAssistant: () -> Unit = {},
    onOpenAssistant: () -> Unit = {},
) {
    // Text lives in a TextFieldState (cursor/IME friendly); the ViewModel stays the source of
    // truth for the query and pushes resets (open/close/clear) back into the field.
    val fieldState = rememberTextFieldState(query)
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    val echo = remember { FieldEcho(query) }
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { if (echo.typed(it)) latestOnQueryChange(it) }
    }
    LaunchedEffect(query) {
        if (echo.arrived(query)) fieldState.setTextAndPlaceCursorAtEnd(query)
    }
    val style = LocalGlassStyle.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(isOpen) {
        if (isOpen) {
            delay(80)
            try {
                focusRequester.requestFocus()
                keyboard?.show()
            } catch (e: IllegalStateException) {
                // Field not attached yet (overlay still animating in); the user can tap it.
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress()
                alpha = p
                translationY = (1f - p) * -56.dp.toPx()
            }
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(Modifier.fillMaxSize().wrapContentWidth().sheetWidth().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(25.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassGlyph(Glyph.Search, style.secondaryContent, size = 18.dp)
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            state = fieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
                            cursorBrush = SolidColor(style.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = { onSubmit() },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .semantics { contentDescription = "Ara" },
                            decorator = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (fieldState.text.isEmpty()) {
                                        Text("Ara", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent)
                                    }
                                    inner()
                                }
                            },
                        )
                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .semantics { contentDescription = "Aramayı temizle" }
                                    .glassTapTarget { fieldState.clearText() },
                            ) {
                                GlassGlyph(Glyph.Close, style.secondaryContent, size = 16.dp)
                            }
                        }
                    }
                }
                if (assistantEnabled) {
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .pressBounce(0.84f)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(AURORA))
                            .semantics { contentDescription = ASSISTANT_NAME }
                            .clickable(role = Role.Button, onClick = onOpenAssistant),
                        contentAlignment = Alignment.Center,
                    ) {
                        GlassGlyph(Glyph.Sparkle, Color.White, size = 20.dp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Vazgeç",
                    style = MaterialTheme.typography.labelLarge,
                    color = style.labelColor,
                    modifier = Modifier.glassTapTarget(onDismiss),
                )
            }
            Spacer(Modifier.height(16.dp))
            // The list holds on to the row at its top by key. The best match arrives above rows that are
            // already there, so without this it would land out of sight.
            val listState = rememberLazyListState()
            val shown = listOf(query, results.query, results.bestMatch?.key, results.answer)
            val lastShown = remember { arrayOf<Any?>(shown) }
            SideEffect {
                if (lastShown[0] != shown) {
                    lastShown[0] = shown
                    listState.requestScrollToItem(0)
                }
            }
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                val best = results.bestMatch
                results.answer?.takeIf { query.isNotBlank() }?.let { answer ->
                    item(key = "answer") { AnswerCard(answer, { onCopyAnswer(answer) }, Modifier.animateItem()) }
                }
                if (results.direct.isNotEmpty() && query.isNotBlank()) {
                    item(key = "direct") {
                        GlassSection(title = "Hemen", modifier = Modifier.animateItem()) {
                            results.direct.forEach {
                                val glyph = when (it) {
                                    is DirectAction.Dial -> Glyph.Phone
                                    is DirectAction.Text -> Glyph.Send
                                    is DirectAction.Mail -> Glyph.Mail
                                    is DirectAction.Site -> Glyph.Search
                                    is DirectAction.Timer, is DirectAction.Alarm -> Glyph.Alarm
                                }
                                GlassActionRow(label = it.title, onClick = { onDirect(it) }, glyph = glyph)
                            }
                        }
                    }
                }
                if (assistantEnabled && query.isNotBlank() && best == null) {
                    item(key = "ask") { AskAssistantCard(query, onAskAssistant, Modifier.animateItem()) }
                }
                if (best != null && query.isNotBlank()) {
                    item(key = "best") {
                        GlassSection(title = "En İyi Eşleşme", modifier = Modifier.animateItem().staggeredEntrance(0, best.key)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .launcherItemGestures(
                                        key = best.key,
                                        allowDragStart = { false },
                                        onTap = { bounds -> onAppTap(best, bounds) },
                                        onDragStart = { onAppLongPress(best) },
                                        onMenu = { onAppLongPress(best) },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIconImage(best, 52.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(best.label, style = MaterialTheme.typography.titleMedium, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(best.category.displayName, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent)
                                }
                                Text("Aç", style = MaterialTheme.typography.labelLarge, color = style.accent)
                            }
                        }
                    }
                }
                if (results.shortcuts.isNotEmpty() && query.isNotBlank()) {
                    item(key = "shortcuts") {
                        GlassSection(title = "Kısayollar", modifier = Modifier.animateItem()) {
                            results.shortcuts.forEach { ShortcutRow(it, onClick = { onShortcut(it) }, showApp = true) }
                        }
                    }
                }
                if (results.notes.isNotEmpty() && query.isNotBlank()) {
                    item(key = "notes") {
                        GlassSection(title = "Notların", modifier = Modifier.animateItem()) {
                            results.notes.forEach { GlassActionRow(label = it.text, onClick = { onNote(it) }, glyph = Glyph.Pencil, trailing = it.place) }
                        }
                    }
                }
                if (results.others.isNotEmpty() && query.isNotBlank()) {
                    item(key = "apps") {
                        GlassSection(title = "Uygulamalar", modifier = Modifier.animateItem()) {
                            AppRows(results.others, iconSize, onAppTap, onAppLongPress)
                        }
                    }
                }
                if (query.isNotBlank()) {
                    if (assistantEnabled && best != null) {
                        item(key = "ask") { AskAssistantCard(query, onAskAssistant, Modifier.animateItem()) }
                    }
                    if (results.phoneSettings.isNotEmpty()) {
                        item(key = "settings") {
                            GlassSection(title = "Telefon Ayarları", modifier = Modifier.animateItem()) {
                                results.phoneSettings.forEach { GlassActionRow(label = it.title, onClick = { onPhoneSetting(it) }, glyph = Glyph.Gear) }
                            }
                        }
                    }
                    if (results.launcherSettings.isNotEmpty()) {
                        item(key = "launcher") {
                            GlassSection(title = "Liquid Glass Ayarları", modifier = Modifier.animateItem()) {
                                results.launcherSettings.forEach { GlassActionRow(label = it.title, onClick = { onLauncherSetting(it) }, glyph = Glyph.Gear, trailing = it.section.title) }
                            }
                        }
                    }
                    if (webEnabled) item(key = "more") {
                        GlassSection(title = "Daha Fazla", modifier = Modifier.animateItem()) {
                            GlassActionRow(label = "Web'de ara: “${query.trim()}”", onClick = onWebSearch, glyph = Glyph.Search)
                            GlassActionRow(label = "Play Store'da ara", onClick = onStoreSearch, glyph = Glyph.Grid)
                        }
                    }
                    if (results.isEmpty && results.query == query) {
                        item(key = "empty") {
                            Text(
                                "“${query.trim()}” için uygulama bulunamadı",
                                style = MaterialTheme.typography.bodyMedium,
                                color = style.labelColor,
                                modifier = Modifier.padding(horizontal = 18.dp),
                            )
                        }
                    }
                } else {
                    if (recentApps.isNotEmpty()) {
                        item(key = "recent") {
                            GlassSection(title = "Son Kullanılanlar", modifier = Modifier.animateItem()) {
                                AppRows(recentApps, iconSize, onAppTap, onAppLongPress)
                            }
                        }
                    }
                    item(key = "hint") {
                        Text(
                            "Uygulama adı, ayar, hesap (12*7) veya birim (5 mil) yaz",
                            style = MaterialTheme.typography.bodyMedium,
                            color = style.labelColor.copy(alpha = 0.8f),
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
            }
        }
    }
}

/** "Ask the assistant" row: the typed text becomes the first question. */
@Composable
private fun AskAssistantCard(query: String, onAsk: () -> Unit, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .glint(Color.White.copy(alpha = 0.10f)),
        shape = RoundedCornerShape(24.dp),
        onClick = onAsk,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(AURORA)),
                contentAlignment = Alignment.Center,
            ) { GlassGlyph(Glyph.Sparkle, Color.White, size = 18.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("$ASSISTANT_NAME'a sor", style = MaterialTheme.typography.titleMedium, color = style.content)
                Text(
                    "“${query.trim()}”",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Icons in rows of four. */
@Composable
private fun AppRows(apps: List<AppInfo>, iconSize: Dp, onAppTap: (AppInfo, Rect?) -> Unit, onAppLongPress: (AppInfo) -> Unit) {
    val style = LocalGlassStyle.current
    apps.chunked(4).forEach { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            row.forEachIndexed { col, app ->
                Box(
                    Modifier
                        .weight(1f)
                        .staggeredEntrance(col + 1, app.key, stepMs = 40),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AppIconView(
                        app = app,
                        iconSize = iconSize * 0.9f,
                        showLabel = true,
                        labelColor = style.content,
                        modifier = Modifier.launcherItemGestures(
                            key = app.key,
                            allowDragStart = { false },
                            onTap = { bounds -> onAppTap(app, bounds) },
                            onDragStart = { onAppLongPress(app) },
                            onMenu = { onAppLongPress(app) },
                        ),
                    )
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A sum or a conversion, worked out; a tap copies the result. */
@Composable
private fun AnswerCard(answer: SearchAnswer, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        onClick = onCopy,
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(answer.question, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(answer.value, style = MaterialTheme.typography.headlineMedium, color = style.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Text("Kopyala", style = MaterialTheme.typography.labelLarge, color = style.accent)
        }
    }
}
