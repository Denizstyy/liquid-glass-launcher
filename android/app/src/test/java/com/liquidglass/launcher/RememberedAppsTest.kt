package com.liquidglass.launcher

import android.content.ComponentName
import com.liquidglass.launcher.data.apps.AppRepository
import com.liquidglass.launcher.data.apps.Profiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File

/** The home screen starts with the apps of last time instead of waiting for Android's list. */
@RunWith(RobolectricTestRunner::class)
class RememberedAppsTest : LauncherFlows() {

    private val scope = CoroutineScope(Dispatchers.Default)
    private fun freshStart() = AppRepository(app, scope, Profiles(app))

    @After fun stop() = scope.cancel()

    @Test
    fun theAppsOfLastTimeAreThereUntilAndroidAnswers() {
        installFakeApps()
        val before = app.container.appRepository.state.value
        shadowOf(app.packageManager).removeActivity(ComponentName("com.example.notes", "com.example.notes.Main"))

        val apps = freshStart()
        runBlocking { apps.recall() }
        assertEquals(before, apps.state.value)
        runBlocking { apps.refreshAll() }
        assertEquals(before.apps.map { it.label } - "Notlar", apps.state.value.apps.map { it.label })

        // An answer is not replaced by what is remembered, and the next start knows about it.
        runBlocking { apps.recall() }
        val next = freshStart()
        runBlocking { next.recall() }
        assertEquals(apps.state.value, next.state.value)
    }

    @Test
    fun anUnreadableOrForeignListIsLeftAlone() {
        installFakeApps()
        // The launcher that started with this test reads the apps too, and would write its own list in between.
        val started = app.container.appScope.coroutineContext.job
        started.cancel()
        // Some of it ends on the main thread, which joining would hold up.
        waitFor("it to stop") { started.isCompleted }
        val file = File(app.noBackupFilesDir, "apps.json")
        val stored = file.readText()
        file.writeText(stored.dropLast(20))
        runBlocking { freshStart().let { it.recall(); assertFalse(it.state.value.loaded) } }

        // Names are in the phone's language.
        file.writeText(stored)
        RuntimeEnvironment.setQualifiers("de")
        runBlocking { freshStart().let { it.recall(); assertFalse(it.state.value.loaded) } }
    }
}
