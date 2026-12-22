package com.liquidglass.desktop

import com.liquidglass.desktop.system.CommandRunner
import com.liquidglass.desktop.system.InstallKind
import com.liquidglass.desktop.system.LinuxRelease
import com.liquidglass.desktop.system.UpdateRules
import com.liquidglass.desktop.system.UpdateState
import com.liquidglass.desktop.system.UpdateTransport
import com.liquidglass.desktop.system.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdaterTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache: File = Files.createTempDirectory("lgl-upd").toFile()
    private val payload = ByteArray(200_000) { (it % 241).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
    private val base = "https://raw.githubusercontent.com/Denizstyy/liquid-glass-launcher/main/downloads/"
    private var manifest = """{"versionCode":7,"versionName":"1.6.0","linuxVersion":"1.6.0",
        "debUrl":"${base}a.deb","debSha256":"$sha","tarUrl":"${base}a.tar.gz","tarSha256":"$sha"}"""
    private val commands = CopyOnWriteArrayList<List<String>>()
    private var status = 0

    private val transport = UpdateTransport { url ->
        when {
            url == UpdateRules.MANIFEST_URL -> manifest.byteInputStream() to manifest.length.toLong()
            url.startsWith(base) -> payload.inputStream() to payload.size.toLong()
            else -> throw IOException(url)
        }
    }
    private val runner = CommandRunner { cmd, _ ->
        commands += cmd
        if (cmd.first() == "tar") {
            // Stand in for the archive: the release folder with its install script.
            File(cmd[cmd.indexOf("-C") + 1], "liquid-glass-launcher-1.6.0").apply { mkdirs() }.resolve("install.sh").writeText("exit 0")
            0 to ""
        } else {
            status to "E: bozuk paket"
        }
    }

    private fun updater(kind: InstallKind, current: String = "1.5.1", tools: Set<String> = setOf("pkexec", "apt-get")) =
        Updater(scope, current, cache, kind, transport, runner, { it in tools })

    private fun Updater.await(p: (UpdateState) -> Boolean) = runBlocking { withTimeout(10_000) { state.first(p) } }

    @AfterTest fun tearDown() {
        scope.cancel()
        cache.deleteRecursively()
    }

    @Test fun comparesVersions() {
        assertTrue(UpdateRules.compareVersions("1.6.0", "1.5.1") > 0)
        assertTrue(UpdateRules.compareVersions("1.10", "1.9.9") > 0)
        assertEquals(0, UpdateRules.compareVersions("1.5", "1.5.0"))
        assertTrue(UpdateRules.compareVersions("1.5.1", "1.5.2") < 0)
    }

    @Test fun rejectsUntrustedReleases() {
        val ok = LinuxRelease("1.6.0", "${base}a.deb", sha, "${base}a.tar.gz", sha)
        assertTrue(UpdateRules.offersUpdate(ok, "1.5.1"))
        assertFalse(UpdateRules.offersUpdate(ok, "1.6.0"))
        assertFalse(UpdateRules.offersUpdate(ok.copy(debUrl = "https://example.com/a.deb"), "1.5.1"))
        assertFalse(UpdateRules.offersUpdate(ok.copy(tarSha256 = "x"), "1.5.1"))
    }

    @Test fun detectsInstallKind() {
        assertEquals(InstallKind.DEB, InstallKind.detect("/opt/liquid-glass-launcher/bin/liquid-glass-launcher", "/home/a", emptyMap()))
        assertEquals(InstallKind.USER, InstallKind.detect("/home/a/.local/share/liquid-glass-launcher/app/bin/liquid-glass-launcher", "/home/a", emptyMap()))
        assertEquals(InstallKind.OTHER, InstallKind.detect("/tmp/x/bin/liquid-glass-launcher", "/home/a", emptyMap()))
        assertEquals(InstallKind.OTHER, InstallKind.detect(null, "/home/a", emptyMap()))
    }

    @Test fun debInstallGoesThroughPkexec() {
        val u = updater(InstallKind.DEB)
        u.checkNow()
        u.await { it is UpdateState.Available }
        u.install()
        u.await { it is UpdateState.Installed }
        val cmd = commands.single()
        assertEquals(listOf("pkexec", "apt-get", "install", "-y"), cmd.take(4))
        assertTrue(cmd.last().endsWith("liquid-glass-launcher_1.6.0_amd64.deb"))
    }

    @Test fun cancelledPasswordIsReported() {
        status = 126
        val u = updater(InstallKind.DEB)
        u.checkNow()
        u.await { it is UpdateState.Available }
        u.install()
        val failed = u.await { it is UpdateState.Failed } as UpdateState.Failed
        assertTrue(failed.message.contains("Parola"), failed.message)
    }

    @Test fun noPkexecGivesTheCommand() {
        val u = updater(InstallKind.DEB, tools = emptySet())
        u.checkNow()
        u.await { it is UpdateState.Available }
        u.install()
        val failed = u.await { it is UpdateState.Failed } as UpdateState.Failed
        assertTrue(failed.message.contains("sudo apt install"), failed.message)
        assertTrue(commands.isEmpty())
    }

    @Test fun userInstallRunsTheReleaseScript() {
        val u = updater(InstallKind.USER)
        u.checkIfDue(autoDownload = true)
        u.await { it is UpdateState.Installed }
        assertEquals("tar", commands[0][0])
        assertEquals("sh", commands[1][0])
        assertTrue(commands[1][1].endsWith("liquid-glass-launcher-1.6.0/install.sh"))
        // Checked moments ago: the next automatic check is skipped.
        val again = updater(InstallKind.USER)
        again.checkIfDue(autoDownload = true)
        Thread.sleep(200)
        assertEquals(UpdateState.Idle, again.state.value)
    }

    @Test fun hashMismatchStopsBeforeInstalling() {
        manifest = manifest.replace("\"debSha256\":\"$sha\"", "\"debSha256\":\"${"0".repeat(64)}\"")
        val u = updater(InstallKind.DEB)
        u.checkNow()
        u.await { it is UpdateState.Available }
        u.install()
        val failed = u.await { it is UpdateState.Failed } as UpdateState.Failed
        assertTrue(failed.message.contains("doğrulanamadı"), failed.message)
        assertTrue(commands.isEmpty())
    }

    @Test fun handInstalledCopyIsToldHow() {
        val u = updater(InstallKind.OTHER)
        u.checkNow()
        assertTrue(u.await { it is UpdateState.Manual || it is UpdateState.Failed } is UpdateState.Manual)
    }

    @Test fun currentVersionIsUpToDate() {
        val u = updater(InstallKind.DEB, current = "1.6.0")
        u.checkNow()
        assertTrue(u.await { it is UpdateState.UpToDate || it is UpdateState.Failed } is UpdateState.UpToDate)
    }
}
