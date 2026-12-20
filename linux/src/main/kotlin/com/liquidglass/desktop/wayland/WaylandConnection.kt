package com.liquidglass.desktop.wayland

import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets

/**
 * A minimal Wayland client speaking the wire protocol directly over the compositor socket.
 * It only supports what the shell needs: globals, roundtrips and protocols whose messages
 * carry no file descriptors (foreign toplevel management, wl_seat).
 */
class WaylandConnection private constructor(private val channel: SocketChannel) : AutoCloseable {

    /** Parsed arguments of one incoming event. */
    class Args(private val buf: ByteBuffer) {
        fun uint(): Long = buf.int.toLong() and 0xFFFF_FFFFL
        fun int(): Int = buf.int
        fun obj(): Long = uint()
        fun newId(): Long = uint()

        fun string(): String? {
            val len = buf.int
            if (len == 0) return null
            val bytes = ByteArray(len)
            buf.get(bytes)
            skipPadding(len)
            // Drop the terminating NUL.
            return String(bytes, 0, (len - 1).coerceAtLeast(0), StandardCharsets.UTF_8)
        }

        fun array(): ByteArray {
            val len = buf.int
            val bytes = ByteArray(len)
            buf.get(bytes)
            skipPadding(len)
            return bytes
        }

        private fun skipPadding(len: Int) {
            val pad = (4 - len % 4) % 4
            buf.position(buf.position() + pad)
        }
    }

    /** Builds the argument block of a request. */
    class Request {
        private val parts = ArrayList<ByteArray>()
        private fun word(v: Int) = ByteBuffer.allocate(4).order(ORDER).putInt(v).array()

        fun uint(v: Long) = apply { parts += word(v.toInt()) }
        fun int(v: Int) = apply { parts += word(v) }
        fun obj(id: Long) = apply { parts += word(id.toInt()) }
        fun string(s: String) = apply {
            val bytes = s.toByteArray(StandardCharsets.UTF_8)
            val len = bytes.size + 1
            val padded = (len + 3) / 4 * 4
            val out = ByteBuffer.allocate(4 + padded).order(ORDER).putInt(len)
            out.put(bytes)
            parts += out.array()
        }

        internal fun bytes(): ByteArray {
            val total = parts.sumOf { it.size }
            val out = ByteBuffer.allocate(total)
            parts.forEach { out.put(it) }
            return out.array()
        }
    }

    fun interface EventHandler {
        fun onEvent(opcode: Int, args: Args)
    }

    private val handlers = HashMap<Long, EventHandler>()
    private val writeLock = Any()
    private var nextId = 2L
    private val readBuffer = ByteBuffer.allocate(64 * 1024).order(ORDER).also { it.flip() }

    @Volatile var error: String? = null
        private set

    val display: Long = 1L

    init {
        handlers[display] = EventHandler { opcode, args ->
            when (opcode) {
                0 -> { // error(object, code, message)
                    val obj = args.obj()
                    val code = args.uint()
                    error = "Wayland hatası: nesne $obj, kod $code: ${args.string()}"
                }
                1 -> { // delete_id
                    synchronized(handlers) { handlers.remove(args.uint()) }
                }
            }
        }
    }

    /** Allocates a client object id and registers its event handler. */
    fun newObject(handler: EventHandler?): Long {
        synchronized(handlers) {
            val id = nextId++
            if (handler != null) handlers[id] = handler
            return id
        }
    }

    /** Registers a handler for an object the server created (a new_id in an event). */
    fun adopt(id: Long, handler: EventHandler) {
        synchronized(handlers) { handlers[id] = handler }
    }

    fun forget(id: Long) {
        synchronized(handlers) { handlers.remove(id) }
    }

    fun send(objectId: Long, opcode: Int, request: Request = Request()) {
        val body = request.bytes()
        val size = 8 + body.size
        val msg = ByteBuffer.allocate(size).order(ORDER)
        msg.putInt(objectId.toInt())
        msg.putInt((size shl 16) or (opcode and 0xFFFF))
        msg.put(body)
        msg.flip()
        synchronized(writeLock) {
            while (msg.hasRemaining()) channel.write(msg)
        }
    }

    /** wl_display.get_registry. */
    fun registry(onGlobal: (name: Long, iface: String, version: Int) -> Unit, onRemove: (Long) -> Unit = {}): Long {
        val id = newObject { opcode, args ->
            when (opcode) {
                0 -> {
                    val name = args.uint()
                    val iface = args.string().orEmpty()
                    val version = args.uint().toInt()
                    onGlobal(name, iface, version)
                }
                1 -> onRemove(args.uint())
            }
        }
        send(display, 1, Request().obj(id))
        return id
    }

    /** wl_registry.bind with an untyped new_id; returns the new object id. */
    fun bind(registry: Long, name: Long, iface: String, version: Int, handler: EventHandler?): Long {
        val id = newObject(handler)
        send(registry, 0, Request().uint(name).string(iface).uint(version.toLong()).obj(id))
        return id
    }

    /** Sends wl_display.sync and dispatches events until its callback fires. */
    fun roundtrip(timeoutMs: Long = 5_000) {
        var done = false
        val id = newObject { _, _ -> done = true }
        send(display, 0, Request().obj(id))
        val end = System.currentTimeMillis() + timeoutMs
        while (!done) {
            if (System.currentTimeMillis() > end) throw IOException("Wayland bileşimcisi yanıt vermedi")
            dispatchOne()
            error?.let { throw IOException(it) }
        }
    }

    /** Blocks for one event and dispatches it. Throws when the connection closes. */
    fun dispatchOne() {
        fill(8)
        val sender = readBuffer.int.toLong() and 0xFFFF_FFFFL
        val word = readBuffer.int
        val size = word ushr 16
        val opcode = word and 0xFFFF
        if (size < 8) throw IOException("Bozuk Wayland iletisi")
        fill(size - 8)
        val body = ByteArray(size - 8)
        readBuffer.get(body)
        val handler = synchronized(handlers) { handlers[sender] } ?: return
        handler.onEvent(opcode, Args(ByteBuffer.wrap(body).order(ORDER)))
    }

    private fun fill(needed: Int) {
        if (readBuffer.remaining() >= needed) return
        readBuffer.compact()
        while (readBuffer.position() < needed) {
            if (channel.read(readBuffer) < 0) throw IOException("Wayland bağlantısı kapandı")
        }
        readBuffer.flip()
    }

    override fun close() {
        try {
            channel.close()
        } catch (e: IOException) {
            // Closing anyway.
        }
    }

    companion object {
        private val ORDER: ByteOrder = ByteOrder.nativeOrder()

        /** The compositor socket from WAYLAND_DISPLAY, or null outside a Wayland session. */
        fun socketPath(env: Map<String, String> = System.getenv()): File? {
            val name = env["WAYLAND_DISPLAY"]?.takeIf { it.isNotBlank() } ?: return null
            val file = if (name.startsWith("/")) File(name) else File(env["XDG_RUNTIME_DIR"] ?: return null, name)
            return file.takeIf { it.exists() }
        }

        fun connect(env: Map<String, String> = System.getenv()): WaylandConnection? {
            val path = socketPath(env) ?: return null
            return try {
                val ch = SocketChannel.open(StandardProtocolFamily.UNIX)
                ch.connect(UnixDomainSocketAddress.of(path.toPath()))
                WaylandConnection(ch)
            } catch (e: IOException) {
                null
            }
        }
    }
}
