package com.liquidglass.desktop

import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.state.HomeApps
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeAppsTest {

    private fun app(id: String, name: String, categories: List<String>, dir: String = "/usr/share/applications") =
        DesktopApp(id, name, null, null, emptyList(), categories, null, "true", false, null, "$dir/$id")

    private val installed = listOf(
        app("firefox.desktop", "Firefox", listOf("Network", "WebBrowser")),
        app("org.gnome.Nautilus.desktop", "Dosyalar", listOf("System", "FileManager")),
        app("org.gnome.Terminal.desktop", "Terminal", listOf("System", "TerminalEmulator")),
        app("org.gnome.Settings.desktop", "Ayarlar", listOf("GNOME", "Settings", "DesktopSettings")),
        app("org.gnome.TextEditor.desktop", "Metin Düzenleyici", listOf("Utility", "TextEditor")),
        app("org.gnome.Calculator.desktop", "Hesap Makinesi", listOf("Utility", "Calculator")),
        app("gimp.desktop", "GIMP", listOf("Graphics")),
        app("com.spotify.Client.desktop", "Spotify", listOf("AudioVideo"), "/var/lib/flatpak/exports/share/applications"),
        app("code.desktop", "VS Code", listOf("Development", "IDE", "TextEditor"), "/home/me/.local/share/applications"),
    )

    @Test
    fun startsWithFiveSystemApps() {
        val ids = HomeApps.starting(installed)
        assertEquals(LauncherSettings.STARTING_HOME_APPS, ids.size)
        assertEquals(
            listOf("firefox.desktop", "org.gnome.Nautilus.desktop", "org.gnome.Terminal.desktop", "org.gnome.Settings.desktop", "org.gnome.TextEditor.desktop"),
            ids,
        )
    }

    @Test
    fun neverPicksFlatpakSnapOrUserApps() {
        val ids = HomeApps.starting(installed.filter { "Browser" !in it.categories.joinToString() } + installed.takeLast(2))
        val byId = installed.associateBy { it.id }
        assertTrue(ids.all { HomeApps.isSystemApp(byId.getValue(it)) })
        assertTrue("com.spotify.Client.desktop" !in ids && "code.desktop" !in ids)
    }

    @Test
    fun fewSystemAppsGiveAShorterHomePage() {
        val ids = HomeApps.starting(installed.takeLast(2) + installed[0])
        assertEquals(listOf("firefox.desktop"), ids)
    }

    @Test
    fun olderSettingsFilesHaveNoHomeAppsYet() {
        // Null means "pick the starting apps on the next scan", so upgrades get the trimmed page.
        assertEquals(null, LauncherSettings().homeApps)
        assertEquals(listOf("a", "b"), LauncherSettings(homeApps = listOf("a", "b", "a")).sanitized().homeApps)
    }
}
