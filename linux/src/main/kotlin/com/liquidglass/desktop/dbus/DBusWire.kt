package com.liquidglass.desktop.dbus

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/** A value together with its type, D-Bus' `v`. */
data class Variant(val signature: String, val value: Any?)

/** Containers inside containers; the specification allows 32 arrays and 32 structs. */
private const val MAX_DEPTH = 64

/** "ia{sv}" as "i" and "a{sv}". Throws [IllegalArgumentException] when [signature] is malformed. */
fun splitSignature(signature: String): List<String> {
    val types = ArrayList<String>()
    var at = 0
    while (at < signature.length) {
        val end = typeEnd(signature, at, 0)
        types += signature.substring(at, end)
        at = end
    }
    return types
}

private fun typeEnd(s: String, start: Int, depth: Int): Int {
    require(start < s.length && depth <= MAX_DEPTH) { "Bozuk imza: $s" }
    return when (s[start]) {
        'a' -> typeEnd(s, start + 1, depth + 1)
        '(', '{' -> {
            val close = if (s[start] == '(') ')' else '}'
            var at = start + 1
            while (at < s.length && s[at] != close) at = typeEnd(s, at, depth + 1)
            require(at < s.length && at > start + 1) { "Bozuk imza: $s" }
            at + 1
        }
        in "ybnqiuxtdsogvh" -> start + 1
        else -> throw IllegalArgumentException("Bozuk imza: $s")
    }
}

private fun alignment(type: Char): Int = when (type) {
    'y', 'g', 'v' -> 1
    'n', 'q' -> 2
    'x', 't', 'd', '(', '{' -> 8
    else -> 4
}

/**
 * Marshals values, always little-endian. Kotlin types: `y` Byte, `b` Boolean, `n q i` Int,
 * `u x t` Long, `d` Double, `s o g` String, `ay` ByteArray, `a{..}` Map, other arrays and
 * structs List, `v` [Variant].
 */
class DBusWriter {
    private var buf = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)

    fun toByteArray(): ByteArray = buf.array().copyOf(buf.position())

    fun writeAll(signature: String, values: List<Any?>) {
        val types = splitSignature(signature)
        require(types.size == values.size) { "$signature için ${values.size} değer" }
        types.forEachIndexed { i, type -> write(type, values[i]) }
    }

    fun align(n: Int) {
        val pad = (n - buf.position() % n) % n
        room(pad)
        repeat(pad) { buf.put(0) }
    }

    private fun room(bytes: Int) {
        if (buf.remaining() >= bytes) return
        val bigger = ByteBuffer.allocate(maxOf(buf.capacity() * 2, buf.position() + bytes)).order(ByteOrder.LITTLE_ENDIAN)
        buf.flip()
        buf = bigger.put(buf)
    }

    private fun write(type: String, value: Any?) {
        align(alignment(type[0]))
        room(8)
        when (type[0]) {
            'y' -> buf.put((value as Number).toByte())
            'b' -> buf.putInt(if (value as Boolean) 1 else 0)
            'n', 'q' -> buf.putShort((value as Number).toShort())
            'i', 'u', 'h' -> buf.putInt((value as Number).toInt())
            'x', 't' -> buf.putLong((value as Number).toLong())
            'd' -> buf.putDouble((value as Number).toDouble())
            's', 'o' -> {
                // A NUL inside a string would get this client disconnected.
                val bytes = (value as String).replace("\u0000", "").toByteArray(StandardCharsets.UTF_8)
                buf.putInt(bytes.size)
                room(bytes.size + 1)
                buf.put(bytes).put(0)
            }
            'g' -> writeSignature(value as String)
            'v' -> {
                val v = value as Variant
                writeSignature(v.signature)
                write(v.signature, v.value)
            }
            '(' -> {
                val types = splitSignature(type.substring(1, type.length - 1))
                val fields = value as List<*>
                require(types.size == fields.size) { "$type için ${fields.size} alan" }
                types.forEachIndexed { i, t -> write(t, fields[i]) }
            }
            'a' -> writeArray(type.substring(1), value)
            else -> throw IllegalArgumentException("Bilinmeyen tür: $type")
        }
    }

    private fun writeSignature(signature: String) {
        val bytes = signature.toByteArray(StandardCharsets.US_ASCII)
        room(bytes.size + 2)
        buf.put(bytes.size.toByte()).put(bytes).put(0)
    }

    private fun writeArray(element: String, value: Any?) {
        val lengthAt = buf.position()
        buf.putInt(0)
        align(alignment(element[0]))
        val start = buf.position()
        when (value) {
            is ByteArray -> {
                room(value.size)
                buf.put(value)
            }
            is Map<*, *> -> {
                val (k, v) = splitSignature(element.substring(1, element.length - 1))
                for ((key, item) in value) {
                    align(8)
                    write(k, key)
                    write(v, item)
                }
            }
            else -> for (item in value as List<*>) write(element, item)
        }
        buf.putInt(lengthAt, buf.position() - start)
    }
}

/** The opposite of [DBusWriter]; malformed data ends in a [RuntimeException]. */
class DBusReader(private val buf: ByteBuffer) {

    fun readAll(signature: String): List<Any?> = splitSignature(signature).map { read(it, 0) }

    fun align(n: Int) {
        buf.position(buf.position() + (n - buf.position() % n) % n)
    }

    private fun read(type: String, depth: Int): Any? {
        require(depth <= MAX_DEPTH) { "Çok derin" }
        align(alignment(type[0]))
        return when (type[0]) {
            'y' -> buf.get()
            'b' -> buf.getInt() != 0
            'n' -> buf.getShort().toInt()
            'q' -> buf.getShort().toInt() and 0xFFFF
            'i', 'h' -> buf.getInt()
            'u' -> buf.getInt().toLong() and 0xFFFF_FFFFL
            'x', 't' -> buf.getLong()
            'd' -> buf.getDouble()
            's', 'o' -> text(length())
            'g' -> text(buf.get().toInt() and 0xFF)
            'v' -> {
                val signature = text(buf.get().toInt() and 0xFF)
                require(splitSignature(signature).size == 1) { "Bozuk varyant: $signature" }
                Variant(signature, read(signature, depth + 1))
            }
            '(' -> splitSignature(type.substring(1, type.length - 1)).map { read(it, depth + 1) }
            'a' -> readArray(type.substring(1), depth + 1)
            else -> throw IllegalArgumentException("Bilinmeyen tür: $type")
        }
    }

    private fun length(): Int = buf.getInt().also { require(it in 0..buf.remaining()) { "Bozuk uzunluk: $it" } }

    private fun text(length: Int): String {
        require(length < buf.remaining()) { "Bozuk uzunluk: $length" }
        val bytes = ByteArray(length)
        buf.get(bytes)
        buf.get() // the terminating NUL
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun readArray(element: String, depth: Int): Any {
        val size = length()
        align(alignment(element[0]))
        val end = buf.position() + size
        require(end <= buf.limit()) { "Bozuk dizi" }
        if (element == "y") return ByteArray(size).also { buf.get(it) }
        if (element[0] == '{') {
            val (k, v) = splitSignature(element.substring(1, element.length - 1))
            val map = LinkedHashMap<Any?, Any?>()
            while (buf.position() < end) {
                align(8)
                val key = read(k, depth)
                map[key] = read(v, depth)
            }
            return map
        }
        val list = ArrayList<Any?>()
        while (buf.position() < end) list += read(element, depth)
        return list
    }
}

/** One D-Bus message; the header fields the shell uses. */
class DBusMessage(
    val type: Int,
    val serial: Long = 0,
    val flags: Int = 0,
    val path: String? = null,
    val interfaceName: String? = null,
    val member: String? = null,
    val errorName: String? = null,
    val replySerial: Long? = null,
    val destination: String? = null,
    val sender: String? = null,
    val signature: String = "",
    val body: List<Any?> = emptyList(),
) {
    fun encode(): ByteArray {
        val content = DBusWriter().also { it.writeAll(signature, body) }.toByteArray()
        val fields = buildList {
            fun field(code: Int, type: String, value: Any?) {
                if (value != null) add(listOf(code.toByte(), Variant(type, value)))
            }
            field(1, "o", path)
            field(2, "s", interfaceName)
            field(3, "s", member)
            field(4, "s", errorName)
            field(5, "u", replySerial)
            field(6, "s", destination)
            field(8, "g", signature.ifEmpty { null })
        }
        val out = DBusWriter()
        out.writeAll("yyyyuua(yv)", listOf('l'.code.toByte(), type, flags, 1, content.size, serial, fields))
        out.align(8)
        return out.toByteArray() + content
    }

    companion object {
        const val METHOD_CALL = 1
        const val METHOD_RETURN = 2
        const val ERROR = 3
        const val SIGNAL = 4
        const val NO_REPLY_EXPECTED = 1

        /** Bytes before the header fields end is known. */
        const val PREFIX = 16

        /** The specification allows 128 MiB; nothing a tray needs comes near this. */
        private const val MAX_BYTES = 32L * 1024 * 1024

        private fun order(first: Byte): ByteOrder = if (first == 'B'.code.toByte()) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN

        /** Length of the whole message, from its first [PREFIX] bytes. */
        fun totalLength(prefix: ByteArray): Int {
            val buf = ByteBuffer.wrap(prefix).order(order(prefix[0]))
            val body = buf.getInt(4).toLong() and 0xFFFF_FFFFL
            val fields = buf.getInt(12).toLong() and 0xFFFF_FFFFL
            val total = PREFIX + (fields + 7) / 8 * 8 + body
            require(total <= MAX_BYTES) { "Çok büyük ileti: $total" }
            return total.toInt()
        }

        fun decode(bytes: ByteArray): DBusMessage {
            val reader = DBusReader(ByteBuffer.wrap(bytes).order(order(bytes[0])))
            val head = reader.readAll("yyyyuua(yv)")
            val fields = (head[6] as List<*>).associate { field ->
                val (code, value) = field as List<*>
                (code as Byte).toInt() to (value as Variant).value
            }
            reader.align(8)
            val signature = fields[8] as String? ?: ""
            return DBusMessage(
                type = (head[1] as Byte).toInt(),
                flags = (head[2] as Byte).toInt(),
                serial = head[5] as Long,
                path = fields[1] as String?,
                interfaceName = fields[2] as String?,
                member = fields[3] as String?,
                errorName = fields[4] as String?,
                replySerial = fields[5] as Long?,
                destination = fields[6] as String?,
                sender = fields[7] as String?,
                signature = signature,
                body = reader.readAll(signature),
            )
        }
    }
}

/** The bus disconnects a client that sends a malformed name or path; check foreign ones first. */
object DBusNames {
    private val UNIQUE = Regex(""":[A-Za-z0-9_-]+(\.[A-Za-z0-9_-]+)+""")
    private val WELL_KNOWN = Regex("""[A-Za-z_-][A-Za-z0-9_-]*(\.[A-Za-z_-][A-Za-z0-9_-]*)+""")
    private val PATH = Regex("""/|(/[A-Za-z0-9_]+)+""")

    fun isBusName(name: String): Boolean = name.length <= 255 && (UNIQUE.matches(name) || WELL_KNOWN.matches(name))
    fun isPath(path: String): Boolean = path.length <= 4096 && PATH.matches(path)
}

/** A Unix socket the bus listens on; [abstract] ones have no file. */
data class DBusAddress(val path: String, val abstract: Boolean) {
    companion object {
        /** The Unix sockets in a `DBUS_SESSION_BUS_ADDRESS` value, in order. */
        fun parse(text: String): List<DBusAddress> = text.split(';').mapNotNull { entry ->
            if (!entry.startsWith("unix:")) return@mapNotNull null
            val keys = entry.removePrefix("unix:").split(',').associate { it.substringBefore('=') to unescape(it.substringAfter('=', "")) }
            keys["path"]?.let { DBusAddress(it, false) } ?: keys["abstract"]?.let { DBusAddress(it, true) }
        }

        /** The session bus of [env]; systemd's usual socket when the variable is missing. */
        fun session(env: Map<String, String> = System.getenv()): List<DBusAddress> {
            env["DBUS_SESSION_BUS_ADDRESS"]?.takeIf { it.isNotBlank() }?.let { return parse(it) }
            val socket = env["XDG_RUNTIME_DIR"]?.let { java.io.File(it, "bus") } ?: return emptyList()
            return if (socket.exists()) listOf(DBusAddress(socket.path, false)) else emptyList()
        }

        private fun unescape(value: String): String {
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < value.length) {
                val code = if (value[i] == '%' && i + 2 < value.length) value.substring(i + 1, i + 3).toIntOrNull(16) else null
                if (code != null) {
                    out.write(code)
                    i += 3
                } else {
                    out.write(value[i].toString().toByteArray())
                    i++
                }
            }
            return out.toString(StandardCharsets.UTF_8)
        }
    }
}
