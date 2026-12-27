package com.liquidglass.desktop.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.liquidglass.desktop.dock.DockDrop
import com.liquidglass.desktop.dock.DockRules
import com.liquidglass.desktop.dock.Drive
import com.liquidglass.desktop.dock.DriveKind
import com.liquidglass.desktop.dock.LauncherBadges
import com.liquidglass.desktop.model.DockDots
import com.liquidglass.desktop.model.DockPosition
import com.liquidglass.desktop.model.DockSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.state.PanelEntry
import com.liquidglass.desktop.state.ShellUiState
import com.liquidglass.desktop.ui.LocalMotion
import com.liquidglass.desktop.ui.LocalPalette
import com.liquidglass.desktop.ui.MonogramIcon
import com.liquidglass.desktop.ui.bouncy
import com.liquidglass.desktop.ui.rememberIcon
import com.liquidglass.desktop.ui.staggeredEntrance
import com.liquidglass.desktop.ui.toColor
import kotlinx.coroutines.delay

/** What the mouse does on the dock's own items; positions are window pixels. */
interface DockActions {
    fun onEntryClick(key: String, middle: Boolean, shift: Boolean)
    fun onEntryMenu(key: String, area: Rect)
    fun onEntryScroll(key: String, direction: Int)
    fun onDrop(drop: DockDrop)
    /** Files or addresses were let go over an icon. */
    fun onItemsDropped(key: String, items: List<String>)
    fun onHoldOver(key: String)
    /** The pointer rests on something whose name is not visible; null once it left. */
    fun onTip(text: String?, area: Rect)
    fun openTrash()
    fun onTrashMenu(area: Rect)
    fun throwAway(files: List<String>)
    fun openDrive(uri: String)
    fun onDriveMenu(uri: String, area: Rect)
}

val LocalDock = compositionLocalOf { DockSettings() }

/** A row, or a column when the dock stands at the side. */
@Composable
internal fun DockLine(modifier: Modifier, vertical: Boolean, spacing: Int, content: @Composable (weight: Modifier) -> Unit) {
    if (vertical) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.dp)) {
            content(Modifier.weight(1f, fill = !LocalDock.current.floating))
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.dp)) {
            content(Modifier.weight(1f, fill = !LocalDock.current.floating))
        }
    }
}

/** An icon being dragged: what it is, how far it moved, and where it would land. */
private data class Drag(val key: String, val pinned: Boolean, val grab: Float, val along: Float, val across: Float, val index: Int?, val out: Boolean)

/**
 * The apps. Dragging an icon moves it among the pinned ones, and out of the dock unpins it. The
 * drag is followed here rather than on the icon, because the icon changes places on the way.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DockApps(state: ShellUiState, actions: DockActions, modifier: Modifier) {
    val dock = LocalDock.current
    val vertical = dock.position.vertical
    var drag by remember { mutableStateOf<Drag?>(null) }
    val list = rememberLazyListState()
    val entries = arranged(state.entries, drag)
    val latest by rememberUpdatedState(state.entries)

    BoxWithConstraints(
        modifier.pointerInput(vertical) {
            awaitPointerEventScope {
                while (true) {
                    val press = awaitPointerEvent(PointerEventPass.Initial)
                    if (press.type != PointerEventType.Press || press.button != PointerButton.Primary) continue
                    val start = press.changes.first().position
                    fun along(p: Offset) = if (vertical) p.y else p.x
                    fun across(p: Offset) = if (vertical) p.x else p.y
                    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { along(start) >= it.offset && along(start) < it.offset + it.size } ?: continue
                    val entry = latest.firstOrNull { it.key == item.key } ?: continue
                    val grab = along(start) - item.offset
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val at = event.changes.first().position
                        if (event.type == PointerEventType.Release || !event.buttons.isPrimaryPressed) {
                            drag?.let { d ->
                                event.changes.forEach { it.consume() }
                                drag = null
                                if (d.out || d.index != null) actions.onDrop(DockDrop(d.key, d.index, d.out))
                            }
                            break
                        }
                        if (drag == null && (at - start).getDistance() < DRAG_SLOP.dp.toPx()) continue
                        if (drag == null) actions.onTip(null, Rect.Zero)
                        event.changes.forEach { it.consume() }
                        val away = maxOf(-across(at), across(at) - (if (vertical) size.width else size.height))
                        drag = Drag(
                            entry.key, entry.pinned, grab, along(at), across(at) - across(start),
                            index = targetIndex(list, latest, entry, along(at)),
                            out = entry.pinned && away > UNPIN_DISTANCE.dp.toPx(),
                        )
                    }
                }
            }
        },
    ) {
        val room = (if (vertical) maxHeight else maxWidth).value.toInt()
        val separator = dock.showPinned && entries.any { it.pinned } && entries.any { !it.pinned }
        val count = entries.size
        val titled = if (dock.showTitles && !vertical) entries.count { it.running } else 0
        val free = room - if (separator) 8 else 0
        val title = DockRules.titleWidth(dock.iconSize, count, titled, free)
        val icon = if (title > 0) dock.iconSize else DockRules.fitIcon(dock.iconSize, count, free, DockSettings.MIN_ICON)
        val numbered = state.numbers
        val content: LazyListScope.() -> Unit = {
            fun buttons(part: List<PanelEntry>, first: Int) = items(part, key = { it.key }) { entry ->
                val moving = drag?.takeIf { it.key == entry.key }
                val number = if (numbered) (first + part.indexOf(entry) + 1).takeIf { it <= 9 } else null
                AppButton(
                    entry, icon, title, number, still = drag == null, actions = actions, modifier =
                    if (moving == null) {
                        Modifier.animateItem()
                    } else {
                        Modifier.zIndex(1f).graphicsLayer {
                            val offset = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.key }?.offset ?: 0
                            val shift = moving.along - moving.grab - offset
                            if (vertical) translationY = shift else translationX = shift
                            alpha = if (moving.out) 0.35f else 0.9f
                        }
                    },
                )
            }
            val pinned = entries.filter { it.pinned }
            buttons(pinned, 0)
            if (separator) item(key = SEPARATOR) { DockSeparator() }
            buttons(entries.filter { !it.pinned }, pinned.size)
        }
        if (vertical) {
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(DockRules.SPACING.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        } else {
            LazyRow(Modifier.fillMaxHeight(), list, horizontalArrangement = Arrangement.spacedBy(DockRules.SPACING.dp), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** [entries] as they would be after letting go now; an app dragged among the pinned ones counts as one. */
private fun arranged(entries: List<PanelEntry>, drag: Drag?): List<PanelEntry> {
    val dragged = entries.firstOrNull { it.key == drag?.key } ?: return entries
    val index = drag?.index ?: return entries
    val pinned = entries.filter { it.pinned && it.key != dragged.key }.toMutableList()
    pinned.add(index.coerceIn(0, pinned.size), dragged.copy(pinned = true))
    return pinned + entries.filter { !it.pinned && it.key != dragged.key }
}

/** The place among the other pinned apps whose middle [along] has passed; null outside of them. */
private fun targetIndex(list: LazyListState, entries: List<PanelEntry>, dragged: PanelEntry, along: Float): Int? {
    val pinned = entries.filter { it.pinned }.mapTo(HashSet()) { it.key }
    val items = list.layoutInfo.visibleItemsInfo.filter { it.key in pinned && it.key != dragged.key }
    val passed = items.count { along > it.offset + it.size / 2f }
    if (!dragged.pinned) {
        // An app that is only running gets pinned by dropping it between or before pinned ones.
        val end = items.maxOfOrNull { it.offset + it.size } ?: return null
        if (along > end) return null
    }
    val hiddenBefore = entries.filter { it.pinned && it.key != dragged.key }.indexOfFirst { it.key == items.firstOrNull()?.key }.coerceAtLeast(0)
    return hiddenBefore + passed
}

@Composable
internal fun DockSeparator() {
    val palette = LocalPalette.current
    val line = Modifier.background(palette.secondary.copy(alpha = 0.25f))
    if (LocalDock.current.position.vertical) Box(line.width(24.dp).height(1.dp)) else Box(line.width(1.dp).height(24.dp))
}

@Composable
private fun AppButton(entry: PanelEntry, icon: Int, titleWidth: Int, number: Int?, still: Boolean, actions: DockActions, modifier: Modifier) {
    val palette = LocalPalette.current
    val dock = LocalDock.current
    val name = entry.app?.name ?: entry.title
    val title = if (titleWidth > 0 && entry.running) (entry.windows.firstOrNull { it.active } ?: entry.windows.first()).title else null
    DockButton(
        tip = name.takeIf { title == null && still }, active = entry.active, icon = icon, width = titleWidth.takeIf { title != null }, bounce = entry.launching, shake = entry.urgent,
        modifier = modifier.staggeredEntrance(0, key = entry.key).semantics { contentDescription = name },
        onClick = { button, shift -> actions.onEntryClick(entry.key, button == PointerButton.Tertiary, shift) },
        onMenu = { actions.onEntryMenu(entry.key, it) },
        onScroll = { actions.onEntryScroll(entry.key, it) },
        onItems = { actions.onItemsDropped(entry.key, it) },
        onHoldOver = { actions.onHoldOver(entry.key) },
        actions = actions,
        title = title,
        image = {
            EntryIcon(entry, icon)
            val badge = entry.badge
            val progress = badge?.progress
            if (progress != null && dock.showProgress) {
                Box(
                    Modifier.align(Alignment.BottomCenter).size(icon.dp, 5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(1.dp),
                ) { Box(Modifier.fillMaxHeight().width(((icon - 2) * progress).dp).clip(CircleShape).background(palette.accent)) }
            }
            val count = badge?.count
            when {
                number != null -> Mark("$number", palette.accent, icon)
                count != null && dock.showBadges -> Mark(LauncherBadges.text(count), Color(0xFFFF3B30), icon)
            }
        },
        marks = { if (entry.running || entry.urgent) WindowMarks(entry) },
    )
}

@Composable
private fun BoxScope.Mark(text: String, color: Color, icon: Int) {
    val size = (icon * 0.5f).coerceIn(12f, 20f)
    Box(
        Modifier.align(Alignment.TopEnd).height(size.dp).widthIn(min = size.dp).clip(CircleShape).background(color).padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = (size * 0.62f).sp, lineHeight = (size * 0.7f).sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** One mark for every window, up to four. */
@Composable
private fun BoxScope.WindowMarks(entry: PanelEntry) {
    val dock = LocalDock.current
    val palette = LocalPalette.current
    val accent = dock.dotColor?.toColor() ?: palette.accent
    val color = when {
        entry.urgent -> Color(0xFFFF9F0A)
        entry.active -> accent
        else -> dock.dotColor?.toColor()?.copy(alpha = 0.6f) ?: palette.secondary
    }
    val vertical = dock.position.vertical
    val (long, thick) = when (dock.dots) {
        DockDots.DOTS, DockDots.SQUARES -> 4 to 4
        DockDots.DASHES -> 8 to 3
        DockDots.LINE -> 26 to 3
    }
    val shape = if (dock.dots == DockDots.SQUARES) RoundedCornerShape(0.dp) else CircleShape
    val count = if (dock.dots == DockDots.LINE) 1 else entry.windows.size.coerceIn(1, 4)
    val marks: @Composable () -> Unit = {
        repeat(count) { Box(Modifier.size(if (vertical) thick.dp else long.dp, if (vertical) long.dp else thick.dp).clip(shape).background(color)) }
    }
    // The marks sit at the edge of the screen, as in Ubuntu.
    when (dock.position) {
        DockPosition.BOTTOM ->
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) { marks() }
        DockPosition.LEFT ->
            Column(Modifier.align(Alignment.CenterStart).padding(start = 1.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { marks() }
        DockPosition.RIGHT ->
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 1.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { marks() }
    }
}

/** Mounted disks and the trash can. */
@Composable
internal fun DockPlaces(state: ShellUiState, actions: DockActions) {
    val dock = LocalDock.current
    val icon = dock.iconSize
    val drives = state.drives.filter { if (it.kind == DriveKind.NETWORK) dock.showNetworkDrives else dock.showDrives }
    for (drive in drives) key(drive.uri) {
        DockButton(
            tip = drive.name, icon = icon, actions = actions,
            onClick = { _, _ -> actions.openDrive(drive.uri) },
            onMenu = { actions.onDriveMenu(drive.uri, it) },
            image = { PlaceIcon(driveIcons(drive), drive.name, icon) },
        )
    }
    if (dock.showTrash) {
        DockButton(
            tip = "Çöp kutusu", icon = icon, actions = actions,
            onClick = { _, _ -> actions.openTrash() },
            onMenu = actions::onTrashMenu,
            onItems = { items -> actions.throwAway(items.filter { it.startsWith("/") }) },
            image = { PlaceIcon(if (state.trashFull) listOf("user-trash-full", "user-trash") else listOf("user-trash"), "Çöp kutusu", icon) },
        )
    }
}

internal fun driveIcons(drive: Drive): List<String> = drive.icons.filterNot { it.endsWith("-symbolic") } + when (drive.kind) {
    DriveKind.DISK -> listOf("drive-removable-media", "drive-harddisk")
    DriveKind.NETWORK -> listOf("folder-remote", "network-server")
    DriveKind.PHONE -> listOf("phone", "multimedia-player")
}

/** The first of [names] that the icon theme has. */
@Composable
internal fun PlaceIcon(names: List<String>, title: String, size: Int) {
    val image = names.distinct().firstNotNullOfOrNull { name -> key(name) { rememberIcon(name) } }
    if (image != null) {
        Image(image, title, Modifier.size(size.dp), filterQuality = FilterQuality.High)
    } else {
        MonogramIcon(title, size.dp)
    }
}

/** One icon of the dock with everything the mouse can do to it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DockButton(
    tip: String?,
    icon: Int,
    actions: DockActions,
    onClick: (button: PointerButton, shift: Boolean) -> Unit,
    onMenu: (Rect) -> Unit,
    image: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    width: Int? = null,
    title: String? = null,
    bounce: Boolean = false,
    shake: Boolean = false,
    onScroll: ((Int) -> Unit)? = null,
    onItems: ((List<String>) -> Unit)? = null,
    onHoldOver: () -> Unit = {},
    marks: @Composable BoxScope.() -> Unit = {},
) {
    val palette = LocalPalette.current
    val dock = LocalDock.current
    val motion = LocalMotion.current
    val moves = motion != MotionLevel.REDUCED
    val vertical = dock.position.vertical
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var area by remember { mutableStateOf(Rect.Zero) }
    var held by remember { mutableStateOf(false) }
    val background by animateColorAsState(
        when {
            held -> palette.accent.copy(alpha = 0.45f)
            active -> Color.White.copy(alpha = if (palette.dark) 0.2f else 0.5f)
            hovered -> Color.White.copy(alpha = if (palette.dark) 0.12f else 0.32f)
            else -> Color.Transparent
        },
        tween(180),
        label = "dockBg",
    )
    val lift by animateFloatAsState(if (hovered && moves) 1f else 0f, bouncy(motion), label = "dockLift")
    val jump = if (bounce && moves) {
        rememberInfiniteTransition(label = "dockLaunch").animateFloat(0f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "dockLaunch")
    } else {
        null
    }
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(shake) {
        if (shake && moves) repeat(3) { for (angle in listOf(9f, -9f, 0f)) tilt.animateTo(angle, tween(90)) } else tilt.snapTo(0f)
    }
    val showTip by rememberUpdatedState(actions::onTip)
    LaunchedEffect(hovered, tip) {
        if (hovered && tip != null) {
            delay(TIP_DELAY_MS)
            showTip(tip, area)
        } else {
            showTip(null, area)
        }
    }
    val holdOver by rememberUpdatedState(onHoldOver)
    LaunchedEffect(held) {
        if (held) {
            delay(HOLD_OVER_MS)
            holdOver()
        }
    }
    val long = (icon + DockRules.BUTTON_EXTRA + (width?.plus(DockRules.TITLE_GAP) ?: 0)).dp
    val across = dock.crossSize.dp
    Box(
        modifier
            .then(if (vertical) Modifier.size(across, long) else Modifier.height(across).widthIn(min = (icon + DockRules.BUTTON_EXTRA).dp, max = long))
            .onGloballyPositioned { area = it.boundsInWindow() }
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .hoverable(interaction)
            .then(if (onItems != null) Modifier.dropItems({ held = it }, onItems) else Modifier)
            .dockPointer(onClick, { onMenu(area) }, onScroll),
    ) {
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = if (vertical) 0.dp else (DockRules.BUTTON_EXTRA / 2).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DockRules.TITLE_GAP.dp),
        ) {
            Box(
                Modifier.size(icon.dp).graphicsLayer {
                    val sc = 1f + 0.14f * lift
                    scaleX = sc
                    scaleY = sc
                    translationY = -lift * 2.dp.toPx() - (jump?.value ?: 0f) * 5.dp.toPx()
                    rotationZ = tilt.value
                },
                contentAlignment = Alignment.Center,
                content = image,
            )
            if (title != null) {
                Text(title, color = palette.content, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        }
        marks()
    }
}

/** Files, folders and links let go over the element. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.dropItems(onHeld: (Boolean) -> Unit, onItems: (List<String>) -> Unit): Modifier {
    val held by rememberUpdatedState(onHeld)
    val items by rememberUpdatedState(onItems)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = held(true)
            override fun onExited(event: DragAndDropEvent) = held(false)
            override fun onEnded(event: DragAndDropEvent) = held(false)
            override fun onDrop(event: DragAndDropEvent): Boolean {
                held(false)
                val found = itemsOf(event.dragData())
                if (found.isNotEmpty()) items(found)
                return found.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = { true }, target = target)
}

/** Paths of local files, addresses of everything else. */
@OptIn(ExperimentalComposeUiApi::class)
private fun itemsOf(data: DragData): List<String> = when (data) {
    is DragData.FilesList -> data.readFiles().map(::localPath)
    is DragData.Text -> data.readText().lines().mapNotNull(DockRules::link).map(::localPath)
    else -> emptyList()
}

internal fun localPath(uri: String): String = if (!uri.startsWith("file:")) uri else try {
    java.net.URI(uri).path ?: uri
} catch (e: java.net.URISyntaxException) {
    uri
}

/** Click with any button and modifier, long press as the right button, and the wheel. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.dockPointer(
    onClick: (PointerButton, Boolean) -> Unit,
    onMenu: () -> Unit,
    onScroll: ((Int) -> Unit)?,
): Modifier = composed {
    // Not keys of pointerInput: a window that changes its title between press and release would
    // start it again and the click would be lost.
    val click by rememberUpdatedState(onClick)
    val menu by rememberUpdatedState(onMenu)
    val scroll by rememberUpdatedState(onScroll)
    pointerInput(Unit) {
        awaitPointerEventScope {
            var pressed: PointerButton? = null
            var until = 0L
            while (true) {
                val event = if (pressed == PointerButton.Primary) {
                    try {
                        withTimeout((until - System.currentTimeMillis()).coerceAtLeast(1)) { awaitPointerEvent() }
                    } catch (e: PointerEventTimeoutCancellationException) {
                        pressed = null
                        menu()
                        continue
                    }
                } else {
                    awaitPointerEvent()
                }
                val change = event.changes.first()
                // The dock took the pointer to move the icon.
                if (change.isConsumed) {
                    pressed = null
                    continue
                }
                when (event.type) {
                    PointerEventType.Press -> {
                        pressed = event.button
                        until = System.currentTimeMillis() + LONG_PRESS_MS
                    }
                    PointerEventType.Release -> {
                        val p = change.position
                        val inside = p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height
                        val button = event.button
                        if (inside && button != null && button == pressed) {
                            if (button == PointerButton.Secondary) menu() else click(button, event.keyboardModifiers.isShiftPressed)
                            change.consume()
                        }
                        pressed = null
                    }
                    PointerEventType.Scroll -> {
                        val delta = change.scrollDelta.run { if (y != 0f) y else x }
                        val target = scroll
                        if (target != null && delta != 0f) {
                            target(if (delta > 0) 1 else -1)
                            change.consume()
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

private const val SEPARATOR = " ayraç"
private const val DRAG_SLOP = 8
private const val UNPIN_DISTANCE = 60
private const val LONG_PRESS_MS = 600L
private const val TIP_DELAY_MS = 450L
private const val HOLD_OVER_MS = 700L
