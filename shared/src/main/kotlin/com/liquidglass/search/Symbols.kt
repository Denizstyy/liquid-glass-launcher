package com.liquidglass.search

import com.liquidglass.tini.Words

/** An emoji or a character; [names] and [words] are folded and each entry ends with ";". */
class Symbol(val symbol: String, val name: String, val names: String, val words: String)

/** Emoji and symbols by their Turkish and English names (Unicode CLDR). The first search reads the list. */
object Symbols {
    val all: List<Symbol> by lazy {
        val stream = Symbols::class.java.getResourceAsStream("/search/symbols.tsv") ?: return@lazy emptyList()
        stream.bufferedReader().useLines { lines ->
            lines.mapNotNull { line -> line.split('\t').takeIf { it.size == 4 }?.let { Symbol(it[0], it[1], it[2], it[3]) } }.toList()
        }
    }

    fun search(query: String, limit: Int): List<Symbol> {
        val q = Words.fold(query).split(' ').filter { it != "emoji" && it != "emojisi" }.joinToString(" ")
        if (q.length < 2) return emptyList()
        return all.mapNotNull { s -> score(s, q).takeIf { it > 0 }?.let { s to it } }
            .sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun score(s: Symbol, q: String): Int = when {
        // The last word says what it is in Turkish: "kırmızı kalp" is a heart, "kalp gözlü kedi" a cat.
        // Equal ones keep the order of the list, which starts with the most used.
        has(s.names, "$q;", start = false) -> 100
        has(s.names, "$q ", start = true) -> 80
        has(s.words, "$q;", start = true) -> 70
        has(s.names, "$q ", start = false) -> 60
        q.length < 3 -> 0
        has(s.names, q, start = true) -> 50
        has(s.names, q, start = false) -> 40
        has(s.words, q, start = true) -> 30
        else -> 0
    }

    /** [part] in [entries], at the beginning of an entry ([start]) or of any word. */
    private fun has(entries: String, part: String, start: Boolean): Boolean {
        var at = entries.indexOf(part)
        while (at >= 0) {
            if (at == 0 || entries[at - 1] == ';' || (!start && entries[at - 1] == ' ')) return true
            at = entries.indexOf(part, at + 1)
        }
        return false
    }
}
