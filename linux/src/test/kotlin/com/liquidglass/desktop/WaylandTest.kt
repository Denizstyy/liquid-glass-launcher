package com.liquidglass.desktop

import com.liquidglass.desktop.wayland.ForeignToplevels
import com.liquidglass.desktop.wayland.Toplevel
import com.liquidglass.desktop.wm.WaylandWindowSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WaylandTest {

    @Test fun stateArray() {
        val buf = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putInt(1).putInt(2)
        assertEquals(setOf(1, 2), ForeignToplevels.parseStates(buf.array()))
        assertEquals(emptySet<Int>(), ForeignToplevels.parseStates(ByteArray(0)))
    }

    @Test fun ownWindowsAreHidden() {
        val own = Toplevel(1, "Liquid Glass Panel", "com-liquidglass-desktop-MainKt", false, false, false, false)
        val foot = Toplevel(2, "Terminal", "foot", false, false, true, false)
        assertTrue(WaylandWindowSource.isOwnWindow(own))
        assertFalse(WaylandWindowSource.isOwnWindow(foot))
    }

    private fun waitFor(condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(30)
        }
        return false
    }

    /** Runs only inside a wlroots compositor with at least two other windows open. */
    @Test fun liveActivateMinimize() {
        val tracker = ForeignToplevels.connect({})
        assumeTrue("no wlroots compositor", tracker != null)
        tracker!!
        val others = tracker.toplevels().filterNot { WaylandWindowSource.isOwnWindow(it) }
        assumeTrue("needs two windows", others.size >= 2)
        val target = others.first { !it.activated }
        tracker.activate(target.id)
        assertTrue("activate", waitFor { tracker.toplevels().first { it.id == target.id }.activated })
        tracker.minimize(target.id)
        assertTrue("minimize", waitFor { tracker.toplevels().first { it.id == target.id }.minimized })
        tracker.unminimize(target.id)
        assertTrue("unminimize", waitFor { !tracker.toplevels().first { it.id == target.id }.minimized })
        assertNotNull(tracker.toplevels().firstOrNull { it.id == target.id })
        tracker.close()
    }
}
