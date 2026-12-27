package com.liquidglass.launcher.model

import android.content.ComponentName
import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * A launchable activity. [key] is the flattened component name and is the identity used by
 * the layout, the icon cache and search.
 */
@Immutable
@Serializable
data class AppInfo(
    val key: String,
    val packageName: String,
    val className: String,
    val label: String,
    val category: AppCategory,
    val isSystemApp: Boolean,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    /** Came with the phone, also when a store update replaced it since; [isSystemApp] is false then. */
    val isPreinstalled: Boolean = isSystemApp,
    /** The app's own name; [label] is what the user calls it. */
    val ownLabel: String = label,
) {
    val componentName: ComponentName get() = ComponentName(packageName, className)

    companion object {
        fun keyOf(packageName: String, className: String): String = "$packageName/$className"
    }
}
