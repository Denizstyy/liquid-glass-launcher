package com.liquidglass.launcher.model

/** Someone to call. */
data class Person(val name: String, val number: String) {
    /** The first letters of the first and the last name. */
    val initials: String
        get() {
            val words = name.split(' ').filter { word -> word.any(Char::isLetter) }
            return listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()).joinToString("") { it.first(Char::isLetter).toString() }.uppercase(TURKISH)
        }

    private companion object {
        val TURKISH: java.util.Locale = java.util.Locale.forLanguageTag("tr-TR")
    }
}

/** The people of a widget as its text: a line to each, the name and after a tab the number. */
object People {
    const val MAX = 8

    fun parse(text: String): List<Person> = text.lines().mapNotNull { line ->
        val number = line.substringAfter('\t', "").trim()
        if (number.isEmpty()) null else Person(line.substringBefore('\t').trim().ifEmpty { number }, number)
    }.take(MAX)

    private fun write(people: List<Person>) = people.joinToString("\n") { it.name + "\t" + it.number }

    private fun clean(text: String) = text.replace(Regex("\\s+"), " ").trim()

    /** A number is there once; chosen again it takes the new name. */
    fun with(text: String, name: String, number: String): String {
        val new = Person(clean(name).ifEmpty { clean(number) }, clean(number))
        val old = parse(text)
        return if (old.any { it.number == new.number }) write(old.map { if (it.number == new.number) new else it }) else write((old + new).take(MAX))
    }

    fun without(text: String, number: String): String = write(parse(text).filterNot { it.number == number })
}
