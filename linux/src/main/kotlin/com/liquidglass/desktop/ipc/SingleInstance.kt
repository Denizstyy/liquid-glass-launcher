package com.liquidglass.desktop.ipc

import com.liquidglass.desktop.system.AppExit
import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets

/** Commands another invocation can send to the running launcher. */
enum class Command(val flag: String) {
    TOGGLE("--toggle"), SHOW("--show"), HIDE("--hide"), SEARCH("--search"), ASSISTANT("--assistant"), QUIT("--quit");

    companion object {
        fun fromArgs(args: Array<String>): Command? = entries.firstOrNull { c -> args.any { it == c.flag } }
        fun fromWire(text: String): Command? = entries.firstOrNull { it.name == text.trim() }
    }
}

/**
 * One launcher per user session. The first process binds a Unix domain socket in
 * $XDG_RUNTIME_DIR; later invocations (keyboard shortcut, menu entry) send it a command and exit.
 */
class SingleInstance(private val socketFile: File = defaultSocketFile()) {

    private var server: ServerSocketChannel? = null

    /** Tries to hand [command] to a running instance. True when one received it. */
    fun sendToRunning(command: Command): Boolean = send(command.name)

    fun sendToRunning(key: DockKey): Boolean = send(key.wire)

    private fun send(text: String): Boolean {
        if (!socketFile.exists()) return false
        return try {
            SocketChannel.open(StandardProtocolFamily.UNIX).use { ch ->
                ch.connect(UnixDomainSocketAddress.of(socketFile.toPath()))
                ch.write(ByteBuffer.wrap((text + "\n").toByteArray(StandardCharsets.UTF_8)))
            }
            true
        } catch (e: IOException) {
            false
        }
    }

    /** True when a process accepts connections on the socket. */
    fun isAlive(): Boolean {
        if (!socketFile.exists()) return false
        return try {
            SocketChannel.open(StandardProtocolFamily.UNIX).use { it.connect(UnixDomainSocketAddress.of(socketFile.toPath())) }
            true
        } catch (e: IOException) {
            false
        }
    }

    /** Becomes the primary instance; [onDockKey] and [onCommand] run on a daemon thread. False if binding failed. */
    fun listen(onDockKey: (DockKey) -> Unit = {}, onCommand: (Command) -> Unit): Boolean {
        return try {
            socketFile.parentFile?.mkdirs()
            // A stale socket from a crashed run would make bind fail; a live one belongs to
            // another instance and must not be taken over.
            if (socketFile.exists()) {
                if (isAlive()) return false
                socketFile.delete()
            }
            val channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
            channel.bind(UnixDomainSocketAddress.of(socketFile.toPath()))
            socketFile.setReadable(false, false)
            socketFile.setReadable(true, true)
            socketFile.setWritable(false, false)
            socketFile.setWritable(true, true)
            server = channel
            Thread({ acceptLoop(channel, onDockKey, onCommand) }, "lgl-ipc").apply { isDaemon = true }.start()
            AppExit.onExit(::close)
            true
        } catch (e: IOException) {
            false
        } catch (e: UnsupportedOperationException) {
            false
        }
    }

    private fun acceptLoop(channel: ServerSocketChannel, onDockKey: (DockKey) -> Unit, onCommand: (Command) -> Unit) {
        while (channel.isOpen) {
            try {
                channel.accept().use { client ->
                    val buffer = ByteBuffer.allocate(64)
                    client.read(buffer)
                    buffer.flip()
                    val text = StandardCharsets.UTF_8.decode(buffer).toString()
                    val command = Command.fromWire(text)
                    if (command != null) onCommand(command) else DockKey.fromWire(text)?.let(onDockKey)
                }
            } catch (e: IOException) {
                if (!channel.isOpen) return
            }
        }
    }

    fun close() {
        try {
            server?.close()
        } catch (e: IOException) {
            // Closing anyway.
        }
        server = null
        socketFile.delete()
    }

    companion object {
        fun defaultSocketFile(env: Map<String, String> = System.getenv()): File {
            val runtime = env["XDG_RUNTIME_DIR"]?.takeIf { File(it).isDirectory }
            return if (runtime != null) {
                File(runtime, "liquid-glass-launcher.sock")
            } else {
                File(System.getProperty("java.io.tmpdir"), "liquid-glass-launcher-${System.getProperty("user.name")}.sock")
            }
        }
    }
}
