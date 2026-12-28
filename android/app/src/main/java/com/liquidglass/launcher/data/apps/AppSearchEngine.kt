package com.liquidglass.launcher.data.apps

import com.liquidglass.launcher.data.search.HomeNote
import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.data.search.DirectAction
import com.liquidglass.launcher.data.search.LauncherSetting
import com.liquidglass.launcher.data.search.PhoneSetting
import com.liquidglass.launcher.data.search.SearchAnswer
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

@Immutable
data class SearchResults(
    val query: String = "",
    val bestMatch: AppInfo? = null,
    val others: List<AppInfo> = emptyList(),
    val answer: SearchAnswer? = null,
    val direct: List<DirectAction> = emptyList(),
    val phoneSettings: List<PhoneSetting> = emptyList(),
    val launcherSettings: List<LauncherSetting> = emptyList(),
    val shortcuts: List<AppShortcut> = emptyList(),
    val notes: List<HomeNote> = emptyList(),
) {
    val isEmpty: Boolean get() = bestMatch == null && answer == null && direct.isEmpty() && phoneSettings.isEmpty() && launcherSettings.isEmpty() && shortcuts.isEmpty() && notes.isEmpty()

    companion object {
        val Empty = SearchResults()
    }
}

/** Ranked, accent/case-insensitive app search. Pure; run it on Dispatchers.Default. */
object AppSearchEngine {

    private const val MAX_RESULTS = 24
    private const val WELL_FITTING = 300
    private const val MOST_USED = 99
    private val ACCENTS = Regex("\\p{Mn}+")
    private val turkish = Locale.forLanguageTag("tr-TR")

    /** [use] tells how much each app is opened, by key: among names that fit alike, the one used more comes first. */
    fun search(query: String, apps: List<AppInfo>, use: Map<String, Float> = emptyMap()): SearchResults {
        val q = normalize(query)
        if (q.isEmpty()) return SearchResults(query = query)
        val most = use.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val scored = apps.mapNotNull { app ->
            val fit = score(q, app)
            // Less than what lies between two kinds of fit.
            val score = if (fit < WELL_FITTING) fit else fit + ((use[app.key] ?: 0f) / most * MOST_USED).toInt()
            if (score > 0) app to score else null
        }.sortedWith(compareByDescending<Pair<AppInfo, Int>> { it.second }.thenBy { it.first.label.length })
        val ranked = scored.take(MAX_RESULTS).map { it.first }
        return SearchResults(query = query, bestMatch = ranked.firstOrNull(), others = ranked.drop(1))
    }

    private fun score(q: String, app: AppInfo): Int {
        val label = normalize(app.label)
        return when {
            label == q -> 1000
            label.startsWith(q) -> 800 - label.length
            label.split(' ', '-', '_', '.').any { it.startsWith(q) } -> 600 - label.length
            label.contains(q) -> 400 - label.indexOf(q)
            initials(label).startsWith(q) && q.length >= 2 -> 300
            isSubsequence(q, label) -> 150 - label.length
            // A renamed app is still found by its own name.
            app.ownLabel != app.label && normalize(app.ownLabel).contains(q) -> 200
            // "whatsaap": after everything that was typed right.
            q.length >= 4 && label.split(' ', '-', '_', '.').any { startsNearly(it, q) } -> 100
            normalize(app.packageName).contains(q) -> 80
            normalize(app.category.displayName).startsWith(q) -> 40
            else -> 0
        }.coerceAtLeast(0)
    }

    fun normalize(text: String): String {
        val lower = text.lowercase(turkish)
            .replace('ı', 'i')
            .replace('ğ', 'g')
            .replace('ş', 's')
            .replace('ç', 'c')
            .replace('ö', 'o')
            .replace('ü', 'u')
        // Most names are plain letters by now. This runs for every app on every key press.
        if (lower.all { it.code < 0x80 }) return lower.trim()
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(ACCENTS, "")
            .trim()
    }

    /** Whether [word] starts with [typed] but for one letter: wrong, missing, too many, or two swapped. */
    private fun startsNearly(word: String, typed: String): Boolean {
        val same = word.commonPrefixWith(typed).length
        val rest = typed.drop(same)
        val left = word.drop(same)
        // A single first letter in common is too little to go by.
        if (same < 1 || left.isEmpty()) return same >= 4 && rest.length <= 1
        return left.drop(1).startsWith(rest.drop(1)) || left.drop(1).startsWith(rest) || left.startsWith(rest.drop(1)) ||
            rest.length >= 2 && left.length >= 2 && rest[0] == left[1] && rest[1] == left[0] && left.drop(2).startsWith(rest.drop(2))
    }

    private fun initials(label: String): String =
        label.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { it.first().toString() }

    private fun isSubsequence(q: String, text: String): Boolean {
        var i = 0
        for (ch in text) {
            if (i < q.length && q[i] == ch) i++
        }
        return i == q.length
    }
}

@Immutable
data class LibraryCategory(
    /** Null: the apps installed last, whatever their category. */
    val category: AppCategory?,
    val apps: List<AppInfo>,
) {
    val name: String get() = category?.displayName ?: "Son Yüklenenler"
}

@Immutable
data class AlphaSection(val letter: String, val apps: List<AppInfo>)

@Immutable
data class LibraryState(
    val categories: List<LibraryCategory> = emptyList(),
    val alphabetical: List<AlphaSection> = emptyList(),
) {
    companion object {
        val Empty = LibraryState()
    }
}

/**
 * Turkish alphabetical order; by code point "Ç" and "Ş" would come after "Z". Collators are not
 * thread safe, so take a new one for each sort.
 */
fun turkishOrder(): Comparator<String> {
    val collator = Collator.getInstance(Locale.forLanguageTag("tr-TR"))
    return Comparator { a, b -> collator.compare(a, b) }
}

/** Builds App Library groupings. Pure; run it on Dispatchers.Default. */
object AppLibraryBuilder {
    private val turkish = Locale.forLanguageTag("tr-TR")

    private const val NEW_FOR_MS = 14 * 24 * 60 * 60 * 1000L
    private const val MAX_NEW = 8

    /** In each category the apps opened most come first ([use], by key), then those updated last. */
    fun build(apps: List<AppInfo>, now: Long = System.currentTimeMillis(), use: Map<String, Float> = emptyMap()): LibraryState {
        val new = apps.filter { !it.isPreinstalled && now - it.firstInstallTime < NEW_FOR_MS }.sortedByDescending { it.firstInstallTime }.take(MAX_NEW)
        val categories = AppCategory.entries.mapNotNull { category ->
            val inCategory = apps.filter { it.category == category }
            if (inCategory.isEmpty()) null
            else LibraryCategory(category, inCategory.sortedWith(compareByDescending<AppInfo> { use[it.key] ?: 0f }.thenByDescending { it.lastUpdateTime }))
        }
        val alphabetical = apps
            .groupBy { sectionLetter(it.label) }
            .map { (letter, list) -> AlphaSection(letter, list) }
            .sortedWith(compareBy<AlphaSection> { if (it.letter == "#") 1 else 0 }.thenBy(turkishOrder()) { it.letter })
        return LibraryState(if (new.isEmpty()) categories else listOf(LibraryCategory(null, new)) + categories, alphabetical)
    }

    private fun sectionLetter(label: String): String {
        val first = label.trim().firstOrNull() ?: return "#"
        return if (first.isLetter()) first.toString().uppercase(turkish) else "#"
    }
}
