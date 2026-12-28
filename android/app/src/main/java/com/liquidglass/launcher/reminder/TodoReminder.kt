package com.liquidglass.launcher.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.liquidglass.launcher.LauncherApplication
import com.liquidglass.launcher.MainActivity
import com.liquidglass.launcher.R
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.TodoList
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Says in the evening what the to-do lists on the home screen want done by tomorrow. */
object TodoReminder {
    val TIME: LocalTime = LocalTime.of(19, 0)
    private const val TAG = "TodoReminder"
    private const val CHANNEL = "yapilacaklar"
    private const val NOTIFICATION = 0x5459

    fun next(now: ZonedDateTime): ZonedDateTime =
        now.with(TIME).let { if (it.isAfter(now)) it else now.toLocalDate().plusDays(1).atTime(TIME).atZone(now.zone) }

    /** What is not done and has to be by the day after [today], the soonest first. */
    fun due(widgets: List<HomeItem>, today: LocalDate): List<String> {
        val lists = widgets.filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.TODO }
        val open = lists.flatMap { TodoList.parse(it.text) }.filterNot { it.done }
        return TodoList.ordered(open, today).mapNotNull { todo ->
            val (name, day) = TodoList.due(todo.text, today)
            if (day == null || day > today.plusDays(1)) null else "$name (${TodoList.until(day, today)})"
        }.distinct()
    }

    fun mayNotify(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** A few minutes late is fine, so this needs no permission for exact alarms. */
    fun schedule(context: Context, on: Boolean, now: ZonedDateTime = ZonedDateTime.now()) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, TodoReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (on) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(now).toInstant().toEpochMilli(), intent) else alarms.cancel(intent)
    }

    fun show(context: Context, due: List<String>) {
        if (due.isEmpty() || !mayNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Yapılacaklar", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Yarına yetişmesi gerekenleri akşam hatırlatır"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (due.size == 1) "Yarına kadar 1 iş var" else "Yarına kadar ${due.size} iş var"
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_todo)
                .setContentTitle(title)
                .setContentText(due.joinToString(", "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(due.joinToString("\n")))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    /** What the alarm does: tells, and sets the next one. */
    suspend fun run(app: LauncherApplication, now: ZonedDateTime = ZonedDateTime.now()) {
        val on = app.container.preferences.settings.first().remindTodos
        schedule(app, on, now)
        val layout = app.container.preferences.layout.first() ?: return
        if (on) show(app, due(LayoutEngine.widgets(layout), now.toLocalDate()))
    }

    internal fun failed(e: Exception) = Log.w(TAG, String.format(Locale.ROOT, "No reminder: %s", e.message), e)
}

class TodoReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? LauncherApplication ?: return
        if (!app.isContainerReady) return
        val pending = goAsync()
        app.container.appScope.launch {
            try {
                withTimeoutOrNull(8_000L) { TodoReminder.run(app) }
            } catch (e: RuntimeException) {
                TodoReminder.failed(e)
            } finally {
                pending.finish()
            }
        }
    }
}
