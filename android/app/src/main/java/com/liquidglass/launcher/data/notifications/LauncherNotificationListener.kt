package com.liquidglass.launcher.data.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import com.liquidglass.launcher.LauncherApplication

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

    private val refreshRunnable = Runnable { refreshNotifications() }

    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        selectController(controllers.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishMedia()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // A paused session may lose priority to one that just started playing.
            reselectIfNeeded()
            publishMedia()
        }
        override fun onSessionDestroyed() {
            activeController?.unregisterCallback(this)
            activeController = null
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

    /** Bursts (a chat app posting ten messages) collapse into one rebuild. */
    private fun scheduleRefresh() {
        if (!connected) return
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, 120L)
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
            )
        }
        target.publish(items, actions)
    }

    private fun toRaw(sbn: StatusBarNotification, ranking: Ranking?): RawNotification? {
        val n = sbn.notification ?: return null
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras?.getCharSequence(Notification.EXTRA_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT))
            ?.toString().orEmpty().trim()
        val template = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isMedia = template.contains("MediaStyle") || extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
        val ongoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0
        // The per-channel lock screen override is only readable from Android 12.
        val visibilityOverride = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ranking != null) {
            ranking.lockscreenVisibilityOverride
        } else {
            NO_VISIBILITY_OVERRIDE
        }
        val visibility = if (visibilityOverride != NO_VISIBILITY_OVERRIDE) visibilityOverride else n.visibility
        val publicExtras = n.publicVersion?.extras
        return RawNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = labelFor(sbn.packageName),
            title = title,
            text = text,
            postTime = sbn.postTime,
            groupKey = sbn.groupKey,
            isGroupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = ongoing,
            isMedia = isMedia,
            canShowBadge = ranking?.canShowBadge() ?: true,
            lockVisibility = when (visibility) {
                Notification.VISIBILITY_SECRET -> LockVisibility.SECRET
                Notification.VISIBILITY_PRIVATE -> LockVisibility.PRIVATE
                else -> LockVisibility.PUBLIC
            },
            publicTitle = publicExtras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            publicText = publicExtras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )
    }

    private fun labelFor(packageName: String): String = labelCache.getOrPut(packageName) {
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
            best?.registerCallback(controllerCallback, handler)
        }
        publishMedia()
    }

    private fun publishMedia() {
        val target = hub ?: return
        val controller = activeController
        val metadata = controller?.metadata
        if (controller == null || metadata == null) {
            target.publishMedia(controller, null)
            return
        }
        val state = controller.playbackState
        val actions = state?.actions ?: 0L
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
        val art = (metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))
            ?.let(::downscale)
        target.publishMedia(
            controller,
            MediaState(
                packageName = controller.packageName,
                appLabel = labelFor(controller.packageName),
                title = title,
                artist = artist,
                art = art?.asImageBitmap(),
                isPlaying = state?.state == PlaybackState.STATE_PLAYING || state?.state == PlaybackState.STATE_BUFFERING,
                canSkipPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
                canSkipNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            ),
        )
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
        const val TAG = "NotifListener"
        /** Value of Ranking.VISIBILITY_NO_OVERRIDE (NotificationManager.VISIBILITY_NO_OVERRIDE). */
        const val NO_VISIBILITY_OVERRIDE = -1000
    }
}
