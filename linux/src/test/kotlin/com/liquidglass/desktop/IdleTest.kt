package com.liquidglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.state.ShellUiState
import com.liquidglass.desktop.ui.LauncherActions
import com.liquidglass.desktop.ui.LauncherScreen
import com.liquidglass.desktop.ui.LocalMotion
import com.liquidglass.desktop.ui.shell.PanelActions
import com.liquidglass.desktop.ui.shell.ShellPanel
import com.liquidglass.tini.AssistantActions
import com.liquidglass.tini.AssistantUiState
import com.liquidglass.tini.ModelState
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.Executors

/** A window that nobody touches must stop drawing, or it keeps a processor core and the GPU busy. */
class IdleTest {

    private inline fun <reified T> nothing(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
            when (method.name) {
                "equals" -> self === args[0]
                "hashCode" -> System.identityHashCode(self)
                "toString" -> T::class.java.simpleName
                else -> null
            }
        } as T

    /** Frames drawn in the last of three seconds; a clock may tick, an endless animation draws all of them. */
    private fun framesWhenIdle(width: Int, height: Int, content: @Composable () -> Unit): Int {
        val executor = Executors.newSingleThreadExecutor()
        val ui = executor.asCoroutineDispatcher()
        val scene = runBlocking(ui) {
            ImageComposeScene(width, height, Density(1f), coroutineContext = ui) {
                CompositionLocalProvider(LocalMotion provides MotionLevel.RICH, content = content)
            }
        }
        var drawn = 0
        for (frame in 0 until 180) {
            runBlocking(ui) {
                if (scene.hasInvalidations()) {
                    scene.render(frame * 16_666_667L).close()
                    if (frame >= 120) drawn++
                }
            }
            Thread.sleep(16)
        }
        runBlocking(ui) { scene.close() }
        executor.shutdown()
        return drawn
    }

    private fun assertRests(name: String, frames: Int) = assertTrue("$name drew $frames of 60 frames while idle", frames <= 10)

    private fun launcher(assistant: AssistantUiState): Int {
        val apps = List(12) { fakeApp("Uygulama $it") }
        val state = LauncherUiState(loading = false, apps = apps, homeApps = apps, favorites = apps.take(4), settings = LauncherSettings(motion = MotionLevel.RICH), assistantAvailable = true)
        return framesWhenIdle(1000, 700) {
            LauncherScreen(
                state = state, actions = nothing<LauncherActions>(), searchFocus = FocusRequester(), onSearchFocusChanged = {}, message = null,
                settingsContent = {}, assistant = assistant, assistantActions = nothing<AssistantActions>(),
            )
        }
    }

    @Test fun launcherRests() = assertRests("The launcher", launcher(AssistantUiState(model = ModelState.Ready)))

    @Test fun openAssistantRests() = assertRests("The open assistant", launcher(AssistantUiState(open = true, model = ModelState.Ready)))

    @Test fun panelRests() = assertRests(
        "The panel",
        framesWhenIdle(1200, PANEL_HEIGHT) { ShellPanel(ShellUiState(), launcherVisible = false, battery = null, actions = nothing<PanelActions>(), assistantEnabled = true) },
    )
}
