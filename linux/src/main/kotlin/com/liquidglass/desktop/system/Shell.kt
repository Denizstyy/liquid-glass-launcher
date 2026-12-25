package com.liquidglass.desktop.system

import com.liquidglass.desktop.desktop.runCommand
import java.io.File
import java.io.IOException

/** The system's command line tools; tests use their own. */
interface Shell {
    fun has(tool: String): Boolean

    /** Output of [command], or null when it could not run, failed or took longer than [timeoutMs]. */
    fun run(command: List<String>, timeoutMs: Long = 2_000): String?

    /** Starts [command] and does not wait for it; null when it could not start. */
    fun start(command: List<String>): Process?

    fun detach(command: List<String>): Boolean = start(command) != null

    object System : Shell {
        override fun has(tool: String): Boolean =
            java.lang.System.getenv("PATH").orEmpty().split(':').any { it.isNotEmpty() && File(it, tool).canExecute() }

        override fun run(command: List<String>, timeoutMs: Long): String? = runCommand(command, timeoutMs)

        override fun start(command: List<String>): Process? = try {
            ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (e: IOException) {
            null
        }
    }
}
