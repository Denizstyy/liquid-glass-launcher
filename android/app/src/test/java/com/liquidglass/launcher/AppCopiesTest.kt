package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.data.notifications.LockVisibility
import com.liquidglass.launcher.data.notifications.RawNotification
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.BigFolderView
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLauncherApps

/** A phone with a second profile. */
@Implements(LauncherApps::class)
class TwoProfileLauncherApps : ShadowLauncherApps() {
    @Implementation
    fun getProfiles(): List<UserHandle> = listOf(android.os.Process.myUserHandle(), SECOND)

    @Implementation
    override fun getActivityList(packageName: String?, user: UserHandle?): List<LauncherActivityInfo> {
        if (user != SECOND) return emptyList()
        if (paused) throw SecurityException("paused")
        return apps.filterKeys { packageName == null || it == packageName }.map { (pkg, label) -> entry(pkg, label) }
    }

    @Implementation
    fun startMainActivity(component: ComponentName, user: UserHandle, bounds: Rect?, options: Bundle?) {
        started += component.packageName to user
    }

    private fun entry(pkg: String, label: String): LauncherActivityInfo {
        val activity = ActivityInfo().apply {
            packageName = pkg
            name = "$pkg.Main"
            nonLocalizedLabel = label
            applicationInfo = ApplicationInfo().apply { packageName = pkg }
        }
        val internal = Class.forName("android.content.pm.LauncherActivityInfoInternal").declaredConstructors.first { it.parameterCount == 3 }
            .apply { isAccessible = true }.newInstance(activity, null, SECOND)
        return LauncherActivityInfo::class.java.declaredConstructors.first { it.parameterCount == 2 }
            .apply { isAccessible = true }.newInstance(androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>(), internal) as LauncherActivityInfo
    }

    companion object {
        val SECOND: UserHandle = UserHandle.getUserHandleForUid(10 * 100_000)
        val FIRST_LIST = mapOf("com.example.notes" to "Notlar", "com.example.office" to "Ofis")
        var apps = FIRST_LIST
        var paused = false
        val started = ArrayList<Pair<String, UserHandle>>()
    }
}

/** Second copies of apps and work apps: they live in another profile of the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi", shadows = [TwoProfileLauncherApps::class])
class AppCopiesTest : LauncherFlows() {

    private fun withProfile(test: () -> Unit) {
        shadowOf(app.getSystemService(UserManager::class.java)).setSerialNumberForUser(TwoProfileLauncherApps.SECOND, 10L)
        launcher(test)
    }

    @After fun forget() {
        TwoProfileLauncherApps.apps = TwoProfileLauncherApps.FIRST_LIST
        TwoProfileLauncherApps.paused = false
        TwoProfileLauncherApps.started.clear()
    }

    private fun labels() = vm.uiState.value.allApps.map { it.label }.filter { "Oyun" !in it }

    private fun home() = LayoutEngine.keysOnHome(vm.uiState.value.layout)

    private fun profileChanged() {
        app.container.appRepository.onProfilesChanged()
        settle()
    }

    @Test fun aCopyIsAnAppOfItsOwn() = withProfile {
        assertEquals(listOf("Notlar", "Notlar (2)", "Ofis"), labels())
        val copy = appOf("Notlar (2)")
        assertEquals("10:com.example.notes/com.example.notes.Main", copy.key)
        assertEquals("com.example.notes", copy.packageName)

        vm.onAppTap(copy, null)
        settle()
        assertEquals(listOf("com.example.notes" to TwoProfileLauncherApps.SECOND), TwoProfileLauncherApps.started)
        vm.onAppTap(appOf("Notlar"), null)
        settle()
        assertEquals("the original starts as ever", 1, TwoProfileLauncherApps.started.size)

        vm.addToHome(copy.key)
        vm.addToHome(appOf("Notlar").key)
        settle()
        picture("copies-home")
        val now = System.currentTimeMillis()
        fun note(key: String, app: String, title: String) = RawNotification(key, app, "Notlar", title, "metin", now, null, false, false, false, true, LockVisibility.PUBLIC, null, null)
        app.container.notificationHub.publish(listOf(note("a", "com.example.notes", "Birinci hesap"), note("b", copy.packageKey, "İkinci hesap")), emptyMap())
        assertEquals(mapOf("com.example.notes" to 1, "10:com.example.notes" to 1), app.container.notificationHub.state.value.badges)
        vm.updateSettings { it.copy(badgeStyle = com.liquidglass.launcher.model.BadgeStyle.DOT) }
        settle()
        picture("badge-dots")
        vm.showAppActions(copy)
        settle()
        rule.onNodeWithText("Uygulamanın ayrı hesaplı kopyası").assertExists()
        rule.onNodeWithText("İkinci hesap").assertExists()
        rule.onNodeWithText("Birinci hesap").assertDoesNotExist()
        picture("copies-menu")
        rule.onNodeWithText("Vazgeç").performClick()
        settle()
    }

    @Test fun copiesComeAndGo() = withProfile {
        vm.updateSettings { it.copy(addNewApps = true) }
        val copy = appOf("Notlar (2)").key
        vm.addToHome(copy)
        settle()
        assertTrue(copy in home())

        // A paused profile, or one not opened since the phone started, names no apps: nothing is lost.
        TwoProfileLauncherApps.paused = true
        profileChanged()
        assertEquals(listOf("Notlar", "Notlar (2)", "Ofis"), labels())
        assertTrue(copy in home())

        TwoProfileLauncherApps.paused = false
        TwoProfileLauncherApps.apps += "com.example.game1" to "Oyun 1"
        profileChanged()
        val second = appOf("Oyun 1 (2)")
        assertFalse("a work profile does not flood the home screen", second.key in home())

        // The copy was removed on the phone.
        TwoProfileLauncherApps.apps -= "com.example.notes"
        profileChanged()
        assertEquals(listOf("Notlar", "Ofis"), labels())
        assertFalse(copy in home())
    }

    @Test fun aBigFolderCountsForEachCopy() = withProfile {
        val copy = appOf("Notlar (2)")
        val folder = HomeItem.Folder("f", FolderItem("f", "İkisi", listOf(appOf("Notlar").key, copy.key)), 0, 2, big = true)
        val notes = (1..3).map { RawNotification("$it", copy.packageKey, "Notlar", "Not $it", "metin", it.toLong(), null, false, false, false, true, LockVisibility.PUBLIC, null, null) }
        app.container.notificationHub.publish(notes, emptyMap())
        rule.mainClock.autoAdvance = false
        scenario.onActivity { activity ->
            activity.setContent {
                androidx.compose.runtime.CompositionLocalProvider(com.liquidglass.launcher.ui.components.LocalIconCache provides app.container.iconCache) {
                    BigFolderView(folder.folder, vm.uiState.value.apps, true, null, app.container.notificationHub.state.value.badges)
                }
            }
        }
        settle()
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("bildirim", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onNode(androidx.compose.ui.test.hasContentDescription("3 bildirim"), useUnmergedTree = true).assertExists()
    }
}
