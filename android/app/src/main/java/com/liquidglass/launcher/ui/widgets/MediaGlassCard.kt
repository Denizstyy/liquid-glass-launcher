package com.liquidglass.launcher.ui.widgets

import androidx.compose.ui.platform.LocalDensity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.launcher.data.notifications.MediaState
import com.liquidglass.launcher.data.notifications.NotificationHub
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Notification/media bridge for widgets and the lock screen; null in previews and tests. */
val LocalNotificationHub = staticCompositionLocalOf<NotificationHub?> { null }

/**
 * Glass "Now Playing" card shared by the home widget and the lock screen. Shows a hint when
 * notification access is missing (media sessions are only visible to notification listeners).
 */
@Composable
fun MediaGlassCard(
    media: MediaState?,
    connected: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestAccess: (() -> Unit)? = null,
    /** Null where the song can only be looked at. */
    onSeek: ((Long) -> Unit)? = null,
) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
            val compact = maxWidth < 220.dp
            val artSize = minOf(maxHeight, 96.dp)
            // The name and artist grow with the font, the buttons don't.
            val hasProgress = media != null && media.duration > 0L && maxHeight >= 66.dp + 48.dp * LocalDensity.current.fontScale
            when {
                !connected -> Column(
                    Modifier.fillMaxSize().then(if (onRequestAccess != null) Modifier.glassTapTarget(onRequestAccess) else Modifier),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassGlyph(Glyph.Music, style.secondaryContent, size = 22.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Bildirim erişimi gerekli",
                        color = style.content,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (onRequestAccess != null && !compact) {
                        Text("İzin vermek için dokun", color = style.secondaryContent, style = MaterialTheme.typography.bodySmall)
                    }
                }
                media == null -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassGlyph(Glyph.Music, style.secondaryContent, size = 22.dp)
                    Spacer(Modifier.height(6.dp))
                    Text("Çalan bir şey yok", color = style.secondaryContent, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                compact -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Artwork(media, 40.dp, Modifier.glassTapTarget(onOpen))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(media.title, color = style.content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(media.artist.ifBlank { media.appLabel }, color = style.secondaryContent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Controls(media, onPlayPause, onNext, onPrevious, Modifier.fillMaxWidth(), small = true)
                }
                else -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(media, artSize, Modifier.glassTapTarget(onOpen))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                        Column {
                            Text(media.title, color = style.content, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                media.artist.ifBlank { media.appLabel },
                                color = style.secondaryContent,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (hasProgress) SongProgress(media, onSeek)
                        Controls(media, onPlayPause, onNext, onPrevious, Modifier.fillMaxWidth(), small = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun Artwork(media: MediaState, size: Dp, modifier: Modifier) {
    val style = LocalGlassStyle.current
    Box(
        modifier
            .size(size)
            .aspectRatio(1f)
            .clip(RoundedCornerShape(size * 0.18f))
            .background(style.content.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        val art = media.art
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            GlassGlyph(Glyph.Music, style.secondaryContent, size = size * 0.42f)
        }
    }
}

@Composable
private fun Controls(
    media: MediaState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier,
    small: Boolean,
) {
    val style = LocalGlassStyle.current
    val glyphSize = if (small) 16.dp else 20.dp
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        ControlButton(Glyph.Previous, glyphSize, enabled = media.canSkipPrevious, onClick = onPrevious, label = "Önceki")
        Box(
            Modifier
                .size(if (small) 34.dp else 42.dp)
                .clip(CircleShape)
                .background(style.content.copy(alpha = 0.16f))
                .semantics { contentDescription = if (media.isPlaying) "Duraklat" else "Oynat" }
                .glassTapTarget(onPlayPause),
            contentAlignment = Alignment.Center,
        ) {
            GlassGlyph(if (media.isPlaying) Glyph.Pause else Glyph.Play, style.content, size = glyphSize)
        }
        ControlButton(Glyph.Next, glyphSize, enabled = media.canSkipNext, onClick = onNext, label = "Sonraki")
    }
}

@Composable
private fun ControlButton(glyph: Glyph, size: Dp, enabled: Boolean, onClick: () -> Unit, label: String) {
    val style = LocalGlassStyle.current
    Box(
        Modifier
            .size(size + 18.dp)
            .semantics { contentDescription = label }
            .then(if (enabled) Modifier.glassTapTarget(onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        GlassGlyph(glyph, if (enabled) style.content else style.content.copy(alpha = 0.3f), size = size)
    }
}

/** Home screen widget wrapper: reads the hub from composition and opens settings when needed. */
@Composable
internal fun MediaHomeWidget(modifier: Modifier) {
    val hub = LocalNotificationHub.current
    val context = LocalContext.current
    if (hub == null) {
        MediaGlassCard(null, connected = false, onPlayPause = {}, onNext = {}, onPrevious = {}, onOpen = {}, modifier = modifier)
        return
    }
    val state by hub.state.collectAsStateWithLifecycle()
    val media by hub.media.collectAsStateWithLifecycle()
    MediaGlassCard(
        media = media,
        connected = state.connected,
        onPlayPause = hub::playPause,
        onNext = hub::skipNext,
        onPrevious = hub::skipPrevious,
        onOpen = { hub.openMediaApp() },
        modifier = modifier,
        onSeek = hub::seekTo,
        onRequestAccess = {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                // No settings screen on this build; the hint stays visible.
            }
        },
    )
}
