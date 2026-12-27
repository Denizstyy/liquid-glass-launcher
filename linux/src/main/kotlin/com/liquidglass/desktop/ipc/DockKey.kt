package com.liquidglass.desktop.ipc

/**
 * A dock shortcut of the Wayland session: Super+[number], with [newWindow] when Shift is held, or
 * Super+Q, which has no number and shows them on the icons. The session script sends the same text
 * itself, because starting this program for every key press would be slow.
 */
data class DockKey(val number: Int?, val newWindow: Boolean = false) {
    val wire: String get() = if (number == null) "DOCK" else "DOCK $number" + if (newWindow) " NEW" else ""

    companion object {
        private val WIRE = Regex("DOCK(?: ([1-9])( NEW)?)?")

        fun fromWire(text: String): DockKey? = WIRE.matchEntire(text.trim())?.let {
            DockKey(it.groupValues[1].toIntOrNull(), it.groupValues[2].isNotEmpty())
        }

        /** `--dock`, `--dock 3` or `--dock 3 new`. */
        fun fromArgs(args: Array<String>): DockKey? {
            val at = args.indexOf("--dock")
            return if (at < 0) null else fromWire(("DOCK " + args.drop(at + 1).joinToString(" ").uppercase(java.util.Locale.ROOT)).trim())
        }
    }
}
