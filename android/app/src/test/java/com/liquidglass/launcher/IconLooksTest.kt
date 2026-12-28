package com.liquidglass.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.apps.IconLooks
import com.liquidglass.launcher.data.apps.IconPaint
import com.liquidglass.launcher.model.IconLook
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.glass.iconPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Dark, clear and tinted icons, from what kinds of icons there are. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconLooksTest {

    private val size = 180
    private val s = size.toFloat()

    private fun bitmap(draw: Canvas.(Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(Paint(Paint.ANTI_ALIAS_FLAG)) }

    private fun drawable(draw: Canvas.(Paint) -> Unit): Drawable =
        BitmapDrawable(ApplicationProvider.getApplicationContext<LauncherApplication>().resources, bitmap(draw))

    /** Cut to the default shape, as the icon cache does it. */
    private fun flat(front: Drawable?, back: Canvas.(Paint) -> Unit) = bitmap {
        clipPath(IconShape.SQUIRCLE.iconPath(s))
        back(it)
        front?.setBounds(-size / 4, -size / 4, size + size / 4, size + size / 4)
        front?.draw(this)
    }

    /** White ring on green, a red and yellow sign on white, a picture, a flat blue square with a white bar, a free outline. */
    private fun icons(): List<Pair<Bitmap, Drawable?>> {
        val ring = drawable { it.color = Color.WHITE; it.style = Paint.Style.STROKE; it.strokeWidth = 14f; drawCircle(s / 2, s / 2, 34f, it) }
        val sign = drawable {
            it.color = 0xFFE53935.toInt(); drawCircle(s / 2 - 14, s / 2, 26f, it)
            it.color = 0xFFFDD835.toInt(); drawCircle(s / 2 + 18, s / 2, 18f, it)
        }
        val photo: Canvas.(Paint) -> Unit = {
            it.shader = LinearGradient(0f, 0f, s, s, Color.MAGENTA, Color.CYAN, Shader.TileMode.CLAMP)
            drawPaint(it)
        }
        val star = bitmap {
            it.color = 0xFFFF9800.toInt()
            drawPath(Path().apply { moveTo(s / 2, 0f); lineTo(s, s); lineTo(0f, s * 0.4f); lineTo(s, s * 0.4f); lineTo(0f, s); close() }, it)
        }
        return listOf(
            flat(ring) { drawColor(0xFF1FA855.toInt()) } to AdaptiveIconDrawable(ColorDrawable(0xFF1FA855.toInt()), ring),
            flat(sign) { drawColor(Color.WHITE) } to AdaptiveIconDrawable(ColorDrawable(Color.WHITE), sign),
            flat(null, photo) to null,
            flat(null) { drawColor(0xFF1565C0.toInt()); it.color = Color.WHITE; drawRect(50f, 75f, 130f, 105f, it) } to null,
            star to null,
            // Black on white, and white on a plate that runs from blue to violet.
            flat(null) { drawColor(Color.WHITE); it.color = Color.BLACK; drawRect(50f, 75f, 130f, 105f, it) } to null,
            flat(null) {
                it.shader = LinearGradient(0f, 0f, 0f, s, 0xFF2196F3.toInt(), 0xFF673AB7.toInt(), Shader.TileMode.CLAMP)
                drawPaint(it)
                it.shader = null
                it.color = Color.WHITE
                drawCircle(s / 2, s / 2, 40f, it)
            } to null,
        )
    }

    private fun paint(icon: Pair<Bitmap, Drawable?>, look: IconLook) =
        IconLooks.paint(icon.first, icon.second, IconShape.SQUIRCLE, IconPaint(look, tint = 0xFF7A1FA2.toInt()))

    @Test fun picture() {
        val rows = IconLook.entries.map { look -> icons().map { paint(it, look) } }
        val sheet = Bitmap.createBitmap(size * 7 + 160, size * 4 + 100, Bitmap.Config.ARGB_8888)
        Canvas(sheet).apply {
            drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, sheet.width.toFloat(), 0f, 0xFF24406E.toInt(), 0xFF8E3B75.toInt(), Shader.TileMode.CLAMP) })
            rows.forEachIndexed { y, row -> row.forEachIndexed { x, b -> drawBitmap(b, 20f + x * (size + 20), 20f + y * (size + 20), null) } }
        }
        File("build/screenshots").apply { mkdirs() }.resolve("icon-looks.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theUsualLookIsLeftAlone() = icons().forEach { assertSame(it.first, paint(it, IconLook.COLOR)) }

    @Test fun aWhiteSignTakesItsPlatesColourOnADarkOne() {
        val dark = paint(icons()[0], IconLook.DARK)
        val onRing = dark.getPixel(size / 2 + 51, size / 2)
        assertTrue("green", Color.green(onRing) > Color.red(onRing) + 40 && Color.green(onRing) > 200)
        val plate = dark.getPixel(size / 2, size / 2)
        assertTrue("dark behind it", Color.red(plate) < 60 && Color.green(plate) < 60 && Color.alpha(plate) == 255)
        // One with colours keeps them.
        val red = paint(icons()[1], IconLook.DARK).getPixel(size / 2 - 40, size / 2)
        assertTrue(Color.red(red) > 200 && Color.green(red) < 90)
    }

    @Test fun flatIconsGiveUpTheirSignsAndPicturesStay() {
        val black = paint(icons()[5], IconLook.DARK)
        assertTrue("a black sign is readable on the dark plate", Color.red(black.getPixel(size / 2, size / 2)) > 150)
        val fade = paint(icons()[6], IconLook.CLEAR)
        assertEquals(255, Color.alpha(fade.getPixel(size / 2, size / 2)))
        for (y in listOf(30, 150)) assertTrue("no plate left at $y", Color.alpha(fade.getPixel(size / 2, y)) < 140)
        val star = paint(icons()[4], IconLook.CLEAR)
        assertTrue("it got a plate", Color.alpha(star.getPixel(20, size / 2)) in 20..140)
        assertEquals("a picture is still whole", 255, Color.alpha(paint(icons()[2], IconLook.TINTED).getPixel(size / 2, size / 2)))
    }

    @Test fun clearIconsLetTheWallpaperThroughAroundAWhiteSign() {
        for (i in listOf(0, 3)) {
            val clear = paint(icons()[i], IconLook.CLEAR)
            val beside = clear.getPixel(30, size / 2 + 50)
            assertTrue("$i see-through", Color.alpha(beside) in 20..140)
        }
        assertEquals(255, Color.alpha(paint(icons()[3], IconLook.CLEAR).getPixel(size / 2, size / 2)))
        assertEquals(Color.WHITE, paint(icons()[3], IconLook.CLEAR).getPixel(size / 2, size / 2))
    }

    @Test fun onlyWhatShowsRepaints() {
        val a = IconPaint(IconLook.DARK, tint = Color.RED)
        assertEquals(a.key, a.copy(tint = Color.BLUE, onLight = true).key)
        assertNotEquals(a.copy(look = IconLook.TINTED).key, a.copy(look = IconLook.TINTED, tint = Color.BLUE).key)
    }
}
