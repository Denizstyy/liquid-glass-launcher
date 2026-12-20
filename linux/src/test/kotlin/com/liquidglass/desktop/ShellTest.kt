package com.liquidglass.desktop

import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.AppMatcher
import com.liquidglass.desktop.system.NetworkMonitor
import com.liquidglass.desktop.system.NetworkStatus
import com.liquidglass.desktop.system.VolumeControl
import com.liquidglass.desktop.x11.ClientWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTest {

    @Test fun wpctlVolume() {
        val v = VolumeControl.parseWpctl("Volume: 0.45")!!
        assertEquals(45, v.percent)
        assertFalse(v.muted)
        val m = VolumeControl.parseWpctl("Volume: 1.20 [MUTED]")!!
        assertEquals(120, m.percent)
        assertTrue(m.muted)
        assertNull(VolumeControl.parseWpctl("garbage"))
    }

    @Test fun pactlVolume() {
        val v = VolumeControl.parsePactl(
            "Volume: front-left: 39321 /  60% / -13.31 dB,   front-right: 26214 /  40% / -23.87 dB",
            "Mute: yes",
        )!!
        assertEquals(50, v.percent)
        assertTrue(v.muted)
        assertNull(VolumeControl.parsePactl("", "Mute: no"))
    }

    @Test fun nmcliWifi() {
        val s = NetworkMonitor.parseNmcli("wifi:connected:Ev Ağı\nethernet:unavailable:\nloopback:connected (externally):lo", 72, true)
        assertEquals(NetworkStatus.Kind.WIFI, s.kind)
        assertEquals("Ev Ağı", s.name)
        assertEquals(72, s.signal)
    }

    @Test fun nmcliWiredWinsAndEscapes() {
        val s = NetworkMonitor.parseNmcli("wifi:connected:Kafe\nethernet:connected:Kablolu\\: ofis", 40, true)
        assertEquals(NetworkStatus.Kind.WIRED, s.kind)
        assertEquals("Kablolu: ofis", s.name)
        val none = NetworkMonitor.parseNmcli("wifi:disconnected:", null, false)
        assertEquals(NetworkStatus.Kind.NONE, none.kind)
        assertEquals(false, none.wifiEnabled)
    }

    private fun app(id: String, name: String, exec: String, wm: String? = null) =
        DesktopApp(id, name, null, null, emptyList(), emptyList(), null, exec, false, null, "/tmp/$id", wm)

    private fun win(instance: String, cls: String) = ClientWindow(1, "t", instance, cls, 0, false, false, 1)

    @Test fun matcher() {
        val apps = listOf(
            app("org.mozilla.firefox.desktop", "Firefox", "firefox %u"),
            app("code.desktop", "Visual Studio Code", "/usr/share/code/code --unity-launch %F", wm = "Code"),
            app("xterm.desktop", "XTerm", "env LANG=C xterm"),
            app("org.gnome.Nautilus.desktop", "Dosyalar", "nautilus --new-window"),
        )
        val m = AppMatcher(apps)
        assertEquals("org.mozilla.firefox.desktop", m.match(win("navigator", "firefox"))?.id)
        assertEquals("code.desktop", m.match(win("code", "code"))?.id)
        assertEquals("xterm.desktop", m.match(win("xterm", "xterm"))?.id)
        assertEquals("org.gnome.Nautilus.desktop", m.match(win("org.gnome.nautilus", "org.gnome.nautilus"))?.id)
        assertNull(m.match(win("", "")))
        assertNull(m.match(win("unknown", "unknown")))
    }
}

class LegacyTitleTest {
    @Test fun utf8InWmName() {
        assertEquals("Belgeler — Terminal", com.liquidglass.desktop.x11.decodeLegacyText("Belgeler — Terminal".toByteArray(Charsets.UTF_8)))
    }

    @Test fun latin1Fallback() {
        assertEquals("Ça va", com.liquidglass.desktop.x11.decodeLegacyText(byteArrayOf(0xC7.toByte(), 'a'.code.toByte(), ' '.code.toByte(), 'v'.code.toByte(), 'a'.code.toByte())))
    }
}
