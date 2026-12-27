package com.liquidglass.desktop.desktop

import com.liquidglass.desktop.model.DesktopApp
import java.io.File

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

    fun launch(app: DesktopApp): Outcome {
        val attempts = buildList {
            if (scanner.executableExists("gio")) add(listOf("gio", "launch", app.filePath))
            if (scanner.executableExists("gtk-launch") && app.filePath.contains("/applications/")) {
                add(listOf("gtk-launch", app.id.removeSuffix(".desktop")))
            }
            fallbackCommand(app)?.let(::add)
        }
        if (attempts.isEmpty()) return Outcome.Failed("Komut çözümlenemedi: ${app.exec}")
        var lastError = "bilinmeyen hata"
        for (command in attempts) {
            val result = start(command, app.workingDirectory)
            if (result == null) return Outcome.Started
            lastError = result
        }
        return Outcome.Failed(lastError)
    }

    /** A second window of [app]: its "new window" action, or simply starting it again. */
    fun launchNewWindow(app: DesktopApp): Outcome {
        val exec = try {
            NewWindow.exec(File(app.filePath).readText())
        } catch (e: java.io.IOException) {
            null
        }
        val command = exec?.let { fallbackCommand(app.copy(exec = it)) } ?: return launch(app)
        return start(command, app.workingDirectory)?.let { Outcome.Failed(it) } ?: Outcome.Started
    }

    /** [args] inside the first terminal found, or null when there is none. */
    fun inTerminal(args: List<String>): List<String>? = terminalPrefix()?.plus(args)

    /** Our own Exec expansion, wrapped in a terminal emulator when Terminal=true. */
    fun fallbackCommand(app: DesktopApp): List<String>? {
        val args = DesktopEntryParser.execArguments(app.exec, app)
        if (args.isEmpty()) return null
        val command = if (app.terminal) terminalPrefix()?.plus(args) ?: return null else args
        return if (scanner.executableExists("setsid")) listOf("setsid", "-f") + command else command
    }

    private fun terminalPrefix(): List<String>? = TERMINALS.firstOrNull { scanner.executableExists(it.first()) }

    /** Returns null on success, or an error message. */
    private fun start(command: List<String>, workingDirectory: String?): String? = try {
        val builder = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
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
