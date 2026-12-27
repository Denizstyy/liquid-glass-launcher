package com.liquidglass.desktop.wm

import com.liquidglass.desktop.wayland.ExtWorkspaces
import com.liquidglass.desktop.wayland.ForeignToplevels
import com.liquidglass.desktop.wayland.Toplevel
import com.liquidglass.desktop.x11.ClientWindow
import com.liquidglass.desktop.x11.X11Bridge
import java.awt.image.BufferedImage

/** What the task bar needs to know about the open windows at one moment. */
data class WindowSnapshot(
    val windows: List<ClientWindow>,
    val active: Long,
    val currentDesktop: Int,
    val desktopCount: Int,
    val showingDesktop: Boolean,
)

/** Where the task bar gets windows from and sends window actions to. */
interface WindowSource {
    /** Name of the window manager or compositor, for diagnostics. */
    fun managerName(): String?

    /** Windows that belong on the task bar; the shell's own windows are left out. */
    fun snapshot(): WindowSnapshot

    fun icon(id: Long, size: Int): BufferedImage?
    fun activate(id: Long)
    fun minimize(id: Long)
    fun close(id: Long)
    fun switchDesktop(index: Int)
    fun setShowingDesktop(show: Boolean)

    /**
     * Asks the compositor to give keyboard focus to one of the shell's own windows. Under
     * XWayland a remapped window does not always get it by itself. False while the window is
     * not known to the compositor yet.
     */
    fun focusOwnWindow(title: String): Boolean = true
}

/** EWMH window manager on X11. */
class X11WindowSource(private val x11: X11Bridge, private val ownPid: Int = ProcessHandle.current().pid().toInt()) : WindowSource {
    override fun managerName(): String? = x11.windowManagerName()

    override fun snapshot(): WindowSnapshot {
        val windows = x11.clientList().mapNotNull { x11.window(it) }.filter { !it.skipTaskbar && it.pid != ownPid }
        return WindowSnapshot(windows, x11.activeWindow(), x11.currentDesktop(), x11.desktopCount(), x11.showingDesktop())
    }

    override fun icon(id: Long, size: Int): BufferedImage? = x11.icon(id, size)
    override fun activate(id: Long) = x11.activate(id)
    override fun minimize(id: Long) = x11.minimize(id)
    override fun close(id: Long) = x11.close(id)
    override fun switchDesktop(index: Int) = x11.switchDesktop(index)
    override fun setShowingDesktop(show: Boolean) = x11.setShowingDesktop(show)
}

/**
 * Windows of a wlroots-style Wayland compositor. Native Wayland and XWayland apps both appear,
 * identified by their app id. The protocol has no window icons, they come from the matching
 * desktop entry, and does not say which virtual desktop a window is on: the task bar lists the
 * windows of all of them. The desktops themselves come from [workspaces]; without it the pager
 * hides itself.
 */
class WaylandWindowSource(
    private val toplevels: ForeignToplevels,
    private val compositorName: String? = null,
    private val workspaces: ExtWorkspaces? = null,
) : WindowSource {
    /** Windows minimised by "show desktop", restored when it is turned off. */
    private val hiddenByShowDesktop = LinkedHashSet<Long>()
    @Volatile private var showing = false
    @Volatile private var focusAfterShowDesktop = 0L

    override fun managerName(): String? = compositorName

    override fun snapshot(): WindowSnapshot {
        val all = toplevels.toplevels().filterNot { isOwnWindow(it) }
        val windows = all.map { it.toClientWindow() }
        if (showing && all.any { !it.minimized }) {
            // A window came back (opened or raised): show-desktop is over.
            synchronized(hiddenByShowDesktop) { hiddenByShowDesktop.clear() }
            showing = false
        }
        val active = resolveActive(toplevels.toplevels(), all)
        val desktops = workspaces?.workspaces().orEmpty()
        return WindowSnapshot(
            windows,
            active,
            currentDesktop = desktops.indexOfFirst { it.active }.coerceAtLeast(0),
            desktopCount = desktops.size.coerceAtLeast(1),
            showingDesktop = showing,
        )
    }

    /** Last app window that had focus; the panel taking focus on a click does not count. */
    @Volatile private var lastActive = 0L

    private fun resolveActive(everything: List<Toplevel>, apps: List<Toplevel>): Long {
        apps.firstOrNull { it.activated && !it.minimized }?.let {
            lastActive = it.id
            return it.id
        }
        val focusedOwn = everything.firstOrNull { it.activated && isOwnWindow(it) }
        if (focusedOwn != null && focusedOwn.title in PANEL_TITLES) {
            // Clicking the panel or a popup focuses it under XWayland; keep the app as active.
            val previous = apps.firstOrNull { it.id == lastActive && !it.minimized }
            if (previous != null) return previous.id
        }
        lastActive = 0L
        return 0L
    }

    override fun icon(id: Long, size: Int): BufferedImage? = null

    override fun focusOwnWindow(title: String): Boolean {
        val own = toplevels.toplevels().firstOrNull { isOwnWindow(it) && it.title == title && !it.minimized } ?: return false
        if (com.liquidglass.desktop.DEBUG) System.err.println("focusOwnWindow '$title': id=${own.id} activated=${own.activated}")
        if (!own.activated) toplevels.activate(own.id)
        return true
    }

    override fun activate(id: Long) {
        // Activating a minimised window restores it on wlroots compositors; unminimize first
        // for compositors that do not.
        if (toplevels.toplevels().firstOrNull { it.id == id }?.minimized == true) toplevels.unminimize(id)
        toplevels.activate(id)
    }

    override fun minimize(id: Long) = toplevels.minimize(id)
    override fun close(id: Long) = toplevels.close(id)
    override fun switchDesktop(index: Int) {
        workspaces?.run { workspaces().getOrNull(index)?.let { activate(it.id) } }
    }

    override fun setShowingDesktop(show: Boolean) {
        if (show) {
            val visible = toplevels.toplevels().filter { !isOwnWindow(it) && !it.minimized }
            synchronized(hiddenByShowDesktop) {
                hiddenByShowDesktop.clear()
                visible.forEach { hiddenByShowDesktop += it.id }
            }
            focusAfterShowDesktop = lastActive
            showing = true
            visible.forEach { toplevels.minimize(it.id) }
        } else {
            val restore = synchronized(hiddenByShowDesktop) { hiddenByShowDesktop.toList().also { hiddenByShowDesktop.clear() } }
            showing = false
            restore.forEach { toplevels.unminimize(it) }
            // Give focus back to the window that had it, not whichever was restored last.
            (focusAfterShowDesktop.takeIf { it in restore } ?: restore.lastOrNull())?.let { toplevels.activate(it) }
        }
    }

    companion object {
        /** The shell's own XWayland windows carry the JVM main class as WM_CLASS. */
        private const val OWN_APP_ID_PREFIX = "com-liquidglass-desktop"

        /** Titles of the panel and its popups (see ShellApp). */
        private val PANEL_TITLES = setOf("Liquid Glass Panel", "Liquid Glass")

        fun isOwnWindow(t: Toplevel): Boolean = t.appId.lowercase().startsWith(OWN_APP_ID_PREFIX)

        fun Toplevel.toClientWindow(): ClientWindow {
            val app = appId.lowercase()
            return ClientWindow(
                id = id,
                title = title,
                wmInstance = app,
                wmClass = app,
                desktop = -1,
                minimized = minimized,
                skipTaskbar = false,
                pid = 0,
            )
        }
    }
}
