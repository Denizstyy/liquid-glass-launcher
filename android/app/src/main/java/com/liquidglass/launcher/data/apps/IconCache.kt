package com.liquidglass.launcher.data.apps

import android.content.ComponentName
import androidx.core.graphics.get
import androidx.core.graphics.createBitmap
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.glass.SquirclePaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Memory cache of fully rendered (squircle-masked) icons. Rendering happens on a bounded IO
 * dispatcher; concurrent requests for the same key share one job. [epoch] increments whenever
 * cached icons become stale so UI can reload.
 */
class IconCache(context: Context, private val iconPackManager: IconPackManager) {

    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager

    private val maxKb: Int = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(8 * 1024, 64 * 1024)

    private val memory = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }

    private val inFlight = HashMap<String, Deferred<ImageBitmap?>>()
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(4)
    private val scope = CoroutineScope(SupervisorJob() + decodeDispatcher)

    private val _epoch = MutableStateFlow(0)
    val epoch: StateFlow<Int> = _epoch.asStateFlow()

    @Volatile
    private var iconPack: String? = null

    private fun keyOf(app: AppInfo, sizePx: Int): String =
        "${app.key}|${app.lastUpdateTime}|$sizePx|${iconPack.orEmpty()}"

    fun peek(app: AppInfo, sizePx: Int): ImageBitmap? = if (sizePx > 0) memory.get(keyOf(app, sizePx)) else null

    suspend fun load(app: AppInfo, sizePx: Int): ImageBitmap? {
        if (sizePx <= 0) return null
        val key = keyOf(app, sizePx)
        memory.get(key)?.let { return it }
        val job = synchronized(inFlight) {
            inFlight[key] ?: scope.async {
                try {
                    render(app, sizePx)?.also { memory.put(key, it) }
                } catch (oom: OutOfMemoryError) {
                    memory.evictAll()
                    Log.w(TAG, "OOM rendering icon ${app.key}")
                    null
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to render icon ${app.key}", e)
                    null
                } finally {
                    synchronized(inFlight) { inFlight.remove(key) }
                }
            }.also { inFlight[key] = it }
        }
        return job.await()
    }

    fun setIconPack(packageName: String?) {
        if (packageName == iconPack) return
        iconPack = packageName
        memory.evictAll()
        _epoch.update { it + 1 }
    }

    fun invalidatePackage(packageName: String) {
        val prefix = "$packageName/"
        memory.snapshot().keys.filter { it.startsWith(prefix) }.forEach { memory.remove(it) }
        // Icon packs change every icon.
        if (packageName == iconPack) memory.evictAll()
        _epoch.update { it + 1 }
    }

    fun trimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            memory.trimToSize(memory.maxSize() / 2)
        }
    }

    private suspend fun render(app: AppInfo, size: Int): ImageBitmap? {
        val pack = iconPack?.let { iconPackManager.load(it) }
        val component = app.componentName
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val packIcon = pack?.drawableFor(component)
        if (packIcon != null) {
            drawFull(canvas, packIcon, size)
        } else {
            val original = loadActivityIcon(component) ?: pm.defaultActivityIcon
            if (pack != null && pack.hasBackgrounds) {
                pack.backFor(app.key.hashCode())?.let { drawFull(canvas, it, size) }
                drawScaled(canvas, original, size, pack.scale)
                pack.upon()?.let { drawFull(canvas, it, size) }
            } else {
                drawSquircle(canvas, original, size)
            }
        }
        bitmap.prepareToDraw()
        return bitmap.asImageBitmap()
    }

    private fun loadActivityIcon(component: ComponentName): Drawable? {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getActivityInfo(component, 0)
            }
            val iconRes = info.iconResource
            if (iconRes != 0) {
                val res = pm.getResourcesForApplication(info.applicationInfo)
                try {
                    res.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XXXHIGH, null)
                } catch (e: android.content.res.Resources.NotFoundException) {
                    null
                }
            } else {
                null
            } ?: info.loadIcon(pm)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: RuntimeException) {
            null
        }
    }

    private fun drawFull(canvas: Canvas, drawable: Drawable, size: Int) {
        val d = drawable.mutate()
        d.setBounds(0, 0, size, size)
        d.draw(canvas)
    }

    private fun drawScaled(canvas: Canvas, drawable: Drawable, size: Int, scale: Float) {
        val d = drawable.mutate()
        val inset = ((size - size * scale) / 2f).toInt()
        d.setBounds(inset, inset, size - inset, size - inset)
        d.draw(canvas)
    }

    /** Masks the icon to the squircle with an anti-aliased SRC_IN layer. */
    private fun drawSquircle(canvas: Canvas, drawable: Drawable, size: Int) {
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.BLACK }
        canvas.drawPath(SquirclePaths.create(size.toFloat(), size.toFloat()), maskPaint)
        val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
        val save = canvas.saveLayer(0f, 0f, size.toFloat(), size.toFloat(), layerPaint)
        val d = drawable.mutate()
        if (d is AdaptiveIconDrawable) {
            // Layers are 108dp with a 72dp visible window: expand by 25% on each side.
            val inset = (size * 0.25f).toInt()
            val background = d.background
            if (background != null) {
                background.setBounds(-inset, -inset, size + inset, size + inset)
                background.draw(canvas)
            } else {
                canvas.drawColor(Color.WHITE)
            }
            d.foreground?.let {
                it.setBounds(-inset, -inset, size + inset, size + inset)
                it.draw(canvas)
            }
        } else if (isFullBleed(d)) {
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
        } else {
            canvas.drawColor(Color.WHITE)
            val pad = (size * 0.15f).toInt()
            d.setBounds(pad, pad, size - pad, size - pad)
            d.draw(canvas)
        }
        canvas.restoreToCount(save)
    }

    /** A legacy icon that is an opaque square is drawn edge-to-edge instead of on a plate. */
    private fun isFullBleed(drawable: Drawable): Boolean {
        val probe = 24
        val bmp = createBitmap(probe, probe)
        return try {
            drawable.setBounds(0, 0, probe, probe)
            drawable.draw(Canvas(bmp))
            val points = listOf(2 to 2, probe - 3 to 2, 2 to probe - 3, probe - 3 to probe - 3)
            points.count { (x, y) -> Color.alpha(bmp[x, y]) > 220 } >= 3
        } finally {
            bmp.recycle()
        }
    }

    private companion object {
        const val TAG = "IconCache"
    }
}
