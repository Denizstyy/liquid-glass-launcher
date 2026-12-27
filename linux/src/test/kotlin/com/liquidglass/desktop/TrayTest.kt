package com.liquidglass.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toPixelMap
import com.liquidglass.desktop.dbus.DBusAddress
import com.liquidglass.desktop.dbus.DBusConnection
import com.liquidglass.desktop.dbus.DBusException
import com.liquidglass.desktop.dbus.DBusMessage
import com.liquidglass.desktop.dbus.DBusReply
import com.liquidglass.desktop.dbus.Variant
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.tray.StatusNotifierHost
import com.liquidglass.desktop.tray.StatusNotifierWatcher
import com.liquidglass.desktop.tray.TrayIcons
import com.liquidglass.desktop.tray.TrayMenuEntry
import com.liquidglass.desktop.tray.parseMenuLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** Menu layouts as applications send them; no bus needed. */
class TrayMenuParserTest {
    private fun node(id: Int, vararg props: Pair<String, Variant>, children: List<Any> = emptyList()) =
        listOf(id, mapOf(*props), children.map { Variant("(ia{sv}av)", it) })

    private fun s(v: String) = Variant("s", v)
    private fun b(v: Boolean) = Variant("b", v)

    private fun parse(vararg children: Any) = parseMenuLayout(node(0, children = children.toList())) { _, _ -> null }.children

    @Test fun labelsLoseTheirMnemonics() {
        assertEquals(listOf("Çıkış", "a_b", "Son"), parse(node(1, "label" to s("Çı_kış")), node(2, "label" to s("a__b")), node(3, "label" to s("Son_"))).map { it.label })
    }

    @Test fun hiddenEntriesAndStraySeparatorsAreDropped() {
        val sep = "type" to s("separator")
        val got = parse(node(1, sep), node(2, "label" to s("A")), node(3, sep), node(4, "label" to s("gizli"), "visible" to b(false)), node(5, sep), node(6, "label" to s("B")), node(7, sep))
        assertEquals(listOf(2, 3, 6), got.map { it.id })
        assertTrue(got[1].separator)
    }

    @Test fun togglesSubmenusAndDisabled() {
        val got = parse(
            node(1, "label" to s("Sessiz"), "toggle-type" to s("checkmark"), "toggle-state" to Variant("i", 1)),
            node(2, "label" to s("Durum"), "children-display" to s("submenu"), children = listOf(node(3, "label" to s("Uzakta"), "toggle-type" to s("radio"), "toggle-state" to Variant("i", 0)))),
            node(4, "label" to s("Kapalı"), "enabled" to b(false)),
        )
        assertEquals(TrayMenuEntry.Toggle.CHECK, got[0].toggle)
        assertTrue(got[0].checked)
        assertTrue(got[1].submenu)
        assertEquals(TrayMenuEntry.Toggle.RADIO, got[1].children.single().toggle)
        assertFalse(got[1].children.single().checked)
        assertFalse(got[2].enabled)
    }

    @Test fun nonsenseIsNotFatal() {
        assertEquals(emptyList<TrayMenuEntry>(), parseMenuLayout("saçma") { _, _ -> null }.children)
        assertEquals("", parse(node(1, "label" to Variant("i", 4))).single().label)
    }
}

class TrayIconsTest {
    init {
        ImageComposeScene(width = 4, height = 4).close()
    }

    private val icons = TrayIcons(IconResolver(env = emptyMap(), home = "/nonexistent", themeOverride = "yok"))

    /** One 2x2 ARGB pixmap: red, green, half transparent blue, clear. */
    private val pixels = byteArrayOf(-1, -1, 0, 0, -1, 0, -1, 0, -128, 0, 0, -1, 0, 0, 0, 0)

    @Test fun pixmapIsArgbInNetworkOrder() {
        val map = icons.pixmap(listOf(listOf(2, 2, pixels)))!!.toPixelMap()
        assertEquals(1f, map[0, 0].red, 0.01f)
        assertEquals(0f, map[0, 0].blue, 0.01f)
        assertEquals(1f, map[1, 0].green, 0.01f)
        assertEquals(0.5f, map[0, 1].alpha, 0.01f)
        assertEquals(1f, map[0, 1].blue, 0.02f)
        assertEquals(0f, map[1, 1].alpha, 0.01f)
    }

    @Test fun smallestSharpPixmapIsChosen() {
        val sizes = listOf(16, 512, 64).map { listOf(it, it, ByteArray(it * it * 4) { -1 }) }
        assertEquals(64, icons.pixmap(sizes)!!.width)
        assertEquals(16, icons.pixmap(sizes.take(1))!!.width)
    }

    @Test fun brokenPixmapsAreIgnored() {
        assertNull(icons.pixmap(listOf(listOf(100, 100, ByteArray(4)))))
        assertNull(icons.pixmap(listOf(listOf(-1, 5, ByteArray(4)), listOf(Int.MAX_VALUE, Int.MAX_VALUE, ByteArray(4)))))
        assertNull(icons.pixmap(emptyList<Any>()))
        assertNull(icons.pixmap(null))
    }

    @Test fun iconIsFoundInTheApplicationsOwnFolder() {
        val dir = Files.createTempDirectory("lgl-tray").toFile()
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8"><rect width="8" height="8" fill="#f00"/></svg>"""
        File(dir, "hicolor/22x22/apps").mkdirs()
        File(dir, "hicolor/22x22/apps/benim-simgem.svg").writeText(svg)
        File(dir, "duz.svg").writeText(svg)
        assertNotNull(icons.named("benim-simgem", dir.path))
        assertNotNull(icons.named("duz", dir.path))
        assertNotNull(icons.named(File(dir, "duz.svg").path, null))
        File(dir, "tek-symbolic.svg").writeText(svg)
        assertTrue(icons.named("tek", dir.path)!!.symbolic)
        assertFalse(icons.named("duz", dir.path)!!.symbolic)
        assertNull(icons.named("yok", dir.path))
        assertNull(icons.named("../../etc/passwd", dir.path))
        dir.deleteRecursively()
    }
}

/** The watcher and the host against a private bus and a small tray application. */
class TrayBusTest {
    private var daemon: Process? = null
    private lateinit var address: DBusAddress
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val open = CopyOnWriteArrayList<DBusConnection>()
    private val dir = Files.createTempDirectory("lgl-bus").toFile()

    @Before fun startBus() {
        ImageComposeScene(width = 4, height = 4).close()
        val program = listOf("/usr/bin/dbus-daemon", "/bin/dbus-daemon").firstOrNull { File(it).canExecute() }
        assumeTrue("no dbus-daemon", program != null)
        address = startDaemon(program!!, "unix:path=$dir/bus")
    }

    private fun startDaemon(program: String, listen: String): DBusAddress {
        val process = ProcessBuilder(program, "--session", "--nofork", "--nopidfile", "--print-address", "--address=$listen")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        daemon = process
        return DBusAddress.parse(process.inputStream.bufferedReader().readLine()).single()
    }

    @After fun stopBus() {
        scope.cancel()
        open.forEach { it.close() }
        daemon?.destroyForcibly()?.waitFor(5, TimeUnit.SECONDS)
        dir.deleteRecursively()
    }

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    private suspend fun connect() = DBusConnection.open(listOf(address))!!.also { open += it }

    private fun host() = StatusNotifierHost(
        TrayIcons(IconResolver(env = emptyMap(), home = "/nonexistent", themeOverride = "yok")),
        connect = { DBusConnection.open(listOf(address))?.also { open += it } },
    ).also { it.start(scope) }

    private suspend fun StatusNotifierHost.awaitTitles(vararg titles: String) = items.first { list -> list.map { it.title } == titles.toList() }

    private inner class FakeApp(val bus: DBusConnection, var title: String, val menuPath: String? = "/Menu") {
        val calls = CopyOnWriteArrayList<String>()
        var activatable = true
        var status = "Active"
        var checked = 0

        private fun props(): Map<String, Variant> = buildMap {
            put("Id", Variant("s", "deneme"))
            put("Title", Variant("s", title))
            put("Status", Variant("s", status))
            put("IconPixmap", Variant("a(iiay)", listOf(listOf(1, 1, byteArrayOf(-1, -1, 0, 0)))))
            if (menuPath != null) put("Menu", Variant("o", menuPath))
        }

        private fun answerItem(m: DBusMessage): DBusReply = when (m.member) {
            "GetAll" -> DBusReply.Ok("a{sv}", props())
            "Activate", "ContextMenu", "SecondaryActivate" -> if (activatable) {
                calls += "${m.member} ${m.body}"
                DBusReply.Ok()
            } else {
                DBusReply.Error("org.freedesktop.DBus.Error.UnknownMethod", "yok")
            }
            else -> DBusReply.Error("org.freedesktop.DBus.Error.UnknownMethod", "yok")
        }

        private fun answerMenu(m: DBusMessage): DBusReply = when (m.member) {
            "AboutToShow" -> DBusReply.Ok("b", false)
            "GetLayout" -> DBusReply.Ok(
                "u(ia{sv}av)", 1L,
                listOf(0, emptyMap<String, Any>(), listOf(
                    Variant("(ia{sv}av)", listOf(5, mapOf("label" to Variant("s", "Sessiz"), "toggle-type" to Variant("s", "checkmark"), "toggle-state" to Variant("i", checked)), emptyList<Any>())),
                )),
            )
            "Event" -> {
                calls += "Event ${m.body[0]} ${m.body[1]}"
                DBusReply.Ok()
            }
            else -> DBusReply.Error("org.freedesktop.DBus.Error.UnknownMethod", "yok")
        }

        suspend fun register(argument: String = "/Item") {
            bus.export("/Item", ::answerItem)
            bus.export("/StatusNotifierItem", ::answerItem)
            bus.export("/Menu", ::answerMenu)
            bus.call(WATCHER, "/StatusNotifierWatcher", WATCHER, "RegisterStatusNotifierItem", "s", argument)
        }

        fun changed(signal: String) = bus.emit("/Item", "org.kde.StatusNotifierItem", signal)
    }

    private suspend fun app(title: String, menuPath: String? = "/Menu") = FakeApp(connect(), title, menuPath)

    private suspend fun awaitWatcher(bus: DBusConnection) {
        while (bus.call("org.freedesktop.DBus", "/", "org.freedesktop.DBus", "NameHasOwner", "s", WATCHER).single() != true) kotlinx.coroutines.delay(20)
    }

    @Test fun abstractSocketsWork() = test {
        daemon!!.destroyForcibly().waitFor()
        address = startDaemon("/usr/bin/dbus-daemon", "unix:abstract=$dir/soyut")
        assertTrue(address.abstract)
        assertTrue(connect().uniqueName.startsWith(":"))
    }

    @Test fun withoutABusTheTrayStaysEmpty() = test {
        assertNull(DBusConnection.open(emptyList()))
        assertNull(DBusConnection.open(listOf(DBusAddress("$dir/yok", false))))
        val host = StatusNotifierHost(TrayIcons(IconResolver()), connect = { null })
        host.start(scope).join()
        assertTrue(host.items.value.isEmpty())
        assertNull(host.menu("x"))
        assertFalse(host.activate("x", 1, 2))
    }

    @Test fun iconAppearsChangesAndLeavesWithItsApplication() = test {
        val host = host()
        val one = app("Bir").also { awaitWatcher(it.bus) }
        one.register()
        val two = app("İki")
        two.register()
        val items = host.awaitTitles("Bir", "İki")
        assertNotNull(items[0].icon)
        assertTrue(items[0].hasMenu)
        one.title = "Yeni"
        one.changed("NewTitle")
        host.awaitTitles("Yeni", "İki")
        one.bus.close()
        host.awaitTitles("İki")
        two.status = "Passive"
        two.changed("NewStatus")
        host.awaitTitles()
        two.status = "NeedsAttention"
        two.changed("NewStatus")
        assertTrue(host.awaitTitles("İki").single().attention)
    }

    @Test fun iconRegisteredByNameLeavesWhenTheNameIsReleased() = test {
        val host = host()
        val app = app("Adlı").also { awaitWatcher(it.bus) }
        val name = "org.kde.StatusNotifierItem-99-1"
        app.bus.call("org.freedesktop.DBus", "/", "org.freedesktop.DBus", "RequestName", "su", name, 4)
        app.register(name)
        host.awaitTitles("Adlı")
        app.bus.call("org.freedesktop.DBus", "/", "org.freedesktop.DBus", "ReleaseName", "s", name)
        host.awaitTitles()
    }

    @Test fun clicksReachTheApplication() = test {
        val host = host()
        val app = app("Uygulama").also { awaitWatcher(it.bus) }
        app.register()
        val key = host.awaitTitles("Uygulama").single().key
        assertTrue(host.activate(key, 10, 20))
        host.secondaryActivate(key, 1, 2)
        host.contextMenu(key, 3, 4)
        assertEquals(listOf("Activate [10, 20]", "SecondaryActivate [1, 2]", "ContextMenu [3, 4]"), app.calls)
        // libappindicator has no Activate; the panel opens the menu then.
        app.activatable = false
        assertFalse(host.activate(key, 10, 20))
    }

    @Test fun menuIsReadClickedAndFollowed() = test {
        val host = host()
        val app = app("Menülü").also { awaitWatcher(it.bus) }
        app.register()
        val key = host.awaitTitles("Menülü").single().key
        val entry = host.menu(key)!!.children.single()
        assertEquals("Sessiz", entry.label)
        assertFalse(entry.checked)
        host.menuClicked(key, entry.id)
        assertTrue("Event 5 clicked" in app.calls)
        app.checked = 1
        val waiting = scope.launch { host.menuChanges.first { it == key } }
        while (waiting.isActive) {
            app.bus.emit("/Menu", "com.canonical.dbusmenu", "LayoutUpdated", "ui", 2, 0)
            kotlinx.coroutines.delay(30)
        }
        assertTrue(host.menu(key)!!.children.single().checked)
    }

    @Test fun itemWithoutMenuSaysSo() = test {
        val host = host()
        val app = app("Menüsüz", menuPath = "/NO_DBUSMENU").also { awaitWatcher(it.bus) }
        app.register()
        assertFalse(host.awaitTitles("Menüsüz").single().hasMenu)
    }

    @Test fun existingWatcherIsUsedAndReplacedWhenItLeaves() = test {
        val foreignBus = connect()
        val foreign = StatusNotifierWatcher(foreignBus)
        assertTrue(foreign.acquire())
        val early = app("Erken")
        early.register()
        val host = host()
        host.awaitTitles("Erken")
        assertEquals(foreignBus.uniqueName, early.bus.call("org.freedesktop.DBus", "/", "org.freedesktop.DBus", "GetNameOwner", "s", WATCHER).single())
        app("Geç").register()
        host.awaitTitles("Erken", "Geç")
        foreignBus.close()
        // Applications register again when a new watcher shows up.
        while (true) {
            val owner = runCatching { early.bus.call("org.freedesktop.DBus", "/", "org.freedesktop.DBus", "GetNameOwner", "s", WATCHER).single() }.getOrNull()
            if (owner != null && owner != foreignBus.uniqueName) break
            kotlinx.coroutines.delay(20)
        }
        early.register()
        host.awaitTitles("Erken")
    }

    @Test fun watcherAnswersWhatToolkitsAsk() = test {
        val host = host()
        val bus = connect()
        awaitWatcher(bus)
        suspend fun get(name: String) = (bus.call(WATCHER, "/StatusNotifierWatcher", "org.freedesktop.DBus.Properties", "Get", "ss", WATCHER, name).single() as Variant).value
        // Qt shows no icon unless a host is registered.
        while (get("IsStatusNotifierHostRegistered") != true) kotlinx.coroutines.delay(20)
        assertEquals(0, get("ProtocolVersion"))
        val xml = bus.call(WATCHER, "/StatusNotifierWatcher", "org.freedesktop.DBus.Introspectable", "Introspect").single() as String
        assertTrue("RegisterStatusNotifierItem" in xml)
        assertTrue(host.items.value.isEmpty())
    }

    /** An invalid path sent on to the bus would cost the shell its connection. */
    @Test fun invalidRegistrationIsRefusedAndHarmless() = test {
        val host = host()
        val app = app("Sağlam").also { awaitWatcher(it.bus) }
        for (bad in listOf("", "/kötü yol", "a..b", "boşluk var", "tek")) {
            val error = runCatching { app.register(bad) }.exceptionOrNull()
            assertTrue("$bad: $error", error is DBusException)
        }
        app.register()
        host.awaitTitles("Sağlam")
    }

    private companion object {
        const val WATCHER = "org.kde.StatusNotifierWatcher"
    }
}
