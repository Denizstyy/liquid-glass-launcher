package com.liquidglass.launcher.data.notifications

import android.content.Intent
import android.app.RemoteInput
import android.app.Notification
import android.app.ActivityOptions
import android.app.PendingIntent
import android.media.session.MediaController
import android.os.Build
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide bridge between [LauncherNotificationListener] (created by the system) and the
 * UI. All mutation happens on the main thread, where listener callbacks are delivered.
 */
class NotificationHub(private val ownPackage: String) {

    private val _state = MutableStateFlow(NotificationsState())
    val state: StateFlow<NotificationsState> = _state.asStateFlow()

    private val _media = MutableStateFlow<MediaState?>(null)
    val media: StateFlow<MediaState?> = _media.asStateFlow()

    private var listener: LauncherNotificationListener? = null
    private var actions: Map<String, NotificationAction> = emptyMap()
    private var mediaController: MediaController? = null

    internal class NotificationAction(val contentIntent: PendingIntent?, val autoCancel: Boolean, val clearable: Boolean, val buttons: List<Notification.Action> = emptyList())

    internal fun attach(service: LauncherNotificationListener) {
        listener = service
        _state.value = _state.value.copy(connected = true)
    }

    internal fun detach(service: LauncherNotificationListener) {
        if (listener !== service) return
        listener = null
        actions = emptyMap()
        mediaController = null
        _state.value = NotificationsState(connected = false)
        _media.value = null
    }

    internal fun publish(items: List<RawNotification>, newActions: Map<String, NotificationAction>) {
        actions = newActions
        _state.value = NotificationsState(
            connected = true,
            lockItems = NotificationRules.lockItems(items, ownPackage),
            byPackage = NotificationRules.byPackage(items, ownPackage),
            badges = NotificationRules.badges(items, ownPackage),
        )
    }

    internal fun publishMedia(controller: MediaController?, media: MediaState?) {
        mediaController = controller
        _media.value = media
    }

    /** Fires the notification's content intent. Returns false if it has none or it was cancelled. */
    fun open(key: String): Boolean {
        val action = actions[key] ?: return false
        val intent = action.contentIntent ?: return false
        return try {
            intent.send(null, 0, null, null, null, null, launchOptions())
            if (action.autoCancel) dismiss(key)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "open failed", e)
            false
        }
    }

    /** Presses one of the notification's own buttons, with [answer] when it takes text. False when it is gone. */
    fun press(key: String, index: Int, answer: String? = null): Boolean {
        val context = listener ?: return false
        val button = actions[key]?.buttons?.getOrNull(index) ?: return false
        val intent = button.actionIntent ?: return false
        val filled = answer?.let { text ->
            val inputs = button.remoteInputs ?: return false
            Intent().also { fill ->
                RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { inputs.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, text) } })
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
            }
        }
        return try {
            intent.send(context, 0, filled, null, null, null, launchOptions())
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "button failed", e)
            false
        }
    }

    fun canOpen(key: String): Boolean = actions[key]?.contentIntent != null

    fun dismiss(key: String) {
        if (actions[key]?.clearable == false) return
        try {
            listener?.cancelNotification(key)
        } catch (e: RuntimeException) {
            Log.w(TAG, "cancel failed", e)
        }
    }

    fun playPause() = transport { controls ->
        if (_media.value?.isPlaying == true) controls.pause() else controls.play()
    }

    fun skipNext() = transport { it.skipToNext() }

    fun skipPrevious() = transport { it.skipToPrevious() }

    fun seekTo(position: Long) = transport { it.seekTo(position) }

    fun openMediaApp(): Boolean {
        val intent = mediaController?.sessionActivity ?: return false
        return try {
            intent.send(null, 0, null, null, null, null, launchOptions())
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        } catch (e: RuntimeException) {
            false
        }
    }

    private inline fun transport(block: (MediaController.TransportControls) -> Unit) {
        val controller = mediaController ?: return
        try {
            block(controller.transportControls)
        } catch (e: RuntimeException) {
            // Session died between the state update and the tap.
            Log.w(TAG, "media control failed", e)
        }
    }

    /** Android 14+ requires the (foreground) sender to lend its right to start activities. */
    private fun launchOptions(): Bundle? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA -> ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
            .toBundle()
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            @Suppress("DEPRECATION")
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        }
        else -> null
    }

    private companion object {
        const val TAG = "NotificationHub"
    }
}
