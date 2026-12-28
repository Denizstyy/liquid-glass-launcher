package com.liquidglass.launcher.data.notifications

import android.provider.Settings
import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import com.liquidglass.launcher.AppContainer
import com.liquidglass.launcher.LauncherApplication
import com.liquidglass.launcher.model.AppInfo

/**
 * Feeds [NotificationHub] with active notifications (badges, lock screen list) and the current
 * media session. Only runs while the user has granted notification access.
 */
class LauncherNotificationListener : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private val labelCache = HashMap<String, String>()
    private var connected = false

    private val hub: NotificationHub?
        get() = (application as? LauncherApplication)?.takeIf { it.isContainerReady }?.container?.notificationHub

    private val refreshRunnable = Runnable {
        refreshDueAt = 0L
        refreshNotifications()
    }

    /** The latest the waiting refresh may run (uptime); 0 while none waits. */
    private var refreshDueAt = 0L

    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    /** What [activeController] plays; null until read. Reading it copies and shrinks the album art. */
    private var song: Song? = null

    private class Song(val title: String, val artist: String, val art: ImageBitmap?, val duration: Long)

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        selectController(controllers.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            song = null
            publishMedia()
        }
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // A paused session may lose priority to one that just started playing.
            reselectIfNeeded()
        }
        override fun onSessionDestroyed() {
            activeController?.unregisterCallback(this)
            activeController = null
            song = null
            reselectIfNeeded()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        hub?.attach(this)
        refreshNotifications()
        startMedia()
    }

    override fun onListenerDisconnected() {
        connected = false
        handler.removeCallbacks(refreshRunnable)
        refreshDueAt = 0L
        stopMedia()
        hub?.detach(this)
        super.onListenerDisconnected()
        // Ask to be bound again (e.g. after the system killed the listener under memory pressure).
        try {
            requestRebind(ComponentName(this, LauncherNotificationListener::class.java))
        } catch (e: RuntimeException) {
            Log.w(TAG, "requestRebind failed", e)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = scheduleRefresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = scheduleRefresh()

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = scheduleRefresh()

    override fun onDestroy() {
        handler.removeCallbacks(refreshRunnable)
        stopMedia()
        hub?.detach(this)
        super.onDestroy()
    }

    /**
     * Bursts (a chat app posting ten messages) collapse into one rebuild. A burst that does not end
     * (downloads reporting their progress) still gets one every [MAX_WAIT_MS].
     */
    private fun scheduleRefresh() {
        if (!connected) return
        val now = SystemClock.uptimeMillis()
        if (refreshDueAt == 0L) refreshDueAt = now + MAX_WAIT_MS
        handler.removeCallbacks(refreshRunnable)
        handler.postAtTime(refreshRunnable, minOf(now + QUIET_MS, refreshDueAt))
    }

    private fun refreshNotifications() {
        val target = hub ?: return
        if (!connected) return
        val active: Array<StatusBarNotification> = try {
            activeNotifications ?: emptyArray()
        } catch (e: SecurityException) {
            // Access revoked while connected.
            return
        } catch (e: RuntimeException) {
            Log.w(TAG, "activeNotifications failed", e)
            return
        }
        val ranking = try {
            currentRanking
        } catch (e: RuntimeException) {
            null
        }
        val items = ArrayList<RawNotification>(active.size)
        val actions = HashMap<String, NotificationHub.NotificationAction>(active.size)
        val reusable = Ranking()
        for (sbn in active) {
            val raw = toRaw(sbn, ranking?.takeIf { it.getRanking(sbn.key, reusable) }?.let { reusable }) ?: continue
            items += raw
            val n = sbn.notification
            actions[sbn.key] = NotificationHub.NotificationAction(
                contentIntent = n.contentIntent,
                autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
                clearable = sbn.isClearable,
                buttons = n.actions?.toList().orEmpty(),
            )
        }
        target.publish(items, actions)
    }

    /** What the phone's own settings say about the content of notifications on the lock screen; before Android 12 only. */
    private val showsContent: Boolean
        get() = try {
            listOf("lock_screen_show_notifications", "lock_screen_allow_private_notifications").all { Settings.Secure.getInt(contentResolver, it, 0) != 0 }
        } catch (e: RuntimeException) {
            false
        }

    private fun toRaw(sbn: StatusBarNotification, ranking: Ranking?): RawNotification? {
        val n = sbn.notification ?: return null
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras?.getCharSequence(Notification.EXTRA_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull())
            ?.toString().orEmpty().trim()
        val template = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isMedia = template.contains("MediaStyle") || extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
        val ongoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0
        // From Android 12 on it tells in one what the user allows: for the phone, the app and the channel.
        val allowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ranking?.lockscreenVisibilityOverride ?: n.visibility
        } else {
            val channel = ranking?.channel?.lockscreenVisibility ?: n.visibility
            if (channel == NO_VISIBILITY_OVERRIDE && n.visibility == Notification.VISIBILITY_PRIVATE && !showsContent) Notification.VISIBILITY_PRIVATE else channel
        }
        val publicExtras = n.publicVersion?.extras
        val packageKey = AppInfo.packageKeyOf(sbn.packageName, container()?.profiles?.numberOf(sbn.user) ?: 0L)
        return RawNotification(
            key = sbn.key,
            packageName = packageKey,
            appLabel = labelFor(packageKey),
            title = title,
            text = text,
            postTime = sbn.postTime,
            groupKey = sbn.groupKey,
            isGroupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = ongoing,
            isMedia = isMedia,
            canShowBadge = ranking?.canShowBadge() ?: true,
            lockVisibility = NotificationRules.visibility(n.visibility, allowed),
            publicTitle = publicExtras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            publicText = publicExtras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            buttons = buttonsOf(n),
        )
    }

    private fun buttonsOf(notification: Notification): List<NotificationButton> =
        notification.actions?.toList().orEmpty().mapIndexedNotNull { index, action ->
            val title = action?.title?.toString()?.trim().orEmpty()
            val intent = action?.actionIntent
            if (title.isEmpty() || intent == null) return@mapIndexedNotNull null
            NotificationButton(
                index = index,
                title = title,
                takesText = action.remoteInputs?.any { it.allowFreeFormInput } == true,
                // Before Android 12 there is no telling.
                needsUnlock = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || action.isAuthenticationRequired || intent.isActivity,
            )
        }.take(MAX_BUTTONS)

    /** The phone's language may have changed, and with it the names. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        labelCache.clear()
        scheduleRefresh()
    }

    private fun container(): AppContainer? = (application as? LauncherApplication)?.takeIf { it.isContainerReady }?.container

    /** The name the user gave the app, when all of the app goes by it; a copy goes by its number. */
    private fun givenName(packageKey: String): String? =
        container()?.appRepository?.state?.value?.apps?.filter { it.packageKey == packageKey }?.singleOrNull()?.takeIf { it.label != it.ownLabel || it.user != 0L }?.label

    private fun labelFor(packageKey: String): String = givenName(packageKey) ?: labelCache.getOrPut(packageKey) {
        val packageName = AppInfo.packageOf(packageKey)
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        } catch (e: RuntimeException) {
            packageName
        }
    }

    // ---------------------------------------------------------------- media

    private fun startMedia() {
        val manager = getSystemService(MediaSessionManager::class.java) ?: return
        sessionManager = manager
        val component = ComponentName(this, LauncherNotificationListener::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            selectController(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.w(TAG, "media sessions not accessible", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "media sessions failed", e)
        }
    }

    private fun stopMedia() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (e: RuntimeException) {
            // Already gone.
        }
        sessionManager = null
        activeController?.unregisterCallback(controllerCallback)
        activeController = null
        song = null
        hub?.publishMedia(null, null)
    }

    private fun reselectIfNeeded() {
        val manager = sessionManager ?: return
        try {
            selectController(manager.getActiveSessions(ComponentName(this, LauncherNotificationListener::class.java)))
        } catch (e: RuntimeException) {
            Log.w(TAG, "getActiveSessions failed", e)
        }
    }

    private fun selectController(controllers: List<MediaController>) {
        val best = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull { it.metadata != null }
        if (best?.sessionToken != activeController?.sessionToken) {
            activeController?.unregisterCallback(controllerCallback)
            activeController = best
            song = null
            best?.registerCallback(controllerCallback, handler)
        }
        publishMedia()
    }

    private fun publishMedia() {
        val target = hub ?: return
        val controller = activeController
        val playing = song ?: controller?.metadata?.let(::readSong)
        song = playing
        if (controller == null || playing == null) {
            target.publishMedia(controller, null)
            return
        }
        val state = controller.playbackState
        val actions = state?.actions ?: 0L
        target.publishMedia(
            controller,
            MediaState(
                packageName = controller.packageName,
                appLabel = labelFor(controller.packageName),
                title = playing.title,
                artist = playing.artist,
                art = playing.art,
                isPlaying = state?.state == PlaybackState.STATE_PLAYING || state?.state == PlaybackState.STATE_BUFFERING,
                canSkipPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
                canSkipNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
                duration = if (state == null || state.position < 0) 0L else playing.duration,
                position = state?.position ?: 0L,
                positionAt = state?.lastPositionUpdateTime ?: 0L,
                speed = if (state?.state == PlaybackState.STATE_PLAYING) state.playbackSpeed else 0f,
                canSeek = actions and PlaybackState.ACTION_SEEK_TO != 0L,
            ),
        )
    }

    private fun readSong(metadata: MediaMetadata): Song {
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
        val art = (metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))
            ?.let(::downscale)
        return Song(title, artist, art?.asImageBitmap(), metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L))
    }

    /** Album art can be several megapixels; the UI never needs more than ~512px. */
    private fun downscale(src: Bitmap): Bitmap? = try {
        if (src.isRecycled) {
            null
        } else {
            val max = 512
            val largest = maxOf(src.width, src.height)
            val bitmap = if (largest <= max) src else src.scale(src.width * max / largest, src.height * max / largest)
            if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        }
    } catch (e: RuntimeException) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private companion object {
        /** As many as Android itself shows. */
        const val MAX_BUTTONS = 3
        const val TAG = "NotifListener"
        const val QUIET_MS = 120L
        const val MAX_WAIT_MS = 500L
        /** Value of Ranking.VISIBILITY_NO_OVERRIDE (NotificationManager.VISIBILITY_NO_OVERRIDE). */
        const val NO_VISIBILITY_OVERRIDE = -1000
    }
}
