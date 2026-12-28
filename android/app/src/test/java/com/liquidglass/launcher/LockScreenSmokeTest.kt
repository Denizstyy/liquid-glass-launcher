package com.liquidglass.launcher

import android.content.Intent
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.lock.LockScreenActivity
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockFont
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.model.LockClockSize
import com.liquidglass.launcher.model.LockClockStyle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Opens the lock screen in preview mode, renders it and checks it stays alive. */
@RunWith(RobolectricTestRunner::class)
class LockScreenSmokeTest {

    private fun preview(settings: LauncherSettings? = null, name: String = "android-lock-api${android.os.Build.VERSION.SDK_INT}") {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (settings != null) {
            val prefs = (ctx as LauncherApplication).container.preferences
            kotlinx.coroutines.runBlocking { prefs.saveSettings(settings) }
        }
        val intent = Intent(ctx, LockScreenActivity::class.java).putExtra(LockScreenActivity.EXTRA_PREVIEW, true)
        ActivityScenario.launch<LockScreenActivity>(intent).use { scenario ->
            repeat(30) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
                Thread.sleep(20)
            }
            scenario.onActivity { activity ->
                val v = activity.window.decorView
                v.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(2340, android.view.View.MeasureSpec.EXACTLY),
                )
                v.layout(0, 0, 1080, 2340)
                val bmp = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(bmp))
                // Kept as a reference image (also used on the project website).
                val out = java.io.File("build/screenshots").apply { mkdirs() }
                java.io.File(out, "$name.png").outputStream().use {
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)) }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test @Config(sdk = [35]) fun preview_api35() = preview()
    @Test @Config(sdk = [33]) fun preview_api33() = preview()
    @Test @Config(sdk = [31]) fun preview_api31() = preview()
    @Test @Config(sdk = [28]) fun preview_api28() = preview()

    /** Every look option away from its default, as Claude or the settings screen would set them. */
    @Test @Config(sdk = [35]) fun styledPreview() = preview(
        LauncherSettings(
            lockClockStyle = LockClockStyle.BOLD,
            lockClockFont = LockClockFont.SERIF,
            lockClockSize = LockClockSize.LARGE,
            lockClockLayout = LockClockLayout.STACKED,
            lockClockColor = "#FFD3B0",
            lockTint = "#FF7A1A",
            lockDim = 0.6f,
            lockShowDate = false,
            lockShowInfoChips = false,
            lockShowShortcuts = false,
            lockMessage = "Bulursanız lütfen arayın",
        ),
        name = "android-lock-styled",
    )

    @Test @Config(sdk = [35]) fun theLessonAndTheWorkOfTheDay() {
        val all = java.time.DayOfWeek.entries.joinToString("\n") { "#${it.value}\n00.00-23.59 Matematik" }
        val today = java.time.LocalDate.now()
        val lists = listOf(
            com.liquidglass.launcher.model.HomeItem.BuiltInWidget("a", com.liquidglass.launcher.model.BuiltInWidgetType.TIMETABLE, text = all),
            com.liquidglass.launcher.model.HomeItem.BuiltInWidget("b", com.liquidglass.launcher.model.BuiltInWidgetType.TODO, y = 2, text = "Fizik ödevi ${today.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.forLanguageTag("tr-TR")))}\nEkmek al"),
        )
        val now = today.atTime(12, 0).atZone(java.time.ZoneId.systemDefault())
        assertEquals("Matematik", com.liquidglass.launcher.ui.widgets.lessonLine(lists, now)?.text)
        assertEquals(1, com.liquidglass.launcher.ui.widgets.dueCount(lists, today))
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>() as LauncherApplication
        kotlinx.coroutines.runBlocking { ctx.container.preferences.saveLayout(com.liquidglass.launcher.model.LauncherLayout(pages = listOf(com.liquidglass.launcher.model.HomePage("p", lists)))) }
        preview(LauncherSettings(lockShowToday = true), name = "lock-today")
    }
}
