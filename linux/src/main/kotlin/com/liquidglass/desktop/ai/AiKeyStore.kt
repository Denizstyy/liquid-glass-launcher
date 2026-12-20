package com.liquidglass.desktop.ai

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Where the assistant's credential comes from. */
enum class AiKeySource { NONE, STORED, ENVIRONMENT }

/**
 * Stores the user's Anthropic API key in the launcher's config directory, readable only by the
 * user (0600). When no key is stored, the SDK's own lookup (ANTHROPIC_API_KEY or an
 * `ant auth login` profile) is used instead.
 */
class AiKeyStore(private val dir: File, private val env: Map<String, String> = System.getenv(), private val home: String = System.getProperty("user.home")) {

    private val file get() = File(dir, "anthropic-api-key")

    fun load(): String? = try {
        file.takeIf { it.isFile }?.readText()?.trim()?.takeIf { looksLikeKey(it) }
    } catch (e: IOException) {
        null
    }

    fun source(): AiKeySource = when {
        load() != null -> AiKeySource.STORED
        !env["ANTHROPIC_API_KEY"].isNullOrBlank() || !env["ANTHROPIC_AUTH_TOKEN"].isNullOrBlank() -> AiKeySource.ENVIRONMENT
        File(env["ANTHROPIC_CONFIG_DIR"] ?: "$home/.config/anthropic").isDirectory -> AiKeySource.ENVIRONMENT
        else -> AiKeySource.NONE
    }

    /** Returns false when the key is malformed or could not be written. */
    @Synchronized
    fun save(key: String): Boolean {
        val k = key.trim()
        if (!looksLikeKey(k)) return false
        return try {
            dir.mkdirs()
            val tmp = File(dir, "anthropic-api-key.tmp")
            tmp.delete()
            val path = tmp.toPath()
            try {
                Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
            } catch (e: UnsupportedOperationException) {
                Files.createFile(path)
            }
            tmp.writeText(k)
            Files.move(path, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    @Synchronized
    fun clear(): Boolean = !file.exists() || file.delete()

    companion object {
        /** Loose shape check only; the API decides whether the key is valid. */
        fun looksLikeKey(key: String): Boolean = key.length in 20..300 && key.none { it.isWhitespace() } && key.startsWith("sk-")
    }
}
