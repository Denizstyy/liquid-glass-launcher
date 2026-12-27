package com.liquidglass.desktop.desktop

import java.io.File
import java.io.IOException

/** A second graphics card that programs can be started on (PRIME render offload). */
object DiscreteGpu {
    private const val NVIDIA = "0x10de"

    private val found: Map<String, String>? by lazy { environmentFor(vendors(File("/sys/class/drm")), File("/proc/driver/nvidia/version").exists()) }

    /** Variables that move a program to the other card, or null with a single card. */
    fun environment(): Map<String, String>? = found

    val available: Boolean get() = found != null

    internal fun vendors(drm: File): List<String> =
        drm.listFiles { f -> f.name.matches(Regex("card\\d+")) }.orEmpty().sortedBy { it.name }.mapNotNull {
            try {
                File(it, "device/vendor").readText().trim()
            } catch (e: IOException) {
                null
            }
        }

    internal fun environmentFor(vendors: List<String>, nvidiaDriver: Boolean): Map<String, String>? = when {
        vendors.size < 2 -> null
        // NVIDIA's own driver has its own switches; the open drivers follow DRI_PRIME.
        NVIDIA in vendors && nvidiaDriver -> mapOf(
            "__NV_PRIME_RENDER_OFFLOAD" to "1",
            "__GLX_VENDOR_LIBRARY_NAME" to "nvidia",
            "__VK_LAYER_NV_optimus" to "NVIDIA_only",
        )
        else -> mapOf("DRI_PRIME" to "1")
    }
}
