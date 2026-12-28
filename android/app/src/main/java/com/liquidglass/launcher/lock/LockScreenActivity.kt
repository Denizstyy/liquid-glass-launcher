package com.liquidglass.launcher.lock

import com.liquidglass.launcher.model.PlainGlass
import com.liquidglass.launcher.ui.components.hapticsIf
import androidx.compose.ui.platform.LocalHapticFeedback
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.model.HomeItem
import kotlinx.coroutines.flow.distinctUntilChanged
import com.liquidglass.launcher.ui.applyOrientation
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.liquidglass.launcher.AppContainer
import com.liquidglass.launcher.LauncherApplication
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.glass.GlassBackdrop
import com.liquidglass.launcher.ui.glass.LocalGlassBackdrop
import com.liquidglass.launcher.ui.glass.drawBackdrop
import com.liquidglass.launcher.ui.screens.lock.LockScreen
import com.liquidglass.launcher.ui.screens.lock.LockScreenModel
import com.liquidglass.launcher.ui.theme.LiquidGlassTheme
import com.liquidglass.launcher.ui.widgets.LocalNotificationHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Shows the Liquid Glass lock screen above the system keyguard. Swiping up asks the keyguard
 * to dismiss itself (PIN / pattern / biometrics stay the system's) and then finishes.
 */
class LockScreenActivity : ComponentActivity() {

    private val container: AppContainer by lazy { (application as LauncherApplication).container }
    private val torch by lazy { TorchController(this) }
    private val isUnlocked = MutableStateFlow(false)
    private val isPreview = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        showOverKeyguard()
        applyIntent(intent)
        if (!isPreview.value && container.lockScreenController.isKnownOff) {
            finish()
            return
        }
        if (!isPreview.value) container.lockScreenController.onLockScreenShown()

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                // Back must not reveal what is underneath; only the preview may be closed with it.
                override fun handleOnBackPressed() {
                    if (isPreview.value) finish()
                }
            },
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.lockScreenController.dismissRequests.collect { isUnlocked.value = true }
            }
        }

        val appsByPackage = container.appRepository.state.map { snapshot ->
            snapshot.apps.groupBy { it.packageKey }.mapValues { it.value.first() }
        }

        lifecycleScope.launch {
            container.preferences.settings.map { it.autoRotate }.distinctUntilChanged().collect(::applyOrientation)
        }

        val homeLists = container.preferences.layout.map { layout ->
            layout?.let(LayoutEngine::widgets).orEmpty().filterIsInstance<HomeItem.BuiltInWidget>()
        }

        setContent {
            // Until they are read there is only the wallpaper: another look, or texts that should stay hidden, would flash by.
            val loaded by container.preferences.settings.collectAsStateWithLifecycle(initialValue = null)
            val settings = loaded ?: LauncherSettings()
            val wallpaper by container.wallpaperRepository.state.collectAsStateWithLifecycle()
            val notifications by container.notificationHub.state.collectAsStateWithLifecycle()
            val media by container.notificationHub.media.collectAsStateWithLifecycle()
            val apps by appsByPackage.collectAsStateWithLifecycle(initialValue = emptyMap())
            val lists by homeLists.collectAsStateWithLifecycle(initialValue = emptyList())
            val torchOn by torch.isOn.collectAsStateWithLifecycle()
            val unlocked by isUnlocked.collectAsStateWithLifecycle()
            val preview by isPreview.collectAsStateWithLifecycle()
            val viewport = remember { mutableStateOf(IntSize.Zero) }
            val backdrop = remember(wallpaper.images) {
                GlassBackdrop(wallpaper.images.sharp, wallpaper.images.blurredSmall, viewport) { 0.5f }
            }
            val careful by container.crashGuard.careful.collectAsStateWithLifecycle()
            LiquidGlassTheme(settings = if (careful) settings.copy(plainGlass = PlainGlass.ALWAYS) else settings, palette = wallpaper.palette) {
                CompositionLocalProvider(
                    LocalGlassBackdrop provides backdrop,
                    LocalIconCache provides container.iconCache,
                    LocalHapticFeedback provides hapticsIf(settings.haptics),
                    LocalNotificationHub provides container.notificationHub,
                ) {
                    Box(Modifier.fillMaxSize().onSizeChanged { viewport.value = it }) {
                        if (backdrop.hasImage) {
                            Spacer(Modifier.fillMaxSize().drawBehind { drawBackdrop(backdrop, Offset.Zero, useBlurred = false) })
                        }
                        if (loaded != null) LockScreen(
                            model = LockScreenModel(
                                settings = settings,
                                isUnlocked = unlocked,
                                notifications = notifications,
                                media = media,
                                appsByPackage = apps,
                                torchAvailable = torch.isAvailable,
                                torchOn = torchOn,
                                preview = preview,
                                homeLists = lists,
                            ),
                            onUnlock = { onCancelled -> unlock(onCancelled) { } },
                            onOpenNotification = { key -> unlock({}) { container.notificationHub.open(key) } },
                            onDismissNotification = container.notificationHub::dismiss,
                            onPlayPause = container.notificationHub::playPause,
                            onNext = container.notificationHub::skipNext,
                            onPrevious = container.notificationHub::skipPrevious,
                            onSeek = container.notificationHub::seekTo,
                            onOpenMedia = { unlock({}) { container.notificationHub.openMediaApp() } },
                            onToggleTorch = { torch.toggle() },
                            onCamera = ::openCamera,
                            onPress = { key, button ->
                                when {
                                    // Written on the app's own screen: nobody types here before the phone is unlocked.
                                    button.takesText -> unlock({}) { container.notificationHub.open(key) }
                                    button.needsUnlock -> unlock({}) { container.notificationHub.press(key, button.index) }
                                    else -> container.notificationHub.press(key, button.index)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
        if (!isPreview.value) container.lockScreenController.onLockScreenShown()
    }

    override fun onStart() {
        super.onStart()
        torch.start()
    }

    override fun onResume() {
        super.onResume()
        isUnlocked.value = !keyguardLocked()
    }

    override fun onStop() {
        torch.stop()
        // A preview left in the background would reappear later; close it.
        if (isPreview.value && !isChangingConfigurations) finish()
        super.onStop()
    }

    private fun applyIntent(intent: Intent?) {
        isPreview.value = intent?.getBooleanExtra(EXTRA_PREVIEW, false) == true
        isUnlocked.value = !keyguardLocked()
    }

    private fun showOverKeyguard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    private fun keyguardLocked(): Boolean = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /**
     * Dismisses the keyguard if needed, then runs [afterUnlock] and closes the glass layer.
     * [onCancelled] runs when the user backs out of the PIN / biometric prompt.
     */
    private fun unlock(onCancelled: () -> Unit, afterUnlock: () -> Unit) {
        if (isPreview.value || !keyguardLocked()) {
            afterUnlock()
            finishQuietly()
            return
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null) {
            afterUnlock()
            finishQuietly()
            return
        }
        try {
            keyguard.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        afterUnlock()
                        finishQuietly()
                    }

                    override fun onDismissCancelled() = onCancelled()

                    override fun onDismissError() = onCancelled()
                },
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "requestDismissKeyguard failed", e)
            onCancelled()
        }
    }

    private fun openCamera() {
        val secure = keyguardLocked()
        val intent = Intent(if (secure) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
            if (!isPreview.value) finishQuietly()
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no camera app", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "camera refused", e)
        }
    }

    private fun finishQuietly() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    companion object {
        const val EXTRA_PREVIEW = "preview"
        private const val TAG = "LockScreenActivity"
    }
}
