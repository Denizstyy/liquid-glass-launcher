package com.liquidglass.launcher.data.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.DisplayMetrics
import android.util.Log
import com.liquidglass.launcher.data.registerSystemReceiver
import com.liquidglass.launcher.model.AppCategoryClassifier
import com.liquidglass.launcher.model.AppInfo

/**
 * The phone's other profiles: second copies of apps ("Uygulama klonu", "Çift uygulama") and work apps.
 * Their apps are listed, started and removed through Android's LauncherApps, not the package manager.
 */
class Profiles(context: Context) {

    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val users = appContext.getSystemService(UserManager::class.java)
    private val own = Process.myUserHandle()

    /** The serial number that [AppInfo.user] holds; 0 for the user of this phone. */
    fun numberOf(user: UserHandle): Long = if (user == own) 0L else users?.getSerialNumberForUser(user) ?: 0L

    private fun handle(number: Long): UserHandle? = if (number == 0L) own else users?.getUserForSerialNumber(number)

    fun handleOf(app: AppInfo): UserHandle = handle(app.user) ?: own

    private fun others(): List<UserHandle> = launcherApps?.profiles.orEmpty().filter { it != own }

    /**
     * The apps by profile. A profile that is paused or not opened since the phone started may not name its
     * apps: they are null then. The answer as a whole is null when Android gave none.
     */
    fun apps(): Map<Long, List<AppInfo>?>? = try {
        others().associate { user -> numberOf(user) to appsOf(user) }.filterKeys { it > 0L }
    } catch (e: RuntimeException) {
        Log.w(TAG, "No answer about other profiles", e)
        null
    }

    private fun appsOf(user: UserHandle): List<AppInfo>? {
        val number = numberOf(user)
        val list = try {
            launcherApps?.getActivityList(null, user).orEmpty()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Profile $number did not name its apps", e)
            return null
        }
        if (list.isEmpty() && (users?.isQuietModeEnabled(user) == true || users?.isUserUnlocked(user) == false)) return null
        // Since Android 10 apps without an icon are listed too, with this page in their place.
        return list.filter { it.name != DETAILS_ONLY && it.componentName.packageName != appContext.packageName }.map { describe(it, number) }.distinctBy { it.key }
    }

    private fun describe(info: LauncherActivityInfo, number: Long): AppInfo {
        val component = info.componentName
        val application: ApplicationInfo? = info.applicationInfo
        val label = info.label?.toString()?.trim().orEmpty().ifEmpty { component.packageName }
        val flags = application?.flags ?: 0
        val system = flags and ApplicationInfo.FLAG_SYSTEM != 0
        return AppInfo(
            key = AppInfo.keyOf(component.packageName, component.className, number),
            packageName = component.packageName,
            className = component.className,
            label = label,
            category = AppCategoryClassifier.classify(component.packageName, label, application),
            isSystemApp = system && flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
            firstInstallTime = info.firstInstallTime,
            lastUpdateTime = info.firstInstallTime,
            isPreinstalled = system,
            user = number,
        )
    }

    private fun entry(app: AppInfo): LauncherActivityInfo? {
        val user = handle(app.user) ?: return null
        return launcherApps?.getActivityList(app.packageName, user)?.firstOrNull { it.name == app.className }
    }

    fun icon(app: AppInfo): Drawable? = try {
        entry(app)?.getIcon(DisplayMetrics.DENSITY_XXXHIGH)
    } catch (e: RuntimeException) {
        Log.w(TAG, "No icon for ${app.key}", e)
        null
    }

    /** Android's own mark for the profile (a briefcase on work apps) on [icon]. */
    fun marked(icon: Drawable, app: AppInfo): Drawable = appContext.packageManager.getUserBadgedIcon(icon, handleOf(app))

    /** False when the app or its profile is gone. A paused work profile makes Android ask to turn it on. */
    fun start(app: AppInfo, bounds: Rect?, options: Bundle?): Boolean = call(app) { service, user -> service.startMainActivity(app.componentName, user, bounds, options) }

    fun showDetails(app: AppInfo): Boolean = call(app) { service, user -> service.startAppDetailsActivity(app.componentName, user, null, null) }

    private fun call(app: AppInfo, what: (LauncherApps, UserHandle) -> Unit): Boolean = try {
        val service = launcherApps
        val user = handle(app.user)
        if (service == null || user == null) {
            false
        } else {
            what(service, user)
            true
        }
    } catch (e: RuntimeException) { // android.content.ActivityNotFoundException and SecurityException too
        Log.w(TAG, "${app.key} did not answer", e)
        false
    }

    /** Tells about every change in another profile, with the app when it is about one. */
    fun watch(onChange: (packageName: String?) -> Unit) {
        val callback = object : LauncherApps.Callback() {
            private fun tell(packageName: String?, user: UserHandle?) {
                if (user != null && user != own) onChange(packageName)
            }
            override fun onPackageAdded(packageName: String?, user: UserHandle?) = tell(packageName, user)
            override fun onPackageRemoved(packageName: String?, user: UserHandle?) = tell(packageName, user)
            override fun onPackageChanged(packageName: String?, user: UserHandle?) = tell(packageName, user)
            override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = tell(null, user)
            override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = tell(null, user)
        }
        try {
            launcherApps?.registerCallback(callback, Handler(Looper.getMainLooper()))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Other profiles are not watched", e)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onChange(null)
        }
        appContext.registerSystemReceiver(
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
                addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
                addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
                addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
                // Intent.ACTION_PROFILE_ADDED and _REMOVED: clones, since Android 12.
                addAction("android.intent.action.PROFILE_ADDED")
                addAction("android.intent.action.PROFILE_REMOVED")
            },
        )
    }

    private companion object {
        const val TAG = "Profiles"
        const val DETAILS_ONLY = "android.app.AppDetailsActivity"
    }
}
