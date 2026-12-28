package com.liquidglass.launcher.data.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.data.apps.turkishOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections
import kotlin.math.ceil

@Immutable
data class WidgetProviderEntry(
    val provider: ComponentName,
    val label: String,
    val appLabel: String,
    val minWidthPx: Int,
    val minHeightPx: Int,
    val needsConfiguration: Boolean,
    /** The size its app wishes for on a home screen, in cells; 0 when it does not say. */
    val cellsX: Int = 0,
    val cellsY: Int = 0,
)

/** What a widget looks like, as far as its app tells. */
sealed interface WidgetPreview {
    /** The widget itself with sample content; [other] is for when it cannot be drawn here. */
    data class Live(val views: RemoteViews, val other: WidgetPreview?) : WidgetPreview
    data class Picture(val image: Drawable) : WidgetPreview
    /** Only the app's icon. */
    data class Icon(val image: Drawable) : WidgetPreview
}

/**
 * Thin, defensive wrapper over [AppWidgetHost] / [AppWidgetManager]. Every platform call is
 * guarded because providers can be uninstalled, crash, or be blocked by OEM policies.
 */
class LauncherWidgetHostManager(context: Context) {

    private val appContext = context.applicationContext
    val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(appContext)
    private val host = AppWidgetHost(appContext, HOST_ID)

    fun startListening() {
        try {
            host.startListening()
        } catch (e: RuntimeException) {
            Log.w(TAG, "startListening failed", e)
        }
    }

    fun stopListening() {
        try {
            host.stopListening()
        } catch (e: RuntimeException) {
            Log.w(TAG, "stopListening failed", e)
        }
    }

    /** Ids being set up, which no layout holds yet. */
    private val held = Collections.synchronizedSet(HashSet<Int>())

    fun allocateId(): Int = host.allocateAppWidgetId().also { held += it }

    /** [cleanupOrphans] leaves [appWidgetId] alone until [release]. */
    fun hold(appWidgetId: Int) {
        held += appWidgetId
    }

    /** [appWidgetId] is part of the layout now. */
    fun release(appWidgetId: Int) {
        held -= appWidgetId
    }

    fun deleteId(appWidgetId: Int) {
        held -= appWidgetId
        try {
            host.deleteAppWidgetId(appWidgetId)
        } catch (e: RuntimeException) {
            Log.w(TAG, "deleteAppWidgetId($appWidgetId) failed", e)
        }
    }

    fun bindIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean = try {
        appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider)
    } catch (e: RuntimeException) {
        Log.w(TAG, "bindAppWidgetIdIfAllowed failed", e)
        false
    }

    /**
     * A bound id for [provider] without asking the user anything; null when Android wants a yes for
     * it, the widget has a setup screen, or its app is gone.
     */
    fun bindSilently(provider: ComponentName): Int? {
        val id = try {
            allocateId()
        } catch (e: RuntimeException) {
            Log.w(TAG, "allocateAppWidgetId failed", e)
            return null
        }
        val info = if (bindIfAllowed(id, provider)) providerInfo(id) else null
        if (info != null && !needsConfiguration(info)) return id
        deleteId(id)
        return null
    }

    fun bindIntent(appWidgetId: Int, provider: ComponentName): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)

    fun providerInfo(appWidgetId: Int): AppWidgetProviderInfo? = try {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) null else appWidgetManager.getAppWidgetInfo(appWidgetId)
    } catch (e: RuntimeException) {
        null
    }

    fun needsConfiguration(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
            val reconfigurable = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
            if (optional && reconfigurable) return false
        }
        return true
    }

    /** The widget has a setup screen that may be opened again at any time. */
    fun canConfigureAgain(info: AppWidgetProviderInfo): Boolean =
        info.configure != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0

    /** Starts the provider's configure activity; result arrives in Activity.onActivityResult. */
    fun startConfigure(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean = try {
        host.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, requestCode, null)
        true
    } catch (e: RuntimeException) {
        // ActivityNotFoundException / SecurityException from the provider.
        Log.w(TAG, "configure activity failed", e)
        false
    }

    fun createView(context: Context, appWidgetId: Int): AppWidgetHostView? {
        val info = providerInfo(appWidgetId) ?: return null
        return try {
            host.createView(context, appWidgetId, info).apply { setAppWidget(appWidgetId, info) }
        } catch (e: RuntimeException) {
            Log.w(TAG, "createView failed for $appWidgetId", e)
            null
        }
    }

    fun updateSize(view: AppWidgetHostView, widthDp: Int, heightDp: Int) {
        try {
            val options = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            }
            @Suppress("DEPRECATION")
            view.updateAppWidgetSize(options, widthDp, heightDp, widthDp, heightDp)
        } catch (e: RuntimeException) {
            Log.w(TAG, "updateAppWidgetSize failed", e)
        }
    }

    suspend fun installedProviders(): List<WidgetProviderEntry> = withContext(Dispatchers.IO) {
        val pm = appContext.packageManager
        val providers = try {
            appWidgetManager.installedProviders
        } catch (e: RuntimeException) {
            emptyList()
        }
        providers.mapNotNull { info ->
            try {
                val appLabel = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
                } catch (e: Exception) {
                    info.provider.packageName
                }
                WidgetProviderEntry(
                    provider = info.provider,
                    label = info.loadLabel(pm).orEmpty().ifBlank { appLabel },
                    appLabel = appLabel,
                    minWidthPx = info.minWidth,
                    minHeightPx = info.minHeight,
                    needsConfiguration = needsConfiguration(info),
                    cellsX = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellWidth else 0,
                    cellsY = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellHeight else 0,
                )
            } catch (e: RuntimeException) {
                null
            }
        }.sortedWith(compareBy<WidgetProviderEntry, String>(turkishOrder()) { it.appLabel }.thenBy(turkishOrder()) { it.label })
    }

    suspend fun offersWidgets(packageName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            appWidgetManager.installedProviders.any { it.provider.packageName == packageName }
        } catch (e: RuntimeException) {
            false
        }
    }

    /** Whether the widget's app is on this phone. */
    fun isInstalled(provider: ComponentName): Boolean = try {
        appWidgetManager.installedProviders.any { it.provider == provider }
    } catch (e: RuntimeException) {
        false
    }

    /** The name of the app [provider] is from; null when it is not installed. */
    fun appLabel(provider: ComponentName): String? = try {
        val pm = appContext.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(provider.packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    suspend fun loadPreview(provider: ComponentName, density: Int): WidgetPreview? = withContext(Dispatchers.IO) {
        try {
            val info = appWidgetManager.installedProviders.firstOrNull { it.provider == provider } ?: return@withContext null
            val still = info.loadPreviewImage(appContext, density)?.let(WidgetPreview::Picture) ?: info.loadIcon(appContext, density)?.let(WidgetPreview::Icon)
            // Newer apps draw their preview; many of them no longer bring a picture.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                appWidgetManager.getWidgetPreview(provider, null, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)?.let { return@withContext WidgetPreview.Live(it, still) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.previewLayout != 0) {
                return@withContext WidgetPreview.Live(RemoteViews(provider.packageName, info.previewLayout), still)
            }
            still
        } catch (e: RuntimeException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /** Releases ids allocated by this host that the layout no longer references. */
    fun cleanupOrphans(validIds: () -> Set<Int>) {
        try {
            // Asked in this order: an id moves from [held] into the layout, never back.
            val unused = host.appWidgetIds.filterNot { it in held }
            val valid = validIds()
            unused.filterNot { it in valid }.forEach { deleteId(it) }
        } catch (e: RuntimeException) {
            Log.w(TAG, "cleanupOrphans failed", e)
        }
    }

    /** Converts provider minimum dimensions to cell spans. */
    fun spanFor(minWidthPx: Int, minHeightPx: Int, cellWidthPx: Float, cellHeightPx: Float, columns: Int, rows: Int): Pair<Int, Int> {
        if (cellWidthPx <= 0f || cellHeightPx <= 0f) return 2 to 2
        val sx = ceil(minWidthPx / cellWidthPx).toInt().coerceIn(1, columns)
        val sy = ceil(minHeightPx / cellHeightPx).toInt().coerceIn(1, rows)
        return sx to sy
    }

    companion object {
        private const val TAG = "WidgetHost"
        const val HOST_ID = 0x4C47
    }
}
