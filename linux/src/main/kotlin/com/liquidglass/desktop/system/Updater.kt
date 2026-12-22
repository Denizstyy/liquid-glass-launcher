package com.liquidglass.desktop.system

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
import java.util.concurrent.TimeUnit

/** The Linux part of downloads/latest.json in the repository. */
@Serializable
data class LinuxRelease(
    val linuxVersion: String = "",
    val debUrl: String = "",
    val debSha256: String = "",
    val tarUrl: String = "",
    val tarSha256: String = "",
    val notes: String = "",
)

/** How this copy was installed, which decides how it updates. */
enum class InstallKind {
    /** The .deb package under /opt: updated with the package manager, which asks for the password. */
    DEB,
    /** install.sh under ~/.local/share: replaced in place, no password. */
    USER,
    /** Run from an unpacked archive or a build: updated by hand. */
    OTHER;

    companion object {
        fun detect(appPath: String? = System.getProperty("jpackage.app-path"), home: String = System.getProperty("user.home"), env: Map<String, String> = System.getenv()): InstallKind {
            val path = appPath ?: return OTHER
            val data = env["XDG_DATA_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.local/share"
            return when {
                path.startsWith("/opt/liquid-glass-launcher/") -> DEB
                path.startsWith("$data/liquid-glass-launcher/app/") -> USER
                else -> OTHER
            }
        }
    }
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val version: String) : UpdateState
    data class Available(val release: LinuxRelease) : UpdateState
    /** [progress] is 0..1, or -1 while the size is unknown. */
    data class Downloading(val release: LinuxRelease, val progress: Float) : UpdateState
    data class Installing(val release: LinuxRelease) : UpdateState
    /** Installed; the new version runs after a restart. */
    data class Installed(val release: LinuxRelease) : UpdateState
    /** This copy cannot replace itself; [hint] says how to update. */
    data class Manual(val release: LinuxRelease, val hint: String) : UpdateState
    data class Failed(val message: String, val release: LinuxRelease? = null) : UpdateState
}

object UpdateRules {
    const val MANIFEST_URL = "https://raw.githubusercontent.com/Denizstyy/liquid-glass-launcher/main/downloads/latest.json"
    const val MAX_BYTES = 400L * 1024 * 1024
    private val TRUSTED_HOSTS = setOf("raw.githubusercontent.com", "github.com", "objects.githubusercontent.com")

    fun isTrustedUrl(url: String): Boolean = try {
        val uri = URI(url)
        uri.scheme == "https" && uri.host in TRUSTED_HOSTS
    } catch (e: Exception) {
        false
    }

    fun isSha256(value: String) = value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** -1, 0 or 1; missing or non-numeric parts count as 0. */
    fun compareVersions(a: String, b: String): Int {
        val x = a.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun offersUpdate(release: LinuxRelease, current: String): Boolean =
        release.linuxVersion.isNotBlank() && compareVersions(release.linuxVersion, current) > 0 &&
            isTrustedUrl(release.debUrl) && isSha256(release.debSha256) &&
            isTrustedUrl(release.tarUrl) && isSha256(release.tarSha256)
}

/** A plain HTTP GET; swapped out in tests. */
fun interface UpdateTransport {
    fun open(url: String): Pair<InputStream, Long>
}

/** Runs a command and returns its exit status and output; swapped out in tests. */
fun interface CommandRunner {
    fun run(command: List<String>, timeoutSeconds: Long): Pair<Int, String>
}

val httpUpdateTransport = UpdateTransport { url ->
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
            if (!UpdateRules.isTrustedUrl(target.toString()) || ++redirects > 5) throw IOException("Güvenilmeyen yönlendirme")
            current = target
            continue
        }
        if (code != 200) {
            c.disconnect()
            throw IOException("HTTP $code")
        }
        return@UpdateTransport c.inputStream to c.contentLengthLong
    }
    throw IOException()
}

val processRunner = CommandRunner { command, timeout ->
    val p = ProcessBuilder(command).redirectErrorStream(true).start()
    val out = StringBuilder()
    val reader = Thread { p.inputStream.bufferedReader().forEachLine { if (out.length < 8000) out.appendLine(it) } }.apply { isDaemon = true; start() }
    if (!p.waitFor(timeout, TimeUnit.SECONDS)) {
        p.destroyForcibly()
        return@CommandRunner -1 to "zaman aşımı"
    }
    reader.join(1000)
    p.exitValue() to out.toString()
}

/** True when [name] is an executable on PATH. */
fun onPath(name: String, path: String? = System.getenv("PATH")): Boolean =
    path.orEmpty().split(':').any { it.isNotEmpty() && File(it, name).canExecute() }

/**
 * Finds, downloads and installs new releases (UDF: [state] is the only output). Downloads are
 * checked against the manifest's SHA-256 before anything runs. A .deb install goes through
 * pkexec, so the system asks for the password; a per-user install runs the release's install.sh.
 */
class Updater(
    private val scope: CoroutineScope,
    private val currentVersion: String,
    private val cacheDir: File,
    private val kind: InstallKind = InstallKind.detect(),
    private val transport: UpdateTransport = httpUpdateTransport,
    private val runner: CommandRunner = processRunner,
    private val hasCommand: (String) -> Boolean = { onPath(it) },
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null
    private val stamp get() = File(cacheDir, "last-check")

    /** Automatic check, at most every [CHECK_INTERVAL_MS]; with [autoDownload] it also fetches the release. */
    fun checkIfDue(autoDownload: Boolean) {
        val last = stamp.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() ?: 0L
        if (now() - last in 0 until CHECK_INTERVAL_MS) return
        check(autoDownload)
    }

    fun checkNow() = check(autoDownload = false)

    private fun check(autoDownload: Boolean) {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = UpdateState.Checking
            val release = try {
                withContext(io) {
                    val (body, _) = transport.open(UpdateRules.MANIFEST_URL)
                    json.decodeFromString(LinuxRelease.serializer(), body.use { it.readBytes().decodeToString() })
                }
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("Güncellemeler denetlenemedi. İnternet bağlantınızı kontrol edin.")
                return@launch
            }
            withContext(io) {
                try {
                    cacheDir.mkdirs()
                    stamp.writeText(now().toString())
                } catch (e: IOException) {
                    // Only throttling is lost.
                }
            }
            if (!UpdateRules.offersUpdate(release, currentVersion)) {
                _state.value = UpdateState.UpToDate(currentVersion)
                return@launch
            }
            if (kind == InstallKind.OTHER) {
                _state.value = UpdateState.Manual(release, "Bu kopya elle kuruldu. Yeni sürümü siteden indirip kurun.")
                return@launch
            }
            _state.value = UpdateState.Available(release)
            if (autoDownload) downloadAndInstall(release)
        }
    }

    /** Downloads, verifies and installs the release shown as available. */
    fun install() {
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release
            else -> null
        } ?: return
        if (job?.isActive == true) return
        job = scope.launch { downloadAndInstall(release) }
    }

    private suspend fun downloadAndInstall(release: LinuxRelease) {
        val deb = kind == InstallKind.DEB
        val url = if (deb) release.debUrl else release.tarUrl
        val sha = if (deb) release.debSha256 else release.tarSha256
        val file = File(cacheDir, if (deb) "liquid-glass-launcher_${release.linuxVersion}_amd64.deb" else "liquid-glass-launcher-${release.linuxVersion}-linux-x64.tar.gz")
        _state.value = UpdateState.Downloading(release, -1f)
        val problem = withContext(io) { download(url, sha, file, release) }
        if (problem != null) {
            _state.value = UpdateState.Failed(problem, release)
            return
        }
        _state.value = UpdateState.Installing(release)
        val failure = withContext(io) { if (deb) installDeb(file) else installUser(file, release) }
        _state.value = if (failure == null) UpdateState.Installed(release) else UpdateState.Failed(failure, release)
    }

    private fun download(url: String, sha: String, target: File, release: LinuxRelease): String? {
        if (target.isFile && sha256(target).equals(sha, ignoreCase = true)) return null
        val part = File(target.path + ".part")
        return try {
            cacheDir.mkdirs()
            val (body, length) = transport.open(url)
            if (length > UpdateRules.MAX_BYTES) return "Güncelleme dosyası beklenenden büyük."
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            var shown = -1
            body.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        read += n
                        if (read > UpdateRules.MAX_BYTES) return "Güncelleme dosyası beklenenden büyük."
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                        if (length > 0) {
                            val pct = (read * 100 / length).toInt()
                            if (pct != shown) {
                                shown = pct
                                _state.value = UpdateState.Downloading(release, pct / 100f)
                            }
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hash.equals(sha, ignoreCase = true)) return "İndirilen dosya doğrulanamadı. Birkaç dakika sonra tekrar deneyin."
            if (!part.renameTo(target)) return "Güncelleme kaydedilemedi."
            null
        } catch (e: IOException) {
            "Güncelleme indirilemedi. İnternet bağlantınızı kontrol edin."
        } finally {
            part.delete()
        }
    }

    private fun installDeb(file: File): String? {
        val manual = "Terminalde kurun: sudo apt install ${file.absolutePath}"
        if (!hasCommand("pkexec")) return "Parola penceresi (pkexec) bulunamadı. $manual"
        val command = if (hasCommand("apt-get")) listOf("pkexec", "apt-get", "install", "-y", file.absolutePath) else listOf("pkexec", "dpkg", "-i", file.absolutePath)
        val (status, output) = runner.run(command, timeoutSeconds = 900)
        return when (status) {
            0 -> null
            126, 127 -> "Parola girilmedi; güncelleme yüklenmedi."
            else -> "Paket kurulamadı (${output.lines().lastOrNull { it.isNotBlank() }?.take(140) ?: "çıkış kodu $status"}). $manual"
        }
    }

    private fun installUser(file: File, release: LinuxRelease): String? {
        val dir = File(cacheDir, "unpacked")
        dir.deleteRecursively()
        dir.mkdirs()
        val (untar, untarOut) = runner.run(listOf("tar", "xzf", file.absolutePath, "-C", dir.absolutePath), timeoutSeconds = 300)
        if (untar != 0) return "Arşiv açılamadı (${untarOut.lines().firstOrNull { it.isNotBlank() }?.take(120) ?: untar})."
        val script = File(dir, "liquid-glass-launcher-${release.linuxVersion}/install.sh")
        if (!script.isFile) return "Arşivde install.sh bulunamadı."
        val (status, output) = runner.run(listOf("sh", script.absolutePath), timeoutSeconds = 300)
        dir.deleteRecursively()
        return if (status == 0) null else "Kurulum betiği başarısız oldu (${output.lines().lastOrNull { it.isNotBlank() }?.take(140) ?: status})."
    }

    companion object {
        const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(128 * 1024)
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

/** $XDG_CACHE_HOME/liquid-glass-launcher/updates. */
fun updateCacheDir(env: Map<String, String> = System.getenv(), home: String = System.getProperty("user.home")): File {
    val base = env["XDG_CACHE_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.cache"
    return File(base, "liquid-glass-launcher/updates")
}
