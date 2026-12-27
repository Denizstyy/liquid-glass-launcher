package com.liquidglass.text

/**
 * Tells a text field's own typing, coming back through the app's state, from a change made
 * elsewhere. The state answers a frame or more late; writing such an old answer into the field
 * would delete the letters typed in the meantime.
 */
class FieldEcho(initial: String) {
    /** What the state held when it last answered, or was told by [arrived]. */
    private var known = initial
    private val sent = ArrayDeque<String>()

    /** The field now holds [text]; true when the state has to be told. */
    fun typed(text: String): Boolean {
        if (text == (sent.lastOrNull() ?: known)) return false
        sent.addLast(text)
        return true
    }

    /** The state now holds [value]; true when the field has to take it over. */
    fun arrived(value: String): Boolean {
        val answered = sent.lastIndexOf(value)
        val echo = answered >= 0 || (sent.isEmpty() && value == known)
        // Answers in between may never be seen.
        if (echo) repeat(answered + 1) { sent.removeFirst() } else sent.clear()
        known = value
        return !echo
    }
}
