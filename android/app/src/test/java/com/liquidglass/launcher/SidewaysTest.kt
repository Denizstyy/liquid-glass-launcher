package com.liquidglass.launcher

import androidx.compose.ui.test.onNodeWithText
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** An ordinary phone held sideways, for those who let it turn. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w800dp-h360dp-land-320dpi")
class SidewaysTest : LauncherFlows() {
    @Test fun theClockHasRoomForItsDate() = launcher {
        rule.onNodeWithText(LocalDate.now().year.toString(), substring = true).assertExists()
    }
}
