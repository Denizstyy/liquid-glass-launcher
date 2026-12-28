package com.liquidglass.launcher

import com.liquidglass.launcher.model.PlainGlass
import com.liquidglass.launcher.model.PageTransition
import com.liquidglass.launcher.model.LabelColor
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.model.IconLook
import com.liquidglass.launcher.model.DockStyle
import com.liquidglass.launcher.model.AccentColor
import com.liquidglass.launcher.ai.PhoneTini
import com.liquidglass.tini.AiEngine
import com.liquidglass.tini.TiniDevice
import com.liquidglass.tini.Words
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
        ).forEach { assertTrue(it, PhoneTini.aboutLook(Words.fold(it))) }
        listOf("Kamerayı aç", "sistematik düşün", "ekonomi nasıl", "merhaba", "camii nerede").forEach { assertFalse(it, PhoneTini.aboutLook(Words.fold(it))) }
    }

    @Test fun rarelyChangedOptionsOnlyWhenNamed() {
        val all = PhoneCustomizer(read = { LauncherSettings() }, update = {}, setWallpaper = { _, _ -> true }).options
        val dark = PhoneTini.offered(TiniDevice.Look.LOOK, "ana ekranı koyu yap", all).keys
        assertTrue("theme" in dark)
        assertFalse("grid" in dark)
        assertFalse("reset" in dark)
        assertTrue("grid" in PhoneTini.offered(TiniDevice.Look.LOOK, "ana ekranda 5 sütun olsun", all))
        assertTrue("wallpaper_color" in PhoneTini.offered(TiniDevice.Look.LOOK, "duvar kağıdını mor yap", all))
    }

    @Test fun namedWallpaperColoursAreRead() {
        fun said(t: String) = PhoneTini.choices(TiniDevice.Look.LOOK, t)
        assertEquals(mapOf<String, Any?>("wallpaper_color" to "#7B3FD1", "wallpaper_color2" to "#FF8A1F"), said("Duvar kağıdımı mordan turuncuya geçir"))
        assertEquals(mapOf<String, Any?>("wallpaper_color" to "#1E7BFF"), said("duvar kağıdımı değiştir, mavi olsun"))
        // No wallpaper asked: nothing is added.
        assertEquals(emptyMap<String, Any?>(), said("kırmızıdan maviye"))
        assertEquals(emptyList<String>(), Words.colors("moralim bozuk, maviş"))
    }

    @Test fun themeIsOfferedOnlyWhenAsked() {
        val all = PhoneCustomizer(read = { LauncherSettings() }, update = {}, setWallpaper = { _, _ -> true }).options
        assertFalse("theme" in PhoneTini.offered(TiniDevice.Look.LOOK, "Duvar kağıdımı mordan turuncuya geçen bir renk yap", all))
        assertTrue("theme" in PhoneTini.offered(TiniDevice.Look.LOOK, "Ana ekranımı koyu cam yap", all))
    }

    @Test fun plainWordsAreReadToo() {
        assertEquals(mapOf<String, Any?>("icon_size" to "large", "motion" to "reduced"), PhoneTini.choices(TiniDevice.Look.LOOK, "Simgeleri büyüt, animasyonları azalt"))
        assertEquals(mapOf<String, Any?>("theme" to "dark"), PhoneTini.choices(TiniDevice.Look.LOOK, "Ana ekranımı koyu cam yap"))
        assertEquals(mapOf<String, Any?>("icon_size" to "small", "theme" to "light"), PhoneTini.choices(TiniDevice.Look.LOOK, "ikonlar küçük olsun, açık tema"))
        assertEquals(mapOf<String, Any?>("grid" to "5x6"), PhoneTini.choices(TiniDevice.Look.LOOK, "ızgarayı 5x6 yap"))
        // "büyüt" belongs to the words, not to the icons.
        assertEquals("small", PhoneTini.choices(TiniDevice.Look.LOOK, "simgeleri küçült, yazıları büyüt")["icon_size"])
        assertTrue(PhoneTini.saidPlainly(TiniDevice.Look.LOOK, "Simgeleri büyüt, animasyonları azalt"))
        // Something not understood: the model reads the whole sentence.
        assertFalse(PhoneTini.saidPlainly(TiniDevice.Look.LOOK, "simgeleri küçült, yazıları büyüt"))
        assertFalse(PhoneTini.saidPlainly(TiniDevice.Look.LOOK, "duvar kağıdımı en sevdiğim filmin mavisi yap"))
        assertEquals(mapOf<String, Any?>("wallpaper_color" to "#3FB8E0", "wallpaper_color2" to "#0B3C6F"), PhoneTini.choices(TiniDevice.Look.LOOK, "duvar kağıdımı deniz gibi yap"))
        val sunset = PhoneTini.choices(TiniDevice.Look.LOCK, "Kilit ekranımı gün batımı renklerine boya")
        assertEquals("#FF7A3D", sunset["tint_color"])
        assertEquals(setOf("tint_color", "clock_color"), sunset.keys)
        assertTrue(PhoneTini.saidPlainly(TiniDevice.Look.LOCK, "Kilit ekranımı gün batımı renklerine boya"))
    }

    @Test fun toolIsWellFormed() {
        val all = PhoneCustomizer(read = { LauncherSettings() }, update = {}, setWallpaper = { _, _ -> true }).options
        val tools = AiEngine(PhoneTini, { error("unused") }).toolsFor(all, TiniDevice.Look.LOOK).toString()
        assertTrue(tools.contains("\"name\":\"customize_phone\""))
        assertFalse(tools.contains("customize_lock_screen"))
        assertTrue(tools.contains("\"enum\":[\"auto\",\"dark\",\"light\"]"))
    }

    @Test fun newerLooksAreReadToo() {
        fun said(t: String) = PhoneTini.choices(TiniDevice.Look.LOOK, t)
        fun one(key: String, value: String, t: String) {
            assertTrue(t, PhoneTini.aboutLook(Words.fold(t)))
            assertEquals(t, mapOf<String, Any?>(key to value), said(t))
            assertTrue(t, PhoneTini.saidPlainly(TiniDevice.Look.LOOK, t))
        }
        one("icon_shape", "round", "simgeleri yuvarlak yap")
        one("icon_shape", "drop", "Damla simgeler olsun")
        one("icon_look", "dark", "Simgeleri koyu yap")
        one("icon_look", "clear", "ikonlar şeffaf olsun")
        one("accent", "#7B3FD1", "vurgu rengini mor yap")
        one("accent", "wallpaper", "Vurgu rengini duvar kağıdından al")
        one("dock", "clear", "dock'u zeminsiz yap")
        one("page_transition", "cube", "sayfa geçişi küp olsun")
        one("plain_glass", "always", "sade cam yap")
        one("plain_glass", "never", "sade camı kapat")
        assertEquals(mapOf<String, Any?>("icon_size" to "large", "theme" to "dark"), said("simgeleri büyüt ve koyu tema yap"))
        assertEquals(mapOf<String, Any?>("wallpaper_color" to "#1E7BFF", "accent" to "#7B3FD1"), said("duvar kağıdımı mavi, vurgu rengini mor yap"))
        assertEquals(mapOf<String, Any?>("wallpaper_color" to "#1E7BFF", "accent" to "#7B3FD1"), said("vurgu rengini mor, duvar kağıdımı mavi yap"))
    }

    @Test fun newerLooksAreApplied() {
        val result = PhoneCustomizer.applyChanges(
            LauncherSettings(),
            mapOf("icon_shape" to "round", "icon_look" to "tinted", "accent" to "#7B3FD1", "dock" to "wide", "page_transition" to "cube", "plain_glass" to "always"),
        )
        assertEquals(
            LauncherSettings(
                iconShape = IconShape.CIRCLE, iconLook = IconLook.TINTED, accentColor = AccentColor.PURPLE, dockStyle = DockStyle.WIDE,
                pageTransition = PageTransition.CUBE, plainGlass = PlainGlass.ALWAYS,
            ),
            result.settings,
        )
        assertEquals(6, result.changed.size)
        assertEquals(listOf("vurgu rengi"), PhoneCustomizer.applyChanges(LauncherSettings(), mapOf("accent" to "çok güzel")).rejected)
    }

    /** With only such a look changed, "sıfırla" used to answer that everything was as it was before. */
    @Test fun resetSeesEveryLook() {
        val d = LauncherSettings()
        listOf(
            d.copy(accentColor = AccentColor.RED), d.copy(dockStyle = DockStyle.CLEAR), d.copy(dockIconScale = 0.9f), d.copy(pageTransition = PageTransition.FADE),
            d.copy(plainGlass = PlainGlass.NEVER), d.copy(labelScale = 1.2f), d.copy(labelColor = LabelColor.DARK), d.copy(iconShape = IconShape.SQUARE),
        ).forEach { changed ->
            val result = PhoneCustomizer.applyChanges(changed, mapOf("reset" to true))
            assertEquals(d, result.settings)
            assertEquals(1, result.changed.size)
        }
    }

    @Test fun anyColourHasAnAccentNearIt() {
        mapOf("#1B2A6B" to AccentColor.BLUE, "#FFC93C" to AccentColor.ORANGE, "#2FB36A" to AccentColor.GREEN, "#0A0A0F" to AccentColor.GRAPHITE, "#F4F4F7" to AccentColor.GRAPHITE, "#E5243B" to AccentColor.RED, "#FF5FA2" to AccentColor.PINK)
            .forEach { (hex, accent) -> assertEquals(hex, accent, AccentColor.nearest(hex)) }
        AccentColor.entries.forEach { if (it.hex != null) assertEquals(it, AccentColor.nearest(it.hex)) }
    }
}
