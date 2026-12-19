package com.liquidglass.launcher.lock

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * A 1×1 px, fully transparent, untouchable overlay window kept while the lock service runs.
 *
 * Some Android versions and OEM builds only let an app start an activity from the background
 * when it holds "display over other apps" *and* currently has a visible overlay window. Keeping
 * this invisible anchor attached satisfies both forms of the rule. It never takes focus or
 * touches, so it cannot interfere with other apps.
 */
internal class OverlayAnchor(context: Context) {

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private var view: View? = null

    val isAttached: Boolean get() = view?.isAttachedToWindow == true

    /** Adds the anchor if permitted and missing. Safe to call repeatedly. */
    fun ensure() {
        if (view != null) return
        if (!Settings.canDrawOverlays(appContext) || windowManager == null) return
        val anchor = View(appContext)
        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "LiquidGlassLockAnchor"
        }
        try {
            windowManager.addView(anchor, params)
            view = anchor
        } catch (e: RuntimeException) {
            // BadTokenException / SecurityException when the permission was just revoked.
            Log.w(TAG, "overlay anchor refused", e)
        }
    }

    fun remove() {
        val current = view ?: return
        view = null
        try {
            windowManager?.removeViewImmediate(current)
        } catch (e: RuntimeException) {
            Log.w(TAG, "overlay anchor removal failed", e)
        }
    }

    private companion object {
        const val TAG = "OverlayAnchor"
    }
}
