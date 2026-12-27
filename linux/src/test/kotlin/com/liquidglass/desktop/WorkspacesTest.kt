package com.liquidglass.desktop

import com.liquidglass.desktop.FakeCompositor.Companion.HIDDEN
import com.liquidglass.desktop.FakeCompositor.Companion.TOPLEVELS
import com.liquidglass.desktop.FakeCompositor.Companion.WORKSPACES
import com.liquidglass.desktop.FakeCompositor.Desktop
import com.liquidglass.desktop.wayland.ExtWorkspaces
import com.liquidglass.desktop.wayland.ForeignToplevels
import com.liquidglass.desktop.wm.WaylandWindowSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** The desktop switcher under Wayland, over a real socket (see [FakeCompositor]). */
class WorkspacesTest {
    private val open = ArrayList<AutoCloseable>()
    private val changes = AtomicInteger()

    @After fun closeAll() = open.asReversed().forEach { it.close() }

    private fun compositor(vararg desktops: Desktop, globals: List<String> = listOf(TOPLEVELS, WORKSPACES)) =
        FakeCompositor(globals, desktops.toList()).also { open += it }

    private fun workspaces(c: FakeCompositor) = ExtWorkspaces.connect({ changes.incrementAndGet() }, c.env)?.also { open += it }

    private fun source(c: FakeCompositor): WaylandWindowSource {
        val toplevels = ForeignToplevels.connect({}, c.env)!!.also { open += it }
        return WaylandWindowSource(toplevels, "test", workspaces(c))
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 3_000
        while (!condition()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
    }

    private fun WaylandWindowSource.desktops() = snapshot().let { it.currentDesktop to it.desktopCount }

    @Test fun listsDesktopsAndMarksTheActiveOne() {
        val c = compositor(Desktop("1"), Desktop("2", state = 1), Desktop("3"))
        assertEquals(1 to 3, source(c).desktops())
    }

    @Test fun clickSwitchesTheDesktop() {
        val c = compositor(Desktop("1", state = 1), Desktop("2"), Desktop("3"))
        val source = source(c)
        source.switchDesktop(2)
        waitFor("switched") { source.desktops() == 2 to 3 }
        assertEquals(listOf("activate 3", "commit"), c.requests)
    }

    @Test fun switchToMissingDesktopIsIgnored() {
        val c = compositor(Desktop("1", state = 1), Desktop("2"))
        val source = source(c)
        source.switchDesktop(7)
        source.switchDesktop(-1)
        source.switchDesktop(1)
        waitFor("switched") { source.desktops() == 1 to 2 }
        assertEquals(listOf("activate 2", "commit"), c.requests)
    }

    @Test fun followsASwitchMadeInTheCompositor() {
        val c = compositor(Desktop("1", state = 1), Desktop("2"))
        val source = source(c)
        val before = changes.get()
        c.setActive("2")
        waitFor("switched") { source.desktops() == 1 to 2 }
        waitFor("panel told") { changes.get() > before }
    }

    @Test fun halfAnUpdateIsNotShown() {
        val c = compositor(Desktop("1"), Desktop("2", state = 1))
        val ws = workspaces(c)!!
        c.startSwitch()
        Thread.sleep(150)
        assertEquals("2", ws.workspaces().single { it.active }.name)
        c.setActive("1")
        waitFor("switched") { ws.workspaces().singleOrNull { it.active }?.name == "1" }
    }

    @Test fun desktopsComeAndGo() {
        val c = compositor(Desktop("1"), Desktop("2", state = 1))
        val source = source(c)
        c.add(Desktop("3"))
        waitFor("added") { source.desktops() == 1 to 3 }
        c.remove("1")
        waitFor("removed") { source.desktops() == 0 to 2 }
        waitFor("handle freed") { "destroy 1" in c.requests }
    }

    @Test fun hiddenDesktopsAreLeftOut() {
        val c = compositor(Desktop("special", state = HIDDEN), Desktop("1", state = 1), Desktop("2"))
        assertEquals(0 to 2, source(c).desktops())
    }

    @Test fun withoutTheProtocolThePagerStaysHidden() {
        val c = compositor(globals = listOf(TOPLEVELS))
        assertNull(workspaces(c))
        val source = source(c)
        assertEquals(0 to 1, source.desktops())
        source.switchDesktop(1)
        assertEquals(0 to 1, source.desktops())
    }

    @Test fun pagerHidesWhenTheProtocolEnds() {
        val c = compositor(Desktop("1"), Desktop("2", state = 1))
        val source = source(c)
        c.finish()
        waitFor("hidden") { source.desktops() == 0 to 1 }
        source.switchDesktop(1)
        assertEquals(emptyList<String>(), c.requests)
    }

    @Test fun pagerHidesWhenTheConnectionDrops() {
        val c = compositor(Desktop("1"), Desktop("2", state = 1))
        val source = source(c)
        c.close()
        waitFor("hidden") { source.desktops() == 0 to 1 }
    }

    /** Runs only inside a compositor with ext-workspace-v1 and at least two desktops (labwc 0.8.3+). */
    @Test fun liveSwitch() {
        val ws = ExtWorkspaces.connect({}) ?: return assumeTrue("no ext-workspace compositor", false)
        open += ws
        val all = ws.workspaces()
        assumeTrue("needs two desktops", all.size >= 2)
        val original = all.first { it.active }
        val target = all.first { !it.active }
        ws.activate(target.id)
        waitFor("switched") { ws.workspaces().filter { it.active }.map { it.id } == listOf(target.id) }
        ws.activate(original.id)
        waitFor("switched back") { ws.workspaces().filter { it.active }.map { it.id } == listOf(original.id) }
    }
}
