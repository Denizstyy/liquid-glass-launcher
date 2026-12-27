package com.liquidglass.desktop.tray

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.dbus.Variant

/** One line of a tray icon's menu; the root holds the lines in [children]. */
@Immutable
data class TrayMenuEntry(
    val id: Int,
    val label: String = "",
    val separator: Boolean = false,
    val enabled: Boolean = true,
    val toggle: Toggle = Toggle.NONE,
    val checked: Boolean = false,
    val danger: Boolean = false,
    val icon: TrayPicture? = null,
    /** Opens [children]; they can be empty until the application is told about the submenu. */
    val submenu: Boolean = false,
    val children: List<TrayMenuEntry> = emptyList(),
) {
    enum class Toggle { NONE, CHECK, RADIO }

    /** The submenu reached through the ids in [path], or null when the menu changed meanwhile. */
    fun at(path: List<Int>): TrayMenuEntry? = path.fold(this as TrayMenuEntry?) { entry, id -> entry?.children?.firstOrNull { it.id == id } }
}

/**
 * Reads the `(ia{sv}av)` layout of com.canonical.dbusmenu. Values of the wrong type count as
 * missing. [icon] turns an entry's icon-name and icon-data into a picture.
 */
fun parseMenuLayout(layout: Any?, icon: (name: String?, data: ByteArray?) -> TrayPicture?): TrayMenuEntry {
    val node = layout as? List<*>
    val props = node?.getOrNull(1) as? Map<*, *> ?: emptyMap<Any, Any>()
    fun value(key: String): Any? = (props[key] as? Variant)?.value

    val children = (node?.getOrNull(2) as? List<*>).orEmpty()
        .filter { child -> (((child as? Variant)?.value as? List<*>)?.getOrNull(1) as? Map<*, *>)?.get("visible") != Variant("b", false) }
        .map { parseMenuLayout((it as? Variant)?.value, icon) }
    return TrayMenuEntry(
        id = node?.getOrNull(0) as? Int ?: 0,
        label = withoutMnemonic(value("label") as? String ?: ""),
        separator = value("type") == "separator",
        enabled = value("enabled") != false,
        toggle = when (value("toggle-type")) {
            "checkmark" -> TrayMenuEntry.Toggle.CHECK
            "radio" -> TrayMenuEntry.Toggle.RADIO
            else -> TrayMenuEntry.Toggle.NONE
        },
        checked = value("toggle-state") == 1,
        danger = value("disposition") == "alert",
        icon = icon(value("icon-name") as? String, value("icon-data") as? ByteArray),
        submenu = value("children-display") == "submenu",
        children = tidySeparators(children),
    )
}

/** "_Aç" is Aç with A as its access key; "__" is a real underscore. */
private fun withoutMnemonic(label: String): String = label.replace(Regex("_(.?)"), "$1")

/** Hidden entries leave separators at the ends or side by side. */
private fun tidySeparators(entries: List<TrayMenuEntry>): List<TrayMenuEntry> {
    val out = ArrayList<TrayMenuEntry>()
    for (entry in entries) if (!entry.separator || out.lastOrNull()?.separator == false) out += entry
    if (out.lastOrNull()?.separator == true) out.removeLast()
    return out
}
