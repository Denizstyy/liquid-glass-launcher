package com.liquidglass.launcher.data.backup

import android.util.AtomicFile
import android.util.Log
import com.liquidglass.backup.Backup
import com.liquidglass.backup.BackupException
import com.liquidglass.backup.BackupFormat
import com.liquidglass.backup.BackupPlatform
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** A home screen the launcher remembers by itself. */
data class LocalBackup(val at: Instant, val pages: Int, val items: Int)

/**
 * The last few states of the home screen and the settings, in the launcher's own folder: a way back
 * from a reset or a mishap. They leave the phone with the launcher; a backup file is for that.
 */
class LocalBackups(private val dir: File) {

    /**
     * Keeps [backup] unless it says the same as the newest one. A routine one ([always] false) also
     * waits until a day has passed.
     */
    @Synchronized
    fun save(backup: Backup, always: Boolean) {
        val at = backup.createdAt ?: Instant.now()
        val files = files()
        val newest = files.firstOrNull()
        if (newest != null) {
            // A clock set back leaves times ahead of now; that must not stop the saving.
            if (!always && Duration.between(newest.first, at) in Duration.ZERO..EVERY) return
            val last = read(newest.first)
            if (last != null && last.layout == backup.layout && last.settings == backup.settings) return
        }
        try {
            dir.mkdirs()
            val file = AtomicFile(File(dir, "${at.toEpochMilli()}$ENDING"))
            val out = file.startWrite()
            try {
                out.write(BackupFormat.write(backup).toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
            files().drop(KEEP).forEach { it.second.delete() }
        } catch (e: IOException) {
            Log.w(TAG, "The home screen could not be remembered", e)
        }
    }

    /** Newest first; damaged ones are left out. */
    @Synchronized
    fun list(): List<LocalBackup> = files().mapNotNull { (at, _) ->
        val layout = read(at)?.layout ?: return@mapNotNull null
        val pages = (layout["pages"] as? JsonArray).orEmpty().map { ((it as? JsonObject)?.get("items") as? JsonArray).orEmpty().size }.filter { it > 0 }
        LocalBackup(at, pages.size, pages.sum() + (layout["dock"] as? JsonArray).orEmpty().size)
    }

    @Synchronized
    fun read(at: Instant): Backup? = try {
        BackupFormat.read(AtomicFile(File(dir, "${at.toEpochMilli()}$ENDING")).readFully().decodeToString(), BackupPlatform.ANDROID)
    } catch (e: IOException) {
        null
    } catch (e: BackupException) {
        null
    }

    private fun files(): List<Pair<Instant, File>> = dir.listFiles().orEmpty()
        .mapNotNull { f -> f.name.takeIf { it.endsWith(ENDING) }?.removeSuffix(ENDING)?.toLongOrNull()?.let { Instant.ofEpochMilli(it) to f } }
        .sortedByDescending { it.first }

    private companion object {
        const val TAG = "LocalBackups"
        const val ENDING = ".json"
        const val KEEP = 10
        val EVERY: Duration = Duration.ofHours(20)
    }
}
