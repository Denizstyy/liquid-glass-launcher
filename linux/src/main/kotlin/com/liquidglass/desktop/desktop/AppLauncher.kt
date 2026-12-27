package com.liquidglass.desktop.desktop

import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.DesktopAction
import java.io.File

/** How to start an application, when not simply. */
data class LaunchRequest(
    val action: DesktopAction? = null,
    /** Paths or addresses to open with it. */
    val files: List<String> = emptyList(),
    /** On the second graphics card. */
    val discreteGpu: Boolean = false,
)

/**
 * Starts applications detached from the launcher. Prefers `gio launch` (handles D-Bus
 * activation, Terminal=true and startup notification like the desktop does), then
 * `gtk-launch`, then a spec-compliant Exec expansion of our own.
 */
class AppLauncher(private val scanner: AppScanner) {

    sealed interface Outcome {
        data object Started : Outcome
        data class Failed(val reason: String) : Outcome
    }

    fun launch(app: DesktopApp, request: LaunchRequest = LaunchRequest()): Outcome {
        val gpu = if (request.discreteGpu || app.prefersDiscreteGpu) DiscreteGpu.environment() else null
        // gio can neither run an action nor pass an environment to what it starts over D-Bus.
        val direct = request.action != null || gpu != null
        val attempts = buildList {
            if (!direct && scanner.executableExists("gio")) add(listOf("gio", "launch", app.filePath) + request.files)
            if (!direct && request.files.isEmpty() && scanner.executableExists("gtk-launch") && app.filePath.contains("/applications/")) {
                add(listOf("gtk-launch", app.id.removeSuffix(".desktop")))
            }
            fallbackCommand(app, request)?.let(::add)
        }
        if (attempts.isEmpty()) return Outcome.Failed("Komut çözümlenemedi: ${app.exec}")
        var lastError = "bilinmeyen hata"
        for (command in attempts) {
            val result = start(command, app.workingDirectory, gpu.orEmpty())
            if (result == null) return Outcome.Started
            lastError = result
        }
        return Outcome.Failed(lastError)
    }

    /** Our own Exec expansion, wrapped in a terminal emulator when Terminal=true. */
    fun fallbackCommand(app: DesktopApp, request: LaunchRequest = LaunchRequest()): List<String>? {
        val args = DesktopEntryParser.execArguments(request.action?.exec ?: app.exec, app, request.files)
        if (args.isEmpty()) return null
        val command = if (app.terminal) terminalPrefix()?.plus(args) ?: return null else args
        return if (scanner.executableExists("setsid")) listOf("setsid", "-f") + command else command
    }

    private fun terminalPrefix(): List<String>? = TERMINALS.firstOrNull { scanner.executableExists(it.first()) }

    /** Returns null on success, or an error message. */
    private fun start(command: List<String>, workingDirectory: String?, environment: Map<String, String>): String? = try {
        val builder = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
        builder.environment().putAll(environment)
        workingDirectory?.let(::File)?.takeIf { it.isDirectory }?.let(builder::directory)
        val process = builder.start()
        // gio / gtk-launch return quickly; a non-zero exit means "try the next way".
        if (command.first() == "gio" || command.first() == "gtk-launch") {
            val done = process.waitFor(4, java.util.concurrent.TimeUnit.SECONDS)
            if (done && process.exitValue() != 0) "${command.first()} çıkış kodu ${process.exitValue()}" else null
        } else {
            null
        }
    } catch (e: java.io.IOException) {
        e.message ?: "başlatılamadı"
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        "kesildi"
    }

    companion object {
        private val TERMINALS = listOf(
            listOf("x-terminal-emulator", "-e"),
            listOf("gnome-terminal", "--"),
            listOf("kgx", "--"),
            listOf("konsole", "-e"),
            listOf("xfce4-terminal", "-x"),
            listOf("kitty"),
            listOf("alacritty", "-e"),
            listOf("foot"),
            listOf("xterm", "-e"),
        )
    }
}
