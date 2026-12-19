package com.liquidglass.launcher.ui.theme

import com.liquidglass.launcher.data.registerSystemReceiver
import androidx.core.graphics.scale
import androidx.core.graphics.createBitmap
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.liquidglass.launcher.model.BackdropSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Brightness and color information extracted from the current backdrop. */
@Immutable
data class WallpaperPalette(
    val luminance: Float,
    val topLuminance: Float,
    val bottomLuminance: Float,
    val dominant: Color,
    val secondary: Color,
) {
    val isLight: Boolean get() = luminance > 0.55f
    val isTopLight: Boolean get() = topLuminance > 0.6f

    companion object {
        val Default = WallpaperPalette(0.18f, 0.18f, 0.18f, Color(0xFF1B2A4A), Color(0xFF3A1F5D))
    }
}

/** Images the glass refracts. [sharp] is null when the system wallpaper cannot be read. */
@Immutable
class WallpaperImages(
    val sharp: ImageBitmap?,
    /** Small CPU-blurred copy for API < 31 where RenderEffect is unavailable. */
    val blurredSmall: ImageBitmap?,
    val generation: Int,
) {
    companion object {
        val None = WallpaperImages(null, null, 0)
    }
}

@Immutable
data class WallpaperState(
    val palette: WallpaperPalette = WallpaperPalette.Default,
    val images: WallpaperImages = WallpaperImages.None,
    val source: BackdropSource = BackdropSource.SYSTEM_WALLPAPER,
    /** False when the platform refused access to the wallpaper bitmap. */
    val systemWallpaperReadable: Boolean = true,
)

/**
 * Loads the wallpaper (or the built-in aurora), derives a palette for contrast decisions and
 * keeps both fresh on ACTION_WALLPAPER_CHANGED / wallpaper color callbacks.
 */
class WallpaperRepository(context: Context, private val scope: CoroutineScope) {

    private val appContext = context.applicationContext
    private val wallpaperManager: WallpaperManager? = try {
        WallpaperManager.getInstance(appContext)
    } catch (e: RuntimeException) {
        null
    }

    private val _state = MutableStateFlow(WallpaperState())
    val state: StateFlow<WallpaperState> = _state.asStateFlow()

    private val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    @Volatile private var source: BackdropSource = BackdropSource.SYSTEM_WALLPAPER
    @Volatile private var fallbackBlur: Float = 0.6f
    private var generation = 0
    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refresh()
        }
    }

    fun start() {
        if (started) return
        started = true
        scope.launch {
            refreshRequests.debounce(250).collect { reload() }
        }
        @Suppress("DEPRECATION")
        val filter = IntentFilter(Intent.ACTION_WALLPAPER_CHANGED)
        appContext.registerSystemReceiver(receiver, filter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            try {
                wallpaperManager?.addOnColorsChangedListener(
                    { _, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) refresh() },
                    Handler(Looper.getMainLooper()),
                )
            } catch (e: RuntimeException) {
                Log.w(TAG, "Cannot observe wallpaper colors", e)
            }
        }
        refresh()
    }

    fun refresh() {
        refreshRequests.tryEmit(Unit)
    }

    /** Called on resume: retries if a permission may have been granted meanwhile. */
    fun refreshIfUnreadable() {
        if (!_state.value.systemWallpaperReadable || _state.value.images.sharp == null) refresh()
    }

    fun setSource(newSource: BackdropSource) {
        if (newSource == source) return
        source = newSource
        refresh()
    }

    fun setFallbackBlur(intensity: Float) {
        if (kotlin.math.abs(intensity - fallbackBlur) < 0.01f) return
        fallbackBlur = intensity
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) refresh()
    }

    private suspend fun reload() {
        val currentSource = source
        val result = withContext(Dispatchers.IO) {
            val metrics = appContext.resources.displayMetrics
            val screenW = max(1, min(metrics.widthPixels, metrics.heightPixels))
            val screenH = max(1, max(metrics.widthPixels, metrics.heightPixels))
            var readable = true
            val bitmap: Bitmap? = when (currentSource) {
                BackdropSource.LIQUID_AURORA -> createAurora(screenW, screenH)
                BackdropSource.SYSTEM_WALLPAPER -> try {
                    loadSystemWallpaper(screenW, screenH)
                } catch (e: SecurityException) {
                    readable = false
                    null
                }
            }
            Triple(bitmap, readable, screenW)
        }
        val (bitmap, readable, screenW) = result
        val processed = withContext(Dispatchers.Default) {
            if (bitmap == null) {
                null to (colorsPalette() ?: WallpaperPalette.Default)
            } else {
                val small = scaleToWidth(bitmap, 72)
                val palette = analyze(small)
                val blurred = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    val target = scaleToWidth(bitmap, max(64, screenW / 6))
                    val radius = (2 + fallbackBlur * 10f).roundToInt()
                    BoxBlur.blur(target, radius)
                } else {
                    null
                }
                if (small !== bitmap) small.recycle()
                blurred to palette
            }
        }
        generation++
        _state.update {
            WallpaperState(
                palette = processed.second,
                images = WallpaperImages(
                    sharp = bitmap?.also { it.prepareToDraw() }?.asImageBitmap(),
                    blurredSmall = processed.first?.asImageBitmap(),
                    generation = generation,
                ),
                source = currentSource,
                systemWallpaperReadable = readable,
            )
        }
    }

    /** @throws SecurityException when the platform forbids reading the wallpaper. */
    private fun loadSystemWallpaper(screenW: Int, screenH: Int): Bitmap? {
        val manager = wallpaperManager ?: return null
        if (manager.wallpaperInfo != null) {
            // Live wallpaper: there is no static bitmap; use its thumbnail-free fallback colors.
            return null
        }
        val drawable: Drawable = try {
            manager.drawable ?: return null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Wallpaper too large to decode")
            return null
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w(TAG, "Wallpaper read failed", e)
            return null
        }
        return try {
            drawableToBitmap(drawable, screenW, screenH)
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "OOM while scaling wallpaper")
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, screenW: Int, screenH: Int): Bitmap? {
        val iw = drawable.intrinsicWidth.takeIf { it > 0 } ?: screenW
        val ih = drawable.intrinsicHeight.takeIf { it > 0 } ?: screenH
        // Keep enough width for parallax, never more than ~1.3x the screen.
        val scale = min(1f, max(screenW * 1.3f / iw, screenH.toFloat() / ih))
        val w = max(1, (iw * scale).roundToInt())
        val h = max(1, (ih * scale).roundToInt())
        if (drawable is BitmapDrawable) {
            val raw = drawable.bitmap ?: return null
            // Hardware bitmaps cannot be read back for palette analysis or blurring.
            val src = if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) ?: return null else raw
            if (src.width == w && src.height == h && src.config == Bitmap.Config.ARGB_8888) {
                return src.copy(Bitmap.Config.ARGB_8888, false)
            }
            return src.scale(w, h)
        }
        val out = createBitmap(w, h)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(Canvas(out))
        return out
    }

    private fun colorsPalette(): WallpaperPalette? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        val colors = try {
            wallpaperManager?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        } catch (e: RuntimeException) {
            null
        } ?: return null
        val primary = Color(colors.primaryColor.toArgb())
        val secondary = colors.secondaryColor?.let { Color(it.toArgb()) } ?: primary
        var lum = relativeLuminance(primary)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val hints = colors.colorHints
            if (hints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0) lum = max(lum, 0.7f)
            if (hints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME != 0) lum = min(lum, 0.3f)
        }
        return WallpaperPalette(lum, lum, lum, primary, secondary)
    }

    private fun analyze(small: Bitmap): WallpaperPalette {
        val w = small.width
        val h = small.height
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        var total = 0.0
        var top = 0.0
        var topCount = 0
        var bottom = 0.0
        var bottomCount = 0
        val buckets = HashMap<Int, Int>()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val p = pixels[y * w + x]
                val lum = relativeLuminance(p).toDouble()
                total += lum
                if (y < h * 0.12f) { top += lum; topCount++ }
                if (y > h * 0.78f) { bottom += lum; bottomCount++ }
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                buckets[key] = (buckets[key] ?: 0) + 1
            }
        }
        val ranked = buckets.entries.sortedByDescending { (key, count) ->
            val r = ((key shr 8) and 0xF) / 15f
            val g = ((key shr 4) and 0xF) / 15f
            val b = (key and 0xF) / 15f
            val saturation = max(r, max(g, b)) - min(r, min(g, b))
            count * (0.35f + saturation)
        }
        fun bucketColor(key: Int) = Color(
            red = ((key shr 8) and 0xF) / 15f,
            green = ((key shr 4) and 0xF) / 15f,
            blue = (key and 0xF) / 15f,
        )
        val dominant = ranked.getOrNull(0)?.key?.let(::bucketColor) ?: WallpaperPalette.Default.dominant
        val secondary = ranked.getOrNull(1)?.key?.let(::bucketColor) ?: dominant
        return WallpaperPalette(
            luminance = (total / pixels.size).toFloat(),
            topLuminance = if (topCount == 0) 0f else (top / topCount).toFloat(),
            bottomLuminance = if (bottomCount == 0) 0f else (bottom / bottomCount).toFloat(),
            dominant = dominant,
            secondary = secondary,
        )
    }

    private fun scaleToWidth(src: Bitmap, width: Int): Bitmap {
        if (src.width <= width) return src
        val h = max(1, (src.height * (width.toFloat() / src.width)).roundToInt())
        return src.scale(width, h)
    }

    /** Procedural "Liquid Aurora" backdrop: layered radial glows on a deep gradient. */
    private fun createAurora(screenW: Int, screenH: Int): Bitmap {
        val w = max(1, (screenW * 1.3f / 2f).roundToInt())
        val h = max(1, screenH / 2)
        val bmp = createBitmap(w, h)
        val canvas = Canvas(bmp)
        val base = Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0xFF0B1030.toInt(), 0xFF1A1050.toInt(), 0xFF071A2E.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), base)
        val glows = listOf(
            Triple(0.18f to 0.22f, 0.55f, 0xFF3D7BFF.toInt()),
            Triple(0.85f to 0.18f, 0.50f, 0xFFFF4FA3.toInt()),
            Triple(0.55f to 0.55f, 0.60f, 0xFF7A3DFF.toInt()),
            Triple(0.12f to 0.85f, 0.55f, 0xFF00D1B2.toInt()),
            Triple(0.90f to 0.88f, 0.50f, 0xFFFF9A3D.toInt()),
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((center, radiusFactor, color) in glows) {
            val cx = center.first * w
            val cy = center.second * h
            val radius = radiusFactor * max(w, h)
            paint.shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(color and 0x00FFFFFF or (0xB0 shl 24), color and 0x00FFFFFF),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius, paint)
        }
        return bmp
    }

    private companion object {
        const val TAG = "WallpaperRepository"
    }
}

fun relativeLuminance(color: Color): Float {
    fun channel(c: Float): Float = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)
}

fun relativeLuminance(argb: Int): Float = relativeLuminance(Color(argb))

/** Three-pass box blur (≈ gaussian) for the pre-API-31 fallback; operates on a small bitmap. */
internal object BoxBlur {
    fun blur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            horizontal(pixels, tmp, w, h, radius)
            vertical(tmp, pixels, w, h, radius)
        }
        val out = createBitmap(w, h)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun horizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            var a = 0; var rr = 0; var g = 0; var b = 0
            val row = y * w
            for (i in -r..r) {
                val p = src[row + i.coerceIn(0, w - 1)]
                a += p ushr 24; rr += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val out = src[row + (x - r).coerceIn(0, w - 1)]
                val inn = src[row + (x + r + 1).coerceIn(0, w - 1)]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }

    private fun vertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val p = src[i.coerceIn(0, h - 1) * w + x]
                a += p ushr 24; rr += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val out = src[(y - r).coerceIn(0, h - 1) * w + x]
                val inn = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }
}
