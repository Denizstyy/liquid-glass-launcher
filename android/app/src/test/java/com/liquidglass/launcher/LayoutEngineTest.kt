package com.liquidglass.launcher

import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropEffect
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutEngineTest {

    private val grid = GridConfig(4, 6)
    private val names: (String) -> String = { "Klasör" }

    private fun app(id: String, key: String, x: Int, y: Int) = HomeItem.App(id, key, x, y)

    private fun layoutOf(vararg items: HomeItem) =
        LauncherLayout(pages = listOf(HomePage("p0", items.toList())), knownAppKeys = items.flatMap { it.keysOf() }.toSet())

    private fun HomeItem.keysOf(): List<String> = when (this) {
        is HomeItem.App -> listOf(appKey)
        is HomeItem.Folder -> folder.appKeys
        else -> emptyList()
    }

    @Test
    fun findFreeCell_skipsOccupiedCellsAndRespectsSpans() {
        val widget = HomeItem.BuiltInWidget("w", BuiltInWidgetType.CLOCK_DATE, 0, 0, spanX = 4, spanY = 2)
        val cell = LayoutEngine.findFreeCell(listOf(widget), grid, 1, 1)
        assertEquals(0 to 2, cell)
        val full = (0 until 6).flatMap { y -> (0 until 4).map { x -> app("a$x$y", "k$x$y", x, y) } }
        assertNull(LayoutEngine.findFreeCell(full, grid, 1, 1))
        assertNull(LayoutEngine.findFreeCell(emptyList(), grid, 5, 1))
    }

    @Test
    fun drop_onEmptyCell_movesItem() {
        val a = app("a", "pkg/A", 0, 0)
        val layout = layoutOf(a)
        val outcome = LayoutEngine.applyDrop(layout, DragPayload(a, DragSource.Page(0)), DropTarget.Cell(0, 2, 3), grid, names)
        assertTrue(outcome.accepted)
        val moved = outcome.layout.pages[0].items.single()
        assertEquals(2, moved.x)
        assertEquals(3, moved.y)
    }

    @Test
    fun drop_onOccupiedCell_swapsSingleCellItemsOnSamePage() {
        val a = app("a", "pkg/A", 0, 0)
        val b = app("b", "pkg/B", 1, 0)
        val outcome = LayoutEngine.applyDrop(layoutOf(a, b), DragPayload(a, DragSource.Page(0)), DropTarget.Cell(0, 1, 0), grid, names)
        assertTrue(outcome.accepted)
        val byId = outcome.layout.pages[0].items.associateBy { it.id }
        assertEquals(1 to 0, byId.getValue("a").let { it.x to it.y })
        assertEquals(0 to 0, byId.getValue("b").let { it.x to it.y })
    }

    @Test
    fun drop_withMerge_createsFolderContainingBothApps() {
        val a = app("a", "pkg/A", 0, 0)
        val b = app("b", "pkg/B", 1, 0)
        val outcome = LayoutEngine.applyDrop(
            layoutOf(a, b),
            DragPayload(a, DragSource.Page(0)),
            DropTarget.Cell(0, 1, 0, mergeWithId = "b"),
            grid,
            names,
        )
        assertTrue(outcome.accepted)
        val items = outcome.layout.pages[0].items
        assertEquals(1, items.size)
        val folder = items.single() as HomeItem.Folder
        assertEquals(listOf("pkg/B", "pkg/A"), folder.folder.appKeys)
        assertEquals(1 to 0, folder.x to folder.y)
    }

    @Test
    fun drop_onUninstall_keepsLayoutAndEmitsEffect() {
        val a = app("a", "pkg/A", 0, 0)
        val layout = layoutOf(a)
        val outcome = LayoutEngine.applyDrop(layout, DragPayload(a, DragSource.Page(0)), DropTarget.Uninstall, grid, names)
        assertEquals(layout, outcome.layout)
        assertEquals(DropEffect.Uninstall("pkg/A"), outcome.effect)
    }

    @Test
    fun drop_removeAndroidWidget_leavesItsIdToBeDeleted() {
        val w = HomeItem.AndroidWidget("w", 42, "pkg/.Provider", 0, 0, 2, 2)
        val outcome = LayoutEngine.applyDrop(layoutOf(w), DragPayload(w, DragSource.Page(0)), DropTarget.RemoveFromHome, grid, names)
        assertTrue(outcome.accepted)
        assertTrue(outcome.layout.pages[0].items.isEmpty())
        assertEquals(setOf(42), LayoutEngine.widgetIds(layoutOf(w)) - LayoutEngine.widgetIds(outcome.layout))
    }

    @Test
    fun dropNone_isRejectedAndLayoutUnchanged() {
        val a = app("a", "pkg/A", 0, 0)
        val layout = layoutOf(a)
        val outcome = LayoutEngine.applyDrop(layout, DragPayload(a, DragSource.Page(0)), DropTarget.None, grid, names)
        assertFalse(outcome.accepted)
        assertEquals(layout, outcome.layout)
    }

    @Test
    fun sync_removesUninstalledAndLeavesNewAppsInLibrary() {
        val a = app("a", "pkg/A", 0, 0)
        val folder = HomeItem.Folder("f", FolderItem("f", "Klasör", listOf("pkg/B", "pkg/C", "pkg/D")), 1, 0)
        val layout = layoutOf(a, folder)
        val synced = LayoutEngine.sync(layout, listOf("pkg/B", "pkg/C", "pkg/E"), grid)
        val keys = LayoutEngine.keysOnHome(synced)
        assertFalse("pkg/A" in keys)
        assertFalse("pkg/D" in keys)
        assertTrue("pkg/B" in keys && "pkg/C" in keys)
        assertFalse("new apps are not placed on the home screen", "pkg/E" in keys)
        assertEquals(setOf("pkg/B", "pkg/C", "pkg/E"), synced.knownAppKeys)
    }

    @Test
    fun sync_followsAnAppWhoseEntryWasRenamed() {
        val folder = HomeItem.Folder("f", FolderItem("f", "Klasör", listOf("mail/.Main", "maps/.Main")), 1, 0)
        val layout = layoutOf(app("a", "bank/.Main", 2, 3), folder).copy(dock = listOf(app("d", "chat/.Main", 0, 0)))
            .let { it.copy(knownAppKeys = it.knownAppKeys + "chat/.Main") }
        val now = listOf("bank/.NewMain", "mail/.Green", "maps/.Main", "chat/.Main2", "chat/.Settings")
        // The chat app has two new entries: which of them it was can't be told.
        val synced = LayoutEngine.sync(layout, now, grid)
        assertEquals(app("a", "bank/.NewMain", 2, 3), synced.pages[0].items[0])
        assertEquals(listOf("mail/.Green", "maps/.Main"), (synced.pages[0].items[1] as HomeItem.Folder).folder.appKeys)
        assertTrue(synced.dock.isEmpty())
        // One that has its own place already does not get a second.
        val both = layoutOf(app("a", "bank/.Main", 0, 0), app("b", "bank/.NewMain", 1, 0))
        assertEquals(listOf("b"), LayoutEngine.sync(both, listOf("bank/.NewMain"), grid).pages[0].items.map { it.id })
    }

    @Test
    fun sync_doesNotReAddAppsTheUserRemovedFromHome() {
        val layout = LauncherLayout(pages = listOf(HomePage("p0")), knownAppKeys = setOf("pkg/A"))
        val synced = LayoutEngine.sync(layout, listOf("pkg/A"), grid)
        assertTrue(LayoutEngine.keysOnHome(synced).isEmpty())
    }

    @Test
    fun layout_roundTripsThroughJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true }
        val layout = layoutOf(
            app("a", "pkg/A", 0, 0),
            HomeItem.Folder("f", FolderItem("f", "Oyunlar", listOf("pkg/B", "pkg/C")), 1, 0),
            HomeItem.BuiltInWidget("w", BuiltInWidgetType.BATTERY_SEARCH, 0, 1, 4, 2),
            HomeItem.AndroidWidget("aw", 7, "pkg/.P", 0, 3, 2, 2),
        )
        val decoded = json.decodeFromString(LauncherLayout.serializer(), json.encodeToString(LauncherLayout.serializer(), layout))
        assertEquals(layout, decoded)
        assertNotNull(LayoutEngine.findFolder(decoded, "f"))
    }

    private fun info(pkg: String, label: String, system: Boolean) =
        AppInfo(AppInfo.keyOf(pkg, "$pkg.Main"), pkg, "$pkg.Main", label, AppCategory.values().first(), system, 0L, 0L)

    private val phoneApps = listOf(
        info("com.android.dialer", "Telefon", true),
        info("com.android.mms", "Mesajlar", true),
        info("org.mozilla.firefox", "Firefox", false),
        info("com.android.chrome", "Chrome", true),
        info("com.android.camera", "Kamera", true),
        info("com.android.settings", "Ayarlar", true),
        info("com.android.deskclock", "Saat", true),
        info("com.whatsapp", "WhatsApp", false),
        info("com.spotify.music", "Spotify", false),
    )

    @Test
    fun defaultLayout_hasOnlyFiveSystemApps() {
        // The default browser is a downloaded app: it is skipped and another system app fills in.
        val preferred = listOf("com.android.dialer", "com.android.mms", "org.mozilla.firefox", "com.android.camera", "com.android.settings")
        val layout = LayoutEngine.defaultLayout(phoneApps, preferred, grid)
        val keys = LayoutEngine.keysOnHome(layout)
        assertEquals(LayoutEngine.HOME_APP_COUNT, keys.size)
        val byKey = phoneApps.associateBy { it.key }
        assertTrue(keys.all { byKey.getValue(it).isSystemApp })
        assertEquals(listOf("Telefon", "Mesajlar", "Kamera", "Ayarlar"), layout.dock.map { byKey.getValue((it as HomeItem.App).appKey).label })
        assertEquals(1, layout.pages.size)
        assertTrue(layout.pages[0].items.any { it is HomeItem.BuiltInWidget && it.type == BuiltInWidgetType.CLOCK_DATE })
        assertEquals(phoneApps.map { it.key }.toSet(), layout.knownAppKeys)
    }

    @Test
    fun defaultLayout_withFewSystemApps_doesNotFillWithDownloadedOnes() {
        val apps = listOf(info("com.android.settings", "Ayarlar", true), info("com.whatsapp", "WhatsApp", false))
        val layout = LayoutEngine.defaultLayout(apps, emptyList(), grid)
        assertEquals(setOf(apps[0].key), LayoutEngine.keysOnHome(layout))
    }

    @Test
    fun migrate_trimsOldLayoutAndKeepsWidgets() {
        val battery = HomeItem.BuiltInWidget("w", BuiltInWidgetType.BATTERY_SEARCH, 0, 0, 4, 2)
        val android = HomeItem.AndroidWidget("aw", 7, "pkg/.P", 0, 2, 2, 2)
        val old = LauncherLayout(
            pages = listOf(
                HomePage("p0", listOf(battery, android) + phoneApps.take(4).mapIndexed { i, a -> app("a$i", a.key, i, 5) }),
                HomePage("p1", phoneApps.drop(4).mapIndexed { i, a -> app("b$i", a.key, i % 4, i / 4) }),
            ),
            version = 1,
        )
        val migrated = LayoutEngine.migrate(old, phoneApps, listOf("com.android.dialer"), grid)
        assertEquals(LauncherLayout.CURRENT_VERSION, migrated.version)
        assertEquals(LayoutEngine.HOME_APP_COUNT, LayoutEngine.keysOnHome(migrated).size)
        assertEquals(setOf(7), LayoutEngine.widgetIds(migrated))
        val widgets = migrated.pages.flatMap { it.items }.filter { it is HomeItem.BuiltInWidget }
        assertEquals(listOf(BuiltInWidgetType.BATTERY_SEARCH), widgets.map { (it as HomeItem.BuiltInWidget).type })
        // Already current: untouched.
        assertEquals(migrated, LayoutEngine.migrate(migrated, phoneApps, emptyList(), grid))
    }

    @Test
    fun addApp_placesOnceOnRequestedPage() {
        val base = LayoutEngine.defaultLayout(phoneApps, emptyList(), grid)
        val whatsapp = phoneApps.first { it.label == "WhatsApp" }.key
        val added = LayoutEngine.addApp(base, whatsapp, grid, startPage = 0)
        assertTrue(added.pages[0].items.any { it is HomeItem.App && it.appKey == whatsapp })
        assertEquals(added, LayoutEngine.addApp(added, whatsapp, grid))
    }

    @Test
    fun drop_backOntoTheFolderItCameFrom_changesNothing() {
        val folder = HomeItem.Folder("f", FolderItem("f", "Klasör", listOf("pkg/A", "pkg/B")), 1, 1)
        val layout = layoutOf(folder)
        val payload = DragPayload(app("new", "pkg/A", 0, 0), DragSource.Folder("f"))
        val outcome = LayoutEngine.applyDrop(layout, payload, DropTarget.Cell(0, 1, 1, mergeWithId = "f"), grid, names)
        assertEquals(layout, outcome.layout)
        val dock = layout.copy(pages = listOf(HomePage("p0")), dock = listOf(folder))
        assertEquals(dock, LayoutEngine.applyDrop(dock, payload, DropTarget.Dock(0, mergeWithId = "f"), grid, names).layout)
    }

    @Test
    fun sync_withNoAppsAtAll_keepsTheLayout() {
        // The launcher itself is an app: an empty list means Android could not answer.
        val layout = layoutOf(app("a", "pkg/A", 0, 0))
        assertEquals(layout, LayoutEngine.sync(layout, emptyList(), grid))
    }

    @Test
    fun startingApps_includePreinstalledAppsThatWereUpdated() {
        val dialer = info("com.google.android.dialer", "Telefon", system = false).copy(isPreinstalled = true)
        val other = info("com.example.game", "Oyun", system = false)
        assertEquals(listOf(dialer), LayoutEngine.startingApps(listOf(dialer, other), listOf("com.google.android.dialer")))
    }
}
