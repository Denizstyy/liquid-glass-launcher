package com.liquidglass.desktop.system

import java.io.File
import java.io.IOException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService
import java.util.concurrent.TimeUnit

/**
 * Runs a long-lived monitor command (`pactl subscribe`, `nmcli monitor`) and reports each line it
 * prints. Polling is then only a slow safety net instead of starting a process every few seconds.
 */
class LineWatcher(private val command: List<String>) : AutoCloseable {
    @Volatile private var process: Process? = null
    @Volatile private var closed = false

    /** True while the command is running and reporting. */
    val isAlive: Boolean get() = process?.isAlive == true

    /** Starts the command on a daemon thread; false when it cannot run (tool missing, no server). */
    fun start(onLine: (String) -> Unit): Boolean {
        if (closed) return false
        val p = try {
            ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (e: IOException) {
            return false
        }
        process = p
        Thread({
            try {
                p.inputStream.bufferedReader().useLines { lines -> lines.forEach { if (!closed) onLine(it) } }
            } catch (e: IOException) {
                // The command ended or was closed; callers fall back to polling.
            }
        }, "watch-${command.first()}").apply { isDaemon = true }.start()
        // A command that fails at once (no sound server, NetworkManager not running) is not a watcher.
        return try {
            !p.waitFor(300, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            p.isAlive
        }
    }

    override fun close() {
        closed = true
        process?.destroy()
        AppExit.forget(stopProcess)
    }

    private val stopProcess: () -> Unit = { process?.destroy() }

    init {
        // Do not leave monitors running after the launcher exits.
        AppExit.onExit(stopProcess)
    }
}

/**
 * Watches directories (not recursively) with the kernel's file notifications and reports that
 * something changed. Directories that do not exist yet are skipped; polling covers them.
 */
class DirWatcher(private val dirs: List<File>) : AutoCloseable {
    @Volatile private var service: WatchService? = null

    val isAlive: Boolean get() = service != null

    /** Registers the existing directories; false when none could be watched. */
    fun start(onChange: () -> Unit): Boolean {
        val ws = try {
            FileSystems.getDefault().newWatchService()
        } catch (e: IOException) {
            return false
        } catch (e: UnsupportedOperationException) {
            return false
        }
        var registered = 0
        for (dir in dirs.distinct()) {
            if (!dir.isDirectory) continue
            try {
                dir.toPath().register(
                    ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_DELETE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                )
                registered++
            } catch (e: IOException) {
                // Unreadable or too many watches (inotify limit): polling still covers it.
            } catch (e: SecurityException) {
                // Same as above.
            }
        }
        if (registered == 0) {
            ws.close()
            return false
        }
        service = ws
        Thread({
            try {
                while (true) {
                    val key = ws.take()
                    key.pollEvents()
                    key.reset()
                    onChange()
                }
            } catch (e: ClosedWatchServiceException) {
                // Closed.
            } catch (e: InterruptedException) {
                // Stopped.
            }
        }, "watch-dirs").apply { isDaemon = true }.start()
        return true
    }

    override fun close() {
        service?.close()
        service = null
    }
}
