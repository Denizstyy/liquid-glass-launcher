package com.liquidglass.launcher

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.notifications.MediaState
import com.liquidglass.launcher.data.notifications.NotificationsState
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.screens.lock.LockScreen
import com.liquidglass.launcher.ui.screens.lock.LockScreenModel
import com.liquidglass.launcher.ui.widgets.MediaGlassCard
import com.liquidglass.launcher.ui.widgets.songTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class SongProgressTest {

    @get:Rule val rule = createComposeRule()

    private val song = MediaState(
        "com.example.muzik", "Müzik", "Uzun İnce Bir Yoldayım", "Âşık Veysel", null, isPlaying = false, canSkipPrevious = true, canSkipNext = true,
        duration = 200_000, position = 50_000, positionAt = SystemClock.elapsedRealtime(), canSeek = true,
    )
    private val bar get() = rule.onNodeWithContentDescription("Şarkının neresinde")

    @Test fun timeGoesOnOnlyWhilePlaying() {
        val at = song.positionAt
        assertEquals(50_000, song.positionAt(at + 10_000))
        assertEquals(60_000, song.copy(speed = 1f).positionAt(at + 10_000))
        assertEquals(65_000, song.copy(speed = 1.5f).positionAt(at + 10_000))
        assertEquals(200_000, song.copy(speed = 1f).positionAt(at + 900_000))
        assertEquals(listOf("0:00", "3:45", "1:02:05"), listOf(0L, 225_000L, 3_725_000L).map(::songTime))
    }

    @Test fun aTapAndADragOnTheLockScreenGoElsewhereInTheSong() {
        val sought = mutableListOf<Long>()
        val model = LockScreenModel(LauncherSettings(), false, NotificationsState(connected = true), song, emptyMap(), torchAvailable = false, torchOn = false, preview = false)
        lateinit var view: android.view.View
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            LockScreen(model, {}, {}, {}, {}, {}, {}, {}, {}, {}, onSeek = { sought += it })
        }
        rule.onNodeWithText("0:50").assertIsDisplayed()
        rule.onNodeWithText("3:20").assertIsDisplayed()
        rule.onNodeWithText("Âşık Veysel").assertIsDisplayed()
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("song.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bar.performTouchInput { down(center); up() }
        rule.waitForIdle()
        assertEquals(100_000f, sought.single().toFloat(), 1_000f)
        bar.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width / 40f, 0f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(150_000f, sought.last().toFloat(), 1_000f)
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(0.1f) }
        assertEquals(20_000f, sought.last().toFloat(), 1f)
        assertEquals(3, sought.size)
    }

    @Test fun radioAndLowCardsHaveNoBar() {
        var media by mutableStateOf(song.copy(duration = 0))
        var height by mutableStateOf(170.dp)
        rule.setContent { Column { MediaGlassCard(media, true, {}, {}, {}, {}, Modifier.size(340.dp, height)) } }
        fun bars(count: Int) = rule.onAllNodesWithContentDescription("Şarkının neresinde").assertCountEquals(count)
        bars(0)
        media = song
        bars(1)
        height = 100.dp
        bars(0)
    }
}
