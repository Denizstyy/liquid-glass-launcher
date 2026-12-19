package com.liquidglass.launcher.data.apps

import com.liquidglass.launcher.data.registerSystemReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log

sealed interface PackageEvent {
    val packageName: String

    data class Added(override val packageName: String) : PackageEvent
    data class Removed(override val packageName: String) : PackageEvent
    /** Updated, replaced, component enabled/disabled, or became available again. */
    data class Changed(override val packageName: String) : PackageEvent
}

/**
 * Listens to package broadcasts. Implicit package broadcasts are not delivered to
 * manifest receivers since Android 8.0, so this receiver is registered at runtime by the
 * application container and lives as long as the process.
 */
class PackageChangeReceiver(
    private val onEvent: (PackageEvent) -> Unit,
) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        try {
            when (action) {
                Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE,
                Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE -> {
                    val packages = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_PACKAGE_LIST).orEmpty()
                    packages.forEach { onEvent(PackageEvent.Changed(it)) }
                }
                else -> {
                    val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
                    val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    when (action) {
                        Intent.ACTION_PACKAGE_ADDED ->
                            onEvent(if (replacing) PackageEvent.Changed(pkg) else PackageEvent.Added(pkg))
                        // A removal that is part of an update is followed by ADDED/REPLACED.
                        Intent.ACTION_PACKAGE_REMOVED -> if (!replacing) onEvent(PackageEvent.Removed(pkg))
                        Intent.ACTION_PACKAGE_REPLACED,
                        Intent.ACTION_PACKAGE_CHANGED -> onEvent(PackageEvent.Changed(pkg))
                    }
                }
            }
        } catch (e: RuntimeException) {
            // Malformed extras from a misbehaving sender must never crash the launcher.
            Log.w(TAG, "Ignoring malformed package broadcast $action", e)
        }
    }

    companion object {
        private const val TAG = "PackageChangeReceiver"

        fun register(context: Context, receiver: PackageChangeReceiver) {
            val packageFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            val externalFilter = IntentFilter().apply {
                addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
                addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
            }
            // System broadcasts are delivered to non-exported receivers.
            context.registerSystemReceiver(receiver, packageFilter)
            context.registerSystemReceiver(receiver, externalFilter)
        }
    }
}
