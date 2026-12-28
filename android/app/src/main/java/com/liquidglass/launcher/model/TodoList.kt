package com.liquidglass.launcher.model

/** One line of a list of things to do. [index] is its line in the text. */
data class Todo(val index: Int, val text: String, val done: Boolean)

/** A list kept as plain text, a line to each, so that it is written like a note; done ones start with a tick. */
object TodoList {
    const val DONE = "✓ "

    fun parse(text: String): List<Todo> = text.lines().mapIndexedNotNull { index, line ->
        val done = line.trimStart().startsWith(DONE.trim())
        val words = (if (done) line.trimStart().removePrefix(DONE.trim()) else line).trim()
        if (words.isEmpty()) null else Todo(index, words, done)
    }

    fun toggled(text: String, index: Int): String {
        val todo = parse(text).firstOrNull { it.index == index } ?: return text
        return text.lines().mapIndexed { i, line -> if (i != index) line else if (todo.done) todo.text else DONE + todo.text }.joinToString("\n")
    }

    fun with(text: String, new: String): String = (text.lines().dropLastWhile { it.isBlank() } + new).joinToString("\n")

    fun withoutDone(text: String): String {
        val done = parse(text).filter { it.done }.map { it.index }.toSet()
        return text.lines().filterIndexed { i, _ -> i !in done }.joinToString("\n")
    }
}
