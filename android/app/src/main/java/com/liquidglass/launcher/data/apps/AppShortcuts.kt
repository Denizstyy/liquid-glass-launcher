package com.liquidglass.launcher.data.apps

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Process
import android.util.DisplayMetrics
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.liquidglass.launcher.model.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What another app asked to put on the home screen and the user agreed to. */
sealed interface PinnedItem {
    data class Shortcut(val packageName: String, val id: String, val label: String) : PinnedItem
    /** [request] is told once the widget has its place, so that the app that offered it hears of it. */
    data class Widget(val provider: ComponentName, val request: LauncherApps.PinItemRequest? = null) : PinnedItem
}

/** A quick action an app offers for its icon, such as "Yeni gizli sekme". */
class AppShortcut(val info: ShortcutInfo, val label: String, val icon: ImageBitmap?, val packageKey: String = info.`package`)

/**
 * Reads and starts the shortcuts apps publish. Android gives them to the default launcher only;
 * everywhere else the lists come back empty.
 */
class AppShortcuts(context: Context, private val profiles: Profiles) {

    private val launcherApps = context.getSystemService(LauncherApps::class.java)

    suspend fun load(app: AppInfo): List<AppShortcut> = withContext(Dispatchers.IO) {
        val service = launcherApps ?: return@withContext emptyList()
        query(service, app).mapNotNull { info ->
            val label = (info.longLabel?.takeIf { it.isNotBlank() } ?: info.shortLabel)?.toString()?.trim()
            if (label.isNullOrEmpty()) null else AppShortcut(info, label, icon(service, info), app.packageKey)
        }.take(MAX)
    }

    private fun query(service: LauncherApps, app: AppInfo): List<ShortcutInfo> = try {
        if (!service.hasShortcutHostPermission()) {
            emptyList()
        } else {
            val query = LauncherApps.ShortcutQuery().setPackage(app.packageName).setActivity(app.componentName).setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
            service.getShortcuts(query, profiles.handleOf(app)).orEmpty()
                // What is only pinned was dropped by the app itself and lives on in another launcher.
                .filter { it.isEnabled && (it.isDynamic || it.isDeclaredInManifest || !it.isPinned) }
                // The order Android recommends: the fixed ones first, each group by its own rank.
                .sortedWith(compareBy<ShortcutInfo> { !it.isDeclaredInManifest }.thenBy { it.rank })
        }
    } catch (e: RuntimeException) { // locked user, or the system service failing on a broken app
        Log.w(TAG, "No shortcuts for ${app.packageName}", e)
        emptyList()
    }

    private fun icon(service: LauncherApps, info: ShortcutInfo): ImageBitmap? = try {
        val drawable: Drawable? = service.getShortcutIconDrawable(info, DisplayMetrics.DENSITY_XXHIGH)
        drawable?.toBitmap(ICON_PX, ICON_PX)?.asImageBitmap()
    } catch (e: RuntimeException) {
        null
    }

    fun start(shortcut: AppShortcut, options: Bundle? = null): Boolean = try {
        launcherApps?.startShortcut(shortcut.info, null, options)
        launcherApps != null
    } catch (e: RuntimeException) { // disabled or gone since the menu was opened
        Log.w(TAG, "Shortcut ${shortcut.info.id} did not start", e)
        false
    }

    fun startPinned(packageName: String, id: String, bounds: Rect?, options: Bundle?): Boolean = try {
        launcherApps?.startShortcut(packageName, id, bounds, options, Process.myUserHandle())
        launcherApps != null
    } catch (e: RuntimeException) { // gone with its app's data, or this is not the default launcher any more
        Log.w(TAG, "Pinned shortcut of $packageName did not start", e)
        false
    }

    private fun pinned(service: LauncherApps, packageName: String): List<ShortcutInfo> = service.getShortcuts(
        LauncherApps.ShortcutQuery().setPackage(packageName).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
        Process.myUserHandle(),
    ).orEmpty()

    suspend fun pinnedIcon(packageName: String, id: String): Drawable? = withContext(Dispatchers.IO) {
        try {
            val service = launcherApps ?: return@withContext null
            pinned(service, packageName).firstOrNull { it.id == id }?.let { service.getShortcutIconDrawable(it, DisplayMetrics.DENSITY_XXHIGH) }
        } catch (e: RuntimeException) {
            Log.w(TAG, "No icon for a shortcut of $packageName", e)
            null
        }
    }

    /** Tells Android which shortcuts of [packageName] are on the home screen: exactly [ids]. */
    suspend fun setPinned(packageName: String, ids: List<String>): Boolean = withContext(Dispatchers.IO) {
        try {
            launcherApps?.pinShortcuts(packageName, ids, Process.myUserHandle())
            launcherApps != null
        } catch (e: RuntimeException) {
            Log.w(TAG, "Shortcuts of $packageName could not be pinned", e)
            false
        }
    }

    private companion object {
        const val TAG = "AppShortcuts"
        /** What fits the menu on a small phone; most apps publish four or fewer. */
        const val MAX = 5
        const val ICON_PX = 96
    }
}
