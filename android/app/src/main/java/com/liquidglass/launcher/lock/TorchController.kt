package com.liquidglass.launcher.lock

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Flashlight via CameraManager torch mode (no CAMERA permission needed). */
class TorchController(context: Context) {

    private val manager: CameraManager? = context.applicationContext.getSystemService(CameraManager::class.java)
    private val cameraId: String? = findTorchCamera()

    private val _isOn = MutableStateFlow(false)
    val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    val isAvailable: Boolean get() = cameraId != null

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) _isOn.value = enabled
        }

        override fun onTorchModeUnavailable(id: String) {
            if (id == cameraId) _isOn.value = false
        }
    }

    private var registered = false

    fun start() {
        if (registered || manager == null || cameraId == null) return
        try {
            manager.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
            registered = true
        } catch (e: RuntimeException) {
            Log.w(TAG, "torch callback failed", e)
        }
    }

    fun stop() {
        if (!registered) return
        try {
            manager?.unregisterTorchCallback(callback)
        } catch (e: RuntimeException) {
            // Already gone.
        }
        registered = false
    }

    fun toggle(): Boolean = set(!_isOn.value)

    /** False when there is no torch or another app holds the camera. */
    fun set(on: Boolean): Boolean {
        val id = cameraId ?: return false
        return try {
            manager?.setTorchMode(id, on)
            true
        } catch (e: CameraAccessException) {
            // Camera in use by another app.
            false
        } catch (e: RuntimeException) {
            false
        }
    }

    private fun findTorchCamera(): String? = try {
        val ids = manager?.cameraIdList.orEmpty()
        val withFlash = ids.filter { id ->
            manager?.getCameraCharacteristics(id)?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        withFlash.firstOrNull { id ->
            manager?.getCameraCharacteristics(id)?.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: withFlash.firstOrNull()
    } catch (e: CameraAccessException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    private companion object {
        const val TAG = "Torch"
    }
}
