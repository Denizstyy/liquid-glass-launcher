package com.liquidglass.launcher

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.ui.components.CellFit
import com.liquidglass.launcher.ui.components.fitCell
import com.liquidglass.launcher.ui.orientationFor
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Small, wide and turned screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenFitTest : LauncherFlows() {

    @Test
    fun iconsKeepTheirSizeWhereTheyFit() {
        assertEquals(CellFit(60.dp, true), fitCell(91.dp, 106.dp, 60.dp, 16.dp, wantLabel = true))
        assertEquals(CellFit(60.dp, false), fitCell(91.dp, 106.dp, 60.dp, 16.dp, wantLabel = false))
    }

    @Test
    fun anIconMakesRoomForItsLabelInALowCell() {
        assertEquals(CellFit(46.dp, true), fitCell(73.dp, 67.dp, 60.dp, 16.dp, wantLabel = true))
    }

    @Test
    fun aCellTooLowForBothShowsTheIconAlone() {
        assertEquals(CellFit(35.dp, false), fitCell(200.dp, 39.dp, 60.dp, 16.dp, wantLabel = true))
        // Large text takes more of the cell.
        assertEquals(CellFit(60.dp, false), fitCell(91.dp, 70.dp, 60.dp, 32.dp, wantLabel = true))
    }

    @Test
    fun aPhoneStaysUprightUnlessAskedToTurn() {
        val phone = Configuration().apply { smallestScreenWidthDp = 393 }
        val tablet = Configuration().apply { smallestScreenWidthDp = 800 }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationFor(phone, autoRotate = false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientationFor(phone, autoRotate = true))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientationFor(tablet, autoRotate = false))
    }

    private fun orientation(): Int {
        var value = 0
        scenario.onActivity { value = it.requestedOrientation }
        return value
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp-420dpi")
    fun theSettingTurnsTheHomeScreenAtOnce() = launcher {
        waitFor("the phone stays upright") { orientation() == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        vm.updateSettings { it.copy(autoRotate = true) }
        waitFor("the screen may turn") { orientation() == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}
