package com.liquidglass.desktop.x11

import com.liquidglass.desktop.model.DockPosition
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.platform.unix.X11
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import java.awt.image.BufferedImage
import java.io.Closeable

/** One top-level client window as the window manager reports it (EWMH). */
data class ClientWindow(
    val id: Long,
    val title: String,
    /** WM_CLASS instance and class names, lowercased; empty when unset. */
    val wmInstance: String,
    val wmClass: String,
    /** Virtual desktop, or -1 when the window is on all desktops. */
    val desktop: Int,
    val minimized: Boolean,
    val skipTaskbar: Boolean,
    val pid: Int,
    val maximized: Boolean = false,
    val fullscreen: Boolean = false,
)

/**
 * Thin, serialised wrapper over Xlib for the shell: reads the EWMH window list and sends the
 * requests a taskbar needs. Every call goes through one private Display connection; methods are
 * synchronized so callers on any thread are safe. X errors on this connection (a window closed
 * between listing and reading it) are swallowed; errors on other connections go to the previous
 * handler, so AWT keeps its own behaviour.
 */
class X11Bridge private constructor(private val x: X11, private val dpy: X11.Display) : Closeable {
    private val root: X11.Window = x.XDefaultRootWindow(dpy)
    private val atoms = HashMap<String, X11.Atom>()
    private var closed = false

    val rootId: Long get() = root.toLong()

    @Synchronized
    fun atom(name: String): X11.Atom = atoms.getOrPut(name) { x.XInternAtom(dpy, name, false) }

    // ------------------------------------------------------------------ reads

    @Synchronized
    fun clientList(): List<Long> {
        val list = longs(root.toLong(), "_NET_CLIENT_LIST") ?: return emptyList()
        return list.toList()
    }

    @Synchronized
    fun activeWindow(): Long = longs(root.toLong(), "_NET_ACTIVE_WINDOW")?.firstOrNull() ?: 0L

    @Synchronized
    fun currentDesktop(): Int = longs(root.toLong(), "_NET_CURRENT_DESKTOP")?.firstOrNull()?.toInt() ?: 0

    @Synchronized
    fun desktopCount(): Int = (longs(root.toLong(), "_NET_NUMBER_OF_DESKTOPS")?.firstOrNull()?.toInt() ?: 1).coerceIn(1, 32)

    @Synchronized
    fun showingDesktop(): Boolean = (longs(root.toLong(), "_NET_SHOWING_DESKTOP")?.firstOrNull() ?: 0L) != 0L

    /** True when a compositing manager runs, so translucent (rounded) popups render correctly. */
    @Synchronized
    fun compositing(): Boolean = try {
        val owner = XSelection.INSTANCE.XGetSelectionOwner(dpy, atom("_NET_WM_CM_S0"))
        owner != null && owner.toLong() != 0L
    } catch (e: UnsatisfiedLinkError) {
        false
    }

    /** Name of the running EWMH window manager, or null when none is running. */
    @Synchronized
    fun windowManagerName(): String? {
        val check = longs(root.toLong(), "_NET_SUPPORTING_WM_CHECK")?.firstOrNull() ?: return null
        return text(check, "_NET_WM_NAME")
    }

    @Synchronized
    fun window(id: Long): ClientWindow? {
        if (id == 0L) return null
        val types = longs(id, "_NET_WM_WINDOW_TYPE")?.toList().orEmpty()
        val normalType = atom("_NET_WM_WINDOW_TYPE_NORMAL").toLong()
        val dialogType = atom("_NET_WM_WINDOW_TYPE_DIALOG").toLong()
        if (types.isNotEmpty() && types.none { it == normalType || it == dialogType }) return null
        val states = longs(id, "_NET_WM_STATE")?.toList().orEmpty()
        val wmClass = bytes(id, "WM_CLASS")?.let { String(it, Charsets.ISO_8859_1).split('\u0000') }.orEmpty()
        val title = text(id, "_NET_WM_NAME") ?: bytes(id, "WM_NAME")?.let(::decodeLegacyText) ?: ""
        return ClientWindow(
            id = id,
            title = title.trim(),
            wmInstance = wmClass.getOrNull(0).orEmpty().lowercase(),
            wmClass = wmClass.getOrNull(1).orEmpty().lowercase(),
            desktop = longs(id, "_NET_WM_DESKTOP")?.firstOrNull()?.let { if (it == 0xFFFFFFFFL) -1 else it.toInt() } ?: -1,
            minimized = atom("_NET_WM_STATE_HIDDEN").toLong() in states,
            skipTaskbar = atom("_NET_WM_STATE_SKIP_TASKBAR").toLong() in states,
            pid = longs(id, "_NET_WM_PID")?.firstOrNull()?.toInt() ?: 0,
            maximized = atom("_NET_WM_STATE_MAXIMIZED_VERT").toLong() in states && atom("_NET_WM_STATE_MAXIMIZED_HORZ").toLong() in states,
            fullscreen = atom("_NET_WM_STATE_FULLSCREEN").toLong() in states,
        )
    }

    /** The window's own icon (_NET_WM_ICON), choosing the size closest to [target] pixels. */
    @Synchronized
    fun icon(id: Long, target: Int): BufferedImage? {
        val data = longs(id, "_NET_WM_ICON", maxItems = 1_048_576) ?: return null
        var bestOffset = -1
        var bestW = 0
        var bestH = 0
        var i = 0
        while (i + 2 <= data.size) {
            val w = data[i].toInt()
            val h = data[i + 1].toInt()
            if (w <= 0 || h <= 0 || w > 1024 || h > 1024 || i + 2 + w.toLong() * h > data.size) break
            val better = bestOffset < 0 || score(w, target) < score(bestW, target)
            if (better) {
                bestOffset = i + 2
                bestW = w
                bestH = h
            }
            i += 2 + w * h
        }
        if (bestOffset < 0) return null
        val image = BufferedImage(bestW, bestH, BufferedImage.TYPE_INT_ARGB)
        for (p in 0 until bestW * bestH) image.setRGB(p % bestW, p / bestW, data[bestOffset + p].toInt())
        return image
    }

    /** Smaller icons scaled up look worse than larger ones scaled down. */
    private fun score(size: Int, target: Int): Int = if (size >= target) size - target else (target - size) * 3

    // ---------------------------------------------------------------- actions

    @Synchronized
    fun activate(id: Long) {
        clientMessage(id, "_NET_ACTIVE_WINDOW", 2, 0, 0)
    }

    @Synchronized
    fun minimize(id: Long) {
        // ICCCM WM_CHANGE_STATE with IconicState (3).
        clientMessage(id, "WM_CHANGE_STATE", 3)
    }

    @Synchronized
    fun close(id: Long) {
        clientMessage(id, "_NET_CLOSE_WINDOW", 0, 2)
    }

    @Synchronized
    fun switchDesktop(index: Int) {
        clientMessage(root.toLong(), "_NET_CURRENT_DESKTOP", index.toLong(), 0)
    }

    @Synchronized
    fun setShowingDesktop(show: Boolean) {
        clientMessage(root.toLong(), "_NET_SHOWING_DESKTOP", if (show) 1 else 0)
    }

    /** Puts our own [id] over its siblings without giving it focus. */
    @Synchronized
    fun raise(id: Long) {
        x.XRaiseWindow(dpy, X11.Window(id))
        x.XFlush(dpy)
    }

    /**
     * Marks our own [id] as a dock that reserves the part of [area] nearest to the [edge] of
     * [screen] (physical pixels), on every desktop, above other windows and out of the taskbar.
     * Without [area] it reserves nothing.
     * Call before the window is mapped; window managers read the type at map time.
     */
    @Synchronized
    fun makeDock(id: Long, edge: DockPosition, area: java.awt.Rectangle?, screen: java.awt.Rectangle) {
        setAtoms(id, "_NET_WM_WINDOW_TYPE", "_NET_WM_WINDOW_TYPE_DOCK")
        setAtoms(id, "_NET_WM_STATE", "_NET_WM_STATE_STICKY", "_NET_WM_STATE_ABOVE", "_NET_WM_STATE_SKIP_TASKBAR", "_NET_WM_STATE_SKIP_PAGER")
        setCardinals(id, "_NET_WM_DESKTOP", 0xFFFFFFFFL)
        // left, right, top, bottom, then where along the edge each one starts and ends.
        val strut = LongArray(12)
        if (area != null) {
            val side = when (edge) {
                DockPosition.LEFT -> 0
                DockPosition.RIGHT -> 1
                DockPosition.BOTTOM -> 3
            }
            strut[side] = (if (edge.vertical) area.width else area.height).toLong()
            strut[4 + 2 * side] = (if (edge.vertical) screen.y else screen.x).toLong()
            strut[5 + 2 * side] = (if (edge.vertical) screen.y + screen.height - 1 else screen.x + screen.width - 1).toLong()
        }
        setCardinals(id, "_NET_WM_STRUT", *strut.copyOf(4))
        setCardinals(id, "_NET_WM_STRUT_PARTIAL", *strut)
        x.XFlush(dpy)
    }

    /** Marks our own [id] as the desktop background window. */
    @Synchronized
    fun makeDesktop(id: Long) {
        setAtoms(id, "_NET_WM_WINDOW_TYPE", "_NET_WM_WINDOW_TYPE_DESKTOP")
        setAtoms(id, "_NET_WM_STATE", "_NET_WM_STATE_STICKY", "_NET_WM_STATE_BELOW", "_NET_WM_STATE_SKIP_TASKBAR", "_NET_WM_STATE_SKIP_PAGER")
        setCardinals(id, "_NET_WM_DESKTOP", 0xFFFFFFFFL)
        x.XFlush(dpy)
    }

    /** Re-reads [property] of [id] as atom names; used to verify a hint took effect. */
    @Synchronized
    fun atomNames(id: Long, property: String): List<Long> = longs(id, property)?.toList().orEmpty()

    /** Unmaps and maps [id] again, so a window manager re-reads hints set after the first map. */
    @Synchronized
    fun remap(id: Long) {
        val w = X11.Window(id)
        x.XUnmapWindow(dpy, w)
        x.XSync(dpy, false)
        x.XMapWindow(dpy, w)
        x.XFlush(dpy)
    }

    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            OWN_DISPLAYS.remove(Pointer.nativeValue(dpy.pointer))
            x.XCloseDisplay(dpy)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun clientMessage(window: Long, type: String, vararg data: Long) {
        val event = X11.XEvent()
        val cm = X11.XClientMessageEvent()
        cm.type = X11.ClientMessage
        cm.send_event = 1
        cm.display = dpy
        cm.window = X11.Window(window)
        cm.message_type = atom(type)
        cm.format = 32
        cm.data.setType(Array<NativeLong>::class.java)
        for (i in 0 until 5) cm.data.l[i] = NativeLong(data.getOrElse(i) { 0L })
        event.setTypedValue(cm)
        val mask = X11.SubstructureRedirectMask or X11.SubstructureNotifyMask
        x.XSendEvent(dpy, root, 0, NativeLong(mask.toLong()), event)
        x.XFlush(dpy)
    }

    private fun setAtoms(id: Long, property: String, vararg values: String) {
        val ids = values.map { atom(it).toLong() }.toLongArray()
        setLongs(id, property, X11.XA_ATOM, ids)
    }

    private fun setCardinals(id: Long, property: String, vararg values: Long) {
        setLongs(id, property, X11.XA_CARDINAL, values)
    }

    private fun setLongs(id: Long, property: String, type: X11.Atom, values: LongArray) {
        // Format-32 property data is passed as C longs.
        val mem = Memory((values.size.coerceAtLeast(1) * Native.LONG_SIZE).toLong())
        values.forEachIndexed { i, v -> mem.setNativeLong((i * Native.LONG_SIZE).toLong(), NativeLong(v)) }
        x.XChangeProperty(dpy, X11.Window(id), atom(property), type, 32, X11.PropModeReplace, mem, values.size)
    }

    private class Raw(val format: Int, val items: Int, val data: Pointer)

    private fun <T> raw(id: Long, property: String, maxItems: Long, read: (Raw) -> T): T? {
        val actualType = X11.AtomByReference()
        val format = IntByReference()
        val count = NativeLongByReference()
        val after = NativeLongByReference()
        val data = PointerByReference()
        val status = x.XGetWindowProperty(
            dpy, X11.Window(id), atom(property), NativeLong(0), NativeLong(maxItems), false,
            X11.Atom(0), actualType, format, count, after, data,
        )
        val ptr = data.value
        try {
            if (status != 0 || ptr == null || actualType.value == null || actualType.value.toLong() == 0L) return null
            val n = count.value.toLong().coerceAtMost(maxItems).toInt()
            if (n <= 0) return null
            return read(Raw(format.value, n, ptr))
        } finally {
            if (ptr != null) x.XFree(ptr)
        }
    }

    private fun longs(id: Long, property: String, maxItems: Long = 4096): LongArray? = raw(id, property, maxItems) { r ->
        if (r.format != 32) return@raw null
        LongArray(r.items) { i -> r.data.getNativeLong((i * Native.LONG_SIZE).toLong()).toLong() and 0xFFFFFFFFL }
    }

    private fun bytes(id: Long, property: String): ByteArray? = raw(id, property, 4096) { r ->
        if (r.format != 8) return@raw null
        r.data.getByteArray(0, r.items)
    }

    private fun text(id: Long, property: String): String? =
        bytes(id, property)?.let { String(it, Charsets.UTF_8).trimEnd('\u0000') }?.takeIf { it.isNotBlank() }

    /** Xlib calls that jna-platform's X11 interface does not declare. */
    private interface XSelection : com.sun.jna.Library {
        fun XGetSelectionOwner(display: X11.Display, selection: X11.Atom): NativeLong?

        companion object {
            val INSTANCE: XSelection by lazy { Native.load("X11", XSelection::class.java) }
        }
    }

    companion object {
        private val OWN_DISPLAYS = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
        private var previousHandler: X11.XErrorHandler? = null

        // Kept in a field so the native callback is never garbage collected.
        private val handler = X11.XErrorHandler { display, event ->
            val key = display?.pointer?.let(Pointer::nativeValue)
            if (key != null && key in OWN_DISPLAYS) 0 else previousHandler?.apply(display, event) ?: 0
        }

        @Volatile
        private var handlerInstalled = false

        /** Opens a connection to the X server in DISPLAY; null under pure Wayland or without libX11. */
        fun open(): X11Bridge? = openRaw()?.let { (x, dpy) -> X11Bridge(x, dpy) }

        internal fun openRaw(): Pair<X11, X11.Display>? {
            if (System.getenv("DISPLAY").isNullOrBlank()) return null
            val x = try {
                X11.INSTANCE
            } catch (e: UnsatisfiedLinkError) {
                return null
            } catch (e: NoClassDefFoundError) {
                return null
            }
            val dpy = x.XOpenDisplay(null) ?: return null
            OWN_DISPLAYS.add(Pointer.nativeValue(dpy.pointer))
            installHandler(x)
            return x to dpy
        }

        @Synchronized
        private fun installHandler(x: X11) {
            if (handlerInstalled) return
            handlerInstalled = true
            previousHandler = x.XSetErrorHandler(handler)
        }

        internal fun forget(dpy: X11.Display) {
            OWN_DISPLAYS.remove(Pointer.nativeValue(dpy.pointer))
        }
    }
}

/**
 * Decodes a legacy WM_NAME. It should be Latin-1, but many clients running in a non-UTF-8
 * locale (xterm under LANG=C, old toolkits) store UTF-8 bytes there anyway; valid UTF-8 wins.
 */
internal fun decodeLegacyText(bytes: ByteArray): String {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
    val text = try {
        decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } catch (e: java.nio.charset.CharacterCodingException) {
        String(bytes, Charsets.ISO_8859_1)
    }
    return text.trimEnd('\u0000')
}
