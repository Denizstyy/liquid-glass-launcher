package com.liquidglass.desktop.x11

import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11
import java.io.Closeable

/**
 * Background listener on its own X connection:
 * - a tap of the Super (Windows) key, or Alt+F1, calls [onLauncherKey];
 * - property changes on the root window and on client windows (window list, active window,
 *   titles, states, desktops) call [onWindowsChanged].
 * Grabs that another client already holds fail quietly; the rest keep working.
 */
class X11Events(
    private val onLauncherKey: () -> Unit,
    private val onWindowsChanged: () -> Unit,
) : Closeable {
    @Volatile
    private var running = true
    private var thread: Thread? = null

    fun start(): Boolean {
        val (x, dpy) = X11Bridge.openRaw() ?: return false
        val t = Thread({ loop(x, dpy) }, "liquid-glass-x11-events")
        t.isDaemon = true
        thread = t
        t.start()
        return true
    }

    private fun loop(x: X11, dpy: X11.Display) {
        val root = x.XDefaultRootWindow(dpy)
        val propertyMask = NativeLong(X11.PropertyChangeMask.toLong())
        x.XSelectInput(dpy, root, propertyMask)

        val superKeys = listOf("Super_L", "Super_R").mapNotNull { name ->
            val sym = x.XStringToKeysym(name)
            val code = x.XKeysymToKeycode(dpy, sym).toInt() and 0xFF
            code.takeIf { it != 0 }
        }.toSet()
        val f1 = x.XKeysymToKeycode(dpy, x.XStringToKeysym("F1")).toInt() and 0xFF
        // Lock keys (Caps, Num) change the modifier mask; grab every combination of them.
        val lockMasks = listOf(0, X11.LockMask, X11.Mod2Mask, X11.LockMask or X11.Mod2Mask)
        for (code in superKeys) for (lock in lockMasks) x.XGrabKey(dpy, code, lock, root, 1, X11.GrabModeAsync, X11.GrabModeAsync)
        if (f1 != 0) for (lock in lockMasks) x.XGrabKey(dpy, f1, X11.Mod1Mask or lock, root, 1, X11.GrabModeAsync, X11.GrabModeAsync)
        x.XSync(dpy, false)

        val watched = HashSet<Long>()
        val clientList = x.XInternAtom(dpy, "_NET_CLIENT_LIST", false).toLong()
        val bridgeForList = X11Bridge.open()
        fun watchClients() {
            val ids = bridgeForList?.clientList().orEmpty()
            for (id in ids) if (watched.add(id)) x.XSelectInput(dpy, X11.Window(id), propertyMask)
            watched.retainAll(ids.toSet())
        }
        watchClients()

        var superDown = false
        var comboUsed = false
        val event = X11.XEvent()
        try {
            while (running) {
                x.XNextEvent(dpy, event)
                when (event.type) {
                    X11.KeyPress -> {
                        val key = event.readField("xkey") as X11.XKeyEvent
                        if (key.keycode in superKeys) {
                            if (!superDown) comboUsed = false
                            superDown = true
                        } else if (key.keycode == f1 && key.state and X11.Mod1Mask != 0) {
                            onLauncherKey()
                        } else if (superDown) {
                            comboUsed = true
                        }
                    }
                    X11.KeyRelease -> {
                        val key = event.readField("xkey") as X11.XKeyEvent
                        if (key.keycode in superKeys && superDown) {
                            superDown = false
                            if (!comboUsed) onLauncherKey()
                        }
                    }
                    X11.PropertyNotify -> {
                        val prop = event.readField("xproperty") as X11.XPropertyEvent
                        if (prop.window.toLong() == root.toLong() && prop.atom.toLong() == clientList) watchClients()
                        onWindowsChanged()
                    }
                }
            }
        } finally {
            bridgeForList?.close()
            X11Bridge.forget(dpy)
            x.XCloseDisplay(dpy)
        }
    }

    override fun close() {
        running = false
        thread?.interrupt()
    }
}
