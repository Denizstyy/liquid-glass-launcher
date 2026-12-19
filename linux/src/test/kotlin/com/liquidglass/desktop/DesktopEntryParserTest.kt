package com.liquidglass.desktop

import com.liquidglass.desktop.desktop.DesktopEntryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopEntryParserTest {

    private fun parse(text: String, desktops: List<String> = listOf("GNOME"), exists: (String) -> Boolean = { true }) =
        DesktopEntryParser.parse(text, "app.desktop", "/usr/share/applications/app.desktop", listOf("tr_TR", "tr"), desktops, exists)

    private val base = """
        # comment
        [Desktop Entry]
        Type=Application
        Name=Files
        Name[tr]=Dosyalar
        Comment=Access and organize files
        Comment[tr_TR]=Dosyalara erişin
        Keywords=folder;manager;explore\;x;
        Keywords[tr]=klasör;yönetici;
        Categories=GNOME;GTK;Utility;Core;FileManager;
        Icon=org.gnome.Nautilus
        Exec=nautilus --new-window %U
        Terminal=false

        [Desktop Action new-window]
        Name=New Window
        Exec=nautilus --new-window
    """.trimIndent()

    @Test fun localizedFieldsFollowLocaleOrder() {
        val app = parse(base)!!
        assertEquals("Dosyalar", app.name)
        assertEquals("Dosyalara erişin", app.comment)
        assertEquals(listOf("klasör", "yönetici"), app.keywords)
        assertEquals("nautilus --new-window %U", app.exec)
        assertEquals("org.gnome.Nautilus", app.icon)
    }

    @Test fun actionGroupsDoNotOverrideMainGroup() {
        assertEquals("nautilus --new-window %U", parse(base)!!.exec)
    }

    @Test fun hiddenAndNonApplicationEntriesAreDropped() {
        assertNull(parse(base.replace("Terminal=false", "NoDisplay=true")))
        assertNull(parse(base.replace("Terminal=false", "Hidden=true")))
        assertNull(parse(base.replace("Type=Application", "Type=Link")))
        assertNull(parse(base.replace("Exec=nautilus --new-window %U", "Exec=")))
    }

    @Test fun showInRules() {
        assertNotNull(parse(base, listOf("KDE")))
        val only = base.replace("Terminal=false", "OnlyShowIn=GNOME;Unity;")
        assertNotNull(parse(only, listOf("ubuntu", "GNOME")))
        assertNull(parse(only, listOf("KDE")))
        val not = base.replace("Terminal=false", "NotShowIn=KDE;")
        assertNull(parse(not, listOf("KDE")))
        assertNotNull(parse(not, listOf("XFCE")))
    }

    @Test fun tryExecMustExist() {
        val withTry = base.replace("Terminal=false", "TryExec=nautilus")
        assertNull(parse(withTry, exists = { false }))
        assertNotNull(parse(withTry, exists = { it == "nautilus" }))
    }

    @Test fun localeCandidates() {
        assertEquals(listOf("tr_TR@euro", "tr_TR", "tr@euro", "tr"), DesktopEntryParser.localeCandidates("tr_TR.UTF-8@euro"))
        assertEquals(listOf("en_US", "en"), DesktopEntryParser.localeCandidates("en_US.UTF-8"))
        assertEquals(emptyList<String>(), DesktopEntryParser.localeCandidates("C"))
    }

    @Test fun listAndStringEscapes() {
        assertEquals(listOf("a;b", "c"), DesktopEntryParser.splitList("a\\;b;c;"))
        assertEquals("a b\nc\\", DesktopEntryParser.unescape("a\\sb\\nc\\\\"))
    }

    @Test fun execExpansion() {
        val app = parse(base)!!.copy(icon = "myicon", name = "Uyg")
        fun args(exec: String) = DesktopEntryParser.execArguments(exec, app)
        assertEquals(listOf("nautilus", "--new-window"), args("nautilus --new-window %U"))
        assertEquals(listOf("prog", "--icon", "myicon", "Uyg"), args("prog %i %c"))
        assertEquals(listOf("prog", "100%"), args("prog 100%%"))
        assertEquals(listOf("sh", "-c", "echo \"hi\" \$HOME"), args("sh -c \"echo \\\"hi\\\" \\\$HOME\""))
        assertEquals(listOf("/opt/My App/bin", "--x"), args("\"/opt/My App/bin\" --x %F"))
        assertEquals(listOf("prog", "/usr/share/applications/app.desktop"), args("prog %k"))
        assertEquals(emptyList<String>(), args("prog \"unterminated"))
    }
}
