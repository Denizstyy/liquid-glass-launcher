package com.liquidglass.launcher.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/** What downloads/latest.json in the repository says about the newest release. */
@Serializable
data class ReleaseManifest(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val apkSha256: String = "",
    val notes: String = "",
)

/** Checks on a manifest before anything is downloaded; pure, so tests cover them directly. */
object ReleaseRules {
    const val MANIFEST_URL = "https://raw.githubusercontent.com/Denizstyy/liquid-glass-launcher/main/downloads/latest.json"
    private val TRUSTED_HOSTS = setOf("raw.githubusercontent.com", "github.com", "objects.githubusercontent.com")
    const val MAX_APK_BYTES = 200L * 1024 * 1024

    fun isTrustedUrl(url: String): Boolean = try {
        val uri = URI(url)
        uri.scheme == "https" && uri.host in TRUSTED_HOSTS
    } catch (e: Exception) {
        false
    }

    fun isSha256(value: String): Boolean = value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** The manifest names a newer, well-formed APK than [installedCode]. */
    fun offersUpdate(manifest: ReleaseManifest, installedCode: Long): Boolean =
        manifest.versionCode > installedCode && manifest.versionName.isNotBlank() &&
            isTrustedUrl(manifest.apkUrl) && isSha256(manifest.apkSha256)
}

@Immutable
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val versionName: String) : UpdateState
    data class Available(val release: ReleaseManifest) : UpdateState
    /** [progress] is 0..1, or -1 while the size is unknown. */
    data class Downloading(val release: ReleaseManifest, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: ReleaseManifest) : UpdateState
    /** Android asks once that this app be allowed to install updates. */
    data class NeedsPermission(val release: ReleaseManifest) : UpdateState
    data class Installing(val release: ReleaseManifest) : UpdateState
    data class Failed(val message: String, val release: ReleaseManifest? = null) : UpdateState
}

/** True on mobile data, and when Android does not say. */
internal fun isMetered(context: Context): Boolean = try {
    context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true
} catch (e: RuntimeException) {
    true
}

/** A plain HTTP GET; swapped out in tests. */
fun interface UpdateTransport {
    /** Opens [url]; returns the body and its length (-1 when unknown). Throws IOException on failure. */
    fun open(url: String): Pair<InputStream, Long>
}

private val httpTransport = UpdateTransport { url ->
    var current = URL(url)
    var redirects = 0
    while (true) {
        val c = current.openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = false
        c.setRequestProperty("User-Agent", "LiquidGlassLauncher-Updater")
        val code = c.responseCode
        if (code in 300..399) {
            val next = c.getHeaderField("Location") ?: throw IOException("Yönlendirme adresi yok")
            c.disconnect()
            val target = URL(current, next)
            if (!ReleaseRules.isTrustedUrl(target.toString()) || ++redirects > 5) throw IOException("Güvenilmeyen yönlendirme")
            current = target
            continue
        }
        if (code != 200) {
            c.disconnect()
            throw IOException("HTTP $code")
        }
        return@UpdateTransport c.inputStream to c.contentLengthLong
    }
    @Suppress("UNREACHABLE_CODE")
    throw IOException()
}

/**
 * Finds, downloads and installs new releases (UDF: [state] is the only output). The APK must
 * match the manifest's SHA-256, carry this app's package name and be signed with this app's
 * certificate before Android is asked to install it; Android then asks the user to confirm.
 */
class UpdateManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val json: Json,
    private val installedCode: Long = installedVersionCode(context),
    private val transport: UpdateTransport = httpTransport,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val verifyApk: (File) -> String? = { apkProblem(context, it) },
    private val now: () -> Long = System::currentTimeMillis,
    private val wasUpdated: () -> Boolean = { wasUpdated(context) },
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private var job: Job? = null
    @Volatile private var promptShownAt: Long? = null
    private val dir get() = File(context.cacheDir, "updates")
    private fun apkFile(release: ReleaseManifest) = File(dir, "LiquidGlassLauncher-${release.versionCode}.apk")

    /** Release whose banner the user closed; the settings screen still shows it. */
    private val _dismissed = MutableStateFlow(prefs.getInt(KEY_DISMISSED, 0))
    val dismissedVersion: StateFlow<Int> = _dismissed.asStateFlow()

    /** This version came by an update, and the user has not seen or closed what is new in it. */
    private val _hasNews = MutableStateFlow(isNewToUser())
    val hasNews: StateFlow<Boolean> = _hasNews.asStateFlow()

    private fun isNewToUser(): Boolean {
        val seen = prefs.getLong(KEY_NEWS_SEEN, 0L)
        if (seen >= installedCode) return false
        if (seen > 0L || wasUpdated()) return true
        // Everything is new to someone who has just installed it.
        prefs.edit().putLong(KEY_NEWS_SEEN, installedCode).apply()
        return false
    }

    /** For tests: reads the stored version again, as a new start would. */
    @androidx.annotation.VisibleForTesting
    internal fun recheckNews() {
        _hasNews.value = isNewToUser()
    }

    fun newsSeen() {
        prefs.edit().putLong(KEY_NEWS_SEEN, installedCode).apply()
        _hasNews.value = false
    }

    init {
        // Leftovers of releases that are installed by now.
        scope.launch(io) {
            dir.listFiles()?.forEach { f ->
                val code = f.name.removePrefix("LiquidGlassLauncher-").removeSuffix(".apk").toLongOrNull()
                if (code == null || code <= installedCode) f.delete()
            }
        }
    }

    /** Automatic check, at most every [CHECK_INTERVAL_MS]; downloads on its own only on unmetered networks. */
    fun checkIfDue(autoDownload: Boolean) {
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (now() - last in 0 until CHECK_INTERVAL_MS) return
        check(autoDownload = autoDownload && !isMetered(context), asked = false)
    }

    /** The settings screen's "Şimdi denetle". */
    fun checkNow() = check(autoDownload = false, asked = true)

    private fun check(autoDownload: Boolean, asked: Boolean) {
        // Done but for the last few steps, a job does not stand in the way: the lock lets the check wait for it.
        val ending = _state.value.let { it is UpdateState.ReadyToInstall || it is UpdateState.UpToDate }
        if (job?.isActive == true && !ending) return
        // Android is asking the user about the downloaded update: a check must not take that answer's place.
        if (_state.value.let { it is UpdateState.Installing || it is UpdateState.NeedsPermission }) return
        job = scope.launch {
            lock.withLock {
                val before = _state.value
                _state.value = UpdateState.Checking
                val release = try {
                    withContext(io) {
                        val (body, _) = transport.open(ReleaseRules.MANIFEST_URL)
                        val text = body.use { it.readBytes().decodeToString() }
                        json.decodeFromString(ReleaseManifest.serializer(), text)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Update check failed", e)
                    // Nobody waits for the answer of an automatic check, and what was found or downloaded before still stands.
                    _state.value = if (asked) UpdateState.Failed("Güncellemeler denetlenemedi. İnternet bağlantını kontrol et.") else before
                    return@withLock
                }
                prefs.edit().putLong(KEY_LAST_CHECK, now()).apply()
                if (!ReleaseRules.offersUpdate(release, installedCode)) {
                    _state.value = UpdateState.UpToDate(release.versionName.ifBlank { "—" })
                    return@withLock
                }
                if (withContext(io) { apkFile(release).isFile && sha256(apkFile(release)).equals(release.apkSha256, ignoreCase = true) }) {
                    _state.value = UpdateState.ReadyToInstall(release)
                    return@withLock
                }
                _state.value = UpdateState.Available(release)
                if (autoDownload) downloadLocked(release)
            }
        }
    }

    /** Downloads the release shown as available. */
    fun download() {
        val asked = _state.value
        val release = when (asked) {
            is UpdateState.Available -> asked.release
            is UpdateState.Failed -> asked.release
            else -> null
        } ?: return
        // The check that found the release may still be ending, so wait for it instead of dropping the tap.
        job = scope.launch {
            lock.withLock {
                // Something else moved on since the tap: an automatic download, or an earlier tap.
                if (_state.value == asked) downloadLocked(release)
            }
        }
    }

    private suspend fun downloadLocked(release: ReleaseManifest) {
        _state.value = UpdateState.Downloading(release, -1f)
        val target = apkFile(release)
        val problem: String? = withContext(io) {
            val part = File(dir, target.name + ".part")
            try {
                dir.mkdirs()
                val (body, length) = transport.open(release.apkUrl)
                if (length > ReleaseRules.MAX_APK_BYTES) return@withContext "Güncelleme dosyası beklenenden büyük."
                val digest = MessageDigest.getInstance("SHA-256")
                var read = 0L
                var lastShown = -1
                body.use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            read += n
                            if (read > ReleaseRules.MAX_APK_BYTES) return@withContext "Güncelleme dosyası beklenenden büyük."
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                            if (length > 0) {
                                val pct = (read * 100 / length).toInt()
                                if (pct != lastShown) {
                                    lastShown = pct
                                    _state.value = UpdateState.Downloading(release, pct / 100f)
                                }
                            }
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!hash.equals(release.apkSha256, ignoreCase = true)) {
                    return@withContext "İndirilen dosya doğrulanamadı. Birkaç dakika sonra tekrar dene."
                }
                verifyApk(part)?.let { return@withContext it }
                if (!part.renameTo(target)) return@withContext "Güncelleme kaydedilemedi."
                // Releases that were downloaded and never installed; each takes over ten megabytes.
                dir.listFiles()?.filter { it != target }?.forEach { it.delete() }
                null
            } catch (e: IOException) {
                Log.w(TAG, "Update download failed", e)
                "Güncelleme indirilemedi. İnternet bağlantını kontrol et."
            } finally {
                part.delete()
            }
        }
        _state.value = if (problem == null) UpdateState.ReadyToInstall(release) else UpdateState.Failed(problem, release)
    }

    /**
     * Hands the downloaded APK to Android's installer, which asks the user to confirm. Returns an
     * intent to show first when Android needs this app to be allowed to install updates.
     */
    fun install(): Intent? {
        val release = releaseOf(_state.value) ?: return null
        val file = apkFile(release)
        if (!file.isFile) {
            _state.value = UpdateState.Available(release)
            return null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(release)
            return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        promptShownAt = null
        _state.value = UpdateState.Installing(release)
        scope.launch(io) {
            try {
                commitSession(file)
            } catch (e: Exception) {
                Log.w(TAG, "Install session failed", e)
                _state.value = UpdateState.Failed("Güncelleme başlatılamadı. Tekrar dene.", release)
            }
        }
        return null
    }

    @SuppressLint("RequestInstallPackagesPolicy")
    private fun commitSession(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            // After the first self-update Android can skip the prompt for updates this app installs.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    input.copyTo(out, 64 * 1024)
                    session.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(
                context, id, Intent(context, UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION), flags,
            )
            session.commit(callback.intentSender)
        }
    }

    /** From [UpdateInstallReceiver]: the installer gave up or the user declined. */
    fun onInstallFinished(status: Int, message: String?) {
        val release = releaseOf(_state.value)
        _state.update {
            when (status) {
                PackageInstaller.STATUS_SUCCESS -> UpdateState.UpToDate(release?.versionName.orEmpty())
                PackageInstaller.STATUS_FAILURE_ABORTED -> if (release != null) UpdateState.ReadyToInstall(release) else UpdateState.Idle
                PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                    UpdateState.Failed("Bu güncelleme mevcut kurulumla uyumlu değil. APK'yı siteden elle kur.", release)
                PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Failed("Yükleme için telefonda yer yok.", release)
                else -> UpdateState.Failed("Güncelleme yüklenemedi" + (message?.let { " ($it)" } ?: "") + ".", release)
            }
        }
    }

    /** From [UpdateInstallReceiver]: Android's confirmation is on the screen. */
    fun onInstallPromptShown() {
        promptShownAt = now()
    }

    /** The launcher is in front again, maybe from the "install unknown apps" screen or Android's confirmation. */
    fun onReturnToLauncher() {
        val s = _state.value
        val shown = promptShownAt
        // Leaving the confirmation with the home button sends no answer; offer the button again.
        // A confirmed install needs a moment and then restarts the launcher by itself.
        if (s is UpdateState.Installing && shown != null) {
            scope.launch {
                delay(PROMPT_ANSWER_MS)
                if (promptShownAt == shown) _state.compareAndSet(s, UpdateState.ReadyToInstall(s.release))
            }
        }
        if (s is UpdateState.NeedsPermission) {
            _state.value = UpdateState.ReadyToInstall(s.release)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) install()
        }
    }

    fun dismissBanner() {
        val code = releaseOf(_state.value)?.versionCode ?: return
        prefs.edit().putInt(KEY_DISMISSED, code).apply()
        _dismissed.value = code
    }

    private fun releaseOf(s: UpdateState): ReleaseManifest? = when (s) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.ReadyToInstall -> s.release
        is UpdateState.NeedsPermission -> s.release
        is UpdateState.Installing -> s.release
        is UpdateState.Failed -> s.release
        else -> null
    }

    companion object {
        private const val TAG = "Updates"
        private const val KEY_LAST_CHECK = "last_check"
        private const val KEY_DISMISSED = "dismissed_version"
        private const val KEY_NEWS_SEEN = "news_seen"
        const val PROMPT_ANSWER_MS = 20_000L
        const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun wasUpdated(context: Context): Boolean = try {
            context.packageManager.getPackageInfo(context.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime }
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }

        fun installedVersionCode(context: Context): Long = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        } catch (e: Exception) {
            Long.MAX_VALUE
        }

        /** Null when [file] is a newer build of this app with the same signing certificate. */
        fun apkProblem(context: Context, file: File): String? {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
            val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return "İndirilen dosya bir uygulama paketi değil."
            if (archive.packageName != context.packageName) return "İndirilen paket bu uygulamaya ait değil."
            val installed = try {
                pm.getPackageInfo(context.packageName, flags)
            } catch (e: PackageManager.NameNotFoundException) {
                return null
            }
            return if (signers(archive) == signers(installed) && signers(installed).isNotEmpty()) null
            else "Güncelleme farklı bir imzayla imzalanmış; güvenlik için yüklenmedi."
        }

        private fun signers(info: PackageInfo): Set<String> {
            val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
            } else {
                @Suppress("DEPRECATION") info.signatures
            }
            return sigs.orEmpty().map { s ->
                MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
            }.toSet()
        }
    }
}
