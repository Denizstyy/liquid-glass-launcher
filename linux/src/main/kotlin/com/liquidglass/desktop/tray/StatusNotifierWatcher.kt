package com.liquidglass.desktop.tray

import com.liquidglass.desktop.dbus.DBusConnection
import com.liquidglass.desktop.dbus.DBusMessage
import com.liquidglass.desktop.dbus.DBusNames
import com.liquidglass.desktop.dbus.DBusReply
import com.liquidglass.desktop.dbus.Variant

/** Where a tray icon lives: a bus name and the object on it. */
data class ItemAddress(val service: String, val path: String) {
    override fun toString() = service + path

    companion object {
        const val DEFAULT_PATH = "/StatusNotifierItem"

        /**
         * What applications register: a bus name (KDE, Qt), only a path on the caller's own
         * connection (libappindicator), or both, as watchers list them. Null when malformed.
         */
        fun parse(text: String, sender: String?): ItemAddress? {
            val slash = text.indexOf('/')
            val service = if (slash < 0) text else text.substring(0, slash).ifEmpty { sender.orEmpty() }
            val path = if (slash < 0) DEFAULT_PATH else text.substring(slash)
            return if (DBusNames.isBusName(service) && DBusNames.isPath(path)) ItemAddress(service, path) else null
        }
    }
}

/**
 * The session's list of tray icons, `org.kde.StatusNotifierWatcher`: applications add themselves
 * here. Only one program can be it; [acquire] leaves a running one alone.
 */
class StatusNotifierWatcher(private val bus: DBusConnection) {
    private val items = LinkedHashSet<ItemAddress>()
    private val hosts = LinkedHashSet<String>()

    init {
        bus.export(PATH, ::answer)
        bus.onSignal { if (it.isNameChange() && it.body[2] == "") nameGone(it.body[0] as String) }
    }

    /** Becomes the watcher unless another program is; true when this one is it now. */
    suspend fun acquire(): Boolean {
        bus.match(NAME_CHANGES)
        val result = bus.call(DBusConnection.BUS, DBusConnection.BUS_PATH, DBusConnection.BUS, "RequestName", "su", NAME, DO_NOT_QUEUE).first()
        return result == PRIMARY_OWNER || result == ALREADY_OWNER
    }

    private fun answer(call: DBusMessage): DBusReply = when (call.member) {
        "RegisterStatusNotifierItem" -> {
            val item = ItemAddress.parse(call.body[0] as String, call.sender)
            if (item == null) {
                DBusReply.Error("org.freedesktop.DBus.Error.InvalidArgs", "Geçersiz simge adresi")
            } else {
                if (synchronized(items) { items.add(item) }) signal("StatusNotifierItemRegistered", item.toString())
                DBusReply.Ok()
            }
        }
        "RegisterStatusNotifierHost" -> {
            synchronized(items) { hosts += call.body[0] as String }
            signal("StatusNotifierHostRegistered")
            DBusReply.Ok()
        }
        "Get" -> properties()[call.body[1]]?.let { DBusReply.Ok("v", it) }
            ?: DBusReply.Error("org.freedesktop.DBus.Error.UnknownProperty", "Özellik yok: ${call.body[1]}")
        "GetAll" -> DBusReply.Ok("a{sv}", properties())
        "Introspect" -> DBusReply.Ok("s", INTROSPECTION)
        else -> DBusReply.Error("org.freedesktop.DBus.Error.UnknownMethod", "Yöntem yok: ${call.member}")
    }

    private fun properties(): Map<String, Variant> = synchronized(items) {
        mapOf(
            "RegisteredStatusNotifierItems" to Variant("as", items.map { it.toString() }),
            "IsStatusNotifierHostRegistered" to Variant("b", hosts.isNotEmpty()),
            "ProtocolVersion" to Variant("i", 0),
        )
    }

    private fun nameGone(name: String) {
        val gone = synchronized(items) {
            hosts -= name
            items.filter { it.service == name }.also { items.removeAll(it.toSet()) }
        }
        gone.forEach { signal("StatusNotifierItemUnregistered", it.toString()) }
    }

    private fun signal(member: String, item: String? = null) {
        if (item == null) bus.emit(PATH, NAME, member) else bus.emit(PATH, NAME, member, "s", item)
    }

    companion object {
        const val NAME = "org.kde.StatusNotifierWatcher"
        const val PATH = "/StatusNotifierWatcher"
        internal const val NAME_CHANGES = "type='signal',sender='org.freedesktop.DBus',interface='org.freedesktop.DBus',member='NameOwnerChanged'"
        private const val DO_NOT_QUEUE = 4
        private const val PRIMARY_OWNER = 1L
        private const val ALREADY_OWNER = 4L

        private val INTROSPECTION = """
            <!DOCTYPE node PUBLIC "-//freedesktop//DTD D-BUS Object Introspection 1.0//EN" "http://www.freedesktop.org/standards/dbus/1.0/introspect.dtd">
            <node>
              <interface name="$NAME">
                <method name="RegisterStatusNotifierItem"><arg name="service" type="s" direction="in"/></method>
                <method name="RegisterStatusNotifierHost"><arg name="service" type="s" direction="in"/></method>
                <property name="RegisteredStatusNotifierItems" type="as" access="read"/>
                <property name="IsStatusNotifierHostRegistered" type="b" access="read"/>
                <property name="ProtocolVersion" type="i" access="read"/>
                <signal name="StatusNotifierItemRegistered"><arg type="s"/></signal>
                <signal name="StatusNotifierItemUnregistered"><arg type="s"/></signal>
                <signal name="StatusNotifierHostRegistered"/>
              </interface>
              <interface name="org.freedesktop.DBus.Properties">
                <method name="Get"><arg type="s" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="out"/></method>
                <method name="GetAll"><arg type="s" direction="in"/><arg type="a{sv}" direction="out"/></method>
              </interface>
              <interface name="org.freedesktop.DBus.Introspectable">
                <method name="Introspect"><arg type="s" direction="out"/></method>
              </interface>
            </node>
        """.trimIndent()
    }
}

/** NameOwnerChanged(name, old owner, new owner), sent by the bus itself. */
internal fun DBusMessage.isNameChange(): Boolean = member == "NameOwnerChanged" && sender == DBusConnection.BUS && signature == "sss"
