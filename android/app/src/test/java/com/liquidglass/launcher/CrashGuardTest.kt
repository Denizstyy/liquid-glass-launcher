package com.liquidglass.launcher

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.data.CrashGuard
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** A crash while the launcher starts must not lock its user out of the phone. */
@RunWith(RobolectricTestRunner::class)
class CrashGuardTest : LauncherFlows() {

    private val dir by lazy { File(app.cacheDir, "guard").apply { deleteRecursively() } }
    private var clock = 0L

    private fun start(version: Int = 1, hidden: String? = null) = CrashGuard(dir, version, { clock }, { hidden }).apply { begin() }

    private fun crash(after: Long, version: Int = 1) {
        val guard = start(version)
        clock += after
        guard.crashed(IllegalStateException("widget"))
    }

    @Test fun twoCrashesWhileStartingMakeTheNextStartCareful() {
        crash(after = 500)
        assertFalse(start().careful.value)
        crash(after = 500)
        val guard = start()
        assertTrue(guard.careful.value)
        assertTrue(guard.report.value!!.contains("IllegalStateException: widget"))
        // A good careful start says nothing about what was left out.
        guard.settled()
        assertTrue(start().careful.value)
    }

    @Test fun crashesFarApartDoNotCount() {
        repeat(4) { crash(after = CrashGuard.STARTING_MS + 1) }
        assertFalse(start().careful.value)
        crash(after = 500)
        start().settled()
        crash(after = 500)
        assertFalse(start().careful.value)
    }

    @Test fun aNewVersionStartsAfresh() {
        repeat(3) { crash(after = 500) }
        assertTrue(start().careful.value)
        assertFalse(start(version = 2).careful.value)
    }

    @Test fun afterTryingAgainOneCrashIsEnough() {
        repeat(2) { crash(after = 500) }
        val guard = start()
        clock += 3_600_000
        guard.tryAgain(app.container.appScope)
        assertFalse(guard.careful.value)
        clock += 500
        guard.crashed(IllegalStateException("widget"))
        assertTrue(start().careful.value)
    }

    @Test fun aCrashOnlyAndroidSawCountsWhileStarting() {
        start()
        start(hidden = "Yerel kod çöktü")
        val guard = start(hidden = "Yerel kod çöktü")
        assertTrue(guard.careful.value)
        assertTrue(guard.report.value!!.contains("Yerel kod çöktü"))
        guard.settled()
        // Android still tells of the old one.
        guard.forgetReport()
        assertNull(start(hidden = "Yerel kod çöktü").report.value)
    }

    @Test fun theHomeScreenSaysSoAndBringsEverythingBack() = launcher {
        val guard = app.container.crashGuard
        repeat(2) {
            guard.begin()
            guard.crashed(IllegalStateException("widget"))
        }
        guard.begin()
        settle()
        onScreen("Güvenli açılış").assertExists()
        picture("careful")
        rule.onNode(hasText("Geri aç")).performClick()
        settle()
        assertFalse(guard.careful.value)
        rule.onNode(hasText("Güvenli açılış")).assertDoesNotExist()

        vm.openSettings(com.liquidglass.launcher.data.search.SettingsSection.SYSTEM)
        settle()
        rule.onNode(hasText("Son çökme raporu")).assertExists()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        guard.forgetReport()
        settle()
        rule.onNode(hasText("Son çökme raporu")).assertDoesNotExist()
    }
}
