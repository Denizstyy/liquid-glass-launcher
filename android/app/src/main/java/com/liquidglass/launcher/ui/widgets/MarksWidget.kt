package com.liquidglass.launcher.ui.widgets

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.Marks
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Each course with the average of its marks, and what a mark still to come has to be. */
@Composable
internal fun MarksWidget(text: String, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val marks = remember(text) { Marks.parse(text) }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (marks.courses.isEmpty()) {
                Text("Ders notlarını yazmak için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            val font = LocalDensity.current.fontScale
            val row = maxOf(24.dp, with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() } * 1.5f)
            val top = headingHeight()
            val heading = maxHeight >= row * 2 + top
            val room = ((maxHeight - if (heading) top else 0.dp) / row).toInt().coerceAtLeast(1)
            val wide = maxWidth >= 210.dp * font
            val narrow = maxWidth < 130.dp * font
            Column(Modifier.fillMaxSize()) {
                if (heading) {
                    val hidden = marks.courses.size - room
                    Text(
                        (marks.average?.let { (if (narrow) "Ort. " else "Ortalama ") + Marks.written(it) } ?: "Ortalama") + if (hidden > 0 && wide) " · $hidden ders daha" else "",
                        color = style.accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.height(top),
                    )
                }
                marks.courses.take(room).forEach { course ->
                    Row(Modifier.fillMaxWidth().height(row).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                        Text(course.name, color = style.content, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        val needed = course.needed(marks.target)
                        val average = course.average
                        // A small one says what is still to be done rather than what is.
                        if (needed != null) {
                            Text(
                                Marks.wanted(needed),
                                color = if (needed > 100) GlassColors.SystemRed else if (needed <= 0) GlassColors.SystemGreen else style.secondaryContent,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        if (average != null && (wide || needed == null)) {
                            Text(
                                Marks.written(average),
                                color = if (average < marks.target) GlassColors.SystemRed else style.content,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
