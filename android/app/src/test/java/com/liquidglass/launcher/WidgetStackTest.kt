package com.liquidglass.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import com.liquidglass.launcher.ui.screens.home.SpanLimits
import com.liquidglass.launcher.ui.screens.home.stackLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Widgets on top of each other. */
@RunWith(RobolectricTestRunner::class)
class WidgetStackTest : LauncherFlows() {

    private val items get() = vm.uiState.value.layout.pages.flatMap { it.items }
    private val stack get() = items.filterIsInstance<HomeItem.WidgetStack>().singleOrNull()
    private fun single(type: BuiltInWidgetType) = items.filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == type }

    /** Middle of an item, on the screen. */
    private fun TouchInjectionScope.middle(item: HomeItem): Offset {
        // The page's place: below the status bar, above the dock; found by the clock at its top.
        val cell = gridHeight / vm.uiState.value.grid.rows
        return Offset((item.x + item.spanX / 2f) * width / vm.uiState.value.grid.columns, gridTop + (item.y + item.spanY / 2f) * cell)
    }

    private var gridTop = 0f
    private var gridHeight = 0f

    private fun measureGrid() {
        // Two widgets of known height, one above the other.
        val calendar = rule.onNode(androidx.compose.ui.test.hasContentDescription("Takvim, bugün", substring = true)).fetchSemanticsNode().boundsInRoot
        val item = single(BuiltInWidgetType.CALENDAR)
        gridHeight = calendar.height / item.spanY * vm.uiState.value.grid.rows
        gridTop = calendar.top - item.y * calendar.height / item.spanY
    }

    private fun pull(at: HomeItem, by: Float) {
        rule.onRoot().performTouchInput {
            down(middle(at))
            repeat(12) { moveBy(Offset(0f, by / 12)) }
            up()
        }
        settle()
        settle()
    }

    @Test fun widgetsAreStackedSwipedAndTakenApart() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.CALENDAR, 4, 2)
        settle()
        measureGrid()
        vm.enterJiggle()
        settle()
        val clock = single(BuiltInWidgetType.CLOCK_DATE)
        val calendar = single(BuiltInWidgetType.CALENDAR)
        rule.onRoot().performTouchInput {
            down(middle(calendar))
            val way = middle(clock) - middle(calendar)
            repeat(10) { moveBy(way / 10f) }
        }
        settle()
        picture("stack-hover")
        rule.onRoot().performTouchInput { up() }
        settle()
        val made = stack!!
        assertEquals(listOf(clock.id, calendar.id), made.widgets.map { it.id })
        assertEquals("the one put on top is in front", 1, made.shown)
        assertEquals(clock.x to clock.y, made.x to made.y)
        picture("stack-edit")

        // Its sheet.
        rule.onNodeWithContentDescription("Widget'ı ayarla").performClick()
        settle()
        assertEquals(Overlay.WidgetStack(made.id), vm.uiState.value.overlay)
        picture("stack-sheet")
        vm.dismissOverlay()
        vm.exitJiggle()
        settle()
        picture("stack")

        // Pulled down for the one before, and search stays closed.
        pull(made, 300f)
        assertEquals(0, stack!!.shown)
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        picture("stack-clock")
        pull(made, -300f)
        assertEquals(1, stack!!.shown)
        page(1, of = 2).assertExists()

        // A tap is for the widget in front.
        vm.onItemTap(stack!!, null)

        vm.setUpAgain(stack!!)
        settle()
        rule.onNodeWithContentDescription("Takvim: Ayır").performClick()
        settle()
        assertNull(stack)
        assertEquals("the sheet of a stack that is gone", Overlay.None, vm.uiState.value.overlay)
        assertEquals(setOf(clock.id, calendar.id), items.map { it.id }.filter { it == clock.id || it == calendar.id }.toSet())
        single(BuiltInWidgetType.CLOCK_DATE).let { assertEquals(listOf(clock.x, clock.y, 4, 2), listOf(it.x, it.y, it.spanX, it.spanY)) }
    }

    @Test fun aNoteInAStackIsWrittenAndRemovedAndComesBack() = launcher {
        val note = HomeItem.BuiltInWidget("n", BuiltInWidgetType.NOTE, spanX = 4, spanY = 2)
        val clock = HomeItem.BuiltInWidget("c", BuiltInWidgetType.CLOCK_DATE, spanX = 4, spanY = 2)
        val media = HomeItem.BuiltInWidget("m", BuiltInWidgetType.MEDIA, spanX = 4, spanY = 2)
        val home = LauncherLayout(listOf(HomePage("p", listOf(HomeItem.WidgetStack("s", listOf(note, clock, media), 0, 1, 4, 2), HomeItem.App("a", appOf("Notlar").key, 0, 0)))))
        app.container.localBackups.save(PhoneBackup.create(vm.uiState.value.settings, home, vm.uiState.value.apps, "1"), always = true)
        vm.openLocalBackups()
        waitFor("list") { vm.uiState.value.overlay is Overlay.LocalBackups }
        vm.pickLocalBackup((vm.uiState.value.overlay as Overlay.LocalBackups).list.first())
        waitFor("question") { vm.uiState.value.overlay is Overlay.RestoreConfirm }
        vm.restoreBackup()
        waitFor("the stack") { stack != null }
        settle()
        val restored = stack!!
        assertEquals(listOf("NOTE", "CLOCK_DATE", "MEDIA"), restored.widgets.map { (it as HomeItem.BuiltInWidget).type.name })

        vm.setWidgetText(restored.widgets[0].id, "Süt al")
        settle()
        rule.onNodeWithText("Süt al", useUnmergedTree = true).assertExists()
        rule.onRoot().performTouchInput { down(rule.onNodeWithText("Süt al", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center); up() }
        settle()
        assertEquals("a tap opens the note in front", Overlay.EditWidget(restored.widgets[0].id), vm.uiState.value.overlay)
        vm.dismissOverlay()
        settle()

        vm.removeFromStack(restored.id, restored.widgets[1].id)
        assertEquals(2, stack!!.widgets.size)
        vm.undoRemoval()
        assertEquals(3, stack!!.widgets.size)
        vm.updateSettings { it.copy(lockLayout = true) }
        settle()
        assertTrue(vm.uiState.value.settings.lockLayout)
    }

    @Test fun onlyWidgetsOfOneSizeAreStacked() {
        fun widget(id: String, x: Int, y: Int) = HomeItem.BuiltInWidget(id, BuiltInWidgetType.CALENDAR, spanX = x, spanY = y)
        assertTrue(LayoutEngine.canStack(widget("a", 4, 2), widget("b", 4, 2)))
        assertTrue(!LayoutEngine.canStack(widget("a", 4, 2), widget("b", 2, 2)))
        assertTrue(!LayoutEngine.canStack(widget("a", 4, 2), widget("a", 4, 2)))
        val full = HomeItem.WidgetStack("s", List(HomeItem.WidgetStack.MAX) { widget("w$it", 2, 2) })
        assertTrue(!LayoutEngine.canStack(widget("a", 2, 2), full))
        val stack = HomeItem.WidgetStack("s", listOf(widget("a", 2, 2), widget("b", 2, 2)), spanX = 2, spanY = 2)
        assertEquals(SpanLimits(2..3, 2..2), stackLimits(stack, listOf(SpanLimits(1..3, 2..2), SpanLimits(2..4, 1..5))))
        assertEquals("they agree on nothing", SpanLimits(2..2, 2..2), stackLimits(stack, listOf(SpanLimits(3..4, 1..1), SpanLimits(1..2, 3..5))))
        val smaller = LayoutEngine.reflow(LauncherLayout(listOf(HomePage("p", listOf(stack.copy(spanX = 6, widgets = stack.widgets))))), GridConfig(4, 5)).pages[0].items.single() as HomeItem.WidgetStack
        assertTrue(smaller.widgets.all { it.spanX == 4 })
    }
}
