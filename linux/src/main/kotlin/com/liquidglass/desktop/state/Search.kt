package com.liquidglass.desktop.state

import com.liquidglass.desktop.desktop.DesktopEntryParser
import com.liquidglass.desktop.model.DesktopApp
import java.text.Normalizer

/** Spotlight-like ranking: exact > prefix > word prefix > command > initials > contains > metadata > fuzzy. */
object Search {

    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        var foreign = false
        for (c in text) {
            sb.append(
                when (c) {
                    'I', 'ı', 'İ' -> 'i'
                    'Ş', 'ş' -> 's'
                    'Ğ', 'ğ' -> 'g'
                    'Ü', 'ü' -> 'u'
                    'Ö', 'ö' -> 'o'
                    'Ç', 'ç' -> 'c'
                    else -> c.lowercaseChar().also { if (it.code >= 0x80) foreign = true }
                },
            )
        }
        // Accents of other languages, and letters stored as a base letter plus a mark.
        return if (foreign) MARKS.replace(Normalizer.normalize(sb, Normalizer.Form.NFD), "") else sb.toString()
    }

    /** What is compared at every key, worked out once for each application. */
    private class Entry(val app: DesktopApp) {
        val name = normalize(app.name)
        val words = split(name)
        val initials = words.joinToString("") { it.take(1) }
        val meta = (listOfNotNull(app.genericName, app.comment) + app.keywords).map(::normalize)
        val metaWords = meta.flatMap(::split)
        val id = normalize(app.id.removeSuffix(".desktop"))
        val command = commandName(app.exec, app)?.let(::normalize)
    }

    private fun split(text: String) = text.split(' ', '-', '_', '.', ',', '/', '(', ')').filter { it.isNotEmpty() }

    /** The program behind an Exec line: "env X=1 /usr/bin/nautilus --new-window %U" is "nautilus". */
    fun commandName(exec: String, app: DesktopApp): String? {
        val args = DesktopEntryParser.execArguments(exec, app).dropWhile { it == "env" || ASSIGNMENT.containsMatchIn(it) }
        val program = args.firstOrNull()?.substringAfterLast('/')?.ifEmpty { null } ?: return null
        return when {
            program == "flatpak" -> args.firstOrNull { it.startsWith("--command=") }?.substringAfter('=')?.substringAfterLast('/')
                ?: args.lastOrNull { !it.startsWith("-") && !it.startsWith("@@") }?.substringAfterLast('.')
            INTERPRETER.matches(program) -> args.getOrNull(1)?.takeIf { '/' in it }?.substringAfterLast('/')?.substringBeforeLast('.')
            else -> program
        }
    }

    fun score(app: DesktopApp, rawQuery: String): Int = score(Entry(app), normalize(rawQuery.trim()))

    private fun score(e: Entry, q: String): Int {
        if (q.isEmpty()) return 0
        return when {
            e.name == q -> 1000
            e.name.startsWith(q) -> 800 - (e.name.length - q.length).coerceAtMost(100)
            e.words.any { it.startsWith(q) } -> 600
            e.command == q -> 500
            q.length >= 2 && e.initials.startsWith(q) -> 450
            e.name.contains(q) -> 400
            q.length >= 3 && e.command?.startsWith(q) == true -> 350
            e.metaWords.any { it.startsWith(q) } -> 300
            ' ' in q && split(q).all { part -> e.words.any { it.startsWith(part) } || e.metaWords.any { it.startsWith(part) } } -> 280
            e.id.contains(q) -> 250
            e.meta.any { it.contains(q) } -> 200
            q.length >= 3 && isSubsequence(q, e.name) -> 60
            else -> 0
        }
    }

    @Volatile private var indexed: Pair<List<DesktopApp>, List<Entry>>? = null

    private fun entries(apps: List<DesktopApp>): List<Entry> {
        indexed?.let { (of, entries) -> if (of === apps) return entries }
        return apps.map(::Entry).also { indexed = apps to it }
    }

    fun rank(apps: List<DesktopApp>, query: String, usage: Map<String, Int>, limit: Int = 40): List<DesktopApp> {
        if (query.isBlank()) return emptyList()
        val q = normalize(query.trim())
        return entries(apps).asSequence()
            .map { it.app to score(it, q) }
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

    private val MARKS = Regex("\\p{Mn}+")
    private val ASSIGNMENT = Regex("^[A-Za-z_][A-Za-z0-9_]*=")
    private val INTERPRETER = Regex("sh|bash|perl|python[0-9.]*")
}
