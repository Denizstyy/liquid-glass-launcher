package com.liquidglass.launcher

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.apps.SearchResults
import com.liquidglass.launcher.lock.LockScreenPermissions
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.components.GlassSection
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.components.LocalMotion
import com.liquidglass.launcher.ui.components.entranceKey
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.Overlay
import com.liquidglass.launcher.ui.screens.search.SpotlightSearchOverlay
import com.liquidglass.launcher.ui.screens.settings.LauncherSettingsScreen
import com.liquidglass.launcher.ui.theme.WallpaperState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the test of 1.11.0 on a real phone turned up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class PhoneFindingsTest {

    @get:Rule val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()

    @Test fun headingsUseTheTurkishCapitalI() {
        rule.setContent { GlassSection("Kilit Ekranı") {} }
        rule.onNodeWithText("KİLİT EKRANI").assertIsDisplayed()
    }

    @Test fun theBestMatchIsInViewWhenItArrivesAfterOtherRows() {
        val best = fakeApp("com.example.best", "WhatsApp")
        var results by mutableStateOf(SearchResults())
        rule.setContent {
            CompositionLocalProvider(
                LocalMotion provides MotionLevel.REDUCED,
                LocalIconCache provides app.container.iconCache,
            ) {
                // The keyboard leaves little room.
                Box(Modifier.fillMaxWidth().height(330.dp)) {
                    SpotlightSearchOverlay(
                        progress = { 1f }, isOpen = false, query = "hsp", results = results, iconSize = 60.dp,
                        onQueryChange = {}, onSubmit = {}, onAppTap = { _, _ -> }, onAppLongPress = {},
                        onWebSearch = {}, onStoreSearch = {}, onDismiss = {}, assistantEnabled = true,
                    )
                }
            }
        }
        rule.waitForIdle()
        results = SearchResults(query = "hsp", bestMatch = best, others = List(12) { fakeApp("com.example.a$it", "Uygulama $it") })
        rule.waitForIdle()
        rule.onNodeWithText("EN İYİ EŞLEŞME").assertIsDisplayed()
        rule.onNodeWithText("WhatsApp").assertIsDisplayed()
    }

    private fun fakeApp(pkg: String, label: String) =
        AppInfo(AppInfo.keyOf(pkg, "$pkg.Main"), pkg, "$pkg.Main", label, AppCategory.entries.first(), false, 0L, 0L)

    @Test fun theLockScreenTextStaysAboveTheKeyboard() {
        var keyboard by mutableIntStateOf(0)
        rule.setContent {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0)
                .build()
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                LauncherSettingsScreen(
                    settings = LauncherSettings(assistantEnabled = false), iconPacks = emptyList(), wallpaper = WallpaperState(),
                    onUpdate = {}, onClose = {}, onSetDefaultLauncher = {}, onChangeWallpaper = {}, onRequestWallpaperAccess = {},
                    onAddWidget = {}, onResetLayout = {}, onResetSettings = {}, lockPermissions = LockScreenPermissions(overlay = false, notificationAccess = false, postNotifications = false),
                    onLockScreenEnabled = {}, onDoubleTapLock = {}, onScreenLockAccess = {}, onOpenOverlayPermission = {},
                    onOpenNotificationAccess = {}, onPreviewLockScreen = {},
                )
            }
        }
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo()
        field.performClick()
        rule.waitForIdle()
        val height = with(rule.density) { 300.dp.roundToPx() }
        assertTrue("starts where the keyboard will be", field.getUnclippedBoundsInRoot().bottom > 568.dp)
        rule.runOnIdle { keyboard = height }
        rule.waitForIdle()
        assertTrue("hidden at ${field.getUnclippedBoundsInRoot()}", field.getUnclippedBoundsInRoot().bottom <= 568.dp)
    }

    @Test fun turningPagesDoesNotReplayTheEntrance() {
        var tick by mutableIntStateOf(1)
        var page by mutableIntStateOf(0)
        val keys = arrayOfNulls<Int>(2)
        rule.setContent { repeat(2) { index -> keys[index] = entranceKey(tick) { page == index } } }
        rule.waitForIdle()
        assertEquals(listOf(1, null), keys.toList())
        page = 1
        rule.waitForIdle()
        assertEquals(listOf(1, null), keys.toList())
        // Coming back to the launcher replays it on the page in view only.
        tick = 2
        rule.waitForIdle()
        assertEquals(listOf(1, 2), keys.toList())
    }

    @Test fun resettingTheSettingsAsksFirst() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: HomeViewModel
            scenario.onActivity { vm = ViewModelProvider(it, HomeViewModel.factory(app.container))[HomeViewModel::class.java] }
            val deadline = System.currentTimeMillis() + 20_000
            while (!vm.uiState.value.isReady) {
                check(System.currentTimeMillis() < deadline) { "the launcher never got ready" }
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(5)
            }
            vm.updateSettings { it.copy(motionLevel = MotionLevel.REDUCED, lockMessage = "Merhaba") }
            val mine = vm.uiState.value.settings
            vm.openSettings()
            rule.waitForIdle()

            rule.onNodeWithText("Tüm ayarları sıfırla").performScrollTo().performClick()
            rule.waitForIdle()
            assertEquals(Overlay.SettingsResetConfirm, vm.uiState.value.overlay)
            assertEquals(mine, vm.uiState.value.settings)
            rule.onNodeWithText("Vazgeç").performClick()
            rule.waitForIdle()
            assertEquals(Overlay.Settings, vm.uiState.value.overlay)
            assertEquals(mine, vm.uiState.value.settings)

            rule.onNodeWithText("Tüm ayarları sıfırla").performScrollTo().performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Ayarları Sıfırla").performClick()
            rule.waitForIdle()
            assertEquals("", vm.uiState.value.settings.lockMessage)
            assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        }
    }
}
