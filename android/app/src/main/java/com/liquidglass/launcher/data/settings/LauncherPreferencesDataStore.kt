package com.liquidglass.launcher.data.settings

import kotlinx.coroutines.flow.first
import com.liquidglass.launcher.data.apps.AppHabits
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.LauncherSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.launcherDataStore by preferencesDataStore(
    name = "liquid_glass_launcher",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Settings and layout are stored as JSON strings inside Preferences DataStore. Decoding
 * failures never crash the launcher: they fall back to defaults (settings) or to "no layout"
 * so a fresh default layout is generated.
 */
class LauncherPreferencesDataStore(context: Context, private val json: Json) {

    private val store = context.applicationContext.launcherDataStore

    private val safeData: Flow<Preferences> = store.data.catch { error ->
        if (error is IOException) {
            Log.w(TAG, "DataStore read failed, using defaults", error)
            emit(emptyPreferences())
        } else {
            throw error
        }
    }

    val settings: Flow<LauncherSettings> = safeData
        .map { prefs -> decodeSettings(prefs[KEY_SETTINGS]) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    val layout: Flow<LauncherLayout?> = safeData
        .map { prefs -> decodeLayout(prefs[KEY_LAYOUT]) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    suspend fun saveSettings(settings: LauncherSettings) = write { prefs ->
        prefs[KEY_SETTINGS] = json.encodeToString(LauncherSettings.serializer(), settings.sanitized())
    }

    suspend fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) = write { prefs ->
        val current = decodeSettings(prefs[KEY_SETTINGS])
        prefs[KEY_SETTINGS] = json.encodeToString(LauncherSettings.serializer(), transform(current).sanitized())
    }

    suspend fun saveLayout(layout: LauncherLayout) = write { prefs ->
        prefs[KEY_LAYOUT] = json.encodeToString(LauncherLayout.serializer(), layout)
    }

    /** Keys of the apps opened last, newest first. */
    val recentApps: Flow<List<String>> = safeData
        .map { prefs -> prefs[KEY_RECENT]?.split('\n')?.filter { it.isNotEmpty() }.orEmpty() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    suspend fun saveRecentApps(keys: List<String>) = write { prefs -> prefs[KEY_RECENT] = keys.joinToString("\n") }

    /** Read once at the start; the launcher keeps them up to date itself. */
    suspend fun habits(): AppHabits = withContext(Dispatchers.IO) {
        val raw = safeData.first()[KEY_HABITS] ?: return@withContext AppHabits()
        try {
            json.decodeFromString(AppHabits.serializer(), raw)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "The app habits can't be read", e)
            AppHabits()
        }
    }

    suspend fun saveHabits(habits: AppHabits) = write { prefs -> prefs[KEY_HABITS] = json.encodeToString(AppHabits.serializer(), habits) }

    suspend fun clearLayout() = write { prefs -> prefs.remove(KEY_LAYOUT) }

    suspend fun clearAll() = write { prefs -> prefs.clear() }

    private suspend fun write(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        withContext(Dispatchers.IO) {
            try {
                store.edit { block(it) }
            } catch (e: IOException) {
                Log.e(TAG, "DataStore write failed", e)
            }
        }
    }

    private fun decodeSettings(raw: String?): LauncherSettings {
        if (raw.isNullOrBlank()) return LauncherSettings()
        return try {
            json.decodeFromString(LauncherSettings.serializer(), raw).sanitized()
        } catch (e: SerializationException) {
            Log.w(TAG, "Corrupted settings JSON, resetting", e)
            LauncherSettings()
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid settings JSON, resetting", e)
            LauncherSettings()
        }
    }

    private fun decodeLayout(raw: String?): LauncherLayout? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString(LauncherLayout.serializer(), raw)
        } catch (e: SerializationException) {
            Log.w(TAG, "Corrupted layout JSON, regenerating", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid layout JSON, regenerating", e)
            null
        }
    }

    private companion object {
        const val TAG = "LauncherPrefs"
        val KEY_SETTINGS = stringPreferencesKey("settings_json")
        val KEY_RECENT = stringPreferencesKey("recent_apps")
        val KEY_HABITS = stringPreferencesKey("app_habits")
        val KEY_LAYOUT = stringPreferencesKey("layout_json")
    }
}
