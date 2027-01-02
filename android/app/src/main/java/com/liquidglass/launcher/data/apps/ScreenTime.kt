package com.liquidglass.launcher.data.apps

import android.os.storage.StorageManager
import android.app.usage.StorageStatsManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How long apps were on the screen, as Android notes it for whoever the user lets look. Nothing of it is kept here. */
class ScreenTime(private val context: Context) {

    /** Something Android noted: [app] came to the front, left it, or the screen went off for all of them ([app] null). */
    data class Event(val at: Long, val app: String?, val activity: String?, val opens: Boolean)

    fun isAllowed(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
        } catch (e: RuntimeException) {
            return false
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Milliseconds of each package between two moments; the launcher itself does not count. */
    suspend fun between(from: Long, to: Long): Map<String, Long> = withContext(Dispatchers.IO) {
        val events = try {
            context.getSystemService(UsageStatsManager::class.java)?.queryEvents(from, to)
        } catch (e: RuntimeException) {
            null
        } ?: return@withContext emptyMap()
        val read = ArrayList<Event>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            when (event.eventType) {
                OPENED -> read += Event(event.timeStamp, event.packageName, event.className, opens = true)
                LEFT, STOPPED -> read += Event(event.timeStamp, event.packageName, event.className, opens = false)
                SCREEN_OFF, SHUT_DOWN -> read += Event(event.timeStamp, null, null, opens = false)
            }
        }
        sum(read, from, to) - context.packageName
    }

    suspend fun on(day: LocalDate, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Map<String, Long> =
        between(day.atStartOfDay(zone).toInstant().toEpochMilli(), minOf(now, day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()))

    /** When each package was last on the screen, as far back as Android remembers within a year. */
    suspend fun lastOpened(now: Long = System.currentTimeMillis()): Map<String, Long> = withContext(Dispatchers.IO) {
        try {
            context.getSystemService(UsageStatsManager::class.java)?.queryAndAggregateUsageStats(now - YEAR, now)?.mapValues { it.value.lastTimeUsed }
        } catch (e: RuntimeException) {
            null
        }.orEmpty()
    }

    /** What the app and all it keeps take up; null when Android does not say. */
    suspend fun sizeOf(packageName: String): Long? = withContext(Dispatchers.IO) {
        try {
            context.getSystemService(StorageStatsManager::class.java)
                ?.queryStatsForPackage(StorageManager.UUID_DEFAULT, packageName, Process.myUserHandle())?.let { it.appBytes + it.dataBytes }
        } catch (e: Exception) {
            // Gone in the meantime, or a phone that keeps it to itself.
            null
        }
    }

    companion object {
        private const val YEAR = 365 * 86_400_000L

        // UsageEvents.Event has names for the older ones of these since Android 10 only.
        private const val OPENED = 1
        private const val LEFT = 2
        private const val SCREEN_OFF = 16
        private const val STOPPED = 23
        private const val SHUT_DOWN = 26

        /** One app at a time: what comes to the front ends the one before it, whatever that still says later. */
        fun sum(events: List<Event>, from: Long, to: Long): Map<String, Long> {
            val total = HashMap<String, Long>()
            var app: String? = null
            var activity: String? = null
            var since = from
            fun end(at: Long) {
                app?.let { total[it] = (total[it] ?: 0L) + (at - since).coerceAtLeast(0) }
                app = null
            }
            var first = true
            for (event in events) {
                if (event.opens) {
                    if (event.app != app) {
                        end(event.at)
                        app = event.app
                        since = event.at
                    }
                    activity = event.activity
                } else if (event.app == null) {
                    end(event.at)
                } else if (event.app == app && event.activity == activity) {
                    end(event.at)
                } else if (first) {
                    // It was open since before the first moment.
                    total[event.app] = (event.at - from).coerceAtLeast(0)
                }
                first = false
            }
            end(to)
            return total
        }

        /** "2 sa 5 dk"; less than a minute is "0 dk". */
        fun written(ms: Long): String = com.liquidglass.launcher.model.StudyTime.written((ms / 60_000).toInt())
    }
}
