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
    /** The profile it runs in, by Android's serial number: 0 is the user of the phone, others hold copies and work apps. */
    val user: Long = 0,
    /** 2, 3…: which copy of an app this is that the user of the phone has too; 0 when it is the only one. */
    val copyNumber: Int = 0,
) {
    val componentName: ComponentName get() = ComponentName(packageName, className)

    /** Tells the app from its copies: the package, with the profile in front when it is another one. */
    val packageKey: String get() = packageKeyOf(key)

    companion object {
        fun keyOf(packageName: String, className: String, user: Long = 0): String = "${packageKeyOf(packageName, user)}/$className"

        fun packageKeyOf(packageName: String, user: Long): String = if (user == 0L) packageName else "$user:$packageName"

        fun packageKeyOf(appKey: String): String = appKey.substringBefore('/')

        /** The package in a key of an app or in a package key. */
        fun packageOf(key: String): String = key.substringBefore('/').substringAfter(':')

        /** Of an app that the user of the phone has, not of a copy or a work app. */
        fun isOwn(appKey: String): Boolean = ':' !in appKey.substringBefore('/')
    }
}
