package com.liquidglass.desktop.dock

import com.liquidglass.desktop.model.DockHide
import com.liquidglass.desktop.model.DockPosition
import com.liquidglass.desktop.x11.ClientWindow
import java.awt.Rectangle

/** Where the dock's window is, in the same units as [screen]. */
data class DockGeometry(val screen: Rectangle, val position: DockPosition, val thickness: Int) {
    val shown: Rectangle
        get() = when (position) {
            DockPosition.BOTTOM -> Rectangle(screen.x, screen.y + screen.height - thickness, screen.width, thickness)
            DockPosition.LEFT -> Rectangle(screen.x, screen.y, thickness, screen.height)
            DockPosition.RIGHT -> Rectangle(screen.x + screen.width - thickness, screen.y, thickness, screen.height)
        }

    /** The dock [visible] deep on screen; the rest is past the edge. */
    fun slid(visible: Int): Rectangle = shown.apply {
        val gone = thickness - visible.coerceIn(0, thickness)
        when (position) {
            DockPosition.BOTTOM -> y += gone
            DockPosition.LEFT -> x -= gone
            DockPosition.RIGHT -> x += gone
        }
    }

    /** The screen without a strip of [depth] at the dock's edge. */
    fun rest(depth: Int): Rectangle = when (position) {
        DockPosition.BOTTOM -> Rectangle(screen.x, screen.y, screen.width, screen.height - depth)
        DockPosition.LEFT -> Rectangle(screen.x + depth, screen.y, screen.width - depth, screen.height)
        DockPosition.RIGHT -> Rectangle(screen.x, screen.y, screen.width - depth, screen.height)
    }

    /**
     * Another monitor starts where the dock would slide out: it would show up there, and the
     * pointer would not stop at the edge to call it back.
     */
    fun edgeShared(screens: List<Rectangle>): Boolean {
        val s = shown
        val beyond = when (position) {
            DockPosition.BOTTOM -> Rectangle(s.x, s.y + s.height, s.width, 1)
            DockPosition.LEFT -> Rectangle(s.x - 1, s.y, 1, s.height)
            DockPosition.RIGHT -> Rectangle(s.x + s.width, s.y, 1, s.height)
        }
        return screens.any { it.intersects(beyond) }
    }

    /** A popup of [width] x [height] beside the dock, centred on or ending at [anchor] along it. */
    fun popup(anchor: Int, width: Int, height: Int, centred: Boolean, margin: Int = 8): Rectangle {
        val h = height.coerceAtMost(screen.height - 2 * margin)
        fun along(size: Int, start: Int, length: Int): Int =
            (start + anchor - if (centred) size / 2 else size).coerceIn(start + margin, (start + length - size - margin).coerceAtLeast(start + margin))
        return when (position) {
            DockPosition.BOTTOM -> Rectangle(along(width, screen.x, screen.width), shown.y - margin - h, width, h)
            DockPosition.LEFT -> Rectangle(screen.x + thickness + margin, along(h, screen.y, screen.height), width, h)
            DockPosition.RIGHT -> Rectangle(shown.x - margin - width, along(h, screen.y, screen.height), width, h)
        }
    }
}

/** What becomes of a dock icon that is being dragged. */
data class DockDrop(val key: String, /** Place among the pinned apps; null when it does not move. */ val index: Int?, val unpin: Boolean)

object DockRules {

    /** True when open windows want the dock out of the way. [windows] are those of the current desktop. */
    fun covered(mode: DockHide, windows: List<ClientWindow>): Boolean {
        val open = windows.filter { !it.minimized }
        return when (mode) {
            DockHide.NEVER -> false
            DockHide.ALWAYS -> true
            DockHide.MAXIMIZED -> open.any { it.maximized || it.fullscreen }
        }
    }

    /** The largest icon up to [wanted] with which [count] buttons fit into [room]. */
    fun fitIcon(wanted: Int, count: Int, room: Int, smallest: Int): Int =
        if (count == 0) wanted else (room / count - BUTTON_EXTRA - SPACING).coerceAtMost(wanted).coerceAtLeast(minOf(smallest, wanted))

    /** Width left for each window title, or 0 when titles would push icons out. */
    fun titleWidth(icon: Int, count: Int, titled: Int, room: Int): Int {
        if (titled == 0) return 0
        val each = (room - count * (icon + BUTTON_EXTRA + SPACING)) / titled - TITLE_GAP
        return if (each < SHORTEST_TITLE) 0 else each.coerceAtMost(LONGEST_TITLE)
    }

    /**
     * [favorites] with [id] put before the pinned app that is at [index] in [shown], the pinned
     * apps the dock displays. Pinned apps that are not installed keep their place.
     */
    fun place(favorites: List<String>, shown: List<String>, id: String, index: Int): List<String> {
        val rest = favorites - id
        val visible = shown - id
        val before = visible.getOrNull(index)
        val at = if (before != null) rest.indexOf(before) else visible.lastOrNull()?.let { rest.indexOf(it) + 1 } ?: rest.size
        return rest.toMutableList().apply { add(at.coerceIn(0, rest.size), id) }
    }

    /** The next window of [ordered] in [direction], starting from the active one. */
    fun <T> next(ordered: List<T>, active: Int, direction: Int): T? = when {
        ordered.isEmpty() -> null
        active < 0 -> ordered.first()
        else -> ordered[Math.floorMod(active + direction, ordered.size)]
    }

    /** An address or a path that a dropped text stands for. */
    fun link(text: String): String? = text.trim().takeIf { LINK.matches(it) }

    private val LINK = Regex("(https?|ftp|file|mailto):\\S+", RegexOption.IGNORE_CASE)

    /** Padding around an icon along the dock. */
    const val BUTTON_EXTRA = 18
    const val SPACING = 3
    const val TITLE_GAP = 8
    private const val SHORTEST_TITLE = 50
    private const val LONGEST_TITLE = 158
}
