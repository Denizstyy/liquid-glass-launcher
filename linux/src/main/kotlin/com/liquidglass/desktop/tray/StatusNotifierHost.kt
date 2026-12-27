package com.liquidglass.desktop.tray

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.dbus.DBusConnection
import com.liquidglass.desktop.dbus.DBusException
import com.liquidglass.desktop.dbus.DBusMessage
import com.liquidglass.desktop.dbus.DBusNames
import com.liquidglass.desktop.dbus.Variant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A tray icon as the panel draws it. */
@Immutable
data class TrayItem(
    val key: String,
    val title: String,
    val icon: TrayPicture?,
    val attention: Boolean = false,
    val hasMenu: Boolean = false,
    /** The application wants its menu on a left click too. */
    val menuOnly: Boolean = false,
)

/** The tray icons of running applications, and what the panel can do with them. */
interface TrayService {
    val items: StateFlow<List<TrayItem>>

    /** Keys of the items whose menu changed. */
    val menuChanges: SharedFlow<String>

    fun start(scope: CoroutineScope): Job

    /** Left click at a screen position; false when the application does not take it. */
    suspend fun activate(key: String, x: Int, y: Int): Boolean

    /** Middle click. */
    suspend fun secondaryActivate(key: String, x: Int, y: Int)

    /** Asks the application to show a menu of its own. */
    suspend fun contextMenu(key: String, x: Int, y: Int)

    /**
     * The whole menu of [key], or null when it has none. [opening] is the submenu about to be
     * shown (0 is the menu itself); null only reads it again.
     */
    suspend fun menu(key: String, opening: Int? = 0): TrayMenuEntry?

    suspend fun menuClicked(key: String, entry: Int)
}

/**
 * Shows the StatusNotifierItem icons of the session. When no other program lists them, it runs
 * the [StatusNotifierWatcher] too, and takes over if that program ends. Works the same under X11
 * and Wayland, as everything goes over D-Bus; without a session bus there are simply no icons.
 */
class StatusNotifierHost(
    private val icons: TrayIcons,
    private val connect: suspend () -> DBusConnection? = { DBusConnection.open() },
) : TrayService {
    private val _items = MutableStateFlow<List<TrayItem>>(emptyList())
    override val items: StateFlow<List<TrayItem>> = _items.asStateFlow()

    private val _menuChanges = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val menuChanges: SharedFlow<String> = _menuChanges.asSharedFlow()

    private class Entry(val address: ItemAddress) {
        val key = address.toString()

        /** The connection behind the address; signals come from it. */
        @Volatile var owner: String? = null
        @Volatile var menuPath: String? = null
        @Volatile var item: TrayItem? = null
        val dirty = Channel<Unit>(Channel.CONFLATED)
        var worker: Job? = null
    }

    @Volatile private var bus: DBusConnection? = null

    /** In the order they appeared; guarded by itself. */
    private val entries = LinkedHashMap<String, Entry>()

    override fun start(scope: CoroutineScope): Job = scope.launch(Dispatchers.IO) {
        val connection = connect() ?: return@launch
        try {
            coroutineScope {
                val session = this
                val signals = Channel<DBusMessage?>(Channel.UNLIMITED)
                connection.onSignal { signals.trySend(it) }
                connection.onClosed { signals.trySend(null) }
                bus = connection
                val watcher = StatusNotifierWatcher(connection)
                for (rule in RULES) connection.match(rule)
                connection.call(DBusConnection.BUS, DBusConnection.BUS_PATH, DBusConnection.BUS, "RequestName", "su", HOST_NAME, 4)
                watcher.acquire()
                attach(session, connection)
                for (signal in signals) {
                    if (signal == null) break
                    handle(session, connection, watcher, signal)
                }
                synchronized(entries) { entries.values.forEach { it.worker?.cancel() } }
            }
        } catch (e: DBusException) {
            System.err.println("Uyarı: sistem tepsisi durdu: ${e.message}")
        } finally {
            bus = null
            connection.close()
            synchronized(entries) { entries.clear() }
            _items.value = emptyList()
        }
    }

    private suspend fun handle(scope: CoroutineScope, bus: DBusConnection, watcher: StatusNotifierWatcher, signal: DBusMessage) {
        val first = signal.body.firstOrNull()
        when {
            signal.isNameChange() -> {
                val (name, _, owner) = signal.body.map { it as String }
                if (name == StatusNotifierWatcher.NAME) {
                    // The program that listed the icons ended: applications register again with the next one.
                    if (owner.isEmpty()) watcher.acquire() else attach(scope, bus)
                }
                if (owner.isEmpty()) snapshot().filter { it.address.service == name || it.owner == name }.forEach(::remove)
            }
            signal.interfaceName == StatusNotifierWatcher.NAME && first is String -> {
                val address = ItemAddress.parse(first, signal.sender) ?: return
                if (signal.member == "StatusNotifierItemRegistered") add(scope, bus, address)
                if (signal.member == "StatusNotifierItemUnregistered") synchronized(entries) { entries[address.toString()] }?.let(::remove)
            }
            signal.interfaceName == ITEM -> snapshot().filter { it.address.path == signal.path && it.sent(signal) }.forEach { it.dirty.trySend(Unit) }
            signal.interfaceName == MENU -> snapshot().filter { it.menuPath == signal.path && it.sent(signal) }.forEach { _menuChanges.tryEmit(it.key) }
        }
    }

    private fun Entry.sent(signal: DBusMessage) = signal.sender == owner || signal.sender == address.service

    private fun snapshot(): List<Entry> = synchronized(entries) { entries.values.toList() }

    /** Introduces this panel to the watcher and takes over its list. */
    private suspend fun attach(scope: CoroutineScope, bus: DBusConnection) {
        val listed = try {
            bus.call(StatusNotifierWatcher.NAME, StatusNotifierWatcher.PATH, StatusNotifierWatcher.NAME, "RegisterStatusNotifierHost", "s", HOST_NAME)
            val value = bus.call(StatusNotifierWatcher.NAME, StatusNotifierWatcher.PATH, PROPERTIES, "Get", "ss", StatusNotifierWatcher.NAME, "RegisteredStatusNotifierItems").firstOrNull()
            ((value as? Variant)?.value as? List<*>).orEmpty().mapNotNull { (it as? String)?.let { text -> ItemAddress.parse(text, null) } }
        } catch (e: DBusException) {
            // It ended in between; its NameOwnerChanged is on the way.
            return
        }
        snapshot().filter { it.address !in listed }.forEach(::remove)
        listed.forEach { add(scope, bus, it) }
    }

    private fun add(scope: CoroutineScope, bus: DBusConnection, address: ItemAddress) {
        val entry = Entry(address)
        synchronized(entries) { if (entries.putIfAbsent(entry.key, entry) != null) return }
        entry.dirty.trySend(Unit)
        entry.worker = scope.launch {
            // One reading at a time; signals meanwhile add up to one more.
            for (change in entry.dirty) {
                if (!read(bus, entry)) {
                    remove(entry)
                    break
                }
                publish()
                delay(READ_GAP_MS)
            }
        }
    }

    private fun remove(entry: Entry) {
        synchronized(entries) { entries.remove(entry.key, entry) }
        publish()
        entry.worker?.cancel()
    }

    private fun publish() = synchronized(entries) { _items.value = entries.values.mapNotNull { it.item } }

    /** False when there is no icon at the address, also not after a moment (some register too early). */
    private suspend fun read(bus: DBusConnection, entry: Entry): Boolean {
        var busy = false
        repeat(3) { attempt ->
            if (attempt > 0) delay(500)
            try {
                if (entry.owner == null) {
                    entry.owner = bus.call(DBusConnection.BUS, DBusConnection.BUS_PATH, DBusConnection.BUS, "GetNameOwner", "s", entry.address.service).firstOrNull() as? String
                }
                val answer = bus.call(entry.address.service, entry.address.path, PROPERTIES, "GetAll", "s", ITEM).firstOrNull() as? Map<*, *>
                if (!answer.isNullOrEmpty()) {
                    entry.menuPath = menuPath(answer)
                    entry.item = toItem(entry, answer)
                    return true
                }
            } catch (e: DBusException) {
                // A busy application keeps the icon it has; its next signal reads it again.
                busy = e.error == NO_REPLY
            }
        }
        return busy
    }

    private fun menuPath(props: Map<*, *>): String? =
        ((props["Menu"] as? Variant)?.value as? String)?.takeIf { DBusNames.isPath(it) && it != "/" && it != NO_MENU }

    /** Null for a passive icon, which has nothing to tell and is not shown. */
    private fun toItem(entry: Entry, props: Map<*, *>): TrayItem? {
        fun value(key: String): Any? = (props[key] as? Variant)?.value
        fun text(key: String): String? = (value(key) as? String)?.takeIf { it.isNotBlank() }
        val status = text("Status")
        if (status == "Passive") return null
        val attention = status == "NeedsAttention"
        val themePath = text("IconThemePath")

        fun picture(prefix: String): TrayPicture? =
            icons.named(text(prefix + "IconName"), themePath) ?: icons.pixmap(value(prefix + "IconPixmap"))?.let(::TrayPicture)
        val picture = (if (attention) picture("Attention") else null) ?: picture("")
        val toolTip = ((value("ToolTip") as? List<*>)?.getOrNull(2) as? String)?.takeIf { it.isNotBlank() }
        return TrayItem(
            key = entry.key,
            title = text("Title") ?: toolTip ?: text("Id") ?: entry.address.service,
            icon = picture,
            attention = attention,
            hasMenu = entry.menuPath != null,
            menuOnly = value("ItemIsMenu") == true,
        )
    }

    // ---------------------------------------------------------------- actions

    private fun entry(key: String): Entry? = synchronized(entries) { entries[key] }

    private suspend fun click(key: String, member: String, x: Int, y: Int): Boolean {
        val entry = entry(key) ?: return false
        return try {
            bus?.call(entry.address.service, entry.address.path, ITEM, member, "ii", x, y) != null
        } catch (e: DBusException) {
            // A slow application still got the click.
            e.error == NO_REPLY
        }
    }

    override suspend fun activate(key: String, x: Int, y: Int): Boolean = click(key, "Activate", x, y)

    override suspend fun secondaryActivate(key: String, x: Int, y: Int) {
        click(key, "SecondaryActivate", x, y)
    }

    override suspend fun contextMenu(key: String, x: Int, y: Int) {
        click(key, "ContextMenu", x, y)
    }

    override suspend fun menu(key: String, opening: Int?): TrayMenuEntry? {
        val entry = entry(key) ?: return null
        val path = entry.menuPath ?: return null
        val bus = bus ?: return null
        try {
            // Lets the application fill the menu first; not every one answers.
            if (opening != null) bus.call(entry.address.service, path, MENU, "AboutToShow", "i", opening, timeoutMs = 1_000)
        } catch (e: DBusException) {
            // The layout below is what counts.
        }
        return try {
            val layout = bus.call(entry.address.service, path, MENU, "GetLayout", "iias", 0, -1, emptyList<String>(), timeoutMs = 3_000)
            parseMenuLayout(layout.getOrNull(1)) { name, data -> icons.encoded(data)?.let(::TrayPicture) ?: icons.named(name, null) }
        } catch (e: DBusException) {
            null
        }
    }

    override suspend fun menuClicked(key: String, entry: Int) {
        val target = entry(key) ?: return
        val path = target.menuPath ?: return
        try {
            bus?.call(target.address.service, path, MENU, "Event", "isvu", entry, "clicked", Variant("i", 0), System.currentTimeMillis() / 1000)
        } catch (e: DBusException) {
            // Entries that quit the application often end it before it answers.
        }
    }

    private companion object {
        const val ITEM = "org.kde.StatusNotifierItem"
        const val MENU = "com.canonical.dbusmenu"
        const val PROPERTIES = "org.freedesktop.DBus.Properties"

        const val NO_REPLY = "org.freedesktop.DBus.Error.NoReply"

        /** What libraries put in Menu for "none". */
        const val NO_MENU = "/NO_DBUSMENU"
        const val READ_GAP_MS = 50L
        val HOST_NAME = "org.kde.StatusNotifierHost-${ProcessHandle.current().pid()}"
        val RULES = listOf(
            StatusNotifierWatcher.NAME_CHANGES,
            "type='signal',interface='${StatusNotifierWatcher.NAME}'",
            "type='signal',interface='$ITEM'",
            "type='signal',interface='$MENU'",
        )
    }
}
