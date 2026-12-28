package com.liquidglass.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.util.ReflectionHelpers

/** Other apps' widgets get the touches meant for them. */
@RunWith(RobolectricTestRunner::class)
class WidgetTouchTest : LauncherFlows() {

    private var at = Offset.Zero

    private fun hostViews(view: View): List<AppWidgetHostView> =
        if (view is AppWidgetHostView) listOf(view) else (view as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { hostViews(g.getChildAt(it)) } }.orEmpty()

    /** A widget of another app filled with [content], and what is done at its middle. */
    private fun withWidget(content: (Context) -> View, touch: TouchInjectionScope.(Offset) -> Unit) {
        val component = ComponentName("com.example.notes", "com.example.notes.W")
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        manager.addInstalledProvider(AppWidgetProviderInfo().apply { provider = component; minWidth = 300; minHeight = 200 })
        manager.setAllowedToBindAppWidgets(true)
        val host = ReflectionHelpers.getField<AppWidgetHost>(app.container.widgetHostManager, "host")
        Shadow.extract<ShadowAppWidgetHost>(host).setAppWidgetIdToAllocate(5)
        val id = app.container.widgetHostManager.bindSilently(component)!!
        vm.onAndroidWidgetReady(id, component, 4, 2, 0)
        waitFor("the widget") { vm.uiState.value.layout.pages.flatMap { it.items }.any { it is HomeItem.AndroidWidget } }
        settle()
        scenario.onActivity { activity ->
            val view = hostViews(activity.window.decorView).single()
            view.addView(content(activity), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val spot = IntArray(2).also(view::getLocationInWindow)
            at = Offset(spot[0] + view.width / 2f, spot[1] + view.height / 2f)
        }
        settle()
        rule.onRoot().performTouchInput { touch(at) }
        settle()
    }

    private fun TouchInjectionScope.pull(from: Offset, by: Float) {
        down(from)
        repeat(60) { moveBy(Offset(0f, by / 60)) }
        up()
    }

    @Test fun aButtonInAWidgetIsPressed() = launcher {
        var pressed = 0
        withWidget({ View(it).apply { setOnClickListener { pressed++ } } }) { down(it); advanceEventTime(50); up() }
        assertEquals(1, pressed)
    }

    @Test fun aListInAWidgetIsScrolled() = launcher {
        lateinit var list: ScrollView
        withWidget({ context ->
            ScrollView(context).apply { addView(View(context).apply { minimumHeight = 4000 }) }.also { list = it }
        }) { pull(it, -300f) }
        assertTrue("scrolled to ${list.scrollY}", list.scrollY > 100)
        page(1, of = 2).assertExists()
        val here = list.scrollY
        rule.onRoot().performTouchInput { pull(at, 200f) }
        settle()
        assertTrue("and back to ${list.scrollY}", list.scrollY < here)
        assertEquals("search stays closed", Overlay.None, vm.uiState.value.overlay)
    }

    @Test fun aWidgetWithNothingToScrollLeavesThePullToSearch() = launcher {
        withWidget({ View(it).apply { setOnClickListener { } } }) { pull(it, 500f) }
        assertEquals(Overlay.Search, vm.uiState.value.overlay)
    }
}
