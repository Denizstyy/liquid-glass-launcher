package com.liquidglass.launcher

import com.liquidglass.backup.Backup
import com.liquidglass.backup.BackupException
import com.liquidglass.backup.BackupFormat
import com.liquidglass.backup.BackupPlatform
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockFont
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What goes into a phone's backup, and what comes out of good, foreign and damaged ones. */
class PhoneBackupTest {

    private fun app(pkg: String, activity: String = "Main") =
        AppInfo("$pkg/$pkg.$activity", pkg, "$pkg.$activity", pkg.uppercase(), AppCategory.entries.first(), false, 0, 0)

    private fun appsOf(vararg apps: AppInfo) = apps.associateBy { it.key }
    private fun key(pkg: String) = app(pkg).key

    private val apps = appsOf(app("a"), app("b"), app("c"), app("d"), app("e"), app("hidden"))
    private val settings = LauncherSettings(
        gridPreset = GridPreset.GRID_5X6, iconPackPackage = "pack", lockClockFont = LockClockFont.SERIF, lockTint = "#102030",
        lockMessage = "Merhaba", lockScreenEnabled = true, iconShape = IconShape.TEARDROP, doubleTapLock = true, codeMode = true, wallpaperPermissionAsked = true,
    )
    private val layout = LauncherLayout(
        pages = listOf(
            HomePage(
                "p1",
                listOf(
                    HomeItem.BuiltInWidget("w", BuiltInWidgetType.CLOCK_DATE, 0, 0, 4, 2),
                    HomeItem.App("i1", key("a"), 4, 3),
                    HomeItem.Folder("f", FolderItem("f", "İşler", listOf(key("b"), key("c"))), 1, 4),
                ),
            ),
            HomePage("p2", listOf(HomeItem.AndroidWidget("aw", 7, "x/x.W", 0, 0, 2, 2), HomeItem.App("i2", key("d"), 3, 5))),
        ),
        dock = listOf(HomeItem.App("i3", key("e"))),
        knownAppKeys = apps.keys,
    )

    private fun text() = BackupFormat.write(PhoneBackup.create(settings, layout, apps, "1.10.0"))
    private fun read(text: String = text()): Backup = BackupFormat.read(text, BackupPlatform.ANDROID)
    private fun plan(backup: Backup = read(), installed: Map<String, AppInfo> = apps, packs: Set<String> = setOf("pack"), current: LauncherSettings = LauncherSettings()) =
        PhoneBackup.plan(backup, current, installed, packs)

    /** The layout without the ids, which are made anew. */
    private fun shape(l: LauncherLayout): List<String> = (l.pages.map { it.items } + listOf(l.dock)).map { items ->
        items.map { i ->
            val what = when (i) {
                is HomeItem.App -> i.appKey
                is HomeItem.Shortcut -> i.label
                is HomeItem.Folder -> i.folder.name + i.folder.appKeys
                is HomeItem.BuiltInWidget -> i.type.name
                is HomeItem.AndroidWidget -> i.provider + i.appWidgetId
                is HomeItem.WidgetStack -> i.widgets.size
            }
            "$what@${i.x},${i.y},${i.spanX}x${i.spanY}"
        }.sorted().toString()
    }

    @Test fun everySettingIsEitherSavedOrLeftOutOnPurpose() {
        val descriptor = LauncherSettings.serializer().descriptor
        assertEquals((0 until descriptor.elementsCount).map(descriptor::getElementName).toSet(), PhoneBackup.KEYS + PhoneBackup.LEFT_OUT)
    }

    @Test fun bringsHomeScreenAndSettingsBack() {
        val plan = plan()
        assertEquals(settings.copy(codeMode = false, wallpaperPermissionAsked = false), plan.settings)
        assertEquals(shape(layout), shape(plan.layout!!))
        assertEquals(apps.keys, plan.layout!!.knownAppKeys)
        assertEquals(LauncherLayout.CURRENT_VERSION, plan.layout!!.version)
        assertTrue(plan.text, "atlanacak" !in plan.text)
    }

    @Test fun doesNotListAppsThatAreNotOnTheHomeScreen() = assertTrue("hidden" !in text())

    @Test fun skipsMissingAppsAndNamesThem() {
        val plan = plan(installed = apps - key("a") - key("c") - key("e"))
        assertTrue(plan.text, "A, C, E" in plan.text)
        val home = plan.layout!!
        assertEquals(setOf(key("b"), key("d")), LayoutEngine.keysOnHome(home))
        // One app left in the folder: it stands alone where the folder was.
        assertEquals(1 to 4, home.pages[0].items.filterIsInstance<HomeItem.App>().single().let { it.x to it.y })
        assertTrue(home.dock.isEmpty())
    }

    @Test fun findsAnAppWhoseStartActivityChanged() {
        val moved = app("a", "NewMain")
        val plan = plan(installed = apps - key("a") + (moved.key to moved))
        assertTrue(moved.key in LayoutEngine.keysOnHome(plan.layout!!))
        assertTrue("atlanacak" !in plan.text)
    }

    @Test fun keepsTheHomeScreenWhenNoSavedAppIsInstalled() {
        val plan = plan(installed = appsOf(app("other")))
        assertNull(plan.layout)
        assertTrue(plan.text, "ana ekranın kalacak" in plan.text)
        assertEquals("Merhaba", plan.settings.lockMessage)
    }

    @Test fun keepsTheIconsWhenThePackIsNotInstalled() {
        val plan = plan(packs = emptySet(), current = LauncherSettings(iconPackPackage = "mine"))
        assertEquals("mine", plan.settings.iconPackPackage)
        assertTrue(plan.text, "İkon paketi" in plan.text)
    }

    @Test fun strangeItemsDoNotCostTheRestNorBreakTheScreen() {
        val a = """{"type":"app","id":"same","appKey":"${key("a")}","x":-3,"y":99}"""
        val b = """{"type":"app","id":"same","appKey":"${key("b")}","x":-3,"y":99}"""
        val huge = """{"type":"builtin_widget","id":"same","widgetType":"MEDIA","spanX":9000,"spanY":-4}"""
        val alien = """{"type":"hologram","id":"h"}"""
        val dock = (listOf("c", "d", "e").map { """{"type":"app","id":"same","appKey":"${key(it)}"}""" } + a + huge).joinToString()
        val json = """{"format":"liquid-glass-backup","version":1,"platform":"android","settings":{"gridPreset":"GRID_9X9","iconScale":50},
            "layout":{"pages":[{"items":[$a,$a,$b,$huge,$alien,5,null]},7],"dock":[$dock]}}"""
        val plan = plan(read(json), current = LauncherSettings(gridPreset = GridPreset.GRID_4X5))
        assertEquals(GridPreset.GRID_4X5, plan.settings.gridPreset)
        assertEquals(LauncherSettings.MAX_ICON_SCALE, plan.settings.iconScale)
        val home = plan.layout!!
        val items = home.pages.flatMap { it.items } + home.dock
        assertEquals("ids are unique", items.size, items.map { it.id }.toSet().size)
        assertEquals(listOf("a", "b", "c", "d", "e").map(::key), items.filterIsInstance<HomeItem.App>().map { it.appKey }.sorted())
        for (page in home.pages) {
            val cells = page.items.flatMap { i -> (0 until i.spanX).flatMap { dx -> (0 until i.spanY).map { dy -> i.x + dx to i.y + dy } } }
            assertEquals("nothing overlaps", cells.size, cells.toSet().size)
            assertTrue(cells.all { (x, y) -> x in 0..3 && y in 0..4 })
        }
    }

    @Test fun refusesBackupsWithoutAUsableLayout() {
        val none = """{"format":"liquid-glass-backup","version":1,"platform":"android","settings":{}}"""
        assertThrows(BackupException::class.java) { plan(read(none)) }
        assertThrows(BackupException::class.java) { plan(read(none.dropLast(1) + ""","layout":{"pages":{}}}""")) }
        assertThrows(BackupException::class.java) { read(none.replace("android", "linux")) }
    }

    @Test fun widgetsGetTheIdsOfThisPhone() {
        val home = plan().layout!!
        val (bound, none) = PhoneBackup.withWidgets(home) { 42 }
        assertEquals(0, none)
        assertEquals(setOf(42), LayoutEngine.widgetIds(bound))
        val (without, dropped) = PhoneBackup.withWidgets(home) { null }
        assertEquals(1, dropped)
        assertTrue(LayoutEngine.widgetIds(without).isEmpty())
        assertNotNull(without.pages[1].items.single())
    }

    /** A file cut short, or with some of its characters changed, is refused or read; it never ends the launcher. */
    @Test fun randomDamageIsSurvived() {
        val whole = text()
        val values = listOf("null", "-1", "99999999999", "\"\"", "[]", "{}", "true", "1.5", "\"x\"", "")
        repeat(4_000) { seed ->
            val random = kotlin.random.Random(seed)
            var damaged = whole
            repeat(random.nextInt(1, 4)) {
                val at = random.nextInt(damaged.length)
                damaged = when (random.nextInt(4)) {
                    0 -> damaged.removeRange(at, (at + random.nextInt(1, 12)).coerceAtMost(damaged.length))
                    1 -> damaged.replaceRange(at, at + 1, "{}[],:\"0-9ax".random(random).toString())
                    else -> {
                        // One value for another: still JSON, and wrong.
                        val value = Regex(":\\s*(\"[^\"]*\"|[-0-9.]+|true|false|null)").findAll(damaged).toList().randomOrNull(random)?.groups?.get(1)
                        if (value == null) damaged else damaged.replaceRange(value.range, values.random(random))
                    }
                }
            }
            try {
                val made = plan(read(damaged))
                made.layout?.pages?.flatMap { it.items }?.forEach { assertTrue("seed $seed: $it", it.x >= 0 && it.y >= 0 && it.x + it.spanX <= 6 && it.y + it.spanY <= 7) }
            } catch (e: BackupException) {
                assertTrue(e.message.orEmpty().isNotBlank())
            } catch (e: RuntimeException) {
                throw AssertionError("seed $seed: $e", e)
            }
        }
    }
}
