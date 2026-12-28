package com.liquidglass.launcher.ui.widgets

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liquidglass.launcher.data.registerSystemReceiver
import com.liquidglass.launcher.data.unregisterSystemReceiver
import com.liquidglass.launcher.lock.TorchController
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** In the order they are given a place. */
enum class PhoneControl(val label: String, val glyph: Glyph) {
    TORCH("Fener", Glyph.Flashlight),
    QUIET("Titreşim", Glyph.Bell),
    WIFI("Wi-Fi", Glyph.Wifi),
    LOCK("Kilitle", Glyph.LockClosed),
    BLUETOOTH("Bluetooth", Glyph.Bluetooth),
    VOLUME("Ses", Glyph.Volume),
    CAMERA("Kamera", Glyph.Camera),
    ALARM("Alarmlar", Glyph.Alarm),
}

/** Turns the screen off; null where Android has no way to. */
val LocalLockScreen = staticCompositionLocalOf<(() -> Unit)?> { null }

/** False where a widget is only looked at. */
val LocalControlsWork = staticCompositionLocalOf { true }

/** How many of [count] buttons go side by side, and how many rows there are, in a place of this size in dp. */
internal fun controlGrid(width: Float, height: Float, count: Int): Pair<Int, Int> {
    val columns = (width / 62f).toInt().coerceIn(1, 4)
    val rows = (height / 58f).toInt().coerceIn(1, 4)
    return columns to minOf(rows, (count + columns - 1) / columns)
}

/** Buttons for what the phone does. Android lets apps only open the page for the radios. */
@Composable
internal fun ControlsWidget(modifier: Modifier) {
    val context = LocalContext.current
    val works = LocalControlsWork.current
    val lock = LocalLockScreen.current
    // Looking for the flash asks the camera service, which can take its time.
    val torch by produceState<TorchController?>(null, context) {
        value = withContext(Dispatchers.IO) { TorchController(context) }.takeIf { it.isAvailable }
    }
    val nothing = remember { MutableStateFlow(false) }
    val torchOn by (torch?.isOn ?: nothing).collectAsStateWithLifecycle()
    DisposableEffect(torch) {
        torch?.start()
        onDispose { torch?.stop() }
    }
    val quiet = rememberQuiet()
    val shown = PhoneControl.entries.filter { (it != PhoneControl.TORCH || torch != null) && (it != PhoneControl.LOCK || lock != null) }
    ControlsCard(
        shown = shown,
        on = setOfNotNull(PhoneControl.TORCH.takeIf { torchOn }, PhoneControl.QUIET.takeIf { quiet }),
        onTap = { control ->
            when {
                !works -> Unit
                control == PhoneControl.TORCH -> if (torch?.toggle() != true) say(context, "Fener açılamadı; kamera kullanılıyor olabilir")
                control == PhoneControl.LOCK -> lock?.invoke()
                else -> use(context, control)
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun ControlsCard(shown: List<PhoneControl>, on: Set<PhoneControl>, onTap: (PhoneControl) -> Unit, modifier: Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(26.dp), pressScaleFactor = 1f) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
            val (columns, rows) = controlGrid(maxWidth.value, maxHeight.value, shown.size)
            val place = maxHeight / rows
            val named = place >= 72.dp
            val button = minOf(maxWidth / columns - 12.dp, place - if (named) 26.dp else 8.dp).coerceIn(30.dp, 54.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                shown.take(columns * rows).chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { control ->
                            val isOn = control in on
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(button)
                                        .pressBounce(0.88f)
                                        .clip(CircleShape)
                                        .background(if (isOn) style.accent else style.content.copy(alpha = 0.14f))
                                        .semantics {
                                            contentDescription = control.label
                                            if (control == PhoneControl.TORCH || control == PhoneControl.QUIET) stateDescription = if (isOn) "Açık" else "Kapalı"
                                        }
                                        .glassTapTarget { onTap(control) },
                                    contentAlignment = Alignment.Center,
                                ) { GlassGlyph(control.glyph, if (isOn) Color.White else style.content, size = button * 0.42f) }
                                if (named) {
                                    Text(
                                        control.label,
                                        color = style.content,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
                                    )
                                }
                            }
                        }
                        // The last row keeps the places of a full one.
                        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Whether calls only vibrate or are silent, as it changes. */
@Composable
private fun rememberQuiet(): Boolean {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    fun read() = audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
    var quiet by remember { mutableStateOf(read()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                quiet = read()
            }
        }
        context.registerSystemReceiver(receiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))
        onDispose { context.unregisterSystemReceiver(receiver) }
    }
    return quiet
}

private fun say(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

private fun use(context: Context, control: PhoneControl) {
    val audio = context.getSystemService(AudioManager::class.java)
    when (control) {
        PhoneControl.QUIET -> try {
            audio?.ringerMode = if (audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
        } catch (e: SecurityException) {
            say(context, "Rahatsız Etme açıkken Android bunu değiştirmeye izin vermiyor")
        }
        PhoneControl.VOLUME -> audio?.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME, AudioManager.STREAM_MUSIC, AudioManager.FLAG_SHOW_UI)
        PhoneControl.WIFI -> open(context, Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS), "Wi-Fi ayarı açılamadı")
        PhoneControl.BLUETOOTH -> open(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth ayarı açılamadı")
        PhoneControl.CAMERA -> open(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Kamera uygulaması bulunamadı")
        PhoneControl.ALARM -> open(context, Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), "Saat uygulaması bulunamadı")
        PhoneControl.TORCH, PhoneControl.LOCK -> Unit
    }
}

private fun open(context: Context, intent: Intent, failure: String) = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
} catch (e: ActivityNotFoundException) {
    say(context, failure)
} catch (e: SecurityException) {
    say(context, failure)
}
