package com.liquidglass.tini

import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/** The language model Tini runs on the device. It is downloaded once and never leaves it. */
object TiniModelInfo {
    const val NAME = "Qwen3.5 2B"
    const val FILE = "Qwen3.5-2B-Q4_K_M.gguf"
    const val URL = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf"
    const val SIZE = 1_280_835_840L
    const val SHA256 = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223"

    /** Room left over after the download, so the device itself keeps working. */
    const val SPARE_BYTES = 300L * 1024 * 1024

    fun gb(bytes: Long): String = String.format(Locale.forLanguageTag("tr"), "%.1f GB", bytes / 1e9)

    /** True when [file] is the model, whole and unchanged. */
    fun matches(file: File): Boolean = file.length() == SIZE && sha256(file).equals(SHA256, ignoreCase = true)

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

sealed interface ModelState {
    data object Missing : ModelState
    /** [done] and [total] in bytes; [total] is 0 until the server reports it. */
    data class Downloading(val done: Long, val total: Long, val paused: Boolean = false) : ModelState {
        val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
    }
    data object Verifying : ModelState
    data object Ready : ModelState
    data class Failed(val message: String) : ModelState
}

/** What the assistant needs from the model on disk. */
interface ModelSource {
    val state: StateFlow<ModelState>
    val lowMemory: Boolean
    fun download()
    fun cancel()
}
