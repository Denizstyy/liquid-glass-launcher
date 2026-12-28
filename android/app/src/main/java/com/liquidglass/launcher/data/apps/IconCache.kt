package com.liquidglass.launcher.data.apps

import java.util.concurrent.ConcurrentHashMap
import java.time.LocalDate
import android.content.ComponentName
import androidx.core.graphics.get
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.IconLook
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.glass.iconPath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Memory cache of fully rendered icons, cut to the chosen [shape]. Rendering happens on a bounded IO
 * dispatcher; concurrent requests for the same key share one job. [epoch] increments whenever
 * cached icons become stale so UI can reload.
 */
class IconCache(
    context: Context,
    private val iconPackManager: IconPackManager,
    private val shortcuts: AppShortcuts,
    private val pictures: OwnPictures,
    private val profiles: Profiles,
) {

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

    /** Icons the user picked, by app key; as in the settings. */
    @Volatile
    private var ownIcons: Map<String, String> = emptyMap()

    private val _shape = MutableStateFlow(IconShape.SQUIRCLE)
    /** Outline of the icons; folder tiles and placeholders follow it. */
    val shape: StateFlow<IconShape> = _shape.asStateFlow()

    @Volatile
    private var paint = IconPaint()

    /** The day of the month that calendar icons show. */
    @Volatile
    private var day = LocalDate.now().dayOfMonth

    /** Keys of the apps whose icon was drawn for [day]. */
    private val dated = ConcurrentHashMap.newKeySet<String>()

    /** Another day may have begun: calendar icons are drawn anew. */
    fun refreshDay(today: Int = LocalDate.now().dayOfMonth) {
        if (today == day) return
        day = today
        if (dated.isEmpty()) return
        memory.snapshot().keys.filter { it.substringBefore('|') in dated }.forEach { memory.remove(it) }
        _epoch.update { it + 1 }
    }

    private fun keyOf(app: AppInfo, sizePx: Int, shape: IconShape, paint: IconPaint): String =
        "${app.key}|${app.lastUpdateTime}|$sizePx|${shape.name}|${paint.key}|${ownIcons[app.key] ?: iconPack.orEmpty()}"

    fun peek(app: AppInfo, sizePx: Int): ImageBitmap? = if (sizePx > 0) memory.get(keyOf(app, sizePx, _shape.value, paint)) else null

    suspend fun load(app: AppInfo, sizePx: Int): ImageBitmap? {
        if (sizePx <= 0) return null
        val shape = _shape.value
        val paint = paint
        val key = keyOf(app, sizePx, shape, paint)
        memory.get(key)?.let { return it }
        val job = synchronized(inFlight) {
            inFlight[key] ?: scope.async {
                try {
                    render(app, sizePx, shape, paint)?.also { memory.put(key, it) }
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

    /** The icon of a pinned shortcut, cut like the others; null when Android has none. */
    suspend fun shortcutIcon(item: HomeItem.Shortcut, sizePx: Int): ImageBitmap? {
        if (sizePx <= 0) return null
        val shape = _shape.value
        val paint = paint
        val key = "${item.packageName}/#${item.shortcutId}|$sizePx|${shape.name}|${paint.key}"
        memory.get(key)?.let { return it }
        val drawable = shortcuts.pinnedIcon(item.packageName, item.shortcutId) ?: return null
        return withContext(decodeDispatcher) {
            try {
                val bitmap = createBitmap(sizePx, sizePx)
                drawMasked(Canvas(bitmap), drawable, sizePx, shape)
                val painted = IconLooks.paint(bitmap, drawable, shape, paint)
                painted.prepareToDraw()
                painted.asImageBitmap().also { memory.put(key, it) }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to render a shortcut of ${item.packageName}", e)
                null
            }
        }
    }

    /** A drawing of an icon pack to choose from, as it would look; null when the pack only names it. */
    suspend fun packIcon(icon: OwnIcon.FromPack, sizePx: Int): ImageBitmap? {
        if (sizePx <= 0) return null
        val shape = _shape.value
        val paint = paint
        val key = "${icon.pack}/${icon.name}|$sizePx|${shape.name}|${paint.key}"
        memory.get(key)?.let { return it }
        return withContext(decodeDispatcher) {
            try {
                val drawable = iconPackManager.load(icon.pack)?.drawable(icon.name) ?: return@withContext null
                val painted = IconLooks.paint(drawPackIcon(drawable, sizePx, shape), null, shape, paint)
                painted.prepareToDraw()
                painted.asImageBitmap().also { memory.put(key, it) }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Failed to render ${icon.text}", e)
                null
            }
        }
    }

    /** The drawings of a pack to choose from for [app]; the one made for it comes first. */
    suspend fun packIcons(pack: String, app: AppInfo): List<OwnIcon.FromPack> {
        val made = iconPackManager.load(pack)?.nameFor(app.componentName)
        return (listOfNotNull(made) + iconPackManager.iconNames(pack)).distinct().map { OwnIcon.FromPack(pack, it) }
    }

    fun setOwnIcons(icons: Map<String, String>) {
        if (icons == ownIcons) return
        // Icons are kept under what they were drawn from, so none of them turns stale.
        ownIcons = icons
        _epoch.update { it + 1 }
    }

    fun setIconPack(packageName: String?) {
        if (packageName == iconPack) return
        iconPack = packageName
        memory.evictAll()
        _epoch.update { it + 1 }
    }

    fun setIconShape(shape: IconShape) {
        if (_shape.value == shape) return
        _shape.value = shape
        memory.evictAll()
        _epoch.update { it + 1 }
    }

    @Synchronized
    fun setIconLook(look: IconLook) = repaint(paint.copy(look = look))

    /** The colours of the wallpaper; the looks that take after it follow. */
    @Synchronized
    fun setWallpaper(colour: Int, light: Boolean) = repaint(paint.copy(tint = colour, onLight = light))

    private fun repaint(new: IconPaint) {
        val same = new.key == paint.key
        paint = new
        if (same) return
        memory.evictAll()
        _epoch.update { it + 1 }
    }

    fun invalidatePackage(packageName: String) {
        memory.snapshot().keys.filter { AppInfo.packageOf(it) == packageName }.forEach { memory.remove(it) }
        // Icon packs change every icon.
        if (packageName == iconPack || ownIcons.values.any { (OwnIcon.of(it) as? OwnIcon.FromPack)?.pack == packageName }) memory.evictAll()
        _epoch.update { it + 1 }
    }

    fun trimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            memory.trimToSize(memory.maxSize() / 2)
        }
    }

    private suspend fun render(app: AppInfo, size: Int, shape: IconShape, paint: IconPaint): ImageBitmap? {
        val chosen = ownIcons[app.key]?.let(OwnIcon::of)
        val pack = iconPack?.let { iconPackManager.load(it) }
        val component = app.componentName
        var bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val picture = (chosen as? OwnIcon.Picture)?.let { pictures.load(it.id) }
        // Without its pack or its picture, the app looks like the others again.
        val packIcon = (chosen as? OwnIcon.FromPack)?.let { iconPackManager.load(it.pack)?.drawable(it.name) } 
            ?: pack?.takeIf { it.hasCalendarFor(component) }?.calendarFor(component, day)?.also { dated += app.key }
            ?: pack?.drawableFor(component)
        var own: Drawable? = null
        if (picture != null) {
            drawMasked(canvas, picture.toDrawable(appContext.resources), size, shape)
        } else if (packIcon != null) {
            bitmap = drawPackIcon(packIcon, size, shape)
        } else {
            val original = (if (app.user == 0L) loadDayIcon(component)?.also { dated += app.key } ?: loadActivityIcon(component) else profiles.icon(app)) ?: pm.defaultActivityIcon
            if (pack != null && pack.dressesOthers) {
                pack.backFor(app.key.hashCode())?.let { drawFull(canvas, it, size) }
                drawInMask(canvas, original, size, pack)
                pack.upon()?.let { drawFull(canvas, it, size) }
                bitmap = cutToShape(bitmap, shape)
            } else {
                drawMasked(canvas, original, size, shape)
                own = original
            }
        }
        bitmap = IconLooks.paint(bitmap, own, shape, paint)
        if (app.user != 0L) bitmap = markCopy(bitmap, app)
        bitmap.prepareToDraw()
        return bitmap.asImageBitmap()
    }

    /** A copy bears its number, whatever its icon is; what only the other profile has, Android's mark. */
    private fun markCopy(icon: Bitmap, app: AppInfo): Bitmap {
        val size = icon.width
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        if (app.copyNumber == 0) {
            drawFull(canvas, profiles.marked(icon.toDrawable(appContext.resources), app), size)
            return out
        }
        canvas.drawBitmap(icon, 0f, 0f, null)
        val radius = size * 0.19f
        val centre = size - radius
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        pen.color = Color.WHITE
        canvas.drawCircle(centre, centre, radius, pen)
        pen.color = COPY_MARK
        canvas.drawCircle(centre, centre, radius * 0.86f, pen)
        pen.color = Color.WHITE
        pen.textAlign = Paint.Align.CENTER
        pen.textSize = radius * 1.35f
        pen.isFakeBoldText = true
        canvas.drawText(app.copyNumber.toString(), centre, centre - (pen.ascent() + pen.descent()) / 2f, pen)
        return out
    }

    private fun drawPackIcon(icon: Drawable, size: Int, shape: IconShape): Bitmap {
        val bitmap = createBitmap(size, size)
        if (icon is AdaptiveIconDrawable && shape != IconShape.SQUIRCLE) {
            drawMasked(Canvas(bitmap), icon, size, shape)
            return bitmap
        }
        drawFull(Canvas(bitmap), icon, size)
        return cutToShape(bitmap, shape)
    }

    /** Calendar apps name a list with an icon for each day of the month, the way Android's own launchers read it. */
    private fun loadDayIcon(component: ComponentName): Drawable? = try {
        @Suppress("DEPRECATION") // The call that replaces it only takes the flags in another type.
        val info = pm.getActivityInfo(component, PackageManager.GET_META_DATA)
        val list = info.metaData?.getInt("${component.packageName}.dynamic_icons") ?: 0
        if (list == 0) {
            null
        } else {
            val res = pm.getResourcesForApplication(info.applicationInfo)
            val icons = res.obtainTypedArray(list)
            val id = icons.getResourceId(day - 1, 0)
            icons.recycle()
            if (id == 0) null else res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
        }
    } catch (e: PackageManager.NameNotFoundException) {
        null
    } catch (e: RuntimeException) {
        null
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

    /** An icon as large as the pack wants it, without what its mask takes away. */
    private fun drawInMask(canvas: Canvas, icon: Drawable, size: Int, pack: LoadedIconPack) {
        val mask = pack.mask() ?: return drawScaled(canvas, icon, size, pack.scale)
        val whole = canvas.saveLayer(0f, 0f, size.toFloat(), size.toFloat(), null)
        drawScaled(canvas, icon, size, pack.scale)
        canvas.saveLayer(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        drawFull(canvas, mask, size)
        canvas.restoreToCount(whole)
    }

    private fun drawScaled(canvas: Canvas, drawable: Drawable, size: Int, scale: Float) {
        val d = drawable.mutate()
        val inset = ((size - size * scale) / 2f).toInt()
        d.setBounds(inset, inset, size - inset, size - inset)
        d.draw(canvas)
    }

    /**
     * An icon pack draws its own outline. Its plates (squares, rounded squares) are cut to a [shape]
     * they can fill, margins included; an icon with a free outline would only lose parts, so it is
     * left as the pack made it. The default shape leaves every pack icon alone.
     */
    private fun cutToShape(icon: Bitmap, shape: IconShape): Bitmap {
        if (shape == IconShape.SQUIRCLE) return icon
        val plate = PackPlate.find(icon, shape) ?: return icon
        val size = icon.width
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        canvas.drawPath(shape.iconPath(size.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
        canvas.drawBitmap(icon, plate, Rect(0, 0, size, size), paint)
        return out
    }

    /** Masks the icon to [shape] with an anti-aliased SRC_IN layer. */
    private fun drawMasked(canvas: Canvas, drawable: Drawable, size: Int, shape: IconShape) {
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.BLACK }
        canvas.drawPath(shape.iconPath(size.toFloat()), maskPaint)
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
        /** System blue, dark enough for a white number. */
        const val COPY_MARK = 0xFF0A66D8.toInt()
        const val TAG = "IconCache"
    }
}
