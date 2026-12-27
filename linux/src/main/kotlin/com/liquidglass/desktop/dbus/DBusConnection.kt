package com.liquidglass.desktop.dbus

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** A call that failed: the other side's error, no answer in time, or a lost connection. */
class DBusException(val error: String, message: String) : IOException("$error: $message")

/** The answer of an exported object. */
sealed interface DBusReply {
    class Ok(val signature: String = "", vararg val values: Any?) : DBusReply
    class Error(val name: String, val message: String) : DBusReply
}

/**
 * A minimal D-Bus client over the bus' Unix socket: calls, signals and exported objects, no file
 * descriptors. Signal listeners and exported objects run on the reading thread and must not wait
 * for another call.
 */
class DBusConnection private constructor(private val socket: UnixSocket) : AutoCloseable {
    private val serials = AtomicLong()
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<DBusMessage>>()
    private val objects = ConcurrentHashMap<String, (DBusMessage) -> DBusReply>()
    private val listeners = CopyOnWriteArrayList<(DBusMessage) -> Unit>()
    private val closeListeners = CopyOnWriteArrayList<() -> Unit>()
    @Volatile private var closed = false

    /** This connection's own name, such as ":1.42". */
    var uniqueName: String = ""
        private set

    /** Calls a method and returns the values it answers with. Throws [DBusException]. */
    suspend fun call(
        destination: String, path: String, interfaceName: String, member: String,
        signature: String = "", vararg args: Any?, timeoutMs: Long = 5_000,
    ): List<Any?> = withContext(Dispatchers.IO) {
        val serial = serials.incrementAndGet()
        val answer = CompletableDeferred<DBusMessage>()
        pending[serial] = answer
        try {
            if (closed) throw lost()
            send(DBusMessage(DBusMessage.METHOD_CALL, serial, 0, path, interfaceName, member, destination = destination, signature = signature, body = args.toList()))
            val reply = withTimeoutOrNull(timeoutMs) { answer.await() }
                ?: throw DBusException("org.freedesktop.DBus.Error.NoReply", "$destination $member yanıt vermedi")
            if (reply.type == DBusMessage.ERROR) {
                throw DBusException(reply.errorName ?: "org.freedesktop.DBus.Error.Failed", reply.body.firstOrNull() as? String ?: "")
            }
            reply.body
        } finally {
            pending.remove(serial)
        }
    }

    /** Asks the bus for the signals matching [rule]; they reach every [onSignal] listener. */
    suspend fun match(rule: String) {
        call(BUS, BUS_PATH, BUS, "AddMatch", "s", rule)
    }

    fun onSignal(listener: (DBusMessage) -> Unit) {
        listeners += listener
    }

    /** Runs once when the bus is gone. */
    fun onClosed(listener: () -> Unit) {
        closeListeners += listener
        if (closed && closeListeners.remove(listener)) listener()
    }

    /** [handler] answers every method called on [path]. */
    fun export(path: String, handler: (DBusMessage) -> DBusReply) {
        objects[path] = handler
    }

    fun emit(path: String, interfaceName: String, member: String, signature: String = "", vararg args: Any?) {
        try {
            send(DBusMessage(DBusMessage.SIGNAL, serials.incrementAndGet(), DBusMessage.NO_REPLY_EXPECTED, path, interfaceName, member, signature = signature, body = args.toList()))
        } catch (e: IOException) {
            // The reading thread notices the lost bus and tells everyone.
        }
    }

    override fun close() = socket.shutdown()

    private fun lost() = DBusException("org.freedesktop.DBus.Error.Disconnected", "D-Bus bağlantısı kapandı")

    private fun send(message: DBusMessage) = try {
        socket.write(message.encode())
    } catch (e: DBusException) {
        throw e
    } catch (e: IOException) {
        throw lost()
    }

    private fun readLoop() {
        val input = DataInputStream(socket.input.buffered(64 * 1024))
        try {
            while (true) {
                val prefix = ByteArray(DBusMessage.PREFIX).also(input::readFully)
                val bytes = prefix.copyOf(DBusMessage.totalLength(prefix))
                input.readFully(bytes, prefix.size, bytes.size - prefix.size)
                try {
                    receive(DBusMessage.decode(bytes))
                } catch (e: RuntimeException) {
                    // One application's malformed message must not end the tray.
                }
            }
        } catch (e: IOException) {
            // The bus or close() ended the connection.
        } catch (e: IllegalArgumentException) {
            // Out of step with the stream; nothing after this can be trusted.
        } finally {
            closed = true
            socket.release()
            pending.values.forEach { it.completeExceptionally(lost()) }
            for (listener in closeListeners) if (closeListeners.remove(listener)) listener()
        }
    }

    private fun receive(message: DBusMessage) {
        when (message.type) {
            DBusMessage.METHOD_RETURN, DBusMessage.ERROR -> message.replySerial?.let { pending.remove(it) }?.complete(message)
            DBusMessage.SIGNAL -> listeners.forEach { it(message) }
            DBusMessage.METHOD_CALL -> answer(message)
        }
    }

    private fun answer(call: DBusMessage) {
        val handler = objects[call.path]
        val reply = when {
            call.interfaceName == "org.freedesktop.DBus.Peer" && call.member == "Ping" -> DBusReply.Ok()
            handler == null -> DBusReply.Error("org.freedesktop.DBus.Error.UnknownObject", "Nesne yok: ${call.path}")
            else -> try {
                handler(call)
            } catch (e: RuntimeException) {
                DBusReply.Error("org.freedesktop.DBus.Error.InvalidArgs", e.message.orEmpty())
            }
        }
        if (call.flags and DBusMessage.NO_REPLY_EXPECTED != 0) return
        val serial = serials.incrementAndGet()
        send(
            when (reply) {
                is DBusReply.Ok -> DBusMessage(DBusMessage.METHOD_RETURN, serial, DBusMessage.NO_REPLY_EXPECTED, replySerial = call.serial, destination = call.sender, signature = reply.signature, body = reply.values.toList())
                is DBusReply.Error -> DBusMessage(DBusMessage.ERROR, serial, DBusMessage.NO_REPLY_EXPECTED, errorName = reply.name, replySerial = call.serial, destination = call.sender, signature = "s", body = listOf(reply.message))
            },
        )
    }

    companion object {
        const val BUS = "org.freedesktop.DBus"
        const val BUS_PATH = "/org/freedesktop/DBus"

        /** Connects to the first of [addresses] that answers, or null when there is no bus. */
        suspend fun open(addresses: List<DBusAddress> = DBusAddress.session()): DBusConnection? = withContext(Dispatchers.IO) {
            addresses.firstNotNullOfOrNull { address ->
                val socket = UnixSocket.connect(address) ?: return@firstNotNullOfOrNull null
                try {
                    authenticate(socket)
                } catch (e: IOException) {
                    socket.release()
                    return@firstNotNullOfOrNull null
                }
                val connection = DBusConnection(socket)
                thread(name = "lgl-dbus", isDaemon = true) { connection.readLoop() }
                try {
                    connection.uniqueName = connection.call(BUS, BUS_PATH, BUS, "Hello").first() as String
                    connection
                } catch (e: DBusException) {
                    connection.close()
                    null
                }
            }
        }

        /** The bus trusts the kernel's word on who is at the other end of the socket. */
        private fun authenticate(socket: UnixSocket) {
            val id = socket.userId.toString().toByteArray().joinToString("") { "%02x".format(it) }
            socket.write("\u0000AUTH EXTERNAL $id\r\n".toByteArray())
            val line = StringBuilder()
            while (!line.endsWith("\r\n")) {
                val c = socket.input.read()
                if (c < 0 || line.length > 1_000) throw IOException("D-Bus kimlik doğrulaması yarıda kaldı")
                line.append(c.toChar())
            }
            if (!line.startsWith("OK ")) throw IOException("D-Bus kimliği kabul etmedi: ${line.trim()}")
            socket.write("BEGIN\r\n".toByteArray())
        }
    }
}
