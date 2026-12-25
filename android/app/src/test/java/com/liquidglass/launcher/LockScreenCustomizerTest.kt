package com.liquidglass.launcher

import com.liquidglass.tini.AiEngine
import com.liquidglass.launcher.ai.PhoneTini
import com.liquidglass.launcher.lock.LockScreenCustomizer
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockFont
import com.liquidglass.launcher.model.LockClockSize
import com.liquidglass.launcher.model.hexColorArgb
import com.liquidglass.launcher.model.normalizeHexColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lock screen options Claude can change, without the network or Android. */
class LockScreenCustomizerTest {

    @Test fun appliesEveryKindOfValue() {
        val result = LockScreenCustomizer.applyChanges(
            LauncherSettings(),
            mapOf(
                "clock_font" to "MONO",
                "clock_size" to "large",
                "clock_color" to "bfe3ff",
                "dim" to 0.5,
                "show_media" to false,
                "message" to "  Bulursanız\n lütfen   arayın ",
            ),
        )
        val s = result.settings
        assertEquals(LockClockFont.MONO, s.lockClockFont)
        assertEquals(LockClockSize.LARGE, s.lockClockSize)
        assertEquals("#BFE3FF", s.lockClockColor)
        assertEquals(0.5f, s.lockDim, 0.0001f)
        assertFalse(s.lockShowMedia)
        assertEquals("Bulursanız lütfen arayın", s.lockMessage)
        assertTrue(result.rejected.isEmpty())
        assertEquals(6, result.changed.size)
    }

    @Test fun rejectsBadValuesButKeepsGoodOnes() {
        val result = LockScreenCustomizer.applyChanges(
            LauncherSettings(),
            mapOf("clock_color" to "turuncu", "clock_font" to "comic", "show_date" to "evet", "tint_color" to "#0A84FF"),
        )
        assertEquals(LauncherSettings.DEFAULT_LOCK_CLOCK_COLOR, result.settings.lockClockColor)
        assertEquals(LockClockFont.SYSTEM, result.settings.lockClockFont)
        assertTrue(result.settings.lockShowDate)
        assertEquals("#0A84FF", result.settings.lockTint)
        assertEquals(listOf("yazı tipi", "saat rengi", "tarih"), result.rejected)
        assertEquals(listOf("renk tonu"), result.changed)
    }

    @Test fun clampsAndClears() {
        val styled = LauncherSettings(lockTint = "#FF2D78", lockMessage = "eski")
        val result = LockScreenCustomizer.applyChanges(styled, mapOf("dim" to 3.0, "tint_color" to "none", "message" to "x".repeat(200)))
        assertEquals(LauncherSettings.MAX_LOCK_DIM, result.settings.lockDim, 0.0001f)
        assertNull(result.settings.lockTint)
        assertEquals(LauncherSettings.MAX_LOCK_MESSAGE, result.settings.lockMessage.length)
    }

    @Test fun resetKeepsEnablingAndOtherSettings() {
        val styled = LauncherSettings(lockScreenEnabled = true, lockClockColor = "#FFE08A", lockShowShortcuts = false, iconScale = 1.1f)
        val result = LockScreenCustomizer.applyChanges(styled, mapOf("reset" to true))
        assertTrue(result.settings.lockScreenEnabled)
        assertEquals(LauncherSettings.DEFAULT_LOCK_CLOCK_COLOR, result.settings.lockClockColor)
        assertTrue(result.settings.lockShowShortcuts)
        assertEquals(1.1f, result.settings.iconScale, 0.0001f)
    }

    @Test fun toolTellsWhenLockScreenIsOff() {
        var settings = LauncherSettings(lockScreenEnabled = false)
        val lock = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) })
        val outcome = lock.apply(mapOf("clock_size" to "small"))
        assertTrue(outcome.ok)
        assertTrue(outcome.text.contains("kilit ekranı kapalı"))
        assertEquals("Kilit ekranı: saat boyutu", outcome.summary)
        assertEquals(LockClockSize.SMALL, settings.lockClockSize)
        // Same value again changes nothing and is not reported as a change.
        assertFalse(lock.apply(mapOf("clock_size" to "small")).text.startsWith("Kaydedildi"))
        assertTrue(lock.current().contains("clock_size=small"))
    }

    @Test fun storedColorsAreValidated() {
        val s = LauncherSettings(lockClockColor = "javascript:", lockTint = "#12", lockDim = Float.NaN).sanitized()
        assertEquals(LauncherSettings.DEFAULT_LOCK_CLOCK_COLOR, s.lockClockColor)
        assertNull(s.lockTint)
        assertEquals(LauncherSettings.DEFAULT_LOCK_DIM, s.lockDim, 0.0001f)
        assertEquals("#FFAA00", normalizeHexColor("fa0"))
        assertEquals(0xFF0A84FF.toInt(), hexColorArgb("#0a84ff", 0))
        assertEquals(7, hexColorArgb("mor", 7))
    }

    @Test fun toolSchemaHasEveryOption() {
        val tool = AiEngine(PhoneTini, { error("unused") }).toolsFor(LockScreenCustomizer(read = { LauncherSettings() }, update = {}).options)
        val json = tool.toString()
        assertTrue(json.contains("\"name\":\"customize_lock_screen\""))
        listOf("clock_weight", "clock_font", "clock_size", "clock_layout", "clock_color", "tint_color", "dim", "message", "reset")
            .forEach { assertTrue(it, json.contains(it)) }
    }
}
