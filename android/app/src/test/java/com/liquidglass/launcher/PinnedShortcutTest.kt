package com.liquidglass.launcher

import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import org.robolectric.shadows.ShadowLauncherApps
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Implementation
import org.junit.Before
import android.os.UserHandle
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.liquidglass.backup.BackupFormat
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy

/** Robolectric's own does not know which shortcuts are pinned, nor their icons. */
@Implements(LauncherApps::class)
class PinningLauncherApps : ShadowLauncherApps() {
    @Implementation
    override fun getShortcuts(query: LauncherApps.ShortcutQuery, user: UserHandle): List<ShortcutInfo> {
        val flags = LauncherApps.ShortcutQuery::class.java.getDeclaredField("mQueryFlags").apply { isAccessible = true }.getInt(query)
        val pkg = LauncherApps.ShortcutQuery::class.java.getDeclaredField("mPackage").apply { isAccessible = true }.get(query)
        return known.filter { (pkg == null || it.`package` == pkg) && (flags != LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED || it.id in pinned[pkg].orEmpty()) }
    }

    @Implementation
    override fun pinShortcuts(packageName: String, ids: List<String>, user: UserHandle) {
        pinned[packageName] = ids
    }

    @Implementation
    fun getShortcutIconDrawable(shortcut: ShortcutInfo, density: Int): Drawable = ColorDrawable(0xFFE8710A.toInt())

    companion object {
        val known = ArrayList<ShortcutInfo>()
        val pinned = HashMap<String, List<String>>()
    }
}

/** "Ana ekrana ekle" in a browser, a chat or an app's menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi", shadows = [PinningLauncherApps::class])
class PinnedShortcutTest : LauncherFlows() {

    private val service get() = app.getSystemService(LauncherApps::class.java)!!
    @Before fun nothingPinned() {
        PinningLauncherApps.known.clear()
        PinningLauncherApps.pinned.clear()
    }

    private val state get() = vm.uiState.value
    private val onHome get() = LayoutEngine.shortcuts(state.layout)

    private fun shortcut(pkg: String, id: String, label: String): ShortcutInfo =
        ShortcutInfo.Builder(app.createPackageContext(pkg, 0), id).setShortLabel(label).setActivity(ComponentName(pkg, "$pkg.Main")).setIntent(Intent(Intent.ACTION_VIEW)).build()

    private fun pinnedIds(pkg: String) = PinningLauncherApps.pinned[pkg].orEmpty()

    /** What Android hands the launcher when an app asks; it has no public constructor. */
    private fun request(info: ShortcutInfo, onAccept: () -> Unit): Intent {
        val type = Class.forName("android.content.pm.IPinItemRequest")
        val answers = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            when (method.name) {
                "isValid" -> true
                "accept" -> true.also { onAccept() }
                "getShortcutInfo" -> info
                "asBinder" -> android.os.Binder()
                else -> null
            }
        }
        val request = LauncherApps.PinItemRequest::class.java.getDeclaredConstructor(type, Int::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(answers, LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT)
        return Intent(app, PinItemActivity::class.java).putExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST, request)
    }

    @Test
    fun aPageFromTheBrowserIsPutOnTheHomeScreenAndTakenOff() = launcher {
        shadowOf(service).setHasShortcutHostPermission(true)
        val info = shortcut("com.example.notes", "page", "Ders programı")
        PinningLauncherApps.known += info
        ActivityScenario.launch<PinItemActivity>(request(info) { service.pinShortcuts("com.example.notes", listOf("page"), Process.myUserHandle()) }).use { asked ->
            settle()
            asked.onActivity { a ->
                val view = a.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File("build/screenshots").mkdirs()
                File("build/screenshots/pin-ask.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            rule.onNodeWithText("“Ders programı” ana ekrana eklensin mi?").assertExists()
            rule.onNodeWithText("Ana Ekrana Ekle").performClick()
            waitFor("the shortcut") { onHome.size == 1 }
        }
        settle()
        picture("pin-home")
        val item = onHome.single()
        assertEquals(HomeItem.Shortcut(item.id, "com.example.notes", "page", "Ders programı", item.x, item.y), item)
        rule.onNode(hasContentDescription("Ders programı kısayolu")).assertExists()
        assertEquals(listOf("page"), pinnedIds("com.example.notes"))

        // Asked again, it stays one.
        app.container.pinned.value = listOf(com.liquidglass.launcher.data.apps.PinnedItem.Shortcut("com.example.notes", "page", "Ders programı"))
        settle()
        assertEquals(1, onHome.size)
        assertTrue(app.container.pinned.value.isEmpty())

        // It moves like an app, also into the dock.
        vm.onDrop(DragPayload(item, DragSource.Page(0)), DropTarget.Dock(0))
        assertEquals(item.id, state.layout.dock.first().id)

        vm.removeFromHome(item.id)
        settle()
        assertEquals("it can still be put back", listOf("page"), pinnedIds("com.example.notes"))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(7))
        waitFor("Android to let go of it") { pinnedIds("com.example.notes").isEmpty() }
        assertTrue(onHome.isEmpty())
    }

    @Test
    fun anEntryOfTheAppsMenuCanBeKept() = launcher {
        shadowOf(service).setHasShortcutHostPermission(true)
        PinningLauncherApps.known += shortcut("com.example.notes", "new", "Yeni not")
        vm.showAppActions(appOf("Notlar"))
        waitFor("the shortcuts") { state.appShortcuts.isNotEmpty() }
        settle()
        picture("pin-menu")
        rule.onNode(hasContentDescription("Yeni not kısayolunu ana ekrana ekle")).performClick()
        waitFor("the shortcut") { onHome.size == 1 }
        assertEquals(listOf("new"), pinnedIds("com.example.notes"))

        val backup = BackupFormat.read(BackupFormat.write(PhoneBackup.create(state.settings, state.layout, state.apps, "1")), com.liquidglass.backup.BackupPlatform.ANDROID)
        val same = PhoneBackup.plan(backup, state.settings, state.apps, emptySet(), onHome)
        assertEquals("new", LayoutEngine.shortcuts(same.layout!!).single().shortcutId)
        val other = PhoneBackup.plan(backup, state.settings, state.apps, emptySet())
        assertTrue(LayoutEngine.shortcuts(other.layout!!).isEmpty())
        assertTrue(other.text, "Yeni not" in other.text)

        // It goes with its app.
        val left = LayoutEngine.sync(state.layout, state.apps.keys.filterNot { it.startsWith("com.example.notes/") }, state.grid)
        assertTrue(LayoutEngine.shortcuts(left).isEmpty())
    }

    /** A widget offered by another app: placed after a yes, and that app is told its number. */
    @Test
    fun aWidgetOfferedByAnAppIsPlacedAndTheAppIsTold() = launcher {
        val provider = ComponentName("com.example.notes", "com.example.notes.List")
        val info = android.appwidget.AppWidgetProviderInfo().apply {
            this.provider = provider
            minWidth = 200
            minHeight = 100
            org.robolectric.util.ReflectionHelpers.setField(this, "providerInfo", android.content.pm.ActivityInfo().apply { packageName = provider.packageName; name = provider.className; nonLocalizedLabel = "Son notlar"; applicationInfo = app.packageManager.getApplicationInfo(provider.packageName, 0) })
        }
        shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).apply {
            addInstalledProvider(info)
            setAllowedToBindAppWidgets(true)
        }
        val host = org.robolectric.util.ReflectionHelpers.getField<android.appwidget.AppWidgetHost>(app.container.widgetHostManager, "host")
        org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowAppWidgetHost>(host).setAppWidgetIdToAllocate(7)
        var told: Int? = null
        val type = Class.forName("android.content.pm.IPinItemRequest")
        val answers = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "isValid" -> true
                "accept" -> true.also { told = (args[0] as android.os.Bundle).getInt(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID) }
                "getAppWidgetProviderInfo" -> info
                "asBinder" -> android.os.Binder()
                else -> null
            }
        }
        val request = LauncherApps.PinItemRequest::class.java.getDeclaredConstructor(type, Int::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(answers, LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET)
        ActivityScenario.launch<PinItemActivity>(Intent(app, PinItemActivity::class.java).putExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST, request)).use {
            settle()
            rule.onNodeWithText("“Son notlar” ana ekrana eklensin mi?").assertExists()
            assertEquals("not before a yes", null, told)
            rule.onNodeWithText("Ana Ekrana Ekle").performClick()
            settle()
        }
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor("the widget") { LayoutEngine.widgets(state.layout).any { it is HomeItem.AndroidWidget } }
        val widget = LayoutEngine.widgets(state.layout).filterIsInstance<HomeItem.AndroidWidget>().single()
        assertEquals(provider.flattenToString(), widget.provider)
        assertEquals(widget.appWidgetId, told)
    }

    @Test
    fun searchFindsWhatAppsOfferUnlessTheyAreHiddenOrLocked() = launcher {
        shadowOf(service).setHasShortcutHostPermission(true)
        PinningLauncherApps.known += shortcut("com.example.notes", "new", "Yeni not")
        PinningLauncherApps.known += shortcut("com.example.notes", "chat", "Ayşe Yılmaz")
        val notes = state.apps.values.first { it.packageName == "com.example.notes" }
        fun found(text: String): List<String> {
            vm.openSearch()
            settle()
            vm.onQueryChange(text)
            waitFor("results") { state.searchResults.query == text }
            settle()
            return state.searchResults.shortcuts.map { it.label }
        }
        assertEquals(listOf("Yeni not"), found("yeni n"))
        picture("search-shortcut")
        assertEquals(listOf("Ayşe Yılmaz"), found("yilmaz"))
        assertEquals(listOf("Yeni not"), found("notlar yeni"))
        assertEquals("the app's name alone", emptyList<String>(), found("notl"))
        found("yeni no")
        rule.onNodeWithText("Yeni not").performClick()
        settle()
        assertEquals(null, state.overlay.takeIf { it == com.liquidglass.launcher.ui.screens.home.Overlay.Search })

        vm.updateSettings { it.copy(lockedApps = listOf(notes.key)) }
        assertEquals(emptyList<String>(), found("ayse"))
        vm.closeSearch()
        vm.updateSettings { it.copy(lockedApps = emptyList(), searchShortcuts = false) }
        assertEquals(emptyList<String>(), found("ayse y"))
    }
}
