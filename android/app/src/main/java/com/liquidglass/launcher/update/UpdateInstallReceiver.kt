package com.liquidglass.launcher.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import com.liquidglass.launcher.LauncherApplication

/** Results of the install session: shows Android's confirmation, or reports why it stopped. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            try {
                if (confirm != null) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    manager(context)?.onInstallPromptShown()
                }
            } catch (e: RuntimeException) {
                Log.w("Updates", "Could not show the install prompt", e)
                report(context, PackageInstaller.STATUS_FAILURE, "onay ekranı açılamadı")
            }
            return
        }
        report(context, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }

    private fun report(context: Context, status: Int, message: String?) {
        manager(context)?.onInstallFinished(status, message)
    }

    private fun manager(context: Context): UpdateManager? =
        (context.applicationContext as? LauncherApplication)?.takeIf { it.isContainerReady }?.container?.updateManager

    companion object {
        const val ACTION = "com.liquidglass.launcher.UPDATE_INSTALL_STATUS"
    }
}
