package com.liquidglass.launcher.data.search

import com.liquidglass.launcher.model.Cards
import com.liquidglass.launcher.model.Person
import com.liquidglass.launcher.model.People
import com.liquidglass.launcher.data.apps.AppSearchEngine
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.model.TodoList
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** A line written in one of the widgets on the home screen, found by search. [place] says where it stands. */
data class HomeNote(val widgetId: String, val text: String, val place: String) {
    companion object {
        private const val MAX = 4
        private const val MIN_LETTERS = 3
        private val turkish = Locale.forLanguageTag("tr-TR")
        private val BREAKS = Regex("[^\\p{L}\\p{N}]+")

        private fun words(text: String) = AppSearchEngine.normalize(text).split(BREAKS).filter { it.isNotEmpty() }

        /** The lines with a word for each word typed. */
        fun search(query: String, widgets: List<HomeItem>): List<HomeNote> {
            val typed = words(query)
            if (typed.sumOf { it.length } < MIN_LETTERS) return emptyList()
            return widgets.asSequence().filterIsInstance<HomeItem.BuiltInWidget>().flatMap(::lines)
                .filter { note -> words(note.text).let { found -> typed.all { t -> found.any { it.startsWith(t) } } } }
                .take(MAX).toList()
        }

        /** The people of the widgets with a name for each word typed. */
        fun people(query: String, widgets: List<HomeItem>): List<Person> {
            val typed = words(query)
            if (typed.sumOf { it.length } < 2) return emptyList()
            return widgets.filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.PEOPLE }.flatMap { People.parse(it.text) }
                .filter { person -> words(person.name).let { names -> typed.all { t -> names.any { it.startsWith(t) } } } }
                .distinctBy { it.number }.take(MAX)
        }

        /** Whoever is meant by "annemi" or "Ali'yi": the whole word before its beginning, that before a word with an ending. */
        fun called(who: String, widgets: List<HomeItem>): List<Person> {
            val said = words(who.substringBefore('\'').substringBefore('’'))
            if (said.isEmpty()) return emptyList()
            val people = widgets.filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.PEOPLE }.flatMap { People.parse(it.text) }.distinctBy { it.number }
            val ways = listOf<(String, String) -> Boolean>(
                { s, name -> s == name },
                { s, name -> name.startsWith(s) },
                { s, name -> name.length >= 3 && s.startsWith(name) && s.length - name.length <= 3 },
            )
            return ways.firstNotNullOfOrNull { fits -> people.filter { person -> words(person.name).let { names -> said.all { s -> names.any { fits(s, it) } } } }.ifEmpty { null } }.orEmpty()
        }

        private fun lines(widget: HomeItem.BuiltInWidget): List<HomeNote> = when (widget.type) {
            BuiltInWidgetType.NOTE -> widget.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { HomeNote(widget.id, it, "Not") }
            BuiltInWidgetType.TODO -> TodoList.parse(widget.text).map { HomeNote(widget.id, it.text, if (it.done) "Bitti" else "Yapılacaklar") }
            BuiltInWidgetType.CARDS -> Cards.parse(widget.text).map { HomeNote(widget.id, "${it.question} = ${it.answer}", "Kelime Kartları") }
            BuiltInWidgetType.MARKS -> widget.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { HomeNote(widget.id, it, "Not Ortalaması") }
            BuiltInWidgetType.COUNTDOWN -> listOf(HomeNote(widget.id, widget.text, "Geri sayım")).filter { it.text.isNotBlank() }
            BuiltInWidgetType.TIMETABLE -> DayOfWeek.entries.flatMap { day ->
                Timetable.lessons(widget.text, day).map { lesson ->
                    HomeNote(widget.id, listOfNotNull(lesson.start?.let(Timetable::clock), lesson.name).joinToString(" "), day.getDisplayName(TextStyle.FULL, turkish))
                }
            }
            else -> emptyList()
        }
    }
}
