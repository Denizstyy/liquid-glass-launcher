package com.liquidglass.launcher

import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

/** Boots the real launcher activity and lets it compose for a while; fails on any crash. */
@RunWith(RobolectricTestRunner::class)
class LaunchSmokeTest {

    private fun boot() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            repeat(40) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
                Thread.sleep(25)
            }
            scenario.onActivity { activity ->
                activity.window.decorView.let { v ->
                    v.measure(
                        android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(2340, android.view.View.MeasureSpec.EXACTLY),
                    )
                    v.layout(0, 0, 1080, 2340)
                    val bmp = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888)
                    v.draw(android.graphics.Canvas(bmp))
                    val out = java.io.File("build/screenshots").apply { mkdirs() }
                    java.io.File(out, "android-home-api${android.os.Build.VERSION.SDK_INT}.png").outputStream().use {
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            }
            repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)) }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test @Config(sdk = [35]) fun launches_api35() = boot()
    @Test @Config(sdk = [33]) fun launches_api33() = boot()
    @Test @Config(sdk = [31]) fun launches_api31() = boot()
    @Test @Config(sdk = [28]) fun launches_api28() = boot()
}
