package com.liquidglass.backup

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The app a backup was made by; layouts of one mean nothing to the other. */
enum class BackupPlatform(val id: String, val displayName: String) {
    ANDROID("android", "Android"),
    LINUX("linux", "Linux"),
}

/** A file that cannot be restored; [message] is shown to the user as it is. */
class BackupException(message: String) : Exception(message)

/** What a backup file holds. [layout] is Android's home screen; on Linux it is part of [settings]. */
data class Backup(
    val platform: BackupPlatform,
    val appVersion: String,
    val createdAt: Instant?,
    val settings: JsonObject,
    val layout: JsonObject? = null,
    /** Names of the apps in the layout, so that a missing one can be named. */
    val appNames: Map<String, String> = emptyMap(),
) {
    /** "27 Aralık 2026"; null when the file does not say. */
    fun dateText(zone: ZoneId = ZoneId.systemDefault()): String? =
        createdAt?.atZone(zone)?.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("tr")))
}

/** The backup file: one JSON object, the same shape on both platforms. */
object BackupFormat {
    const val VERSION = 1
    /** Far above any real backup; a wrong file picked by accident is not read into memory. */
    const val MAX_BYTES = 2 * 1024 * 1024
    private const val FORMAT = "liquid-glass-backup"

    /** Strict on purpose: a value that does not fit is noticed and skipped, not turned into a default. */
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
        prettyPrint = true
    }

    fun fileName(date: LocalDate = LocalDate.now()): String = "liquid-glass-yedek-$date.json"

    fun write(backup: Backup): String = json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("format", JsonPrimitive(FORMAT))
            put("version", JsonPrimitive(VERSION))
            put("platform", JsonPrimitive(backup.platform.id))
            put("appVersion", JsonPrimitive(backup.appVersion))
            backup.createdAt?.let { put("createdAt", JsonPrimitive(it.toString())) }
            put("settings", backup.settings)
            backup.layout?.let { put("layout", it) }
            if (backup.appNames.isNotEmpty()) put("appNames", JsonObject(backup.appNames.mapValues { JsonPrimitive(it.value) }))
        },
    )

    /** @throws BackupException when [text] is not a whole backup made on [platform]. */
    fun read(text: String, platform: BackupPlatform): Backup {
        val root = try {
            json.parseToJsonElement(text.removePrefix("\uFEFF")) as? JsonObject
        } catch (e: SerializationException) {
            null
        } ?: throw BackupException("Bu dosya okunamadı: bozuk ya da Liquid Glass yedeği değil.")
        if (root.text("format") != FORMAT) throw BackupException("Bu dosya bir Liquid Glass yedeği değil.")
        val version = (root["version"] as? JsonPrimitive)?.intOrNull
        if (version == null || version < 1) throw BackupException(DAMAGED)
        if (version > VERSION) throw BackupException("Bu yedek daha yeni bir sürümle alınmış. Önce Liquid Glass'ı güncelle.")
        val from = BackupPlatform.entries.firstOrNull { it.id == root.text("platform") } ?: throw BackupException(DAMAGED)
        if (from != platform) {
            throw BackupException("Bu yedek ${from.displayName} sürümünden alınmış; ${platform.displayName} sürümüne geri yüklenemez.")
        }
        return Backup(
            platform = from,
            appVersion = root.text("appVersion").orEmpty(),
            createdAt = root.text("createdAt")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            settings = root["settings"] as? JsonObject ?: throw BackupException(DAMAGED),
            layout = root["layout"]?.let { it as? JsonObject ?: throw BackupException(DAMAGED) },
            appNames = (root["appNames"] as? JsonObject).orEmpty()
                .mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it.take(60) } }
                .toMap(),
        )
    }

    /** @throws BackupException when there is more than [MAX_BYTES]. */
    @Throws(IOException::class)
    fun readText(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) throw BackupException("Bu dosya bir Liquid Glass yedeği olamayacak kadar büyük.")
        }
        return out.toString("UTF-8")
    }

    /** Only [keys] of [value]: a setting added later stays out of backups until it is listed. */
    fun <T> pick(serializer: KSerializer<T>, value: T, keys: Set<String>): JsonObject =
        JsonObject(json.encodeToJsonElement(serializer, value).jsonObject.filterKeys { it in keys })

    /**
     * [current] with every one of [keys] that [saved] has a usable value for. Settings the file
     * does not know (an older backup) or holds a broken value for keep their current value.
     */
    fun <T> merge(serializer: KSerializer<T>, current: T, saved: JsonObject, keys: Set<String>): T {
        var value = current
        var fields: Map<String, JsonElement> = json.encodeToJsonElement(serializer, current).jsonObject
        for (key in keys) {
            val candidate = fields + (key to (saved[key] ?: continue))
            value = decodeOrNull(serializer, JsonObject(candidate)) ?: continue
            fields = candidate
        }
        return value
    }

    fun <T> decodeOrNull(serializer: KSerializer<T>, element: JsonElement): T? = try {
        json.decodeFromJsonElement(serializer, element)
    } catch (e: IllegalArgumentException) { // SerializationException is one
        null
    }

    /** The array at [key]; none when the field is absent. @throws BackupException when it is something else. */
    fun array(parent: JsonObject, key: String): List<JsonElement> =
        parent[key]?.let { it as? JsonArray ?: throw BackupException(DAMAGED) }.orEmpty()

    /** "Spotify, Notlar, Takvim ve 4 uygulama daha". */
    fun nameList(names: List<String>, max: Int = 3): String =
        if (names.size <= max + 1) names.joinToString() else names.take(max).joinToString() + " ve ${names.size - max} uygulama daha"

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private const val DAMAGED = "Bu yedek dosyası bozuk; hiçbir şey değiştirilmedi."
}
