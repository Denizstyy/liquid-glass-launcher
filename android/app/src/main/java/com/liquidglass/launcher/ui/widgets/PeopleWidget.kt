package com.liquidglass.launcher.ui.widgets

import androidx.compose.ui.platform.LocalDensity
import com.liquidglass.launcher.model.BuiltInWidgetType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.model.People
import com.liquidglass.launcher.model.Person
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** What a tap on someone does, and on the place for one more in the widget of that id. */
class PeopleActions(val onCall: (Person) -> Unit = {}, val onAdd: (id: String) -> Unit = {})

val LocalPeopleActions = staticCompositionLocalOf { PeopleActions() }

private val COLOURS = listOf(0xFF3478F6, 0xFFC2410C, 0xFF7E57C2, 0xFF2E7D32, 0xFFB0326B, 0xFF00798C).map { Color(it) }

/** The people called most, chosen by hand. The dialer opens with the number; the call is the user's to make. */
@Composable
internal fun PeopleWidget(id: String, text: String, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val actions = LocalPeopleActions.current
    val works = LocalControlsWork.current
    val people = remember(text) { People.parse(text) }
    // Each person is a button of their own, so the widget itself has to be named.
    GlassSurface(modifier = modifier.semantics { contentDescription = BuiltInWidgetType.PEOPLE.displayName }, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            val columns = (maxWidth / 68.dp).toInt().coerceIn(1, 4)
            val room = (maxHeight / 72.dp).toInt().coerceIn(1, 2)
            val shown = people.take(columns * room)
            // The place for one more stands behind the last while there is some.
            val places = if (shown.size < columns * room && people.size < People.MAX) shown + null else shown
            val rows = places.chunked(columns)
            val place = maxHeight / rows.size
            val name = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.fontSize.toDp() } * 1.5f + 6.dp
            val face = minOf(maxWidth / columns - 14.dp, place - maxOf(26.dp, name)).coerceIn(28.dp, 54.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { person ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(face)
                                        .pressBounce(0.88f)
                                        .clip(CircleShape)
                                        .background(if (person == null) style.content.copy(alpha = 0.14f) else COLOURS[Math.floorMod(person.name.hashCode(), COLOURS.size)])
                                        .semantics { contentDescription = if (person == null) "Kişi ekle" else "${person.name}, ara" }
                                        .glassTapTarget { if (works) if (person == null) actions.onAdd(id) else actions.onCall(person) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val initials = person?.initials.orEmpty()
                                    if (initials.isEmpty()) {
                                        GlassGlyph(if (person == null) Glyph.Plus else Glyph.Phone, if (person == null) style.content else Color.White, size = face * 0.36f)
                                    } else {
                                        Text(initials, color = Color.White, fontSize = (face.value * 0.36f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
                                    }
                                }
                                Text(
                                    person?.name?.substringBefore(' ') ?: "Ekle",
                                    color = if (person == null) style.secondaryContent else style.content,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp).clearAndSetSemantics { },
                                )
                            }
                        }
                        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
