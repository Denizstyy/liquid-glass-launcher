package com.liquidglass.desktop.search

import com.liquidglass.desktop.desktop.FileIcons
import com.liquidglass.desktop.desktop.NewWindow
import com.liquidglass.desktop.fakeApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.state.Search
import com.liquidglass.desktop.state.search.ContentSearch
import com.liquidglass.desktop.state.search.ExternalSearch
import com.liquidglass.desktop.state.search.FileIndex
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.RecentFiles
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.desktop.state.search.SettingsPages
import com.liquidglass.desktop.system.RunCommand
import com.liquidglass.desktop.system.Shell
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Has only the [tools]; notes every command and answers with [answer]. */
internal class NotingShell(vararg tools: String, private val answer: (List<String>) -> String? = { "" }) : Shell {
    private val tools = tools.toSet()
    val ran = java.util.concurrent.CopyOnWriteArrayList<List<String>>()
    override fun has(tool: String) = tool in tools
    override fun run(command: List<String>, timeoutMs: Long): String? {
        ran += command
        return answer(command)
    }
    override fun start(command: List<String>): Process? {
        ran += command
        return ProcessBuilder("true").start()
    }
}

class SearchSourcesTest {
    private val home: File = Files.createTempDirectory("lgl-search").toFile()

    @After fun tearDown() { home.deleteRecursively() }

    private fun file(path: String, text: String = "x") = File(home, path).apply { parentFile.mkdirs(); writeText(text) }

    // ------------------------------------------------------------ applications

    private val files = fakeApp("Dosyalar", id = "org.gnome.Nautilus.desktop", comment = "Dosyalara erişin ve düzenleyin", keywords = listOf("klasör", "yönetici")).copy(genericName = "Dosya Yöneticisi", exec = "nautilus --new-window %U")

    @Test fun applicationsAreFoundByEveryDescribingField() {
        val apps = listOf(files, fakeApp("Takvim"))
        for (query in listOf("dosya yöneticisi", "erişin", "klasör", "nautilus", "DOSYA", "YONETICI", "dosyalar klasör")) {
            assertEquals(query, listOf(files), Search.rank(apps, query, emptyMap()))
        }
    }

    @Test fun nameBeatsCommandAndCommandBeatsDescription() {
        val byName = fakeApp("Code")
        val byCommand = fakeApp("Düzenleyici", id = "a.desktop").copy(exec = "/usr/bin/code %F")
        val byWord = fakeApp("Notlar", id = "b.desktop", comment = "code yaz")
        assertEquals(listOf(byName, byCommand, byWord), Search.rank(listOf(byWord, byCommand, byName), "code", emptyMap()))
    }

    @Test fun accentsOfOtherLanguagesAreIgnored() {
        assertEquals(1, Search.rank(listOf(fakeApp("Déjà Dup")), "deja", emptyMap()).size)
    }

    @Test fun theCommandIsFoundBehindItsWrappers() {
        fun name(exec: String) = Search.commandName(exec, files)
        assertEquals("nautilus", name("env A=1 GTK=2 /usr/bin/nautilus %U"))
        assertEquals("gimp", name("/usr/bin/flatpak run --branch=stable --command=gimp org.gimp.GIMP @@u %U @@"))
        assertEquals("GIMP", name("flatpak run org.gimp.GIMP"))
        assertEquals("araç", name("python3 /opt/x/araç.py"))
        assertNull(name("python3 -m http.server"))
    }

    @Test fun newWindowIsReadFromTheAppsActions() {
        val text = "[Desktop Entry]\nExec=firefox %u\n[Desktop Action new-private-window]\nExec=firefox --private-window\n[Desktop Action new-window]\nName=Yeni\nExec=firefox --new-window %u\n"
        assertEquals("firefox --new-window %u", NewWindow.exec(text))
        assertNull(NewWindow.exec("[Desktop Entry]\nExec=firefox %u\n"))
    }

    // --------------------------------------------------------- system settings

    @Test fun settingsPagesOpenWithWhatIsInstalled() {
        val gnome = SettingsPages.available(NotingShell("gnome-control-center"), "ubuntu:GNOME").associateBy { it.id }
        assertEquals(listOf("gnome-control-center", "wifi"), gnome.getValue("wifi").command)
        assertEquals(listOf("gnome-control-center", "system", "users"), gnome.getValue("users").command)
        assertTrue("display" in gnome)

        val own = SettingsPages.available(NotingShell("gnome-control-center", "arandr"), "LiquidGlass").associateBy { it.id }
        assertEquals(listOf("env", "XDG_CURRENT_DESKTOP=GNOME", "gnome-control-center", "wifi"), own.getValue("wifi").command)
        assertEquals("GNOME's own display page does nothing outside GNOME", listOf("arandr"), own.getValue("display").command)
        assertFalse("multitasking" in own)

        assertEquals(listOf(SettingsPages.OWN), SettingsPages.available(NotingShell(), "").map { it.id })
    }

    @Test fun settingsPagesAreFoundByNameAndByWord() {
        val pages = SettingsPages.available(NotingShell("gnome-control-center"), "GNOME")
        fun first(query: String) = SettingsPages.search(pages, query).firstOrNull()?.id
        assertEquals("wifi", first("wifi"))
        assertEquals("wifi", first("wi-fi"))
        assertEquals("bluetooth", first("blue"))
        assertEquals("sound", first("ses"))
        assertEquals("power", first("GÜÇ"))
        assertEquals("display", first("çözünürlük"))
        assertEquals(SettingsPages.OWN, first("liquid"))
        assertNull(first("w"))
        assertNull(first("wifi karpuz"))
    }

    // ------------------------------------------------------------------ files

    @Test fun filesAreFoundByNameWithoutHiddenOnesLinksAndSafes() {
        file("Belgeler/Yillik Rapor 2026.odt")
        file("Belgeler/eski/arsiv/rapor-taslak.txt")
        file(".gizli/rapor.txt")
        file("Belgeler/.rapor.swp")
        file("rapor.kdbx")
        file("proje/node_modules/rapor/index.js")
        Files.createSymbolicLink(File(home, "rapor-link").toPath(), File(home, "Belgeler").toPath())
        val index = FileIndex.read(listOf(home))
        fun names(query: String) = index.search(query, 10).map { it.file.name }
        assertEquals(listOf("rapor-taslak.txt", "Yillik Rapor 2026.odt"), names("rapor"))
        assertEquals(listOf("Yillik Rapor 2026.odt"), names("YILLIK 2026"))
        assertEquals(listOf("node_modules"), names("node_modules"))
        assertTrue(index.search("belgeler", 5).single().folder)
        assertEquals(emptyList<String>(), names("kdbx"))
    }

    @Test fun readingFilesStopsAtItsLimitAndWhenCancelled() {
        repeat(30) { file("d/f$it.txt") }
        assertEquals(10, FileIndex.read(listOf(home), limit = 10).size)
        assertEquals(0, FileIndex.read(listOf(home), goOn = { false }).size)
    }

    @Test fun onlyTheUsersOwnFoldersWhenAsked() {
        file(".config/user-dirs.dirs", "# yorum\nXDG_DOCUMENTS_DIR=\"\$HOME/Belgeler\"\nXDG_MUSIC_DIR=\"\$HOME/\"\nXDG_DOWNLOAD_DIR=\"\$HOME/yok\"\n")
        file("Belgeler/a.txt")
        assertEquals(listOf(File(home, "Belgeler")), FileIndex.userFolders(home))
    }

    @Test fun recentFilesComeNewestFirstWithoutPrivateMissingAndSecretOnes() {
        val old = file("eski not.txt"); val new = file("yeni not.txt"); val hidden = file("ozel not.txt"); val key = file("not.kdbx")
        fun entry(f: File, date: String, extra: String = "") = "<bookmark href=\"${f.toURI().toString().replace("file:/", "file:///")}\" modified=\"$date\"><info><metadata owner=\"x\">$extra</metadata></info></bookmark>"
        val list = file("recently-used.xbel", "<?xml version=\"1.0\"?><xbel version=\"1.0\" xmlns:bookmark=\"b\">" + entry(old, "2026-01-01T00:00:00Z") + entry(new, "2026-12-01T00:00:00Z") +
            entry(hidden, "2026-12-02T00:00:00Z", "<bookmark:private/>") + entry(key, "2026-12-02T00:00:00Z") + entry(File(home, "silinmis not.txt"), "2026-12-03T00:00:00Z") + "</xbel>")
        assertEquals(listOf("yeni not.txt", "eski not.txt"), RecentFiles.search(RecentFiles.read(list), "not", 10).map { it.file.name })
        assertEquals("half written files give what is there", 1, RecentFiles.read(file("yarim.xbel", list.readText().substringBefore("<bookmark href=\"${new.toURI().toString().replace("file:/", "file:///")}"))).size)
        assertEquals(emptyList<File>(), RecentFiles.read(File(home, "yok")))
    }

    @Test fun recentFilesFollowTheSystemsPrivacySetting() {
        assertFalse(RecentFiles.allowed(NotingShell("gsettings") { "false\n" }))
        assertTrue(RecentFiles.allowed(NotingShell("gsettings") { "true\n" }))
        assertTrue("no such setting here", RecentFiles.allowed(NotingShell()))
    }

    @Test fun textInsideFilesComesFromTheSystemsIndex() {
        val found = file("Belgeler/yazi deneme.txt")
        val safe = file("kasa.kdbx")
        val shell = NotingShell("tracker3") { "Results:\n  ${found.toPath().toUri()}\n  ${safe.toPath().toUri()}\n  file:///yok/yok.txt\n" }
        assertEquals(listOf(SearchHit.FileHit(found, folder = false, inside = true)), ContentSearch.search(shell, "karpuz \"; --x", 5))
        assertEquals(listOf("tracker3", "search", "--limit=5", "--disable-color", "--disable-snippets", "karpuz"), shell.ran.single())
        assertEquals(emptyList<SearchHit>(), ContentSearch.search(NotingShell(), "karpuz", 5))
    }

    @Test fun previewsAreLookedUpByTheFreedesktopName() {
        // The example of the Thumbnail Managing Standard.
        assertEquals("c6ee772d9e49320e97ec29a7eb5b1697.png", FileIcons.thumbnailName(File("/home/jens/photos/me.png")))
        assertEquals("application-pdf", FileIcons.names("Fatura.PDF").first())
        assertEquals(listOf("text-x-generic"), FileIcons.names("bilinmeyen"))
    }

    // -------------------------------------------------------------- providers

    private val provider = "[Shell Search Provider]\nDesktopId=org.gnome.clocks.desktop\nBusName=org.gnome.clocks\nObjectPath=/org/gnome/clocks/SearchProvider\nVersion=2\n"

    @Test fun providersAreReadAndPasswordStoresLeftOut() {
        assertEquals("org.gnome.clocks.desktop", ExternalSearch.parse(provider)!!.desktopId)
        assertTrue(ExternalSearch.parse(provider)!!.startsOn)
        assertNull(ExternalSearch.parse(provider.replace("Version=2", "Version=1")))
        assertNull(ExternalSearch.parse(provider.replace("org.gnome.clocks", "org.gnome.seahorse.Application")))
        assertNull(ExternalSearch.parse(provider.replace("org.gnome.clocks", "org.keepassxc.KeePassXC")))
        assertFalse("asks the internet", ExternalSearch.parse(provider.replace("org.gnome.clocks", "org.gnome.Software"))!!.startsOn)
        assertFalse(ExternalSearch.parse(provider + "DefaultDisabled=true\n")!!.startsOn)
    }

    @Test fun onlyInstalledApplicationsProvide() {
        file("share/gnome-shell/search-providers/clocks.ini", provider)
        file("share/gnome-shell/search-providers/yok.ini", provider.replace("clocks", "yok"))
        val clocks = fakeApp("Saatler", id = "org.gnome.clocks.desktop")
        val found = ExternalSearch.installed(listOf(clocks), listOf(File(home, "share")))
        assertEquals(listOf("Saatler"), found.map { it.title })
        assertTrue(found.single().private)
    }

    @Test fun switchesOrderAndPrivateMode() {
        fun p(id: String) = Providers.builtIn.first { it.id == id }
        var s = LauncherSettings()
        assertFalse("needs the internet, so it starts off", Providers.isOn(p(Providers.CURRENCY), s))
        assertTrue(Providers.builtIn.filter { it.id != Providers.CURRENCY }.all { Providers.isOn(it, s) })
        s = Providers.choose(p(Providers.CURRENCY), true, Providers.choose(p(Providers.FILES), false, s))
        assertTrue(Providers.isOn(p(Providers.CURRENCY), s))
        assertFalse(Providers.isOn(p(Providers.FILES), s))
        assertEquals(LauncherSettings(), Providers.choose(p(Providers.CURRENCY), false, Providers.choose(p(Providers.FILES), true, s)))

        val hidden = LauncherSettings(searchPrivate = true)
        assertEquals(listOf(Providers.RECENT, Providers.FILES, Providers.CONTENT), Providers.builtIn.filter { it.startsOn && !Providers.isOn(it, hidden) }.map { it.id })

        s = Providers.move(Providers.builtIn, Providers.EMOJI, -7, LauncherSettings())
        assertEquals(Providers.EMOJI, Providers.ordered(Providers.builtIn, s.searchOrder).first().id)
        assertEquals("already first", s, Providers.move(Providers.builtIn, Providers.EMOJI, -1, s))
    }

    @Test fun groupsShareTheScreenAndRepeatNothing() {
        val a = SearchHit.FileHit(File("/a"), false, recent = true)
        val many = (0..30).map { SearchHit.FileHit(File("/f$it"), false) }
        val groups = Providers.groups(Providers.builtIn, emptyList(), mapOf(Providers.FILES to listOf(a.copy(recent = false)) + many, Providers.RECENT to listOf(a)), rows = 12)
        assertEquals(listOf(Providers.RECENT, Providers.FILES), groups.map { it.id })
        assertEquals("a third of the rows, without the one shown above", (0..3).map { "file:/f$it" }, groups[1].hits.map { it.key })
    }

    // ---------------------------------------------------------- run a command

    @Test fun commandsRunDetachedFromTheLauncher() {
        val shell = NotingShell("setsid", "gedit")
        assertNull(RunCommand(shell).run(" gedit \"a b.txt\" | cat "))
        val command = shell.ran.single()
        assertEquals(listOf("setsid", "-f", "sh", "-c"), command.dropLast(1))
        assertTrue(command.last().endsWith("\ngedit \"a b.txt\" | cat"))
    }

    @Test fun unknownCommandsAreSaid() {
        val shell = NotingShell()
        assertEquals("Komut bulunamadı: gedti", RunCommand(shell, home = home.path).run("gedti x"))
        assertTrue(shell.ran.isEmpty())
        file(".local/bin/benim").setExecutable(true)
        assertNull(RunCommand(shell, home = home.path).run("benim x"))
        assertNotNull("nothing typed", RunCommand(shell).run("  "))
    }

    @Test fun foldersAddressesAndTerminalsOpen() {
        val opened = ArrayList<String>()
        val shell = NotingShell("htop")
        val run = RunCommand(shell, inTerminal = { listOf("xterm", "-e") + it }, openFile = { opened += it.path; true }, openUrl = { opened += it; true }, home = home.path)
        assertNull(run.run("~"))
        assertNull(run.run("https://example.org/a?b"))
        assertEquals(listOf(home.path, "https://example.org/a?b"), opened)
        assertNull(run.run("htop", terminal = true))
        assertEquals(listOf("xterm", "-e", "sh", "-c"), shell.ran.single().dropLast(1))
        assertEquals("Uçbirim uygulaması bulunamadı", RunCommand(shell).run("htop", terminal = true))
    }

    @Test fun historyKeepsEachCommandOnceNewestLast() {
        assertEquals(listOf("b", "a"), RunCommand.remember(listOf("a", "b"), "a"))
        assertEquals(RunCommand.MAX_HISTORY, RunCommand.remember((0..200).map { "$it" }, "x").size)
    }
}
