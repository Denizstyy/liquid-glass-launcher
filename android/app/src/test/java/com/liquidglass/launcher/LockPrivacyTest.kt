package com.liquidglass.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.liquidglass.launcher.data.notifications.LockNotification
import com.liquidglass.launcher.data.notifications.NotificationsState
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockNotificationPrivacy
import com.liquidglass.launcher.ui.screens.lock.LockScreen
import com.liquidglass.launcher.ui.screens.lock.LockScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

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

    @Test fun aLockedAppTellsNothing() {
        val now = System.currentTimeMillis()
        val items = listOf("com.example.a" to "Ayşe", "10:com.example.a" to "Kopya", "com.example.b" to "Banka").mapIndexed { i, (app, title) ->
            LockNotification("k$i", app, "Uygulama $i", title, "Gizli metin $i", now, redacted = false)
        }
        val settings = LauncherSettings(lockNotificationPrivacy = LockNotificationPrivacy.FULL, lockedApps = listOf("com.example.a/com.example.a.Main"), lockPrivateApps = listOf("com.example.b/com.example.b.Main"))
        val model = LockScreenModel(settings, false, NotificationsState(connected = true, lockItems = items), null, emptyMap(), false, false, false)
        rule.setContent { LockScreen(model, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
        count("Ayşe", 0)
        count("İçerik gizli", 2)
        count("Kopya", 1)
        count("Banka", 0)
    }

    @Test fun onlyTheNumberIsLeft() {
        show(LockNotificationPrivacy.COUNT)
        count("Uygulama", 0)
        count("Gizli metin", 0)
        rule.onNodeWithText("2 bildirim").assertIsDisplayed()
    }

    @Test fun anAppsNotificationsLieInOnePile() {
        val now = System.currentTimeMillis()
        val items = MutableStateFlow(
            listOf("chat" to "Üçüncü", "bank" to "Dekont", "chat" to "İkinci", "chat" to "Birinci").mapIndexed { i, (app, title) ->
                LockNotification("k$i", app, "Uygulama $app", title, "metin", now - i * 60_000, redacted = false)
            },
        )
        // As Android does: this one may not be cleared.
        val dismiss = { key: String -> if (key != "k1") items.value = items.value.filter { it.key != key } }
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            val list by items.collectAsState()
            val model = LockScreenModel(LauncherSettings(), false, NotificationsState(connected = true, lockItems = list), null, emptyMap(), false, false, false)
            LockScreen(model, {}, {}, dismiss, {}, {}, {}, {}, {}, {})
        }
        count("Üçüncü", 1)
        count("Birinci", 0)
        count("Dekont", 1)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screenshots").apply { mkdirs() }.resolve("lock-pile.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithText("2 bildirim daha").performClick()
        count("Birinci", 1)
        count("bildirim daha", 0)

        // One that stays comes back into view.
        rule.onNodeWithText("Dekont").performTouchInput { swipeLeft(startX = right * 0.9f, endX = -width * 1f) }
        rule.mainClock.advanceTimeBy(3000)
        rule.onNodeWithText("Dekont").assertIsDisplayed()

        rule.onNodeWithText("İkinci").performTouchInput { swipeLeft(startX = right * 0.9f, endX = -width * 1f) }
        rule.mainClock.advanceTimeBy(3000)
        assertEquals(listOf("k0", "k1", "k3"), items.value.map { it.key })
        rule.onNodeWithText("Tümünü temizle").performClick()
        assertEquals(listOf("k1"), items.value.map { it.key })
        count("Tümünü temizle", 0)
    }

    @Test fun resettingTheLookRevealsNothing() {
        val kept = LauncherSettings(lockNotificationPrivacy = LockNotificationPrivacy.HIDDEN).withDefaultLockLook()
        assertEquals(LockNotificationPrivacy.HIDDEN, kept.lockNotificationPrivacy)
    }

    @Test fun aNotificationUnfoldsToItsButtons() {
        val buttons = listOf(
            com.liquidglass.launcher.data.notifications.NotificationButton(0, "Okundu", takesText = false, needsUnlock = false),
            com.liquidglass.launcher.data.notifications.NotificationButton(1, "Yanıtla", takesText = true, needsUnlock = false),
        )
        val long = "Yarın sabah dokuzda okulun önünde buluşuyoruz, kitapları ve proje dosyasını getirmeyi unutma. Hava soğuk olacakmış, kalın giyin. Gelemezsen akşam ara, birlikte başka bir gün bulalım."
        val items = listOf(
            LockNotification("a", "com.example.a", "Mesajlar", "Ayşe", long, System.currentTimeMillis(), redacted = false, buttons = buttons),
            LockNotification("b", "com.example.b", "Banka", "Kısa", "Bitti", System.currentTimeMillis(), redacted = false),
        )
        val model = LockScreenModel(LauncherSettings(lockNotificationPrivacy = LockNotificationPrivacy.FULL), false, NotificationsState(connected = true, lockItems = items), null, emptyMap(), false, false, false)
        val pressed = mutableListOf<Pair<String, Int>>()
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            LockScreen(model, {}, {}, {}, {}, {}, {}, {}, {}, {}, { key, button -> pressed += key to button.index })
        }
        count("Okundu", 0)
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Bildirimi genişlet")).performClick()
        rule.waitForIdle()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screenshots").mkdirs()
        File("build/screenshots/lock-buttons.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithText("Okundu").performClick()
        assertEquals(listOf("a" to 0), pressed)
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Bildirimi daralt")).performClick()
        count("Okundu", 0)
    }
}
