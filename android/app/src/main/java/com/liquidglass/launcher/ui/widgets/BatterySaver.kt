package com.liquidglass.launcher.ui.widgets

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.liquidglass.launcher.data.registerSystemReceiver
import com.liquidglass.launcher.data.unregisterSystemReceiver

/** Whether the phone's battery saver is on, followed as it changes. */
@Composable
fun rememberBatterySaver(): Boolean {
    val context = LocalContext.current
    var on by remember(context) { mutableStateOf(isSaving(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                on = isSaving(context)
            }
        }
        context.registerSystemReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        // It may have changed between the first look and now.
        on = isSaving(context)
        onDispose { context.unregisterSystemReceiver(receiver) }
    }
    return on
}

private fun isSaving(context: Context): Boolean = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
