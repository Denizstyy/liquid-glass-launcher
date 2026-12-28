package com.liquidglass.launcher

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithContentDescription
import com.liquidglass.launcher.model.BuiltInWidgetType
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a screen reader calls the widgets. */
@RunWith(RobolectricTestRunner::class)
class WidgetNamesTest : LauncherFlows() {
    private val nameless = SemanticsMatcher("a button without a name") {
        it.config.getOrNull(SemanticsActions.OnClick) != null &&
            it.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() && it.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty()
    }

    @Test fun everyWidgetHasAName() = launcher {
        val without = BuiltInWidgetType.entries.filter { type ->
            vm.resetLayout()
            settle()
            vm.addBuiltInWidget(type, 2, 2)
            vm.dismissOverlay()
            settle()
            rule.onAllNodes(nameless).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(emptyList<BuiltInWidgetType>(), without)
    }

    @Test fun aWidgetIsRemovedByItsName() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.TIMERS, 2, 2)
        vm.enterJiggle()
        settle()
        rule.onNodeWithContentDescription("${BuiltInWidgetType.TIMERS.displayName}: kaldır").assertExists()
    }
}
