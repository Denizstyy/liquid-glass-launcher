package com.liquidglass.launcher

import android.content.Intent
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.lock.LockScreenActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Opens the lock screen in preview mode, renders it and checks it stays alive. */
@RunWith(RobolectricTestRunner::class)
class LockScreenSmokeTest {

    private fun preview() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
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
                java.io.File(out, "android-lock-api${android.os.Build.VERSION.SDK_INT}.png").outputStream().use {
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
}
