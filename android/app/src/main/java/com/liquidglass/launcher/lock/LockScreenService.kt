package com.liquidglass.launcher.lock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.liquidglass.launcher.LauncherApplication
import com.liquidglass.launcher.MainActivity
import com.liquidglass.launcher.R
import com.liquidglass.launcher.data.registerSystemReceiver
import com.liquidglass.launcher.data.unregisterSystemReceiver

/**
 * Keeps a SCREEN_OFF receiver alive (it cannot be declared in the manifest) and prepares the
 * glass lock layer as soon as the screen turns off, so it is already there when the user
 * wakes the device.
 */
class LockScreenService : Service() {

    private val controller: LockScreenController?
        get() = (application as? LauncherApplication)?.takeIf { it.isContainerReady }?.container?.lockScreenController

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    val c = controller ?: return
                    c.lastScreenOffAt = SystemClock.uptimeMillis()
                    // The overlay permission may have been granted after the service started.
                    anchor.ensure()
                    c.tryShowFromBackground()
                }
                Intent.ACTION_SCREEN_ON -> {
                    // Fallback: if the start at SCREEN_OFF was dropped, try again while the
                    // system keyguard is up (screen-on starts are allowed on more devices).
                    val c = controller ?: return
                    if (c.enabled && c.isKeyguardLocked() && !c.shownSinceScreenOff()) {
                        anchor.ensure()
                        c.tryShowFromBackground()
                    }
                }
                Intent.ACTION_USER_PRESENT -> controller?.notifyUserPresent()
            }
        }
    }

    private var registered = false
    private val anchor by lazy { OverlayAnchor(this) }

    override fun onCreate() {
        super.onCreate()
        if (!startInForeground()) {
            stopSelf()
            return
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerSystemReceiver(screenReceiver, filter)
        registered = true
        anchor.ensure()
        controller?.markServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (controller?.isKnownOff == true) {
            stopSelf()
            return START_NOT_STICKY
        }
        anchor.ensure()
        controller?.markServiceRunning(true)
        return START_STICKY
    }

    override fun onDestroy() {
        if (registered) unregisterSystemReceiver(screenReceiver)
        registered = false
        anchor.remove()
        controller?.markServiceRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInForeground(): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager?.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, "Kilit ekranı", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Liquid Glass kilit ekranının çalışması için gereklidir"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            manager?.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle("Liquid Glass kilit ekranı etkin")
            .setContentText("Ekran kapandığında cam kilit ekranı hazırlanır")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            true
        } catch (e: RuntimeException) {
            // ForegroundServiceStartNotAllowedException / missing type permission.
            Log.w(TAG, "startForeground failed", e)
            false
        }
    }

    private companion object {
        const val TAG = "LockScreenService"
        const val CHANNEL_ID = "lock_screen_service"
        const val NOTIFICATION_ID = 0x4C4B
    }
}
