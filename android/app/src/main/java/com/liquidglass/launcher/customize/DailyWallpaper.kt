package com.liquidglass.launcher.customize

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Another [GlassWallpaper] each day, for whoever asked for it. */
class DailyWallpaper(context: Context, private val painter: WallpaperPainter = WallpaperPainter(context)) {
    private val prefs = context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
    private val lock = Mutex()

    @Volatile
    private var on = false

    /** Painted at once when it is turned on, and when the launcher starts on a new day. */
    suspend fun setOn(on: Boolean) {
        this.on = on
        if (on) refresh() else prefs.edit { remove(KEY_DAY) }
    }

    /** A day is tried again until the phone takes its wallpaper. */
    suspend fun refresh(today: LocalDate = LocalDate.now()) = lock.withLock {
        if (!on || prefs.getLong(KEY_DAY, Long.MIN_VALUE) == today.toEpochDay()) return@withLock
        if (withContext(Dispatchers.IO) { painter.paint(of(today)) }) prefs.edit { putLong(KEY_DAY, today.toEpochDay()) }
    }

    companion object {
        private const val KEY_DAY = "day"

        fun of(day: LocalDate): GlassWallpaper = GlassWallpaper.entries[Math.floorMod(day.toEpochDay(), GlassWallpaper.entries.size)]
    }
}
