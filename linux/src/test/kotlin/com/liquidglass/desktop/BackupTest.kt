package com.liquidglass.desktop

import com.liquidglass.backup.BackupFormat
import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.desktop.AppLauncher
import com.liquidglass.desktop.desktop.AppScanner
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.state.DesktopBackup
import com.liquidglass.desktop.state.LauncherEvent
import com.liquidglass.desktop.state.LauncherViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BackupTest {

    private val dir: File = Files.createTempDirectory("lgl-backup").toFile()
    @After fun cleanUp() { dir.deleteRecursively() }

    private fun app(id: String, name: String) = DesktopApp(id, name, null, null, emptyList(), emptyList(), null, "true", false, null, "/x/$id")

    private val mine = LauncherSettings(
        theme = ThemeMode.LIGHT, columns = 6, rows = 5, favorites = listOf("b.desktop", "a.desktop"), homeApps = listOf("a.desktop", "gone.desktop"),
        motion = MotionLevel.REDUCED, lockColor = "#112233", lockShowIndicator = false, codeMode = true,
    )
    private val apps = listOf(app("a.desktop", "Dosyalar"), app("b.desktop", "Tarayıcı"), app("gone.desktop", "Çizim"))

    @Test fun everySettingIsEitherSavedOrLeftOutOnPurpose() {
        val all = BackupFormat.pick(LauncherSettings.serializer(), LauncherSettings(), DesktopBackup.KEYS + DesktopBackup.LEFT_OUT).keys
        val descriptor = LauncherSettings.serializer().descriptor
        assertEquals((0 until descriptor.elementsCount).map(descriptor::getElementName).toSet(), all)
        assertEquals(DesktopBackup.KEYS + DesktopBackup.LEFT_OUT, all)
    }

    @Test fun bringsEverythingBackButCodeMode() {
        val file = File(dir, "yedek.json")
        DesktopBackup.save(DesktopBackup.create(mine, apps, "1.10.0"), file)
        assertEquals(listOf("yedek.json"), dir.list()!!.toList())
        assertEquals(mine.copy(codeMode = false), DesktopBackup.apply(DesktopBackup.load(file), LauncherSettings()))
    }

    @Test fun namesMissingAppsAndKeepsTheirPlace() {
        val backup = DesktopBackup.create(mine, apps, "1.10.0")
        val preview = DesktopBackup.preview(backup, LauncherSettings(), apps.dropLast(1)).text
        assertTrue(preview, "Yüklü olmayanlar: Çizim." in preview)
        assertTrue("gone.desktop" in DesktopBackup.apply(backup, LauncherSettings()).homeApps!!)
        assertFalse("Yüklü olmayanlar" in DesktopBackup.preview(backup, LauncherSettings(), apps).text)
    }

    @Test fun keepsTheWallpaperWhenTheFileIsNotHere() {
        val here = File(dir, "a.png").apply { writeText("x") }
        val current = LauncherSettings(wallpaperPath = here.path)
        val lost = DesktopBackup.create(mine.copy(wallpaperPath = File(dir, "yok.png").path), apps, "1")
        assertEquals(here.path, DesktopBackup.apply(lost, current).wallpaperPath)
        assertTrue("Duvar kağıdı" in DesktopBackup.preview(lost, current, apps).text)
        // The system wallpaper is a choice too.
        assertNull(DesktopBackup.apply(DesktopBackup.create(mine, apps, "1"), current).wallpaperPath)
        assertEquals(here.path, DesktopBackup.apply(DesktopBackup.create(current, apps, "1"), mine).wallpaperPath)
    }

    @Test fun backupBeforeTheFirstScanDoesNotEmptyTheHomePage() {
        val backup = DesktopBackup.create(mine.copy(homeApps = null), apps, "1")
        assertEquals(listOf("a.desktop"), DesktopBackup.apply(backup, LauncherSettings(homeApps = listOf("a.desktop"))).homeApps)
    }

    /** The whole way through the launcher: save, change, refuse a broken file, ask, restore. */
    @Test fun savesAndRestoresFromTheSettings() = runBlocking {
        for (id in listOf("a", "b")) File(dir, "applications/$id.desktop").apply {
            parentFile.mkdirs()
            writeText("[Desktop Entry]\nType=Application\nName=Uygulama $id\nExec=true\n")
        }
        val store = JsonFileStore(File(dir, "config")).apply { saveSettings(mine.copy(codeMode = false)) }
        val scanner = AppScanner(env = mapOf("XDG_DATA_HOME" to dir.path, "XDG_DATA_DIRS" to dir.path), home = dir.path)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val vm = LauncherViewModel(scope = scope, scanner = scanner, launcher = AppLauncher(scanner), store = store)
            suspend fun message() = withTimeout(10_000) { (vm.events.first { it is LauncherEvent.Message } as LauncherEvent.Message).text }
            vm.start()
            withTimeout(10_000) { vm.state.first { !it.loading } }
            val before = vm.state.value.settings
            val file = File(dir, "yedek.json")
            vm.onBackupFilePicked(save = true, file = file, appVersion = "1.10.0")
            assertTrue(file.path in message())

            vm.updateSettings { LauncherSettings(homeApps = listOf("b.desktop")) }
            val changed = vm.state.value.settings
            val broken = File(dir, "bozuk.json").apply { writeText(file.readText().dropLast(40)) }
            vm.onBackupFilePicked(save = false, file = broken, appVersion = "1.10.0")
            assertTrue("bozuk" in message())
            vm.onBackupFilePicked(save = false, file = File(dir, "yok.json"), appVersion = "1.10.0")
            assertTrue("açılamadı" in message())
            vm.onBackupFilePicked(save = false, file = null, appVersion = "1.10.0")
            assertNull(vm.state.value.restore)

            vm.onBackupFilePicked(save = false, file = file, appVersion = "1.10.0")
            assertNotNull(withTimeout(10_000) { vm.state.first { it.restore != null } }.restore)
            assertEquals("nothing changes before the yes", changed, vm.state.value.settings)
            vm.confirmRestore()
            assertEquals(before, vm.state.value.settings)
            assertEquals(listOf("a.desktop"), vm.state.value.homeApps.map { it.id })
            assertNull(vm.state.value.restore)
            withTimeout(10_000) { while (store.loadSettings() != before) kotlinx.coroutines.delay(20) }
        } finally {
            scope.cancel()
        }
    }
}
