package com.liquidglass.launcher.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class HomePage(
    val id: String,
    val items: List<HomeItem> = emptyList(),
)

/**
 * The whole persisted home arrangement. [knownAppKeys] remembers every app the launcher has
 * already seen so that apps installed while it was not running still land on the home screen,
 * while apps the user removed from home stay only in the App Library.
 */
@Immutable
@Serializable
data class LauncherLayout(
    val pages: List<HomePage> = emptyList(),
    val dock: List<HomeItem> = emptyList(),
    val knownAppKeys: Set<String> = emptySet(),
    val version: Int = CURRENT_VERSION,
) {
    companion object {
        const val CURRENT_VERSION = 1
        val Empty = LauncherLayout()
    }
}
