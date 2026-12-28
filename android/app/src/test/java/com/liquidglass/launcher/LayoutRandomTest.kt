package com.liquidglass.launcher

import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.appKeys
import com.liquidglass.launcher.model.isWidget
import com.liquidglass.launcher.model.singleWidgets
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Thousands of random moves: nothing may get lost, doubled, or lie on something else. */
class LayoutRandomTest {

    private val apps = (1..60).map { "p$it/a" }
    private val grids = listOf(GridConfig(4, 5), GridConfig(4, 6), GridConfig(5, 6), GridConfig(5, 7), GridConfig(6, 7))

    private fun problem(layout: LauncherLayout, grid: GridConfig): String? {
        val all = layout.pages.flatMap { it.items } + layout.dock
        all.groupBy { it.id }.values.firstOrNull { it.size > 1 }?.let { return "one id twice: $it" }
        all.flatMap { it.appKeys }.groupBy { it }.values.firstOrNull { it.size > 1 }?.let { return "one app twice: $it" }
        all.filterIsInstance<HomeItem.Folder>().firstOrNull { it.folder.appKeys.size < 2 }?.let { return "a folder of one: $it" }
        for (page in layout.pages) {
            val taken = HashSet<Pair<Int, Int>>()
            for (item in page.items) for (x in item.x until item.x + item.spanX) for (y in item.y until item.y + item.spanY) {
                if (x !in 0 until grid.columns || y !in 0 until grid.rows) return "off the page: $item"
                if (!taken.add(x to y)) return "on something else: $item"
            }
        }
        if (layout.dock.size > grid.dockCapacity) return "too many in the dock"
        if (layout.dock.withIndex().any { (i, item) -> item.x != i || item.isWidget || item.spanX > 1 }) return "a disordered dock: ${layout.dock}"
        if (layout.pages.isEmpty()) return "no page"
        all.filterIsInstance<HomeItem.WidgetStack>().firstOrNull { stack ->
            stack.widgets.size !in 2..HomeItem.WidgetStack.MAX || stack.shown !in stack.widgets.indices ||
                stack.widgets.any { it is HomeItem.WidgetStack || !it.isWidget || it.spanX != stack.spanX || it.spanY != stack.spanY }
        }?.let { return "a wrong stack: $it" }
        return null
    }

    private fun content(layout: LauncherLayout): Map<String, Int> =
        (layout.pages.flatMap { it.items } + layout.dock).flatMap { item -> item.appKeys.ifEmpty { item.singleWidgets.map { it.id }.ifEmpty { listOf(item.id) } } }.groupingBy { it }.eachCount()

    @Test fun nothingIsLostHoweverIconsAreMoved() {
        repeat(400) { seed ->
            val random = Random(seed)
            var grid = grids.random(random)
            var layout = LauncherLayout(pages = listOf(HomePage("p")))
            val log = ArrayDeque<String>()
            repeat(150) {
                val items = layout.pages.flatMap { it.items } + layout.dock
                val before = layout
                val keeps: Boolean // everything has to be there afterwards
                val step: String
                fun payload(): DragPayload? {
                    val item = items.randomOrNull(random) ?: return null
                    if (item is HomeItem.Folder && random.nextBoolean()) return DragPayload(HomeItem.App(LayoutEngine.newId("app"), item.folder.appKeys.random(random)), DragSource.Folder(item.id))
                    val page = LayoutEngine.pageIndexOf(layout, item.id)
                    return DragPayload(item, if (page < 0) DragSource.Dock else DragSource.Page(page))
                }
                fun target(item: HomeItem): DropTarget {
                    val on = items.filter { it.id != item.id && (it is HomeItem.App || it is HomeItem.Folder) }.randomOrNull(random)
                    val merge = on?.id?.takeIf { random.nextInt(3) == 0 && item is HomeItem.App }
                    if (merge != null) {
                        val page = LayoutEngine.pageIndexOf(layout, merge)
                        return if (page < 0) DropTarget.Dock(on.x, merge) else DropTarget.Cell(page, on.x, on.y, merge)
                    }
                    val below = items.firstOrNull { LayoutEngine.canStack(item, it) }
                    if (below != null && random.nextInt(3) > 0) return DropTarget.Cell(LayoutEngine.pageIndexOf(layout, below.id), below.x, below.y, below.id)
                    return if (random.nextInt(4) == 0) DropTarget.Dock(random.nextInt(7)) else DropTarget.Cell(random.nextInt(layout.pages.size + 1), random.nextInt(grid.columns), random.nextInt(grid.rows))
                }
                when (random.nextInt(14)) {
                    0, 1 -> { val key = apps.random(random); layout = LayoutEngine.addApp(layout, key, grid, random.nextInt(layout.pages.size)); step = "add $key"; keeps = false }
                    2 -> {
                        val widget = HomeItem.BuiltInWidget(LayoutEngine.newId("w"), BuiltInWidgetType.NOTE, 0, 0, random.nextInt(1, 3), random.nextInt(1, 3))
                        if (items.sumOf { it.singleWidgets.size } < 9) layout = LayoutEngine.placeAnywhere(layout, widget, grid, random.nextInt(layout.pages.size)); step = "add $widget"; keeps = false
                    }
                    3, 4, 5, 6 -> {
                        val p = payload() ?: return@repeat
                        val t = target(p.item)
                        layout = LayoutEngine.applyDrop(layout, p, t, grid) { "Ad" }.layout
                        step = "drop $p on $t"; keeps = true
                    }
                    7 -> {
                        val picked = items.filter { it is HomeItem.App || it is HomeItem.Shortcut }.shuffled(random).take(random.nextInt(1, 6))
                        val lead = picked.firstOrNull() ?: return@repeat
                        val page = LayoutEngine.pageIndexOf(layout, lead.id)
                        val t = target(lead)
                        layout = LayoutEngine.dropTogether(layout, DragPayload(lead, if (page < 0) DragSource.Dock else DragSource.Page(page)), t, picked.map { it.id }, grid) { "Ad" } ?: layout
                        step = "drop together ${picked.map { it.id }} on $t"; keeps = true
                    }
                    8 -> { grid = grids.random(random); layout = LayoutEngine.reflow(layout, grid); step = "grid $grid"; keeps = true }
                    9 -> {
                        val ids = items.filter { it is HomeItem.App }.shuffled(random).take(random.nextInt(1, 6)).map { it.id }
                        layout = if (random.nextBoolean()) LayoutEngine.groupIntoFolder(layout, ids) { "Ad" } ?: layout else LayoutEngine.gatherOnPage(layout, ids, random.nextInt(layout.pages.size), grid)
                        step = "group or gather $ids"; keeps = true
                    }
                    11 -> {
                        val folder = items.filterIsInstance<HomeItem.Folder>().randomOrNull(random) ?: return@repeat
                        layout = LayoutEngine.resizeFolder(layout, folder.id, random.nextInt(4) > 0, grid) ?: layout
                        step = "resize $folder"; keeps = true
                    }
                    12 -> {
                        val stack = items.filterIsInstance<HomeItem.WidgetStack>().randomOrNull(random) ?: return@repeat
                        val widget = stack.widgets.random(random).id
                        layout = when (random.nextInt(4)) {
                            0 -> LayoutEngine.showInStack(layout, stack.id, random.nextInt(-1, 7))
                            1 -> LayoutEngine.moveInStack(layout, stack.id, widget, random.nextInt(-2, 3))
                            2 -> LayoutEngine.takeFromStack(layout, stack.id, widget, grid)
                            else -> LayoutEngine.takeFromStack(layout, stack.id, "none", grid)
                        }
                        step = "stack $stack"; keeps = true
                    }
                    10 -> {
                        val page = random.nextInt(layout.pages.size)
                        layout = LayoutEngine.tidyPage(LayoutEngine.movePage(layout, page, random.nextInt(layout.pages.size)), page, grid, if (random.nextBoolean()) compareBy { it.id } else null)
                        items.filter { it.isWidget }.randomOrNull(random)?.let { layout = LayoutEngine.resizeWidget(layout, it.id, random.nextInt(1, 6), random.nextInt(1, 6), grid) }
                        step = "tidy $page"; keeps = true
                    }
                    else -> {
                        // Removed, something else happens, and put back.
                        val item = items.randomOrNull(random) ?: return@repeat
                        val page = LayoutEngine.pageIndexOf(layout, item.id).takeIf { it >= 0 }
                        layout = LayoutEngine.removeItem(layout, item.id)
                        if (random.nextBoolean()) layout = LayoutEngine.addApp(layout, item.appKeys.randomOrNull(random) ?: apps.random(random), grid)
                        layout = LayoutEngine.putBack(LayoutEngine.removeEmptyPages(layout), item, page, grid)
                        step = "put back $item"; keeps = false
                        assertTrue("seed $seed: lost by $step", content(layout).keys.containsAll(content(before).keys))
                    }
                }
                log.addLast(step)
                if (log.size > 3) log.removeFirst()
                problem(layout, grid)?.let { throw AssertionError("seed $seed: $it\nafter ${log.joinToString("\nafter ")}\nbefore: $before\nnow: $layout") }
                if (keeps && content(layout) != content(before)) {
                    throw AssertionError("seed $seed: not the same things after $step\nbefore: $before\nnow: $layout")
                }
            }
        }
    }
}
