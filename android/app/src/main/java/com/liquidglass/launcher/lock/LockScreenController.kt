package com.liquidglass.launcher.lock

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.liquidglass.launcher.data.notifications.LauncherNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** What the lock screen still needs from the user, re-read whenever the launcher resumes. */
data class LockScreenPermissions(
    /** "Display over other apps": the only way to show an activity when the screen turns off. */
    val overlay: Boolean,
    /** Notification access: notifications, media and badges. */
    val notificationAccess: Boolean,
    /** Android 13+: lets the keep-alive notification of the lock service be posted. */
    val postNotifications: Boolean,
    /** Exempt from battery optimisation, so the keep-alive service is not killed. */
    val batteryUnrestricted: Boolean = false,
    /** Accessibility access for [ScreenLockService]: locking by a double tap. */
    val screenLock: Boolean = false,
)

/** Outcome of the last attempt to put the glass lock screen up, shown in settings. */
enum class LockLaunchResult(val label: String) {
    NONE("Henüz denenmedi"),
    SHOWN("Gösterildi"),
    BLOCKED("Sistem engelledi"),
    NO_OVERLAY("Üstte gösterme izni yok"),
    IN_CALL("Arama sırasında atlandı"),
}

data class LockScreenStatus(
    val serviceRunning: Boolean = false,
    val lastResult: LockLaunchResult = LockLaunchResult.NONE,
    val lastAttemptAt: Long = 0L,
)

/**
 * Owns the lock screen lifecycle: whether the keep-alive service runs, whether the glass lock
 * layer may be shown right now, and the "dismiss" signal sent when the system keyguard is gone.
 *
 * Android does not let a third-party app replace the keyguard. The Liquid Glass lock screen is a
 * layer shown above it (showWhenLocked); unlocking hands over to the system's PIN / biometrics.
 */
class LockScreenController(context: Context) {

    private val appContext = context.applicationContext

    @Volatile
    var enabled: Boolean = false
        private set

    /**
     * The settings were read and say no. Android restarts the service after it had to end the launcher,
     * before they are read; giving up then would leave the phone without the glass lock screen.
     */
    @Volatile
    var isKnownOff: Boolean = false
        private set

    private val _permissions = MutableStateFlow(readPermissions())
    val permissions: StateFlow<LockScreenPermissions> = _permissions.asStateFlow()

    private val _dismissRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** Emitted when the user unlocked through the system (USER_PRESENT); open lock layers close. */
    val dismissRequests: SharedFlow<Unit> = _dismissRequests.asSharedFlow()

    private val _status = MutableStateFlow(LockScreenStatus())
    /** Whether the keep-alive service runs and how the last show attempt ended. */
    val status: StateFlow<LockScreenStatus> = _status.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Uptime of the last time a non-preview lock screen was created or brought back. */
    @Volatile
    private var lastShownAt = 0L

    /** Uptime of the last SCREEN_OFF; SCREEN_ON only retries if nothing was shown since. */
    @Volatile
    var lastScreenOffAt = 0L

    fun markServiceRunning(running: Boolean) {
        _status.value = _status.value.copy(serviceRunning = running)
    }

    /** Called by the lock activity whenever it is put up for real (not as preview). */
    fun onLockScreenShown() {
        lastShownAt = SystemClock.uptimeMillis()
        _status.value = _status.value.copy(lastResult = LockLaunchResult.SHOWN, lastAttemptAt = System.currentTimeMillis())
    }

    /** True when a lock screen was put up after the last time the screen went off. */
    fun shownSinceScreenOff(): Boolean = lastShownAt >= lastScreenOffAt && lastShownAt != 0L

    private fun record(result: LockLaunchResult) {
        _status.value = _status.value.copy(lastResult = result, lastAttemptAt = System.currentTimeMillis())
    }

    /**
     * Decides and shows. Background starts can be dropped silently by the system (or by OEM
     * "pop-up in background" switches), so a delayed check records BLOCKED when the activity
     * never appeared.
     */
    fun tryShowFromBackground() {
        if (!enabled) return
        if (!Settings.canDrawOverlays(appContext)) {
            record(LockLaunchResult.NO_OVERLAY)
            return
        }
        if (isInCall()) {
            record(LockLaunchResult.IN_CALL)
            return
        }
        val attemptAt = SystemClock.uptimeMillis()
        showLockScreen()
        mainHandler.postDelayed({
            if (lastShownAt < attemptAt) record(LockLaunchResult.BLOCKED)
        }, 3_000L)
    }

    suspend fun setEnabled(value: Boolean) {
        enabled = value
        isKnownOff = !value
        withContext(Dispatchers.Main) { if (value) startService() else stopService() }
    }

    fun refreshPermissions() {
        _permissions.value = readPermissions()
    }

    /** Called from the foreground launcher so the service is (re)started where Android allows it. */
    fun ensureRunning() {
        if (enabled) startService()
    }

    fun notifyUserPresent() {
        _dismissRequests.tryEmit(Unit)
    }

    private fun isInCall(): Boolean {
        val audio = appContext.getSystemService(AudioManager::class.java)
        val mode = audio?.mode ?: AudioManager.MODE_NORMAL
        // The proximity sensor turns the screen off during calls; never cover the call UI.
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE
    }

    fun showLockScreen(preview: Boolean = false) {
        val intent = Intent(appContext, LockScreenActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
            .putExtra(LockScreenActivity.EXTRA_PREVIEW, preview)
        try {
            appContext.startActivity(intent)
        } catch (e: RuntimeException) {
            Log.w(TAG, "could not start lock screen", e)
        }
    }

    fun isKeyguardLocked(): Boolean =
        appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    private fun startService() {
        val intent = Intent(appContext, LockScreenService::class.java)
        try {
            ContextCompat.startForegroundService(appContext, intent)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (Android 12+) when started from the
            // background; MainActivity retries from the foreground on every resume.
            Log.w(TAG, "lock service start deferred", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "lock service start refused", e)
        }
    }

    private fun stopService() {
        try {
            appContext.stopService(Intent(appContext, LockScreenService::class.java))
        } catch (e: RuntimeException) {
            Log.w(TAG, "lock service stop failed", e)
        }
    }

    private fun readPermissions(): LockScreenPermissions {
        val overlay = Settings.canDrawOverlays(appContext)
        val listener = ComponentName(appContext, LauncherNotificationListener::class.java)
        val access = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            appContext.getSystemService(NotificationManager::class.java)?.isNotificationListenerAccessGranted(listener) == true
        } else {
            NotificationManagerCompat.getEnabledListenerPackages(appContext).contains(appContext.packageName)
        }
        val post = NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        val battery = appContext.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        return LockScreenPermissions(overlay, access, post, battery, ScreenLockService.isAllowed(appContext))
    }

    private companion object {
        const val TAG = "LockScreen"
    }
}
