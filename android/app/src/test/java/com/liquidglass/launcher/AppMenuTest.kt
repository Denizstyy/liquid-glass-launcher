package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.Overlay
import com.liquidglass.launcher.ui.screens.home.appPlace
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Holds icons on the real home screen: letting go opens the menu, moving starts arranging. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppMenuTest {

    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()

    /** Lets [ms] pass on both clocks: gesture timeouts run on the real one, frames on Robolectric's. */
    private fun pump(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper())
        val realStart = System.nanoTime()
        val start = SystemClock.uptimeMillis()
        while (true) {
            val passed = (System.nanoTime() - realStart) / 1_000_000
            val target = start + minOf(passed, ms)
            var atOnce = 0
            while (true) {
                val next = looper.nextScheduledTaskTime.toMillis()
                if (next == 0L || next > target) break
                val clock = SystemClock.uptimeMillis()
                looper.runOneTask()
                atOnce = if (SystemClock.uptimeMillis() == clock) atOnce + 1 else 0
                if (atOnce > 100) break
            }
            val now = SystemClock.uptimeMillis()
            if (now < target) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(target - now))
            if (passed >= ms) return
            Thread.sleep(4)
        }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!condition()) {
            assertTrue("$what never arrived", System.currentTimeMillis() < deadline)
            pump(40)
        }
    }

    private inner class Home(val activity: MainActivity, val vm: HomeViewModel) {
        private var downAt = 0L
        val state get() = vm.uiState.value

        fun send(action: Int, x: Float, y: Float) {
            if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
            val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0)
            activity.window.decorView.dispatchTouchEvent(event)
            event.recycle()
        }

        fun layOut() = activity.window.decorView.apply {
            measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
            layout(0, 0, 1233, 2673)
        }

        fun picture(name: String) {
            layOut()
            val bitmap = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
            activity.window.decorView.draw(Canvas(bitmap))
            val out = File("build/screenshots").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        fun add(pkg: String): HomeItem {
            val key = state.allApps.first { it.packageName == pkg }.key
            vm.addToHome(key)
            pump(400)
            return onPage(key)
        }

        fun onPage(key: String) = checkNotNull(state.layout.pages.first().items.firstOrNull { it is HomeItem.App && it.appKey == key }) { "$key is not on the first page of ${state.layout}" }
        fun x(item: HomeItem) = 42f + 287f * (item.x + 0.5f)
        fun y(item: HomeItem) = 36f + 360f * (item.y + 0.5f)

        fun hold(item: HomeItem) {
            send(MotionEvent.ACTION_DOWN, x(item), y(item))
            pump(900)
        }
    }

    private fun run(body: Home.() -> Unit) {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val packages = shadowOf(app.packageManager)
        for (pkg in listOf(BROWSER, "com.example.notes")) {
            val component = ComponentName(pkg, "$pkg.Main")
            packages.addActivityIfNotPresent(component)
            packages.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        runBlocking { app.container.appRepository.refreshAll() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            val vm = ViewModelProvider(activity, HomeViewModel.factory(app.container))[HomeViewModel::class.java]
            waitFor("the home screen") { vm.uiState.value.isReady }
            vm.updateSettings { it.copy(motionLevel = MotionLevel.REDUCED) }
            // The store outlives a test and brings its icons along.
            vm.resetLayout()
            pump(600)
            Home(activity, vm).apply {
                layOut()
                pump(200)
                body()
            }
            vm.onHomePressed(alreadyOnHome = true)
            pump(300)
        }
    }

    private fun shortcut(id: String, label: String, rank: Int): ShortcutInfo {
        val component = ComponentName(BROWSER, "$BROWSER.Main")
        return ShortcutInfo.Builder(app.createPackageContext(BROWSER, 0), id)
            .setShortLabel(label).setRank(rank).setActivity(component).setIntent(Intent(Intent.ACTION_VIEW)).build()
    }

    @Test fun holdingAnIconOpensItsMenuWithTheShortcuts() = run {
        val launcherApps = shadowOf(app.getSystemService(LauncherApps::class.java))
        launcherApps.setHasShortcutHostPermission(true)
        launcherApps.addDynamicShortcut(shortcut("private", "Yeni gizli sekme", 1))
        launcherApps.addDynamicShortcut(shortcut("tab", "Yeni sekme", 0))
        val icon = add(BROWSER)
        val before = state.layout

        hold(icon)
        assertEquals("nothing opens under the finger", Overlay.None, state.overlay)
        assertFalse(state.isJiggleMode)
        send(MotionEvent.ACTION_MOVE, x(icon) + 6f, y(icon) + 6f)
        send(MotionEvent.ACTION_UP, x(icon) + 6f, y(icon) + 6f)
        pump(200)
        val menu = state.overlay as Overlay.AppActions
        assertEquals(icon.id, menu.itemId)
        assertFalse(state.isJiggleMode)
        assertEquals(before, state.layout)
        waitFor("the shortcuts") { state.appShortcuts.isNotEmpty() }
        assertEquals(listOf("Yeni sekme", "Yeni gizli sekme"), state.appShortcuts.map { it.label })
        pump(300)
        picture("android-app-menu")

        vm.openShortcut(state.appShortcuts.first())
        assertEquals(Overlay.None, state.overlay)
        pump(100)
    }

    @Test fun movingAHeldIconArrangesItInstead() = run {
        val icon = add(BROWSER)
        hold(icon)
        send(MotionEvent.ACTION_MOVE, x(icon), y(icon) + 120f)
        assertTrue(state.isJiggleMode)
        send(MotionEvent.ACTION_MOVE, x(icon), y(icon) + 360f)
        send(MotionEvent.ACTION_UP, x(icon), y(icon) + 360f)
        pump(100)
        assertEquals(Overlay.None, state.overlay)
        val key = (icon as HomeItem.App).appKey
        assertEquals(icon.y + 1, onPage(key).y)
        vm.exitJiggle()
        pump(100)
    }

    @Test fun aTouchTheSystemTakesAwayOpensNothing() = run {
        val icon = add(BROWSER)
        val before = state.layout
        hold(icon)
        send(MotionEvent.ACTION_CANCEL, x(icon), y(icon))
        pump(200)
        assertEquals(Overlay.None, state.overlay)
        assertFalse(state.isJiggleMode)
        assertEquals(before, state.layout)
    }

    @Test fun theMenuMovesAnAppBetweenPageDockAndFolder() = run {
        val icon = add(BROWSER) as HomeItem.App
        vm.addToDock(Overlay.AppActions(icon.appKey, itemId = icon.id))
        assertEquals(icon.id, state.layout.dock.last().id)
        assertTrue(state.layout.pages.none { page -> page.items.any { it.id == icon.id } })

        val inDock = Overlay.AppActions(icon.appKey, itemId = icon.id)
        assertTrue(appPlace(state.layout, inDock, state.grid).inDock)
        vm.moveOffDock(inDock)
        assertTrue(state.layout.dock.none { it.id == icon.id })
        assertNotNull(onPage(icon.appKey))

        // Straight from the App Library.
        val notes = state.allApps.first { it.packageName == "com.example.notes" }
        vm.addToDock(Overlay.AppActions(notes.key))
        assertTrue(state.layout.dock.any { it is HomeItem.App && it.appKey == notes.key })
        assertEquals(1, state.layout.dock.count { it is HomeItem.App && it.appKey == notes.key })
        pump(300)
    }

    @Test fun backClosesTheMenuBeforeTheFolderUnderIt() = run {
        val icon = add(BROWSER) as HomeItem.App
        val other = add("com.example.notes") as HomeItem.App
        vm.onDrop(
            DragPayload(other, DragSource.Page(0)),
            DropTarget.Cell(0, icon.x, icon.y, mergeWithId = icon.id),
        )
        val folder = state.layout.pages.first().items.first { it is HomeItem.Folder }
        vm.openFolder(folder.id)
        pump(200)
        vm.onHeldInPlace(
            DragPayload(
                HomeItem.App("x", icon.appKey), DragSource.Folder(folder.id),
            ),
        )
        assertTrue(state.overlay is Overlay.AppActions)
        vm.onBack()
        assertEquals(Overlay.None, state.overlay)
        assertEquals(folder.id, state.openFolderId)

        // Two apps were in it, so taking one out dissolves the folder.
        vm.takeOutOfFolder(Overlay.AppActions(icon.appKey, folderId = folder.id))
        assertEquals(setOf(icon.appKey, other.appKey), state.layout.pages.first().items.filterIsInstance<HomeItem.App>().map { it.appKey }.toSet() - dockKeys())
        assertEquals(null, state.openFolderId)
        pump(300)
    }

    private fun Home.dockKeys(): Set<String> = state.layout.dock.filterIsInstance<HomeItem.App>().mapTo(HashSet()) { it.appKey }

    private companion object {
        const val BROWSER = "com.example.browser"
    }
}
