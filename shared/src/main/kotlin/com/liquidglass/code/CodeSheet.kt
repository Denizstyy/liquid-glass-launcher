package com.liquidglass.code

import androidx.compose.runtime.Immutable

/** What a piece of source text is, for colouring. */
enum class CodeInk { PLAIN, KEYWORD, TYPE, CALL, TEXT, NUMBER, COMMENT }

@Immutable
data class CodeToken(val text: String, val ink: CodeInk)

/** Colours of code mode as 0xAARRGGBB, the same on both platforms. */
object CodeTheme {
    /** The page behind the code: ink blue at the top, a little violet at the bottom. */
    const val PAGE_TOP: Int = 0xFF131A3A.toInt()
    const val PAGE_BOTTOM: Int = 0xFF1D1642.toInt()
    /** Buttons; white text on it has a contrast of 5.4. */
    const val ACCENT: Int = 0xFF6A55D8.toInt()
    const val LINE_NUMBER: Int = 0xFF5A659A.toInt()

    fun ink(kind: CodeInk): Int = when (kind) {
        CodeInk.PLAIN -> 0xFFC9D1F2
        CodeInk.KEYWORD -> 0xFFB69CFF
        CodeInk.TYPE -> 0xFFF3C27A
        CodeInk.CALL -> 0xFF72DDD0
        CodeInk.TEXT -> 0xFFFF9C86
        CodeInk.NUMBER -> 0xFFF3C27A
        CodeInk.COMMENT -> 0xFF7480B8
    }.toInt()

    /** Each shelf wears one of the syntax colours. */
    fun shelf(group: CodeGroup): Int = when (group) {
        CodeGroup.SECURITY -> ink(CodeInk.TEXT)
        CodeGroup.NETWORK -> ink(CodeInk.CALL)
        CodeGroup.TERMINAL -> ink(CodeInk.TYPE)
        CodeGroup.CODE -> ink(CodeInk.KEYWORD)
    }
}

/** The source text code mode uses as its wallpaper: the launcher's own code that opens the mode. */
object CodeSheet {

    val lines: List<List<CodeToken>> by lazy { SOURCE.trimIndent().lines().map(::highlight) }

    private val KEYWORDS = setOf(
        "val", "var", "fun", "if", "else", "when", "is", "in", "return", "while", "for", "object", "class", "data", "enum",
        "private", "internal", "true", "false", "null", "suspend", "by", "try", "catch", "finally", "break", "continue", "package", "import",
    )

    /** Colours one line of Kotlin; the pieces joined together give the line back unchanged. */
    fun highlight(line: String): List<CodeToken> {
        val out = ArrayList<CodeToken>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) out += CodeToken(plain.toString(), CodeInk.PLAIN)
            plain.setLength(0)
        }
        fun put(text: String, ink: CodeInk) {
            flush()
            out += CodeToken(text, ink)
        }
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                line.startsWith("//", i) -> {
                    put(line.substring(i), CodeInk.COMMENT)
                    i = line.length
                }
                c == '"' -> {
                    var end = i + 1
                    while (end < line.length && line[end] != '"') end += if (line[end] == '\\') 2 else 1
                    end = (end + 1).coerceAtMost(line.length)
                    put(line.substring(i, end), CodeInk.TEXT)
                    i = end
                }
                c.isDigit() -> {
                    val end = endOf(line, i) { it.isLetterOrDigit() || it == '_' }
                    put(line.substring(i, end), CodeInk.NUMBER)
                    i = end
                }
                c.isLetter() || c == '_' -> {
                    val end = endOf(line, i) { it.isLetterOrDigit() || it == '_' }
                    val word = line.substring(i, end)
                    when {
                        word in KEYWORDS -> put(word, CodeInk.KEYWORD)
                        c.isUpperCase() -> put(word, CodeInk.TYPE)
                        line.getOrNull(end) == '(' || line.startsWith(" {", end) -> put(word, CodeInk.CALL)
                        else -> plain.append(word)
                    }
                    i = end
                }
                else -> {
                    plain.append(c)
                    i++
                }
            }
        }
        flush()
        return out
    }

    private inline fun endOf(line: String, from: Int, accept: (Char) -> Boolean): Int {
        var end = from
        while (end < line.length && accept(line[end])) end++
        return end
    }

    private const val SOURCE = """
        // Ana ekrana üç saniye basılı tutunca burası çalışır.
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!canStart()) return@awaitEachGesture

            hold.begin(down.position)
            val held = withTimeoutOrNull(HOLD_MS) {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1) break
                    val finger = event.changes.first()
                    if (!finger.pressed) break
                    if (finger.moved(down) > slop) break
                }
            } == null
            hold.end()

            if (held) {
                onHeld(down.position)
                swallowRelease()
            }
        }

        fun groupOf(app: CodeApp): CodeGroup? {
            val id = normalizeId(app.id)
            KNOWN[id]?.let { return it }
            if (app.isGame) return null
            return byCategory(app.categories)
                ?: byName(app.name)
        }

        private fun byCategory(all: Set<String>) = when {
            "security" in all -> CodeGroup.SECURITY
            "terminalemulator" in all -> CodeGroup.TERMINAL
            "monitor" in all -> CodeGroup.NETWORK
            "development" in all -> CodeGroup.CODE
            else -> null
        }

        // Çıkınca düzen, ayarlar ve duvar kâğıdı olduğu gibi durur.
        fun exitCodeMode() {
            settings.update { it.copy(codeMode = false) }
        }

        object CodeSuggestions {
            val tools = listOf(
                Tool("Wireshark", port = 443),
                Tool("KeePassXC", bits = 256),
                Tool("Termux", shell = "bash"),
                Tool("Ghidra", base = 0x400000),
            )
        }

        suspend fun toolbox(apps: List<App>): CodeToolbox {
            val shelves = apps.groupBy { groupOf(it) }
            return CodeToolbox(
                sections = CodeGroup.entries.mapNotNull { group ->
                    shelves[group]?.let { CodeSection(group, it) }
                },
                suggestions = tools.filter { it.id !in shelves },
            )
        }
    """
}
