package com.liquidglass.launcher

import com.liquidglass.launcher.ai.AiEngine
import com.liquidglass.launcher.customize.PhoneCustomizer
import com.liquidglass.launcher.model.BackdropSource
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone options Tini can change, without the model or Android. */
class PhoneCustomizerTest {

    @Test fun appliesEveryKindOfValue() {
        val result = PhoneCustomizer.applyChanges(
            LauncherSettings(),
            mapOf(
                "theme" to "DARK",
                "background" to "aurora",
                "blur" to 0.9,
                "icon_size" to "large",
                "show_labels" to false,
                "grid" to "5 × 6",
                "motion" to "reduced",
                "grain" to false,
            ),
        )
        val s = result.settings
        assertEquals(GlassThemeMode.DARK_GLASS, s.themeMode)
        assertEquals(BackdropSource.LIQUID_AURORA, s.backdropSource)
        assertEquals(0.9f, s.blurIntensity, 0.0001f)
        assertEquals(PhoneCustomizer.IconSize.LARGE.scale, s.iconScale, 0.0001f)
        assertFalse(s.showLabels)
        assertEquals(GridPreset.GRID_5X6, s.gridPreset)
        assertEquals(MotionLevel.REDUCED, s.motionLevel)
        assertFalse(s.enableNoise)
        assertTrue(result.rejected.isEmpty())
        assertEquals(8, result.changed.size)
        assertNull(result.wallpaper)
    }

    @Test fun rejectsBadValuesClampsAndKeepsGoodOnes() {
        val result = PhoneCustomizer.applyChanges(
            LauncherSettings(),
            mapOf("theme" to "pembe", "grid" to "9x9", "glass_opacity" to 4.0, "badges" to "hayır", "wallpaper_color" to "mavi"),
        )
        assertEquals(GlassThemeMode.AUTO_WALLPAPER, result.settings.themeMode)
        assertEquals(1f, result.settings.glassAlpha, 0.0001f)
        assertTrue(result.settings.notificationBadges)
        assertEquals(listOf("tema", "ızgara", "bildirim sayıları", "duvar kâğıdı rengi"), result.rejected)
        assertEquals(listOf("cam yoğunluğu"), result.changed)
        assertNull(result.wallpaper)
    }

    @Test fun wallpaperIsPaintedAndTheGlassShowsIt() {
        var settings = LauncherSettings(backdropSource = BackdropSource.LIQUID_AURORA)
        var painted: Pair<Int, Int>? = null
        val phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { a, b -> painted = a to b; true })
        val outcome = phone.apply(mapOf("wallpaper_color" to "#1a2b3c", "wallpaper_color2" to "fff"))
        assertTrue(outcome.ok)
        assertEquals(0x1A2B3C to 0xFFFFFF, painted)
        assertEquals(BackdropSource.SYSTEM_WALLPAPER, settings.backdropSource)
        assertEquals("Telefon: duvar kâğıdı, arka plan", outcome.summary)
        // One colour paints a plain wallpaper.
        phone.apply(mapOf("wallpaper_color" to "#FF7A1A"))
        assertEquals(0xFF7A1A to 0xFF7A1A, painted)
    }

    @Test fun refusedWallpaperIsReported() {
        var settings = LauncherSettings()
        val phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { _, _ -> throw SecurityException("no") })
        val outcome = phone.apply(mapOf("wallpaper_color" to "#000000"))
        assertFalse(outcome.ok)
        assertTrue(outcome.text.contains("Android izin vermedi"))
        assertEquals(LauncherSettings(), settings)
    }

    @Test fun resetKeepsLayoutAndPermissions() {
        val styled = LauncherSettings(themeMode = GlassThemeMode.LIGHT_GLASS, iconScale = 0.85f, gridPreset = GridPreset.GRID_5X6, lockScreenEnabled = true)
        val s = PhoneCustomizer.applyChanges(styled, mapOf("reset" to true)).settings
        assertEquals(GlassThemeMode.AUTO_WALLPAPER, s.themeMode)
        assertEquals(1f, s.iconScale, 0.0001f)
        assertEquals(GridPreset.GRID_5X6, s.gridPreset)
        assertTrue(s.lockScreenEnabled)
    }

    @Test fun describesInTheToolsOwnWords() {
        val line = PhoneCustomizer.describe(LauncherSettings(iconScale = 0.86f))
        assertTrue(line, line.contains("theme=auto") && line.contains("icon_size=small") && line.contains("grid=4x6"))
    }

    @Test fun phoneWordsAreRecognised() {
        listOf(
            "Ana ekranımı koyu yap", "duvar kağıdımı mor yap", "temayı değiştir", "simgeleri büyüt",
            "animasyonları azalt", "camı daha şeffaf yap", "telefonumu özelleştir",
        ).forEach { assertTrue(it, AiEngine.aboutPhone(it)) }
        listOf("Kamerayı aç", "sistematik düşün", "ekonomi nasıl", "merhaba", "camii nerede").forEach { assertFalse(it, AiEngine.aboutPhone(it)) }
    }

    @Test fun rarelyChangedOptionsOnlyWhenNamed() {
        val all = PhoneCustomizer(read = { LauncherSettings() }, update = {}, setWallpaper = { _, _ -> true }).options
        val dark = AiEngine.offeredPhoneOptions("ana ekranı koyu yap", all).keys
        assertTrue("theme" in dark)
        assertFalse("grid" in dark)
        assertFalse("reset" in dark)
        assertTrue("grid" in AiEngine.offeredPhoneOptions("ana ekranda 5 sütun olsun", all))
        assertTrue("wallpaper_color" in AiEngine.offeredPhoneOptions("duvar kağıdını mor yap", all))
    }

    @Test fun namedWallpaperColoursWin() {
        val fixed = AiEngine.withNamedWallpaperColors(mapOf("wallpaper_color" to "#FF8C00"), "Duvar kağıdımı mordan turuncuya geçir")
        assertEquals("#7B3FD1", fixed["wallpaper_color"])
        assertEquals("#FF8A1F", fixed["wallpaper_color2"])
        // One colour said: the model's exact shade is kept.
        assertEquals(mapOf<String, Any?>("wallpaper_color" to "#112233"), AiEngine.withNamedWallpaperColors(mapOf("wallpaper_color" to "#112233"), "duvar kağıdını mavi yap"))
        // No wallpaper asked: nothing is added.
        assertEquals(mapOf<String, Any?>("theme" to "dark"), AiEngine.withNamedWallpaperColors(mapOf("theme" to "dark"), "kırmızıdan maviye"))
        assertEquals(emptyList<String>(), AiEngine.namedColors("moralim bozuk, maviş"))
    }

    @Test fun themeIsOfferedOnlyWhenAsked() {
        val all = PhoneCustomizer(read = { LauncherSettings() }, update = {}, setWallpaper = { _, _ -> true }).options
        assertFalse("theme" in AiEngine.offeredPhoneOptions("Duvar kağıdımı mordan turuncuya geçen bir renk yap", all))
        assertTrue("theme" in AiEngine.offeredPhoneOptions("Ana ekranımı koyu cam yap", all))
    }

    @Test fun plainWordsAreReadToo() {
        assertEquals(mapOf<String, Any?>("icon_size" to "large", "motion" to "reduced"), AiEngine.spokenPhoneChoices("Simgeleri büyüt, animasyonları azalt"))
        assertEquals(mapOf<String, Any?>("theme" to "dark"), AiEngine.spokenPhoneChoices("Ana ekranımı koyu cam yap"))
        assertEquals(mapOf<String, Any?>("icon_size" to "small", "theme" to "light"), AiEngine.spokenPhoneChoices("ikonlar küçük olsun, açık tema"))
        assertTrue(AiEngine.spokenPhoneChoices("duvar kağıdını mor yap").isEmpty())
    }

    @Test fun toolIsWellFormed() {
        val all = PhoneCustomizer(read = { LauncherSettings() }, update = {}, setWallpaper = { _, _ -> true }).options
        val tools = AiEngine.toolsFor(all, AiEngine.Target.PHONE).toString()
        assertTrue(tools.contains("\"name\":\"customize_phone\""))
        assertFalse(tools.contains("customize_lock_screen"))
        assertTrue(tools.contains("\"enum\":[\"auto\",\"dark\",\"light\"]"))
    }
}
