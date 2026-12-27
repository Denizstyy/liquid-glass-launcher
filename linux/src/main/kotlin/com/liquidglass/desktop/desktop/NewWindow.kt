package com.liquidglass.desktop.desktop

/** Finds the "new window" entry among a .desktop file's `[Desktop Action …]` groups. */
object NewWindow {
    private val IDS = setOf("newwindow", "windownew", "newemptywindow")

    /** The action's Exec, or null when the application has no such action. */
    fun exec(text: String): String? {
        var wanted = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("[")) {
                val id = line.removePrefix("[Desktop Action ").removeSuffix("]")
                wanted = id.length < line.length - 1 && id.lowercase().filter { it.isLetter() } in IDS
            } else if (wanted && line.startsWith("Exec") && line.substringBefore('=').trim() == "Exec") {
                return DesktopEntryParser.unescape(line.substringAfter('=').trim()).ifEmpty { null }
            }
        }
        return null
    }
}
