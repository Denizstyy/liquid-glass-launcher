package com.liquidglass.desktop.state

import com.liquidglass.desktop.model.DesktopApp

/** Spotlight-like ranking: exact > prefix > word prefix > initials > contains > metadata > fuzzy. */
object Search {

    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            sb.append(
                when (c) {
                    'I', 'ı', 'İ' -> 'i'
                    'Ş', 'ş' -> 's'
                    'Ğ', 'ğ' -> 'g'
                    'Ü', 'ü' -> 'u'
                    'Ö', 'ö' -> 'o'
                    'Ç', 'ç' -> 'c'
                    else -> c.lowercaseChar()
                },
            )
        }
        return sb.toString()
    }

    fun score(app: DesktopApp, rawQuery: String): Int {
        val q = normalize(rawQuery.trim())
        if (q.isEmpty()) return 0
        val name = normalize(app.name)
        val words = name.split(' ', '-', '_', '.').filter { it.isNotEmpty() }
        val initials = words.joinToString("") { it.take(1) }
        val meta = listOfNotNull(app.genericName, app.comment).map(::normalize) + app.keywords.map(::normalize)
        val idText = normalize(app.id.removeSuffix(".desktop"))
        return when {
            name == q -> 1000
            name.startsWith(q) -> 800 - (name.length - q.length).coerceAtMost(100)
            words.any { it.startsWith(q) } -> 600
            q.length >= 2 && initials.startsWith(q) -> 450
            name.contains(q) -> 400
            meta.any { m -> m.split(' ').any { it.startsWith(q) } } -> 300
            idText.contains(q) -> 250
            meta.any { it.contains(q) } -> 200
            q.length >= 3 && isSubsequence(q, name) -> 60
            else -> 0
        }
    }

    fun rank(apps: List<DesktopApp>, query: String, usage: Map<String, Int>, limit: Int = 40): List<DesktopApp> {
        if (query.isBlank()) return emptyList()
        return apps.asSequence()
            .map { it to score(it, query) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<DesktopApp, Int>> { it.second + (usage[it.first.id] ?: 0).coerceAtMost(40) * 3 }
                    .thenBy { it.first.name.length },
            )
            .take(limit)
            .map { it.first }
            .toList()
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var i = 0
        for (c in haystack) {
            if (i < needle.length && needle[i] == c) i++
        }
        return i == needle.length
    }
}
