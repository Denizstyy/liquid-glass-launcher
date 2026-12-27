package com.liquidglass.desktop.search

import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.dbus.DBusAddress
import com.liquidglass.desktop.dbus.DBusConnection
import com.liquidglass.desktop.dbus.DBusReply
import com.liquidglass.desktop.dbus.Variant
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.state.LauncherEvent
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.state.LauncherViewModel
import com.liquidglass.desktop.state.search.ExternalProvider
import com.liquidglass.desktop.state.search.ExternalSearch
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.SearchEngine
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.search.CurrencyRates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** The search as the window uses it: typing, results arriving, choosing one. */
class SearchFlowTest {
    private val home: File = Files.createTempDirectory("lgl-flow").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val shell = NotingShell("setsid", "gnome-control-center", "true")
    private val copied = CopyOnWriteArrayList<String>()
    private val opened = CopyOnWriteArrayList<File>()
    private val downloads = CopyOnWriteArrayList<String>()
    private var daemon: Process? = null
    private val buses = ArrayList<DBusConnection>()
    private val store = JsonFileStore(File(home, "config"))

    @After fun tearDown() {
        scope.cancel()
        buses.forEach { it.close() }
        daemon?.destroyForcibly()?.waitFor(5, TimeUnit.SECONDS)
        home.deleteRecursively()
    }

    private fun file(path: String, text: String = "x") = File(home, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun flow(settings: LauncherSettings = LauncherSettings(), external: ExternalSearch = ExternalSearch { null }, body: suspend (LauncherViewModel) -> Unit) {
        store.saveSettings(settings)
        val apps = AppScannerForTests.of(home, "takvim" to "Name=Takvim\nExec=true\nKeywords=ajanda;", "terazi" to "Name=Terazi\nExec=true")
        val rates = CurrencyRates(File(home, "rates.xml"), fetch = { downloads += "x"; RATES })
        val vm = LauncherViewModel(
            scope = scope, scanner = apps.first, launcher = apps.second, store = store, shell = shell,
            searchEngine = SearchEngine(scope, home = File(home, "ev"), recentList = File(home, "yok.xbel"), shell = shell, external = external, rates = rates),
            copyText = { copied += it; true }, openFile = { opened += it; true },
        )
        vm.start()
        runBlocking {
            withTimeout(20_000) {
                vm.state.first { !it.loading }
                body(vm)
            }
        }
    }

    private suspend fun LauncherViewModel.done(query: String): LauncherUiState {
        onQueryChange(query)
        return state.first { it.query == query && !it.searching }
    }

    private inline fun <reified T : SearchHit> LauncherUiState.all() = hits.filterIsInstance<T>()

    @Test fun oneSearchBringsAppsSettingsFilesAndSymbols() = flow { vm ->
        file("ev/Belgeler/takvim 2026.ods")
        val s = vm.done("takvim")
        assertEquals("Takvim", s.all<SearchHit.App>().single().app.name)
        assertEquals("takvim 2026.ods", s.all<SearchHit.FileHit>().single().file.name)
        assertTrue(s.all<SearchHit.Emoji>().any { it.symbol == "📅" })
        assertTrue("applications first", s.hits.first() is SearchHit.App)
        assertTrue(vm.done("wifi").hits.first() is SearchHit.Page)
    }

    @Test fun applicationsDoNotWaitForTheSlowOnes() = flow { vm ->
        vm.onQueryChange("tak")
        assertEquals("Takvim", vm.state.value.all<SearchHit.App>().single().app.name)
        assertTrue(vm.state.value.searching)
    }

    @Test fun aNewLetterDropsTheOldSearch() = flow { vm ->
        file("ev/karpuz.txt")
        file("ev/kavun.txt")
        repeat(50) { vm.onQueryChange(if (it % 2 == 0) "karpuz" else "kavun") }
        val s = vm.done("karpuz")
        assertEquals(listOf("karpuz.txt"), s.all<SearchHit.FileHit>().map { it.file.name })
        vm.onQueryChange("")
        assertTrue(vm.state.value.hits.isEmpty())
        assertFalse(vm.state.value.searching)
    }

    @Test fun lateResultsLeaveTheSelectionWhereItWas() = flow(Providers.move(Providers.builtIn, Providers.FILES, -7, LauncherSettings())) { vm ->
        file("ev/ter.txt")
        vm.onQueryChange("t")
        vm.onQueryChange("te")
        vm.onQueryChange("ter")
        vm.onQueryChange("t")
        vm.moveSelection(1)
        val chosen = vm.state.value.run { hits[selectedIndex].key }
        val s = vm.state.first { !it.searching }
        assertEquals(chosen, s.hits[s.selectedIndex].key)
    }

    @Test fun aSumIsShownAtOnceAndEnterCopiesIt() = flow { vm ->
        vm.onQueryChange("25*48")
        assertEquals("1200", (vm.state.value.hits.first() as SearchHit.Result).answer.copy)
        vm.launchSelected()
        assertEquals(listOf("1200"), copied.toList())
        assertTrue((vm.events.first() as LauncherEvent.Message).text.contains("1200"))
        vm.state.first { !it.visible }
    }

    @Test fun exchangeRatesAreOnlyDownloadedOnceTurnedOn() = flow { vm ->
        val offer = vm.done("100 usd to try").hits.single() as SearchHit.TurnOn
        assertTrue(offer.detail.contains("internet"))
        assertTrue("nothing left the computer", downloads.isEmpty())
        vm.open(offer)
        val s = vm.state.first { !it.searching && it.all<SearchHit.Result>().isNotEmpty() }
        assertEquals(Providers.CURRENCY, s.all<SearchHit.Result>().single().source)
        assertEquals(1, downloads.size)
        assertTrue(Providers.CURRENCY in s.settings.searchOn)
    }

    @Test fun switchedOffAndPrivateProvidersStayQuiet() {
        file("ev/takvim.txt")
        flow(LauncherSettings(searchPrivate = true, searchOff = listOf(Providers.EMOJI, Providers.APPS))) { vm ->
            assertEquals(emptyList<SearchHit>(), vm.done("takvim").hits)
        }
    }

    @Test fun choosingOpensPagesAndFiles() = flow { vm ->
        val target = file("ev/karpuz.txt")
        vm.done("karpuz")
        vm.launchSelected()
        vm.state.first { !it.visible }
        assertEquals(listOf(target), opened.toList())

        vm.show()
        vm.done("bluetooth")
        vm.launchSelected()
        vm.state.first { !it.visible }
        assertTrue(shell.ran.any { it.takeLast(2) == listOf("gnome-control-center", "bluetooth") })

        vm.show()
        vm.done("liquid glass")
        vm.launchSelected()
        assertTrue(vm.state.value.settingsOpen)
    }

    @Test fun aNewSearchSeesNewFilesAfterTheLauncherWasClosed() = flow { vm ->
        assertTrue(vm.done("karpuz").all<SearchHit.FileHit>().isEmpty())
        vm.hide()
        file("ev/karpuz.txt")
        vm.show()
        assertEquals(1, vm.done("karpuz").all<SearchHit.FileHit>().size)
    }

    // ---------------------------------------------------------- run a command

    @Test fun altF2RunsAndRemembers() = flow { vm ->
        vm.hide()
        vm.openRun()
        vm.state.first { it.run != null && it.visible }
        vm.runCommand("yokboyle")
        assertEquals("Komut bulunamadı: yokboyle", vm.state.first { it.run?.error != null }.run!!.error)
        vm.runCommand("true")
        vm.state.first { !it.visible && it.run == null }
        assertEquals(listOf("true"), store.loadCommands().commands)
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(File(home, "config/commands.json").toPath())))

        vm.openRun()
        assertEquals(listOf("true"), vm.state.first { it.run != null }.run!!.history)
        vm.onEscape()
        assertFalse("it was opened on its own, so nothing stays behind", vm.state.value.visible)
    }

    @Test fun privateModeRemembersNoCommand() = flow(LauncherSettings(searchPrivate = true)) { vm ->
        vm.openRun()
        vm.state.first { it.run != null }
        vm.runCommand("true")
        vm.state.first { !it.visible }
        assertTrue(store.loadCommands().commands.isEmpty())
    }

    @Test fun rRestartsTheShell() = flow { vm ->
        vm.openRun()
        vm.state.first { it.run != null }
        vm.runCommand("r")
        assertEquals(LauncherEvent.RestartShell, vm.events.first())
        assertNull(vm.state.value.run)
    }

    // ------------------------------------------------------ other applications

    private fun startBus(): DBusAddress {
        val program = listOf("/usr/bin/dbus-daemon", "/bin/dbus-daemon").firstOrNull { File(it).canExecute() }
        assumeTrue("no dbus-daemon", program != null)
        val process = ProcessBuilder(program, "--session", "--nofork", "--nopidfile", "--print-address", "--address=unix:path=$home/bus")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        daemon = process
        return DBusAddress.parse(process.inputStream.bufferedReader().readLine()).single()
    }

    @Test fun otherApplicationsAnswerOverTheBus() = runBlocking {
        withTimeout(20_000) {
            val address = startBus()
            val app = DBusConnection.open(listOf(address))!!.also { buses += it }
            val calls = CopyOnWriteArrayList<String>()
            app.export("/ara") { m ->
                calls += "${m.member} ${m.body}"
                when (m.member) {
                    "GetInitialResultSet" -> DBusReply.Ok("as", listOf("1", "2", "3"))
                    "GetResultMetas" -> DBusReply.Ok(
                        "aa{sv}",
                        listOf(
                            mapOf("id" to Variant("s", "1"), "name" to Variant("s", "İstanbul"), "description" to Variant("s", "12:30"), "gicon" to Variant("s", "clock"), "clipboardText" to Variant("s", "12:30")),
                            mapOf("id" to Variant("s", "2"), "name" to Variant("s", "İzmir"), "icon" to Variant("(sv)", listOf("themed", Variant("as", listOf("city", "x"))))),
                            mapOf("id" to Variant("s", "adsız")),
                        ),
                    )
                    else -> DBusReply.Ok()
                }
            }
            val provider = ExternalProvider("saat.desktop", app.uniqueName, "/ara", startsOn = true)
            val search = ExternalSearch { DBusConnection.open(listOf(address))?.also { buses += it } }
            val hits = search.search(provider, "is tan", 3)
            assertEquals(listOf("İstanbul" to "clock", "İzmir" to "city"), hits.map { it.name to it.icon })
            assertEquals("12:30", hits[0].clipboard)
            search.activate(hits[0], "is tan")
            assertTrue(search.launch(provider, "is tan"))
            assertEquals("ActivateResult [1, [is, tan], 0]", calls[2])
            assertEquals("LaunchSearch [[is, tan], 0]", calls[3])

            assertEquals("a provider that is gone only has no results", emptyList<SearchHit>(), search.search(provider.copy(busName = "org.yok.Yok"), "a", 3))
            assertTrue(search.isRunning(listOf("org.yok", "org.freedesktop.DBus")))
            assertFalse(search.isRunning(listOf("org.yok")))
        }
    }

    private companion object {
        const val RATES = """<gesmes:Envelope xmlns:gesmes="g" xmlns="e"><Cube><Cube time='2026-12-24'><Cube currency='USD' rate='1.10'/><Cube currency='TRY' rate='55.0'/></Cube></Cube></gesmes:Envelope>"""
    }
}
