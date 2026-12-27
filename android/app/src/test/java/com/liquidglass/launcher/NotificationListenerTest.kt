package com.liquidglass.launcher

import android.app.Notification
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.notifications.LauncherNotificationListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationListenerTest {

    private val app = ApplicationProvider.getApplicationContext<LauncherApplication>()
    private val hub = app.container.notificationHub
    private val looper = shadowOf(Looper.getMainLooper())

    private fun connect(): LauncherNotificationListener =
        Robolectric.buildService(LauncherNotificationListener::class.java).create().get().also { it.onListenerConnected() }

    /** Two downloads that report their progress all the time must not hold back everybody's notifications. */
    @Test fun steadyUpdatesDoNotHoldBackTheList() {
        val listener = connect()
        val message = Notification.Builder(app, "c").setContentTitle("Ayşe").setContentText("Merhaba").setSmallIcon(1).build()
        shadowOf(listener).addActiveNotification("com.example.chat", 1, message)
        repeat(20) {
            listener.onNotificationPosted(null)
            looper.idleFor(Duration.ofMillis(100))
        }
        assertEquals(1, hub.state.value.lockItems.size)
    }

    /** Album art is megapixels: pausing must not read and shrink it again on the main thread. */
    @Test fun pausingKeepsTheAlbumArt() {
        val controller = MediaController(app, MediaSession(app, "t").sessionToken)
        val shadow = shadowOf(controller)
        fun song(title: String) = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Bitmap.createBitmap(2000, 2000, Bitmap.Config.ARGB_8888)).build()
        fun state(s: Int) = PlaybackState.Builder().setState(s, 0, 1f).build()
        shadow.setPackageName("com.example.music")
        shadow.setMetadata(song("Bir"))
        shadow.setPlaybackState(state(PlaybackState.STATE_PLAYING))
        shadowOf(app.getSystemService(MediaSessionManager::class.java)).addController(controller)
        connect()
        looper.idle()
        val playing = hub.media.value
        assertNotNull(playing?.art)
        assertTrue(playing!!.isPlaying)

        shadow.setPlaybackState(state(PlaybackState.STATE_PAUSED))
        shadow.executeOnPlaybackStateChanged(state(PlaybackState.STATE_PAUSED))
        looper.idle()
        val paused = hub.media.value!!
        assertEquals(playing.copy(isPlaying = false), paused)
        assertSame(playing.art, paused.art)

        shadow.setMetadata(song("İki"))
        shadow.executeOnMetadataChanged(song("İki"))
        looper.idle()
        assertEquals("İki", hub.media.value!!.title)
    }
}
