package com.liquidglass.desktop.data

import com.liquidglass.desktop.model.LauncherSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
    prettyPrint = true
}

/** $XDG_CONFIG_HOME/liquid-glass-launcher, created on demand. */
fun configDir(env: Map<String, String> = System.getenv(), home: String = System.getProperty("user.home")): File {
    val base = env["XDG_CONFIG_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.config"
    return File(base, "liquid-glass-launcher")
}

@Serializable
data class UsageData(val launches: Map<String, Int> = emptyMap(), val lastLaunch: Map<String, Long> = emptyMap())

/** Small JSON file store with atomic replace; corrupt files are moved aside, never crash. */
class JsonFileStore(private val dir: File) {

    fun loadSettings(): LauncherSettings = read("settings.json") { json.decodeFromString(LauncherSettings.serializer(), it) }
        ?.sanitized() ?: LauncherSettings()

    fun saveSettings(settings: LauncherSettings) = write("settings.json", json.encodeToString(LauncherSettings.serializer(), settings))

    fun loadUsage(): UsageData = read("usage.json") { json.decodeFromString(UsageData.serializer(), it) } ?: UsageData()

    fun saveUsage(usage: UsageData) = write("usage.json", json.encodeToString(UsageData.serializer(), usage))

    private fun <T> read(name: String, decode: (String) -> T): T? {
        val file = File(dir, name)
        if (!file.isFile) return null
        return try {
            decode(file.readText())
        } catch (e: SerializationException) {
            quarantine(file)
            null
        } catch (e: IllegalArgumentException) {
            quarantine(file)
            null
        } catch (e: java.io.IOException) {
            null
        }
    }

    private fun quarantine(file: File) {
        file.renameTo(File(file.parentFile, file.name + ".bozuk-" + System.currentTimeMillis()))
    }

    @Synchronized
    private fun write(name: String, text: String): Boolean = try {
        dir.mkdirs()
        val target = File(dir, name)
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(text)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        true
    } catch (e: java.io.IOException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
