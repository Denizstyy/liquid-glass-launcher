package com.liquidglass.launcher.ai

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/** The language model Tini runs on the phone. It is downloaded once and never leaves the device. */
object TiniModelInfo {
    const val NAME = "Qwen3.5 2B"
    const val FILE = "Qwen3.5-2B-Q4_K_M.gguf"
    const val URL = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf"
    const val SIZE = 1_280_835_840L
    const val SHA256 = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223"

    /** Phones with less memory than this can run the model, but slowly and with other apps closed. */
    const val COMFORTABLE_RAM = 6L * 1024 * 1024 * 1024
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

/**
 * Where the model file lives and how it gets there. The download runs in Android's own
 * DownloadManager, so it carries on (and resumes) while the launcher is in the background; this
 * class only follows it and checks the finished file against [TiniModelInfo.SHA256].
 */
class TiniModelStore(
    context: Context,
    private val scope: CoroutineScope,
) : ModelSource {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val downloads = app.getSystemService(DownloadManager::class.java)
    private val _state = MutableStateFlow<ModelState>(ModelState.Missing)
    override val state: StateFlow<ModelState> = _state.asStateFlow()
    private var follower: Job? = null

    /** App-specific storage: no permission needed, removed with the app. */
    private val dir: File? get() = app.getExternalFilesDir("models")

    val file: File? get() = dir?.let { File(it, TiniModelInfo.FILE) }

    private val partFile: File? get() = dir?.let { File(it, TiniModelInfo.FILE + ".part") }

    /** True when the phone has less memory than the model is comfortable with. */
    override val lowMemory: Boolean
        get() {
            val info = ActivityManager.MemoryInfo()
            app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            return info.totalMem in 1 until TiniModelInfo.COMFORTABLE_RAM
        }

    fun start() {
        val f = file
        when {
            f != null && f.isFile && f.length() == TiniModelInfo.SIZE -> _state.value = ModelState.Ready
            prefs.getLong(KEY_ID, -1) >= 0 -> follow(prefs.getLong(KEY_ID, -1))
            else -> _state.value = ModelState.Missing
        }
    }

    override fun download() {
        if (_state.value is ModelState.Downloading || _state.value is ModelState.Verifying || _state.value == ModelState.Ready) return
        val d = dir
        val part = partFile
        if (d == null || part == null) {
            _state.value = ModelState.Failed("Telefonun depolama alanına ulaşılamadı.")
            return
        }
        d.mkdirs()
        val free = try {
            StatFs(d.path).availableBytes
        } catch (e: IllegalArgumentException) {
            Long.MAX_VALUE
        }
        if (free < TiniModelInfo.SIZE + SPARE_BYTES) {
            _state.value = ModelState.Failed(
                "Yer yetmiyor: model için ${gb(TiniModelInfo.SIZE + SPARE_BYTES)} boş alan gerekiyor, telefonda ${gb(free)} var.",
            )
            return
        }
        part.delete()
        val request = DownloadManager.Request(Uri.parse(TiniModelInfo.URL))
            .setTitle("Tini AI")
            .setDescription("Tini'nin dil modeli indiriliyor")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(part))
            .setAllowedOverRoaming(false)
        val id = try {
            downloads.enqueue(request)
        } catch (e: RuntimeException) {
            _state.value = ModelState.Failed("İndirme başlatılamadı.")
            return
        }
        prefs.edit().putLong(KEY_ID, id).apply()
        follow(id)
    }

    override fun cancel() {
        follower?.cancel()
        val id = prefs.getLong(KEY_ID, -1)
        if (id >= 0) downloads.remove(id)
        prefs.edit().remove(KEY_ID).apply()
        partFile?.delete()
        _state.value = ModelState.Missing
    }

    /** Frees the space; Tini then asks to download again. */
    fun delete() {
        cancel()
        file?.delete()
    }

    private fun follow(id: Long) {
        follower?.cancel()
        follower = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val row = query(id)
                if (row == null) {
                    prefs.edit().remove(KEY_ID).apply()
                    _state.value = ModelState.Missing
                    return@launch
                }
                when (row.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        prefs.edit().remove(KEY_ID).apply()
                        finish()
                        // Only after the file has been moved away: remove() also deletes the file it downloaded.
                        downloads.remove(id)
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        prefs.edit().remove(KEY_ID).apply()
                        downloads.remove(id)
                        partFile?.delete()
                        _state.value = ModelState.Failed(failureMessage(row.reason))
                        return@launch
                    }
                    else -> _state.value = ModelState.Downloading(
                        row.done,
                        if (row.total > 0) row.total else TiniModelInfo.SIZE,
                        paused = row.status == DownloadManager.STATUS_PAUSED,
                    )
                }
                delay(POLL_MS)
            }
        }
    }

    private fun finish() {
        val part = partFile
        val target = file
        if (part == null || target == null || !part.isFile) {
            _state.value = ModelState.Failed("İndirilen dosya bulunamadı.")
            return
        }
        _state.value = ModelState.Verifying
        val ok = part.length() == TiniModelInfo.SIZE && sha256(part).equals(TiniModelInfo.SHA256, ignoreCase = true)
        if (!ok) {
            part.delete()
            _state.value = ModelState.Failed("İndirilen dosya bozuk çıktı. Yeniden indirmeyi deneyin.")
            return
        }
        target.delete()
        _state.value = if (part.renameTo(target)) ModelState.Ready else ModelState.Failed("Model dosyası kaydedilemedi.")
    }

    private data class Row(val status: Int, val reason: Int, val done: Long, val total: Long)

    private fun query(id: Long): Row? = try {
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return null
            Row(
                status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
            )
        }
    } catch (e: RuntimeException) {
        null
    }

    private fun failureMessage(reason: Int): String = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "İndirme yer kalmadığı için durdu."
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> "Bağlantı koptu. Yeniden indirmeyi deneyin."
        in 400..599 -> "Model sunucusu hata verdi ($reason). Biraz sonra yeniden deneyin."
        else -> "İndirme başarısız oldu. İnternet bağlantınızı kontrol edip yeniden deneyin."
    }

    companion object {
        private const val PREFS = "tini_model"
        private const val KEY_ID = "download_id"
        private const val POLL_MS = 700L
        private const val SPARE_BYTES = 300L * 1024 * 1024

        fun gb(bytes: Long): String = String.format(java.util.Locale.forLanguageTag("tr"), "%.1f GB", bytes / 1e9)

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered(1 shl 20).use { input ->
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
}
