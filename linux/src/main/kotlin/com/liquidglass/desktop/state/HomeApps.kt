package com.liquidglass.desktop.state

import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings

/** Picks the apps a fresh home page starts with. */
object HomeApps {

    /** Where the distribution's own packages put their launchers. */
    private val SYSTEM_DIRS = listOf("/usr/share/applications/", "/usr/local/share/applications/")

    /**
     * Roles in the order they fill the home page: browser, files, terminal, settings, editor,
     * then the software centre and calculator if one of those is missing.
     */
    private val ROLES: List<(DesktopApp) -> Boolean> = listOf(
        { "WebBrowser" in it.categories },
        { "FileManager" in it.categories },
        { "TerminalEmulator" in it.categories },
        { it.isSettingsCenter() },
        { "TextEditor" in it.categories },
        { "PackageManager" in it.categories },
        { "Calculator" in it.categories },
        { "Monitor" in it.categories },
    )

    /** System-wide installs, not Flatpak, Snap or apps the user added under their home. */
    fun isSystemApp(app: DesktopApp): Boolean = SYSTEM_DIRS.any { app.filePath.startsWith(it) }

    fun starting(apps: List<DesktopApp>, count: Int = LauncherSettings.STARTING_HOME_APPS): List<String> {
        val system = apps.filter(::isSystemApp)
        val chosen = LinkedHashSet<String>()
        for (role in ROLES) {
            if (chosen.size >= count) break
            system.filter(role).sortedBy { it.name.lowercase() }.firstOrNull { it.id !in chosen }?.let { chosen += it.id }
        }
        if (chosen.size < count) {
            // Few recognised roles: top up with other system tools, then anything system-wide.
            val rest = system
                .filter { it.id !in chosen }
                .sortedWith(compareBy<DesktopApp> { if (it.categories.any { c -> c == "System" || c == "Utility" }) 0 else 1 }.thenBy { it.name.lowercase() })
            for (app in rest) {
                if (chosen.size >= count) break
                chosen += app.id
            }
        }
        return chosen.toList()
    }

    private fun DesktopApp.isSettingsCenter(): Boolean {
        val id = id.lowercase()
        return id.contains("control-center") || id.contains("systemsettings") || id.contains("settings-manager") ||
            id.contains("cinnamon-settings") || id.contains("mate-control") || id.contains("lxqt-config") ||
            ("Settings" in categories && "DesktopSettings" in categories)
    }
}
