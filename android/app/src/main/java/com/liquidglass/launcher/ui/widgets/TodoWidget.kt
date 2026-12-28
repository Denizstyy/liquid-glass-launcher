package com.liquidglass.launcher.ui.widgets

import androidx.compose.ui.unit.Dp
import java.time.ZoneId
import java.time.LocalDate
import java.time.Instant
import com.liquidglass.launcher.ui.theme.GlassColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.TodoList
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Changes the text of one of the launcher's own widgets, by its id. */
val LocalWidgetText = staticCompositionLocalOf<(id: String, text: String) -> Unit> { { _, _ -> } }

/** Things to do: a tap on one ticks it off, one anywhere else opens the list. What is left comes first. */
@Composable
internal fun TodoWidget(id: String, text: String, modifier: Modifier) {
    val now = rememberWallClock()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate() }
    TodoCard(id, text, today, modifier)
}

/** The line above the rows of a widget grows with the font size too. */
@Composable
internal fun headingHeight(): Dp = maxOf(24.dp, with(LocalDensity.current) { MaterialTheme.typography.labelLarge.fontSize.toDp() } * 1.5f)

@Composable
internal fun TodoCard(id: String, text: String, today: LocalDate, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val change = LocalWidgetText.current
    val todos = remember(text, today) { TodoList.ordered(TodoList.parse(text), today) }
    val left = todos.count { !it.done }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (todos.isEmpty()) {
                Text("Yapılacakları yazmak için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            // Rows grow with the font size, and always leave room for a finger.
            val row = maxOf(32.dp, with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() } * 1.4f + 8.dp)
            val top = headingHeight()
            val heading = maxHeight >= row * 3
            // Beside large letters the name needs all of a small widget; its colour then tells that it is due.
            val narrow = maxWidth < 120.dp * LocalDensity.current.fontScale
            val room = ((maxHeight - if (heading) top else 0.dp) / row).toInt().coerceAtLeast(1)
            Column(Modifier.fillMaxSize()) {
                if (heading) {
                    val hidden = todos.size - room
                    Text(
                        (if (left == 0) "Hepsi bitti" else "$left iş kaldı") + if (hidden > 0 && !narrow) " · $hidden tane daha" else "",
                        color = style.accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.height(top),
                    )
                }
                todos.take(room).forEach { todo ->
                    val (name, day) = remember(todo.text, today) { TodoList.due(todo.text, today) }
                    val dueColor = when {
                        day == null || day > today.plusDays(1) -> style.secondaryContent
                        day < today -> GlassColors.SystemRed
                        else -> GlassColors.SystemOrange
                    }
                    val soon = day != null && day <= today.plusDays(1)
                    Row(
                        // As wide as its words: beside them the widget is tapped, which opens the list.
                        Modifier
                            .height(row)
                            .semantics { toggleableState = if (todo.done) ToggleableState.On else ToggleableState.Off }
                            .glassTapTarget { change(id, TodoList.toggled(text, todo.index)) }
                            .semantics { role = Role.Checkbox },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(20.dp).clip(CircleShape).then(
                                if (todo.done) Modifier.background(style.accent) else Modifier.border(1.5.dp, style.secondaryContent, CircleShape),
                            ),
                            contentAlignment = Alignment.Center,
                        ) { if (todo.done) GlassGlyph(Glyph.Check, Color.White, size = 11.dp) }
                        Text(
                            name,
                            color = if (todo.done) style.secondaryContent else if (narrow && soon) dueColor else style.content,
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (todo.done) TextDecoration.LineThrough else null,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(start = 10.dp, end = 6.dp),
                        )
                        if (day != null && !todo.done && !narrow) {
                            Text(
                                TodoList.until(day, today),
                                color = dueColor,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
