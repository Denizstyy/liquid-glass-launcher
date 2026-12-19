package com.liquidglass.launcher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log

/**
 * Registers a runtime receiver for protected system broadcasts only (package, time, battery,
 * wallpaper). On Android 13+ the receiver is explicitly not exported; below 13 there is no
 * export flag for runtime receivers and protected broadcasts can only come from the system,
 * so a plain registration is both correct and free of AndroidX's permission indirection.
 *
 * Returns the sticky intent (if any), or null; never throws.
 */
fun Context.registerSystemReceiver(receiver: BroadcastReceiver, filter: IntentFilter): Intent? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    } else {
        @Suppress("UnspecifiedRegisterReceiverFlag")
        registerReceiver(receiver, filter)
    }
} catch (e: RuntimeException) {
    Log.w("SystemBroadcasts", "registerReceiver failed", e)
    null
}

/** Unregisters without throwing if the receiver was never (or already un-) registered. */
fun Context.unregisterSystemReceiver(receiver: BroadcastReceiver) {
    try {
        unregisterReceiver(receiver)
    } catch (e: IllegalArgumentException) {
        // Not registered.
    }
}
