package com.liquidglass.desktop.desktop

import com.liquidglass.desktop.model.DesktopAction
import com.liquidglass.desktop.model.DesktopApp

/**
 * Freedesktop Desktop Entry Specification 1.5 parser, limited to what a launcher needs.
 * Pure functions only, so every rule is unit tested without touching the file system.
 */
object DesktopEntryParser {

    /**
     * Parses the `[Desktop Entry]` group of [text]. Returns null when the entry must not be shown:
     * not an Application, NoDisplay/Hidden, excluded by OnlyShowIn/NotShowIn, missing TryExec
     * binary or empty Exec.
     */
    fun parse(
        text: String,
        id: String,
        filePath: String,
        locales: List<String>,
        currentDesktops: List<String>,
        executableExists: (String) -> Boolean,
    ): DesktopApp? {
        val values = readMainGroup(text)
        if (values["Type"] != "Application") return null
        if (values["NoDisplay"].isTrue() || values["Hidden"].isTrue()) return null

        val onlyShowIn = values["OnlyShowIn"]?.let(::splitList).orEmpty()
        val notShowIn = values["NotShowIn"]?.let(::splitList).orEmpty()
        val desktops = currentDesktops.map { it.lowercase() }
        if (onlyShowIn.isNotEmpty() && onlyShowIn.none { it.lowercase() in desktops }) return null
        if (notShowIn.any { it.lowercase() in desktops }) return null

        val tryExec = values["TryExec"]?.let(::unescape)?.trim()
        if (!tryExec.isNullOrEmpty() && !executableExists(tryExec)) return null

        val exec = values["Exec"]?.let(::unescape)?.trim().orEmpty()
        if (exec.isEmpty()) return null
        val name = localized(values, "Name", locales)?.trim().orEmpty()
        if (name.isEmpty()) return null

        return DesktopApp(
            id = id,
            name = name,
            genericName = localized(values, "GenericName", locales)?.trim()?.ifEmpty { null },
            comment = localized(values, "Comment", locales)?.trim()?.ifEmpty { null },
            keywords = localizedRaw(values, "Keywords", locales)?.let(::splitList).orEmpty(),
            categories = values["Categories"]?.let(::splitList).orEmpty(),
            icon = values["Icon"]?.let(::unescape)?.trim()?.ifEmpty { null },
            exec = exec,
            terminal = values["Terminal"].isTrue(),
            workingDirectory = values["Path"]?.let(::unescape)?.trim()?.ifEmpty { null },
            filePath = filePath,
            startupWmClass = values["StartupWMClass"]?.let(::unescape)?.trim()?.ifEmpty { null },
            actions = values["Actions"]?.let(::splitList).orEmpty().distinct().mapNotNull { action(text, it, locales) },
            singleWindow = values["SingleMainWindow"].isTrue() || values["X-GNOME-SingleWindow"].isTrue(),
            prefersDiscreteGpu = values["PrefersNonDefaultGPU"].isTrue() || values["X-KDE-RunOnDiscreteGpu"].isTrue(),
        )
    }

    private fun action(text: String, id: String, locales: List<String>): DesktopAction? {
        val values = readGroup(text, "[Desktop Action $id]")
        val name = localized(values, "Name", locales)?.trim().orEmpty()
        val exec = values["Exec"]?.let(::unescape)?.trim().orEmpty()
        return if (name.isEmpty() || exec.isEmpty()) null else DesktopAction(id, name, exec)
    }

    /** Raw (still escaped) key → value map of the main group; later duplicates are ignored. */
    fun readMainGroup(text: String): Map<String, String> = readGroup(text, "[Desktop Entry]")

    private fun readGroup(text: String, header: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var inGroup = false
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trimEnd('\r').trimStart()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[")) {
                if (inGroup) break // the group ended
                inGroup = line.trimEnd() == header
                continue
            }
            if (!inGroup) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trimStart()
            result.putIfAbsent(key, value)
        }
        return result
    }

    /**
     * Locale candidates in spec order for a POSIX locale such as `tr_TR.UTF-8@euro`:
     * lang_COUNTRY@MODIFIER, lang_COUNTRY, lang@MODIFIER, lang.
     */
    fun localeCandidates(posix: String?): List<String> {
        if (posix.isNullOrBlank() || posix == "C" || posix == "POSIX") return emptyList()
        val modifier = posix.substringAfter('@', "").ifEmpty { null }
        val base = posix.substringBefore('@').substringBefore('.')
        val lang = base.substringBefore('_')
        val country = base.substringAfter('_', "").ifEmpty { null }
        val out = ArrayList<String>(4)
        if (country != null && modifier != null) out += "${lang}_$country@$modifier"
        if (country != null) out += "${lang}_$country"
        if (modifier != null) out += "$lang@$modifier"
        out += lang
        return out.distinct()
    }

    private fun localizedRaw(values: Map<String, String>, key: String, locales: List<String>): String? {
        for (locale in locales) values["$key[$locale]"]?.let { return it }
        return values[key]
    }

    private fun localized(values: Map<String, String>, key: String, locales: List<String>): String? =
        localizedRaw(values, key, locales)?.let(::unescape)

    /** Applies the string escapes \s \n \t \r \\ of the specification. */
    fun unescape(value: String): String {
        if ('\\' !in value) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (val n = value[i + 1]) {
                    's' -> sb.append(' ')
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    '\\' -> sb.append('\\')
                    else -> sb.append('\\').append(n) // e.g. "\;" is handled by splitList
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    /** Splits a `;`-separated list, honouring `\;`, and drops empty items. */
    fun splitList(value: String): List<String> {
        val items = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length && value[i + 1] == ';') {
                current.append(';')
                i += 2
                continue
            }
            if (c == ';') {
                items += unescape(current.toString()).trim()
                current.clear()
            } else {
                current.append(c)
            }
            i++
        }
        if (current.isNotEmpty()) items += unescape(current.toString()).trim()
        return items.filter { it.isNotEmpty() }
    }

    /**
     * Splits an (already unescaped) Exec value into arguments and expands field codes.
     * Returns an empty list when the value is malformed (e.g. an unterminated quote).
     * [files] are the paths or addresses to open.
     */
    fun execArguments(exec: String, app: DesktopApp, files: List<String> = emptyList()): List<String> {
        val tokens = tokenize(exec) ?: return emptyList()
        val out = ArrayList<String>(tokens.size)
        for (token in tokens) {
            when (token.text) {
                "%f", "%u" -> if (!token.quoted) {
                    files.firstOrNull()?.let(out::add)
                    continue
                }
                "%F", "%U" -> if (!token.quoted) {
                    out += files
                    continue
                }
                "%d", "%D", "%n", "%N", "%v", "%m" -> if (!token.quoted) continue
                "%i" -> if (!token.quoted) {
                    app.icon?.let { out += "--icon"; out += it }
                    continue
                }
                "%c" -> if (!token.quoted) {
                    out += app.name
                    continue
                }
                "%k" -> if (!token.quoted) {
                    out += app.filePath
                    continue
                }
            }
            out += expandInline(token.text, app)
        }
        return out
    }

    private data class Token(val text: String, val quoted: Boolean)

    private fun tokenize(exec: String): List<Token>? {
        val tokens = ArrayList<Token>()
        val current = StringBuilder()
        var inQuotes = false
        var wasQuoted = false
        var hasToken = false
        var i = 0
        while (i < exec.length) {
            val c = exec[i]
            when {
                inQuotes && c == '\\' && i + 1 < exec.length && exec[i + 1] in "\"`$\\" -> {
                    current.append(exec[i + 1])
                    i += 2
                    continue
                }
                c == '"' -> {
                    inQuotes = !inQuotes
                    wasQuoted = true
                    hasToken = true
                }
                !inQuotes && (c == ' ' || c == '\t') -> {
                    if (hasToken) tokens += Token(current.toString(), wasQuoted)
                    current.clear()
                    hasToken = false
                    wasQuoted = false
                }
                else -> {
                    current.append(c)
                    hasToken = true
                }
            }
            i++
        }
        if (inQuotes) return null
        if (hasToken) tokens += Token(current.toString(), wasQuoted)
        return tokens
    }

    /** Field codes embedded inside a longer argument: only %% and %c/%k make sense there. */
    private fun expandInline(arg: String, app: DesktopApp): String {
        if ('%' !in arg) return arg
        val sb = StringBuilder()
        var i = 0
        while (i < arg.length) {
            val c = arg[i]
            if (c == '%' && i + 1 < arg.length) {
                when (arg[i + 1]) {
                    '%' -> sb.append('%')
                    'c' -> sb.append(app.name)
                    'k' -> sb.append(app.filePath)
                    else -> Unit // file/url codes without files expand to nothing
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun String?.isTrue(): Boolean = this?.trim().equals("true", ignoreCase = true)
}
