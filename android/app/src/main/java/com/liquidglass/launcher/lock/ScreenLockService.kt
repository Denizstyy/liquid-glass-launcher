package com.liquidglass.launcher.lock

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.ChecksSdkIntAtLeast
import com.liquidglass.launcher.LauncherApplication

/**
 * Locks the screen for a double tap on the home screen. It exists only for that one global action:
 * it asks Android for no events and no window content (res/xml/screen_lock_service.xml).
 *
 * The other way, a device admin's lockNow(), makes Android insist on the PIN next time; this one
 * acts like the power button, so fingerprint and face unlock keep working.
 */
class ScreenLockService : AccessibilityService() {

    override fun onServiceConnected() {
        connected = this
        refreshPermissions()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private fun disconnect() {
        if (connected === this) connected = null
        refreshPermissions()
    }

    private fun refreshPermissions() = (application as LauncherApplication).container.lockScreenController.refreshPermissions()

    companion object {
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.P)
        val SUPPORTED: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

        /** The running service; set and read on the main thread. */
        private var connected: ScreenLockService? = null

        /** False when the service is not running, or Android refused. */
        fun lock(): Boolean = SUPPORTED && connected?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        /** Whether the user turned the service on in the system's accessibility settings. */
        fun isAllowed(context: Context): Boolean {
            val on = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val service = component(context)
            return on.split(':').any { ComponentName.unflattenFromString(it) == service }
        }

        /** The accessibility settings, scrolled to this service where the phone's settings app supports it. */
        fun settingsIntent(context: Context): Intent {
            val key = component(context).flattenToString()
            return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(FRAGMENT_ARG_KEY, key)
                .putExtra(":settings:show_fragment_args", android.os.Bundle().apply { putString(FRAGMENT_ARG_KEY, key) })
        }

        private fun component(context: Context) = ComponentName(context, ScreenLockService::class.java)

        private const val FRAGMENT_ARG_KEY = ":settings:fragment_args_key"
    }
}
