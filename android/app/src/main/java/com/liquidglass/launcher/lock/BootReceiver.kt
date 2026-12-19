package com.liquidglass.launcher.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.liquidglass.launcher.LauncherApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Restarts the lock screen service after a reboot or an app update (both may start FGS). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val app = context.applicationContext as? LauncherApplication ?: return
        if (!app.isContainerReady) return
        val pending = goAsync()
        Thread {
            try {
                runBlocking {
                    val enabled = withTimeoutOrNull(5_000L) { app.container.preferences.settings.first().lockScreenEnabled } ?: false
                    if (enabled) app.container.lockScreenController.setEnabled(true)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
