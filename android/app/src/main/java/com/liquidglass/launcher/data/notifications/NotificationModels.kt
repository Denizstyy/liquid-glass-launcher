package com.liquidglass.launcher.data.notifications

import android.app.Notification
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

/** How much of a notification may be shown while the device is locked. */
enum class LockVisibility { PUBLIC, PRIVATE, SECRET }

/** One of the buttons an app puts under its notification, such as "Okundu" or "Yanıtla". */
@Immutable
data class NotificationButton(
    /** Its place among the notification's own actions. */
    val index: Int,
    val title: String,
    /** Wants words to send back. */
    val takesText: Boolean,
    /** Opens something, or may only be used by whoever can unlock the phone. */
    val needsUnlock: Boolean,
)

/**
 * Platform-free snapshot of one posted notification. Built by the listener service from a
 * StatusBarNotification so the filtering rules below can be unit tested on the JVM.
 */
@Immutable
data class RawNotification(
    val key: String,
    /** [com.liquidglass.launcher.model.AppInfo.packageKey]: a copy of an app has notifications of its own. */
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val groupKey: String?,
    val isGroupSummary: Boolean,
    val isOngoing: Boolean,
    val isMedia: Boolean,
    val canShowBadge: Boolean,
    val lockVisibility: LockVisibility,
    /** Title/text of Notification.publicVersion, used when [lockVisibility] is PRIVATE. */
    val publicTitle: String?,
    val publicText: String?,
    val buttons: List<NotificationButton> = emptyList(),
)

/** A notification ready to render on the lock screen. */
@Immutable
data class LockNotification(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val redacted: Boolean,
    /** Only where the notification is shown in full. */
    val buttons: List<NotificationButton> = emptyList(),
) {
    /** Tells that something came and from which app, and nothing of what it says. */
    fun withoutContent(): LockNotification = copy(title = "", text = "İçerik gizli", redacted = true, buttons = emptyList())
}

/** The notifications of one app, newest first. */
@Immutable
data class NotificationGroup(val packageName: String, val items: List<LockNotification>)

/** One group per app, in the order of their newest notification. */
fun List<LockNotification>.byApp(): List<NotificationGroup> = groupBy { it.packageName }.map { (app, items) -> NotificationGroup(app, items) }

@Immutable
data class NotificationsState(
    /** True while the user has granted notification access and the listener is bound. */
    val connected: Boolean = false,
    val lockItems: List<LockNotification> = emptyList(),
    /** What each app has posted, newest first, in full: only for the unlocked home screen. */
    val byPackage: Map<String, List<LockNotification>> = emptyMap(),
    /** Unread counts per package for icon badges. */
    val badges: Map<String, Int> = emptyMap(),
)

@Immutable
data class MediaState(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    val isPlaying: Boolean,
    val canSkipPrevious: Boolean,
    val canSkipNext: Boolean,
    /** Milliseconds; 0 when the app does not tell, as for live radio. */
    val duration: Long = 0L,
    /** Where the song was at [positionAt] (SystemClock.elapsedRealtime). */
    val position: Long = 0L,
    val positionAt: Long = 0L,
    /** Song seconds per second; 0 while it stands still. */
    val speed: Float = 0f,
    val canSeek: Boolean = false,
) {
    /** Where the song is at [now]. */
    fun positionAt(now: Long): Long = (position + ((now - positionAt).coerceAtLeast(0L) * speed).toLong()).coerceIn(0L, duration.coerceAtLeast(0L))
}

/** Pure rules shared by the listener and tests. */
object NotificationRules {

    /**
     * What the lock screen may show of a notification. Nearly every one says PRIVATE by itself, which Android
     * takes as "hide it if the user wants that": without a word of the user's in [allowed] all of it is shown.
     */
    fun visibility(app: Int, allowed: Int): LockVisibility = when {
        app == Notification.VISIBILITY_SECRET || allowed == Notification.VISIBILITY_SECRET -> LockVisibility.SECRET
        allowed == Notification.VISIBILITY_PRIVATE -> LockVisibility.PRIVATE
        else -> LockVisibility.PUBLIC
    }

    /**
     * Badge count per package: no ongoing/foreground items, no muted channels. A group summary only
     * counts when it is all the app has posted (some apps post nothing else).
     */
    fun badges(items: List<RawNotification>, ownPackage: String): Map<String, Int> {
        val counted = items.filter { it.packageName != ownPackage && !it.isOngoing && !it.isMedia && it.canShowBadge }
        val counts = counted.filter { !it.isGroupSummary }.groupingBy { it.packageName }.eachCount()
        return counted.associate { it.packageName to 1 } + counts
    }

    /**
     * Items for the lock screen, newest first. Secret notifications are dropped, private ones
     * show their public version or are redacted, and a group summary is only shown when none
     * of its children are present (some apps post only the summary).
     */
    fun lockItems(items: List<RawNotification>, limit: Int = 30): List<LockNotification> =
        // Its own too: the reminder of what is to be done. The notification of the service runs on and is secret.
        shown(items)
            .filter { it.lockVisibility != LockVisibility.SECRET }
            .filter { it.title.isNotBlank() || it.text.isNotBlank() || it.lockVisibility == LockVisibility.PRIVATE }
            .take(limit)
            .map { n ->
                if (n.lockVisibility == LockVisibility.PRIVATE) {
                    val hasPublic = !n.publicTitle.isNullOrBlank() || !n.publicText.isNullOrBlank()
                    LockNotification(
                        key = n.key,
                        packageName = n.packageName,
                        appLabel = n.appLabel,
                        title = if (hasPublic) n.publicTitle.orEmpty() else n.appLabel,
                        text = if (hasPublic) n.publicText.orEmpty() else "İçerik gizli",
                        postTime = n.postTime,
                        redacted = !hasPublic,
                    )
                } else {
                    n.inFull()
                }
            }
            .toList()

    /** Items for the menus of the apps on the unlocked home screen, newest first, nothing hidden. */
    fun byPackage(items: List<RawNotification>, ownPackage: String): Map<String, List<LockNotification>> =
        shown(items).filter { it.packageName != ownPackage }.filter { it.title.isNotBlank() || it.text.isNotBlank() }.map { it.inFull() }.groupBy { it.packageName }

    private fun RawNotification.inFull() = LockNotification(key, packageName, appLabel, title, text, postTime, redacted = false, buttons = buttons)

    /** Newest first, without what runs on (calls, music, downloads) and without summaries that repeat others. */
    private fun shown(items: List<RawNotification>): Sequence<RawNotification> {
        val groupsWithChildren = items.filter { !it.isGroupSummary && it.groupKey != null }.mapNotNull { it.groupKey }.toHashSet()
        return items.asSequence()
            .filter { !it.isOngoing && !it.isMedia }
            .filter { !(it.isGroupSummary && it.groupKey != null && it.groupKey in groupsWithChildren) }
            .sortedByDescending { it.postTime }
    }
}
