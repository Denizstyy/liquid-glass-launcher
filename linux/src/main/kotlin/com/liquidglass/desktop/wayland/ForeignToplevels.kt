package com.liquidglass.desktop.wayland

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One window as the compositor reports it through wlr-foreign-toplevel-management. */
data class Toplevel(
    val id: Long,
    val title: String,
    val appId: String,
    val maximized: Boolean,
    val minimized: Boolean,
    val activated: Boolean,
    val fullscreen: Boolean,
)

/**
 * Lists and controls the windows of a wlroots-style Wayland compositor (labwc, sway, Wayfire,
 * Hyprland, river) through `zwlr_foreign_toplevel_manager_v1`. Events are read on a daemon
 * thread; [onChange] runs there after every completed update.
 */
class ForeignToplevels private constructor(
    private val conn: WaylandConnection,
    private val onChange: () -> Unit,
) : AutoCloseable {

    private class Pending(var title: String = "", var appId: String = "", var states: Set<Int> = emptySet())

    private val lock = Any()
    private val pending = HashMap<Long, Pending>()
    private val published = LinkedHashMap<Long, Toplevel>()
    private var manager = 0L
    private var seat = 0L
    @Volatile private var running = true

    /** Current windows in the order the compositor announced them. */
    fun toplevels(): List<Toplevel> = synchronized(lock) { published.values.toList() }

    fun activate(id: Long) = request(id, 4, WaylandConnection.Request().obj(seat), needsSeat = true)
    fun minimize(id: Long) = request(id, 2)
    fun unminimize(id: Long) = request(id, 3)
    fun close(id: Long) = request(id, 5)

    private fun request(id: Long, opcode: Int, args: WaylandConnection.Request = WaylandConnection.Request(), needsSeat: Boolean = false) {
        if (needsSeat && seat == 0L) return
        if (synchronized(lock) { id !in published }) return
        try {
            conn.send(id, opcode, args)
        } catch (e: IOException) {
            running = false
        }
    }

    private fun handleManager(opcode: Int, args: WaylandConnection.Args) {
        when (opcode) {
            0 -> { // toplevel(new_id handle)
                val handle = args.newId()
                synchronized(lock) { pending[handle] = Pending() }
                conn.adopt(handle) { op, a -> handleToplevel(handle, op, a) }
            }
            1 -> { // finished
                synchronized(lock) { published.clear() }
                onChange()
            }
        }
    }

    private fun handleToplevel(id: Long, opcode: Int, args: WaylandConnection.Args) {
        var changed = false
        synchronized(lock) {
            val p = pending.getOrPut(id) { Pending() }
            when (opcode) {
                0 -> p.title = args.string().orEmpty()
                1 -> p.appId = args.string().orEmpty()
                4 -> p.states = parseStates(args.array())
                5 -> { // done
                    published[id] = Toplevel(
                        id = id,
                        title = p.title,
                        appId = p.appId,
                        maximized = STATE_MAXIMIZED in p.states,
                        minimized = STATE_MINIMIZED in p.states,
                        activated = STATE_ACTIVATED in p.states,
                        fullscreen = STATE_FULLSCREEN in p.states,
                    )
                    changed = true
                }
                6 -> { // closed
                    pending.remove(id)
                    published.remove(id)
                    changed = true
                }
                // 2/3 output_enter/leave and 7 parent are not needed by the panel.
            }
        }
        if (opcode == 6) {
            // The handle is inert now; destroying it lets the compositor free it.
            try {
                conn.send(id, 7)
            } catch (e: IOException) {
                running = false
            }
            conn.forget(id)
        }
        if (changed) onChange()
    }

    private fun readLoop() {
        try {
            while (running) {
                conn.dispatchOne()
                conn.error?.let { throw IOException(it) }
            }
        } catch (e: IOException) {
            if (running) System.err.println("Wayland pencere listesi durdu: ${e.message}")
        } finally {
            running = false
            synchronized(lock) { published.clear() }
            onChange()
        }
    }

    val isAlive: Boolean get() = running

    override fun close() {
        running = false
        conn.close()
    }

    companion object {
        const val MANAGER = "zwlr_foreign_toplevel_manager_v1"
        private const val STATE_MAXIMIZED = 0
        private const val STATE_MINIMIZED = 1
        private const val STATE_ACTIVATED = 2
        private const val STATE_FULLSCREEN = 3

        /** The state array is a list of native-endian uint32 values. */
        fun parseStates(bytes: ByteArray): Set<Int> {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
            val out = HashSet<Int>()
            while (buf.remaining() >= 4) out += buf.int
            return out
        }

        /**
         * Connects to the compositor and starts tracking windows. Null outside Wayland or when
         * the compositor does not offer the protocol (GNOME, KDE Plasma).
         */
        fun connect(onChange: () -> Unit, env: Map<String, String> = System.getenv()): ForeignToplevels? {
            val conn = WaylandConnection.connect(env) ?: return null
            return try {
                var managerGlobal: Pair<Long, Int>? = null
                var seatGlobal: Pair<Long, Int>? = null
                val registry = conn.registry({ name, iface, version ->
                    when (iface) {
                        MANAGER -> managerGlobal = name to version
                        "wl_seat" -> if (seatGlobal == null) seatGlobal = name to version
                    }
                })
                conn.roundtrip()
                val (mName, mVersion) = managerGlobal ?: run {
                    conn.close()
                    return null
                }
                val tracker = ForeignToplevels(conn, onChange)
                seatGlobal?.let { (name, _) -> tracker.seat = conn.bind(registry, name, "wl_seat", 1, null) }
                tracker.manager = conn.bind(registry, mName, MANAGER, minOf(mVersion, 3)) { op, a -> tracker.handleManager(op, a) }
                // Collect the initial window list before handing the tracker out.
                conn.roundtrip()
                Thread(tracker::readLoop, "lgl-wayland").apply { isDaemon = true }.start()
                tracker
            } catch (e: IOException) {
                conn.close()
                null
            }
        }
    }
}
