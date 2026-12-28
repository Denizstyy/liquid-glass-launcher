package com.liquidglass.launcher.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import com.liquidglass.launcher.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** The launcher starts without what most likely makes it crash: other apps' widgets, and glass drawn by the GPU's own programs. */
val LocalCarefulStart = staticCompositionLocalOf { false }

/**
 * Keeps a crash from locking the user out of the phone. Android starts a home screen again at once, so
 * one that crashes while it starts would do so forever: after [LIMIT] such crashes in a row it starts
 * carefully, until [tryAgain]. Also keeps the last crash's report, which never leaves the phone by itself.
 */
class CrashGuard(
    private val dir: File,
    private val version: Int = BuildConfig.VERSION_CODE,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    /** Why Android says the launcher ended last time, when it was a crash no handler here gets to see. */
    private val hiddenCrash: () -> String? = { null },
) {
    private val marks = File(dir, "acilis")
    private val reportFile = File(dir, "son.txt")

    private var crashes = 0
    private var riskySince = 0L
    private var settling: Job? = null

    private val _careful = MutableStateFlow(false)
    /** True until the user wants everything back. */
    val careful: StateFlow<Boolean> = _careful.asStateFlow()

    private val _report = MutableStateFlow<String?>(null)
    /** What the last crash looked like. */
    val report: StateFlow<String?> = _report.asStateFlow()

    /** Reads how the last starts ended; from now on this one counts as starting. */
    fun begin() {
        val (storedVersion, storedCrashes, starting) = readMarks()
        // A new version may well have mended it.
        crashes = if (storedVersion == version) storedCrashes else 0
        if (starting == 1) {
            hiddenCrash()?.let {
                crashes++
                writeReport(it)
            }
        }
        _careful.value = crashes >= LIMIT
        _report.value = try {
            if (reportFile.exists()) reportFile.readText() else null
        } catch (e: IOException) {
            null
        }
        riskySince = elapsed()
        writeMarks(starting = true)
    }

    /** Remembers a crash before the usual end of the process. */
    fun install() {
        val usual = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                crashed(error)
            } catch (e: Throwable) {
                Log.e(TAG, "The crash could not be noted", e)
            }
            usual?.uncaughtException(thread, error)
        }
    }

    @Synchronized
    internal fun crashed(error: Throwable) {
        crashes = if (elapsed() - riskySince < STARTING_MS) crashes + 1 else if (_careful.value) crashes else 0
        writeMarks(starting = false)
        writeReport(error.stackTraceToString())
    }

    /** Once the start has gone well for a while, earlier crashes no longer count. */
    fun watch(scope: CoroutineScope) {
        settling?.cancel()
        settling = scope.launch {
            delay(STARTING_MS)
            settled()
        }
    }

    @Synchronized
    internal fun settled() {
        // What was left out is still untried.
        if (!_careful.value) crashes = 0
        writeMarks(starting = false)
    }

    /** Everything back; one more crash now is enough to do without it again. */
    fun tryAgain(scope: CoroutineScope) {
        crashes = LIMIT - 1
        riskySince = elapsed()
        writeMarks(starting = true)
        _careful.value = false
        watch(scope)
    }

    fun forgetReport() {
        reportFile.delete()
        _report.value = null
    }

    private fun writeReport(text: String) = write(
        reportFile,
        "Liquid Glass ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH.mm")) + "\n\n" + text.take(MAX_REPORT),
    )

    private fun readMarks(): Triple<Int, Int, Int> = try {
        val parts = if (marks.exists()) marks.readText().trim().split(' ').map(String::toInt) else emptyList()
        if (parts.size == 3) Triple(parts[0], parts[1], parts[2]) else Triple(version, 0, 0)
    } catch (e: IOException) {
        Triple(version, 0, 0)
    } catch (e: NumberFormatException) {
        Triple(version, 0, 0)
    }

    private fun writeMarks(starting: Boolean) = write(marks, "$version $crashes ${if (starting) 1 else 0}")

    private fun write(file: File, text: String) {
        try {
            dir.mkdirs()
            file.writeText(text)
        } catch (e: IOException) {
            Log.w(TAG, "${file.name} could not be written", e)
        }
    }

    companion object {
        private const val TAG = "CrashGuard"
        internal const val LIMIT = 2
        internal const val STARTING_MS = 20_000L
        private const val MAX_REPORT = 12_000

        /** Crashes in native code (a graphics driver, mostly) end the process with no exception; Android 11+ tells of them. */
        fun hiddenCrash(context: Context): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return try {
                val last = context.getSystemService(ActivityManager::class.java)
                    ?.getHistoricalProcessExitReasons(null, 0, 5)
                    ?.firstOrNull { it.processName == context.packageName }
                when (last?.reason) {
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Yerel kod çöktü: ${last.description.orEmpty()}"
                    ApplicationExitInfo.REASON_ANR -> "Yanıt vermedi: ${last.description.orEmpty()}"
                    else -> null
                }
            } catch (e: RuntimeException) {
                null
            }
        }
    }
}
