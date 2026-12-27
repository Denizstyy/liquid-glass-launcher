package com.liquidglass.desktop.dock

import com.liquidglass.desktop.model.DockPosition
import com.liquidglass.desktop.system.Shell
import java.io.File
import java.io.IOException

/**
 * labwc keeps maximised windows clear of the dock through a margin in its configuration, which
 * the session script writes. Only a file the script still owns is changed.
 */
class LabwcMargin(
    private val env: Map<String, String> = System.getenv(),
    private val shell: Shell = Shell.System,
    home: String = System.getProperty("user.home"),
) {
    private val file = File(env["XDG_CONFIG_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.config", "liquid-glass/labwc/rc.xml")

    /** Leaves [size] pixels free at [position], or none. */
    fun set(position: DockPosition, size: Int) {
        if (env["LABWC_PID"].isNullOrBlank()) return
        try {
            val before = file.readText()
            val after = apply(before, position, size) ?: return
            if (after == before) return
            file.writeText(after)
            shell.run(listOf("labwc", "--reconfigure"))
        } catch (e: IOException) {
            // A read-only or missing file: the margin stays as it is.
        }
    }

    companion object {
        private const val MARKER = "liquid-glass: generated"
        private val MARGIN = Regex("<margin [^>]*/>")

        fun apply(xml: String, position: DockPosition, size: Int): String? {
            if (MARKER !in xml || !MARGIN.containsMatchIn(xml)) return null
            val side = when (position) {
                DockPosition.BOTTOM -> "bottom"
                DockPosition.LEFT -> "left"
                DockPosition.RIGHT -> "right"
            }
            return MARGIN.replaceFirst(xml, "<margin $side=\"$size\" />")
        }
    }
}
