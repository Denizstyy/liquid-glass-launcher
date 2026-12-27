package com.liquidglass.desktop.state

import com.liquidglass.backup.Backup
import com.liquidglass.backup.BackupException
import com.liquidglass.backup.BackupFormat
import com.liquidglass.backup.BackupPlatform
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.WallpaperLocator
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

/** What a restore would do, for the question asked before it. */
data class RestorePreview(val backup: Backup, val text: String)

/** Turns the launcher's settings (home page, dock and lock look included) into a backup and back. */
object DesktopBackup {

    /**
     * Everything the user sets up. Left out: codeMode, which is a passing state. A new setting has
     * to be added to one of the two; a test reminds.
     */
    val KEYS = setOf(
        "theme", "iconSize", "columns", "rows", "glassIntensity", "blurRadius", "wallpaperPath", "favorites", "homeApps",
        "showWidgets", "showSuggestions", "hideOnLaunch", "hideOnFocusLoss", "defaultView", "motion", "assistantEnabled",
        "tiniKeepLoaded", "autoUpdate", "lockColor", "lockAccent", "lockUseWallpaper", "lockShowIndicator",
        "lockShowFailedAttempts", "lockIgnoreEmptyPassword", "searchOff", "searchOn", "searchOrder", "searchPrivate", "searchWholeHome",
    )
    val LEFT_OUT = setOf("codeMode")

    fun create(settings: LauncherSettings, apps: List<DesktopApp>, appVersion: String, now: Instant = Instant.now()): Backup {
        val used = (settings.homeApps.orEmpty() + settings.favorites).toSet()
        return Backup(
            platform = BackupPlatform.LINUX,
            appVersion = appVersion,
            createdAt = now,
            settings = BackupFormat.pick(LauncherSettings.serializer(), settings, KEYS),
            appNames = apps.filter { it.id in used }.associate { it.id to it.name },
        )
    }

    /**
     * [current] with [backup] applied. Apps that are not installed stay in the lists: the home page
     * and the dock skip them and show them in their place once they are installed.
     */
    fun apply(backup: Backup, current: LauncherSettings): LauncherSettings {
        val merged = BackupFormat.merge(LauncherSettings.serializer(), current, backup.settings, KEYS)
        return merged.copy(
            homeApps = merged.homeApps ?: current.homeApps,
            wallpaperPath = if (hasWallpaper(merged)) merged.wallpaperPath else current.wallpaperPath,
        ).sanitized()
    }

    fun preview(backup: Backup, current: LauncherSettings, apps: List<DesktopApp>): RestorePreview {
        val merged = BackupFormat.merge(LauncherSettings.serializer(), current, backup.settings, KEYS).sanitized()
        val installed = apps.mapTo(HashSet()) { it.id }
        val missing = (merged.homeApps.orEmpty() + merged.favorites).distinct().filter { it !in installed }
            .map { backup.appNames[it] ?: it.removeSuffix(".desktop") }
        val text = buildString {
            append(backup.dateText()?.let { "$it tarihli yedek" } ?: "Seçilen yedek")
            append(": ana ekranda ${merged.homeApps.orEmpty().size}, dock'ta ${merged.favorites.size} uygulama. ")
            append("Şu anki düzenin ve ayarların bunlarla değiştirilecek.")
            if (missing.isNotEmpty()) append("\nYüklü olmayanlar: ${BackupFormat.nameList(missing)}. Yüklediğinde yerlerinde görünürler.")
            if (!hasWallpaper(merged)) append("\nDuvar kağıdı dosyası bu bilgisayarda yok; şimdiki kalacak.")
        }
        return RestorePreview(backup, text)
    }

    private fun hasWallpaper(settings: LauncherSettings): Boolean {
        val file = File(settings.wallpaperPath ?: return true)
        return file.isAbsolute && file.isFile && file.extension.lowercase() in WallpaperLocator.IMAGE_EXTENSIONS
    }

    /** Written beside [file] first, so that a full disk never costs an older backup of that name. */
    @Throws(IOException::class)
    fun save(backup: Backup, file: File) {
        val tmp = File(file.absoluteFile.parentFile, "." + file.name + ".tmp")
        try {
            tmp.writeText(BackupFormat.write(backup))
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    /** @throws BackupException when [file] is not a backup of this launcher. */
    @Throws(IOException::class)
    fun load(file: File): Backup = BackupFormat.read(file.inputStream().use(BackupFormat::readText), BackupPlatform.LINUX)
}
