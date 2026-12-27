package com.liquidglass.desktop.state.search

import com.liquidglass.desktop.state.Search
import com.liquidglass.desktop.system.Shell
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamException

/** Password safes and keys never show up in the search, wherever they are. */
internal fun isSecret(name: String): Boolean {
    val lower = name.lowercase()
    return lower.substringAfterLast('.', "") in SECRET_TYPES || lower.startsWith("id_rsa") || lower.startsWith("id_ed25519") || lower.startsWith("id_ecdsa")
}

private val SECRET_TYPES = setOf("kdb", "kdbx", "keyring", "keystore", "jks", "p12", "pfx", "pem", "key", "ppk", "gpg", "agilekeychain", "opvault")

/** Matches a file name against the words that were typed; 0 is no match. */
internal class NameMatcher(query: String) {
    private val whole = Search.normalize(query.trim())
    private val parts = whole.split(' ').filter { it.isNotEmpty() }

    /** [name] is already normalized. */
    fun score(name: String): Int = when {
        name == whole || name.substringBeforeLast('.') == whole -> 100
        name.startsWith(whole) -> 80
        parts.all { startsWord(name, it) } -> 60
        whole.length >= 3 && parts.all { it in name } -> 40
        else -> 0
    }

    private fun startsWord(name: String, part: String): Boolean {
        var at = name.indexOf(part)
        while (at >= 0) {
            if (at == 0 || !name[at - 1].isLetterOrDigit()) return true
            at = name.indexOf(part, at + 1)
        }
        return false
    }
}

/**
 * The names of the files under [roots], read once: nearest folders first, without hidden ones,
 * links and the insides of programs. Reading stops at [limit] names or after [timeMs].
 */
class FileIndex private constructor(private val entries: List<Entry>) {
    private class Entry(val folder: Path, val name: String, val folded: String, val isFolder: Boolean, val depth: Int)

    val size: Int get() = entries.size

    fun search(query: String, limit: Int): List<SearchHit.FileHit> {
        val matcher = NameMatcher(query)
        return entries.mapNotNull { e -> matcher.score(e.folded).takeIf { it > 0 }?.let { e to it - e.depth.coerceAtMost(15) } }
            .sortedWith(compareByDescending<Pair<Entry, Int>> { it.second }.thenBy { it.first.name.length })
            .take(limit).map { (e, _) -> SearchHit.FileHit(e.folder.resolve(e.name).toFile(), e.isFolder) }
    }

    companion object {
        private val SKIPPED = setOf("node_modules", "__pycache__", "snap")
        private const val MAX_DEPTH = 10

        fun read(roots: List<File>, limit: Int = 60_000, timeMs: Long = 5_000, goOn: () -> Boolean = { true }): FileIndex {
            val entries = ArrayList<Entry>()
            val folders = ArrayDeque(roots.map { it.toPath() to 0 })
            val deadline = System.nanoTime() + timeMs * 1_000_000
            while (folders.isNotEmpty() && entries.size < limit && System.nanoTime() < deadline && goOn()) {
                val (folder, depth) = folders.removeFirst()
                try {
                    Files.newDirectoryStream(folder).use { stream ->
                        for (path in stream) {
                            val name = path.fileName.toString()
                            if (name.startsWith(".") || name.endsWith("~") || isSecret(name) || entries.size >= limit) continue
                            val attributes = try {
                                Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                            } catch (e: IOException) {
                                continue
                            }
                            if (!attributes.isDirectory && !attributes.isRegularFile) continue
                            entries += Entry(folder, name, Search.normalize(name), attributes.isDirectory, depth)
                            if (attributes.isDirectory && depth < MAX_DEPTH && name !in SKIPPED) folders += path to depth + 1
                        }
                    }
                } catch (e: IOException) {
                    // Not readable: the rest is still searched.
                } catch (e: DirectoryIteratorException) {
                    // Went away while it was read.
                }
            }
            return FileIndex(entries)
        }

        /** Documents, Downloads and the others named in user-dirs.dirs. */
        fun userFolders(home: File, config: File = File(home, ".config")): List<File> {
            val lines = try { File(config, "user-dirs.dirs").readLines() } catch (e: IOException) { emptyList() }
            return lines.mapNotNull { LINE.matchEntire(it.trim())?.groupValues?.get(1) }
                .map { File(it.replace("\$HOME", home.path)) }
                .filter { it.isDirectory && it != home }.distinct()
        }

        private val LINE = Regex("XDG_[A-Z]+_DIR=\"(.+)\"")
    }
}

/** The files other programs opened, from the list GTK and Qt keep (recently-used.xbel). */
object RecentFiles {
    private const val MAX_BYTES = 8 * 1024 * 1024L

    fun read(list: File): List<File> {
        if (!list.isFile || list.length() > MAX_BYTES) return emptyList()
        val factory = XMLInputFactory.newInstance().apply {
            setProperty(XMLInputFactory.SUPPORT_DTD, false)
            setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        }
        val found = ArrayList<Pair<String, File>>()
        try {
            list.inputStream().buffered().use { input ->
                val xml = factory.createXMLStreamReader(input)
                var private = false
                var current: Pair<String, File>? = null
                while (xml.hasNext()) when (xml.next()) {
                    XMLStreamConstants.START_ELEMENT -> when (xml.localName) {
                        "bookmark" -> {
                            private = false
                            current = fileOf(xml.getAttributeValue(null, "href"))?.let { (xml.getAttributeValue(null, "modified") ?: "") to it }
                        }
                        "private" -> private = true
                    }
                    XMLStreamConstants.END_ELEMENT -> if (xml.localName == "bookmark") {
                        current?.takeIf { !private && !isSecret(it.second.name) }?.let(found::add)
                        current = null
                    }
                }
            }
        } catch (e: XMLStreamException) {
            // Half written by another program; what was read so far is good.
        } catch (e: IOException) {
            return emptyList()
        }
        return found.sortedByDescending { it.first }.map { it.second }
    }

    fun search(files: List<File>, query: String, limit: Int): List<SearchHit.FileHit> {
        val matcher = NameMatcher(query)
        return files.asSequence().map { it to matcher.score(Search.normalize(it.name)) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.map { it.first }
            .filter { it.exists() }.take(limit).map { SearchHit.FileHit(it, it.isDirectory, recent = true) }.toList()
    }

    /** False when the user turned "Dosya Geçmişi" off in the system's privacy settings. */
    fun allowed(shell: Shell): Boolean =
        !shell.has("gsettings") || shell.run(listOf("gsettings", "get", "org.gnome.desktop.privacy", "remember-recent-files"))?.trim() != "false"
}

internal fun fileOf(uri: String?): File? = try {
    uri?.takeIf { it.startsWith("file:///") }?.let { File(URI(it).path) }
} catch (e: java.net.URISyntaxException) {
    null
}

/** Text inside documents, from the index the desktop already keeps (Tracker, LocalSearch). */
object ContentSearch {
    /** The indexers' names on the bus; they are only asked when already running, never started. */
    val SERVICES = listOf("org.freedesktop.LocalSearch3", "org.freedesktop.Tracker3.Miner.Files")

    fun search(shell: Shell, query: String, limit: Int): List<SearchHit.FileHit> {
        val words = query.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().split(Regex("\\s+")).filter { it.length > 1 }
        if (words.isEmpty() || words.joinToString("").length < 3) return emptyList()
        val tool = listOf("localsearch", "tracker3").firstOrNull(shell::has) ?: return emptyList()
        val out = shell.run(listOf(tool, "search", "--limit=$limit", "--disable-color", "--disable-snippets") + words, 3_000) ?: return emptyList()
        return out.lineSequence().mapNotNull { URI_IN_LINE.find(it)?.value }.mapNotNull(::fileOf)
            .filter { !isSecret(it.name) && it.exists() }.distinct().take(limit)
            .map { SearchHit.FileHit(it, it.isDirectory, inside = true) }.toList()
    }

    private val URI_IN_LINE = Regex("file:///\\S+")
}
