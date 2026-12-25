package com.liquidglass.desktop.system

import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Alarms and timers that ring even when the launcher was closed: a transient systemd user timer,
 * or a waiting shell where there is no systemd. Both end with the user's session.
 */
class Reminders(
    private val shell: Shell,
    /** Holds the script that shows the notification and plays the sound. */
    private val dir: File,
    private val env: Map<String, String> = System.getenv(),
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    private val waiting = CopyOnWriteArrayList<Process>()

    fun canShow(): Boolean = VIEWERS.any(shell::has)

    fun schedule(at: LocalDateTime, title: String, text: String): Boolean {
        val script = script() ?: return false
        // Through a file: no quoting on the way, and other users do not see it among the processes.
        val note = try {
            File(dir, "$NOTE${System.nanoTime()}.txt").apply { writeText("$title\n$text\n") }
        } catch (e: IOException) {
            return false
        }
        val seconds = Duration.between(now(), at).seconds.coerceAtLeast(1)
        if (shell.has("systemd-run")) {
            val command = buildList {
                add("systemd-run"); add("--user"); add("--quiet"); add("--collect")
                add("--unit=$UNIT-${System.nanoTime()}")
                // A calendar time also rings after the computer slept through it.
                if (seconds < 60) add("--on-active=${seconds}s") else add("--on-calendar=" + at.format(CALENDAR))
                add("--timer-property=AccuracySec=1s")
                for (name in SESSION) env[name]?.let { add("--setenv=$name=$it") }
                // systemd replaces $NAME in arguments; $$ is a plain dollar sign.
                add("/bin/sh"); add(script.path.replace("$", "$$")); add(note.path.replace("$", "$$"))
            }
            if (shell.run(command, 5_000) != null) return true
        }
        val process = shell.start(listOf("/bin/sh", "-c", "sleep \"$1\"; exec /bin/sh \"$2\" \"$3\"", "tini", "$seconds", script.path, note.path))
        if (process == null) {
            note.delete()
            return false
        }
        waiting.removeIf { !it.isAlive }
        waiting += process
        return true
    }

    /** Stops everything not rung yet; returns how many there were. */
    fun cancelAll(): Int {
        var n = 0
        for (p in waiting) if (p.isAlive) {
            p.descendants().forEach { it.destroy() }
            p.destroy()
            n++
        }
        waiting.clear()
        if (shell.has("systemctl")) {
            val units = shell.run(listOf("systemctl", "--user", "list-units", "--type=timer", "--plain", "--no-legend", "$UNIT-*"), 5_000)
                ?.lines()?.mapNotNull { line -> line.trim().substringBefore(' ').takeIf { it.startsWith(UNIT) && it.endsWith(".timer") } }.orEmpty()
            if (units.isNotEmpty() && shell.run(listOf("systemctl", "--user", "stop") + units, 5_000) != null) n += units.size
        }
        dir.listFiles { f -> f.name.startsWith(NOTE) }?.forEach { it.delete() }
        return n
    }

    private fun script(): File? = try {
        dir.mkdirs()
        File(dir, "tini-remind.sh").apply { if (!isFile || readText() != SCRIPT) writeText(SCRIPT) }
    } catch (e: IOException) {
        null
    }

    companion object {
        private const val UNIT = "liquid-glass-tini"
        private const val NOTE = "tini-reminder-"
        private val CALENDAR = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val VIEWERS = listOf("notify-send", "zenity", "kdialog", "xmessage")
        private val SESSION = listOf("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY", "DBUS_SESSION_BUS_ADDRESS")

        private val SCRIPT = """
            #!/bin/sh
            # Written by Liquid Glass Launcher: shows a reminder set through Tini, with a sound.
            [ -f "${'$'}1" ] || exit 0
            title=${'$'}(head -n 1 "${'$'}1")
            text=${'$'}(tail -n +2 "${'$'}1")
            rm -f "${'$'}1"
            sound=/usr/share/sounds/freedesktop/stereo/alarm-clock-elapsed.oga
            has() { command -v "${'$'}1" >/dev/null 2>&1; }
            ring() {
                if [ -f "${'$'}sound" ] && has pw-play; then pw-play "${'$'}sound"
                elif [ -f "${'$'}sound" ] && has paplay; then paplay "${'$'}sound"
                elif has canberra-gtk-play; then canberra-gtk-play -i alarm-clock-elapsed
                else return 1
                fi
            }
            { for i in 1 2 3 4 5; do ring || break; sleep 1; done; } >/dev/null 2>&1 &
            if has notify-send && notify-send -u critical -a "Tini AI" -- "${'$'}title" "${'$'}text"; then :
            elif has zenity && zenity --info --no-markup --title="${'$'}title" --text="${'$'}text"; then :
            elif has kdialog && kdialog --title "${'$'}title" --msgbox "${'$'}text"; then :
            elif has xmessage; then xmessage -center -- "${'$'}title: ${'$'}text"
            fi
            wait
        """.trimIndent() + "\n"
    }
}
