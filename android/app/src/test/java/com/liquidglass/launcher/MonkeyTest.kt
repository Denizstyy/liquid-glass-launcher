package com.liquidglass.launcher

import com.liquidglass.launcher.data.notifications.LockVisibility
import com.liquidglass.launcher.data.notifications.RawNotification
import com.liquidglass.launcher.data.notifications.NotificationButton
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.model.PageTransition
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.AccentColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.random.Random

/** A child with the phone: touches anywhere, in any order. Nothing may crash, and no app may be on the home screen twice. */
@RunWith(RobolectricTestRunner::class)
class MonkeyTest : LauncherFlows() {

    private fun step() {
        repeat(4) {
            rule.mainClock.advanceTimeBy(120)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    private fun run(seed: Int, steps: Int, prepare: () -> Unit = {}) = launcher {
        val random = Random(seed)
        listOf("Oyun 1", "Oyun 2", "Oyun 3", "Notlar").forEach { vm.addToHome(appOf(it).key) }
        prepare()
        settle()
        val log = ArrayDeque<String>()
        try {
            repeat(steps) {
                fun point() = Offset(random.nextFloat() * 392.dpPx, random.nextFloat() * 860.dpPx)
                val from = point()
                val kind = random.nextInt(10)
                log.addLast("$kind at ${from.x.toInt()},${from.y.toInt()} with ${vm.uiState.value.overlay}, editing ${vm.uiState.value.isJiggleMode}")
                if (log.size > 8) log.removeFirst()
                when (kind) {
                    in 0..3 -> rule.onRoot().performTouchInput { down(from); up() }
                    4, 5 -> { // a hold, and perhaps a drag from there
                        rule.onRoot().performTouchInput { down(from) }
                        repeat(3) { step() }
                        if (random.nextBoolean()) {
                            val by = (point() - from) / 5f
                            repeat(5) { rule.onRoot().performTouchInput { moveBy(by) }; rule.mainClock.advanceTimeBy(50) }
                        }
                        rule.onRoot().performTouchInput { up() }
                    }
                    6, 7 -> {
                        val by = (point() - from) / 6f
                        rule.onRoot().performTouchInput { down(from); repeat(6) { advanceEventTime(16); moveBy(by) }; up() }
                    }
                    8 -> scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                    else -> when (random.nextInt(4)) {
                        0 -> vm.enterJiggle()
                        1 -> vm.openSettings()
                        2 -> vm.openSearch()
                        else -> vm.showAppActions(vm.uiState.value.allApps.random(random))
                    }
                }
                step()
                val layout = vm.uiState.value.layout
                val keys = (layout.pages.flatMap { it.items } + layout.dock).flatMap { item -> LayoutEngine.keysOnHome(layout.copy(pages = listOf(layout.pages[0].copy(items = listOf(item))), dock = emptyList())) }
                assertEquals(keys.distinct(), keys)
            }
        } catch (e: Throwable) {
            throw AssertionError("seed $seed after\n${log.joinToString("\n")}", e)
        }
    }

    @Test fun first() = run(1, 120)
    @Test fun second() = run(2, 120)
    @Test fun third() = run(3, 120)

    /** With a widget stack, a big folder, notifications and pages that turn. */
    private fun everything(turn: PageTransition): () -> Unit = {
        vm.updateSettings { it.copy(motionLevel = MotionLevel.STANDARD, pageTransition = turn, accentColor = AccentColor.WALLPAPER) }
        vm.addBuiltInWidget(BuiltInWidgetType.PHONE_STATE, 4, 2)
        val layout = vm.uiState.value.layout
        val (below, above) = LayoutEngine.widgets(layout).let { it.first() to it.last() }
        vm.onDrop(DragPayload(above, DragSource.Page(LayoutEngine.pageIndexOf(layout, above.id))), DropTarget.Cell(0, below.x, below.y, mergeWithId = below.id))
        assertEquals(1, vm.uiState.value.layout.pages[0].items.filterIsInstance<HomeItem.WidgetStack>().size)
        vm.onAppTap(appOf("Oyun 1"), null)
        vm.refreshSuggestions()
        vm.addBuiltInWidget(BuiltInWidgetType.SUGGESTIONS, 2, 2)
        vm.enterJiggle()
        vm.uiState.value.layout.pages[0].items.filterIsInstance<HomeItem.App>().take(3).forEach { vm.onItemTap(it, null) }
        vm.folderFromSelected()
        vm.exitJiggle()
        vm.resizeFolder(vm.uiState.value.layout.pages[0].items.filterIsInstance<HomeItem.Folder>().single().id, true)
        val button = NotificationButton(0, "Yanıtla", takesText = true, needsUnlock = false)
        app.container.notificationHub.publish(
            installed.keys.map { RawNotification(it, it, it, "Başlık", "Metin", 1, null, false, false, false, true, LockVisibility.PUBLIC, null, null, listOf(button)) }, emptyMap(),
        )
    }

    @Test fun withEverythingAndCubes() = run(4, 120, everything(PageTransition.CUBE))
    @Test fun withEverythingAndDepth() = run(5, 120, everything(PageTransition.DEPTH))

    /** The widgets that are written in, controls, focus mode and a backdrop of its own. */
    private val written: () -> Unit = {
        vm.updateSettings { it.copy(focusMode = com.liquidglass.launcher.model.FocusMode.ON, focusApps = listOf(appOf("Oyun 2").key), swipeUpLibrary = true, doubleTap = com.liquidglass.launcher.model.DoubleTapAction.TINI, assistantEnabled = true) }
        listOf(BuiltInWidgetType.TODO, BuiltInWidgetType.TIMETABLE, BuiltInWidgetType.TODAY, BuiltInWidgetType.CONTROLS, BuiltInWidgetType.TIMERS, BuiltInWidgetType.NOTE, BuiltInWidgetType.COUNTDOWN, BuiltInWidgetType.MEDIA)
            .forEach { vm.addBuiltInWidget(it, 4, 2) }
        fun write(type: BuiltInWidgetType, text: String) =
            vm.setWidgetText(LayoutEngine.widgets(vm.uiState.value.layout).first { it is HomeItem.BuiltInWidget && it.type == type }.id, text)
        write(BuiltInWidgetType.TODO, "Fizik ödevi 29 aralık\n✓ Çöpü at\nSüt al")
        write(BuiltInWidgetType.TIMETABLE, "#1\n08.30 Matematik\n09.20-10.00 Fizik\n#4\n09.20 Fizik")
        write(BuiltInWidgetType.NOTE, "not")
    }

    @Test fun withWhatIsWritten() = run(6, 120, written)
    @Test fun withWhatIsWrittenAgain() = run(7, 120, written)

    /** The widgets that open something of their own. */
    @Test fun withPeopleHabitsAndPictures() = run(8, 120) {
        vm.updateSettings { it.copy(dailyWallpaper = true) }
        listOf(BuiltInWidgetType.PEOPLE, BuiltInWidgetType.HABITS, BuiltInWidgetType.STUDY, BuiltInWidgetType.PHOTO).forEach { vm.addBuiltInWidget(it, 4, 2) }
        fun write(type: BuiltInWidgetType, text: String) =
            vm.setWidgetText(LayoutEngine.widgets(vm.uiState.value.layout).first { it is HomeItem.BuiltInWidget && it.type == type }.id, text)
        write(BuiltInWidgetType.PEOPLE, "Anne\t1\nAli Kaya\t2")
        write(BuiltInWidgetType.HABITS, "Su iç\nKitap oku\t1")
    }

    /** Marks, cards and the time on the screen, with an app that is over its limit. */
    @Test fun withMarksCardsAndScreenTime() = run(9, 120) {
        shadowOf(app.getSystemService(android.app.AppOpsManager::class.java))
            .setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), app.packageName, android.app.AppOpsManager.MODE_ALLOWED)
        vm.updateSettings { it.copy(appLimits = mapOf(appOf("Oyun 1").key to 1)) }
        listOf(BuiltInWidgetType.MARKS, BuiltInWidgetType.CARDS, BuiltInWidgetType.SCREEN_TIME).forEach { vm.addBuiltInWidget(it, 4, 2) }
        fun write(type: BuiltInWidgetType, text: String) =
            vm.setWidgetText(LayoutEngine.widgets(vm.uiState.value.layout).first { it is HomeItem.BuiltInWidget && it.type == type }.id, text)
        write(BuiltInWidgetType.MARKS, "Matematik 85 90\nFizik 45x40 ?x60")
        write(BuiltInWidgetType.CARDS, "apple = elma\nbook = kitap")
    }
}
