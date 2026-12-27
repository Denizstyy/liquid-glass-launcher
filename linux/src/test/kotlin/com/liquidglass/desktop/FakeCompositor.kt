package com.liquidglass.desktop

import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A compositor that speaks just enough of the Wayland wire protocol over a real socket to test
 * the shell's clients: it lists its [globals], answers syncs and offers ext-workspace-v1 the way
 * labwc does. Every connection gets the same [desktops].
 */
class FakeCompositor(
    private val globals: List<String>,
    desktops: List<Desktop> = emptyList(),
) : AutoCloseable {
    class Desktop(val name: String, var state: Int = 0, val handle: Int = nextHandle())

    private class Client(val channel: SocketChannel) {
        val interfaces = HashMap<Int, String>(mapOf(1 to "wl_display"))
        var workspaceManager = 0
        var pendingActivate = 0
    }

    private val dir: File = Files.createTempDirectory("lg-wl").toFile()
    private val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
        .bind(UnixDomainSocketAddress.of(File(dir, "wl").toPath()))
    private val desktops = ArrayList(desktops)
    private val clients = CopyOnWriteArrayList<Client>()

    /** Requests the shell sent to workspace objects, e.g. "activate 2", "commit", "destroy 2". */
    val requests = CopyOnWriteArrayList<String>()

    val env = mapOf("WAYLAND_DISPLAY" to File(dir, "wl").absolutePath)

    init {
        Thread {
            try {
                while (true) {
                    val client = Client(server.accept())
                    clients += client
                    Thread { serve(client) }.apply { isDaemon = true }.start()
                }
            } catch (e: IOException) {
                // Closed.
            }
        }.apply { isDaemon = true }.start()
    }

    private fun serve(client: Client) {
        try {
            while (true) {
                val head = read(client, 8)
                val target = head.int
                val word = head.int
                val body = read(client, (word ushr 16) - 8)
                synchronized(this) { handle(client, target, word and 0xFFFF, body) }
            }
        } catch (e: IOException) {
            clients -= client
        }
    }

    private fun read(client: Client, size: Int): ByteBuffer {
        val buf = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder())
        while (buf.hasRemaining()) if (client.channel.read(buf) < 0) throw IOException("closed")
        return buf.flip()
    }

    private fun handle(client: Client, target: Int, opcode: Int, body: ByteBuffer) {
        when (client.interfaces[target]) {
            "wl_display" -> when (opcode) {
                0 -> send(client, body.int, 0, word(0)) // sync
                1 -> { // get_registry
                    val registry = body.int
                    client.interfaces[registry] = "wl_registry"
                    globals.forEachIndexed { i, name -> send(client, registry, 0, word(i + 1), string(name), word(1)) }
                }
            }
            "wl_registry" -> {
                val iface = globals[body.int - 1]
                val id = body.getInt(body.limit() - 4)
                client.interfaces[id] = iface
                if (iface == WORKSPACES) {
                    client.workspaceManager = id
                    desktops.forEach { announce(client, it) }
                    send(client, id, 2)
                }
            }
            WORKSPACES -> if (opcode == 0) {
                requests += "commit"
                desktops.firstOrNull { it.handle == client.pendingActivate }?.let { setActive(it.name) }
                client.pendingActivate = 0
            }
            else -> desktops.plus(removed).firstOrNull { it.handle == target }?.let {
                requests += (if (opcode == 1) "activate " else if (opcode == 0) "destroy " else "$opcode ") + it.name
                if (opcode == 1) client.pendingActivate = target
            }
        }
    }

    private val removed = ArrayList<Desktop>()

    private fun announce(client: Client, d: Desktop) {
        send(client, client.workspaceManager, 1, word(d.handle))
        send(client, d.handle, 4, word(1)) // capabilities: activate
        send(client, d.handle, 1, string(d.name))
        send(client, d.handle, 3, word(d.state))
    }

    private fun toAll(action: (Client) -> Unit) = clients.filter { it.workspaceManager != 0 }.forEach(action)

    /** Switches desktops as a key binding in the compositor would; the old one is turned off first. */
    @Synchronized fun setActive(name: String) {
        for (d in desktops.sortedBy { it.name == name }) {
            val state = if (d.name == name) d.state or 1 else d.state and 1.inv()
            if (state == d.state) continue
            d.state = state
            toAll { send(it, d.handle, 3, word(state)) }
        }
        done()
    }

    /** Turns the active desktop off without saying that the update is complete. */
    @Synchronized fun startSwitch() = desktops.filter { it.state and 1 != 0 }.forEach { d ->
        d.state = d.state and 1.inv()
        toAll { send(it, d.handle, 3, word(d.state)) }
    }

    @Synchronized fun add(d: Desktop) {
        desktops += d
        toAll { announce(it, d) }
        done()
    }

    @Synchronized fun remove(name: String) {
        val d = desktops.first { it.name == name }
        desktops -= d
        removed += d
        toAll { send(it, d.handle, 5) }
        done()
    }

    @Synchronized fun finish() = toAll { send(it, it.workspaceManager, 3) }

    private fun done() = toAll { send(it, it.workspaceManager, 2) }

    private fun word(v: Int) = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(v).array()

    private fun string(s: String): ByteArray {
        val bytes = s.toByteArray()
        return word(bytes.size + 1) + bytes + ByteArray(4 - bytes.size % 4)
    }

    private fun send(client: Client, id: Int, opcode: Int, vararg args: ByteArray) {
        val size = 8 + args.sumOf { it.size }
        val msg = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder()).putInt(id).putInt((size shl 16) or opcode)
        args.forEach { msg.put(it) }
        msg.flip()
        while (msg.hasRemaining()) client.channel.write(msg)
    }

    override fun close() {
        server.close()
        clients.forEach { it.channel.close() }
        dir.deleteRecursively()
    }

    companion object {
        const val WORKSPACES = "ext_workspace_manager_v1"
        const val TOPLEVELS = "zwlr_foreign_toplevel_manager_v1"
        const val HIDDEN = 4

        private var handles = 0xFF000000.toInt()
        @Synchronized private fun nextHandle() = handles++
    }
}
