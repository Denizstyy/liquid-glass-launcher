package com.liquidglass.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.BatteryStatus
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MediaInfo
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.tini.AssistantActions
import com.liquidglass.tini.AssistantUiState
import com.liquidglass.tini.ChatMessage
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.Offer
import com.liquidglass.tini.TiniModelInfo
import com.liquidglass.desktop.state.Search
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.SearchGroup
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.desktop.system.WallpaperProcessor
import com.liquidglass.desktop.ui.LauncherActions
import com.liquidglass.desktop.ui.LauncherScreen
import com.liquidglass.desktop.ui.LocalIconResolver
import com.liquidglass.desktop.ui.SettingsActions
import com.liquidglass.desktop.ui.SettingsPanel
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.LayoutDirection
import org.jetbrains.skia.Image
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.Path as ComposePath
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Renders the real launcher UI off-screen with Skia (no display needed), checks it draws, and
 * stores the frames as screenshots for the website.
 */
class ScreenshotTest {

    private val outDir = File(System.getProperty("liquidglass.screenshotDir") ?: "build/screenshots").apply { mkdirs() }
    private val iconDir: File = Files.createTempDirectory("lgl-icons").toFile()

    private val specs = listOf(
        Triple("Web Tarayıcı", "WebBrowser", 210f), Triple("Dosyalar", "FileManager", 35f), Triple("Terminal", "TerminalEmulator", 150f),
        Triple("Ayarlar", "Settings", 230f), Triple("Metin Düzenleyici", "TextEditor", 50f), Triple("Hesap Makinesi", "Calculator", 20f),
        Triple("Takvim", "Calendar", 0f), Triple("Müzik", "Music", 330f), Triple("Fotoğraflar", "Photography", 280f),
        Triple("Video", "Video", 10f), Triple("Posta", "Email", 200f), Triple("Haritalar", "Utility", 120f),
        Triple("Notlar", "Utility", 48f), Triple("Saat", "Clock", 260f), Triple("Hava Durumu", "Utility", 190f),
        Triple("Kod Düzenleyici", "IDE", 215f), Triple("Çizim", "RasterGraphics", 300f), Triple("Belgeler", "WordProcessor", 220f),
        Triple("Tablolar", "Spreadsheet", 140f), Triple("Sunular", "Presentation", 25f), Triple("Sistem İzleyici", "Monitor", 100f),
        Triple("Diskler", "System", 270f), Triple("Yazılım", "PackageManager", 15f), Triple("Satranç", "Game", 30f),
        Triple("Kamera", "Video", 340f), Triple("Ses Kaydedici", "Recorder", 0f), Triple("Yedekleme", "Archiving", 175f),
        Triple("Ekran Görüntüsü", "Utility", 205f),
    )

    init {
        // Registers Skia as the Compose graphics backend before ImageBitmap/Canvas are used.
        ImageComposeScene(width = 4, height = 4).close()
    }

    private val apps: List<DesktopApp> = specs.mapIndexed { i, (name, category, hue) ->
        val file = File(iconDir, "icon$i.png")
        file.writeBytes(drawIcon(hue, i))
        fakeApp(name, categories = listOf(category), icon = file.absolutePath, comment = "$name uygulaması")
    }

    private fun drawIcon(hue: Float, variant: Int): ByteArray {
        val s = 256f
        val bmp = drawBitmap(256, 256) {
            drawRoundRect(
                Brush.verticalGradient(listOf(ComposeColor.hsv(hue, 0.5f, 1f), ComposeColor.hsv((hue + 30) % 360, 0.85f, 0.78f))),
                topLeft = Offset(8f, 8f),
                size = Size(240f, 240f),
                cornerRadius = CornerRadius(58f),
            )
            val white = ComposeColor.White.copy(alpha = 0.94f)
            val stroke = Stroke(width = 16f)
            when (variant % 6) {
                0 -> drawCircle(white, 62f, Offset(s / 2, s / 2), style = stroke)
                1 -> drawRoundRect(white, Offset(70f, 84f), Size(116f, 92f), CornerRadius(16f))
                2 -> drawPath(ComposePath().apply { moveTo(90f, 70f); lineTo(186f, 128f); lineTo(90f, 186f); close() }, white)
                3 -> {
                    drawCircle(white, 30f, Offset(s / 2, s / 2))
                    drawCircle(white, 66f, Offset(s / 2, s / 2), style = stroke)
                }
                4 -> for (k in 0 until 3) drawRoundRect(white, Offset(72f, 76f + k * 38f), Size(112f, 20f), CornerRadius(10f))
                else -> drawRoundRect(white, Offset(78f, 78f), Size(100f, 100f), CornerRadius(50f))
            }
        }
        return Image.makeFromBitmap(bmp.asSkiaBitmap()).encodeToData()!!.bytes
    }

    private fun drawBitmap(w: Int, h: Int, block: DrawScope.() -> Unit): ImageBitmap {
        val bmp = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, ComposeCanvas(bmp), Size(w.toFloat(), h.toFloat()), block)
        return bmp
    }

    private fun wallpaper(): Image {
        val bmp = drawBitmap(1600, 1000) {
            drawRect(Brush.linearGradient(listOf(ComposeColor(0xFF1C2E6B), ComposeColor(0xFF5B2A86), ComposeColor(0xFF0E5C6E))))
            fun blob(color: ComposeColor, center: Offset, radius: Float) =
                drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = center, radius = radius), radius, center)
            blob(ComposeColor(0xFFFF6FB5), Offset(380f, 300f), 420f)
            blob(ComposeColor(0xFF3FD0FF), Offset(1250f, 720f), 520f)
            blob(ComposeColor(0xFFFFB443), Offset(980f, 180f), 300f)
        }
        return Image.makeFromBitmap(bmp.asSkiaBitmap())
    }

    private val noActions = object : LauncherActions {
        override fun launch(app: DesktopApp) = Unit
        override fun onQueryChange(query: String) = Unit
        override fun launchSelected() = Unit
        override fun setPage(page: Int) = Unit
        override fun setViewMode(mode: ViewMode) = Unit
        override fun openCategory(category: AppCategory?) = Unit
        override fun onBackgroundClick() = Unit
        override fun toggleFavorite(app: DesktopApp) = Unit
        override fun moveFavorite(app: DesktopApp, delta: Int) = Unit
        override fun toggleHome(app: DesktopApp) = Unit
        override fun openSettings(open: Boolean) = Unit
        override fun mediaPlayPause() = Unit
        override fun mediaNext() = Unit
        override fun mediaPrevious() = Unit
        override fun askAssistant(question: String?) = Unit
        override fun enterCodeMode() = Unit
        override fun exitCodeMode() = Unit
        override fun openSuggestion(tool: CodeSuggestion) = Unit
    }

    private val noSettings = object : SettingsActions {
        override fun close() = Unit
        override fun update(transform: (LauncherSettings) -> LauncherSettings) = Unit
        override fun pickWallpaper() = Unit
        override fun resetWallpaper() = Unit
        override fun setAutostart(enabled: Boolean) = Unit
        override fun rescan() = Unit
        override fun quit() = Unit
    }

    private fun baseState(theme: ThemeMode, blur: Int = 48): LauncherUiState {
        val settings = LauncherSettings(theme = theme, favorites = apps.take(7).map { it.id }, homeApps = apps.take(5).map { it.id }, blurRadius = blur)
        return LauncherUiState(
            loading = false,
            apps = apps,
            settings = settings,
            favorites = apps.take(7),
            homeApps = apps.take(5),
            suggestions = apps.drop(7).take(4),
            library = apps.groupBy { AppCategory.of(it) }.toList().sortedBy { it.first.ordinal },
            battery = BatteryStatus(76, charging = true),
            media = MediaInfo("player", "Gece Yarısı Şehri", "Cam Orkestrası", playing = true),
            wallpaper = WallpaperProcessor.fromImage(wallpaper(), blur, "test"),
        )
    }

    private val noAssistant = object : AssistantActions {
        override fun ask(text: String) = Unit
        override fun stop() = Unit
        override fun newChat() = Unit
        override fun close() = Unit
        override fun downloadModel() = Unit
        override fun cancelDownload() = Unit
        override fun startWithoutModel() = Unit
        override fun accept(messageId: Long) = Unit
    }

    private fun render(name: String, state: LauncherUiState, assistant: AssistantUiState? = null) {
        val resolver = IconResolver(targetPx = 128, env = emptyMap(), home = iconDir.path, themeOverride = "hicolor")
        // One thread owns the scene: composition, effects and rendering never run concurrently.
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val uiThread = executor.asCoroutineDispatcher()
        val scene = runBlocking(uiThread) { ImageComposeScene(width = 1600, height = 1000, density = Density(1f), coroutineContext = uiThread) {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalIconResolver provides resolver) {
                    LauncherScreen(
                        state = state,
                        actions = noActions,
                        searchFocus = FocusRequester(),
                        onSearchFocusChanged = {},
                        message = null,
                        settingsContent = { SettingsPanel(state.settings, autostart = true, hasBattery = true, actions = noSettings, toggleCommand = "liquid-glass-launcher", assistant = AssistantUiState(model = ModelState.Ready)) },
                        assistant = assistant,
                        assistantActions = noAssistant,
                    )
                }
            }
        } }
        var time = 0L
        var image: Image? = null
        repeat(60) {
            image = runBlocking(uiThread) { scene.render(time) }
            time += 50_000_000L
            Thread.sleep(40)
        }
        runBlocking(uiThread) { scene.close() }
        executor.shutdown()
        val bytes = image!!.encodeToData()!!.bytes
        File(outDir, "$name.png").writeBytes(bytes)
        // A blank or single-colour frame would compress to almost nothing.
        assertTrue("$name looks empty (${bytes.size} bytes)", bytes.size > 60_000)
    }

    @Test fun homeDark() = render("linux-home-dark", baseState(ThemeMode.DARK))

    @Test fun libraryLight() = render("linux-library-light", baseState(ThemeMode.LIGHT).copy(viewMode = ViewMode.LIBRARY))

    @Test fun search() {
        val s = baseState(ThemeMode.DARK)
        val groups = listOf(
            SearchGroup(Providers.APPS, "Uygulamalar", Search.rank(apps, "d", emptyMap()).take(4).map { SearchHit.App(it) }),
            SearchGroup(Providers.FILES, "Dosya ve klasörler", listOf(SearchHit.FileHit(java.io.File(System.getProperty("user.home"), "Belgeler/Deneme.odt"), folder = false))),
            SearchGroup(Providers.EMOJI, "Emoji ve semboller", listOf(SearchHit.Emoji("⭐", "yıldız"))),
        )
        render("linux-search", s.copy(query = "d", groups = groups, selectedIndex = 0))
    }

    @Test fun settings() = render("linux-settings", baseState(ThemeMode.DARK).copy(settingsOpen = true))

    @Test fun assistantChat() = render(
        "linux-assistant", baseState(ThemeMode.DARK),
        AssistantUiState(
            open = true, busy = true, model = ModelState.Ready,
            messages = listOf(
                ChatMessage(1, fromUser = true, text = "Masaüstümü koyu yap, simgeleri büyüt"),
                ChatMessage(
                    2, fromUser = false, text = "Masaüstünü değiştirdim: tema, simge boyutu. Beğenmezsen \"geri al\" de.",
                    changes = listOf("Masaüstü: tema, simge boyutu"),
                ),
                ChatMessage(3, fromUser = true, text = "10 dakika sonra çayı hatırlat"),
                ChatMessage(4, fromUser = false, text = "10 dakika sonra hatırlatacağım: \"Çayı\"."),
                ChatMessage(5, fromUser = true, text = "Dolar kaç lira?"),
                ChatMessage(
                    6, fromUser = false, text = com.liquidglass.desktop.ai.DesktopTini.notOnline,
                    offer = Offer("Web'de ara", DeviceCommand.Search(DeviceCommand.Site.WEB, "Dolar kaç lira")),
                ),
                ChatMessage(7, fromUser = true, text = "Bana kısa bir hikâye anlat"),
                ChatMessage(8, fromUser = false, text = "Bir zamanlar camdan bir şehir varmış;", streaming = true),
            ),
        ),
    )

    @Test fun assistantModelForm() = render(
        "linux-assistant-model", baseState(ThemeMode.LIGHT),
        AssistantUiState(open = true, model = ModelState.Downloading(512_000_000, TiniModelInfo.SIZE)),
    )

    @Test fun assistantWithoutModel() = render(
        "linux-assistant-early", baseState(ThemeMode.LIGHT),
        AssistantUiState(
            open = true, early = true, model = ModelState.Downloading(512_000_000, TiniModelInfo.SIZE),
            messages = listOf(ChatMessage(1, fromUser = true, text = "250'nin yüzde 18'i kaç?"), ChatMessage(2, fromUser = false, text = "250'nin %18'i = 45")),
        ),
    )
}
