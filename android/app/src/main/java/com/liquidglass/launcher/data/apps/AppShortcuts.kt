package com.liquidglass.launcher.data.apps

import com.liquidglass.launcher.model.BuiltInWidgetType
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

    /** A shared text, for a note or a to-do list. */
    data class Words(val type: BuiltInWidgetType, val text: String) : PinnedItem
}

/** A quick action an app offers for its icon, such as "Yeni gizli sekme". */
class AppShortcut(val info: ShortcutInfo, val label: String, val icon: ImageBitmap?, val packageKey: String = info.`package`, /** Only for those found by search. */ val app: AppInfo? = null) {
    internal val searched = label.words()
}

private fun String.words(): List<String> = AppSearchEngine.normalize(this).split(' ', '-', '_', '.', ',').filter { it.isNotEmpty() }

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

    /** What all of [apps] offer, for search; without icons, which [withIcon] adds to the few that are shown. */
    suspend fun all(apps: Collection<AppInfo>): List<AppShortcut> = withContext(Dispatchers.IO) {
        try {
            val service = launcherApps?.takeIf { it.hasShortcutHostPermission() } ?: return@withContext emptyList()
            val query = LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC)
            val byComponent = apps.filter { it.user == 0L }.associateBy { it.componentName }
            service.getShortcuts(query, Process.myUserHandle()).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }.mapNotNull { info ->
                val app = byComponent[info.activity] ?: return@mapNotNull null
                val label = (info.longLabel?.takeIf { it.isNotBlank() } ?: info.shortLabel)?.toString()?.trim()
                if (label.isNullOrEmpty()) null else AppShortcut(info, label, null, app.packageKey, app)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "No shortcuts to search in", e)
            emptyList()
        }
    }

    suspend fun withIcon(shortcut: AppShortcut): AppShortcut = withContext(Dispatchers.IO) {
        val icon = launcherApps?.let { icon(it, shortcut.info) }
        AppShortcut(shortcut.info, shortcut.label, icon, shortcut.packageKey, shortcut.app)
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

    companion object {
        /**
         * Those with a word for each word typed: "yeni sek" finds "Yeni sekme". The app's name may stand for some
         * of them ("chrome gizli"), not for all.
         */
        fun matching(query: String, shortcuts: List<AppShortcut>): List<AppShortcut> {
            val typed = query.words()
            if (typed.sumOf { it.length } < 2) return emptyList()
            return shortcuts.filter { shortcut ->
                val app = shortcut.app?.label?.words().orEmpty()
                typed.any { t -> shortcut.searched.any { it.startsWith(t) } } &&
                    typed.all { t -> shortcut.searched.any { it.startsWith(t) } || app.any { it.startsWith(t) } }
            }.sortedBy { !it.searched.first().startsWith(typed.first()) }.take(MAX_FOUND)
        }

        private const val MAX_FOUND = 4
        private const val TAG = "AppShortcuts"
        /** What fits the menu on a small phone; most apps publish four or fewer. */
        private const val MAX = 5
        private const val ICON_PX = 96
    }
}
