package com.liquidglass.launcher.ui.screens.lock

import java.time.ZoneId
import java.time.Instant
import com.liquidglass.launcher.ui.widgets.lessonLine
import com.liquidglass.launcher.ui.widgets.dueCount
import com.liquidglass.launcher.model.HomeItem
import androidx.compose.foundation.layout.FlowRow
import com.liquidglass.launcher.ui.components.NotificationButtons
import com.liquidglass.launcher.data.notifications.NotificationButton
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.TextAutoSize
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.data.notifications.LockNotification
import com.liquidglass.launcher.data.notifications.MediaState
import com.liquidglass.launcher.data.notifications.byApp
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.glassTapTarget
import kotlinx.coroutines.delay
import com.liquidglass.launcher.data.notifications.NotificationsState
import com.liquidglass.launcher.data.registerSystemReceiver
import com.liquidglass.launcher.data.unregisterSystemReceiver
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockNotificationPrivacy
import com.liquidglass.launcher.model.LockClockFont
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.model.LockClockStyle
import com.liquidglass.launcher.model.hexColorArgb
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.MediaGlassCard
import com.liquidglass.launcher.ui.widgets.TurkishLocale
import com.liquidglass.launcher.ui.widgets.rememberBatteryStatus
import com.liquidglass.launcher.ui.widgets.rememberWallClock
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything the lock screen renders; built by LockScreenActivity from the app container. */
@Immutable
data class LockScreenModel(
    val settings: LauncherSettings,
    val isUnlocked: Boolean,
    val notifications: NotificationsState,
    val media: MediaState?,
    val appsByPackage: Map<String, AppInfo>,
    val torchAvailable: Boolean,
    val torchOn: Boolean,
    val preview: Boolean,
    /** The launcher's own widgets on the home screen, for what is on today. */
    val homeLists: List<HomeItem.BuiltInWidget> = emptyList(),
)

/**
 * Liquid Glass lock screen. Swipe up anywhere (or past the end of the notification list) to
 * unlock; the actual authentication is the system keyguard's, requested by the host activity.
 */
@Composable
fun LockScreen(
    model: LockScreenModel,
    onUnlock: (onCancelled: () -> Unit) -> Unit,
    onOpenNotification: (String) -> Unit,
    onDismissNotification: (String) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpenMedia: () -> Unit,
    onToggleTorch: () -> Unit,
    onCamera: () -> Unit,
    onPress: (key: String, NotificationButton) -> Unit = { _, _ -> },
    onSeek: (Long) -> Unit = {},
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val heightHolder = remember { floatArrayOf(1f) }
    var unlocking by remember { mutableStateOf(false) }

    fun settle(velocityY: Float, unlock: Boolean = false) {
        if (unlocking) return
        val pass = unlock || progress.value > 0.22f || velocityY < -1600f
        scope.launch {
            if (pass) {
                unlocking = true
                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                progress.animateTo(1f, tween(180))
                onUnlock {
                    scope.launch {
                        unlocking = false
                        progress.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            } else {
                progress.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
            }
        }
    }

    fun dragBy(deltaY: Float) {
        if (unlocking) return
        // Read when it is applied: two moves can come before the first one is.
        scope.launch { progress.snapTo((progress.value - deltaY / heightHolder[0]).coerceIn(0f, 1f)) }
    }

    // Lets leftover upward scroll of the notification list drive the unlock gesture.
    val unlockConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (progress.value > 0f && available.y > 0f && source == NestedScrollSource.UserInput) {
                    dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f) {
                    dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (progress.value > 0f) {
                    settle(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val dragState = rememberDraggableState { delta -> dragBy(delta) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .nestedScroll(unlockConnection)
            .draggable(dragState, Orientation.Vertical, onDragStopped = { velocity -> settle(velocity) }),
    ) {
        heightHolder[0] = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        LockBackdrop(model.settings)
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value
                    translationY = -p * size.height * 0.28f
                    alpha = (1f - p * 1.5f).coerceIn(0f, 1f)
                    val s = 1f - p * 0.06f
                    scaleX = s
                    scaleY = s
                }
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            GlassGlyph(
                if (model.isUnlocked) Glyph.LockOpen else Glyph.LockClosed,
                Color.White,
                size = 20.dp,
                modifier = Modifier.semantics { contentDescription = if (model.isUnlocked) "Kilit açık" else "Kilitli" },
            )
            ClockBlock(model.settings)
            if (model.settings.lockMessage.isNotBlank()) {
                Text(
                    model.settings.lockMessage,
                    color = lockClockColor(model.settings).copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = Shadow(Color(0x55000000), Offset(0f, 2f), 8f)),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 2.dp),
                )
            }
            InfoChips(model.settings.lockShowInfoChips, if (model.settings.lockShowToday) model.homeLists else emptyList())
            Spacer(Modifier.height(18.dp))
            val showMedia = model.settings.lockShowMedia && model.media != null
            val showList = model.settings.lockShowNotifications
            val groups = remember(model.notifications.lockItems) { model.notifications.lockItems.byApp() }
            // Apps whose pile was spread out; the next time the screen locks they are piles again.
            var opened by remember { mutableStateOf(emptySet<String>()) }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showMedia) {
                    item(key = "media") {
                        MediaGlassCard(
                            media = model.media,
                            connected = true,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onOpen = onOpenMedia,
                            modifier = Modifier.fillMaxWidth().height(if ((model.media?.duration ?: 0L) > 0L) 148.dp else 124.dp),
                            onSeek = onSeek,
                        )
                    }
                }
                if (showList) {
                    if (!model.notifications.connected) {
                        item(key = "access") { AccessHint() }
                    } else if (model.settings.lockNotificationPrivacy == LockNotificationPrivacy.COUNT) {
                        val count = model.notifications.lockItems.size
                        if (count > 0) item(key = "count") { NotificationCount(count) }
                    } else {
                        val hidden = model.settings.lockNotificationPrivacy == LockNotificationPrivacy.HIDDEN
                        // What only the owner may open is not read out to others here.
                        val locked = (model.settings.lockedApps + model.settings.lockPrivateApps).map(AppInfo::packageKeyOf)
                        groups.forEach { group ->
                            val open = group.items.size == 1 || group.packageName in opened
                            items(if (open) group.items else group.items.take(1), key = { it.key }) { n ->
                                NotificationCard(
                                    notification = if (hidden || n.packageName in locked) n.withoutContent() else n,
                                    app = model.appsByPackage[n.packageName],
                                    more = if (open) 0 else group.items.size - 1,
                                    onMore = { opened += group.packageName },
                                    onOpen = { onOpenNotification(n.key) },
                                    onPress = { onPress(n.key, it) },
                                    // A pile goes as a whole.
                                    onDismiss = { (if (open) listOf(n) else group.items).forEach { onDismissNotification(it.key) } },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                        if (model.notifications.lockItems.size > 1) {
                            item(key = "clear") {
                                Box(Modifier.fillMaxWidth().animateItem(), contentAlignment = Alignment.Center) {
                                    GlassPillButton(onClick = { model.notifications.lockItems.forEach { onDismissNotification(it.key) } }, text = "Tümünü temizle")
                                }
                            }
                        }
                    }
                }
            }
            BottomBar(model, model.settings.lockShowShortcuts, onUnlock = { settle(0f, unlock = true) }, onToggleTorch, onCamera)
        }
        AnimatedVisibility(
            visible = model.preview,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
        ) {
            GlassSurface(shape = RoundedCornerShape(50), pressScaleFactor = 1f) {
                Text("Önizleme", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}

/** How long a dismissed notification may take to go. */
private const val STAYS_AFTER_MS = 900L

/** Darkens (and optionally tints) the wallpaper so the text stays legible on any image. */
@Composable
private fun LockBackdrop(settings: LauncherSettings) {
    val dim = settings.lockDim
    // At the default 0.3 only the top and bottom are darkened; above it the whole screen dims too.
    val edge = (dim / LauncherSettings.DEFAULT_LOCK_DIM).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = ((dim - LauncherSettings.DEFAULT_LOCK_DIM) * 0.9f).coerceIn(0f, 0.6f)))
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.28f * edge),
                    0.35f to Color.Transparent,
                    0.7f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.35f * edge),
                ),
            ),
    )
    val tint = settings.lockTint?.let { Color(hexColorArgb(it, 0)) }
    if (tint != null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to tint.copy(alpha = 0.5f),
                        0.55f to tint.copy(alpha = 0.12f),
                        1f to tint.copy(alpha = 0.38f),
                    ),
                ),
        )
    }
}

private fun lockClockColor(settings: LauncherSettings): Color =
    Color(hexColorArgb(settings.lockClockColor, 0xFFFFFFFF.toInt()))

@Composable
private fun ClockBlock(settings: LauncherSettings) {
    val context = LocalContext.current
    val now = rememberWallClock()
    val is24h = remember(now) { DateFormat.is24HourFormat(context) }
    val stacked = settings.lockClockLayout == LockClockLayout.STACKED
    val time = remember(now, is24h, stacked) {
        val pattern = when {
            stacked && is24h -> "HH\nmm"
            stacked -> "h\nmm"
            is24h -> "HH:mm"
            else -> "h:mm"
        }
        SimpleDateFormat(pattern, TurkishLocale).format(Date(now))
    }
    val date = remember(now) {
        SimpleDateFormat("EEEE, d MMMM", TurkishLocale).format(Date(now)).replaceFirstChar { it.titlecase(TurkishLocale) }
    }
    val color = lockClockColor(settings)
    val weight = when (settings.lockClockStyle) {
        LockClockStyle.THIN -> FontWeight.Thin
        LockClockStyle.REGULAR -> FontWeight.Normal
        LockClockStyle.BOLD -> FontWeight.Bold
    }
    val family = when (settings.lockClockFont) {
        LockClockFont.SYSTEM -> FontFamily.Default
        LockClockFont.SERIF -> FontFamily.Serif
        LockClockFont.MONO -> FontFamily.Monospace
        LockClockFont.CURSIVE -> FontFamily.Cursive
    }
    val size = settings.lockClockSize.sp.sp
    Spacer(Modifier.height(14.dp))
    if (settings.lockShowDate) {
        Text(
            date,
            color = color.copy(alpha = 0.92f),
            style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color(0x55000000), Offset(0f, 2f), 8f)),
        )
    }
    // Glassy clock: a vertical white gradient with a soft shadow reads as frosted, light-catching glyphs.
    Text(
        time,
        textAlign = TextAlign.Center,
        maxLines = if (stacked) 2 else 1,
        softWrap = false,
        // "12:45" in the widest font would run past a narrow screen.
        autoSize = TextAutoSize.StepBased(minFontSize = 40.sp, maxFontSize = size, stepSize = 2.sp),
        modifier = Modifier.padding(horizontal = 12.dp),
        style = TextStyle(
            fontSize = size,
            lineHeight = if (stacked) size * 0.92f else size * 1.15f,
            fontFamily = family,
            fontWeight = weight,
            letterSpacing = if (settings.lockClockFont == LockClockFont.MONO) 0.sp else (-2).sp,
            brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.98f), color.copy(alpha = 0.72f))),
            shadow = Shadow(Color(0x40000000), Offset(0f, 4f), 18f),
        ),
    )
}

@Composable
private fun InfoChips(phone: Boolean, lists: List<HomeItem.BuiltInWidget>) {
    val battery = rememberBatteryStatus()
    val nextAlarm = rememberNextAlarm()
    val context = LocalContext.current
    val now = rememberWallClock()
    val alarmText = remember(nextAlarm, now) { nextAlarm?.let { formatAlarm(context, it, now) } }
    val time = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()) }
    val lesson = lessonLine(lists, time)
    val due = dueCount(lists, time.toLocalDate())
    if (!(phone && (battery.charging || alarmText != null)) && lesson == null && due == 0) return
    FlowRow(
        Modifier.padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (lesson != null) Chip(lesson.glyph, Color.White, "${lesson.text} · ${lesson.about}")
        if (due > 0) Chip(Glyph.Check, Color.White, "Bugün $due iş")
        if (phone && battery.charging) {
            Chip(Glyph.Bolt, GlassColors.SystemGreen, if (battery.percent >= 100) "Tam dolu" else "Şarj oluyor · %${battery.percent}")
        }
        if (phone && alarmText != null) Chip(Glyph.Alarm, Color.White, alarmText)
    }
}

@Composable
private fun Chip(glyph: Glyph, tint: Color, text: String) {
    GlassSurface(shape = RoundedCornerShape(50), pressScaleFactor = 1f) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassGlyph(glyph, tint, size = 13.dp)
            Spacer(Modifier.width(6.dp))
            Text(text, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AccessHint() {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), pressScaleFactor = 1f) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassGlyph(Glyph.Bell, style.secondaryContent, size = 20.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                "Bildirimleri burada görmek için Ayarlar › Kilit Ekranı bölümünden bildirim erişimi ver.",
                color = style.content,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun NotificationCount(count: Int) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), pressScaleFactor = 1f) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassGlyph(Glyph.Bell, style.content, size = 18.dp)
            Spacer(Modifier.width(12.dp))
            Text("$count bildirim", color = style.content, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun NotificationCard(
    notification: LockNotification,
    app: AppInfo?,
    /** Older ones of the same app that lie under this card. */
    more: Int,
    onMore: () -> Unit,
    onOpen: () -> Unit,
    onPress: (NotificationButton) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Its whole text and its buttons, for one that has more than fits.
    var unfolded by remember { mutableStateOf(false) }
    var isCut by remember(notification.text) { mutableStateOf(false) }
    val unfolds = more == 0 && (isCut || notification.buttons.isNotEmpty())
    val style = LocalGlassStyle.current
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val widthHolder = remember { floatArrayOf(1f) }
    val now = rememberWallClock()
    val dragState = rememberDraggableState { delta -> scope.launch { offsetX.snapTo(offsetX.value + delta) } }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        widthHolder[0] = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
        val widthPx = widthHolder[0]
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { customActions = listOf(CustomAccessibilityAction(if (more > 0) "Bildirimleri sil" else "Bildirimi sil") { onDismiss(); true }) }
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .graphicsLayer { alpha = (1f - abs(offsetX.value) / widthPx).coerceIn(0f, 1f) }
                .draggable(
                    dragState,
                    Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val gone = abs(offsetX.value) > widthPx * 0.38f || abs(velocity) > 2000f
                        if (gone) {
                            val target = if (offsetX.value + velocity * 0.05f >= 0f) widthPx else -widthPx
                            offsetX.animateTo(target, tween(160))
                            onDismiss()
                            // Android keeps some; such a card must not stay away as a gap.
                            delay(STAYS_AFTER_MS)
                            offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        } else {
                            offsetX.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium))
                        }
                    },
                ),
            shape = RoundedCornerShape(22.dp),
            onClick = onOpen,
        ) {
            Row(Modifier.padding(12.dp)) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                    if (app != null) {
                        AppIconImage(app, 34.dp)
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(style.content.copy(alpha = 0.18f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(notification.appLabel.take(1).uppercase(TurkishLocale), color = style.content, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            notification.appLabel,
                            color = style.secondaryContent,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(relativeTime(notification.postTime, now), color = style.secondaryContent, style = MaterialTheme.typography.labelSmall)
                        if (unfolds) {
                            Box(
                                Modifier
                                    .glassTapTarget { unfolded = !unfolded }
                                    .semantics { contentDescription = if (unfolded) "Bildirimi daralt" else "Bildirimi genişlet" }
                                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            ) { GlassGlyph(if (unfolded) Glyph.Up else Glyph.Down, style.secondaryContent, size = 14.dp) }
                        }
                    }
                    if (notification.title.isNotBlank()) {
                        Text(notification.title, color = style.content, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (notification.text.isNotBlank()) {
                        Text(
                            notification.text,
                            color = if (notification.redacted) style.secondaryContent else style.content,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (unfolds && unfolded) 12 else 3,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (!unfolded) isCut = it.hasVisualOverflow },
                        )
                    }
                    if (unfolds && unfolded) NotificationButtons(notification.buttons, onPress, Modifier.padding(top = 4.dp))
                    if (more > 0) {
                        Text(
                            "$more bildirim daha",
                            color = style.accent,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.glassTapTarget(onMore).padding(top = 6.dp, bottom = 2.dp, end = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(model: LockScreenModel, shortcuts: Boolean, onUnlock: () -> Unit, onToggleTorch: () -> Unit, onCamera: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shortcuts && model.torchAvailable) {
            RoundGlassButton(Glyph.Flashlight, if (model.torchOn) "Feneri kapat" else "Feneri aç", active = model.torchOn, onClick = onToggleTorch)
        } else {
            Spacer(Modifier.size(54.dp))
        }
        // A screen reader cannot swipe up, so the hint is also a button for it.
        Column(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick("Kilidi aç") { onUnlock(); true }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (model.isUnlocked) "Açmak için yukarı kaydır" else "Kilidi açmak için yukarı kaydır",
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(width = 134.dp, height = 5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.9f)))
        }
        if (shortcuts) RoundGlassButton(Glyph.Camera, "Kamera", active = false, onClick = onCamera) else Spacer(Modifier.size(54.dp))
    }
}

@Composable
private fun RoundGlassButton(glyph: Glyph, label: String, active: Boolean, onClick: () -> Unit) {
    GlassSurface(
        modifier = Modifier.size(54.dp).semantics { contentDescription = label },
        shape = CircleShape,
        glassTint = if (active) Color.White else LocalGlassStyle.current.tint,
        glassAlpha = if (active) 0.92f else LocalGlassStyle.current.glassAlpha,
        pressScaleFactor = 0.88f,
        onClick = onClick,
        contentAlignment = Alignment.Center,
    ) {
        GlassGlyph(glyph, if (active) Color(0xFF111111) else Color.White, size = 22.dp)
    }
}

/** Next alarm (AlarmManager.AlarmClockInfo) in epoch millis, updated when it changes. */
@Composable
internal fun rememberNextAlarm(): Long? {
    val context = LocalContext.current
    var next by remember { mutableStateOf(readNextAlarm(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                next = readNextAlarm(context)
            }
        }
        context.registerSystemReceiver(receiver, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))
        onDispose { context.unregisterSystemReceiver(receiver) }
    }
    return next
}

private fun readNextAlarm(context: Context): Long? = try {
    context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
} catch (e: RuntimeException) {
    null
}

internal fun formatAlarm(context: Context, trigger: Long, now: Long): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val time = SimpleDateFormat(pattern, TurkishLocale).format(Date(trigger))
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val target = Calendar.getInstance().apply { timeInMillis = trigger }
    val dayDiff = daysBetween(today, target)
    return when {
        dayDiff <= 0 -> time
        dayDiff == 1 -> "Yarın $time"
        dayDiff < 7 -> SimpleDateFormat("EEE", TurkishLocale).format(Date(trigger)) + " " + time
        else -> SimpleDateFormat("d MMM", TurkishLocale).format(Date(trigger)) + " " + time
    }
}

private fun daysBetween(a: Calendar, b: Calendar): Int {
    fun dayStart(c: Calendar) = (c.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    // Rounded: the day the clocks change has 23 or 25 hours.
    return ((dayStart(b) - dayStart(a)) / 86_400_000.0).roundToInt()
}

/** "şimdi", "5 dk", "2 sa", otherwise the date. */
internal fun relativeTime(postTime: Long, now: Long): String {
    val minutes = (now - postTime) / 60_000L
    return when {
        minutes < 1 -> "şimdi"
        minutes < 60 -> "$minutes dk"
        minutes < 24 * 60 -> "${minutes / 60} sa"
        else -> SimpleDateFormat("d MMM", TurkishLocale).format(Date(postTime))
    }
}
