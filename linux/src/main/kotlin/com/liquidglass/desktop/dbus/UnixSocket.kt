package com.liquidglass.desktop.dbus

import com.sun.jna.Library
import com.sun.jna.Native
import java.io.IOException
import java.io.InputStream

/**
 * A Unix stream socket through libc. Java's own reaches only sockets with a file, while
 * dbus-run-session on Debian 12 and Ubuntu 22.04 (D-Bus 1.12 and 1.14) opens an abstract one.
 */
internal class UnixSocket private constructor(private val libc: LibC, private val fd: Int) {

    private interface LibC : Library {
        fun socket(domain: Int, type: Int, protocol: Int): Int
        fun connect(fd: Int, address: ByteArray, length: Int): Int
        fun recv(fd: Int, buffer: ByteArray, length: Long, flags: Int): Long
        fun send(fd: Int, buffer: ByteArray, length: Long, flags: Int): Long
        fun shutdown(fd: Int, how: Int): Int
        fun close(fd: Int): Int
        fun getuid(): Int
    }

    private val lock = Any()
    @Volatile private var closed = false

    val userId: Int get() = libc.getuid()

    /** For one reading thread. */
    val input: InputStream = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val chunk = ByteArray(length.coerceAtMost(64 * 1024))
            while (true) {
                val n = libc.recv(fd, chunk, chunk.size.toLong(), 0).toInt()
                if (n < 0 && Native.getLastError() == EINTR) continue
                if (n < 0) throw IOException("recv: ${Native.getLastError()}")
                if (n == 0) return -1
                chunk.copyInto(target, offset, 0, n)
                return n
            }
        }
    }

    fun write(bytes: ByteArray) = synchronized(lock) {
        var rest = bytes
        while (rest.isNotEmpty()) {
            if (closed) throw IOException("Bağlantı kapalı")
            val n = libc.send(fd, rest, rest.size.toLong(), MSG_NOSIGNAL).toInt()
            if (n < 0 && Native.getLastError() == EINTR) continue
            if (n < 0) throw IOException("send: ${Native.getLastError()}")
            rest = rest.copyOfRange(n, rest.size)
        }
    }

    /** Wakes the reading thread, which then calls [release]; also stops a write that is stuck. */
    fun shutdown() {
        if (!closed) libc.shutdown(fd, 2)
    }

    /** Frees the descriptor; only once nothing reads any more, or its number could be reused. */
    fun release() {
        shutdown()
        synchronized(lock) {
            if (!closed) libc.close(fd)
            closed = true
        }
    }

    companion object {
        private const val AF_UNIX = 1
        private const val SOCK_STREAM_CLOEXEC = 1 or 0x80000
        private const val MSG_NOSIGNAL = 0x4000
        private const val EINTR = 4

        fun connect(address: DBusAddress): UnixSocket? {
            val name = address.path.toByteArray()
            if (name.isEmpty() || name.size > 106) return null
            val libc = try {
                Native.load("c", LibC::class.java)
            } catch (e: LinkageError) {
                return null
            }
            val fd = libc.socket(AF_UNIX, SOCK_STREAM_CLOEXEC, 0)
            if (fd < 0) return null
            // sockaddr_un: the family in native (little-endian) order, then the path and a NUL, or a NUL and the name.
            val head = byteArrayOf(AF_UNIX.toByte(), 0)
            val sockaddr = if (address.abstract) head + byteArrayOf(0) + name else head + name + byteArrayOf(0)
            if (libc.connect(fd, sockaddr, sockaddr.size) != 0) {
                libc.close(fd)
                return null
            }
            return UnixSocket(libc, fd)
        }
    }
}
