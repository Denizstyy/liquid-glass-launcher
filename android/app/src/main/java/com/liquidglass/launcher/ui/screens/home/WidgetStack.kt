package com.liquidglass.launcher.ui.screens.home

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.widgets.LauncherWidgetHostManager
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.LocalWidgetHost
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The launcher's own widgets that open a sheet of their own. */
private val SET_UP_BY_TAP = setOf(BuiltInWidgetType.NOTE, BuiltInWidgetType.TODO, BuiltInWidgetType.PEOPLE, BuiltInWidgetType.HABITS, BuiltInWidgetType.TIMETABLE, BuiltInWidgetType.MARKS, BuiltInWidgetType.CARDS, BuiltInWidgetType.COUNTDOWN, BuiltInWidgetType.PHOTO, BuiltInWidgetType.WORLD_CLOCK)

/** There is something to set up in a single widget; [info] is what Android knows about an app's. */
fun hasSetup(widget: HomeItem, info: AppWidgetProviderInfo?, host: LauncherWidgetHostManager): Boolean =
    if (widget is HomeItem.BuiltInWidget) widget.type in SET_UP_BY_TAP else info != null && host.canConfigureAgain(info)

/** The widgets of a [stack], one at a time; dots at the side tell which. [onShown] hears of the one swiped to. */
@Composable
fun WidgetStackView(stack: HomeItem.WidgetStack, swipes: Boolean, onShown: (Int) -> Unit, content: @Composable (HomeItem) -> Unit) {
    val widgets = stack.widgets
    val pager = rememberPagerState(stack.shown.coerceIn(0, (widgets.size - 1).coerceAtLeast(0))) { widgets.size }
    val scope = rememberCoroutineScope()
    val currentShown by rememberUpdatedState(onShown)
    LaunchedEffect(pager, stack.shown, widgets.size) {
        if (!pager.isScrollInProgress && pager.currentPage != stack.shown && stack.shown in widgets.indices) pager.scrollToPage(stack.shown)
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { currentShown(it) } }
    fun step(by: Int): Boolean {
        val to = pager.currentPage + by
        if (to !in widgets.indices) return false
        scope.launch { pager.animateScrollToPage(to) }
        return true
    }
    Box(
        Modifier.fillMaxSize().semantics {
            customActions = listOf(
                CustomAccessibilityAction("Sonraki widget") { step(1) },
                CustomAccessibilityAction("Önceki widget") { step(-1) },
            )
        },
    ) {
        // The neighbours stay alive, so that an app's widget is there at once when swiped to.
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            userScrollEnabled = swipes,
            key = { widgets.getOrNull(it)?.id ?: it },
        ) { index -> widgets.getOrNull(index)?.let { content(it) } }
        StackDots(widgets.size) { pager.currentPage + pager.currentPageOffsetFraction }
    }
}

/** [position] is read while drawing only. */
@Composable
private fun BoxScope.StackDots(count: Int, position: () -> Float) {
    Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 11.dp).size(5.dp, (count * 9).dp)) {
        val step = size.height / count
        repeat(count) { i ->
            val near = (1f - abs(position() - i)).coerceIn(0f, 1f)
            val at = Offset(size.width / 2, step * (i + 0.5f))
            drawCircle(Color.Black.copy(alpha = 0.25f), 2.5.dp.toPx(), at)
            drawCircle(Color.White.copy(alpha = 0.45f + 0.55f * near), 2.dp.toPx(), at)
        }
    }
}

/** What is in a stack, in the order it is swiped through. */
@Composable
fun WidgetStackSheet(
    stack: HomeItem.WidgetStack,
    onMove: (HomeItem, Int) -> Unit,
    onSetUp: (HomeItem) -> Unit,
    onTakeOut: (HomeItem) -> Unit,
    onRemove: (HomeItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    val host = LocalWidgetHost.current
    GlassAlert(onDismiss) {
        Text("Widget yığını", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(
            "Ana ekranda yukarı aşağı kaydırınca bu sırayla değişirler.",
            style = MaterialTheme.typography.bodyMedium,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        stack.widgets.forEachIndexed { index, widget ->
            val info = remember(widget.id) { (widget as? HomeItem.AndroidWidget)?.let { host.providerInfo(it.appWidgetId) } }
            val name = remember(widget.id) { widgetName(widget, host) }
            Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (index > 0) TextAction("Yukarı", name) { onMove(widget, -1) }
                    if (hasSetup(widget, info, host)) TextAction("Ayarla", name) { onSetUp(widget) }
                    TextAction("Ayır", name) { onTakeOut(widget) }
                    TextAction("Kaldır", name) { onRemove(widget) }
                }
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

private fun widgetName(widget: HomeItem, host: LauncherWidgetHostManager): String = when (widget) {
    is HomeItem.BuiltInWidget -> widget.type.displayName
    is HomeItem.AndroidWidget -> ComponentName.unflattenFromString(widget.provider)?.let(host::appLabel) ?: "Widget"
    else -> "Widget"
}

@Composable
private fun TextAction(text: String, of: String, onClick: () -> Unit) {
    Box(
        Modifier.height(44.dp).semantics { contentDescription = "$of: $text" }.glassTapTarget(onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = LocalGlassStyle.current.accent)
    }
}
