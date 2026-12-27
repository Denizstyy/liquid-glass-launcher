package com.liquidglass.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class BackupFormatTest {

    @Serializable enum class Color { RED, BLUE }

    @Serializable
    data class Prefs(val size: Int = 1, val color: Color = Color.RED, val pack: String? = "a", val secret: String = "")

    private val keys = setOf("size", "color", "pack")
    private val backup = Backup(
        BackupPlatform.LINUX, "1.10.0", Instant.parse("2026-12-27T12:00:00Z"),
        BackupFormat.pick(Prefs.serializer(), Prefs(size = 5, color = Color.BLUE, pack = null, secret = "sk-123"), keys),
        appNames = mapOf("a" to "Çizim"),
    )

    private fun refusal(text: String, platform: BackupPlatform = BackupPlatform.LINUX): String =
        assertThrows(BackupException::class.java) { BackupFormat.read(text, platform) }.message!!

    @Test fun comesBackAsItWasWritten() {
        val text = BackupFormat.write(backup)
        assertEquals(backup, BackupFormat.read(text, BackupPlatform.LINUX))
        assertEquals(backup, BackupFormat.read("\uFEFF" + text, BackupPlatform.LINUX))
        assertEquals("27 Aralık 2026", backup.dateText(ZoneOffset.UTC))
    }

    @Test fun onlyListedSettingsAreWritten() {
        assertEquals(keys, backup.settings.keys)
        assertTrue("sk-123" !in BackupFormat.write(backup))
    }

    @Test fun refusesWhatIsNotAWholeBackup() {
        val text = BackupFormat.write(backup)
        for (cut in listOf(0, 1, text.length / 2, text.length - 1)) assertTrue(refusal(text.take(cut)).contains("bozuk"))
        assertTrue(refusal("[1, 2]").contains("bozuk"))
        assertTrue(refusal("{\"a\": 1}").contains("değil"))
        assertTrue(refusal(text.replace("\"settings\"", "\"settingz\"")).contains("bozuk"))
        assertTrue(refusal(text.replace("\"version\": 1", "\"version\": 2")).contains("daha yeni"))
        assertTrue(refusal(text.replace("\"version\": 1", "\"version\": \"x\"")).contains("bozuk"))
    }

    @Test fun refusesTheOtherPlatform() {
        val message = refusal(BackupFormat.write(backup), BackupPlatform.ANDROID)
        assertTrue(message, message.contains("Linux sürümünden"))
    }

    @Test fun refusesHugeFiles() {
        assertThrows(BackupException::class.java) { BackupFormat.readText(ByteArray(BackupFormat.MAX_BYTES + 1).inputStream()) }
        assertEquals("çğ", BackupFormat.readText("çğ".toByteArray().inputStream()))
    }

    @Test fun mergeKeepsWhatTheFileLacksOrGotWrong() {
        val current = Prefs(size = 9, color = Color.BLUE, pack = "b", secret = "mine")
        fun merge(vararg saved: Pair<String, JsonPrimitive>) = BackupFormat.merge(Prefs.serializer(), current, JsonObject(saved.toMap()), keys)
        assertEquals(current, merge())
        assertEquals(current.copy(size = 3), merge("size" to JsonPrimitive(3), "color" to JsonPrimitive("GREEN")))
        assertEquals(current.copy(color = Color.RED), merge("size" to JsonPrimitive("many"), "color" to JsonPrimitive("RED")))
        // A setting that is switched off is not the same as one the file does not have.
        assertEquals(current.copy(pack = null), merge("pack" to kotlinx.serialization.json.JsonNull))
        assertEquals(current, merge("secret" to JsonPrimitive("theirs")))
    }

    @Test fun namesAFewApps() {
        assertEquals("A, B, C, D", BackupFormat.nameList(listOf("A", "B", "C", "D")))
        assertEquals("A, B, C ve 2 uygulama daha", BackupFormat.nameList(listOf("A", "B", "C", "D", "E")))
    }
}
