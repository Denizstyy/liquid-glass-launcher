package com.liquidglass.launcher.data.search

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

        private fun lines(widget: HomeItem.BuiltInWidget): List<HomeNote> = when (widget.type) {
            BuiltInWidgetType.NOTE -> widget.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { HomeNote(widget.id, it, "Not") }
            BuiltInWidgetType.TODO -> TodoList.parse(widget.text).map { HomeNote(widget.id, it.text, if (it.done) "Bitti" else "Yapılacaklar") }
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
