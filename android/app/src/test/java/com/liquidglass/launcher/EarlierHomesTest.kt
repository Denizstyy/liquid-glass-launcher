package com.liquidglass.launcher

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.data.apps.turkishOrder
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.backup.Backup
import com.liquidglass.backup.BackupPlatform
import com.liquidglass.launcher.data.backup.LocalBackups
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.time.Instant

/** The home screens the launcher keeps by itself, and the order of the pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class EarlierHomesTest : LauncherFlows() {

    @get:Rule val folder = TemporaryFolder()

    private val start = Instant.parse("2026-12-01T08:00:00Z")

    private fun home(apps: Int) = LauncherLayout(
        pages = listOf(HomePage("p", (0 until apps).map { HomeItem.App("i$it", x = it % 4, y = it / 4, appKey = "app$it") }), HomePage("empty")),
    )

    private fun backup(apps: Int, at: Instant): Backup = PhoneBackup.create(LauncherSettings(), home(apps), emptyMap(), "1", at)

    @Test
    fun keepsOneADayAndAlwaysBeforeAReset() {
        val kept = LocalBackups(File(folder.root, "a"))
        assertTrue(kept.list().isEmpty())
        kept.save(backup(1, start), always = false)
        kept.save(backup(2, start + Duration.ofHours(3)), always = false)
        assertEquals("a second one on the same day", listOf(1), kept.list().map { it.items })
        kept.save(backup(1, start + Duration.ofHours(4)), always = true)
        assertEquals("nothing had changed", 1, kept.list().size)
        kept.save(backup(3, start + Duration.ofHours(5)), always = true)
        kept.save(backup(4, start + Duration.ofHours(30)), always = false)
        assertEquals(listOf(4, 3, 1), kept.list().map { it.items })
        assertEquals("the empty page does not count", 1, kept.list()[0].pages)
        // The clock was set back.
        kept.save(backup(5, start - Duration.ofDays(3)), always = false)
        assertEquals(listOf(4, 3, 1, 5), kept.list().map { it.items })
    }

    @Test
    fun keepsTheNewestTenAndSkipsDamagedFiles() {
        val dir = File(folder.root, "b")
        val kept = LocalBackups(dir)
        repeat(13) { kept.save(backup(it + 1, start + Duration.ofDays(it.toLong())), always = false) }
        assertEquals((13 downTo 4).toList(), kept.list().map { it.items })
        File(dir, "${kept.list()[0].at.toEpochMilli()}.json").writeText("{ half a fi")
        File(dir, "notes.txt").writeText("not ours")
        assertEquals((12 downTo 4).toList(), kept.list().map { it.items })
        assertNull(kept.read(start + Duration.ofDays(12)))
        // Damaged ones do not stop the next.
        kept.save(Backup(BackupPlatform.ANDROID, "1", start + Duration.ofDays(20), JsonObject(emptyMap()), backup(14, start).layout), always = false)
        assertEquals(14, kept.list()[0].items)
    }

    private fun tap(node: SemanticsNodeInteraction) {
        node.performTouchInput { down(center); up() }
        settle()
    }

    @Test
    fun aResetHomeScreenComesBack() = launcher {
        vm.addToHome(appOf("Notlar").key)
        vm.addToHome(appOf("Oyun 3").key)
        settle()
        val before = LayoutEngine.keysOnHome(vm.uiState.value.layout)
        vm.resetLayout()
        waitFor("reset") { LayoutEngine.keysOnHome(vm.uiState.value.layout) != before }
        settle()
        vm.openSettings()
        settle()
        vm.openLocalBackups()
        waitFor("list") { vm.uiState.value.overlay is Overlay.LocalBackups }
        settle()
        picture("earlier-homes")
        val newest = (vm.uiState.value.overlay as Overlay.LocalBackups).list.first()
        tap(rule.onAllNodes(hasText("${newest.pages} sayfa, ${newest.items} öğe", substring = true))[0])
        waitFor("question") { vm.uiState.value.overlay is Overlay.RestoreConfirm }
        assertTrue("nothing changes before the yes", LayoutEngine.keysOnHome(vm.uiState.value.layout) != before)
        vm.restoreBackup()
        waitFor("back") { LayoutEngine.keysOnHome(vm.uiState.value.layout) == before }
    }

    @Test
    fun pagesChangePlaces() {
        // More apps than one page holds.
        installed = (1..30).associate { "com.example.game$it" to "Oyun $it" }
        launcher { changePlaces() }
    }

    private fun changePlaces() {
        installed.values.reversed().forEach { vm.addToHome(appOf(it).key) }
        settle()
        waitFor("two pages") { vm.uiState.value.layout.pages.count { it.items.isNotEmpty() } >= 2 }
        vm.enterJiggle()
        settle()
        val ids = vm.uiState.value.layout.pages.filter { it.items.isNotEmpty() }.map { it.id }
        tap(rule.onNode(hasContentDescription("Sayfaları düzenle")))
        assertEquals(Overlay.Pages, vm.uiState.value.overlay)
        picture("pages-sheet")
        tap(rule.onNode(hasContentDescription("1. sayfayı geri al")))
        assertEquals(listOf(ids[1], ids[0]), vm.uiState.value.layout.pages.map { it.id }.take(2))
        tap(rule.onNode(hasContentDescription("2. sayfayı öne al")))
        assertEquals(ids, vm.uiState.value.layout.pages.map { it.id }.take(ids.size))

        // By name, as Turkish and numbers go, with the gaps closed; then back.
        val before = vm.uiState.value.layout.pages
        fun names() = vm.uiState.value.layout.pages[1].items.filterIsInstance<HomeItem.App>().sortedWith(compareBy({ it.y }, { it.x })).map { vm.uiState.value.apps.getValue(it.appKey).label }
        val shuffled = names()
        tap(rule.onNode(hasContentDescription("2. sayfayı ada göre sırala")))
        assertEquals(shuffled.sortedWith(turkishOrder()), names())
        picture("pages-sorted")
        assertTrue("something moved", vm.uiState.value.layout.pages != before)
        tap(rule.onNode(hasText("Değişiklikleri geri al")))
        assertEquals(before, vm.uiState.value.layout.pages)
        tap(rule.onNode(hasText("Bitti") and inTheSheet))
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        assertTrue("still editing", vm.uiState.value.isJiggleMode)
    }

    @Test
    fun tidyingClosesGapsAroundWidgets() {
        val grid = GridConfig(4, 6)
        val widget = HomeItem.BuiltInWidget("w", BuiltInWidgetType.CLOCK_DATE, x = 0, y = 1)
        val icons = listOf(HomeItem.App("c", "c", 3, 0), HomeItem.App("a", "a", 1, 4), HomeItem.App("b", "b", 0, 5))
        val layout = LauncherLayout(pages = listOf(HomePage("p", listOf(widget) + icons)))
        fun places(l: LauncherLayout) = l.pages[0].items.associate { it.id to (it.x to it.y) }
        assertEquals(mapOf("w" to (0 to 1), "c" to (0 to 0), "a" to (1 to 0), "b" to (2 to 0)), places(LayoutEngine.tidyPage(layout, 0, grid)))
        assertEquals(mapOf("w" to (0 to 1), "a" to (0 to 0), "b" to (1 to 0), "c" to (2 to 0)), places(LayoutEngine.tidyPage(layout, 0, grid, compareBy { it.id })))
        // Five fit above the widget's end only if they go around it.
        val many = layout.copy(pages = listOf(HomePage("p", listOf(widget) + (0..4).map { HomeItem.App("$it", "$it", it % 4, 4 + it / 4) })))
        assertEquals(0 to 3, places(LayoutEngine.tidyPage(many, 0, grid)).getValue("4"))
        assertEquals(layout, LayoutEngine.tidyPage(layout, 7, grid))
    }

    /** The sheet's button, not the edit bar's at the top. */
    private val inTheSheet = SemanticsMatcher("in the sheet") { it.positionInRoot.y > 200.dpPx }
}
