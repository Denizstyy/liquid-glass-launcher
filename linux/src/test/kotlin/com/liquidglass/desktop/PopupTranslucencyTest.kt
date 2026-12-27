package com.liquidglass.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupTranslucencyTest {
    @Test fun nvidiaUnderWaylandGetsOpaquePopups() {
        assertFalse(popupsMayBeTranslucent(compositing = false, wayland = true, nvidia = true))
        // XWayland can report a compositing manager; that does not make them safe.
        assertFalse(popupsMayBeTranslucent(compositing = true, wayland = true, nvidia = true))
    }

    @Test fun otherWaylandSessionsKeepRoundedPopups() {
        assertTrue(popupsMayBeTranslucent(compositing = false, wayland = true, nvidia = false))
    }

    @Test fun x11DependsOnTheCompositingManager() {
        assertTrue(popupsMayBeTranslucent(compositing = true, wayland = false, nvidia = true))
        assertFalse(popupsMayBeTranslucent(compositing = false, wayland = false, nvidia = false))
    }
}
