package com.liquidglass.launcher.ai

import com.liquidglass.launcher.model.Marks
import com.liquidglass.launcher.model.Habits
import com.liquidglass.launcher.model.FocusMode
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.Lesson
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.model.TodoList
import com.liquidglass.tini.Words
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.TextStyle

/** What Tini knows from the lists on the home screen: the lessons and the things to do. */
object HomeLists {
    /** [text] is to be said; [added] goes to the end of the to-do list [listId], or [habit] of the habits [listId] is done for today. */
    data class Answer(val text: String, val listId: String? = null, val added: String? = null, val habit: Int? = null)

    private const val LIST = "yap[ıi]lacak\\p{L}*(?: listes\\p{L}*)?"
    private const val PLEASE = "^(?:(?:tini|lütfen|lutfen)[, ]+)*"
    private val ADD = listOf(
        Regex("$PLEASE$LIST\\s+ekle\\p{L}*\\s*[:,-]?\\s+(.+)$", RegexOption.IGNORE_CASE),
        Regex("$PLEASE(?:$LIST|listeme|listeye)\\s*[:,]?\\s+(.+?)\\s+(?:ekle|yaz)\\p{L}*(?:\\s+m[ıi]s[ıi]n)?[?.! ]*$", RegexOption.IGNORE_CASE),
        Regex("$PLEASE(.+?)\\s+(?:$LIST|listeme|listeye)\\s+(?:ekle|yaz)\\p{L}*(?:\\s+m[ıi]s[ıi]n)?[?.! ]*$", RegexOption.IGNORE_CASE),
    )
    private val ASKS_LIST = Regex("^(?:tini )?(?:bugun )?(?:yapilacak(?:lar|larim|larimi|lari)?(?: listem?| listemi| listesi| listesini)?(?: ne(?:ler)?(?: var)?| oku| goster| soyle)?|(?:bugun )?ne(?:ler)? yapmam (?:lazim|gerek\\w*)|ne(?:ler)? yapacaktim)$")

    private val ASKS_MARKS = Regex("^(?:tini )?((?:[a-z0-9]+ ){0,4}?)(?:genel |not )*ortalamam(?: ne| kac| nedir| nasil)?(?: oldu)?$")
    private val ASKS_HABITS = Regex("^(?:tini )?(?:bugun(?:ku)? )?aliskanlik(?:lar|larim|larimi|lari)?(?: (?:ne(?:ler)?(?: var| durumda)?|nasil(?: gidiyor)?|oku|goster|soyle|durumu))?$")
    private val HABIT_DONE = Regex("^(?:tini )?(?:bugun )?(.+?) (?:aliskanligi(?:ni|mi)? (?:yaptim|tamamladim|isaretle\\w*|tamamla)|aliskanligim tamam)$")

    private val FOCUS = Regex("^(?:(?:tini|lutfen) )*(?:odak|ders|calisma) modu(?:nu|na)? (ac|kapat|gec|baslat|bitir)\\w*(?: misin)?$")
    private val FOCUS_IN_LESSONS = Regex("^(?:(?:tini|lutfen) )*(?:ders(?:te|lerde|lerimde)|ders saatlerinde) odak modu(?:nu|na)? (?:ac|gec)\\w*(?: misin)?$")

    /** The focus mode that was asked for; null when [said] is about something else. */
    fun focusAsked(said: String): FocusMode? {
        val folded = Words.fold(said)
        if (FOCUS_IN_LESSONS.matches(folded)) return FocusMode.LESSONS
        return when (FOCUS.matchEntire(folded)?.groupValues?.get(1)) {
            null -> null
            "kapat", "bitir" -> FocusMode.OFF
            else -> FocusMode.ON
        }
    }

    private val DAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
    private val DAY = "bugun|yarin|(?:${DAYS.joinToString("|")})(?: gunu)?"
    private const val LESSONS = "ders(?:ler|lerim|lerimiz|im|imiz)?"
    private const val ASK = "ne(?:ler)?(?: var)?|var(?: mi)?|hangi(?:si|leri)?"
    private val ASKS_DAY = listOf(
        Regex("^(?:tini )?($DAY)? ?(?:hangi |ne )$LESSONS(?: var)?(?: ($DAY))?$"),
        Regex("^(?:tini )?($DAY)? ?$LESSONS (?:$ASK)(?: ($DAY))?$"),
        Regex("^(?:tini )?$LESSONS ($DAY) (?:$ASK)$"),
        Regex("^(?:tini )?($DAY)? ?ders program(?:i|im|imi|ini)?(?: ne(?: var)?| oku| goster| soyle| nedir| nasil)?$"),
        Regex("^(?:tini )?($DAY) (?:derslerim|dersim)$"),
    )
    private val ASKS_NOW = Regex(
        "^(?:tini )?(?:(?:bir )?(?:siradaki|sonraki) ders(?:im|imiz)?(?: ne| hangisi| kacta| ne zaman)?|(?:simdiki|su anki) ders(?:im|imiz)?(?: ne| hangisi)?|" +
            "(?:simdi|su an) (?:hangi |ne )?ders(?:im|imiz|teyim|teyiz)?(?: ne| var| hangisi)?|ders(?:im)? ne zaman (?:bit|basl)\\w*|(?:dersin )?(?:bitmesine|baslamasina) (?:ne kadar|kac dakika)(?: kaldi| var)?)$",
    )

    fun answer(said: String, widgets: List<HomeItem>, now: ZonedDateTime): Answer? {
        val folded = Words.fold(said)
        fun texts(type: BuiltInWidgetType) = widgets.filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == type }

        val new = ADD.firstNotNullOfOrNull { it.find(said.trim()) }?.groupValues?.get(1)?.trim()?.trim('"', '“', '”', '.')?.take(MAX_TODO)?.trim()
        if (!new.isNullOrEmpty() || ASKS_LIST.matches(folded)) {
            val list = texts(BuiltInWidgetType.TODO).firstOrNull() ?: return Answer("Ana ekranında Yapılacaklar widget'ı yok. Eklersen listeni okuyabilir, içine yazabilirim.")
            if (!new.isNullOrEmpty()) return Answer("Yapılacaklara ekledim: $new.", list.id, new)
            val today = now.toLocalDate()
            val left = TodoList.ordered(TodoList.parse(list.text), today).filterNot { it.done }.map { todo ->
                val (name, day) = TodoList.due(todo.text, today)
                if (day == null) name else "$name (${TodoList.until(day, today)})"
            }
            return Answer(
                when {
                    left.isNotEmpty() -> "Yapılacakların: ${left.joinToString(", ")}."
                    TodoList.parse(list.text).isEmpty() -> "Yapılacaklar listen boş."
                    else -> "Hepsi bitmiş, listende bir şey kalmadı."
                },
            )
        }

        marks(folded, texts(BuiltInWidgetType.MARKS))?.let { return it }
        habits(folded, texts(BuiltInWidgetType.HABITS), now.toLocalDate().toEpochDay())?.let { return it }

        val asksNow = ASKS_NOW.matches(folded)
        val asked = if (asksNow) null else ASKS_DAY.firstNotNullOfOrNull { it.matchEntire(folded) } ?: return null
        val table = texts(BuiltInWidgetType.TIMETABLE).firstOrNull { it.text.isNotBlank() }?.text
            ?: return Answer("Derslerini bilmiyorum. Ana ekrana Ders Programı widget'ını ekleyip derslerini yazarsan söylerim.")
        if (asked == null) return Answer(rightNow(table, now))
        val word = asked.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty().removeSuffix(" gunu")
        val day = when (word) {
            "", "bugun" -> now.dayOfWeek
            "yarin" -> now.dayOfWeek.plus(1)
            else -> DayOfWeek.of(DAYS.indexOf(word) + 1)
        }
        val name = when (word) {
            "", "bugun" -> "Bugün"
            "yarin" -> "Yarın"
            else -> day.getDisplayName(TextStyle.FULL, Words.TR)
        }
        val lessons = Timetable.lessons(table, day)
        return Answer(if (lessons.isEmpty()) "$name ders yok." else "$name: " + lessons.joinToString(", ") { described(it) } + ".")
    }

    private fun marks(folded: String, widgets: List<HomeItem.BuiltInWidget>): Answer? {
        val asked = ASKS_MARKS.matchEntire(folded)?.groupValues?.get(1)?.trim() ?: return null
        val marks = widgets.firstOrNull { it.text.isNotBlank() }?.let { Marks.parse(it.text) }
        val all = marks?.average ?: return Answer("Notlarını bilmiyorum. Ana ekrana Not Ortalaması widget'ını ekleyip notlarını yazarsan hesaplarım.")
        if (asked.isEmpty()) {
            return Answer(
                "Ortalaman ${Marks.written(all)}. " + marks.courses.filter { it.average != null }.joinToString(", ") { course ->
                    val next = course.needed(marks.target)?.let { " (sıradaki ${Marks.wanted(it)})" }.orEmpty()
                    "${course.name} ${Marks.written(course.average ?: 0.0)}$next"
                } + ".",
            )
        }
        val course = marks.courses.firstOrNull { Words.fold(it.name) == asked } ?: marks.courses.firstOrNull { Words.fold(it.name).startsWith(asked) }
            ?: return Answer("Notlarında böyle bir ders yok. Yazdıkların: ${marks.courses.joinToString(", ") { it.name }}.")
        val average = course.average ?: return Answer("${course.name} için daha not yazmadın.")
        val said = "${course.name} ortalaman ${Marks.written(average)}"
        val needed = course.needed(marks.target) ?: return Answer("$said.")
        val target = Marks.written(marks.target)
        return Answer(
            when {
                needed <= 0 -> "$said; hedef $target şimdiden tamam."
                needed > 100 -> "$said; hedef $target için sıradaki notun 100 olsa da yetmiyor."
                else -> "$said, hedef $target için sıradaki notun ${Marks.wanted(needed)} olmalı."
            },
        )
    }

    private fun habits(folded: String, widgets: List<HomeItem.BuiltInWidget>, today: Long): Answer? {
        val done = HABIT_DONE.matchEntire(folded)?.groupValues?.get(1)
        if (done == null && !ASKS_HABITS.matches(folded)) return null
        val widget = widgets.firstOrNull { it.text.isNotBlank() } ?: return Answer("Ana ekranında yazılmış bir alışkanlık yok. Alışkanlıklar widget'ını ekleyip yazarsan takip edebilirim.")
        val habits = Habits.parse(widget.text)
        if (done == null) {
            return Answer(
                habits.joinToString(", ", "Alışkanlıkların: ", ".") { habit ->
                    val row = habit.streak(today).let { if (it > 1) ", $it gün üst üste" else "" }
                    "${habit.name} (${if (today in habit.days) "bugün tamam" else "bugün daha yapılmadı"}$row)"
                },
            )
        }
        val index = habits.indices.firstOrNull { Words.fold(habits[it].name) == done } ?: habits.indices.singleOrNull { Words.fold(habits[it].name).startsWith(done) }
            ?: return Answer("Böyle bir alışkanlık bulamadım. Yazdıkların: ${habits.joinToString(", ") { it.name }}.")
        val habit = habits[index]
        if (today in habit.days) return Answer("${habit.name} bugün zaten işaretli.")
        return Answer("${habit.name}: bugün için işaretledim.", widget.id, habit = index)
    }

    private fun described(lesson: Lesson) = listOfNotNull(lesson.start?.let(Timetable::clock), lesson.name).joinToString(" ")

    private fun rightNow(table: String, now: ZonedDateTime): String {
        val minute = now.hour * 60 + now.minute
        val lessons = Timetable.lessons(table, now.dayOfWeek)
        val on = lessons.indices.lastOrNull { i -> lessons[i].start?.let { it <= minute } == true && (Timetable.endOf(lessons, i) ?: 0) > minute }
        val next = lessons.firstOrNull { it.start != null && it.start > minute }
        val then = next?.let { "Sıradaki: ${described(it)}." }
        return when {
            on != null -> listOfNotNull("Şu an ${lessons[on].name}, bitmesine ${Timetable.endOf(lessons, on)!! - minute} dakika var.", then).joinToString(" ")
            next != null -> "$then Başlamasına ${next.start!! - minute} dakika var."
            else -> "Bugün başka ders yok."
        }
    }

    private const val MAX_TODO = 120
}
