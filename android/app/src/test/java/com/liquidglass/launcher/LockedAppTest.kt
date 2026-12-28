package com.liquidglass.launcher

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Apps that the launcher opens only for the phone's owner. */
@RunWith(RobolectricTestRunner::class)
class LockedAppTest : LauncherFlows() {

    private val locked get() = vm.uiState.value.settings.lockedApps

    /** Started since the last look: the question of the phone, or apps. */
    private fun started(): List<Intent> {
        settle()
        return generateSequence { shadowOf(app).nextStartedActivity }.toList()
    }

    private fun answer(question: Intent, yes: Boolean) {
        scenario.onActivity { shadowOf(it).receiveResult(question, if (yes) Activity.RESULT_OK else Activity.RESULT_CANCELED, null) }
        settle()
    }

    @Test fun aLockedAppAsksForTheScreenLock() = launcher {
        val notes = appOf("Notlar")
        vm.lockApp(notes)
        assertTrue("nothing to ask for without a screen lock", locked.isEmpty())

        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        vm.showAppActions(notes)
        settle()
        rule.onNodeWithText("Kişiselleştir").performClick()
        settle()
        picture("menu-lock")
        rule.onNodeWithText("Kilitle").performClick()
        settle()
        assertEquals(listOf(notes.key), locked)
        started()

        fun open() = started().let { all -> all.firstOrNull { it.component?.packageName == "com.example.notes" } to all.firstOrNull { it.component?.packageName != "com.example.notes" } }
        vm.onAppTap(notes, null)
        var (opened, question) = open()
        assertNull("not before the answer", opened)
        answer(question!!, yes = false)
        assertNull("nor after a no", open().first)

        vm.onAppTap(notes, null)
        question = open().second
        answer(question!!, yes = true)
        assertNotNull(open().first)

        vm.onAppTap(appOf("Oyun 1"), null)
        assertEquals("others open at once", listOf("com.example.game1"), started().mapNotNull { it.component?.packageName })

        // A reset does not open it, and taking the lock off is the owner's too.
        vm.resetSettings()
        assertEquals(listOf(notes.key), locked)
        vm.dismissOverlay()
        vm.showAppActions(notes)
        settle()
        rule.onNodeWithText("Kişiselleştir").performClick()
        settle()
        rule.onNodeWithText("Kilidini Kaldır").performClick()
        question = open().second
        assertEquals(listOf(notes.key), locked)
        answer(question!!, yes = true)
        assertTrue(locked.isEmpty())
        assertEquals(Overlay.None, vm.uiState.value.overlay)
    }

    @Test fun theSettingsListWhatIsLocked() = launcher {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        val notes = appOf("Notlar")
        vm.openLockedApps()
        settle()
        rule.onNodeWithText("Kilitli uygulama yok", substring = true).assertExists()
        vm.lockApp(notes)
        vm.openLockedApps()
        settle()
        picture("locked-apps")
        started()
        rule.onNodeWithText("Kilidi kaldır").performClick()
        val question = started().single()
        assertEquals(listOf(notes.key), locked)
        answer(question, yes = true)
        assertTrue(locked.isEmpty())
        assertEquals("the list stays", Overlay.LockedApps, vm.uiState.value.overlay)
        back()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
    }
}
