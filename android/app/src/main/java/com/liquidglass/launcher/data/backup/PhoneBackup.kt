package com.liquidglass.launcher.data.backup

import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.backup.Backup
import com.liquidglass.backup.BackupException
import com.liquidglass.backup.BackupFormat
import com.liquidglass.backup.BackupPlatform
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.toConfig
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.time.Instant

/**
 * What a restore would do on this phone. [layout] holds only installed apps; its Android widgets
 * still carry the ids of the phone the backup was made on, see [PhoneBackup.withWidgets].
 */
data class RestorePlan(
    val settings: LauncherSettings,
    /** Null when none of the saved apps is installed: the present home screen then stays. */
    val layout: LauncherLayout?,
    val text: String,
)

/** Turns the home screen and the settings into a backup and back. Pure; no Android calls. */
object PhoneBackup {

    /**
     * Everything the user sets up. Left out: codeMode, a passing state, whether this phone was
     * already asked for a permission, and the hidden and locked apps: people may pass the file on. A new setting has to be added to one of the two; a test reminds.
     */
    val KEYS = setOf(
        "blurIntensity", "refractionStrength", "glassAlpha", "rimIntensity", "gridPreset", "iconScale", "iconShape", "iconLook",
        "showLabels", "labelScale", "labelColor", "iconPackPackage", "accentColor", "themeMode", "backdropSource", "enableNoise", "plainGlass", "notificationBadges", "badgeStyle", "doubleTapLock", "focusMode", "focusApps", "appLimits", "lockPrivateApps", "doubleTap",
        "lockScreenEnabled",
        "lockShowNotifications", "lockNotificationPrivacy", "lockShowMedia", "lockClockStyle", "lockClockFont", "lockClockSize", "lockClockLayout",
        "lockClockColor", "lockTint", "lockDim", "lockShowDate", "lockShowInfoChips", "lockShowToday", "lockShowShortcuts", "lockMessage",
        "motionLevel", "pageTransition", "assistantEnabled", "tiniKeepLoaded", "autoUpdate",
        "dockStyle", "dockIconScale", "swipeUpLibrary", "swipeDown", "autoRotate", "appNames", "appIcons", "appCategories", "lockLayout", "addNewApps", "remindTodos", "lessonReminders", "worldCities", "searchAnswers", "searchPhoneSettings", "searchShortcuts", "searchRecents", "searchWeb", "webEngine", "haptics", "dailyWallpaper",
    )
    val LEFT_OUT = setOf("codeMode", "studyUntil", "studied", "wallpaperPermissionAsked", "hiddenApps", "lockedApps")

    fun create(
        settings: LauncherSettings,
        layout: LauncherLayout,
        apps: Map<String, AppInfo>,
        appVersion: String,
        now: Instant = Instant.now(),
        /** For a copy that never leaves the phone. */
        withPeople: Boolean = false,
    ): Backup = Backup(
        platform = BackupPlatform.ANDROID,
        appVersion = appVersion,
        createdAt = now,
        settings = BackupFormat.pick(LauncherSettings.serializer(), settings.withoutHiddenApps(), KEYS),
        // Not the list of every installed app: people may pass the file on.
        layout = BackupFormat.json.encodeToJsonElement(LauncherLayout.serializer(), (if (withPeople) layout else withoutPeople(layout)).copy(knownAppKeys = emptySet())).jsonObject,
        appNames = LayoutEngine.keysOnHome(layout).mapNotNull { key -> apps[key]?.let { key to it.label } }.toMap(),
    )

    /** Other people's numbers are not the user's to pass on. */
    private fun withoutPeople(layout: LauncherLayout): LauncherLayout =
        LayoutEngine.widgets(layout).filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.PEOPLE }
            .fold(layout) { rest, widget -> LayoutEngine.changeBuiltIn(rest, widget.id) { it.copy(text = "") } }

    private fun LauncherSettings.withoutHiddenApps(): LauncherSettings {
        val hidden = hiddenApps.toSet()
        return copy(appNames = appNames - hidden, appIcons = appIcons - hidden, appCategories = appCategories - hidden, focusApps = focusApps - hidden, appLimits = appLimits - hidden, lockPrivateApps = lockPrivateApps - hidden)
    }

    /** @throws BackupException when the backup's layout is damaged beyond single items. */
    fun plan(
        backup: Backup,
        current: LauncherSettings,
        apps: Map<String, AppInfo>,
        iconPacks: Set<String>,
        /** The shortcuts on this phone's home screen: Android gives out no others. */
        pinned: List<HomeItem.Shortcut> = emptyList(),
    ): RestorePlan {
        var settings = BackupFormat.merge(LauncherSettings.serializer(), current, backup.settings, KEYS).sanitized()
        val lostIconPack = settings.iconPackPackage.let { it != null && it != current.iconPackPackage && it !in iconPacks }
        if (lostIconPack) settings = settings.copy(iconPackPackage = current.iconPackPackage)

        val rebuild = Rebuild(apps, pinned.mapTo(HashSet()) { it.packageName to it.shortcutId })
        val layout = rebuild.layout(backup.layout ?: throw BackupException("Bu yedekte ana ekran düzeni yok; hiçbir şey değiştirilmedi."))
        val missing = rebuild.missing.map { backup.appNames[it] ?: AppInfo.packageOf(it) }.distinct()
        val nothingLeft = rebuild.used.isEmpty() && missing.isNotEmpty()

        val text = buildString {
            append(backup.dateText()?.let { "$it tarihli yedek. " }.orEmpty())
            append(
                if (nothingLeft) {
                    "Yedekteki uygulamaların hiçbiri bu telefonda yüklü değil: şu anki ana ekranın kalacak, yalnızca ayarların değiştirilecek."
                } else {
                    "Şu anki ana ekranın ve ayarların bununla değiştirilecek. Uygulamalar silinmez."
                },
            )
            if (missing.isNotEmpty() && !nothingLeft) {
                append("\n\nYüklü olmadığı için atlanacak: ${BackupFormat.nameList(missing)}. Yükledikten sonra yedeği yeniden geri yükleyebilirsin.")
            }
            if (rebuild.lostShortcuts.isNotEmpty() && !nothingLeft) {
                append("\n\nBu telefonda olmayan kısayollar atlanacak: ${BackupFormat.nameList(rebuild.lostShortcuts)}. Eklendikleri uygulamadan yeniden ekleyebilirsin.")
            }
            if (lostIconPack) append("\n\nİkon paketi yüklü değil; şimdiki ikonlar kalacak.")
        }
        return RestorePlan(settings, layout.takeUnless { nothingLeft }?.let { LayoutEngine.reflow(it, settings.gridPreset.toConfig()) }, text)
    }

    /**
     * Gives each Android widget the id [idFor] finds for it on this phone; widgets it has none for
     * are left out. Returns the layout and how many were.
     */
    fun withWidgets(layout: LauncherLayout, idFor: (HomeItem.AndroidWidget) -> Int?): Pair<LauncherLayout, Int> {
        var dropped = 0
        val pages = layout.pages.map { page ->
            page.copy(
                items = page.items.mapNotNull { item ->
                    fun bound(widget: HomeItem): HomeItem? {
                        if (widget !is HomeItem.AndroidWidget) return widget
                        return idFor(widget)?.let { widget.copy(appWidgetId = it) }.also { if (it == null) dropped++ }
                    }
                    if (item is HomeItem.WidgetStack) LayoutEngine.restack(item, item.widgets.mapNotNull(::bound)) else bound(item)
                },
            )
        }
        return LayoutEngine.removeEmptyPages(layout.copy(pages = pages)) to dropped
    }

    /**
     * Reads a layout item by item, so that one unreadable item does not cost the rest. Ids are made
     * anew and every app is placed once: the screen relies on both.
     */
    private class Rebuild(private val apps: Map<String, AppInfo>, private val pinned: MutableSet<Pair<String, String>>) {
        val lostShortcuts = ArrayList<String>()
        val used = HashSet<String>()
        val missing = LinkedHashSet<String>()
        private val byPackage = apps.values.groupBy { it.packageKey }

        fun layout(saved: JsonObject) = LauncherLayout(
            pages = BackupFormat.array(saved, "pages").filterIsInstance<JsonObject>().map { page ->
                HomePage(LayoutEngine.newId("page"), BackupFormat.array(page, "items").mapNotNull(::item))
            },
            dock = BackupFormat.array(saved, "dock").mapNotNull(::item),
            knownAppKeys = apps.keys.toSet(),
        )

        private fun item(saved: JsonElement): HomeItem? = when (val item = BackupFormat.decodeOrNull(HomeItem.serializer(), saved)) {
            null -> null
            is HomeItem.App -> installed(item.appKey)?.let { item.copy(id = LayoutEngine.newId("app"), appKey = it) }
            is HomeItem.Folder -> {
                val keys = item.folder.appKeys.mapNotNull(::installed)
                val id = LayoutEngine.newId("folder")
                when (keys.size) {
                    0 -> null
                    1 -> HomeItem.App(LayoutEngine.newId("app"), keys[0], item.x, item.y)
                    else -> item.copy(id = id, folder = FolderItem(id, item.folder.name.trim().ifEmpty { "Klasör" }.take(40), keys, item.folder.color))
                }
            }
            is HomeItem.Shortcut ->
                if (pinned.remove(item.packageName to item.shortcutId)) {
                    item.copy(id = LayoutEngine.newId("shortcut"))
                } else {
                    lostShortcuts += item.label
                    null
                }
            is HomeItem.BuiltInWidget -> item.copy(id = LayoutEngine.newId("widget"))
            is HomeItem.AndroidWidget -> item.copy(id = LayoutEngine.newId("awidget"))
            is HomeItem.WidgetStack -> {
                val widgets = item.widgets.mapNotNull { widget ->
                    when (widget) {
                        is HomeItem.BuiltInWidget -> widget.copy(id = LayoutEngine.newId("widget"))
                        is HomeItem.AndroidWidget -> widget.copy(id = LayoutEngine.newId("awidget"))
                        else -> null
                    }
                }
                LayoutEngine.restack(item.copy(id = LayoutEngine.newId("stack")), widgets.take(HomeItem.WidgetStack.MAX))
            }
        }

        /** The key [saved] has here; another version of an app may start from another activity. */
        private fun installed(saved: String): String? {
            val key = saved.takeIf { it in apps } ?: byPackage[AppInfo.packageKeyOf(saved)]?.singleOrNull()?.key
            if (key == null) missing += saved
            return key?.takeIf(used::add)
        }
    }
}
