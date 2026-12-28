package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** Which lessons of the timetable widgets are told of shortly before they start. */
@Serializable
enum class LessonReminders(val displayName: String) {
    OFF("Kapalı"),
    /** Each day's first. */
    FIRST("İlk ders"),
    ALL("Her ders"),
}
