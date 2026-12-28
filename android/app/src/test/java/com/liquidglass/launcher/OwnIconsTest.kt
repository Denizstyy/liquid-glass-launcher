package com.liquidglass.launcher

import android.content.ComponentName
import android.content.IntentFilter
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.liquidglass.launcher.data.apps.IconPackManager
import com.liquidglass.launcher.data.apps.OwnIcon
import com.liquidglass.launcher.data.apps.OwnPictures
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.screens.home.Overlay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.lang.reflect.Proxy
import java.nio.file.Files

/** Icons the user picks for single apps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi")
class OwnIconsTest : LauncherFlows() {

    private val state get() = vm.uiState.value
    private val cache get() = app.container.iconCache

    private fun middle(info: AppInfo, px: Int = 96): Int = runBlocking { cache.load(info, px) }!!.asAndroidBitmap().getPixel(px / 2, px / 2)

    private fun png(width: Int, height: Int, colour: (Int) -> Int): ByteArray {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (x in 0 until width) for (y in 0 until height) b.setPixel(x, y, colour(x))
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** An installed icon pack whose drawings are plain colours. */
    private fun installPack(pkg: String, label: String, drawings: Map<String, Int>, vararg files: Pair<String, String>) {
        val spm = shadowOf(app.packageManager)
        val component = ComponentName(pkg, "$pkg.Main")
        spm.addActivityIfNotPresent(component)
        spm.addIntentFilterForActivity(component, IntentFilter(IconPackManager.PACK_ACTIONS.first()))
        spm.getInternalMutablePackageInfo(pkg).applicationInfo!!.nonLocalizedLabel = label
        val names = drawings.keys.toList()
        @Suppress("DEPRECATION")
        val resources = object : Resources(app.assets, app.resources.displayMetrics, app.resources.configuration) {
            override fun getIdentifier(name: String?, defType: String?, defPackage: String?): Int = when (defType) {
                "drawable" -> names.indexOf(name) + 1
                "xml" -> files.indexOfFirst { it.first == name }.let { if (it < 0) 0 else 100 + it }
                else -> 0
            }
            override fun getXml(id: Int): XmlResourceParser {
                val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(files[id - 100].second)) }
                return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(XmlResourceParser::class.java)) { _, method, args ->
                    if (method.name == "close") null else XmlPullParser::class.java.getMethod(method.name, *method.parameterTypes).invoke(parser, *args.orEmpty())
                } as XmlResourceParser
            }
            override fun getDrawableForDensity(id: Int, density: Int, theme: Theme?): Drawable = ColorDrawable(drawings.getValue(names[id - 1]))
        }
        @Suppress("UNCHECKED_CAST")
        (ShadowPackageManager::class.java.getDeclaredField("resources").apply { isAccessible = true }.get(spm) as MutableMap<String, Resources>)[pkg] = resources
    }

    @Test
    fun anIconOfAPackIsPickedForOneAppAndGivenBack() = launcher {
        val game = appOf("Oyun 1")
        val other = appOf("Oyun 2")
        installPack(
            "com.example.pack", "Renk Paketi", mapOf("kirmizi_oyun" to Color.RED, "mavi" to Color.BLUE, "yesil" to Color.GREEN),
            "appfilter" to """<resources><item component="ComponentInfo{${game.packageName}/${game.className}}" drawable="yesil"/></resources>""",
            "drawable" to """<resources><category title="Hepsi"/><item drawable="mavi"/><item drawable="kirmizi_oyun"/><item drawable="yok"/></resources>""",
        )
        val before = middle(other)
        assertEquals(listOf("yesil", "mavi", "kirmizi_oyun", "yok"), runBlocking { cache.packIcons("com.example.pack", game) }.map { it.name })

        vm.showAppActions(game)
        settle()
        rule.onNodeWithText("Kişiselleştir").performClick()
        settle()
        rule.onNodeWithText("İkonu Değiştir").performClick()
        waitFor("the pack") { state.iconPacks.isNotEmpty() }
        settle()
        picture("icon-picker")
        waitFor("its icons") { rule.onAllNodes(hasContentDescription("kirmizi oyun")).fetchSemanticsNodes().isNotEmpty() }
        settle()
        picture("icon-picker")
        rule.onNode(hasContentDescription("İkon ara")).performTextReplacement("kırmızı")
        settle()
        assertTrue(rule.onAllNodes(hasContentDescription("mavi")).fetchSemanticsNodes().isEmpty())
        rule.onNode(hasContentDescription("kirmizi oyun")).performClick()
        settle()
        assertEquals(Overlay.None, state.overlay)
        assertEquals("pack:com.example.pack/kirmizi_oyun", state.settings.appIcons[game.key])
        assertEquals(Color.RED, middle(game))
        assertEquals("only that one changes", before, middle(other))

        // A reset keeps it, a hidden app's stays out of the backup.
        vm.resetSettings()
        assertEquals(Color.RED, middle(game))
        val hidden = PhoneBackup.create(state.settings.copy(hiddenApps = listOf(game.key)), state.layout, state.apps, "1")
        assertFalse(game.key in hidden.toString())

        vm.dismissOverlay()
        vm.askNewIcon(game)
        settle()
        rule.onNodeWithText("Kendi ikonuna dön").performClick()
        settle()
        assertTrue(state.settings.appIcons.isEmpty())
        assertFalse(middle(game) == Color.RED)
    }

    @Test
    fun aPictureBecomesAnIcon() = launcher {
        val game = appOf("Oyun 3")
        vm.askNewIcon(game)
        settle()
        picture("icon-picker-no-pack")
        rule.onNodeWithText("Fotoğraflardan seç").performClick()
        val uri = Uri.parse("content://photos/1")
        shadowOf(app.contentResolver).registerInputStream(uri, ByteArrayInputStream(png(300, 100) { if (it in 100..199) Color.BLUE else Color.RED }))
        vm.useIconPicture(uri)
        waitFor("the picture") { game.key in state.settings.appIcons }
        settle()
        assertEquals(Overlay.None, state.overlay)
        assertEquals("the middle of it", Color.BLUE, middle(game))

        // One whose file is gone looks like the others again.
        vm.updateSettings { it.copy(appIcons = mapOf(game.key to "picture:0")) }
        assertFalse(middle(game) == Color.BLUE)
    }

    @Test
    fun picturesAreKeptAsSmallSquares() {
        val dir = Files.createTempDirectory("ikon").toFile()
        val pictures = OwnPictures(dir)
        val icon = pictures.save(png(900, 1200) { Color.GREEN }, emptySet())
        val kept = checkNotNull(pictures.load(icon.id))
        assertEquals(kept.width, kept.height)
        assertTrue(kept.width in 200..512)
        assertThrows(IOException::class.java) { pictures.save("bu bir resim değil".toByteArray(), emptySet()) }
        repeat(40) { pictures.save(png(8, 8) { Color.RED }, setOf(icon.id)) }
        assertTrue(dir.list()!!.size < 40)
        assertTrue("one in use stays", pictures.load(icon.id) != null)
    }

    @Test
    fun whatTheSettingsKeepIsReadBackOrLeftAlone() {
        for (icon in listOf(OwnIcon.FromPack("a.b", "c_d"), OwnIcon.Picture("12ab-34"))) assertEquals(icon, OwnIcon.of(icon.text))
        for (bad in listOf("", "pack:", "pack:a", "pack:a/", "picture:", "picture:../../x", "mavi")) assertNull(bad, OwnIcon.of(bad))
    }

    @Test
    fun aPhotoHangsOnTheHomeScreen() = launcher {
        vm.addBuiltInWidget(com.liquidglass.launcher.model.BuiltInWidgetType.PHOTO, 4, 2)
        settle()
        picture("photo-empty")
        fun photo() = state.layout.pages.flatMap { it.items }.filterIsInstance<com.liquidglass.launcher.model.HomeItem.BuiltInWidget>().single { it.type == com.liquidglass.launcher.model.BuiltInWidgetType.PHOTO }
        val uri = Uri.parse("content://gallery/photo")
        shadowOf(app.contentResolver).registerInputStream(uri, png(1600, 800) { x -> if (x < 800) Color.RED else Color.BLUE }.inputStream())
        vm.useIconPicture(uri)
        waitFor("the photo") { photo().text.isNotEmpty() }
        waitFor("it to be read") { settle(); app.container.photos.ready(photo().text) != null }
        settle()
        picture("photo")
        val kept = checkNotNull(app.container.photos.load(photo().text))
        assertEquals("the whole picture, made smaller", 1280 to 640, kept.width to kept.height)
        assertTrue("no icon was changed", state.settings.appIcons.isEmpty())
        assertNull(app.container.photos.load("../ikonlar/x"))
        assertNull(app.container.photos.load("0"))
    }
}
