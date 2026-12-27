package com.liquidglass.launcher

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.liquidglass.launcher.data.notifications.LockNotification
import com.liquidglass.launcher.data.notifications.NotificationsState
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockNotificationPrivacy
import com.liquidglass.launcher.ui.screens.lock.LockScreen
import com.liquidglass.launcher.ui.screens.lock.LockScreenModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class LockPrivacyTest {

    @get:Rule val rule = createComposeRule()

    private fun show(privacy: LockNotificationPrivacy) {
        val items = listOf("Ayşe", "Banka").mapIndexed { i, title ->
            LockNotification("k$i", "com.example.$i", "Uygulama $i", title, "Gizli metin $i", System.currentTimeMillis(), redacted = false)
        }
        val model = LockScreenModel(
            settings = LauncherSettings(lockNotificationPrivacy = privacy),
            isUnlocked = false,
            notifications = NotificationsState(connected = true, lockItems = items),
            media = null,
            appsByPackage = emptyMap(),
            torchAvailable = false,
            torchOn = false,
            preview = false,
        )
        rule.setContent { LockScreen(model, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
    }

    private fun count(text: String, expected: Int) = rule.onAllNodesWithText(text, substring = true).assertCountEquals(expected)

    @Test fun everythingIsShownAsBefore() {
        show(LockNotificationPrivacy.FULL)
        count("Ayşe", 1)
        count("Gizli metin", 2)
    }

    @Test fun onlyTheAppIsNamedWhenContentIsHidden() {
        show(LockNotificationPrivacy.HIDDEN)
        count("Ayşe", 0)
        count("Gizli metin", 0)
        count("İçerik gizli", 2)
        rule.onNodeWithText("Uygulama 1", substring = true).assertIsDisplayed()
    }

    @Test fun onlyTheNumberIsLeft() {
        show(LockNotificationPrivacy.COUNT)
        count("Uygulama", 0)
        count("Gizli metin", 0)
        rule.onNodeWithText("2 bildirim").assertIsDisplayed()
    }

    @Test fun resettingTheLookRevealsNothing() {
        val kept = LauncherSettings(lockNotificationPrivacy = LockNotificationPrivacy.HIDDEN).withDefaultLockLook()
        assertEquals(LockNotificationPrivacy.HIDDEN, kept.lockNotificationPrivacy)
    }
}
