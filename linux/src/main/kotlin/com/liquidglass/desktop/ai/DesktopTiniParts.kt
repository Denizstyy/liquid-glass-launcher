package com.liquidglass.desktop.ai

import com.liquidglass.desktop.system.AppExit
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.Reminders
import com.liquidglass.desktop.system.Shell
import com.liquidglass.tini.DeviceControls
import com.liquidglass.tini.TiniServer
import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.io.IOException

/**
 * Everything Tini needs on this computer: the model on disk, the engine shipped with the app and
 * the system's controls. [settings] is read whenever something is decided, never kept.
 */
class DesktopTiniParts(
    scope: CoroutineScope,
    private val dataDir: File,
    private val engineDir: File = engineDir(),
    val model: DesktopModelStore = DesktopModelStore(scope, File(dataDir, "models")),
) {
    /** Set by the view model that owns the settings, before anything starts. */
    @Volatile var settings: () -> LauncherSettings = { LauncherSettings() }

    private val binary = File(engineDir, "llama-server")
    private val pidFile = File(dataDir, "tini-server.pid")

    val server = TiniServer(
        libDir = engineDir,
        binary = binary,
        logFile = File(dataDir, "tini-server.log"),
        threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 8),
        keepLoaded = { settings().let { it.assistantEnabled && it.tiniKeepLoaded } },
        unsupported = "Tini'nin motoru bu kurulumda yok. Uygulamayı yeniden kurmak düzeltir.",
        onStarted = { p -> runCatching { pidFile.writeText(p.pid().toString()) } },
    )

    val controls: DeviceControls = DesktopControls({ settings() }, Reminders(Shell.System, dataDir))

    /** Loading the model at start must not push other programs out of memory. */
    fun roomToPreload(): Boolean = (model.availableMemory() ?: Long.MAX_VALUE) > PRELOAD_FREE

    /** Called now and then: gives the memory back before the computer starts to struggle. */
    fun checkMemory() {
        if (server.running && (model.availableMemory() ?: Long.MAX_VALUE) < MIN_FREE) server.onMemoryShort()
    }

    /** An engine left behind by a launcher that was killed still holds the model in memory. */
    fun stopLeftover() {
        val pid = try {
            pidFile.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull()
        } catch (e: IOException) {
            null
        } ?: return
        pidFile.delete()
        val exe = try {
            java.nio.file.Files.readSymbolicLink(java.nio.file.Path.of("/proc/$pid/exe")).toString()
        } catch (e: IOException) {
            return
        }
        // Process ids are reused: only our own engine is stopped. An update leaves " (deleted)".
        if (exe.removeSuffix(" (deleted)") == binary.canonicalPath) ProcessHandle.of(pid).ifPresent { it.destroy() }
    }

    fun start() {
        // Also when the session ends or the launcher crashes on the way out.
        AppExit.onExit { server.kill(); pidFile.delete() }
        model.start()
    }

    companion object {
        private const val PRELOAD_FREE = 2_500L * 1024 * 1024
        private const val MIN_FREE = 400L * 1024 * 1024

        /** Shipped in the app's resources; LIQUID_GLASS_TINI_DIR points a development run at a build. */
        fun engineDir(env: Map<String, String> = System.getenv()): File =
            File(env["LIQUID_GLASS_TINI_DIR"] ?: (System.getProperty("compose.application.resources.dir").orEmpty() + "/tini"))

        /** $XDG_DATA_HOME/liquid-glass-launcher. */
        fun dataDir(env: Map<String, String> = System.getenv(), home: String = System.getProperty("user.home")): File =
            File(env["XDG_DATA_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.local/share", "liquid-glass-launcher")
    }
}
