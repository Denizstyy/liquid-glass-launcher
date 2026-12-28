package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** When the launcher asks before it opens one of [LauncherSettings.focusApps]. */
@Serializable
enum class FocusMode(val displayName: String) {
    OFF("Kapalı"),
    ON("Açık"),
    /** While a lesson of a timetable widget is on. */
    LESSONS("Derste"),
}
