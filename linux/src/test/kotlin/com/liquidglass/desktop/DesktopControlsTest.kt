package com.liquidglass.desktop

import com.liquidglass.desktop.ai.DesktopControls
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.BatteryReader
import com.liquidglass.desktop.system.BrightnessControl
import com.liquidglass.desktop.system.NetworkMonitor
import com.liquidglass.desktop.system.PowerActions
import com.liquidglass.desktop.system.Reminders
import com.liquidglass.desktop.system.Shell
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.Level
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** What Tini's commands make the system's tools do; the tools are fakes. */
class DesktopControlsTest {
    private val dir: File = Files.createTempDirectory("controls").toFile()
    private val now = LocalDateTime.of(2026, 7, 15, 12, 30)

    /** Has only the [tools], notes every command and answers from [answers] by command prefix. */
    private class FakeShell(vararg tools: String) : Shell {
        val tools = tools.toMutableSet()
        val ran = ArrayList<String>()
        val answers = HashMap<String, String?>()
        override fun has(tool: String) = tool in tools
        override fun run(command: List<String>, timeoutMs: Long): String? {
            ran += command.joinToString(" ")
            val key = answers.keys.filter { ran.last().startsWith(it) }.maxByOrNull { it.length }
            return if (key == null) "" else answers[key]
        }
        override fun start(command: List<String>): Process? {
            ran += command.joinToString(" ")
            return ProcessBuilder("true").start()
        }
    }

    private val shell = FakeShell("wpctl", "notify-send", "systemd-run", "systemctl", "xdg-open", "playerctl", "nmcli", "bluetoothctl", "brightnessctl")

    private fun controls(env: Map<String, String> = emptyMap()) = DesktopControls(
        settings = { LauncherSettings() },
        reminders = Reminders(shell, dir, env, { now }),
        shell = shell,
        brightness = BrightnessControl(File(dir, "backlight"), shell),
        network = NetworkMonitor(File(dir, "net"), shell),
        power = PowerActions(wayland = false, shell = shell),
        battery = BatteryReader(File(dir, "power")),
        now = { now },
    )

    private fun say(c: DeviceCommand) = controls().run(c)!!.text

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun volume() {
        shell.answers["wpctl get-volume"] = "Volume: 0.40 [MUTED]"
        assertEquals("Ses %50.", say(DeviceCommand.Volume(Level.By(10))))
        assertTrue(shell.ran.toString(), shell.ran.any { it.startsWith("wpctl set-volume") && "0.5" in it || "50%" in it })
        assertTrue(shell.ran.any { it == "wpctl set-mute @DEFAULT_AUDIO_SINK@ 0" })
        assertEquals("Sesi kapattım.", say(DeviceCommand.Volume(Level.Mute(true))))
        assertEquals("wpctl set-mute @DEFAULT_AUDIO_SINK@ 1", shell.ran.last())
    }

    @Test fun missingToolsAreNamed() {
        shell.tools.clear()
        assertTrue(say(DeviceCommand.Volume(Level.To(20))).contains("wpctl"))
        assertTrue(say(DeviceCommand.Media(DeviceCommand.MediaKey.NEXT)).contains("playerctl"))
        assertTrue(say(DeviceCommand.Switch(DeviceCommand.Radio.WIFI, true)).contains("NetworkManager"))
        assertTrue(say(DeviceCommand.Switch(DeviceCommand.Radio.BLUETOOTH, true)).contains("yok"))
        assertTrue(say(DeviceCommand.Timer(60)).contains("libnotify-bin"))
        assertTrue(say(DeviceCommand.Search(DeviceCommand.Site.WEB, "a")).contains("açamadım"))
        assertTrue(shell.ran.isEmpty())
    }

    @Test fun noScreenOrBatteryIsSaid() {
        assertTrue(say(DeviceCommand.Brightness(Level.To(50))).contains("monitör"))
        assertTrue(say(DeviceCommand.Battery).contains("pil yok"))
    }

    @Test fun switchesAndSearch() {
        assertEquals("Bluetooth kapandı.", say(DeviceCommand.Switch(DeviceCommand.Radio.BLUETOOTH, false)))
        assertEquals("bluetoothctl power off", shell.ran.last())
        shell.answers["bluetoothctl"] = null
        assertEquals("Bluetooth ayarını değiştiremedim.", say(DeviceCommand.Switch(DeviceCommand.Radio.BLUETOOTH, true)))
        say(DeviceCommand.Search(DeviceCommand.Site.YOUTUBE, "kedi & köpek"))
        assertEquals("xdg-open https://www.youtube.com/results?search_query=kedi+%26+k%C3%B6pek", shell.ran.last())
        assertNull(controls().run(DeviceCommand.Switch(DeviceCommand.Radio.TORCH, true)))
        assertNull(controls().run(DeviceCommand.Call("annem")))
    }

    @Test fun turningOffIsAskedFirst() {
        val r = controls().run(DeviceCommand.PowerOff())!!
        assertTrue(shell.ran.isEmpty())
        assertEquals(DeviceCommand.PowerOff(confirmed = true), r.offer!!.command)
        controls().run(r.offer!!.command)
        assertEquals("systemctl poweroff", shell.ran.single())
        assertEquals(DeviceCommand.Restart(confirmed = true), controls().run(DeviceCommand.Restart())!!.offer!!.command)
        assertEquals(1, shell.ran.size)
    }

    @Test fun alarmsBecomeSystemdTimers() {
        val text = controls(mapOf("DISPLAY" to ":0")).run(DeviceCommand.Alarm(7, 0, "Ekmek al \$HOME", inDays = 1))!!.text
        assertTrue(text, text.startsWith("Yarın 07:00 için hatırlatıcı kurdum: \"Ekmek al"))
        val run = shell.ran.single()
        assertTrue(run, "--on-calendar=2026-07-16 07:00:00" in run && "--setenv=DISPLAY=:0" in run)
        assertEquals("Hatırlatma\nEkmek al \$HOME\n", File(run.substringAfterLast(' ')).readText())
        shell.ran.clear()
        assertEquals("1 saat 30 dakika için zamanlayıcı kurdum.", say(DeviceCommand.Timer(5400)))
        assertTrue("--on-calendar=2026-07-15 14:00:00" in shell.ran.single())
        shell.ran.clear()
        say(DeviceCommand.Timer(45))
        assertTrue("--on-active=45s" in shell.ran.single())
    }

    @Test fun repeatingAlarmsAreOfferedOnce() {
        val r = controls().run(DeviceCommand.Alarm(7, 0, every = DayOfWeek.entries.toSet()))!!
        assertEquals(DeviceCommand.Alarm(7, 0), r.offer!!.command)
        assertTrue(shell.ran.isEmpty())
    }

    @Test fun alarmsAreCancelled() {
        shell.answers["systemctl --user list-units"] =
            "liquid-glass-tini-12.timer loaded active waiting /bin/sh\nliquid-glass-tini-13.timer loaded active waiting /bin/sh"
        assertEquals("Kurduğum 2 alarm ve zamanlayıcıyı iptal ettim.", say(DeviceCommand.CancelAlarms(timers = false)))
        assertEquals("systemctl --user stop liquid-glass-tini-12.timer liquid-glass-tini-13.timer", shell.ran.last())
        shell.answers["systemctl --user list-units"] = ""
        assertEquals("Kurduğum bir alarm ya da zamanlayıcı yok.", say(DeviceCommand.CancelAlarms(timers = true)))
    }

    /** The real script and the real waiting shell, with a notify-send that writes down what it got. */
    @Test fun reminderRingsWithoutSystemd() {
        val bin = File(dir, "bin").apply { mkdirs() }
        val seen = File(dir, "seen")
        File(bin, "notify-send").apply {
            writeText("#!/bin/sh\nprintf '%s|' \"\$@\" > '${seen.path}.part'; mv '${seen.path}.part' '${seen.path}'\n")
            setExecutable(true)
        }
        val real = object : Shell by Shell.System {
            override fun has(tool: String) = tool == "notify-send"
            override fun start(command: List<String>): Process =
                ProcessBuilder(command).apply { environment()["PATH"] = bin.path + ":/usr/bin:/bin" }.start()
        }
        val reminders = Reminders(real, dir, emptyMap())
        val label = "Çay; \$(touch x) \"dem\" -n"
        assertTrue(reminders.schedule(LocalDateTime.now().plusSeconds(1), "Hatırlatma", label))
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!seen.isFile && System.nanoTime() < end) Thread.sleep(50)
        assertEquals("-u|critical|-a|Tini AI|--|Hatırlatma|$label|", seen.readText())
        assertTrue(dir.list()!!.none { it.startsWith("tini-reminder-") })
        assertTrue(reminders.schedule(LocalDateTime.now().plusMinutes(5), "Alarm", "x"))
        assertEquals(1, reminders.cancelAll())
        assertEquals(0, reminders.cancelAll())
    }
}
