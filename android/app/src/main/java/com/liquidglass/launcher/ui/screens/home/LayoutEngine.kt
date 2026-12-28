package com.liquidglass.launcher.ui.screens.home

import com.liquidglass.launcher.model.AccentColor
import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.appKeys
import com.liquidglass.launcher.model.isWidget
import com.liquidglass.launcher.model.singleWidgets
import com.liquidglass.launcher.model.withSpan
import java.util.UUID
import kotlin.math.min

/** Where a dragged item came from. */
sealed interface DragSource {
    data class Page(val pageIndex: Int) : DragSource
    data object Dock : DragSource
    data class Folder(val folderId: String) : DragSource
}

@Immutable
data class DragPayload(val item: HomeItem, val source: DragSource)

/** Where a dragged item would land if released now. */
sealed interface DropTarget {
    data class Cell(val page: Int, val x: Int, val y: Int, val mergeWithId: String? = null) : DropTarget
    data class Dock(val index: Int, val mergeWithId: String? = null) : DropTarget
    /** A new place in the folder the app is already in. */
    data class InFolder(val folderId: String, val index: Int) : DropTarget
    data object RemoveFromHome : DropTarget
    data object Uninstall : DropTarget
    data object None : DropTarget
}

val DropTarget.mergeId: String?
    get() = when (this) {
        is DropTarget.Cell -> mergeWithId
        is DropTarget.Dock -> mergeWithId
        else -> null
    }

sealed interface DropEffect {
    data class Uninstall(val appKey: String) : DropEffect
}

data class DropOutcome(val layout: LauncherLayout, val accepted: Boolean, val effect: DropEffect? = null)

/**
 * Pure layout operations on [LauncherLayout]. No Android dependencies, fully unit-testable.
 */
object LayoutEngine {

    /** The id of a widget that still has to be set up; Android never gives it out. */
    const val NO_WIDGET = 0

    fun newId(prefix: String): String = prefix + "_" + UUID.randomUUID().toString().replace("-", "").take(12)

    // ---------------------------------------------------------------- geometry

    fun occupancy(items: List<HomeItem>, grid: GridConfig, exclude: Set<String> = emptySet()): Array<BooleanArray> {
        val occ = Array(grid.rows) { BooleanArray(grid.columns) }
        for (item in items) {
            if (item.id in exclude) continue
            for (dy in 0 until item.spanY) for (dx in 0 until item.spanX) {
                val x = item.x + dx
                val y = item.y + dy
                if (x in 0 until grid.columns && y in 0 until grid.rows) occ[y][x] = true
            }
        }
        return occ
    }

    fun fits(occ: Array<BooleanArray>, x: Int, y: Int, spanX: Int, spanY: Int, grid: GridConfig): Boolean {
        if (x < 0 || y < 0 || x + spanX > grid.columns || y + spanY > grid.rows) return false
        for (dy in 0 until spanY) for (dx in 0 until spanX) if (occ[y + dy][x + dx]) return false
        return true
    }

    /** Free cell for a [spanX]×[spanY] item; nearest to the preferred cell, else reading order. */
    fun findFreeCell(
        items: List<HomeItem>,
        grid: GridConfig,
        spanX: Int,
        spanY: Int,
        preferX: Int = -1,
        preferY: Int = -1,
        exclude: Set<String> = emptySet(),
    ): Pair<Int, Int>? {
        if (spanX > grid.columns || spanY > grid.rows) return null
        val occ = occupancy(items, grid, exclude)
        var best: Pair<Int, Int>? = null
        var bestScore = Long.MAX_VALUE
        for (y in 0..grid.rows - spanY) for (x in 0..grid.columns - spanX) {
            if (!fits(occ, x, y, spanX, spanY, grid)) continue
            val order = (y * grid.columns + x).toLong()
            val score = if (preferX < 0 || preferY < 0) {
                order
            } else {
                val dx = (x - preferX).toLong()
                val dy = (y - preferY).toLong()
                (dx * dx + dy * dy) * 1000L + order
            }
            if (score < bestScore) {
                bestScore = score
                best = x to y
            }
        }
        return best
    }

    fun itemAt(items: List<HomeItem>, x: Int, y: Int, excludeId: String? = null): HomeItem? =
        items.firstOrNull {
            it.id != excludeId && x >= it.x && x < it.x + it.spanX && y >= it.y && y < it.y + it.spanY
        }

    // ---------------------------------------------------------------- creation & sync

    /** How many apps a fresh home screen starts with. Everything else lives in the App Library. */
    const val HOME_APP_COUNT = 5

    /** The dock holds the first apps of the starting set; the rest sit under the clock. */
    private const val DOCK_START_COUNT = 4

    /**
     * Picks the system apps a fresh home screen starts with: the phone's own dialer, messages,
     * browser, camera and settings when they are system apps, topped up with other everyday
     * system apps (gallery, clock, calendar...) when one of those is missing or replaced by a
     * downloaded app.
     */
    fun startingApps(apps: List<AppInfo>, preferredPackages: List<String>): List<AppInfo> {
        val system = apps.filter { it.isPreinstalled && it.user == 0L }
        val chosen = LinkedHashMap<String, AppInfo>()
        for (pkg in preferredPackages) {
            if (chosen.size >= HOME_APP_COUNT) break
            val app = system.firstOrNull { it.packageName == pkg } ?: continue
            if (chosen.values.none { it.packageName == app.packageName }) chosen[app.key] = app
        }
        if (chosen.size < HOME_APP_COUNT) {
            val ranked = system
                .filter { candidate -> chosen.values.none { it.packageName == candidate.packageName } }
                .sortedWith(compareBy<AppInfo> { everydayRank(it.packageName) }.thenBy { it.label.lowercase() })
            for (app in ranked) {
                if (chosen.size >= HOME_APP_COUNT) break
                if (chosen.values.none { it.packageName == app.packageName }) chosen[app.key] = app
            }
        }
        return chosen.values.toList()
    }

    private val EVERYDAY_HINTS = listOf(
        "dialer", "phone", "contacts", "mms", "messag", "chrome", "browser", "camera", "settings",
        "gallery", "photos", "clock", "calendar", "calculator", "files", "documentsui",
    )

    private fun everydayRank(packageName: String): Int {
        val pkg = packageName.lowercase()
        val index = EVERYDAY_HINTS.indexOfFirst { pkg.contains(it) }
        return if (index < 0) EVERYDAY_HINTS.size else index
    }

    /**
     * A fresh home screen: the clock widget and [HOME_APP_COUNT] system apps (most of them in
     * the dock). Other apps stay in the App Library until the user adds them.
     * [keepWidgets] carries widgets over from an older layout; they replace the default clock.
     */
    fun defaultLayout(
        apps: List<AppInfo>,
        preferredPackages: List<String>,
        grid: GridConfig,
        keepWidgets: List<HomeItem> = emptyList(),
    ): LauncherLayout {
        val starting = startingApps(apps, preferredPackages)
        val dockCount = min(min(DOCK_START_COUNT, grid.dockCapacity), starting.size)
        val dock = starting.take(dockCount).mapIndexed { i, app -> HomeItem.App(newId("app"), app.key, x = i, y = 0) }
        val widgets = keepWidgets.filter { it.isWidget }.ifEmpty {
            listOf(
                HomeItem.BuiltInWidget(
                    id = newId("widget"),
                    type = BuiltInWidgetType.CLOCK_DATE,
                    x = 0,
                    y = 0,
                    spanX = min(4, grid.columns),
                    spanY = min(2, grid.rows),
                ),
            )
        }
        var layout = LauncherLayout(
            pages = listOf(HomePage(newId("page"))),
            dock = dock,
            knownAppKeys = apps.mapTo(HashSet()) { it.key },
        )
        for (widget in widgets) layout = placeAnywhere(layout, clampSpan(widget, grid), grid)
        return appendApps(layout, starting.drop(dockCount).map { it.key }, grid)
    }

    /**
     * Version 1 layouts put every installed app on the home screen. They are trimmed to the
     * starting set once; widgets the user placed are kept.
     */
    fun migrate(layout: LauncherLayout, apps: List<AppInfo>, preferredPackages: List<String>, grid: GridConfig): LauncherLayout {
        if (layout.version >= LauncherLayout.CURRENT_VERSION) return layout
        val widgets = layout.pages.flatMap { page -> page.items.filter { it.isWidget } }
        return defaultLayout(apps, preferredPackages, grid, keepWidgets = widgets)
    }

    /** Adds one app to the home screen, starting at [startPage]; no-op when it is already there. */
    fun addApp(layout: LauncherLayout, appKey: String, grid: GridConfig, startPage: Int = 0): LauncherLayout {
        if (appKey in keysOnHome(layout)) return layout
        val withPage = if (layout.pages.isEmpty()) layout.copy(pages = listOf(HomePage(newId("page")))) else layout
        return placeAnywhere(withPage, HomeItem.App(newId("app"), appKey, 0, 0), grid, startPage.coerceIn(0, withPage.pages.lastIndex))
    }

    /** Places apps after the last occupied page, iOS style; adds pages as needed. */
    fun appendApps(layout: LauncherLayout, appKeys: List<String>, grid: GridConfig): LauncherLayout {
        if (appKeys.isEmpty()) return layout
        val pages = layout.pages.toMutableList()
        if (pages.isEmpty()) pages += HomePage(newId("page"))
        var pageIndex = pages.lastIndex
        for (key in appKeys) {
            var cell = findFreeCell(pages[pageIndex].items, grid, 1, 1)
            if (cell == null) {
                pages += HomePage(newId("page"))
                pageIndex = pages.lastIndex
                cell = 0 to 0
            }
            val page = pages[pageIndex]
            pages[pageIndex] = page.copy(items = page.items + HomeItem.App(newId("app"), key, cell.first, cell.second))
        }
        return layout.copy(pages = pages)
    }

    /**
     * Where apps went whose launcher entry has another name now: an update renamed it, or the app shows
     * another icon by switching entries. Maps those of [keys] that are gone to the entry of the same
     * package that took their place, when there is only one it can be; [known] are the entries there
     * were before.
     */
    fun heirsOf(keys: Collection<String>, known: Set<String>, installed: Set<String>): Map<String, String> {
        val gone = keys.filterTo(HashSet()) { it !in installed }
        if (gone.isEmpty()) return emptyMap()
        val entries = installed.groupBy { it.substringBefore('/') }
        return gone.groupBy { it.substringBefore('/') }.mapNotNull { (pkg, old) ->
            val now = entries[pkg].orEmpty()
            val heir = now.singleOrNull() ?: now.singleOrNull { it !in known }
            if (heir != null && old.size == 1) old[0] to heir else null
        }.toMap()
    }

    /** Puts [heirs] in the places of the entries they stand for; one that has a place already keeps it. */
    private fun follow(layout: LauncherLayout, heirs: Map<String, String>): LauncherLayout {
        val present = keysOnHome(layout)
        val names = heirs.filterValues { it !in present }
        if (names.isEmpty()) return layout
        fun rename(item: HomeItem): HomeItem = when (item) {
            is HomeItem.App -> names[item.appKey]?.let { item.copy(appKey = it) } ?: item
            is HomeItem.Folder ->
                if (item.folder.appKeys.none { it in names }) item
                else item.copy(folder = item.folder.copy(appKeys = item.folder.appKeys.map { names[it] ?: it }))
            else -> item
        }
        return layout.copy(pages = layout.pages.map { page -> page.copy(items = page.items.map(::rename)) }, dock = layout.dock.map(::rename))
    }

    /** Removes uninstalled apps, collapses one-app folders, drops empty pages. */
    fun prune(layout: LauncherLayout, installed: Set<String>): LauncherLayout {
        fun clean(item: HomeItem): HomeItem? = when (item) {
            is HomeItem.App -> item.takeIf { it.appKey in installed }
            is HomeItem.Folder -> {
                val keys = item.folder.appKeys.filter { it in installed }.distinct()
                when (keys.size) {
                    0 -> null
                    1 -> HomeItem.App(newId("app"), keys[0], item.x, item.y)
                    else -> if (keys == item.folder.appKeys) item else item.copy(folder = item.folder.copy(appKeys = keys))
                }
            }
            else -> item
        }
        var changed = false
        val pages = layout.pages.map { page ->
            val items = page.items.mapNotNull(::clean)
            if (items != page.items) changed = true
            if (items == page.items) page else page.copy(items = items)
        }
        val dock = layout.dock.mapNotNull(::clean)
        if (dock != layout.dock) changed = true
        if (!changed) return layout
        return removeEmptyPages(layout.copy(pages = pages, dock = reindexDock(dock)))
    }

    /**
     * Reconciles the layout with the installed app set: follows renamed entries, prunes removed apps
     * and records the installed set. Android always has some apps, so an empty list is a failed answer.
     */
    fun sync(layout: LauncherLayout, installedOrdered: List<String>, grid: GridConfig, placeNew: Boolean = false): LauncherLayout {
        if (installedOrdered.isEmpty()) return layout
        val installed = installedOrdered.toHashSet()
        var result = prune(follow(layout, heirsOf(keysOnHome(layout), layout.knownAppKeys, installed)), installed)
        // Shortcuts go with their app. Not every app that offers them has an icon of its own, so only those known to be gone.
        val here = installed.mapTo(HashSet()) { it.substringBefore('/') }
        val left = layout.knownAppKeys.mapTo(HashSet()) { it.substringBefore('/') } - here
        shortcuts(result).filter { it.packageName in left }.forEach { result = removeEmptyPages(removeItem(result, it.id)) }
        // Newly installed apps are placed only if the user wants that; they are in the App Library anyway
        // and can be added to the home screen from there or from search.
        if (placeNew && layout.knownAppKeys.isNotEmpty()) {
            // A new work profile would fill whole pages with its apps.
            installedOrdered.filter { it !in layout.knownAppKeys && AppInfo.isOwn(it) }.forEach { result = addApp(result, it, grid) }
        }
        return if (result.knownAppKeys == installed) result else result.copy(knownAppKeys = installed)
    }

    fun keysOnHome(layout: LauncherLayout): Set<String> {
        val set = HashSet<String>()
        layout.pages.forEach { page -> page.items.forEach { set.addAll(it.appKeys) } }
        layout.dock.forEach { set.addAll(it.appKeys) }
        return set
    }

    fun shortcuts(layout: LauncherLayout): List<HomeItem.Shortcut> =
        (layout.pages.flatMap { it.items } + layout.dock).filterIsInstance<HomeItem.Shortcut>()

    /** Every widget, those in stacks too. */
    fun widgets(layout: LauncherLayout): List<HomeItem> = layout.pages.flatMap { page -> page.items.flatMap { it.singleWidgets } }

    fun widgetIds(layout: LauncherLayout): Set<Int> =
        widgets(layout).filterIsInstance<HomeItem.AndroidWidget>().mapTo(HashSet()) { it.appWidgetId } - NO_WIDGET

    /** Changes one widget, also when it is in a stack. */
    private fun changeWidget(layout: LauncherLayout, id: String, change: (HomeItem) -> HomeItem): LauncherLayout = layout.copy(
        pages = layout.pages.map { page ->
            if (page.items.none { item -> item.singleWidgets.any { it.id == id } }) return@map page
            page.copy(
                items = page.items.map { item ->
                    when {
                        item is HomeItem.WidgetStack -> item.copy(widgets = item.widgets.map { if (it.id == id) change(it) else it })
                        item.id == id -> change(item)
                        else -> item
                    }
                },
            )
        },
    )

    /** Widget [itemId] shows [appWidgetId] from now on, in the same place. */
    fun withWidgetId(layout: LauncherLayout, itemId: String, appWidgetId: Int): LauncherLayout =
        changeWidget(layout, itemId) { if (it is HomeItem.AndroidWidget) it.copy(appWidgetId = appWidgetId) else it }

    // ---------------------------------------------------------------- widget stacks

    /** Whether [item] can go on top of [other]: both widgets, of one size, and not too many. */
    fun canStack(item: HomeItem, other: HomeItem): Boolean =
        item.isWidget && other.isWidget && item.id != other.id && item.spanX == other.spanX && item.spanY == other.spanY &&
            item.singleWidgets.size + other.singleWidgets.size <= HomeItem.WidgetStack.MAX

    /** [item] on top of [other], in its place. */
    private fun stacked(other: HomeItem, item: HomeItem): HomeItem.WidgetStack {
        val below = other.singleWidgets
        val id = (other as? HomeItem.WidgetStack)?.id ?: newId("stack")
        val front = below.size + ((item as? HomeItem.WidgetStack)?.shown ?: 0)
        return HomeItem.WidgetStack(id, below + item.singleWidgets, other.x, other.y, other.spanX, other.spanY, shown = front)
    }

    private fun changeStack(layout: LauncherLayout, stackId: String, change: (HomeItem.WidgetStack) -> HomeItem?): LauncherLayout =
        replaceItem(layout, stackId) { if (it is HomeItem.WidgetStack) change(it) else it }

    fun showInStack(layout: LauncherLayout, stackId: String, index: Int): LauncherLayout =
        changeStack(layout, stackId) { if (index in it.widgets.indices) it.copy(shown = index) else it }

    /** Widget [id] of a stack goes one place up or down; the one in front stays in front. */
    fun moveInStack(layout: LauncherLayout, stackId: String, id: String, by: Int): LauncherLayout = changeStack(layout, stackId) { stack ->
        val at = stack.widgets.indexOfFirst { it.id == id }
        if (at < 0 || at + by !in stack.widgets.indices) return@changeStack stack
        val order = moved(stack.widgets, stack.widgets[at], at + by)
        stack.copy(widgets = order, shown = order.indexOf(stack.front).coerceAtLeast(0))
    }

    /** [stack] with only [widgets] in it: one stands there by itself, none leaves nothing. */
    fun restack(stack: HomeItem.WidgetStack, widgets: List<HomeItem>): HomeItem? = when (widgets.size) {
        0 -> null
        1 -> widgets[0].withSpan(stack.spanX, stack.spanY).moveTo(stack.x, stack.y)
        else -> {
            val front = widgets.indexOfFirst { it.id == stack.front?.id }
            stack.copy(widgets = widgets.map { it.withSpan(stack.spanX, stack.spanY) }, shown = if (front < 0) 0 else front)
        }
    }

    /** Takes widget [id] out of its stack and off the home screen. */
    fun removeFromStack(layout: LauncherLayout, stackId: String, id: String): LauncherLayout =
        changeStack(layout, stackId) { stack -> restack(stack, stack.widgets.filterNot { it.id == id }) }

    /** Widget [id] stands by itself again, on the page of its stack when that has room. */
    fun takeFromStack(layout: LauncherLayout, stackId: String, id: String, grid: GridConfig): LauncherLayout {
        val page = pageIndexOf(layout, stackId)
        val widget = (findItem(layout, stackId) as? HomeItem.WidgetStack)?.widgets?.firstOrNull { it.id == id } ?: return layout
        return placeAnywhere(removeFromStack(layout, stackId, id), widget, grid, page)
    }

    /** Fits every item into [grid] (after a grid size change), moving what no longer fits. */
    fun reflow(layout: LauncherLayout, grid: GridConfig): LauncherLayout {
        val overflow = ArrayList<HomeItem>()
        val pages = layout.pages.map { page ->
            val placed = ArrayList<HomeItem>()
            for (item in page.items.sortedWith(compareBy({ it.y }, { it.x }))) {
                val clamped = clampSpan(item, grid)
                val occ = occupancy(placed, grid)
                if (fits(occ, clamped.x, clamped.y, clamped.spanX, clamped.spanY, grid)) placed += clamped else overflow += clamped
            }
            page.copy(items = placed)
        }
        val dockCandidates = layout.dock.filterNot { it.isWidget }.map(::small)
        overflow += layout.dock.filter { it.isWidget }
        overflow += dockCandidates.drop(grid.dockCapacity)
        var result = layout.copy(pages = pages, dock = reindexDock(dockCandidates.take(grid.dockCapacity)))
        for (item in overflow) result = placeAnywhere(result, item, grid)
        return removeEmptyPages(result)
    }

    fun clampSpan(item: HomeItem, grid: GridConfig): HomeItem = when (item) {
        is HomeItem.BuiltInWidget, is HomeItem.AndroidWidget, is HomeItem.WidgetStack ->
            item.withSpan(item.spanX.coerceIn(1, grid.columns), item.spanY.coerceIn(1, grid.rows))
        else -> item
    }

    /**
     * Gives a widget another size where it stands. Only free cells are taken: when the wished size
     * does not fit, one side of it may; otherwise nothing changes.
     */
    fun resizeWidget(layout: LauncherLayout, id: String, spanX: Int, spanY: Int, grid: GridConfig): LauncherLayout {
        val page = layout.pages.getOrNull(pageIndexOf(layout, id)) ?: return layout
        val item = page.items.first { it.id == id }
        if (!item.isWidget) return layout
        val occ = occupancy(page.items, grid, exclude = setOf(id))
        val size = listOf(spanX to spanY, spanX to item.spanY, item.spanX to spanY)
            .firstOrNull { (x, y) -> x > 0 && y > 0 && fits(occ, item.x, item.y, x, y, grid) } ?: return layout
        return replaceItem(layout, id) { it.withSpan(size.first, size.second) }
    }

    fun changeBuiltIn(layout: LauncherLayout, id: String, change: (HomeItem.BuiltInWidget) -> HomeItem.BuiltInWidget): LauncherLayout =
        changeWidget(layout, id) { if (it is HomeItem.BuiltInWidget) change(it) else it }

    /** First free spot starting at [startPage]; appends a page when everything is full. */
    fun placeAnywhere(layout: LauncherLayout, item: HomeItem, grid: GridConfig, startPage: Int = 0): LauncherLayout {
        val fitted = clampSpan(item, grid)
        val pages = layout.pages.toMutableList()
        if (pages.isEmpty()) pages += HomePage(newId("page"))
        val order = (startPage.coerceIn(0, pages.lastIndex) until pages.size) + (0 until startPage.coerceIn(0, pages.size))
        for (index in order) {
            val cell = findFreeCell(pages[index].items, grid, fitted.spanX, fitted.spanY) ?: continue
            pages[index] = pages[index].copy(items = pages[index].items + fitted.moveTo(cell.first, cell.second))
            return layout.copy(pages = pages)
        }
        pages += HomePage(newId("page"), listOf(fitted.moveTo(0, 0)))
        return layout.copy(pages = pages)
    }

    fun removeEmptyPages(layout: LauncherLayout, keepIndex: Int? = null): LauncherLayout {
        val kept = layout.pages.filterIndexed { index, page -> page.items.isNotEmpty() || index == keepIndex }
        val pages = kept.ifEmpty { listOf(layout.pages.firstOrNull()?.copy(items = emptyList()) ?: HomePage(newId("page"))) }
        return if (pages == layout.pages) layout else layout.copy(pages = pages)
    }

    fun ensureTrailingEmptyPage(layout: LauncherLayout): LauncherLayout {
        val last = layout.pages.lastOrNull()
        return if (last != null && last.items.isEmpty()) layout else layout.copy(pages = layout.pages + HomePage(newId("page")))
    }

    /** Puts [item] back where it was: on [page], or in the dock when that is null; near it when the place is taken. */
    fun putBack(layout: LauncherLayout, item: HomeItem, page: Int?, grid: GridConfig): LauncherLayout {
        // Apps that came back another way meanwhile stay where they are now.
        val here = keysOnHome(layout)
        if (item.appKeys.any { it in here }) {
            val folder = (item as? HomeItem.Folder)?.folder ?: return layout
            val left = folder.appKeys - here
            val rest = when (left.size) {
                0 -> return layout
                1 -> HomeItem.App(newId("app"), left[0], item.x, item.y)
                else -> item.copy(folder = folder.copy(appKeys = left))
            }
            return putBack(layout, rest, page, grid)
        }
        if (page == null && layout.dock.size < grid.dockCapacity) {
            return layout.copy(dock = reindexDock(layout.dock.toMutableList().apply { add(item.x.coerceIn(0, size), item) }))
        }
        val pages = layout.pages.toMutableList()
        val index = (page ?: 0).coerceIn(0, pages.size)
        if (index == pages.size) pages += HomePage(newId("page"))
        val at = pages[index]
        if (page != null && fits(occupancy(at.items, grid), item.x, item.y, item.spanX, item.spanY, grid)) {
            pages[index] = at.copy(items = at.items + item)
            return layout.copy(pages = pages)
        }
        return placeAnywhere(layout.copy(pages = pages), item, grid, index)
    }

    /** Page [from] goes to place [to]; the others close up. */
    fun movePage(layout: LauncherLayout, from: Int, to: Int): LauncherLayout {
        if (from !in layout.pages.indices || to !in layout.pages.indices || from == to) return layout
        return layout.copy(pages = layout.pages.toMutableList().apply { add(to, removeAt(from)) })
    }

    /**
     * Closes the gaps of a page: icons and folders follow each other from the top left, in the order
     * they had or in [order]. Widgets stay where they are.
     */
    fun tidyPage(layout: LauncherLayout, index: Int, grid: GridConfig, order: Comparator<HomeItem>? = null): LauncherLayout {
        val page = layout.pages.getOrNull(index) ?: return layout
        val (widgets, icons) = page.items.partition { it.isWidget || it.spanX > 1 }
        val taken = occupancy(widgets, grid)
        val free = (0 until grid.rows).flatMap { y -> (0 until grid.columns).map { x -> x to y } }.filter { (x, y) -> fits(taken, x, y, 1, 1, grid) }
        if (free.size < icons.size) return layout
        val inOrder = icons.sortedWith(compareBy({ it.y }, { it.x })).let { if (order == null) it else it.sortedWith(order) }
        val tidied = inOrder.mapIndexed { i, item -> free[i].let { (x, y) -> if (item.x == x && item.y == y) item else item.moveTo(x, y) } }
        return layout.copy(pages = layout.pages.toMutableList().also { it[index] = page.copy(items = widgets + tidied) })
    }

    private fun reindexDock(dock: List<HomeItem>): List<HomeItem> =
        dock.mapIndexed { i, item -> if (item.x == i && item.y == 0) item else item.moveTo(i, 0) }

    // ---------------------------------------------------------------- lookups & edits

    fun findItem(layout: LauncherLayout, id: String): HomeItem? =
        layout.pages.firstNotNullOfOrNull { page -> page.items.firstOrNull { it.id == id } }
            ?: layout.dock.firstOrNull { it.id == id }

    fun findFolder(layout: LauncherLayout, folderId: String): HomeItem.Folder? =
        findItem(layout, folderId) as? HomeItem.Folder

    fun pageIndexOf(layout: LauncherLayout, id: String): Int =
        layout.pages.indexOfFirst { page -> page.items.any { it.id == id } }

    fun removeItem(layout: LauncherLayout, id: String): LauncherLayout {
        val pages = layout.pages.map { page ->
            if (page.items.none { it.id == id }) page else page.copy(items = page.items.filterNot { it.id == id })
        }
        val dock = if (layout.dock.any { it.id == id }) reindexDock(layout.dock.filterNot { it.id == id }) else layout.dock
        return layout.copy(pages = pages, dock = dock)
    }

    /** The apps among [ids] go into one new folder, in the place of the first of them; null when they are fewer than two. */
    fun groupIntoFolder(layout: LauncherLayout, ids: List<String>, nameFor: (String) -> String): LauncherLayout? {
        val apps = ids.mapNotNull { findItem(layout, it) as? HomeItem.App }.distinctBy { it.appKey }
        if (apps.size < 2) return null
        val first = apps.first()
        val folderId = newId("folder")
        val folder = HomeItem.Folder(folderId, FolderItem(folderId, nameFor(first.appKey), apps.map { it.appKey }))
        return apps.drop(1).fold(replaceItem(layout, first.id) { folder.moveTo(it.x, it.y) }) { rest, app -> removeItem(rest, app.id) }
    }

    /** Brings [ids] to a page, each to its first free cell; those that find no room there go to the next with some. */
    fun gatherOnPage(layout: LauncherLayout, ids: List<String>, page: Int, grid: GridConfig): LauncherLayout {
        val coming = ids.filter { pageIndexOf(layout, it) != page }.mapNotNull { findItem(layout, it) }
        return coming.fold(layout) { rest, item -> placeAnywhere(removeItem(rest, item.id), item, grid, page) }
    }

    fun replaceItem(layout: LauncherLayout, id: String, transform: (HomeItem) -> HomeItem?): LauncherLayout {
        val pages = layout.pages.map { page ->
            if (page.items.none { it.id == id }) page else page.copy(items = page.items.mapNotNull { if (it.id == id) transform(it) else it })
        }
        val dock = if (layout.dock.any { it.id == id }) {
            reindexDock(layout.dock.mapNotNull { if (it.id == id) transform(it) else it })
        } else {
            layout.dock
        }
        return layout.copy(pages = pages, dock = dock)
    }

    private fun small(item: HomeItem): HomeItem = if (item is HomeItem.Folder && item.big) item.copy(big = false) else item

    /**
     * Shows a folder of a page over 2×2 cells or one. It grows where it stands when it can, else at the
     * nearest place with room on its page; null when there is none.
     */
    fun resizeFolder(layout: LauncherLayout, id: String, big: Boolean, grid: GridConfig): LauncherLayout? {
        val page = layout.pages.getOrNull(pageIndexOf(layout, id)) ?: return null
        val folder = page.items.first { it.id == id } as? HomeItem.Folder ?: return null
        if (!big) return replaceItem(layout, id) { small(folder) }
        val occ = occupancy(page.items, grid, exclude = setOf(id))
        val (x, y) = listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1).map { (dx, dy) -> folder.x - dx to folder.y - dy }
            .firstOrNull { (x, y) -> fits(occ, x, y, 2, 2, grid) }
            ?: findFreeCell(page.items, grid, 2, 2, folder.x, folder.y, exclude = setOf(id))
            ?: return null
        return replaceItem(layout, id) { folder.copy(big = true, x = x, y = y) }
    }

    /** Removes [appKey] from a folder; a folder left with one app turns back into that app. */
    fun removeFromFolder(layout: LauncherLayout, folderId: String, appKey: String): LauncherLayout =
        replaceItem(layout, folderId) { item ->
            val folder = item as? HomeItem.Folder ?: return@replaceItem item
            val keys = folder.folder.appKeys.filterNot { it == appKey }
            when (keys.size) {
                0 -> null
                1 -> HomeItem.App(newId("app"), keys[0], folder.x, folder.y)
                else -> folder.copy(folder = folder.folder.copy(appKeys = keys))
            }
        }

    /** Puts [keys] at the end of a folder. They leave the place they had: an app is on the home screen once. */
    fun addToFolder(layout: LauncherLayout, folderId: String, keys: List<String>): LauncherLayout {
        val folder = findFolder(layout, folderId) ?: return layout
        val new = keys.distinct() - folder.folder.appKeys.toSet()
        if (new.isEmpty()) return layout
        return replaceItem(prune(layout, keysOnHome(layout) - new.toSet()), folderId) { item ->
            if (item is HomeItem.Folder) item.copy(folder = item.folder.copy(appKeys = item.folder.appKeys + new)) else item
        }
    }

    fun moveInFolder(layout: LauncherLayout, folderId: String, appKey: String, index: Int): LauncherLayout =
        replaceItem(layout, folderId) { item ->
            if (item is HomeItem.Folder && appKey in item.folder.appKeys) {
                item.copy(folder = item.folder.copy(appKeys = moved(item.folder.appKeys, appKey, index)))
            } else {
                item
            }
        }

    /** [list] with [element] taken out and put back at [index]. */
    fun <T> moved(list: List<T>, element: T, index: Int): List<T> =
        (list - element).toMutableList().apply { add(index.coerceIn(0, size), element) }

    fun renameFolder(layout: LauncherLayout, folderId: String, name: String): LauncherLayout =
        replaceItem(layout, folderId) { item ->
            if (item is HomeItem.Folder) item.copy(folder = item.folder.copy(name = name)) else item
        }

    fun colorFolder(layout: LauncherLayout, folderId: String, color: AccentColor?): LauncherLayout =
        replaceItem(layout, folderId) { item ->
            if (item is HomeItem.Folder) item.copy(folder = item.folder.copy(color = color)) else item
        }

    // ---------------------------------------------------------------- drag & drop

    /** Applies a drop. Empty pages are kept; the caller compacts them when editing ends. */
    fun applyDrop(
        layout: LauncherLayout,
        payload: DragPayload,
        target: DropTarget,
        grid: GridConfig,
        folderNameFor: (String) -> String,
    ): DropOutcome {
        val item = payload.item
        val from = payload.source
        // Back into the folder it came from: taking it out first could have dissolved the folder.
        if (from is DragSource.Folder && target.mergeId == from.folderId) return DropOutcome(layout, accepted = true)
        if (target is DropTarget.InFolder) {
            val app = item as? HomeItem.App ?: return DropOutcome(layout, accepted = false)
            return DropOutcome(moveInFolder(layout, target.folderId, app.appKey, target.index), accepted = true)
        }
        val base = when (val source = from) {
            is DragSource.Folder -> {
                val app = item as? HomeItem.App ?: return DropOutcome(layout, accepted = false)
                removeFromFolder(layout, source.folderId, app.appKey)
            }
            else -> removeItem(layout, item.id)
        }
        return when (target) {
            DropTarget.None -> DropOutcome(layout, accepted = false)
            DropTarget.RemoveFromHome -> DropOutcome(
                layout = base,
                accepted = true,
            )
            DropTarget.Uninstall -> if (item is HomeItem.App) {
                DropOutcome(layout, accepted = true, effect = DropEffect.Uninstall(item.appKey))
            } else {
                DropOutcome(layout, accepted = false)
            }
            is DropTarget.Cell -> dropOnCell(layout, base, payload, target, grid, folderNameFor)
            is DropTarget.Dock -> dropOnDock(layout, base, payload, target, grid, folderNameFor)
            is DropTarget.InFolder -> DropOutcome(layout, accepted = false)
        }
    }

    /**
     * Drops [payload] with the rest of the [selected] icons following it: into the same folder, or to the
     * free cells around it. Null when it was not one of several, or [target] takes only one.
     */
    fun dropTogether(
        layout: LauncherLayout,
        payload: DragPayload,
        target: DropTarget,
        selected: List<String>,
        grid: GridConfig,
        folderNameFor: (String) -> String,
    ): LauncherLayout? {
        val lead = payload.item
        if (lead.id !in selected || target !is DropTarget.Cell && target.mergeId == null) return null
        val others = selected.filter { it != lead.id && it != target.mergeId }.mapNotNull { findItem(layout, it) }
        if (others.isEmpty()) return null
        val alone = others.fold(layout) { rest, item -> removeItem(rest, item.id) }
        val outcome = applyDrop(alone, payload, target, grid, folderNameFor)
        if (!outcome.accepted) return null
        var result = outcome.layout
        val folder = if (target.mergeId == null || lead !is HomeItem.App) {
            null
        } else {
            (result.pages.flatMap { it.items } + result.dock).firstOrNull { it is HomeItem.Folder && lead.appKey in it.folder.appKeys }
        }
        val (joining, loose) = others.partition { folder != null && it is HomeItem.App }
        if (folder != null && joining.isNotEmpty()) {
            val keys = joining.map { (it as HomeItem.App).appKey }
            result = replaceItem(result, folder.id) { (it as HomeItem.Folder).copy(folder = it.folder.copy(appKeys = (it.folder.appKeys + keys).distinct())) }
        }
        val page = (target as? DropTarget.Cell)?.page ?: (payload.source as? DragSource.Page)?.pageIndex ?: 0
        return loose.fold(result) { rest, item ->
            val at = rest.pages.getOrNull(page)
            val cell = if (at != null && target is DropTarget.Cell) findFreeCell(at.items, grid, item.spanX, item.spanY, target.x, target.y) else null
            if (at == null || cell == null) {
                placeAnywhere(rest, item, grid, page)
            } else {
                rest.copy(pages = rest.pages.toMutableList().also { it[page] = at.copy(items = at.items + item.moveTo(cell.first, cell.second)) })
            }
        }
    }

    private fun mergeInto(other: HomeItem, app: HomeItem.App, folderNameFor: (String) -> String): HomeItem? = when (other) {
        is HomeItem.App -> if (other.appKey == app.appKey) {
            other
        } else {
            val folderId = newId("folder")
            HomeItem.Folder(
                id = folderId,
                folder = FolderItem(folderId, folderNameFor(other.appKey), listOf(other.appKey, app.appKey)),
                x = other.x,
                y = other.y,
            )
        }
        is HomeItem.Folder -> if (app.appKey in other.folder.appKeys) {
            other
        } else {
            other.copy(folder = other.folder.copy(appKeys = other.folder.appKeys + app.appKey))
        }
        else -> null
    }

    private fun dropOnCell(
        original: LauncherLayout,
        base: LauncherLayout,
        payload: DragPayload,
        target: DropTarget.Cell,
        grid: GridConfig,
        folderNameFor: (String) -> String,
    ): DropOutcome {
        if (target.page < 0) return DropOutcome(original, accepted = false)
        val item = payload.item
        val pages = base.pages.toMutableList()
        while (pages.size <= target.page) pages += HomePage(newId("page"))
        val page = pages[target.page]

        if (target.mergeWithId != null && item is HomeItem.App) {
            val other = page.items.firstOrNull { it.id == target.mergeWithId }
            val merged = other?.let { mergeInto(it, item, folderNameFor) }
            if (other != null && merged != null) {
                pages[target.page] = page.copy(items = page.items.map { if (it.id == other.id) merged else it })
                return DropOutcome(base.copy(pages = pages), accepted = true)
            }
        }

        val below = target.mergeWithId?.let { id -> page.items.firstOrNull { it.id == id } }
        if (below != null && canStack(item, below)) {
            pages[target.page] = page.copy(items = page.items.map { if (it.id == below.id) stacked(below, item) else it })
            return DropOutcome(base.copy(pages = pages), accepted = true)
        }

        val spanX = item.spanX.coerceAtMost(grid.columns)
        val spanY = item.spanY.coerceAtMost(grid.rows)
        val x = target.x.coerceIn(0, grid.columns - spanX)
        val y = target.y.coerceIn(0, grid.rows - spanY)
        val occ = occupancy(page.items, grid)
        var items = page.items
        val position: Pair<Int, Int> = if (fits(occ, x, y, spanX, spanY, grid)) {
            x to y
        } else {
            val occupant = itemAt(page.items, x, y)
            val source = payload.source
            val swapWith = occupant?.takeIf {
                it.spanX == 1 && it.spanY == 1 && spanX == 1 && spanY == 1 &&
                    source is DragSource.Page && source.pageIndex == target.page
            }
            if (swapWith != null) {
                items = items.map { if (it.id == swapWith.id) it.moveTo(item.x, item.y) else it }
                x to y
            } else {
                findFreeCell(page.items, grid, spanX, spanY, x, y) ?: return DropOutcome(original, accepted = false)
            }
        }
        pages[target.page] = page.copy(items = items + item.moveTo(position.first, position.second))
        return DropOutcome(base.copy(pages = pages), accepted = true)
    }

    private fun dropOnDock(
        original: LauncherLayout,
        base: LauncherLayout,
        payload: DragPayload,
        target: DropTarget.Dock,
        grid: GridConfig,
        folderNameFor: (String) -> String,
    ): DropOutcome {
        val item = small(payload.item)
        if (item.isWidget) return DropOutcome(original, accepted = false)
        val dock = base.dock.toMutableList()
        if (target.mergeWithId != null && item is HomeItem.App) {
            val index = dock.indexOfFirst { it.id == target.mergeWithId }
            if (index >= 0) {
                val merged = mergeInto(dock[index], item, folderNameFor)
                if (merged != null) {
                    dock[index] = merged
                    return DropOutcome(base.copy(dock = reindexDock(dock)), accepted = true)
                }
            }
        }
        val index = target.index.coerceIn(0, dock.size)
        if (dock.size < grid.dockCapacity) {
            dock.add(index, item)
            return DropOutcome(base.copy(dock = reindexDock(dock)), accepted = true)
        }
        if (dock.isEmpty()) return DropOutcome(original, accepted = false)
        val swapIndex = index.coerceAtMost(dock.lastIndex)
        val displaced = dock[swapIndex]
        dock[swapIndex] = item
        var result = base.copy(dock = reindexDock(dock))
        val source = payload.source
        result = if (source is DragSource.Page && source.pageIndex in result.pages.indices) {
            val page = result.pages[source.pageIndex]
            if (fits(occupancy(page.items, grid), item.x, item.y, 1, 1, grid)) {
                val pages = result.pages.toMutableList()
                pages[source.pageIndex] = page.copy(items = page.items + displaced.moveTo(item.x, item.y))
                result.copy(pages = pages)
            } else {
                placeAnywhere(result, displaced, grid, source.pageIndex)
            }
        } else {
            placeAnywhere(result, displaced, grid)
        }
        return DropOutcome(result, accepted = true)
    }
}
