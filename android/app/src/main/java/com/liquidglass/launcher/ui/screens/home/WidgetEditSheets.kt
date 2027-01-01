package com.liquidglass.launcher.ui.screens.home

import com.liquidglass.launcher.ui.components.GlassSegmentedControl
import com.liquidglass.launcher.model.LessonReminders
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.style.TextOverflow
import com.liquidglass.launcher.model.Person
import com.liquidglass.launcher.model.People
import com.liquidglass.launcher.model.Habits
import com.liquidglass.launcher.ui.components.GlassSwitchRow
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import java.time.DayOfWeek
import com.liquidglass.launcher.model.Timetable
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.liquidglass.launcher.model.TodoList
import com.liquidglass.launcher.model.BuiltInWidgetType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.TurkishLocale
import com.liquidglass.launcher.ui.widgets.monthWeeks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Hands on what is typed after a short pause, and at once when the sheet goes, however it is closed. */
@Composable
internal fun KeepTyped(state: TextFieldState, onChange: (String) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collectLatest {
            delay(SAVE_AFTER_MS)
            latest(it)
        }
    }
    DisposableEffect(state) { onDispose { latest(state.text.toString()) } }
}

private const val SAVE_AFTER_MS = 600L

@Composable
fun NoteSheet(widget: HomeItem.BuiltInWidget, onChange: (String) -> Unit, onDismiss: () -> Unit, reminds: Boolean = false, onRemind: (Boolean) -> Unit = {}, onShare: (String) -> Unit = {}) {
    val style = LocalGlassStyle.current
    val text = rememberTextFieldState(widget.text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(widget.id) { focus.requestFocus() }
    KeepTyped(text, onChange)
    GlassAlert(onDismiss) {
        val list = widget.type == BuiltInWidgetType.TODO
        Text(if (list) "Yapılacaklar" else "Not", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        if (list) Text("Her satıra bir iş yaz; bitince ana ekranda dokun. Günü de olabilir: “Fizik ödevi 15 ocak”", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
        BasicTextField(
            state = text,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 5, maxHeightInLines = 10),
            inputTransformation = InputTransformation.maxLengthTrim(HomeItem.BuiltInWidget.MAX_NOTE),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
            cursorBrush = SolidColor(style.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(style.content.copy(alpha = 0.10f))
                .padding(14.dp)
                .focusRequester(focus)
                .semantics { contentDescription = if (list) "Yapılacaklar listesi" else "Notun metni" },
        )
        if (list) {
            // For the line that is being written.
            val today = remember { LocalDate.now() }
            // Large letters need a second line of buttons.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Bugün" to 0L, "Yarın" to 1L, "Haftaya" to 7L).forEach { (name, days) ->
                    GlassPillButton(
                        onClick = {
                            val (new, end) = TodoList.withDue(text.text.toString(), text.selection.end, today.plusDays(days), today)
                            if (new.length <= HomeItem.BuiltInWidget.MAX_NOTE) {
                                text.edit {
                                    replace(0, length, new)
                                    selection = TextRange(end)
                                }
                            }
                        },
                        text = name,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (list) GlassSwitchRow("Yarını hatırlat", reminds, onRemind, subtitle = "Günü yarın olanlar akşam 19.00'da bildirilir")
        if (list && TodoList.DONE.trim() in text.text) {
            GlassPillButton(onClick = { text.setTextAndPlaceCursorAtEnd(TodoList.withoutDone(text.text.toString())) }, text = "Bitenleri sil", modifier = Modifier.fillMaxWidth())
        }
        DoneRow(onDismiss, text.text.toString(), onShare)
    }
}

/** The way out of a sheet, beside one for its [text] while there is any. */
@Composable
private fun DoneRow(onDone: () -> Unit, text: String, onShare: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (text.isNotBlank()) GlassPillButton(onClick = { onShare(text.trim()) }, text = "Paylaş", modifier = Modifier.weight(1f))
        GlassPillButton(onClick = onDone, text = "Bitti", accent = true, modifier = Modifier.weight(1f))
    }
}

@Composable
fun HabitsSheet(widget: HomeItem.BuiltInWidget, onChange: (String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    // Days stay with their habit while its name is written anew, also when it was empty for a moment.
    val before = remember(widget.id) { widget.text }
    val text = rememberTextFieldState(Habits.names(before))
    val focus = remember { FocusRequester() }
    LaunchedEffect(widget.id) { focus.requestFocus() }
    KeepTyped(text) { onChange(Habits.named(before, it)) }
    GlassAlert(onDismiss) {
        Text("Alışkanlıklar", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text("Her satıra bir tane, en çok ${Habits.MAX}. Yaptıkça ana ekranda dokun.", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
        BasicTextField(
            state = text,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = Habits.MAX),
            inputTransformation = InputTransformation.maxLengthTrim(Habits.MAX * (Habits.MAX_NAME + 1)),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
            cursorBrush = SolidColor(style.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(style.content.copy(alpha = 0.10f))
                .padding(14.dp)
                .focusRequester(focus)
                .semantics { contentDescription = "Alışkanlıkların" },
            decorator = { inner ->
                Box {
                    if (text.text.isEmpty()) Text("Kitap oku\nSu iç", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent)
                    inner()
                }
            },
        )
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun MarksSheet(widget: HomeItem.BuiltInWidget, onChange: (String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val text = rememberTextFieldState(widget.text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(widget.id) { focus.requestFocus() }
    KeepTyped(text, onChange)
    GlassAlert(onDismiss) {
        Text("Not Ortalaması", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(
            "Her satıra bir ders ve notları. Yüzdesi varsa 70x40, kredisi varsa (4), alacağın not için ? yaz. Geçme notun 50 değilse: hedef 60",
            style = MaterialTheme.typography.bodySmall,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        BasicTextField(
            state = text,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 5, maxHeightInLines = 9),
            inputTransformation = InputTransformation.maxLengthTrim(HomeItem.BuiltInWidget.MAX_NOTE),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
            cursorBrush = SolidColor(style.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(style.content.copy(alpha = 0.10f))
                .padding(14.dp)
                .focusRequester(focus)
                .semantics { contentDescription = "Dersler ve notlar" },
            decorator = { inner ->
                Box {
                    if (text.text.isEmpty()) Text("Matematik 85 90\nFizik (4) 70x40 85x60\nTarih 45x40 ?x60", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent)
                    inner()
                }
            },
        )
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun PeopleSheet(widget: HomeItem.BuiltInWidget, onRemove: (Person) -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val people = remember(widget.text) { People.parse(widget.text) }
    GlassAlert(onDismiss) {
        Text("Kişiler", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text("Numaralar kaydettiğin yedek dosyasına yazılmaz.", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
        people.forEach { person ->
            key(person.number) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(start = 6.dp, end = 10.dp)) {
                        Text(person.name, style = MaterialTheme.typography.bodyLarge, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (person.name != person.number) Text(person.number, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, maxLines = 1)
                    }
                    GlassPillButton(onClick = { onRemove(person) }, glyph = Glyph.Trash, contentDescription = "${person.name}: kaldır")
                }
            }
        }
        if (people.size < People.MAX) GlassPillButton(onClick = onAdd, text = "Kişi ekle", glyph = Glyph.Plus, modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

/** A week, a day at a time. What is typed for a day is kept when another is chosen. */
@Composable
fun TimetableSheet(
    widget: HomeItem.BuiltInWidget,
    onChange: (DayOfWeek, String) -> Unit,
    onDismiss: () -> Unit,
    reminders: LessonReminders = LessonReminders.OFF,
    onReminders: (LessonReminders) -> Unit = {},
    onShare: (String) -> Unit = {},
) {
    val style = LocalGlassStyle.current
    var day by rememberSaveable { mutableStateOf(LocalDate.now().dayOfWeek) }
    GlassAlert(onDismiss) {
        Text("Ders Programı", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text("Her satıra saatini ve dersi yaz", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { d ->
                val name = remember(d) { d.getDisplayName(java.time.format.TextStyle.FULL, TurkishLocale) }
                Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(if (d == day) style.accent else style.content.copy(alpha = 0.10f))
                            .semantics {
                                contentDescription = name
                                selected = d == day
                            }
                            .glassTapTarget { day = d },
                        contentAlignment = Alignment.Center,
                    ) { Text(DAY_LETTERS[d.value - 1], style = MaterialTheme.typography.labelMedium, color = if (d == day) Color.White else style.content, maxLines = 1, softWrap = false) }
                }
            }
        }
        key(day) {
            val chosen = day
            val text = remember { TextFieldState(Timetable.textOf(widget.text, chosen)) }
            KeepTyped(text) { onChange(chosen, it) }
            BasicTextField(
                state = text,
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 5, maxHeightInLines = 9),
                inputTransformation = InputTransformation.maxLengthTrim(Timetable.MAX_DAY),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
                cursorBrush = SolidColor(style.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(style.content.copy(alpha = 0.10f))
                    .padding(14.dp)
                    .semantics { contentDescription = "Günün dersleri" },
                decorator = { inner ->
                    Box {
                        if (text.text.isEmpty()) Text("08.30 Matematik\n09.20-10.00 Fizik", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent)
                        inner()
                    }
                },
            )
        }
        Text("Ders öncesi hatırlat", style = MaterialTheme.typography.bodyLarge, color = style.content)
        val choices = LessonReminders.entries
        GlassSegmentedControl(options = choices.map { it.displayName }, selectedIndex = choices.indexOf(reminders), onSelect = { onReminders(choices[it]) })
        if (reminders != LessonReminders.OFF) {
            Text("Saati yazılı derslerden 5-15 dakika önce bildirim gelir", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
        }
        DoneRow(onDismiss, Timetable.written(widget.text), onShare)
    }
}

internal val DAY_LETTERS = listOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz")

private val MONTH = DateTimeFormatter.ofPattern("LLLL yyyy", TurkishLocale)
private val SPOKEN_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", TurkishLocale)

@Composable
fun CountdownSheet(widget: HomeItem.BuiltInWidget, onTitle: (String) -> Unit, onDay: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val title = rememberTextFieldState(widget.text)
    KeepTyped(title, onTitle)
    val today = remember { LocalDate.now() }
    val chosen = widget.day?.let(LocalDate::ofEpochDay)
    var month by remember { mutableStateOf((chosen ?: today).withDayOfMonth(1)) }
    GlassAlert(onDismiss) {
        Text("Geri sayım", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        BasicTextField(
            state = title,
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation.maxLengthTrim(HomeItem.BuiltInWidget.MAX_TITLE),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(style.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(style.content.copy(alpha = 0.10f))
                .padding(14.dp)
                .semantics { contentDescription = "Neye kaldığı" },
            decorator = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (title.text.isEmpty()) Text("Neye? (sınav, tatil…)", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent)
                    inner()
                }
            },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlassPillButton(onClick = { month = month.minusMonths(1) }, glyph = Glyph.Left, contentDescription = "Önceki ay")
            Text(
                month.format(MONTH).replaceFirstChar { it.titlecase(TurkishLocale) },
                style = MaterialTheme.typography.titleSmall,
                color = style.content,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            GlassPillButton(onClick = { month = month.plusMonths(1) }, glyph = Glyph.Right, contentDescription = "Sonraki ay")
        }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                DAY_LETTERS.forEach {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = style.secondaryContent, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            monthWeeks(month).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { number ->
                        val day = number?.let(month::withDayOfMonth)
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val isChosen = day == chosen
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(if (isChosen) style.accent else if (day == today) style.content.copy(alpha = 0.14f) else Color.Transparent)
                                        .semantics {
                                            contentDescription = day.format(SPOKEN_DAY)
                                            selected = isChosen
                                        }
                                        .glassTapTarget { onDay(day) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("$number", style = MaterialTheme.typography.bodyMedium, color = if (isChosen) Color.White else style.content)
                                }
                            }
                        }
                    }
                }
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}
