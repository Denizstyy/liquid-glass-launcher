package com.liquidglass.desktop.system

import com.sun.jna.Library
import com.sun.jna.Native
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.system.exitProcess

/**
 * Ends the process without running the C libraries' own exit code. That code can wait forever:
 * libGLX wants Xlib's lock while a window thread the JVM has already frozen still holds it, and a
 * launcher that never ends keeps its memory. So everything of ours is tidied up here, for a normal
 * exit as well as for SIGTERM at the end of a session, and then the process just stops.
 */
object AppExit {
    private interface LibC : Library {
        fun _exit(status: Int)
    }

    private val cleanups = CopyOnWriteArrayList<() -> Unit>()
    @Volatile private var status = TERMINATED
    @Volatile private var libc: LibC? = null
    private var installed = false

    /** [cleanup] runs once when the process ends; keep it short. Later ones run first. */
    fun onExit(cleanup: () -> Unit) {
        cleanups.add(0, cleanup)
        install()
    }

    fun forget(cleanup: () -> Unit) {
        cleanups.remove(cleanup)
    }

    /** From now on the process ends directly; for the app itself, not for tests sharing a JVM. */
    fun endDirectly() {
        // Loaded now: a library cannot be unpacked safely once the JVM is shutting down.
        libc = try {
            Native.load("c", LibC::class.java)
        } catch (e: LinkageError) {
            null
        }
        install()
    }

    /** Ends at once, also while Tini is writing; closing the windows first would wait for the answer. */
    fun exit(code: Int): Nothing {
        status = code
        exitProcess(code)
    }

    @Synchronized
    private fun install() {
        if (installed) return
        installed = true
        Runtime.getRuntime().addShutdownHook(
            Thread({
                for (cleanup in cleanups) runCatching(cleanup)
                libc?.let {
                    // The other hooks (AWT's among them) run beside this one and are quick.
                    Thread.sleep(OTHERS_MS)
                    it._exit(status)
                }
            }, "lgl-exit"),
        )
    }

    /** What a shell reports for a process ended by SIGTERM. */
    private const val TERMINATED = 143
    private const val OTHERS_MS = 150L
}
