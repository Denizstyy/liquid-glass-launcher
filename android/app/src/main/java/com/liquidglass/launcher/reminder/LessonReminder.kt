package com.liquidglass.launcher.reminder

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.liquidglass.launcher.LauncherApplication
import com.liquidglass.launcher.MainActivity
import com.liquidglass.launcher.R
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.Lesson
import com.liquidglass.launcher.model.LessonReminders
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Says shortly before a lesson of the timetable widgets what comes. */
object LessonReminder {
    /** Android picks the moment: from this long before the lesson, for [WINDOW]. That needs no permission for exact alarms. */
    private val EARLIEST = Duration.ofMinutes(15)
    private val WINDOW = Duration.ofMinutes(10)
    /** A sleeping phone may ring late; then it is still worth saying. */
    private val LATE = Duration.ofMinutes(5)
    private const val TAG = "LessonReminder"
    private const val CHANNEL = "dersler"
    private const val NOTIFICATION = 0x4C53
    private const val TOLD = "told"

    /** A lesson that is told of, and those after it on that day. */
    data class Told(val at: ZonedDateTime, val lesson: Lesson, val after: List<Lesson>)

    fun timetables(layout: LauncherLayout?): List<String> = layout?.let(LayoutEngine::widgets).orEmpty()
        .filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.TIMETABLE }.map { it.text }

    private fun day(texts: List<String>, day: DayOfWeek): List<Lesson> =
        texts.flatMap { Timetable.lessons(it, day) }.filter { it.start != null }.distinctBy { it.start }.sortedBy { it.start }

    /** The first lesson after [after] that [which] asks for. */
    fun next(texts: List<String>, which: LessonReminders, after: ZonedDateTime): Told? {
        if (which == LessonReminders.OFF) return null
        return (0L..7L).firstNotNullOfOrNull { ahead ->
            val date = after.toLocalDate().plusDays(ahead)
            val lessons = day(texts, date.dayOfWeek)
            val asked = if (which == LessonReminders.FIRST) lessons.take(1) else lessons
            asked.firstNotNullOfOrNull { lesson ->
                val start = lesson.start ?: return@firstNotNullOfOrNull null
                val at = date.atTime(start / 60, start % 60).atZone(after.zone)
                if (at.isAfter(after)) Told(at, lesson, lessons.filter { (it.start ?: 0) > start }) else null
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("lessons", Context.MODE_PRIVATE)

    /** Sets the alarm for what has not been told yet, or takes it away. */
    fun schedule(context: Context, texts: List<String>, which: LessonReminders, now: ZonedDateTime = ZonedDateTime.now()) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            context, 2, Intent(context, LessonReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = next(texts, which, untold(context, now))
        if (next == null) return alarms.cancel(intent)
        alarms.setWindow(AlarmManager.RTC_WAKEUP, (next.at - EARLIEST).toInstant().toEpochMilli(), WINDOW.toMillis(), intent)
    }

    /** From when on lessons are news: [now], or the last one told of. A clock set back must not silence it for long. */
    private fun untold(context: Context, now: ZonedDateTime): ZonedDateTime {
        val told = prefs(context).getLong(TOLD, 0L)
        val soon = now.toInstant().toEpochMilli()..(now + EARLIEST).toInstant().toEpochMilli()
        return if (told in soon) java.time.Instant.ofEpochMilli(told).atZone(now.zone) else now
    }

    fun title(told: Told): String = "${Timetable.clock(told.lesson.start ?: 0)} · ${told.lesson.name}"

    fun text(told: Told, which: LessonReminders): String = when {
        told.after.isEmpty() -> "Bugünün son dersi"
        which == LessonReminders.FIRST -> "Sonra " + told.after.joinToString(", ") { it.name }
        else -> told.after.first().let { "Sonra ${Timetable.clock(it.start ?: 0)} ${it.name}" }
    }

    private fun show(context: Context, told: Told, which: LessonReminders, now: ZonedDateTime) {
        if (!TodoReminder.mayNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Dersler", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Ders başlamadan kısa süre önce hatırlatır"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_todo)
                .setContentTitle(title(told))
                .setContentText(text(told, which))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text(told, which)))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(open)
                .setAutoCancel(true)
                // Once the lesson is on, it is no news any more.
                .setTimeoutAfter(maxOf(Duration.between(now, told.at) + LATE, LATE).toMillis())
                .build(),
        )
    }

    /** What the alarm does: tells of the lesson that is near, and sets the next one. */
    suspend fun run(app: LauncherApplication, now: ZonedDateTime = ZonedDateTime.now()) {
        val which = app.container.preferences.settings.first().lessonReminders
        val texts = timetables(app.container.preferences.layout.first())
        val told = prefs(app).getLong(TOLD, 0L)
        val near = next(texts, which, now - LATE)?.takeIf { it.at <= now + EARLIEST && it.at.toInstant().toEpochMilli() != told }
        if (near != null) {
            show(app, near, which, now)
            prefs(app).edit().putLong(TOLD, near.at.toInstant().toEpochMilli()).apply()
        }
        schedule(app, texts, which, now)
    }

    internal fun failed(e: Exception) = Log.w(TAG, String.format(Locale.ROOT, "No reminder: %s", e.message), e)
}

class LessonReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? LauncherApplication ?: return
        if (!app.isContainerReady) return
        val pending = goAsync()
        app.container.appScope.launch {
            try {
                withTimeoutOrNull(8_000L) { LessonReminder.run(app) }
            } catch (e: RuntimeException) {
                LessonReminder.failed(e)
            } finally {
                pending.finish()
            }
        }
    }
}
