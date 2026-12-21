package com.liquidglass.desktop

import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.normalizeHexColor
import com.liquidglass.desktop.state.LockerCustomizer
import com.liquidglass.desktop.system.LockLook
import com.liquidglass.desktop.system.i3lockCommand
import com.liquidglass.desktop.system.swaylockCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LockLookTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun defaultsKeepTheOldLockerColor() {
        val sway = swaylockCommand(LockLook())
        assertEquals(listOf("swaylock", "-f", "-c", "1b1d2a"), sway.take(4))
        assertTrue(sway.containsAll(listOf("-e", "-F", "--ring-color", "0a84ff")))
        assertEquals(listOf("i3lock", "-c", "1b1d2a", "-e", "-f"), i3lockCommand(LockLook()))
    }

    @Test fun indicatorOffAndWallpaper() {
        val png = tmp.newFile("duvar.png").absolutePath
        val settings = LauncherSettings(wallpaperPath = png, lockUseWallpaper = true, lockShowIndicator = false, lockShowFailedAttempts = false)
        val look = LockLook.from(settings)
        val sway = swaylockCommand(look)
        assertTrue(sway.containsAll(listOf("-i", png, "-s", "fill", "--no-unlock-indicator")))
        assertFalse(sway.contains("--ring-color"))
        assertFalse(sway.contains("-F"))
        assertEquals(listOf("i3lock", "-c", "1b1d2a", "-i", png, "-e", "-u"), i3lockCommand(look))
    }

    @Test fun i3lockSkipsNonPngAndMissingWallpapers() {
        val jpg = tmp.newFile("duvar.jpg").absolutePath
        assertFalse(i3lockCommand(LockLook.from(LauncherSettings(wallpaperPath = jpg, lockUseWallpaper = true))).contains("-i"))
        assertTrue(swaylockCommand(LockLook.from(LauncherSettings(wallpaperPath = jpg, lockUseWallpaper = true))).contains(jpg))
        assertNull(LockLook.from(LauncherSettings(wallpaperPath = "/yok/duvar.png", lockUseWallpaper = true)).wallpaper)
    }

    @Test fun malformedColorsNeverReachTheLocker() {
        // A hand-edited settings file must not turn into extra locker arguments.
        val settings = LauncherSettings(lockColor = "red; rm -rf", lockAccent = "#12345").sanitized()
        assertEquals(LauncherSettings.DEFAULT_LOCK_COLOR, settings.lockColor)
        assertEquals(LauncherSettings.DEFAULT_LOCK_ACCENT, settings.lockAccent)
        assertEquals("1b1d2a", swaylockCommand(LockLook(color = "nope"))[3])
        assertEquals("#AABBCC", normalizeHexColor("abc"))
        assertNull(normalizeHexColor("#GG0000"))
    }

    @Test fun customizerAppliesValidAndReportsInvalid() {
        val start = LauncherSettings()
        val result = LockerCustomizer.applyChanges(start, mapOf("background_color" to "#000", "accent_color" to "pembe", "use_wallpaper" to true))
        assertEquals("#000000", result.settings.lockColor)
        assertTrue(result.settings.lockUseWallpaper)
        assertEquals(listOf("arka plan rengi", "duvar kâğıdı"), result.changed)
        assertEquals(listOf("halka rengi"), result.rejected)
    }

    @Test fun resetThenChange() {
        val styled = LauncherSettings(lockColor = "#2A1446", lockShowIndicator = false, columns = 9)
        val result = LockerCustomizer.applyChanges(styled, mapOf("reset" to true, "accent_color" to "#FF375F"))
        assertEquals(LauncherSettings.DEFAULT_LOCK_COLOR, result.settings.lockColor)
        assertTrue(result.settings.lockShowIndicator)
        assertEquals("#FF375F", result.settings.lockAccent)
        assertEquals(9, result.settings.columns)
    }

    @Test fun toolReportsUnstyledLocker() {
        var settings = LauncherSettings()
        val lock = LockerCustomizer(read = { settings }, update = { settings = it(settings) }, locker = { "light-locker" })
        val outcome = lock.apply(mapOf("background_color" to "#0B1A3A"))
        assertTrue(outcome.ok)
        assertTrue(outcome.text.contains("swaylock"))
        assertEquals("#0B1A3A", settings.lockColor)
        assertTrue(lock.current().contains("kilitleyici=light-locker (görünüm"))
        assertFalse(lock.apply(mapOf("background_color" to "#0B1A3A")).text.contains("Kaydedildi"))
    }
}
