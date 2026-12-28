package com.liquidglass.launcher

import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockStyle
import com.liquidglass.launcher.model.MotionLevel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What version 1.11 left on the phone still reads as it was. The texts are frozen: never bring them
 * up to date; a change that breaks them would cost people their home screen with an update.
 */
class UpgradeTest {
    // As in the app's container.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true }

    @Test fun homeScreenOf1_11() {
        val stored = """{"pages":[{"id":"p1","items":[
            {"type":"builtin_widget","id":"w1","widgetType":"CLOCK_DATE","x":0,"y":0,"spanX":4,"spanY":2},
            {"type":"app","id":"a1","appKey":"com.a/com.a.Main#0","x":0,"y":2},
            {"type":"folder","id":"f1","folder":{"id":"g1","name":"Oyunlar","appKeys":["com.b/com.b.Main#0","com.c/com.c.Main#0"]},"x":1,"y":2},
            {"type":"android_widget","id":"w2","appWidgetId":17,"provider":"com.d/com.d.W","x":0,"y":3,"spanX":2,"spanY":2}
            ]},{"id":"p2","items":[]}],"dock":[{"type":"app","id":"d1","appKey":"com.e/com.e.Main#0","x":0,"y":0}],
            "knownAppKeys":["com.a/com.a.Main#0","com.e/com.e.Main#0"],"version":2}"""
        val layout = json.decodeFromString(LauncherLayout.serializer(), stored)
        assertEquals(
            listOf(
                HomeItem.BuiltInWidget("w1", BuiltInWidgetType.CLOCK_DATE, 0, 0, 4, 2),
                HomeItem.App("a1", "com.a/com.a.Main#0", 0, 2),
                HomeItem.Folder("f1", FolderItem("g1", "Oyunlar", listOf("com.b/com.b.Main#0", "com.c/com.c.Main#0")), 1, 2),
                HomeItem.AndroidWidget("w2", 17, "com.d/com.d.W", 0, 3, 2, 2),
            ),
            layout.pages.first().items,
        )
        assertEquals(2, layout.pages.size)
        assertEquals(listOf(HomeItem.App("d1", "com.e/com.e.Main#0")), layout.dock)
        assertEquals(layout, json.decodeFromString(LauncherLayout.serializer(), json.encodeToString(LauncherLayout.serializer(), layout)))
    }

    @Test fun settingsOf1_11() {
        val stored = """{"blurIntensity":0.25,"refractionStrength":0.55,"glassAlpha":0.8,"rimIntensity":0.7,"gridPreset":"GRID_4X6",
            "iconScale":1.1,"iconShape":"SQUIRCLE","showLabels":false,"themeMode":"DARK_GLASS","backdropSource":"SYSTEM_WALLPAPER",
            "enableNoise":true,"wallpaperPermissionAsked":true,"notificationBadges":false,"doubleTapLock":true,"lockScreenEnabled":true,
            "lockClockStyle":"${LockClockStyle.THIN.name}","lockClockColor":"#FFCC00","lockDim":0.3,"lockMessage":"Merhaba",
            "motionLevel":"REDUCED","assistantEnabled":false,"tiniKeepLoaded":false,"autoUpdate":true,"codeMode":false}"""
        val read = json.decodeFromString(LauncherSettings.serializer(), stored).sanitized()
        assertEquals(
            LauncherSettings(
                blurIntensity = 0.25f, glassAlpha = 0.8f, iconScale = 1.1f, showLabels = false,
                themeMode = GlassThemeMode.DARK_GLASS, wallpaperPermissionAsked = true,
                notificationBadges = false, doubleTapLock = true, lockScreenEnabled = true, lockClockColor = "#FFCC00",
                lockDim = 0.3f, lockMessage = "Merhaba", motionLevel = MotionLevel.REDUCED, assistantEnabled = false, tiniKeepLoaded = false,
            ),
            read,
        )
    }
}
