package com.liquidglass.desktop.ui

import androidx.compose.runtime.key
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableStateMapOf
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.tini.AssistantActions
import com.liquidglass.tini.AssistantUiState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.text.FieldEcho
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Everything the screen can ask for; implemented by the view model (or a fake in tests). */
interface LauncherActions {
    fun launch(app: DesktopApp)
    fun onQueryChange(query: String)
    fun launchSelected()
    fun setPage(page: Int)
    fun setViewMode(mode: ViewMode)
    fun openCategory(category: AppCategory?)
    fun onBackgroundClick()
    fun toggleFavorite(app: DesktopApp)
    fun moveFavorite(app: DesktopApp, delta: Int)
    fun toggleHome(app: DesktopApp)
    fun openSettings(open: Boolean)
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
    /** Opens the assistant; [question] is sent right away when given. */
    fun askAssistant(question: String?)
    fun enterCodeMode()
    fun exitCodeMode()
    fun openSuggestion(tool: CodeSuggestion)
}

private val TurkishLocale: Locale = Locale.forLanguageTag("tr")

@Composable
fun LauncherScreen(
    state: LauncherUiState,
    actions: LauncherActions,
    searchFocus: FocusRequester,
    onSearchFocusChanged: (Boolean) -> Unit,
    message: String?,
    settingsContent: @Composable () -> Unit,
    assistant: AssistantUiState? = null,
    assistantActions: AssistantActions? = null,
) {
    val leaving = !state.visible
    // Closing also clears the search and shuts every sheet; keep what was there until it has faded out.
    LauncherContent(
        held(state, leaving), leaving, actions, searchFocus, onSearchFocusChanged, message, settingsContent, held(assistant, leaving), assistantActions,
    )
}

/** What [LauncherScreen] shows; [state] stands still while the launcher is [leaving]. */
@Composable
private fun LauncherContent(
    state: LauncherUiState,
    leaving: Boolean,
    actions: LauncherActions,
    searchFocus: FocusRequester,
    onSearchFocusChanged: (Boolean) -> Unit,
    message: String?,
    settingsContent: @Composable () -> Unit,
    assistant: AssistantUiState?,
    assistantActions: AssistantActions?,
) {
    val codeMode = state.settings.codeMode
    val palette = GlassPalette.of(state.settings)
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val motion = state.motion
    // Opening blurs the wallpaper while the content comes forward, closing goes the same way back.
    // At 0 the window shows just the sharp wallpaper, so it takes over from the desktop unseen.
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(leaving) {
        entrance.animateTo(if (leaving) 0f else 1f, glide(motion, Timing.OVERVIEW))
    }
    val coming = Modifier.fillMaxSize().graphicsLayer {
        val p = entrance.value
        alpha = p
        if (motion != MotionLevel.REDUCED) {
            val sc = 0.94f + 0.06f * p
            scaleX = sc
            scaleY = sc
        }
    }
    val zoom = rememberLaunchZoom(motion)
    CompositionLocalProvider(
        LocalMotion provides motion,
        LocalPalette provides palette,
        LocalGlassIntensity provides state.settings.glassIntensity,
        LocalWallpaper provides state.shownWallpaper,
        LocalRootSize provides rootSize,
        LocalLaunchZoom provides zoom,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { rootSize = it }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    actions.onBackgroundClick()
                },
        ) {
            CodeModeLayers(
                on = codeMode,
                canHold = {
                    state.viewMode == ViewMode.HOME && !state.loading && state.query.isEmpty() &&
                        !state.settingsOpen && state.openCategory == null && assistant?.open != true
                },
                onEnter = actions::enterCodeMode,
                onExit = actions::exitCodeMode,
                home = {
                    Look(GlassPalette.of(state.settings.theme), state.wallpaper) {
                        HomeLayer(state, actions, assistant != null, coming, { entrance.value }, searchFocus.takeUnless { codeMode }, onSearchFocusChanged)
                    }
                },
                code = { exit ->
                    Look(GlassPalette.CODE, state.codeWallpaper) {
                        CodeLayer(state, actions, assistant != null, coming, searchFocus.takeIf { codeMode }, onSearchFocusChanged, exit)
                    }
                },
            )

            // The sheets start over with each opening: one that went away with the window must not be
            // seen closing the next time.
            key(countOpenings(leaving)) {
                Box(coming) {
                    Sheet(state.openCategory, motion) { category ->
                        CategoryOverlay(category, state.library.firstOrNull { it.first == category }?.second.orEmpty(), state, actions)
                    }
                    Sheet(Unit.takeIf { state.settingsOpen }, motion) { settingsContent() }
                    if (assistant != null && assistantActions != null) {
                        Sheet(Unit.takeIf { assistant.open }, motion) { AssistantPanel(assistant, assistantActions) }
                    }
                }
            }

            var lastMessage by remember { mutableStateOf("") }
            if (message != null) lastMessage = message
            AnimatedVisibility(
                visible = message != null,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp),
                enter = fadeIn(glide(motion, Timing.NOTIFICATION)) + slideInVertically(glide(motion, Timing.NOTIFICATION, EaseOutBack)) { if (motion == MotionLevel.REDUCED) 0 else it },
                exit = fadeOut(glide(motion, Timing.NOTIFICATION)) + slideOutVertically(glide(motion, Timing.NOTIFICATION)) { if (motion == MotionLevel.REDUCED) 0 else it / 2 },
            ) {
                GlassSurface(shape = RoundedCornerShape(18.dp), tintBoost = 0.2f) {
                    Text(lastMessage, color = palette.content, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }

            LaunchZoomLayer(zoom)
            // A window on its way out takes no more clicks.
            if (leaving) Box(Modifier.fillMaxSize().ignoreClicks())
        }
    }
}

/** Counts up each time the launcher opens. */
@Composable
private fun countOpenings(leaving: Boolean): Int {
    val seen = remember { object { var count = 0; var wasLeaving = leaving } }
    if (seen.wasLeaving && !leaving) seen.count++
    seen.wasLeaving = leaving
    return seen.count
}

/** Shows [content] for [value] while it is not null, coming forward and fading away. */
@Composable
private fun <T : Any> Sheet(value: T?, motion: MotionLevel, content: @Composable (T) -> Unit) {
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = value != null
    val last = held(value, hold = value == null)
    AnimatedVisibility(shown, enter = sheetEnter(motion), exit = sheetExit(motion)) { last?.let { content(it) } }
}

/** The user's own launcher: search, widgets, app pages or the Library, and the dock. */
@Composable
private fun HomeLayer(
    state: LauncherUiState,
    actions: LauncherActions,
    hasAssistant: Boolean,
    /** Makes a full-size layer come forward with the launcher. */
    coming: Modifier,
    /** How far the launcher has opened, 0 to 1. */
    opened: () -> Float,
    searchFocus: FocusRequester?,
    onSearchFocusChanged: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val opening = openingNow(state.focusSearchTick)
    val wallpaper = LocalWallpaper.current
    Box(
        Modifier.fillMaxSize().drawBehind {
            if (wallpaper != null) {
                // The layer fills the window; its own size is known from the very first frame.
                val root = IntSize(size.width.toInt(), size.height.toInt())
                val p = opened()
                if (p < 1f) drawCover(wallpaper.sharp, root, Offset.Zero)
                if (p > 0f) drawCover(wallpaper.blurred, root, Offset.Zero, alpha = p)
            } else {
                drawRect(fallbackGradient(palette.dark))
            }
            if (opened() > 0f) drawRect(palette.scrim, alpha = opened())
        },
    ) {
        Column(coming.padding(top = 36.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SearchField(state, actions, searchFocus, onSearchFocusChanged)
            Spacer(Modifier.height(18.dp))
            SearchOr(state, actions, Modifier.weight(1f)) {
                ModeSwitch(state.viewMode, actions::setViewMode)
                Spacer(Modifier.height(16.dp))
                val motion = LocalMotion.current
                AnimatedContent(
                    targetState = state.viewMode,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = { sideways(motion, forward = targetState.ordinal > initialState.ordinal) },
                    label = "viewMode",
                ) { mode ->
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.settings.showWidgets && mode == ViewMode.HOME) {
                            WidgetRow(state, actions, opening)
                            Spacer(Modifier.height(18.dp))
                        }
                        when {
                            state.loading -> CenterNote("Uygulamalar yükleniyor…")
                            state.apps.isEmpty() -> CenterNote("Hiç uygulama bulunamadı. ~/.local/share/applications ve /usr/share/applications klasörlerini kontrol et.")
                            mode == ViewMode.HOME && state.homeApps.isEmpty() ->
                                CenterNote("Ana ekran boş. Kütüphane'de veya aramada bir uygulamaya sağ tıklayıp \"Ana ekrana ekle\"yi seç.")
                            mode == ViewMode.HOME -> HomePages(state, actions, opening)
                            else -> LibraryGrid(state, actions, opening)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Dock(state, actions)
        }
        CornerButtons(state, actions, hasAssistant, coming)
    }
}

/** True while the launcher opens: only then do icons ripple in, not each time a page is built. */
@Composable
private fun openingNow(tick: Int): Boolean {
    var settled by remember(tick) { mutableStateOf(false) }
    LaunchedEffect(tick) {
        delay(800)
        settled = true
    }
    return !settled
}

/** Code mode: the same search on top of the software tools. */
@Composable
private fun CodeLayer(
    state: LauncherUiState,
    actions: LauncherActions,
    hasAssistant: Boolean,
    /** Makes a full-size layer come forward with the launcher. */
    coming: Modifier,
    searchFocus: FocusRequester?,
    onSearchFocusChanged: (Boolean) -> Unit,
    exit: (Offset) -> Unit,
) {
    Box(Modifier.fillMaxSize().codePage()) {
        Column(coming.padding(top = 36.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SearchField(state, actions, searchFocus, onSearchFocusChanged)
            Spacer(Modifier.height(30.dp))
            SearchOr(state, actions, Modifier.weight(1f)) {
                CodeToolsView(
                    tools = state.codeTools,
                    loading = state.loading,
                    iconSize = state.settings.iconSize.dp,
                    onExit = exit,
                    onSuggestion = actions::openSuggestion,
                    modifier = Modifier.weight(1f),
                ) { app -> AppTile(app, state.settings.iconSize.dp, state.isFavorite(app), actions, onHome = state.isOnHome(app)) }
            }
        }
        CornerButtons(state, actions, hasAssistant, coming)
    }
}

/** Search results while something is typed, [content] otherwise. */
@Composable
private fun SearchOr(state: LauncherUiState, actions: LauncherActions, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val motion = LocalMotion.current
    AnimatedContent(
        targetState = state.query.isNotBlank(),
        modifier = modifier,
        transitionSpec = {
            val enter = fadeIn(glide(motion, Timing.OVERVIEW))
            val exit = fadeOut(glide(motion, Timing.POPUP))
            if (motion == MotionLevel.REDUCED) {
                enter togetherWith exit
            } else {
                (enter + slideInVertically(glide(motion, Timing.OVERVIEW)) { it / 20 }) togetherWith exit
            }
        },
        label = "searchSwap",
    ) { searching ->
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // The results on their way out stay as they were, not those of an empty search.
            if (searching) SearchResults(held(state, hold = state.query.isBlank()), actions, Modifier.weight(1f)) else content()
        }
    }
}

/** Assistant and settings buttons, top right. */
@Composable
private fun CornerButtons(state: LauncherUiState, actions: LauncherActions, hasAssistant: Boolean, coming: Modifier) {
    val palette = LocalPalette.current
    Box(coming, contentAlignment = Alignment.TopEnd) {
    Row(Modifier.padding(top = 36.dp, end = 28.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hasAssistant && state.settings.assistantEnabled) {
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Box(
                Modifier.size(44.dp).pressScale(interaction, 0.86f).floating(hovered, 2.dp).clip(CircleShape)
                    .background(Brush.linearGradient(AURORA))
                    .clickable(interactionSource = interaction, indication = null, onClickLabel = "Asistan") { actions.askAssistant(null) },
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Sparkle, Color.White, size = 20.dp) }
        }
        val settingsInteraction = remember { MutableInteractionSource() }
        val spin by animateFloatAsState(if (state.settingsOpen) 90f else 0f, bouncy(LocalMotion.current), label = "gear")
        GlassSurface(
            modifier = Modifier.size(44.dp).pressScale(settingsInteraction, 0.86f)
                .clickable(interactionSource = settingsInteraction, indication = null) { actions.openSettings(true) },
            shape = CircleShape,
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Settings, palette.content, Modifier.graphicsLayer { rotationZ = spin }, size = 20.dp) }
    }
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = LocalPalette.current.secondary, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
    }
}

@Composable
private fun SearchField(
    state: LauncherUiState,
    actions: LauncherActions,
    /** Null while this field is on its way off the screen: typing goes to the other layer's. */
    activeFocus: FocusRequester?,
    onFocusChanged: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val ownFocus = remember { FocusRequester() }
    val focus = activeFocus ?: ownFocus
    LaunchedEffect(state.focusSearchTick, state.visible) {
        if (state.visible) {
            delay(60)
            try {
                focus.requestFocus()
            } catch (e: IllegalStateException) {
                // Not attached yet; the next show retries.
            }
        }
    }
    val fieldState = rememberTextFieldState(state.query)
    val echo = remember { FieldEcho(state.query) }
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { text -> if (echo.typed(text)) actions.onQueryChange(text) }
    }
    LaunchedEffect(state.query) {
        if (echo.arrived(state.query)) fieldState.setTextAndPlaceCursorAtEnd(state.query)
    }
    GlassSurface(
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.5f).height(52.dp),
        shape = RoundedCornerShape(26.dp),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.Search, palette.secondary, size = 18.dp)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (state.query.isEmpty()) {
                    Text("Ara", color = palette.secondary, fontSize = 17.sp)
                }
                BasicTextField(
                    state = fieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = InputTransformation.maxLengthTrim(80),
                    textStyle = TextStyle(color = palette.content, fontSize = 17.sp),
                    cursorBrush = SolidColor(palette.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    onKeyboardAction = { actions.launchSelected() },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { if (activeFocus != null) onFocusChanged(it.isFocused) },
                )
            }
            if (state.query.isNotEmpty()) {
                Box(Modifier.size(24.dp).clip(CircleShape).clickable { actions.onQueryChange("") }, contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.Close, palette.secondary, size = 14.dp)
                }
            }
        }
    }
}

@Composable
private fun ModeSwitch(mode: ViewMode, onSelect: (ViewMode) -> Unit) {
    val palette = LocalPalette.current
    val motion = LocalMotion.current
    val widths = remember { mutableStateMapOf<Int, Float>() }
    val target = ViewMode.entries.take(mode.ordinal).sumOf { (widths[it.ordinal] ?: 0f).toDouble() }.toFloat()
    val pillX by animateFloatAsState(target, bouncy(motion), label = "pillX")
    val pillW by animateFloatAsState(widths[mode.ordinal] ?: 0f, bouncy(motion), label = "pillW")
    GlassSurface(shape = RoundedCornerShape(20.dp)) {
        Box(Modifier.padding(4.dp)) {
        Box(
            Modifier.matchParentSize().drawBehind {
                if (pillW > 0f) {
                    drawRoundRect(
                        palette.content.copy(alpha = 0.16f),
                        topLeft = Offset(pillX, 0f),
                        size = androidx.compose.ui.geometry.Size(pillW, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                    )
                }
            },
        )
        Row {
            ViewMode.entries.forEach { m ->
                val selected = m == mode
                Row(
                    Modifier
                        .onSizeChanged { widths[m.ordinal] = it.width.toFloat() }
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelect(m) }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphIcon(if (m == ViewMode.HOME) Glyph.Grid else Glyph.Library, if (selected) palette.content else palette.secondary, size = 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(m.displayName, color = if (selected) palette.content else palette.secondary, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        }
    }
}

// --------------------------------------------------------------------- widgets

@Composable
private fun WidgetRow(state: LauncherUiState, actions: LauncherActions, opening: Boolean) {
    val key = state.focusSearchTick
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.staggeredEntrance(0, key, stepMs = 30, enabled = opening)) { ClockWidget() }
        state.battery?.let { Box(Modifier.staggeredEntrance(1, key, stepMs = 30, enabled = opening)) { BatteryWidget(it.percent, it.charging) } }
        state.media?.let { Box(Modifier.staggeredEntrance(2, key, stepMs = 30, enabled = opening)) { MediaWidget(it, actions) } }
        if (state.settings.showSuggestions && state.suggestions.isNotEmpty()) {
            Box(Modifier.staggeredEntrance(3, key, stepMs = 30, enabled = opening)) { SuggestionsWidget(state.suggestions.take(4), actions) }
        }
    }
}

@Composable
private fun ClockWidget() {
    val palette = LocalPalette.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - value % 1_000L)
        }
    }
    GlassSurface(Modifier.height(96.dp), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(
                SimpleDateFormat("EEEE, d MMMM", TurkishLocale).format(Date(now)).replaceFirstChar { it.titlecase(TurkishLocale) },
                color = palette.secondary,
                fontSize = 13.sp,
            )
            Text(SimpleDateFormat("HH:mm", TurkishLocale).format(Date(now)), color = palette.content, fontSize = 44.sp, fontWeight = FontWeight.Light)
        }
    }
}

@Composable
private fun BatteryWidget(percent: Int, charging: Boolean) {
    val palette = LocalPalette.current
    val color = when {
        charging -> Color(0xFF34C759)
        percent <= 20 -> Color(0xFFFF453A)
        else -> palette.content
    }
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(percent) { sweep.animateTo(percent / 100f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    GlassSurface(Modifier.size(96.dp), shape = RoundedCornerShape(26.dp), contentAlignment = Alignment.Center) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(68.dp)) {
                drawArc(palette.content.copy(alpha = 0.15f), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(7.dp.toPx()))
                drawArc(color, -90f, 360f * sweep.value, false, style = androidx.compose.ui.graphics.drawscope.Stroke(7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (charging) GlyphIcon(Glyph.Bolt, color, size = 12.dp)
                Text("%$percent", color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MediaWidget(media: com.liquidglass.desktop.model.MediaInfo, actions: LauncherActions) {
    val palette = LocalPalette.current
    GlassSurface(Modifier.height(96.dp).width(300.dp), shape = RoundedCornerShape(26.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Şimdi Çalıyor", color = palette.secondary, fontSize = 11.sp)
                Text(media.title, color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (media.artist.isNotBlank()) Text(media.artist, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundButton(Glyph.Previous, actions::mediaPrevious)
            RoundButton(if (media.playing) Glyph.Pause else Glyph.Play, actions::mediaPlayPause, big = true)
            RoundButton(Glyph.Next, actions::mediaNext)
        }
    }
}

@Composable
private fun RoundButton(glyph: Glyph, onClick: () -> Unit, big: Boolean = false) {
    val palette = LocalPalette.current
    Box(Modifier.size(if (big) 40.dp else 32.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        GlyphIcon(glyph, palette.content, size = if (big) 20.dp else 15.dp)
    }
}

@Composable
private fun SuggestionsWidget(apps: List<DesktopApp>, actions: LauncherActions) {
    val palette = LocalPalette.current
    GlassSurface(Modifier.height(96.dp), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Sık Kullanılanlar", color = palette.secondary, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                apps.forEach { app ->
                    val launch = launchWithZoom(app) { actions.launch(app) }
                    Box(launch.origin.clip(RoundedCornerShape(12.dp)).clickable(onClick = launch.start)) { AppIcon(app, 48.dp) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ home pages

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HomePages(state: LauncherUiState, actions: LauncherActions, opening: Boolean) {
    val motion = LocalMotion.current
    val pages = remember(state.homeApps, state.pageSize) { state.homeApps.chunked(state.pageSize).ifEmpty { listOf(emptyList()) } }
    val pagerState = rememberPagerState(initialPage = state.page.coerceIn(0, pages.size - 1)) { pages.size }
    LaunchedEffect(state.page, pages.size) {
        val target = state.page.coerceIn(0, pages.size - 1)
        if (pagerState.currentPage == target) return@LaunchedEffect
        if (motion == MotionLevel.REDUCED) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target, animationSpec = glide(motion, Timing.PAGE, EaseOutCubic))
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { actions.setPage(it) }
    }
    var lastWheel by remember { mutableLongStateOf(0L) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(pages.size) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type != PointerEventType.Scroll) continue
                            val delta = event.changes.firstOrNull()?.scrollDelta ?: continue
                            val d = if (abs(delta.x) > abs(delta.y)) delta.x else delta.y
                            val now = System.currentTimeMillis()
                            if (abs(d) >= 0.5f && now - lastWheel > Timing.PAGE) {
                                lastWheel = now
                                actions.setPage(pagerState.currentPage + if (d > 0) 1 else -1)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
            key = { it },
        ) { index ->
            Box(
                Modifier.graphicsLayer {
                    if (motion == MotionLevel.REDUCED) return@graphicsLayer
                    val offset = ((pagerState.currentPage - index) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                    val d = abs(offset)
                    alpha = 1f - d * 0.5f
                    if (motion == MotionLevel.RICH) {
                        val sc = 1f - d * 0.06f
                        scaleX = sc
                        scaleY = sc
                    }
                },
            ) { AppGrid(pages[index], state, actions, index, opening) }
        }
        if (pages.size > 1) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { i ->
                    val selected = i == pagerState.currentPage
                    val w by androidx.compose.animation.core.animateDpAsState(if (selected) 22.dp else 7.dp, glide(motion, Timing.PAGE, EaseOutCubic), label = "dotW")
                    val a by animateFloatAsState(if (selected) 0.95f else 0.35f, glide(motion, Timing.DASH), label = "dotA")
                    Box(
                        Modifier.width(w).height(7.dp).clip(CircleShape)
                            .background(LocalPalette.current.content.copy(alpha = a))
                            .clickable { actions.setPage(i) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppGrid(apps: List<DesktopApp>, state: LauncherUiState, actions: LauncherActions, page: Int, opening: Boolean) {
    val columns = state.settings.columns
    val iconSize = state.settings.iconSize.dp
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 48.dp), contentAlignment = Alignment.TopCenter) {
        val cellWidth = (maxWidth / columns).coerceAtMost(iconSize * 2.2f)
        val cellHeight = (maxHeight / state.settings.rows).coerceAtMost(iconSize * 2f)
        Column {
            apps.chunked(columns).forEachIndexed { r, row ->
                Row {
                    row.forEachIndexed { c, app ->
                        // Ripple outward from the top-left corner each time the launcher opens.
                        Box(
                            Modifier.width(cellWidth).height(cellHeight).staggeredEntrance(r + c, key = state.focusSearchTick * 100 + page, enabled = opening),
                            contentAlignment = Alignment.Center,
                        ) {
                            AppTile(app, iconSize, state.isFavorite(app), actions, onHome = state.isOnHome(app))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: DesktopApp, iconSize: Dp, favorite: Boolean, actions: LauncherActions, onHome: Boolean) = LaunchTile(app, iconSize, onLaunch = { actions.launch(app) }) {
    listOf(
        ContextMenuItem("Aç") { actions.launch(app) },
        ContextMenuItem(if (onHome) "Ana ekrandan kaldır" else "Ana ekrana ekle") { actions.toggleHome(app) },
        ContextMenuItem(if (favorite) "Dock'tan kaldır" else "Dock'a sabitle") { actions.toggleFavorite(app) },
    )
}

/** An app's icon and name; right click opens [menu]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LaunchTile(app: DesktopApp, iconSize: Dp, onLaunch: () -> Unit, menu: () -> List<ContextMenuItem>) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val motion = LocalMotion.current
    val scale by animateFloatAsState(if (hovered && motion != MotionLevel.REDUCED) 1.1f else 1f, bouncy(motion), label = "tileHover")
    val lift by animateFloatAsState(if (hovered && motion == MotionLevel.RICH) 1f else 0f, bouncy(motion), label = "tileLift")
    val launch = launchWithZoom(app, onLaunch)
    ContextMenuArea(items = menu) {
        Column(
            Modifier
                .hoverable(interaction)
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = interaction, indication = null, onClick = launch.start)
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                launch.origin.pressScale(interaction, 0.88f).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationY = -lift * 6.dp.toPx()
                    shadowElevation = lift * 18.dp.toPx()
                    shape = RoundedCornerShape(iconSize * 0.24f)
                    clip = false
                },
            ) { AppIcon(app, iconSize) }
            Spacer(Modifier.height(6.dp))
            Text(
                app.name,
                color = palette.content,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(iconSize * 1.5f),
            )
        }
    }
}

// --------------------------------------------------------------------- library

@Composable
private fun LibraryGrid(state: LauncherUiState, actions: LauncherActions, opening: Boolean) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(250.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        itemsIndexed(state.library, key = { _, it -> it.first.name }) { i, (category, apps) ->
            Box(Modifier.staggeredEntrance(i, key = state.focusSearchTick, stepMs = 25, enabled = opening)) { CategoryCard(category, apps, actions) }
        }
    }
}

@Composable
private fun CategoryCard(category: AppCategory, apps: List<DesktopApp>, actions: LauncherActions) {
    val palette = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GlassSurface(Modifier.size(230.dp), shape = RoundedCornerShape(32.dp)) {
            Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (r in 0 until 2) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (c in 0 until 2) {
                            val index = r * 2 + c
                            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                                if (index == 3 && apps.size > 4) {
                                    MiniCluster(apps.drop(3).take(4)) { actions.openCategory(category) }
                                } else {
                                    apps.getOrNull(index)?.let { app ->
                                        val launch = launchWithZoom(app) { actions.launch(app) }
                                        Box(launch.origin.clip(RoundedCornerShape(18.dp)).clickable(onClick = launch.start)) { AppIcon(app, 80.dp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(category.title, color = palette.content, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MiniCluster(apps: List<DesktopApp>, onClick: () -> Unit) {
    Column(
        Modifier.size(84.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(4.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        apps.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { AppIcon(it, 36.dp) }
            }
        }
    }
}

@Composable
private fun CategoryOverlay(category: AppCategory, apps: List<DesktopApp>, state: LauncherUiState, actions: LauncherActions) {
    val palette = LocalPalette.current
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.openCategory(null) },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.fillMaxWidth(0.7f).fillMaxSize(0.72f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(36.dp),
            tintBoost = 0.1f,
        ) {
            Column(Modifier.fillMaxSize().padding(28.dp)) {
                Text(category.title, color = palette.content, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(16.dp))
                LazyVerticalGrid(columns = GridCells.Adaptive(130.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(apps, key = { it.id }) { app ->
                        Box(contentAlignment = Alignment.Center) { AppTile(app, 64.dp, state.isFavorite(app), actions, onHome = state.isOnHome(app)) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- search

@Composable
private fun SearchResults(state: LauncherUiState, actions: LauncherActions, modifier: Modifier) {
    val palette = LocalPalette.current
    val listState = rememberLazyListState()
    LaunchedEffect(state.selectedIndex) {
        if (state.results.isNotEmpty()) listState.animateScrollToItem(state.selectedIndex.coerceAtLeast(0))
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        GlassSurface(Modifier.widthIn(max = 680.dp).fillMaxWidth(0.6f).heightIn(max = 560.dp), shape = RoundedCornerShape(28.dp), tintBoost = 0.08f) {
            Column {
            if (state.assistantAvailable) AskAssistantRow(state.query, highlighted = state.results.isEmpty()) { actions.askAssistant(state.query) }
            if (state.results.isEmpty()) {
                Text("\"${state.query}\" için uygulama yok. Enter ile asistana sorabilirsin.".takeIf { state.assistantAvailable } ?: "\"${state.query}\" için sonuç yok", color = palette.secondary, fontSize = 15.sp, modifier = Modifier.padding(24.dp))
            } else {
                LazyColumn(state = listState, contentPadding = PaddingValues(8.dp)) {
                    itemsIndexed(state.results, key = { _, app -> app.id }) { index, app ->
                        val selected = index == state.selectedIndex
                        val selAlpha by animateFloatAsState(if (selected) 1f else 0f, glide(LocalMotion.current, Timing.POPUP), label = "sel")
                        val onHome = state.isOnHome(app)
                        val launch = launchWithZoom(app) { actions.launch(app) }
                        ContextMenuArea(items = {
                            listOf(
                                ContextMenuItem("Aç") { actions.launch(app) },
                                ContextMenuItem(if (onHome) "Ana ekrandan kaldır" else "Ana ekrana ekle") { actions.toggleHome(app) },
                            )
                        }) {
                        Row(
                            movingItem().fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .background(palette.selection.copy(alpha = palette.selection.alpha * selAlpha))
                                .clickable(onClick = launch.start)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(launch.origin) { AppIcon(app, 40.dp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.name, color = palette.content, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = app.comment ?: app.genericName
                                if (sub != null) Text(sub, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (selected) Text("↵", color = palette.secondary, fontSize = 16.sp)
                        }
                        }
                    }
                }
            }
            }
        }
    }
}

// ------------------------------------------------------------------------ dock

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Dock(state: LauncherUiState, actions: LauncherActions) {
    val palette = LocalPalette.current
    val apps = state.favorites
    GlassSurface(shape = RoundedCornerShape(30.dp), tintBoost = 0.04f) {
        if (apps.isEmpty()) {
            Text(
                "Dock'a eklemek için bir uygulamaya sağ tıkla",
                color = palette.secondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
            )
        } else {
            var hoveredIndex by remember { mutableStateOf(-1) }
            val motion = LocalMotion.current
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                apps.forEachIndexed { index, app ->
                    val interaction = remember(app.id) { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    LaunchedEffect(hovered) {
                        if (hovered) hoveredIndex = index else if (hoveredIndex == index) hoveredIndex = -1
                    }
                    // macOS-style magnification: the hovered icon grows most, its neighbours a little.
                    val distance = if (hoveredIndex < 0) Int.MAX_VALUE else abs(hoveredIndex - index)
                    val targetScale = when {
                        motion == MotionLevel.REDUCED -> if (distance == 0) 1.15f else 1f
                        distance == 0 -> 1.36f
                        distance == 1 && motion == MotionLevel.RICH -> 1.16f
                        distance == 2 && motion == MotionLevel.RICH -> 1.05f
                        else -> 1f
                    }
                    val scale by animateFloatAsState(targetScale, bouncy(motion), label = "dock")
                    val launch = launchWithZoom(app) { actions.launch(app) }
                    ContextMenuArea(items = {
                        buildList {
                            add(ContextMenuItem("Aç") { actions.launch(app) })
                            if (index > 0) add(ContextMenuItem("Sola taşı") { actions.moveFavorite(app, -1) })
                            if (index < apps.size - 1) add(ContextMenuItem("Sağa taşı") { actions.moveFavorite(app, 1) })
                            add(ContextMenuItem("Dock'tan kaldır") { actions.toggleFavorite(app) })
                        }
                    }) {
                        Box(
                            launch.origin
                                .staggeredEntrance(index, key = state.focusSearchTick)
                                .pressScale(interaction, 0.85f)
                                .hoverable(interaction)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(interactionSource = interaction, indication = null, onClick = launch.start),
                        ) { AppIcon(app, 56.dp) }
                    }
                }
            }
        }
    }
}


@Composable
private fun AskAssistantRow(query: String, highlighted: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).fillMaxWidth()
            .staggeredEntrance(0)
            .pressScale(interaction, 0.97f)
            .clip(RoundedCornerShape(18.dp))
            .background(if (highlighted) palette.selection else palette.content.copy(alpha = 0.05f))
            .shimmer(highlighted, palette.content.copy(alpha = 0.08f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(AURORA)), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Sparkle, Color.White, size = 18.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Asistana sor", color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("\u201c$query\u201d", color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (highlighted) "↵" else "Tab", color = palette.secondary, fontSize = 13.sp)
    }
}
