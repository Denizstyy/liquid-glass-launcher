package com.liquidglass.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.util.AtomicFile
import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.BuildConfig
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppCategoryClassifier
import com.liquidglass.launcher.model.AppInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.text.Collator
import java.util.Locale

@Immutable
data class AppsSnapshot(
    val loaded: Boolean = false,
    val apps: List<AppInfo> = emptyList(),
    val byKey: Map<String, AppInfo> = emptyMap(),
    /** Default dialer / messages / browser / camera / settings packages, for a fresh home screen. */
    val defaultDockPackages: List<String> = emptyList(),
)

/**
 * The apps as they were when the launcher last ran. Asking Android for them takes a second or more on
 * a phone with many apps, and the home screen would stay empty for that long.
 */
@Serializable
private data class RememberedApps(val madeBy: String, val apps: List<AppInfo>, val dock: List<String>)

/** Launchable apps of the current user and of the phone's other [profiles], kept in sync with package broadcasts. */
class AppRepository(context: Context, private val scope: CoroutineScope, private val profiles: Profiles) {

    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val mutex = Mutex()

    private val _state = MutableStateFlow(AppsSnapshot())
    val state: StateFlow<AppsSnapshot> = _state.asStateFlow()

    /** The apps under their own names; copies bear the name of the original. */
    private var found: List<AppInfo> = emptyList()
    private var names: Map<String, String> = emptyMap()
    private var categories: Map<String, String> = emptyMap()
    /** Android gave a list since the launcher started; before that there may be a remembered one. */
    private var answered = false

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val memory = AtomicFile(File(appContext.noBackupFilesDir, "apps.json"))
    private var remembered: RememberedApps? = null

    /** Shows apps under the [names] and in the [categories] the user gave them, both by key. */
    fun setOwn(names: Map<String, String>, categories: Map<String, String>) {
        scope.launch {
            mutex.withLock {
                if (names == this@AppRepository.names && categories == this@AppRepository.categories) return@withLock
                this@AppRepository.names = names
                this@AppRepository.categories = categories
                if (_state.value.loaded) _state.value = withContext(Dispatchers.Default) { _state.value.with(found) }
            }
        }
    }

    private fun AppsSnapshot.with(found: List<AppInfo>): AppsSnapshot {
        val apps = sort(
            numbered(found).map { app ->
                val label = names[app.key] ?: app.label
                val category = AppCategory.named(categories[app.key]) ?: app.category
                if (label == app.label && category == app.category) app else app.copy(label = label, category = category)
            },
        )
        return copy(loaded = true, apps = apps, byKey = apps.associateBy { it.key })
    }

    /** "WhatsApp" next to "WhatsApp" is no choice: a copy becomes "WhatsApp (2)". */
    private fun numbered(found: List<AppInfo>): List<AppInfo> {
        val copies = found.filter { it.user != 0L }
        if (copies.isEmpty()) return found
        val originals = found.filter { it.user == 0L }.mapTo(HashSet()) { it.packageName }
        val holders = copies.groupBy { it.packageName }.mapValues { (_, apps) -> apps.map { it.user }.distinct().sorted() }
        return found.map { app ->
            if (app.user == 0L || app.packageName !in originals) return@map app
            val number = holders.getValue(app.packageName).indexOf(app.user) + 2
            val label = "${app.label} ($number)"
            app.copy(label = label, ownLabel = label, copyNumber = number)
        }
    }

    private class RawApp(
        val packageName: String,
        val className: String,
        val label: String,
        val applicationInfo: ApplicationInfo?,
        val firstInstallTime: Long,
        val lastUpdateTime: Long,
    )

    /** Names are in the phone's language and categories come from this version's rules. */
    private fun madeBy(): String =
        "${BuildConfig.VERSION_CODE} ${appContext.resources.configuration.locales.toLanguageTags()}"

    /** Shows the apps of last time until [refreshAll] has the current ones. */
    suspend fun recall() = mutex.withLock {
        if (_state.value.loaded) return@withLock
        val last = withContext(Dispatchers.IO) {
            try {
                json.decodeFromString(RememberedApps.serializer(), memory.readFully().decodeToString())
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "The remembered apps can't be read", e)
                null
            }
        }?.takeIf { it.madeBy == madeBy() && it.apps.isNotEmpty() } ?: return@withLock
        remembered = last
        found = last.apps
        _state.value = AppsSnapshot(defaultDockPackages = last.dock).with(found)
    }

    private suspend fun remember() {
        val now = RememberedApps(madeBy(), found, _state.value.defaultDockPackages)
        if (now == remembered) return
        withContext(Dispatchers.IO) {
            try {
                val out = memory.startWrite()
                try {
                    out.write(json.encodeToString(RememberedApps.serializer(), now).encodeToByteArray())
                    memory.finishWrite(out)
                    remembered = now
                } catch (e: IOException) {
                    memory.failWrite(out)
                    throw e
                }
            } catch (e: IOException) {
                Log.w(TAG, "The apps could not be remembered", e)
            }
        }
    }

    suspend fun refreshAll() {
        mutex.withLock {
            val raw = queryAll() ?: return
            val dock = withContext(Dispatchers.IO) { resolveDefaultDockPackages() }
            val others = othersNow()
            _state.value = withContext(Dispatchers.Default) {
                found = raw.map(::classify) + others
                AppsSnapshot(defaultDockPackages = dock).with(found)
            }
            answered = true
            remember()
        }
    }

    /** The apps of other profiles; one that does not name them just now keeps those it had. */
    private suspend fun othersNow(): List<AppInfo> {
        val had = found.filter { it.user != 0L }
        val now = withContext(Dispatchers.IO) { profiles.apps() } ?: return had
        return now.flatMap { (user, apps) -> apps ?: had.filter { it.user == user } }
    }

    fun onProfilesChanged() {
        scope.launch {
            if (!answered) return@launch refreshAll()
            mutex.withLock {
                val others = othersNow()
                _state.value = withContext(Dispatchers.Default) {
                    found = found.filter { it.user == 0L } + others
                    _state.value.with(found)
                }
                remember()
            }
        }
    }

    /** Every launchable app; null when Android keeps failing to answer and there is an older list to keep. */
    private suspend fun queryAll(): List<RawApp>? {
        var wait = 250L
        var tries = 0
        while (true) {
            withContext(Dispatchers.IO) { queryLaunchables(packageName = null) }?.let { return it }
            // The first answer is asked for until it comes: without it there are no apps, or only last time's.
            if (++tries >= MAX_TRIES && answered) return null
            delay(wait)
            wait = (wait * 2).coerceAtMost(4_000L)
        }
    }

    fun onPackageEvent(event: PackageEvent) {
        scope.launch {
            if (!answered) {
                refreshAll()
                return@launch
            }
            mutex.withLock {
                val pkg = event.packageName
                val fresh = when (event) {
                    is PackageEvent.Removed -> emptyList()
                    // No answer: what was known about the app stays.
                    else -> withContext(Dispatchers.IO) { queryLaunchables(pkg) } ?: return@launch
                }
                _state.value = withContext(Dispatchers.Default) {
                    found = found.filterNot { it.user == 0L && it.packageName == pkg } + fresh.map(::classify)
                    _state.value.with(found)
                }
                remember()
            }
        }
    }

    /** Null when the package manager could not answer. */
    private fun queryLaunchables(packageName: String?): List<RawApp>? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        if (packageName != null) intent.setPackage(packageName)
        val resolved: List<ResolveInfo> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (e: RuntimeException) {
            // Binder transaction too large / package manager died.
            Log.e(TAG, "queryIntentActivities failed", e)
            return null
        }
        val ownPackage = appContext.packageName
        val seen = HashSet<String>()
        val result = ArrayList<RawApp>(resolved.size)
        for (info in resolved) {
            val activity = info.activityInfo ?: continue
            if (activity.packageName == ownPackage) continue
            val key = AppInfo.keyOf(activity.packageName, activity.name)
            if (!seen.add(key)) continue
            val label = try {
                info.loadLabel(pm).toString().trim()
            } catch (e: RuntimeException) {
                ""
            }.ifEmpty { activity.packageName }
            var firstInstall = 0L
            var lastUpdate = 0L
            try {
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(activity.packageName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(activity.packageName, 0)
                }
                firstInstall = pkgInfo.firstInstallTime
                lastUpdate = pkgInfo.lastUpdateTime
            } catch (e: PackageManager.NameNotFoundException) {
                // Uninstalled while we were scanning; the next broadcast removes it.
            }
            result += RawApp(
                packageName = activity.packageName,
                className = activity.name,
                label = label,
                applicationInfo = activity.applicationInfo,
                firstInstallTime = firstInstall,
                lastUpdateTime = lastUpdate,
            )
        }
        return result
    }

    private fun classify(raw: RawApp): AppInfo {
        val flags = raw.applicationInfo?.flags ?: 0
        return AppInfo(
            key = AppInfo.keyOf(raw.packageName, raw.className),
            packageName = raw.packageName,
            className = raw.className,
            label = raw.label,
            category = AppCategoryClassifier.classify(raw.packageName, raw.label, raw.applicationInfo),
            isSystemApp = flags and ApplicationInfo.FLAG_SYSTEM != 0 &&
                flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
            firstInstallTime = raw.firstInstallTime,
            lastUpdateTime = raw.lastUpdateTime,
            isPreinstalled = flags and ApplicationInfo.FLAG_SYSTEM != 0,
        )
    }

    private fun sort(apps: List<AppInfo>): List<AppInfo> {
        // Collator instances are not thread safe: one per sort.
        val collator = Collator.getInstance(Locale.forLanguageTag("tr-TR")).apply { strength = Collator.PRIMARY }
        return apps.sortedWith { a, b ->
            val byLabel = collator.compare(a.label, b.label)
            if (byLabel != 0) byLabel else compareValuesBy(a, b, { it.user }, { it.key })
        }
    }

    private fun resolveDefaultDockPackages(): List<String> {
        val candidates = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(android.provider.Settings.ACTION_SETTINGS),
        )
        return candidates.mapNotNull { intent ->
            try {
                val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                }
                resolved?.activityInfo?.packageName?.takeUnless { it == "android" || it.contains("resolver") }
                    ?: firstHandler(intent)
            } catch (e: RuntimeException) {
                null
            }
        }.distinct()
    }

    private fun firstHandler(intent: Intent): String? {
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return list.firstOrNull()?.activityInfo?.packageName
    }

    private companion object {
        const val TAG = "AppRepository"
        const val MAX_TRIES = 4
    }
}
