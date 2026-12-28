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
import com.liquidglass.tini.ModelSource
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniModelInfo
import com.liquidglass.tini.TiniModelInfo.SPARE_BYTES
import com.liquidglass.tini.TiniModelInfo.gb
import java.io.File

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

    /** Whether the next [download] may use mobile data; without it Android waits for Wi-Fi, also when that is lost on the way. */
    var overMobileData = false

    /** App-specific storage: no permission needed, removed with the app. */
    private val dir: File? get() = app.getExternalFilesDir("models")

    val file: File? get() = dir?.let { File(it, TiniModelInfo.FILE) }

    private val partFile: File? get() = dir?.let { File(it, TiniModelInfo.FILE + ".part") }

    /** True when the phone has less memory than the model is comfortable with. */
    override val lowMemory: Boolean
        get() {
            val info = ActivityManager.MemoryInfo()
            app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            return info.totalMem in 1 until COMFORTABLE_RAM
        }

    fun start() {
        val f = file
        when {
            f != null && f.isFile && f.length() == TiniModelInfo.SIZE -> {
                // Ended right after the file was put in its place: only Android's own note of the download is left.
                val id = prefs.getLong(KEY_ID, -1)
                if (id >= 0) {
                    prefs.edit().remove(KEY_ID).apply()
                    downloads.remove(id)
                }
                _state.value = ModelState.Ready
            }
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
            .setAllowedOverMetered(overMobileData)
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
            var unanswered = 0
            while (isActive) {
                val row = try {
                    query(id)
                } catch (e: RuntimeException) {
                    // Android's download service was busy or restarting; the download itself goes on.
                    if (++unanswered < MAX_UNANSWERED) {
                        delay(POLL_MS * unanswered)
                        continue
                    }
                    null
                }
                unanswered = 0
                if (row == null) {
                    prefs.edit().remove(KEY_ID).apply()
                    _state.value = ModelState.Missing
                    return@launch
                }
                when (row.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        // Checking takes a while; ended in the middle, it starts over from the same download.
                        finish()
                        prefs.edit().remove(KEY_ID).apply()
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
                // Waiting for Wi-Fi can take days.
                delay(if (row.status == DownloadManager.STATUS_PAUSED) PAUSED_POLL_MS else POLL_MS)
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
        val ok = TiniModelInfo.matches(part)
        if (!ok) {
            part.delete()
            _state.value = ModelState.Failed("İndirilen dosya bozuk çıktı. Yeniden indirmeyi dene.")
            return
        }
        target.delete()
        _state.value = if (part.renameTo(target)) ModelState.Ready else ModelState.Failed("Model dosyası kaydedilemedi.")
    }

    private data class Row(val status: Int, val reason: Int, val done: Long, val total: Long)

    /** Null when Android no longer knows the download. */
    private fun query(id: Long): Row? {
        val cursor = downloads.query(DownloadManager.Query().setFilterById(id)) ?: throw IllegalStateException("no answer")
        return cursor.use { c ->
            if (!c.moveToFirst()) return null
            Row(
                status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
            )
        }
    }

    private fun failureMessage(reason: Int): String = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "İndirme yer kalmadığı için durdu."
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> "Bağlantı koptu. Yeniden indirmeyi dene."
        in 400..599 -> "Model sunucusu hata verdi ($reason). Biraz sonra yeniden dene."
        else -> "İndirme başarısız oldu. İnternet bağlantını kontrol edip yeniden dene."
    }

    companion object {
        private const val PREFS = "tini_model"
        private const val KEY_ID = "download_id"
        private const val POLL_MS = 700L
        private const val PAUSED_POLL_MS = 10_000L
        private const val MAX_UNANSWERED = 10

        /** Phones with less memory than this can run the model, but slowly and with other apps closed. */
        private const val COMFORTABLE_RAM = 6L * 1024 * 1024 * 1024
    }
}
