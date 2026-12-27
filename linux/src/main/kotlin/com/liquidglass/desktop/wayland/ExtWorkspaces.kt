package com.liquidglass.desktop.wayland

import java.io.IOException

/** One virtual desktop as the compositor reports it through ext-workspace-v1. */
data class Workspace(val id: Long, val name: String, val active: Boolean)

/**
 * Lists and switches virtual desktops through `ext_workspace_manager_v1` (labwc 0.8.3 and later).
 * It has its own connection, so the window list does not depend on it. Events are read on a
 * daemon thread; [onChange] runs there after every completed update.
 */
class ExtWorkspaces private constructor(
    private val conn: WaylandConnection,
    private val onChange: () -> Unit,
) : AutoCloseable {

    private class Pending(var name: String = "", var state: Long = 0)

    private val lock = Any()
    private val pending = LinkedHashMap<Long, Pending>()
    private var published = emptyList<Workspace>()
    private var manager = 0L
    @Volatile private var running = true

    /** Current desktops in the order the compositor announced them, without its hidden ones. */
    fun workspaces(): List<Workspace> = synchronized(lock) { published }

    fun activate(id: Long) {
        if (workspaces().none { it.id == id }) return
        send(id, 1)
        send(manager, 0) // commit: requests only take effect with it
    }

    private fun send(id: Long, opcode: Int) {
        try {
            conn.send(id, opcode)
        } catch (e: IOException) {
            running = false
        }
    }

    private fun handleManager(opcode: Int, args: WaylandConnection.Args) {
        when (opcode) {
            // 0 workspace_group is not needed: labwc has one group for all screens.
            1 -> { // workspace(new_id handle)
                val handle = args.newId()
                synchronized(lock) { pending[handle] = Pending() }
                conn.adopt(handle) { op, a -> handleWorkspace(handle, op, a) }
            }
            2 -> { // done
                synchronized(lock) {
                    published = pending.filterValues { it.state and STATE_HIDDEN == 0L }
                        .map { (id, p) -> Workspace(id, p.name, active = p.state and STATE_ACTIVE != 0L) }
                }
                onChange()
            }
            3 -> running = false // finished; readLoop clears the list
        }
    }

    private fun handleWorkspace(id: Long, opcode: Int, args: WaylandConnection.Args) {
        synchronized(lock) {
            val p = pending[id] ?: return
            when (opcode) {
                1 -> p.name = args.string().orEmpty()
                3 -> p.state = args.uint()
                5 -> pending.remove(id) // removed
                // 0 id, 2 coordinates and 4 capabilities are not needed by the panel.
            }
        }
        if (opcode == 5) {
            // The handle is inert now; destroying it lets the compositor free it.
            send(id, 0)
            conn.forget(id)
        }
    }

    private fun readLoop() {
        try {
            while (running) {
                conn.dispatchOne()
                conn.error?.let { throw IOException(it) }
            }
        } catch (e: IOException) {
            if (running) System.err.println("Wayland masaüstü listesi durdu: ${e.message}")
        } finally {
            close()
            synchronized(lock) { published = emptyList() }
            onChange()
        }
    }

    override fun close() {
        running = false
        conn.close()
    }

    companion object {
        const val MANAGER = "ext_workspace_manager_v1"
        private const val STATE_ACTIVE = 1L
        private const val STATE_HIDDEN = 4L

        /**
         * Connects to the compositor and starts tracking desktops. Null outside Wayland or when
         * the compositor does not offer the protocol (labwc before 0.8.3).
         */
        fun connect(onChange: () -> Unit, env: Map<String, String> = System.getenv()): ExtWorkspaces? {
            val conn = WaylandConnection.connect(env) ?: return null
            return try {
                var managerGlobal: Long? = null
                val registry = conn.registry({ name, iface, _ -> if (iface == MANAGER) managerGlobal = name })
                conn.roundtrip()
                val name = managerGlobal ?: run {
                    conn.close()
                    return null
                }
                val tracker = ExtWorkspaces(conn, onChange)
                tracker.manager = conn.bind(registry, name, MANAGER, 1) { op, a -> tracker.handleManager(op, a) }
                // Collect the initial list before handing the tracker out.
                conn.roundtrip()
                Thread(tracker::readLoop, "lgl-workspaces").apply { isDaemon = true }.start()
                tracker
            } catch (e: IOException) {
                conn.close()
                null
            }
        }
    }
}
