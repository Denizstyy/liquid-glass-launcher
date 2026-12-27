package com.liquidglass.desktop.system

import java.io.File
import java.io.IOException

/** Whether the user turned animations off for the whole desktop (GNOME, Plasma or GTK settings). */
class SystemMotion(
    private val shell: Shell = Shell.System,
    private val configHome: File = File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config")),
    private val desktop: String = System.getenv("XDG_CURRENT_DESKTOP").orEmpty(),
) {
    fun isOff(): Boolean {
        if ("KDE" in desktop.split(':')) return value("kdeglobals", "AnimationDurationFactor")?.toDoubleOrNull() == 0.0
        if (shell.has("gsettings") && shell.run(listOf("gsettings", "get", "org.gnome.desktop.interface", "enable-animations"))?.trim() == "false") return true
        return listOf("gtk-4.0/settings.ini", "gtk-3.0/settings.ini").any { value(it, "gtk-enable-animations") in listOf("0", "false") }
    }

    private fun value(file: String, key: String): String? = try {
        File(configHome, file).takeIf { it.isFile }?.useLines { lines ->
            lines.map { it.split('=', limit = 2) }.firstOrNull { it.size == 2 && it[0].trim() == key }?.get(1)?.trim()?.lowercase()
        }
    } catch (e: IOException) {
        null
    }
}
