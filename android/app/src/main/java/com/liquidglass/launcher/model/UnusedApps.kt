package com.liquidglass.launcher.model

/** An app nobody opened for a while. [last] is null when that was not in the last year; [bytes] null when Android does not tell. */
data class UnusedApp(val app: AppInfo, val last: Long?, val bytes: Long?)

object UnusedApps {
    private const val DAY = 86_400_000L
    /** Days without an opening, and since it was installed. */
    const val DAYS = 30

    /** Of [apps], those the user put on the phone and left alone, the longest first. [last] has the last opening of each package. */
    fun of(apps: List<AppInfo>, last: Map<String, Long>, now: Long): List<Pair<AppInfo, Long?>> {
        val since = now - DAYS * DAY
        return apps.filter { !it.isPreinstalled && it.user == 0L && it.firstInstallTime < since }.distinctBy { it.packageName }
            // Android gives 1970 for what it never saw.
            .map { it to last[it.packageName]?.takeIf { at -> at > DAY } }
            .filter { (_, at) -> at == null || at < since }
            .sortedBy { it.second ?: 0 }
    }

    fun written(last: Long?, now: Long): String {
        val days = ((now - (last ?: return "Son bir yılda açılmadı")) / DAY).toInt()
        return if (days < 60) "$days gündür açılmadı" else "${days / 30} aydır açılmadı"
    }

    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> String.format(TR, "%.1f GB", bytes / 1e9)
        else -> "${(bytes / 1_000_000).coerceAtLeast(1)} MB"
    }

    private val TR = java.util.Locale.forLanguageTag("tr-TR")
}
