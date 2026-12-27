package com.liquidglass.desktop

import com.liquidglass.desktop.dbus.DBusAddress
import com.liquidglass.desktop.dbus.DBusMessage
import com.liquidglass.desktop.dbus.DBusNames
import com.liquidglass.desktop.dbus.DBusReader
import com.liquidglass.desktop.dbus.DBusWriter
import com.liquidglass.desktop.dbus.Variant
import com.liquidglass.desktop.dbus.splitSignature
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DBusWireTest {

    private fun roundTrip(signature: String, vararg values: Any?): List<Any?> {
        val bytes = DBusWriter().also { it.writeAll(signature, values.toList()) }.toByteArray()
        return DBusReader(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)).readAll(signature)
    }

    @Test fun signatureIsSplitIntoCompleteTypes() {
        assertEquals(listOf("i", "a{sv}", "a(iiay)", "(ia{sv}av)", "v"), splitSignature("ia{sv}a(iiay)(ia{sv}av)v"))
        assertThrows(IllegalArgumentException::class.java) { splitSignature("(ii") }
        assertThrows(IllegalArgumentException::class.java) { splitSignature("a") }
    }

    @Test fun basicValuesSurvive() {
        assertEquals(listOf(true, -5, 4_000_000_000L, "Çözüm", "/a/b", 1.5), roundTrip("biusod", true, -5, 4_000_000_000L, "Çözüm", "/a/b", 1.5))
    }

    @Test fun menuLayoutSurvives() {
        val child = Variant("(ia{sv}av)", listOf(1, mapOf("label" to Variant("s", "Aç")), emptyList<Any>()))
        val layout = listOf(0, mapOf("children-display" to Variant("s", "submenu")), listOf(child))
        assertEquals(listOf(7L, layout), roundTrip("u(ia{sv}av)", 7L, layout))
    }

    @Test fun pixmapBytesAreAByteArray() {
        val pixels = byteArrayOf(1, 2, 3, 4)
        val icon = (roundTrip("a(iiay)", listOf(listOf(1, 1, pixels))).single() as List<*>).single() as List<*>
        assertArrayEquals(pixels, icon[2] as ByteArray)
    }

    /** The padding before the first 8-aligned element does not count towards the array length. */
    @Test fun arrayPaddingFollowsTheSpecification() {
        val bytes = DBusWriter().also { it.writeAll("a(i)", listOf(listOf(listOf(9)))) }.toByteArray()
        assertArrayEquals(byteArrayOf(4, 0, 0, 0, 0, 0, 0, 0, 9, 0, 0, 0), bytes)
    }

    @Test fun messageSurvives() {
        val sent = DBusMessage(
            DBusMessage.METHOD_CALL, serial = 3, path = "/X", member = "Go", interfaceName = "a.B", destination = "c.D", signature = "si", body = listOf("merhaba", 4),
        )
        val bytes = sent.encode()
        assertEquals(bytes.size, DBusMessage.totalLength(bytes.copyOf(16)))
        val got = DBusMessage.decode(bytes)
        assertEquals("/X", got.path)
        assertEquals("Go", got.member)
        assertEquals("a.B", got.interfaceName)
        assertEquals("c.D", got.destination)
        assertEquals(3L, got.serial)
        assertEquals(listOf("merhaba", 4), got.body)
    }

    @Test fun oversizedAndBrokenDataIsRefused() {
        val huge = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).put('l'.code.toByte()).put(1).put(0).put(1).putInt(Int.MAX_VALUE).putInt(1).putInt(0).array()
        assertThrows(IllegalArgumentException::class.java) { DBusMessage.totalLength(huge) }
        val badString = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(5000).putInt(0).flip()
        assertThrows(RuntimeException::class.java) { DBusReader(badString).readAll("s") }
        // Variants nested without end must not overflow the stack.
        val nested = ByteArray(300_000) { i -> if (i % 3 == 0) 1 else if (i % 3 == 1) 'v'.code.toByte() else 0 }
        assertThrows(IllegalArgumentException::class.java) { DBusReader(ByteBuffer.wrap(nested)).readAll("v") }
    }

    @Test fun addresses() {
        assertEquals(listOf(DBusAddress("/run/user/1000/bus", false)), DBusAddress.parse("unix:path=/run/user/1000/bus,guid=ab"))
        assertEquals(listOf(DBusAddress("/tmp/dbus-x", true)), DBusAddress.parse("tcp:host=a,port=1;unix:abstract=/tmp/dbus-x,guid=1"))
        assertEquals(listOf(DBusAddress("/tmp/a b", false)), DBusAddress.parse("unix:path=/tmp/a%20b"))
        assertEquals(emptyList<DBusAddress>(), DBusAddress.parse("saçma"))
        assertEquals(emptyList<DBusAddress>(), DBusAddress.session(emptyMap()))
    }

    /** The bus drops a client that sends an invalid name or path, so they are checked before use. */
    @Test fun namesAndPathsAreChecked() {
        assertTrue(DBusNames.isBusName(":1.42"))
        assertTrue(DBusNames.isBusName("org.kde.StatusNotifierItem-12-1"))
        assertFalse(DBusNames.isBusName("tek"))
        assertFalse(DBusNames.isBusName("a..b"))
        assertFalse(DBusNames.isBusName("a b.c"))
        assertTrue(DBusNames.isPath("/"))
        assertTrue(DBusNames.isPath("/org/ayatana/Item_1"))
        assertFalse(DBusNames.isPath("/a/"))
        assertFalse(DBusNames.isPath("a"))
        assertFalse(DBusNames.isPath("/a-b"))
    }
}
