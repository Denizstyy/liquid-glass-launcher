package com.liquidglass.launcher.ui.screens.home

import com.liquidglass.launcher.ui.widgets.LocalScreenTime
import com.liquidglass.launcher.ui.screens.settings.CarefulBanner
import com.liquidglass.launcher.data.LocalCarefulStart
import androidx.compose.ui.platform.LocalConfiguration
import com.liquidglass.launcher.model.People
import com.liquidglass.launcher.ui.widgets.PeopleActions
import com.liquidglass.launcher.ui.widgets.LocalPeopleActions
import com.liquidglass.launcher.ui.components.hapticsIf
import com.liquidglass.launcher.ui.widgets.Study
import com.liquidglass.launcher.ui.widgets.LocalStudy
import com.liquidglass.launcher.ui.widgets.LocalPhotos
import com.liquidglass.launcher.ui.screens.settings.WallpapersSheet
import com.liquidglass.launcher.ui.widgets.LocalHomeLists
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.liquidglass.launcher.ui.widgets.LocalLockScreen
import com.liquidglass.launcher.lock.ScreenLockService
import com.liquidglass.launcher.model.AccentColor
import com.liquidglass.launcher.ui.widgets.LocalWidgetText
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.liquidglass.launcher.ui.widgets.LocalAppSuggestions
import com.liquidglass.launcher.ui.screens.settings.WhatsNewSheet
import com.liquidglass.launcher.ui.screens.settings.NewsBanner
import com.liquidglass.launcher.data.notifications.LockNotification
import com.liquidglass.launcher.data.notifications.NotificationButton
import com.liquidglass.launcher.ui.components.GlassGlyph
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.ScrollState
import com.liquidglass.launcher.data.apps.OwnIcon
import com.liquidglass.launcher.ui.components.glassTapTarget
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.SwipeDownAction
import androidx.compose.material3.MaterialTheme
import com.liquidglass.launcher.ui.components.fitCell
import com.liquidglass.launcher.ui.components.CellFit
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import android.os.Build
import com.liquidglass.launcher.ui.components.sheetExit
import com.liquidglass.launcher.ui.components.sheetEnter
import com.liquidglass.launcher.ui.components.riseExit
import com.liquidglass.launcher.ui.components.riseEnter
import com.liquidglass.launcher.ui.components.folderExit
import com.liquidglass.launcher.ui.components.folderEnter
import com.liquidglass.launcher.ui.components.held
import com.liquidglass.launcher.ui.components.glide
import com.liquidglass.launcher.ui.components.Timing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleEventEffect
import com.liquidglass.tini.TiniModelInfo
import com.liquidglass.code.CODE_HOLD_RING_MS
import com.liquidglass.code.CodeHoldRing
import com.liquidglass.code.CodeHoldState
import com.liquidglass.code.CodeTheme
import com.liquidglass.code.circleReveal
import com.liquidglass.code.codeModeHold
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.components.LocalMotion
import com.liquidglass.launcher.ui.components.effectiveMotion
import com.liquidglass.launcher.ui.components.entranceKey
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.components.staggeredEntrance
import com.liquidglass.launcher.ui.screens.assistant.AssistantSheet
import com.liquidglass.launcher.ui.screens.code.CodeModeScreen
import androidx.compose.animation.AnimatedVisibility
import com.liquidglass.launcher.ui.widgets.LocalNotificationHub
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import com.liquidglass.launcher.model.PageTransition
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.liquidglass.launcher.data.apps.AppShortcut
import com.liquidglass.launcher.data.apps.IconCache
import com.liquidglass.launcher.data.widgets.LauncherWidgetHostManager
import com.liquidglass.launcher.model.DockStyle
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.isWidget
import com.liquidglass.launcher.model.singleWidgets
import com.liquidglass.launcher.ui.widgets.LocalWorldCities
import androidx.compose.foundation.layout.BoxWithConstraints
import com.liquidglass.launcher.ui.components.AppIconView
import com.liquidglass.launcher.ui.components.LocalBadgeStyle
import com.liquidglass.launcher.ui.components.launcherLabelStyle
import com.liquidglass.launcher.ui.components.ShortcutIconView
import com.liquidglass.launcher.ui.components.BaseIconSize
import com.liquidglass.launcher.ui.components.DoubleTapDetector
import com.liquidglass.launcher.ui.components.BigFolderView
import com.liquidglass.launcher.ui.components.FolderIconView
import com.liquidglass.launcher.ui.components.FolderOverlay
import com.liquidglass.launcher.ui.components.GlassDockView
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.components.PageIndicatorBar
import com.liquidglass.launcher.ui.components.TiniAiButton
import com.liquidglass.launcher.ui.screens.settings.UpdateActions
import com.liquidglass.launcher.ui.screens.settings.UpdateBanner
import com.liquidglass.launcher.update.UpdateState
import com.liquidglass.launcher.ui.components.PressOutcome
import com.liquidglass.launcher.ui.components.RemoveBadge
import com.liquidglass.launcher.ui.components.SetupBadge
import com.liquidglass.launcher.ui.components.awaitPressOutcome
import com.liquidglass.launcher.ui.components.jiggle
import com.liquidglass.launcher.ui.components.launcherItemGestures
import com.liquidglass.launcher.ui.glass.GlassBackdrop
import com.liquidglass.launcher.ui.glass.LocalGlassBackdrop
import com.liquidglass.launcher.ui.glass.drawBackdrop
import com.liquidglass.launcher.ui.screens.library.AppLibraryScreen
import com.liquidglass.launcher.ui.screens.search.SpotlightSearchOverlay
import com.liquidglass.launcher.ui.screens.settings.LauncherSettingsScreen
import com.liquidglass.launcher.ui.screens.settings.TipsSheet
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LiquidGlassTheme
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.AndroidWidgetContainer
import com.liquidglass.launcher.ui.widgets.BuiltInGlassWidget
import com.liquidglass.launcher.ui.widgets.LocalWidgetHost
import com.liquidglass.launcher.ui.widgets.WidgetPickerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max

/** Unread notification counts per package, for icon badges. */
internal val LocalNotificationBadges = staticCompositionLocalOf<Map<String, Int>> { emptyMap() }

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    iconCache: IconCache,
    widgetHost: LauncherWidgetHostManager,
    onExternalEvent: (LauncherEvent) -> Unit,
    onWallpaperScroll: (fraction: Float, pageCount: Int) -> Unit,
    onSystemBarsLight: (Boolean) -> Unit,
    onGridCellSize: (widthPx: Float, heightPx: Float) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val wallpaper by viewModel.wallpaper.collectAsStateWithLifecycle()
    val codeWallpaper by viewModel.codeWallpaper.collectAsStateWithLifecycle()
    val notifications by viewModel.notificationHub.state.collectAsStateWithLifecycle()
    val lockPermissions by viewModel.lockPermissions.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val dismissedUpdate by viewModel.dismissedUpdate.collectAsStateWithLifecycle()
    val updateActions = remember(viewModel) {
        object : UpdateActions {
            override fun check() = viewModel.checkForUpdate()
            override fun download() = viewModel.downloadUpdate()
            override fun install() = viewModel.installUpdate()
            override fun dismiss() = viewModel.dismissUpdateBanner()
            override fun openNews() = viewModel.openNews(fromSettings = false)
            override fun closeNews() = viewModel.closeNews()
        }
    }
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refreshSuggestions()
        onPauseOrDispose { }
    }
    val screenTime by viewModel.screenTime.collectAsStateWithLifecycle()
    val hasNews by viewModel.hasNews.collectAsStateWithLifecycle()
    val crashReport by viewModel.crashReport.collectAsStateWithLifecycle()
    val lockStatus by viewModel.lockStatus.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistant.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Replays the icon entrance each time the launcher comes back to the front.
    var entranceTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { entranceTick++ }

    // Code mode is a look laid over the user's own: the same glass, dark, over its own backdrop.
    val codeMode = state.isCodeMode
    val codeSettings = remember(state.settings) { state.settings.copy(themeMode = GlassThemeMode.DARK_GLASS) }
    val codePalette = (codeWallpaper ?: wallpaper).palette
    val codeAccent = Color(CodeTheme.ACCENT)
    val codePage = remember { Brush.verticalGradient(listOf(Color(CodeTheme.PAGE_TOP), Color(CodeTheme.PAGE_BOTTOM))) }

    LiquidGlassTheme(
        settings = if (codeMode) codeSettings else state.settings,
        palette = if (codeMode) codePalette else wallpaper.palette,
        accent = if (codeMode) codeAccent else null,
    ) {
        val style = LocalGlassStyle.current
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val lifecycleOwner = LocalLifecycleOwner.current

        val homePages = state.layout.pages.size.coerceAtLeast(1)
        val homePagesState = rememberUpdatedState(homePages)
        val pagerState = rememberPagerState(initialPage = 0) { homePagesState.value + 1 }
        val shownPages = remember { mutableIntStateOf(0) }
        val viewport = remember { mutableStateOf(IntSize.Zero) }
        val parallax: () -> Float = remember(pagerState) {
            {
                val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
                val last = (homePagesState.value - 1).coerceAtLeast(1)
                (position / last).coerceIn(0f, 1f)
            }
        }
        val backdrop = remember(wallpaper.images) {
            GlassBackdrop(wallpaper.images.sharp, wallpaper.images.blurredSmall, viewport, parallax)
        }
        val codeImages = codeWallpaper?.images
        val codeBackdrop = remember(codeImages) { GlassBackdrop(codeImages?.sharp, codeImages?.blurredSmall, viewport) { 0f } }

        val plain = LocalGlassStyle.current.plain
        val dragState = remember { DragDropState() }
        val stateRef = rememberUpdatedState(state)
        val motion = remember(state.settings.motionLevel, entranceTick) { effectiveMotion(context, state.settings.motionLevel) }
        val motionRef = rememberUpdatedState(motion)
        val searchReveal = remember { Animatable(0f) }
        val folderAnim = animateFloatAsState(
            targetValue = if (state.openFolderId != null) 1f else 0f,
            animationSpec = glide(motion, Timing.OVERVIEW),
            label = "folderDim",
        )
        val modalOpen = state.overlay !is Overlay.None && state.overlay !is Overlay.Search
        val covered = state.overlay != Overlay.None || state.openFolderId != null
        val modalAnim = animateFloatAsState(
            targetValue = if (modalOpen) 1f else 0f,
            animationSpec = glide(motion, Timing.OVERVIEW),
            label = "modalDim",
        )
        // Outside the sheet, so that a question asked in between does not lose the place.
        val settingsScroll = remember(state.settingsVisit) { ScrollState(0) }
        val folderBounds = remember { HashMap<String, Rect>() }
        val iconSize: Dp = BaseIconSize * state.settings.iconScale
        val gridFit = remember { mutableStateOf<CellFit?>(null) }

        // --- code mode ---------------------------------------------------------------------
        val hold = remember { CodeHoldState() }
        // The mode opens as a circle from under the finger and folds back into its exit button.
        val codeReveal = remember { Animatable(0f) }
        val codeOrigin = remember { mutableStateOf(Offset.Unspecified) }
        LaunchedEffect(codeMode, state.isReady) {
            val target = if (codeMode) 1f else 0f
            if (!state.isReady || motion == MotionLevel.REDUCED) {
                codeReveal.snapTo(target)
            } else {
                codeReveal.animateTo(target, tween(if (codeMode) 620 else 420, easing = FastOutSlowInEasing))
            }
            viewModel.releaseCodeWallpaper()
        }
        val holding by remember { derivedStateOf { hold.position != null } }
        LaunchedEffect(holding) {
            if (holding) {
                delay(CODE_HOLD_RING_MS)
                viewModel.prepareCodeWallpaper()
            } else if (codeReveal.value == 0f) {
                viewModel.releaseCodeWallpaper()
            }
        }
        val homeShown by remember { derivedStateOf { codeReveal.value < 1f } }
        val codeShown by remember { derivedStateOf { codeReveal.value > 0f } }

        SideEffect { onSystemBarsLight(style.lightSystemBars && !modalOpen && state.openFolderId == null) }

        // --- one-shot events -------------------------------------------------------------
        LaunchedEffect(viewModel, pagerState, lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.Main.immediate) {
                    viewModel.events.collect { event ->
                        when (event) {
                            is LauncherEvent.ScrollToPage -> {
                                // A page the view model just added counts only once the pager shows it: scrolled to
                                // sooner, its place still belongs to the App Library, and the pager stays with that.
                                if (!stateRef.value.isCodeMode) {
                                    withTimeoutOrNull(PAGES_WAIT_MS) {
                                        snapshotFlow { shownPages.intValue }.first { it == viewModel.uiState.value.layout.pages.size.coerceAtLeast(1) }
                                    }
                                }
                                val target = event.page.coerceIn(0, viewModel.uiState.value.layout.pages.size.coerceAtLeast(1))
                                if (stateRef.value.isCodeMode) {
                                    // The pages are not on the screen, and scrolling would wait for them.
                                    pagerState.requestScrollToPage(target)
                                } else if (event.animate && motionRef.value != MotionLevel.REDUCED) {
                                    launch { pagerState.animateScrollToPage(target, animationSpec = glide(motionRef.value, Timing.PAGE, EaseOutCubic)) }
                                } else {
                                    pagerState.scrollToPage(target)
                                }
                            }
                            LauncherEvent.HideKeyboard -> {
                                keyboard?.hide()
                                focusManager.clearFocus(force = true)
                            }
                            else -> onExternalEvent(event)
                        }
                    }
                }
            }
        }

        LaunchedEffect(pagerState) {
            // Adding or removing a page can turn the page in view into the library, or the other way round.
            snapshotFlow { pagerState.settledPage to homePagesState.value }
                .collect { (page, homeCount) -> viewModel.onCurrentPageChanged(page, page >= homeCount) }
        }
        LaunchedEffect(pagerState) {
            snapshotFlow { parallax() }
                .distinctUntilChanged()
                .collect { onWallpaperScroll(it, homePagesState.value) }
        }
        LaunchedEffect(state.overlay) {
            val open = state.overlay == Overlay.Search
            searchReveal.animateTo(if (open) 1f else 0f, glide(motion, Timing.OVERVIEW))
        }

        // --- drag & drop -------------------------------------------------------------------
        val mergeRadius = with(density) { 34.dp.toPx() }
        val dockSlop = with(density) { 18.dp.toPx() }
        val edgePx = with(density) { 28.dp.toPx() }
        val hoverTarget: State<DropTarget> = remember {
            derivedStateOf {
                val payload = dragState.payload
                if (payload == null || dragState.isHeld) {
                    DropTarget.None
                } else {
                    val s = stateRef.value
                    val item = payload.item
                    val uninstallAllowed = item is HomeItem.App && s.canUninstallDragged(item)
                    resolveDropTarget(dragState, s.layout, pagerState.currentPage, s.grid, uninstallAllowed, mergeRadius, dockSlop)
                }
            }
        }
        val onRelease: (Boolean) -> Unit = remember(viewModel) {
            { cancelled ->
                val target = hoverTarget.value
                val held = dragState.isHeld
                dragState.end()?.let {
                    if (!held) viewModel.onDrop(it, target) else if (!cancelled) viewModel.onHeldInPlace(it)
                }
            }
        }
        LaunchedEffect(dragState) {
            snapshotFlow { dragState.isDragging && dragState.inFolder && !dragState.isHeld && !dragState.folderRect.contains(dragState.position) }
                .collect { left ->
                    if (left) {
                        dragState.leaveFolder()
                        viewModel.closeFolder()
                    }
                }
        }
        LaunchedEffect(dragState, pagerState) {
            snapshotFlow {
                if (!dragState.isDragging || dragState.isHeld || dragState.inFolder) {
                    0
                } else {
                    val g = dragState.gridRect
                    val p = dragState.position
                    if (p.y < g.top || p.y > g.bottom) 0 else edgeDirection(p.x, viewport.value.width.toFloat(), edgePx)
                }
            }.distinctUntilChanged().collectLatest { direction ->
                if (direction == 0) return@collectLatest
                delay(420)
                while (true) {
                    val target = (pagerState.currentPage + direction).coerceIn(0, homePagesState.value - 1)
                    if (target == pagerState.currentPage) break
                    pagerState.animateScrollToPage(target, animationSpec = glide(motionRef.value, Timing.PAGE, EaseOutCubic))
                    delay(650)
                }
            }
        }

        CompositionLocalProvider(
            LocalMotion provides motion,
            LocalHapticFeedback provides hapticsIf(state.settings.haptics),
            LocalGlassBackdrop provides if (codeMode) codeBackdrop else backdrop,
            LocalIconCache provides iconCache,
            LocalWidgetHost provides widgetHost,
            LocalWorldCities provides state.settings.worldCities,
            LocalAppSuggestions provides suggestions,
            LocalScreenTime provides screenTime,
            LocalWidgetText provides viewModel::setWidgetText,
            LocalPhotos provides viewModel.photos,
            LocalPeopleActions provides remember(viewModel) { PeopleActions(viewModel::callPerson, viewModel::pickPerson) },
            LocalHomeLists provides remember(state.layout) { LayoutEngine.widgets(state.layout).filterIsInstance<HomeItem.BuiltInWidget>() },
            LocalStudy provides remember(state.settings.studyUntil, state.settings.focusApps, state.settings.studied) {
                Study(state.settings.studyUntil, state.settings.focusApps.size, viewModel::startStudy, viewModel::stopStudy, viewModel::openStudyApps, state.settings.studied)
            },
            LocalLockScreen provides if (ScreenLockService.SUPPORTED) viewModel::lockNow else null,
            LocalNotificationHub provides viewModel.notificationHub,
            LocalBadgeStyle provides state.settings.badgeStyle,
            LocalNotificationBadges provides if (state.settings.notificationBadges) notifications.badges else emptyMap(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewport.value = it }
                    .dragTracker(dragState, onMoved = viewModel::onDragStarted, onRelease = onRelease),
            ) {
                // The home layer shrinks a little under a sheet; past its edges code mode shows its own
                // page, not the phone's wallpaper.
                if (codeMode && !homeShown) Spacer(Modifier.fillMaxSize().background(codePage))
                // The same for a backdrop of the launcher's own: the phone's wallpaper would frame it.
                if (homeShown && backdrop.hasImage) {
                    Spacer(
                        Modifier.fillMaxSize().drawBehind {
                            if (max(searchReveal.value, max(folderAnim.value, modalAnim.value)) > 0.002f) drawBackdrop(backdrop, Offset.Zero, useBlurred = true)
                        },
                    )
                }
                // Home layer: wallpaper + pages + dock. Blurs and recedes under overlays.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .codeModeHold(
                            hold = hold,
                            enabled = {
                                val s = stateRef.value
                                s.isReady && !s.isCodeMode && s.overlay == Overlay.None && s.openFolderId == null &&
                                    pagerState.currentPage < homePagesState.value
                            },
                            onHeld = { position ->
                                codeOrigin.value = position
                                dragState.end()
                                viewModel.enterCodeMode()
                            },
                        )
                        .graphicsLayer {
                            val dim = max(searchReveal.value, max(folderAnim.value, modalAnim.value))
                            if (dim > 0.002f) {
                                val radius = 26.dp.toPx() * dim
                                // Android 11 and older cannot blur, and plain glass is there to spare the phone: fade
                                // instead, or text would lie on text.
                                val fades = plain || Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                                renderEffect = if (fades) null else BlurEffect(radius, radius, TileMode.Clamp)
                                alpha = if (fades) 1f - 0.85f * dim else 1f
                                val s = 1f - 0.05f * dim
                                scaleX = s
                                scaleY = s
                            } else {
                                renderEffect = null
                                alpha = 1f
                                scaleX = 1f
                                scaleY = 1f
                            }
                        }
                        // What lies under a sheet cannot be touched, so a screen reader must not wander into it either.
                        .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier),
                ) {
                    if (homeShown) {
                        LiquidGlassTheme(settings = state.settings, palette = wallpaper.palette) {
                            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                                if (backdrop.hasImage) {
                                    Spacer(
                                        Modifier
                                            .fillMaxSize()
                                            .drawBehind { drawBackdrop(backdrop, Offset.Zero, useBlurred = false) },
                                    )
                                }
                                HomeContent(
                                    state = unchanged(state.forHome()),
                                    pagerState = pagerState,
                                    dragState = dragState,
                                    hoverTarget = hoverTarget,
                                    iconSize = iconSize,
                                    folderBounds = folderBounds,
                                    viewModel = viewModel,
                                    onPagesShown = { shownPages.intValue = it },
                                    onGridCellSize = onGridCellSize,
                                    entranceTick = entranceTick,
                                    onIconFit = { gridFit.value = it },
                                    update = update,
                                    dismissedUpdate = dismissedUpdate,
                                    updateActions = updateActions,
                                    hasNews = hasNews,
                                    onSearchDrag = { dy ->
                                        scope.launch {
                                            val distance = with(density) { 220.dp.toPx() }
                                            searchReveal.snapTo((searchReveal.value + dy / distance).coerceIn(0f, 1f))
                                        }
                                    },
                                    onSearchDragEnd = { velocityY ->
                                        scope.launch {
                                            if (searchReveal.value > 0.35f || velocityY > 900f) {
                                                viewModel.openSearch()
                                                searchReveal.animateTo(1f, glide(motionRef.value, Timing.OVERVIEW))
                                            } else {
                                                searchReveal.animateTo(0f, glide(motionRef.value, Timing.OVERVIEW))
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    if (codeShown) {
                        LiquidGlassTheme(settings = codeSettings, palette = codePalette, accent = codeAccent) {
                            CompositionLocalProvider(LocalGlassBackdrop provides codeBackdrop) {
                                Box(Modifier.fillMaxSize().circleReveal({ codeReveal.value }, { codeOrigin.value })) {
                                    Spacer(
                                        Modifier
                                            .fillMaxSize()
                                            .drawBehind {
                                                drawRect(codePage)
                                                drawBackdrop(codeBackdrop, Offset.Zero, useBlurred = false)
                                            },
                                    )
                                    CodeModeScreen(
                                        tools = state.codeTools,
                                        iconSize = iconSize,
                                        assistantEnabled = state.settings.assistantEnabled,
                                        onExit = { center ->
                                            codeOrigin.value = center
                                            viewModel.exitCodeMode()
                                        },
                                        onAppTap = viewModel::onAppTap,
                                        onAppLongPress = viewModel::showAppActions,
                                        onSuggestion = viewModel::openSuggestion,
                                        onSearch = viewModel::openSearch,
                                        onAssistant = { viewModel.openAssistant() },
                                        banner = {
                                            val place = Modifier.padding(top = 6.dp)
                                            if (LocalCarefulStart.current) CarefulBanner(viewModel::endCarefulStart, place) else UpdateBanner(update, dismissedUpdate, updateActions, place)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Dimming scrim.
                Spacer(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = max(searchReveal.value * 0.6f, max(folderAnim.value, modalAnim.value)) * 0.32f
                        }
                        .background(Color.Black),
                )

                // Edit-mode bar.
                AnimatedVisibility(
                    visible = state.isJiggleMode && !dragState.isDragging && state.openFolderId == null && !modalOpen,
                    enter = fadeIn(glide(motion, Timing.FOLDER)) + slideInVertically(glide(motion, Timing.FOLDER)) { if (motion == MotionLevel.REDUCED) 0 else -it / 2 },
                    exit = fadeOut(glide(motion, Timing.FOLDER)) + slideOutVertically(glide(motion, Timing.FOLDER)) { if (motion == MotionLevel.REDUCED) 0 else -it / 2 },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    if (state.selected.isNotEmpty()) {
                        SelectionBar(
                            count = state.selected.size,
                            onFolder = viewModel::folderFromSelected,
                            onGather = viewModel::gatherSelected,
                            onRemove = viewModel::removeSelected,
                            onClear = viewModel::clearSelection,
                        )
                        return@AnimatedVisibility
                    }
                    JiggleTopBar(
                        onAddWidget = { viewModel.openWidgetPicker() },
                        onPages = if (state.layout.pages.any { it.items.isNotEmpty() }) viewModel::openPages else null,
                        onSettings = { viewModel.openSettings() },
                        onDone = viewModel::exitJiggle,
                    )
                }

                AnimatedVisibility(
                    visible = dragState.isDragging && !dragState.isHeld,
                    enter = fadeIn(glide(motion, Timing.FOLDER)) + slideInVertically(glide(motion, Timing.FOLDER)) { if (motion == MotionLevel.REDUCED) 0 else -it },
                    exit = fadeOut(glide(motion, Timing.FOLDER)) + slideOutVertically(glide(motion, Timing.FOLDER)) { if (motion == MotionLevel.REDUCED) 0 else -it },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    val item = dragState.payload?.item
                    val showUninstall = item is HomeItem.App && state.canUninstallDragged(item)
                    DropZonesBar(state = dragState, hovered = hoverTarget.value, showUninstall = showUninstall)
                }

                // "X kaldırıldı", with the way back.
                val removed = held(state.removed, hold = state.removed == null)
                AnimatedVisibility(
                    visible = state.removed != null && !modalOpen && !dragState.isDragging,
                    enter = fadeIn(glide(motion, Timing.FOLDER)),
                    exit = fadeOut(glide(motion, Timing.FOLDER)),
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 150.dp),
                ) {
                    UndoPill(removed.orEmpty(), onUndo = viewModel::undoRemoval)
                }

                // Folder.
                val openFolder = state.openFolderId?.let { LayoutEngine.findFolder(state.layout, it) }
                val shownFolder = remember { mutableStateOf<HomeItem.Folder?>(null) }
                if (openFolder != null && shownFolder.value != openFolder) shownFolder.value = openFolder
                val folderOrigin = remember(state.openFolderId, viewport.value) {
                    val bounds = state.openFolderId?.let { folderBounds[it] }
                    val vp = viewport.value
                    if (bounds == null || vp.width == 0 || vp.height == 0) {
                        TransformOrigin.Center
                    } else {
                        TransformOrigin(bounds.center.x / vp.width, bounds.center.y / vp.height)
                    }
                }
                AnimatedVisibility(
                    // Its names would show through the sheet above it.
                    visible = openFolder != null && state.overlay !is Overlay.FolderApps,
                    enter = folderEnter(motion, folderOrigin),
                    exit = folderExit(motion, folderOrigin),
                ) {
                    val folder = shownFolder.value
                    if (folder != null) {
                        FolderOverlay(
                            folder = folder.folder,
                            apps = state.apps,
                            iconSize = iconSize,
                            isJiggle = state.isJiggleMode,
                            dragState = dragState,
                            draggedTo = { (hoverTarget.value as? DropTarget.InFolder)?.index },
                            onDismiss = viewModel::closeFolder,
                            onRename = { viewModel.renameFolder(folder.id, it) },
                            onAppTap = { app, bounds -> viewModel.onAppTap(app, bounds) },
                            onAppDragStart = { app, info ->
                                val payload = DragPayload(HomeItem.App(LayoutEngine.newId("app"), app.key), DragSource.Folder(folder.id))
                                if (state.settings.lockLayout) {
                                    viewModel.onHeldInPlace(payload)
                                } else {
                                    dragState.start(payload, info, arranging = state.isJiggleMode)
                                    if (state.isJiggleMode) viewModel.onDragStarted(payload)
                                }
                            },
                            onRemoveFromFolder = { key -> viewModel.moveOutOfFolder(folder.id, key) },
                            isBig = folder.big,
                            onResize = { big: Boolean -> viewModel.resizeFolder(folder.id, big) }
                                .takeUnless { state.settings.lockLayout || LayoutEngine.pageIndexOf(state.layout, folder.id) < 0 },
                            onAdd = { viewModel.chooseForFolder(folder.id) }.takeUnless { state.settings.lockLayout },
                            onColor = { color: AccentColor? -> viewModel.colorFolder(folder.id, color) }.takeUnless { state.settings.lockLayout },
                            onAppMenu = { app ->
                                viewModel.onHeldInPlace(DragPayload(HomeItem.App(LayoutEngine.newId("app"), app.key), DragSource.Folder(folder.id)))
                            },
                        )
                    }
                }

                // Spotlight.
                val searchVisible by remember { derivedStateOf { searchReveal.value > 0.001f } }
                if (searchVisible || state.overlay == Overlay.Search) {
                    SpotlightSearchOverlay(
                        progress = { searchReveal.value },
                        isOpen = state.overlay == Overlay.Search,
                        query = state.searchQuery,
                        results = state.searchResults,
                        iconSize = iconSize,
                        onQueryChange = viewModel::onQueryChange,
                        onSubmit = viewModel::launchBestMatch,
                        onAppTap = viewModel::onAppTap,
                        onAppLongPress = viewModel::showAppActions,
                        onWebSearch = viewModel::webSearch,
                        onStoreSearch = viewModel::storeSearch,
                        onDismiss = viewModel::closeSearch,
                        recentApps = state.recentApps,
                        webEnabled = state.settings.searchWeb,
                        onCopyAnswer = viewModel::copyAnswer,
                        onDirect = viewModel::openDirect,
                        onShortcut = viewModel::openFound,
                        onNote = viewModel::openNote,
                        onPhoneSetting = viewModel::openPhoneSetting,
                        onLauncherSetting = viewModel::openLauncherSetting,
                        assistantEnabled = state.settings.assistantEnabled,
                        onAskAssistant = viewModel::askAssistantFromSearch,
                        onOpenAssistant = { viewModel.openAssistant() },
                    )
                }

                // Claude assistant.
                AnimatedVisibility(
                    visible = state.overlay == Overlay.Assistant,
                    enter = riseEnter(motion),
                    exit = riseExit(motion),
                ) {
                    AssistantSheet(state = assistantState, actions = viewModel.assistant, download = viewModel.modelDownload)
                }

                // Modal glass sheets.
                AnimatedVisibility(
                    visible = state.overlay is Overlay.RemoveConfirm,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    // Keeps the item while the sheet fades out.
                    val asked = (state.overlay as? Overlay.RemoveConfirm)?.itemId
                    val itemId = held(asked, hold = asked == null)
                    val found = remember(itemId, state.layout) { itemId?.let { LayoutEngine.findItem(state.layout, it) } }
                    val item = held(found, hold = found == null)
                    RemovalSheet(
                        item = item,
                        apps = state.apps,
                        onRemoveFromHome = { itemId?.let(viewModel::removeFromHome) },
                        onUninstall = { app -> viewModel.requestUninstall(app) },
                        onDismiss = viewModel::dismissOverlay,
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.AppActions,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    // Keeps the last app, and what could be done with it, while the sheet fades out.
                    val asked = state.overlay as? Overlay.AppActions
                    val overlay = held(asked, hold = asked == null)
                    val app = held(asked?.let { state.apps[it.appKey] }, hold = asked == null)
                    val place = held(asked?.let { appPlace(state.layout, it, state.grid, state.settings.lockLayout).copy(appLocked = it.appKey in state.settings.lockedApps) }, hold = asked == null)
                    AppActionsSheet(
                        app = app,
                        place = place ?: AppPlace(),
                        notifications = held(asked?.takeIf { it.appKey !in state.settings.lockedApps }?.let { menu -> notifications.byPackage[state.apps[menu.appKey]?.packageKey] }.orEmpty(), hold = asked == null).orEmpty(),
                        shortcuts = state.appShortcuts,
                        hasWidgets = state.appHasWidgets,
                        actions = remember(viewModel, overlay, app) {
                            object : AppActions {
                                override fun open() {
                                    viewModel.dismissOverlay()
                                    app?.let { viewModel.onAppTap(it, null) }
                                }
                                override fun openShortcut(shortcut: AppShortcut) = viewModel.openShortcut(shortcut)
                                override fun openNotification(key: String) {
                                    viewModel.dismissOverlay()
                                    if (!viewModel.notificationHub.open(key)) app?.let { viewModel.onAppTap(it, null) }
                                }
                                override fun clearNotification(key: String) = viewModel.notificationHub.dismiss(key)
                                override fun pressButton(notification: LockNotification, button: NotificationButton) = viewModel.pressButton(notification, button)
                                override fun pinShortcut(shortcut: AppShortcut) = viewModel.pinShortcut(shortcut)
                                override fun addToHome() { overlay?.let { viewModel.addToHome(it.appKey) } }
                                override fun addToDock() { overlay?.let { viewModel.addToDock(it) } }
                                override fun moveOffDock() { overlay?.let { viewModel.moveOffDock(it) } }
                                override fun takeOutOfFolder() { overlay?.let { viewModel.takeOutOfFolder(it) } }
                                override fun removeFromHome() { overlay?.itemId?.let(viewModel::removeFromHome) }
                                override fun editHome() = viewModel.editHome()
                                override fun rename() { app?.let(viewModel::askNewName) }
                                override fun changeIcon() { app?.let(viewModel::askNewIcon) }
                                override fun changeCategory() { app?.let(viewModel::askNewCategory) }
                                override fun hide() { app?.let(viewModel::hideApp) }
                                override fun lock() { app?.let(viewModel::lockApp) }
                                override fun unlock() { app?.let(viewModel::unlockApp) }
                                override fun widgets() { app?.let(viewModel::openWidgetPicker) }
                                override fun appDetails() { app?.let(viewModel::openAppDetails) }
                                override fun uninstall() { app?.let(viewModel::requestUninstall) }
                                override fun dismiss() = viewModel.dismissOverlay()
                            }
                        },
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.ResetConfirm,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    ConfirmSheet(
                        title = "Ana ekran düzeni sıfırlansın mı?",
                        message = "Ana ekranda yalnızca saat ve beş sistem uygulaması kalır; klasörler ve widget'lar kaldırılır. Uygulamalar silinmez, Kütüphane'de durur.",
                        confirmLabel = "Düzeni Sıfırla",
                        onConfirm = viewModel::resetLayout,
                        onDismiss = viewModel::dismissOverlay,
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.SettingsResetConfirm,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    ConfirmSheet(
                        title = "Tüm ayarlar sıfırlansın mı?",
                        message = "Görünüm, ana ekran, kilit ekranı, hareket ve Tini AI ayarların varsayılana döner. " +
                            "Klasörlerin, widget'ların ve indirilen Tini modeli silinmez; ızgara değişirse simgelerin yeri kayabilir. " +
                            "Bugünkü ayarlarını saklamak için önce Yedekleme bölümünden yedek al.",
                        confirmLabel = "Ayarları Sıfırla",
                        onConfirm = viewModel::resetSettings,
                        onDismiss = viewModel::dismissOverlay,
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.ModelDeleteConfirm,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    ConfirmSheet(
                        title = "Tini'nin modeli silinsin mi?",
                        message = "Telefonda ${TiniModelInfo.gb(TiniModelInfo.SIZE)} yer açılır. Yeniden sohbet etmek için modeli baştan indirmen gerekir; " +
                            "uygulama açma, alarm ve hesap gibi komutlar modelsiz de çalışır.",
                        confirmLabel = "Modeli Sil",
                        onConfirm = viewModel::deleteAssistantModel,
                        onDismiss = viewModel::dismissOverlay,
                    )
                }
                var restore by remember { mutableStateOf<Overlay.RestoreConfirm?>(null) }
                (state.overlay as? Overlay.RestoreConfirm)?.let { restore = it }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.RestoreConfirm,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    ConfirmSheet(
                        title = "Yedek geri yüklensin mi?",
                        message = restore?.text.orEmpty(),
                        confirmLabel = "Geri Yükle",
                        onConfirm = viewModel::restoreBackup,
                        onDismiss = viewModel::dismissOverlay,
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.ScreenLockAccess,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    ConfirmSheet(
                        title = "Çift dokunup kilitlemek için izin gerekli",
                        message = SCREEN_LOCK_ACCESS_TEXT,
                        confirmLabel = "Ayarları Aç",
                        onConfirm = viewModel::openScreenLockAccess,
                        onDismiss = viewModel::dismissOverlay,
                        destructive = false,
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.WorldCities,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    WorldCitiesSheet(state.settings.worldCities, viewModel::toggleWorldCity, viewModel::dismissOverlay)
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.EditWidget,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    val asked = (state.overlay as? Overlay.EditWidget)?.let { open ->
                        LayoutEngine.widgets(state.layout).firstOrNull { it.id == open.itemId } as? HomeItem.BuiltInWidget
                    }
                    val widget = held(asked, hold = asked == null)
                    when (widget?.type) {
                        BuiltInWidgetType.NOTE, BuiltInWidgetType.TODO -> NoteSheet(
                            widget,
                            { viewModel.setWidgetText(widget.id, it) },
                            viewModel::dismissOverlay,
                            reminds = state.settings.remindTodos,
                            onRemind = viewModel::setRemindTodos,
                            onShare = viewModel::shareText,
                        )
                        BuiltInWidgetType.PEOPLE -> PeopleSheet(
                            widget,
                            { viewModel.setWidgetText(widget.id, People.without(widget.text, it.number)) },
                            { viewModel.pickPerson(widget.id) },
                            viewModel::dismissOverlay,
                        )
                        BuiltInWidgetType.CARDS -> CardsSheet(widget, remember { java.time.LocalDate.now().toEpochDay() }, { viewModel.setWidgetText(widget.id, it) }, viewModel::dismissOverlay)
                        BuiltInWidgetType.MARKS -> MarksSheet(widget, { viewModel.setWidgetText(widget.id, it) }, viewModel::dismissOverlay)
                        BuiltInWidgetType.HABITS -> HabitsSheet(widget, { viewModel.setWidgetText(widget.id, it) }, viewModel::dismissOverlay)
                        BuiltInWidgetType.TIMETABLE -> TimetableSheet(widget, { day, written -> viewModel.setLessons(widget.id, day, written) }, viewModel::dismissOverlay, state.settings.lessonReminders, viewModel::setLessonReminders, viewModel::shareText)
                        BuiltInWidgetType.COUNTDOWN ->
                            CountdownSheet(widget, { viewModel.setWidgetText(widget.id, it) }, { viewModel.setWidgetDay(widget.id, it) }, viewModel::dismissOverlay)
                        else -> Unit
                    }
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.WidgetStack,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    val asked = (state.overlay as? Overlay.WidgetStack)?.let { LayoutEngine.findItem(state.layout, it.itemId) as? HomeItem.WidgetStack }
                    val stack = held(asked, hold = asked == null)
                    if (stack != null) {
                        WidgetStackSheet(
                            stack = stack,
                            onMove = { widget, by -> viewModel.moveInStack(stack.id, widget.id, by) },
                            onSetUp = viewModel::setUpAgain,
                            onTakeOut = { viewModel.takeFromStack(stack.id, it.id) },
                            onRemove = { viewModel.removeFromStack(stack.id, it.id) },
                            onDismiss = viewModel::dismissOverlay,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.Reply,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    val asked = state.overlay as? Overlay.Reply
                    held(asked, hold = asked == null)?.let { ReplySheet(it, viewModel::sendReply, viewModel::dismissOverlay) }
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.RenameApp,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    val asked = (state.overlay as? Overlay.RenameApp)?.let { state.apps[it.appKey] }
                    val app = held(asked, hold = asked == null)
                    if (app != null) RenameAppSheet(app, { viewModel.renameApp(app, it) }, viewModel::dismissOverlay)
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.ChangeCategory,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    val asked = (state.overlay as? Overlay.ChangeCategory)?.let { state.apps[it.appKey] }
                    val app = held(asked, hold = asked == null)
                    if (app != null) CategorySheet(app, app.key in state.settings.appCategories, { viewModel.changeCategory(app, it) }, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay == Overlay.Tips, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    TipsSheet(viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay is Overlay.WhatsNew, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    WhatsNewSheet(viewModel::dismissOverlay)
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.HiddenApps,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    HiddenAppsSheet(state.settings.hiddenApps.mapNotNull(state.apps::get), viewModel::unhideApp, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay is Overlay.FocusApps, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    ChosenAppsSheet("Odakta sorulacak uygulamalar", state.allApps, state.settings.focusApps, viewModel::toggleFocusApp, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay == Overlay.ScreenTime, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    val week by viewModel.screenWeek.collectAsStateWithLifecycle()
                    ScreenTimeSheet(week, state.settings.appLimits, viewModel::limitApp, remember { viewModel.hasPhoneScreenTime() }.let { if (it) viewModel::openPhoneScreenTime else null }, viewModel::openUnusedApps, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay == Overlay.UnusedApps, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    val unused by viewModel.unusedApps.collectAsStateWithLifecycle()
                    // One that was removed goes from the list at once.
                    UnusedAppsSheet(unused?.filter { it.app.key in state.apps }, viewModel::removeUnused, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay == Overlay.LockPrivateApps, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    ChosenAppsSheet("Kilit ekranında içeriği gizlenecekler", state.allApps, state.settings.lockPrivateApps, viewModel::toggleLockPrivateApp, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay is Overlay.FocusAsk, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    val ask = held(state.overlay as? Overlay.FocusAsk, hold = state.overlay !is Overlay.FocusAsk)
                    if (ask != null) FocusAskSheet(ask, viewModel::openDespiteFocus, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay == Overlay.Wallpapers, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    WallpapersSheet(viewModel::useWallpaper, viewModel::dismissOverlay, state.settings.dailyWallpaper, viewModel::setDailyWallpaper)
                }
                AnimatedVisibility(visible = state.overlay is Overlay.FolderApps, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    val id = held((state.overlay as? Overlay.FolderApps)?.folderId, hold = state.overlay !is Overlay.FolderApps)
                    val into = id?.let { LayoutEngine.findFolder(state.layout, it) }
                    if (into != null) FolderAppsSheet(into.folder, state.allApps, { viewModel.addToFolder(into.id, it) }, viewModel::dismissOverlay)
                }
                AnimatedVisibility(visible = state.overlay == Overlay.LockedApps, enter = sheetEnter(motion), exit = sheetExit(motion)) {
                    LockedAppsSheet(state.settings.lockedApps.mapNotNull(state.apps::get), viewModel::unlockListed, viewModel::dismissOverlay)
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.LocalBackups,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    val shown = state.overlay as? Overlay.LocalBackups
                    LocalBackupsSheet(held(shown?.list.orEmpty(), hold = shown == null), viewModel::pickLocalBackup, viewModel::dismissOverlay)
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.Pages,
                    enter = sheetEnter(motion),
                    exit = sheetExit(motion),
                ) {
                    PagesSheet(state.layout, state.grid, viewModel::movePage, viewModel::tidyPage, viewModel::folderPage, viewModel::restorePages, viewModel::dismissOverlay)
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.ChangeIcon,
                    enter = riseEnter(motion),
                    exit = riseExit(motion),
                ) {
                    val asked = (state.overlay as? Overlay.ChangeIcon)?.let { state.apps[it.appKey] }
                    val app = held(asked, hold = asked == null)
                    if (app != null) {
                        IconPickerSheet(
                            app = app,
                            chosen = state.settings.appIcons[app.key]?.let(OwnIcon::of),
                            packs = state.iconPacks,
                            onPick = { viewModel.changeIcon(app, it) },
                            onPicture = { viewModel.pickIconPicture(app) },
                            onDismiss = viewModel::dismissOverlay,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = state.overlay is Overlay.WidgetPicker,
                    enter = riseEnter(motion),
                    exit = riseExit(motion),
                ) {
                    val picker = held(state.overlay as? Overlay.WidgetPicker, hold = state.overlay !is Overlay.WidgetPicker)
                    WidgetPickerSheet(
                        of = picker?.app,
                        providers = state.widgetProviders,
                        onAddBuiltIn = viewModel::addBuiltInWidget,
                        onAddAndroid = viewModel::requestAndroidWidget,
                        cellsOf = { entry ->
                            val grid = state.grid
                            if (entry.cellsX > 0 && entry.cellsY > 0) {
                                entry.cellsX.coerceAtMost(grid.columns) to entry.cellsY.coerceAtMost(grid.rows)
                            } else {
                                val page = dragState.gridRect
                                widgetHost.spanFor(entry.minWidthPx, entry.minHeightPx, page.width / grid.columns, page.height / grid.rows, grid.columns, grid.rows)
                            }
                        },
                        onDismiss = viewModel::dismissOverlay,
                    )
                }
                AnimatedVisibility(
                    visible = state.overlay == Overlay.Settings,
                    enter = riseEnter(motion),
                    exit = riseExit(motion),
                ) {
                    LauncherSettingsScreen(
                        settings = state.settings,
                        scroll = settingsScroll,
                        startAt = state.settingsVisit.section,
                        iconPacks = state.iconPacks,
                        wallpaper = wallpaper,
                        onUpdate = viewModel::updateSettings,
                        onClose = viewModel::dismissOverlay,
                        onSetDefaultLauncher = viewModel::openDefaultLauncherSettings,
                        onChangeWallpaper = viewModel::openWallpaperPicker,
                        onRequestWallpaperAccess = viewModel::requestWallpaperAccess,
                        onAddWidget = { viewModel.openWidgetPicker() },
                        onHiddenApps = viewModel::openHiddenApps,
                        onLockedApps = viewModel::openLockedApps,
                        onFocusApps = viewModel::openFocusApps,
                        onLockPrivateApps = viewModel::openLockPrivateApps,
                        onWallpapers = viewModel::openWallpapers,
                        onTips = viewModel::openTips,
                        onNews = { viewModel.openNews(fromSettings = true) },
                        hasCrashReport = crashReport != null,
                        onSendCrashReport = viewModel::sendCrashReport,
                        onDeleteCrashReport = viewModel::forgetCrashReport,
                        onResetLayout = viewModel::requestReset,
                        onSaveBackup = viewModel::saveBackup,
                        onPickBackup = viewModel::pickBackup,
                        onLocalBackups = viewModel::openLocalBackups,
                        onResetSettings = viewModel::requestSettingsReset,
                        lockPermissions = lockPermissions,
                        onLockScreenEnabled = viewModel::setLockScreenEnabled,
                        onDoubleTap = viewModel::setDoubleTap,
                        onScreenLockAccess = viewModel::explainScreenLockAccess,
                        onOpenOverlayPermission = viewModel::openOverlayPermission,
                        onOpenNotificationAccess = viewModel::openNotificationAccess,
                        onPreviewLockScreen = viewModel::previewLockScreen,
                        lockStatus = lockStatus,
                        onOpenBackgroundStart = viewModel::openBackgroundStartPermission,
                        onOpenBatteryOptimization = viewModel::openBatteryOptimization,
                        assistantModel = assistantState.model,
                        onOpenAssistant = { viewModel.openAssistant() },
                        onAssistantModel = { viewModel.openAssistant() },
                        onDeleteAssistantModel = viewModel::requestModelDelete,
                        update = update,
                        updateActions = updateActions,
                    )
                }

                CodeHoldRing(hold)

                // Floating drag preview on top of everything.
                DragPreview(dragState) { item ->
                    ItemVisual(
                        item = item,
                        state = state,
                        iconSize = gridFit.value?.iconSize ?: iconSize,
                        isMergeTarget = false,
                        badge = null,
                        showLabel = gridFit.value?.showLabel ?: state.settings.showLabels,
                    )
                    // The other picked ones come along.
                    if (state.selected.size > 1 && item.id in state.selected) CountMark(state.selected.size, Modifier.align(Alignment.TopEnd))
                }
            }
        }
    }
}

/** The same instance for as long as [value] equals it, so that what takes it is skipped at once. */
@Composable
private fun <T : Any> unchanged(value: T): T {
    val last = remember { arrayOf<Any>(value) }
    if (last[0] != value) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T
}

/** How far, in pages, a page that does not slide is moved back. A page at rest beside the screen must not lie, unseen, over the one in view. */
private fun stayInPlace(transition: PageTransition, offset: Float): Float = when {
    abs(offset) >= 1f -> 0f
    transition == PageTransition.FADE || transition == PageTransition.DEPTH && offset < 0f -> offset
    else -> 0f
}

/** [offset]: how far the page is to the left (above 0) or the right of the screen, in pages. */
private fun GraphicsLayerScope.turnPage(transition: PageTransition, offset: Float) {
    when (transition) {
        PageTransition.SLIDE -> Unit
        PageTransition.CUBE -> {
            transformOrigin = TransformOrigin(if (offset > 0f) 1f else 0f, 0.5f)
            rotationY = -90f * offset
            cameraDistance = 24f
            scaleX = 1f
            scaleY = 1f
        }
        // The page on the right waits behind and comes forward; the one on the left slides away over it.
        PageTransition.DEPTH -> if (offset < 0f) {
            scaleX = 1f + offset * 0.25f
            scaleY = scaleX
            alpha = 1f + offset
        } else {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
        }
        PageTransition.FADE -> alpha = (1f - abs(offset) * 1.6f).coerceAtLeast(0f)
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    pagerState: PagerState,
    dragState: DragDropState,
    hoverTarget: State<DropTarget>,
    iconSize: Dp,
    folderBounds: MutableMap<String, Rect>,
    viewModel: HomeViewModel,
    onPagesShown: (Int) -> Unit,
    onGridCellSize: (Float, Float) -> Unit,
    entranceTick: Int,
    onSearchDrag: (Float) -> Unit,
    onSearchDragEnd: (Float) -> Unit,
    onIconFit: (CellFit) -> Unit,
    update: UpdateState = UpdateState.Idle,
    dismissedUpdate: Int = 0,
    updateActions: UpdateActions? = null,
    hasNews: Boolean = false,
) {
    val motion = LocalMotion.current
    val pages = state.layout.pages
    val homePageCount = pages.size.coerceAtLeast(1)
    SideEffect { onPagesShown(homePageCount) }
    val grid = state.grid
    // Held sideways a phone is low: the rows get what the dock and the dots can spare.
    val low = LocalConfiguration.current.screenHeightDp < LOW_SCREEN
    Column(Modifier.fillMaxSize()) {
        Spacer(
            Modifier
                .statusBarsPadding()
                // The bar over it holds text, so it grows with the font size.
                .height(if (state.isJiggleMode) 52.dp + 24.dp * (LocalDensity.current.fontScale - 1f).coerceIn(0f, 1f) else 8.dp),
        )
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .spotlightPullGesture(
                    enabled = !state.isJiggleMode && state.overlay == Overlay.None && state.openFolderId == null,
                    dragState = dragState,
                    onDrag = onSearchDrag,
                    onDragEnd = onSearchDragEnd,
                    onSwipeUp = viewModel::onSwipeUp,
                    onPull = if (state.settings.swipeDown == SwipeDownAction.SEARCH) null else viewModel::onPullDown,
                ),
        ) {
            val labelHeight = with(LocalDensity.current) { labelLineHeight().toDp() }
            val fit = fitCell(
                cellWidth = (maxWidth - GridPaddingX * 2) / grid.columns,
                cellHeight = (maxHeight - GridPaddingY * 2) / grid.rows,
                iconSize = iconSize,
                labelHeight = labelHeight,
                wantLabel = state.settings.showLabels,
            )
            SideEffect { onIconFit(fit) }
            val transition = state.settings.pageTransition
            val cells = unchanged(state.forCells())
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                key = { index ->
                    if (index >= homePageCount) "app_library" else pages.getOrNull(index)?.id ?: "home_placeholder_$index"
                },
            ) { index ->
                Box(
                    Modifier
                        .fillMaxSize()
                        // The next page comes from behind the one that leaves.
                        .zIndex(if (transition == PageTransition.DEPTH) -index.toFloat() else 0f)
                        // By itself, outside the layer that fades: that one is cut to where it lies when Android draws without the GPU.
                        .graphicsLayer {
                            val offset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                            translationX = if (motion == MotionLevel.REDUCED) 0f else stayInPlace(transition, offset) * size.width
                        }
                        .graphicsLayer {
                            // Pages slide side by side and dim a little on their way out.
                            val offset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                            val d = abs(offset).coerceIn(0f, 1f)
                            // A moving page is drawn once into a texture that then slides, instead of
                            // painting every glass layer and icon again on each frame.
                            compositingStrategy = if (d > 0f && d < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                            if (motion == MotionLevel.REDUCED) return@graphicsLayer
                            val rich = motion == MotionLevel.RICH
                            val s = 1f - d * (if (rich) 0.06f else 0f)
                            scaleX = s
                            scaleY = s
                            alpha = 1f - d * (if (rich) 0.4f else 0.25f)
                            if (d > 0f && d < 1f) turnPage(transition, offset)
                        },
                ) {
                if (index < homePageCount) {
                    // Before the layout loads (or if it is empty) show an empty first page, never a second library.
                    val page = pages.getOrNull(index) ?: HomePage("home_placeholder_$index")
                    HomePageGrid(
                        page = page,
                        pageIndex = index,
                        grid = grid,
                        state = cells,
                        fit = fit,
                        dragState = dragState,
                        hoverTarget = hoverTarget,
                        pagerState = pagerState,
                        folderBounds = folderBounds,
                        viewModel = viewModel,
                        onGridCellSize = onGridCellSize,
                        entranceTick = entranceTick,
                    )
                } else {
                    AppLibraryScreen(
                        library = state.library,
                        allApps = state.allApps,
                        iconSize = iconSize,
                        onAppTap = viewModel::onAppTap,
                        onAppLongPress = viewModel::showAppActions,
                        isInView = { pagerState.settledPage == index },
                        isCovered = state.overlay != Overlay.None || state.openFolderId != null || state.isCodeMode,
                    )
                }
                }
            }
        }
        if (updateActions != null && !state.isJiggleMode) {
            val place = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp)
            if (LocalCarefulStart.current) CarefulBanner(viewModel::endCarefulStart, place) else if (hasNews) NewsBanner(updateActions, place) else UpdateBanner(update, dismissedUpdate, updateActions, place)
        }
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = if (low) 3.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PageIndicatorBar(
                pagerState = pagerState,
                homePageCount = homePageCount,
                onSearchClick = viewModel::openSearch,
                onEdit = viewModel::enterJiggle,
            )
            // Tini AI rides beside the page dots so it is one tap away on every page.
            if (state.settings.assistantEnabled && !state.isJiggleMode) {
                TiniAiButton(onClick = viewModel::openAssistant)
            }
        }
        val dockIconSize = (BaseIconSize * state.settings.dockIconScale).let { if (low) minOf(it, LowDockIcon) else it }
        GlassDockView(
            height = dockIconSize + if (low) 10.dp else 28.dp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            onSlotsBoundsChanged = { dragState.dockRect = it },
            style = state.settings.dockStyle,
        ) {
            if (state.layout.dock.isEmpty()) {
                Spacer(Modifier.weight(1f))
            }
            val cells = unchanged(state.forCells())
            state.layout.dock.forEachIndexed { dockIndex, item ->
                key(item.id) {
                    HomeItemCell(
                        entrance = dockIndex + 2,
                        entranceKey = entranceTick,
                        item = item,
                        source = DragSource.Dock,
                        state = cells,
                        iconSize = dockIconSize,
                        showLabel = false,
                        dragState = dragState,
                        hoverTarget = hoverTarget,
                        folderBounds = folderBounds,
                        viewModel = viewModel,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
        if (state.settings.dockStyle != DockStyle.WIDE) {
            Spacer(
                Modifier
                    .navigationBarsPadding()
                    .height(if (low) 4.dp else 10.dp),
            )
        }
    }
}

/** In dp; no upright phone is this low. */
private const val LOW_SCREEN = 440
private val LowDockIcon = 46.dp
private val GridPaddingX = 14.dp
private val GridPaddingY = 4.dp

/** Height in pixels of one line of an icon's label, at the font size the user chose. */
@Composable
private fun labelLineHeight(): Int {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val label = launcherLabelStyle()
    return remember(measurer, label, LocalDensity.current) { measurer.measure("Ağ", label, maxLines = 1).size.height }
}

@Composable
private fun HomePageGrid(
    page: HomePage,
    pageIndex: Int,
    grid: GridConfig,
    state: HomeUiState,
    fit: CellFit,
    dragState: DragDropState,
    hoverTarget: State<DropTarget>,
    pagerState: PagerState,
    folderBounds: MutableMap<String, Rect>,
    viewModel: HomeViewModel,
    onGridCellSize: (Float, Float) -> Unit,
    entranceTick: Int,
) {
    val haptics = LocalHapticFeedback.current
    val isJiggle by rememberUpdatedState(state.isJiggleMode)
    val style = LocalGlassStyle.current
    val entranceKey = entranceKey(entranceTick) { pagerState.currentPage == pageIndex }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = GridPaddingX, vertical = GridPaddingY)
            .pointerInput(viewModel) {
                // Empty-space gestures: long press enters edit mode, tap leaves it, double tap locks.
                val taps = DoubleTapDetector(viewConfiguration.doubleTapTimeoutMillis, 100.dp.toPx())
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val outcome = awaitPressOutcome(down, allowDragStart = false, longPressEnabled = true)
                    if (outcome != PressOutcome.Tap || isJiggle) taps.reset()
                    when (outcome) {
                        PressOutcome.Tap -> if (isJiggle) {
                            viewModel.onEditSpaceTap()
                        } else if (taps.tap(down.uptimeMillis, currentEvent.changes.first().uptimeMillis, down.position)) {
                            viewModel.onEmptySpaceDoubleTap()
                        }
                        PressOutcome.LongPress -> if (!isJiggle && !dragState.isDragging) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.enterJiggle()
                        }
                        else -> Unit
                    }
                }
            }
            .onGloballyPositioned { coords ->
                if (pagerState.currentPage == pageIndex && abs(pagerState.currentPageOffsetFraction) < 0.01f) {
                    val bounds = coords.boundsInRoot()
                    if (bounds.width > 0f) {
                        dragState.gridRect = bounds
                        onGridCellSize(bounds.width / grid.columns, bounds.height / grid.rows)
                    }
                }
            }
            .drawBehind {
                // Drop ghost for the hovered cell on this page.
                val target = hoverTarget.value
                val payload = dragState.payload
                if (target is DropTarget.Cell && target.page == pageIndex && target.mergeWithId == null && payload != null) {
                    val cellW = size.width / grid.columns
                    val cellH = size.height / grid.rows
                    val sx = payload.item.spanX.coerceAtMost(grid.columns)
                    val sy = payload.item.spanY.coerceAtMost(grid.rows)
                    val inset = 6.dp.toPx()
                    val topLeft = Offset(target.x * cellW + inset, target.y * cellH + inset)
                    val ghost = Size(cellW * sx - inset * 2, cellH * sy - inset * 2)
                    val radius = CornerRadius(22.dp.toPx())
                    drawRoundRect(Color.White.copy(alpha = if (style.isLight) 0.18f else 0.10f), topLeft, ghost, radius)
                    drawRoundRect(Color.White.copy(alpha = 0.35f), topLeft, ghost, radius, style = Stroke(1.dp.toPx()))
                }
            },
    ) {
        HomeGridLayout(items = page.items, grid = grid, modifier = Modifier.fillMaxSize()) {
            page.items.forEach { item ->
                key(item.id) {
                    HomeItemCell(
                        // Ripple outward from the top-left corner, row by row.
                        entrance = item.y * grid.columns + item.x,
                        entranceKey = entranceKey,
                        item = item,
                        source = DragSource.Page(pageIndex),
                        state = state,
                        iconSize = fit.iconSize,
                        showLabel = fit.showLabel,
                        dragState = dragState,
                        hoverTarget = hoverTarget,
                        folderBounds = folderBounds,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        if (state.isJiggleMode && !dragState.isDragging) {
            val widgets = page.items.filter { it.isWidget }
            val host = LocalWidgetHost.current
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val cellWidth = constraints.maxWidth.toFloat() / grid.columns
                val cellHeight = constraints.maxHeight.toFloat() / grid.rows
                HomeGridLayout(items = widgets, grid = grid, modifier = Modifier.fillMaxSize()) {
                    widgets.forEach { item ->
                        key(item.id) {
                            Box(Modifier.fillMaxSize()) {
                                val singles = item.singleWidgets
                                val infos = remember(singles.map { it.id }) { singles.map { widget -> (widget as? HomeItem.AndroidWidget)?.let { host.providerInfo(it.appWidgetId) } } }
                                val hasSetup = item is HomeItem.WidgetStack || hasSetup(item, infos.firstOrNull(), host)
                                if (hasSetup) SetupBadge(onClick = { viewModel.setUpAgain(item) }, modifier = Modifier.align(Alignment.TopEnd))
                                val each = singles.mapIndexed { i, widget -> spanLimits(widget, infos[i], cellWidth, cellHeight, grid) }
                                val limits = if (item is HomeItem.WidgetStack) stackLimits(item, each) else each.first()
                                if (!limits.isFixed) {
                                    ResizeGrip(item, limits, cellWidth, cellHeight, { x, y -> viewModel.resizeWidget(item.id, x, y) }, Modifier.align(Alignment.BottomEnd))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Places each child at its item's cell; children must map 1:1 (in order) to [items]. */
@Composable
private fun HomeGridLayout(items: List<HomeItem>, grid: GridConfig, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
        val cellW = width / grid.columns
        val cellH = height / grid.rows
        val placeables = measurables.mapIndexed { index, measurable ->
            val item = items.getOrNull(index)
            val sx = (item?.spanX ?: 1).coerceIn(1, grid.columns)
            val sy = (item?.spanY ?: 1).coerceIn(1, grid.rows)
            measurable.measure(Constraints.fixed((cellW * sx).coerceAtLeast(0), (cellH * sy).coerceAtLeast(0)))
        }
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val item = items.getOrNull(index) ?: return@forEachIndexed
                placeable.place(item.x.coerceIn(0, grid.columns - 1) * cellW, item.y.coerceIn(0, grid.rows - 1) * cellH)
            }
        }
    }
}

@Composable
private fun HomeItemCell(
    item: HomeItem,
    source: DragSource,
    state: HomeUiState,
    iconSize: Dp,
    showLabel: Boolean,
    dragState: DragDropState,
    hoverTarget: State<DropTarget>,
    folderBounds: MutableMap<String, Rect>,
    viewModel: HomeViewModel,
    modifier: Modifier,
    entrance: Int = 0,
    entranceKey: Any? = Unit,
) {
    val isJiggleState = rememberUpdatedState(state.isJiggleMode)
    val isLockedState = rememberUpdatedState(state.settings.lockLayout)
    val isMergeTarget by remember(item.id) { derivedStateOf { hoverTarget.value.mergeId == item.id } }
    val selectable = state.isJiggleMode && (item is HomeItem.App || item is HomeItem.Shortcut)
    val selected = item.id in state.selected
    val badge: (@Composable () -> Unit)? = if (state.isJiggleMode && state.selected.isNotEmpty()) {
        // While some are picked, nothing else is one tap away from being removed.
        { if (selectable) SelectionMark(selected) }
    } else if (state.isJiggleMode) {
        { RemoveBadge(onClick = { viewModel.requestRemove(item.id) }, name = itemName(item, state)) }
    } else {
        null
    }
    Box(
        modifier = modifier
            .staggeredEntrance(entrance, entranceKey)
            .graphicsLayer { alpha = if (dragState.payload?.item?.id == item.id) 0f else 1f }
            .then(
                if (item is HomeItem.Folder) {
                    Modifier.onGloballyPositioned { folderBounds[item.id] = it.boundsInRoot() }
                } else {
                    Modifier
                },
            )
            .launcherItemGestures(
                key = item.id,
                allowDragStart = { isJiggleState.value },
                onTap = { bounds -> viewModel.onItemTap(item, bounds) },
                onDragStart = { info ->
                    val payload = DragPayload(item, source)
                    if (isLockedState.value) {
                        viewModel.onHeldInPlace(payload)
                        return@launcherItemGestures
                    }
                    dragState.start(payload, info, arranging = isJiggleState.value)
                    if (isJiggleState.value) viewModel.onDragStarted(payload)
                },
                pass = if (item.singleWidgets.any { it is HomeItem.AndroidWidget }) PointerEventPass.Initial else PointerEventPass.Main,
                opens = item is HomeItem.App || item is HomeItem.Shortcut || item is HomeItem.Folder || (item is HomeItem.BuiltInWidget && item.type.opens),
                onMenu = { if (!isJiggleState.value) viewModel.onHeldInPlace(DragPayload(item, source)) },
                // A long press that starts on a widget's button is still for the widget.
                overButtons = item.isWidget || item is HomeItem.Folder && item.big,
                tapLabel = if (!selectable) "Aç" else if (selected) "Seçimi kaldır" else "Seç",
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bounce = if (state.isJiggleMode || item is HomeItem.AndroidWidget || item is HomeItem.WidgetStack) Modifier else Modifier.pressBounce()
        Box(Modifier.jiggle(state.isJiggleMode, item.id.hashCode()).then(bounce), contentAlignment = Alignment.Center) {
            ItemVisual(item, state, iconSize, isMergeTarget, badge, showLabel, viewModel::openSearch, viewModel::setUpWidget, viewModel::onAppTap, viewModel::showInStack, { viewModel.onItemTap(it, null) })
        }
    }
}

private fun itemName(item: HomeItem, state: HomeUiState): String = when (item) {
    is HomeItem.App -> state.apps[item.appKey]?.label ?: "Uygulama"
    is HomeItem.Folder -> item.folder.name
    is HomeItem.Shortcut -> item.label
    is HomeItem.BuiltInWidget -> item.type.displayName
    is HomeItem.AndroidWidget -> "Widget"
    is HomeItem.WidgetStack -> "Widget yığını"
}

/** A widget grows a little while another is held over it to be stacked. */
@Composable
private fun Modifier.stackTarget(active: Boolean): Modifier {
    val scale = animateFloatAsState(if (active) 1.05f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), label = "stackTarget")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Visual of a home item without gestures (also used by the drag preview). */
@Composable
private fun ItemVisual(
    item: HomeItem,
    state: HomeUiState,
    iconSize: Dp,
    isMergeTarget: Boolean,
    badge: (@Composable () -> Unit)?,
    showLabel: Boolean = state.settings.showLabels,
    onOpenSearch: () -> Unit = {},
    onSetUpWidget: (HomeItem.AndroidWidget) -> Unit = {},
    onAppTap: ((AppInfo, Rect?) -> Unit)? = null,
    onShown: (stackId: String, index: Int) -> Unit = { _, _ -> },
    onOpenWidget: ((HomeItem) -> Unit)? = null,
) {
    when (item) {
        is HomeItem.App -> {
            val app = state.apps[item.appKey]
            if (app != null) {
                val scale = animateFloatAsState(
                    targetValue = if (isMergeTarget) 1.12f else 1f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
                    label = "mergeTarget",
                )
                AppIconView(
                    app = app,
                    iconSize = iconSize,
                    showLabel = showLabel,
                    badge = badge,
                    notificationCount = LocalNotificationBadges.current[app.packageKey] ?: 0,
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
                )
            }
        }
        is HomeItem.Shortcut -> ShortcutIconView(
            item = item,
            app = remember(item.packageName, state.apps) { state.apps.values.firstOrNull { it.packageKey == item.packageName } },
            iconSize = iconSize,
            showLabel = showLabel,
            badge = badge,
        )
        is HomeItem.Folder -> if (item.big) {
            BigFolderView(item.folder, state.apps, showLabel, onAppTap.takeUnless { state.isJiggleMode }, LocalNotificationBadges.current, isMergeTarget = isMergeTarget, badge = badge)
        } else FolderIconView(
            folder = item.folder,
            apps = state.apps,
            iconSize = iconSize,
            showLabel = showLabel,
            isMergeTarget = isMergeTarget,
            badge = badge,
            notificationCount = LocalNotificationBadges.current.let { counts ->
                item.folder.appKeys.mapNotNull { state.apps[it]?.packageKey }.distinct().sumOf { counts[it] ?: 0 }
            },
        )
        is HomeItem.BuiltInWidget -> Box(Modifier.fillMaxSize().stackTarget(isMergeTarget).padding(6.dp)) {
            BuiltInGlassWidget(item = item, onOpenSearch = onOpenSearch, modifier = Modifier.fillMaxSize())
            // In edit mode the widget is moved as a whole; its buttons stay out of reach underneath.
            if (state.isJiggleMode) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
            }
            if (badge != null) Box(Modifier.align(Alignment.TopStart)) { badge() }
        }
        is HomeItem.AndroidWidget -> Box(Modifier.fillMaxSize().stackTarget(isMergeTarget).padding(6.dp)) {
            AndroidWidgetContainer(item = item, interactive = !state.isJiggleMode, onSetUp = onSetUpWidget, modifier = Modifier.fillMaxSize())
            if (badge != null) Box(Modifier.align(Alignment.TopStart)) { badge() }
        }
        is HomeItem.WidgetStack -> Box(Modifier.fillMaxSize().stackTarget(isMergeTarget)) {
            WidgetStackView(item, swipes = !state.isJiggleMode, onShown = { onShown(item.id, it) }) { widget ->
                // The cell is not a button for screen readers here, so each widget is its own.
                val opens = onOpenWidget != null && !state.isJiggleMode && widget is HomeItem.BuiltInWidget && widget.type.opens
                Box(if (opens) Modifier.semantics(mergeDescendants = true) { role = Role.Button; onClick("Aç") { onOpenWidget?.invoke(widget); true } } else Modifier) {
                    ItemVisual(widget, state, iconSize, isMergeTarget = false, badge = null, onOpenSearch = onOpenSearch, onSetUpWidget = onSetUpWidget)
                }
            }
            if (badge != null) Box(Modifier.align(Alignment.TopStart).padding(6.dp)) { badge() }
        }
    }
}

/**
 * Pull-down anywhere on the home pages to reveal Spotlight, swipe up for the App Library. Only
 * claims vertical movement that nothing else (pager, drag layer, library list) consumed.
 */
private fun Modifier.spotlightPullGesture(
    enabled: Boolean,
    dragState: DragDropState,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onSwipeUp: () -> Unit,
    /** Takes the pull down instead of Spotlight, once per pull. */
    onPull: (() -> Unit)?,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(onPull != null) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var total = Offset.Zero
            var claimed = false
            var up = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (dragState.isDragging) return@awaitEachGesture
                tracker.addPosition(change.uptimeMillis, change.position)
                if (!change.pressed) break
                val delta = change.positionChange()
                if (!claimed) {
                    if (change.isConsumed) return@awaitEachGesture
                    total += delta
                    if (!up && total.y < -slop && -total.y > abs(total.x) * 1.4f) up = true
                    if (up) {
                        change.consume()
                        continue
                    }
                    if (total.y > slop && total.y > abs(total.x) * 1.4f) {
                        claimed = true
                        if (onPull != null) onPull()
                    } else if (abs(total.x) > slop || total.y < -slop) {
                        return@awaitEachGesture
                    }
                }
                if (claimed) {
                    change.consume()
                    if (onPull == null) onDrag(delta.y)
                }
            }
            if (claimed && onPull == null) onDragEnd(tracker.calculateVelocity().y)
            if (up && total.y < 0f && (total.y < -120.dp.toPx() || tracker.calculateVelocity().y < -900f)) onSwipeUp()
        }
    }
}

@Composable
private fun UndoPill(done: String, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xF01C1C22))
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            done,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(start = 18.dp),
        )
        Text(
            "Geri al",
            style = MaterialTheme.typography.labelLarge,
            color = Color(0xFF64B5FF),
            modifier = Modifier.glassTapTarget(onUndo).padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}

/** Takes the place of the edit bar while icons are picked. */
@Composable
private fun SelectionBar(count: Int, onFolder: () -> Unit, onGather: () -> Unit, onRemove: () -> Unit, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassPillButton(onClick = onClear, glyph = Glyph.Close, text = "$count", contentDescription = "$count öğe seçili: seçimi bırak")
        GlassPillButton(onClick = onFolder, text = "Klasör")
        GlassPillButton(onClick = onGather, text = "Buraya taşı")
        GlassPillButton(onClick = onRemove, text = "Kaldır", destructive = true)
    }
}

/** Several picked icons on the move are not one app to uninstall. */
private fun HomeUiState.canUninstallDragged(item: HomeItem.App): Boolean =
    apps[item.appKey]?.isSystemApp == false && !(selected.size > 1 && item.id in selected)

@Composable
private fun CountMark(count: Int, modifier: Modifier) {
    Box(
        modifier.size(26.dp).clip(CircleShape).background(LocalGlassStyle.current.accent),
        contentAlignment = Alignment.Center,
    ) { Text("$count", style = MaterialTheme.typography.labelMedium, color = Color.White) }
}

@Composable
private fun SelectionMark(selected: Boolean) {
    val style = LocalGlassStyle.current
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (selected) style.accent else Color.Black.copy(alpha = 0.35f))
            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) { if (selected) GlassGlyph(Glyph.Check, Color.White, size = 13.dp) }
}

@Composable
private fun JiggleTopBar(onAddWidget: () -> Unit, onPages: (() -> Unit)?, onSettings: () -> Unit, onDone: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassPillButton(onClick = onAddWidget, glyph = Glyph.Plus, text = "Widget")
            if (onPages != null) GlassPillButton(onClick = onPages, glyph = Glyph.Grid, contentDescription = "Sayfaları düzenle")
            GlassPillButton(onClick = onSettings, glyph = Glyph.Gear, contentDescription = "Ayarlar")
        }
        GlassPillButton(onClick = onDone, text = "Bitti", accent = true)
    }
}

/** Longest wait for the pager to show a page that was just added or removed. */
private const val PAGES_WAIT_MS = 500L
