package com.liquidglass.launcher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.apps.PackPlate
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.glass.iconPath
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class IconShapeTest {

    private val size = 180
    private val app = ApplicationProvider.getApplicationContext<LauncherApplication>()

    private fun bitmap(draw: Canvas.(Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED }) }

    /** Whether each corner (top left, top right, bottom left, bottom right) is painted, 5% in from the edges. */
    private fun corners(b: Bitmap): List<Boolean> {
        val near = (size * 0.05f).toInt()
        val far = size - 1 - near
        return listOf(near to near, far to near, near to far, far to far).map { (x, y) -> Color.alpha(b.getPixel(x, y)) > 128 }
    }

    private fun rendered(shape: IconShape): Bitmap {
        val component = ComponentName("com.example.red", "com.example.red.Main")
        shadowOf(app.packageManager).apply {
            addActivityIfNotPresent(component)
            setUnbadgedApplicationIcon(component.packageName, AdaptiveIconDrawable(ColorDrawable(Color.RED), ColorDrawable(Color.TRANSPARENT)))
        }
        val info = AppInfo("com.example.red/com.example.red.Main", "com.example.red", "com.example.red.Main", "Red", AppCategory.entries.first(), false, 0, 0)
        app.container.iconCache.setIconShape(shape)
        val icon = runBlocking { app.container.iconCache.load(info, size) }!!.asAndroidBitmap()
        assertEquals("the app's own icon was drawn", Color.RED, icon.getPixel(size / 2, size / 2))
        return icon
    }

    @Test fun everyShapeCutsTheIconItsOwnWay() {
        val none = List(4) { false }
        assertEquals(none, corners(rendered(IconShape.CIRCLE)))
        assertEquals(List(4) { true }, corners(rendered(IconShape.SQUARE)))
        assertEquals("the point is at the bottom right", listOf(false, false, false, true), corners(rendered(IconShape.TEARDROP)))
    }

    @Test fun theDefaultIsTheOutlineIconsAlwaysHad() {
        assertEquals(IconShape.SQUIRCLE, LauncherSettings().iconShape)
        val before = bitmap { drawPath(com.liquidglass.launcher.ui.glass.SquirclePaths.create(size.toFloat(), size.toFloat()), it) }
        assertTrue(before.sameAs(rendered(IconShape.SQUIRCLE)))
    }

    @Test fun packPlatesAreCutOnlyToShapesTheyFill() {
        val s = size.toFloat()
        val rounded = bitmap { drawRoundRect(10f, 10f, s - 10f, s - 10f, 36f, 36f, it) }
        assertEquals("margins are left out", android.graphics.Rect(10, 10, 170, 170), PackPlate.find(rounded, IconShape.CIRCLE))
        assertNotNull(PackPlate.find(rounded, IconShape.TEARDROP))
        assertNull("its corners are missing", PackPlate.find(rounded, IconShape.SQUARE))

        val round = bitmap { drawPath(IconShape.CIRCLE.iconPath(s), it) }
        assertNotNull(PackPlate.find(round, IconShape.CIRCLE))
        assertNull(PackPlate.find(round, IconShape.TEARDROP))

        val ring = bitmap { it.style = Paint.Style.STROKE; it.strokeWidth = 20f; drawCircle(s / 2, s / 2, s / 2 - 12f, it) }
        val glyph = bitmap { drawRect(60f, 5f, 120f, s - 5f, it) }
        val empty = bitmap { }
        for (free in listOf(ring, glyph, empty)) for (shape in IconShape.entries) assertNull(PackPlate.find(free, shape))
    }
}
