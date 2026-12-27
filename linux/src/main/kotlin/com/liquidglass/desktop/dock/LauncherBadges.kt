package com.liquidglass.desktop.dock

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.dbus.DBusConnection
import com.liquidglass.desktop.dbus.DBusException
import com.liquidglass.desktop.dbus.DBusMessage
import com.liquidglass.desktop.dbus.Variant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What an application asks to be shown on its icon. */
@Immutable
data class DockBadge(val count: Long? = null, /** 0..1 */ val progress: Float? = null, val urgent: Boolean = false)

/** Counters and progress bars that applications announce with Unity's launcher API over D-Bus. */
class LauncherBadges(private val connect: suspend () -> DBusConnection? = { DBusConnection.open() }) {

    private data class Entry(val sender: String?, val values: Map<String, Any?>)

    private val entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    private val _badges = MutableStateFlow<Map<String, DockBadge>>(emptyMap())

    /** By desktop file id, e.g. "firefox.desktop". */
    val badges: StateFlow<Map<String, DockBadge>> = _badges.asStateFlow()

    suspend fun start() {
        try {
            val bus = connect() ?: return
            bus.onSignal(::onSignal)
            bus.match("type='signal',interface='$INTERFACE',member='Update'")
            bus.match("type='signal',sender='${DBusConnection.BUS}',interface='${DBusConnection.BUS}',member='NameOwnerChanged'")
        } catch (e: DBusException) {
            // No session bus: icons simply stay without counters.
        }
    }

    internal fun onSignal(message: DBusMessage) {
        if (message.interfaceName == INTERFACE && message.member == "Update") {
            val id = (message.body.getOrNull(0) as? String)?.removePrefix("application://")?.takeIf { it.isNotEmpty() } ?: return
            val changed = (message.body.getOrNull(1) as? Map<*, *>).orEmpty().entries.associate { (k, v) -> k.toString() to (v as? Variant)?.value }
            publish { it + (id to Entry(message.sender, it[id]?.values.orEmpty() + changed)) }
        } else if (message.interfaceName == DBusConnection.BUS && message.member == "NameOwnerChanged" && message.body.getOrNull(2) == "") {
            // The application is gone, and with it what it was counting.
            val gone = message.body.getOrNull(0)
            if (entries.value.values.any { it.sender == gone }) publish { all -> all.filterValues { it.sender != gone } }
        }
    }

    private fun publish(change: (Map<String, Entry>) -> Map<String, Entry>) {
        entries.update(change)
        _badges.value = entries.value.mapValues { (_, e) -> badge(e.values) }.filterValues { it != DockBadge() }
    }

    companion object {
        private const val INTERFACE = "com.canonical.Unity.LauncherEntry"

        private fun badge(v: Map<String, Any?>) = DockBadge(
            count = (v["count"] as? Number)?.toLong()?.takeIf { v["count-visible"] == true },
            progress = (v["progress"] as? Number)?.toFloat()?.takeIf { v["progress-visible"] == true && it.isFinite() }?.coerceIn(0f, 1f),
            urgent = v["urgent"] == true,
        )

        /** Fits on the corner of an icon. */
        fun text(count: Long): String = if (count > 99) "99+" else count.toString()
    }
}
