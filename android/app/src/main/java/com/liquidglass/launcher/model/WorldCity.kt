package com.liquidglass.launcher.model

/** Cities offered for the world clock widget. */
enum class WorldCity(val displayName: String, val zone: String) {
    ISTANBUL("İstanbul", "Europe/Istanbul"),
    LONDON("Londra", "Europe/London"),
    PARIS("Paris", "Europe/Paris"),
    BERLIN("Berlin", "Europe/Berlin"),
    AMSTERDAM("Amsterdam", "Europe/Amsterdam"),
    ROME("Roma", "Europe/Rome"),
    MADRID("Madrid", "Europe/Madrid"),
    ATHENS("Atina", "Europe/Athens"),
    MOSCOW("Moskova", "Europe/Moscow"),
    BAKU("Bakü", "Asia/Baku"),
    DUBAI("Dubai", "Asia/Dubai"),
    RIYADH("Riyad", "Asia/Riyadh"),
    TASHKENT("Taşkent", "Asia/Tashkent"),
    DELHI("Yeni Delhi", "Asia/Kolkata"),
    BANGKOK("Bangkok", "Asia/Bangkok"),
    SINGAPORE("Singapur", "Asia/Singapore"),
    BEIJING("Pekin", "Asia/Shanghai"),
    SEOUL("Seul", "Asia/Seoul"),
    TOKYO("Tokyo", "Asia/Tokyo"),
    SYDNEY("Sidney", "Australia/Sydney"),
    AUCKLAND("Auckland", "Pacific/Auckland"),
    CAIRO("Kahire", "Africa/Cairo"),
    JOHANNESBURG("Johannesburg", "Africa/Johannesburg"),
    SAO_PAULO("São Paulo", "America/Sao_Paulo"),
    NEW_YORK("New York", "America/New_York"),
    CHICAGO("Chicago", "America/Chicago"),
    DENVER("Denver", "America/Denver"),
    LOS_ANGELES("Los Angeles", "America/Los_Angeles"),
    ;

    companion object {
        const val MAX_SHOWN = 4
        val DEFAULT = listOf(LONDON.name, NEW_YORK.name, TOKYO.name, SYDNEY.name)

        /** Known cities, each once, as many as the widget holds. Names from a newer version are dropped. */
        fun of(names: List<String>): List<WorldCity> =
            names.mapNotNull { name -> entries.firstOrNull { it.name == name } }.distinct().take(MAX_SHOWN)
    }
}
