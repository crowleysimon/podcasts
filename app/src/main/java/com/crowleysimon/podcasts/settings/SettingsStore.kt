package com.crowleysimon.podcasts.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.crowleysimon.family.ui.prefs.FamilyPreferences
import com.crowleysimon.family.ui.prefs.FamilyPreferencesClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class SettingsStore(
    private val dataStore: DataStore<Preferences>,
    private val familyPreferences: Flow<FamilyPreferences?> = flowOf(null),
) {
    @Inject
    constructor(
        dataStore: DataStore<Preferences>,
        @ApplicationContext context: Context,
    ) : this(
        dataStore = dataStore,
        familyPreferences = FamilyPreferencesClient.observe(context),
    )

    val isFamilyPreferencesAvailable: Flow<Boolean> = familyPreferences
        .map { it != null }
        .distinctUntilChanged()

    val themeModeOverride: Flow<ThemeMode?> = safeData().map { preferences ->
        preferences[KEY_THEME_MODE]
            ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
    }.distinctUntilChanged()

    val themeMode: Flow<ThemeMode> =
        combine(themeModeOverride, familyPreferences) { local, family ->
            local ?: family?.themeMode?.toLocal() ?: ThemeMode.SYSTEM
        }.distinctUntilChanged()

    val refreshIntervalMinutes: Flow<Int> = safeData().map { it[KEY_REFRESH_INTERVAL] ?: 60 }

    val wifiOnly: Flow<Boolean> = safeData().map { it[KEY_WIFI_ONLY] ?: false }

    val notificationsEnabled: Flow<Boolean> = safeData().map { it[KEY_NOTIFICATIONS] ?: true }

    val autoDownloadCount: Flow<Int> = safeData().map { it[KEY_AUTO_DOWNLOAD_COUNT] ?: 3 }

    val autoCleanupPlayed: Flow<Boolean> = safeData().map { it[KEY_AUTO_CLEANUP] ?: true }

    val storageCapBytes: Flow<Long> = safeData().map { it[KEY_STORAGE_CAP] ?: DEFAULT_STORAGE_CAP }

    val defaultSpeed: Flow<Float> = safeData().map { it[KEY_DEFAULT_SPEED] ?: 1.0f }

    val skipSilence: Flow<Boolean> = safeData().map { it[KEY_SKIP_SILENCE] ?: false }

    val volumeBoost: Flow<Boolean> = safeData().map { it[KEY_VOLUME_BOOST] ?: false }

    val smartDownload: Flow<Boolean> = safeData().map { it[KEY_SMART_DOWNLOAD] ?: false }

    val hintBarStyleOverride: Flow<HintBarStyle?> = safeData().map { preferences ->
        preferences[KEY_HINT_BAR_STYLE]
            ?.let { stored -> HintBarStyle.entries.firstOrNull { it.name == stored } }
    }.distinctUntilChanged()

    val hintBarStyle: Flow<HintBarStyle> =
        combine(hintBarStyleOverride, familyPreferences) { local, family ->
            local ?: family?.hintBarStyle?.toLocal() ?: HintBarStyle.DEFAULT
        }.distinctUntilChanged()

    val hasAppearanceOverride: Flow<Boolean> =
        combine(themeModeOverride, hintBarStyleOverride) { theme, hint ->
            theme != null || hint != null
        }.distinctUntilChanged()

    val skipBackSeconds: Flow<Int> = safeData().map { it[KEY_SKIP_BACK_SECONDS] ?: DEFAULT_SKIP_BACK_SECONDS }

    val skipForwardSeconds: Flow<Int> =
        safeData().map { it[KEY_SKIP_FORWARD_SECONDS] ?: DEFAULT_SKIP_FORWARD_SECONDS }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME_MODE] = mode.name }

    suspend fun clearThemeModeOverride() = edit { it.remove(KEY_THEME_MODE) }

    suspend fun setRefreshIntervalMinutes(minutes: Int) = edit { it[KEY_REFRESH_INTERVAL] = minutes }

    suspend fun setWifiOnly(enabled: Boolean) = edit { it[KEY_WIFI_ONLY] = enabled }

    suspend fun setNotificationsEnabled(enabled: Boolean) = edit { it[KEY_NOTIFICATIONS] = enabled }

    suspend fun setAutoDownloadCount(count: Int) = edit { it[KEY_AUTO_DOWNLOAD_COUNT] = count }

    suspend fun setAutoCleanupPlayed(enabled: Boolean) = edit { it[KEY_AUTO_CLEANUP] = enabled }

    suspend fun setStorageCapBytes(bytes: Long) = edit { it[KEY_STORAGE_CAP] = bytes }

    suspend fun setDefaultSpeed(speed: Float) = edit { it[KEY_DEFAULT_SPEED] = speed }

    suspend fun setSkipSilence(enabled: Boolean) = edit { it[KEY_SKIP_SILENCE] = enabled }

    suspend fun setVolumeBoost(enabled: Boolean) = edit { it[KEY_VOLUME_BOOST] = enabled }

    suspend fun setSmartDownload(enabled: Boolean) = edit { it[KEY_SMART_DOWNLOAD] = enabled }

    suspend fun setHintBarStyle(style: HintBarStyle) = edit { it[KEY_HINT_BAR_STYLE] = style.name }

    suspend fun clearHintBarStyleOverride() = edit { it.remove(KEY_HINT_BAR_STYLE) }

    suspend fun clearAppearanceOverrides() = edit {
        it.remove(KEY_THEME_MODE)
        it.remove(KEY_HINT_BAR_STYLE)
    }

    suspend fun setSkipBackSeconds(seconds: Int) = edit { it[KEY_SKIP_BACK_SECONDS] = seconds }

    suspend fun setSkipForwardSeconds(seconds: Int) = edit { it[KEY_SKIP_FORWARD_SECONDS] = seconds }

    private fun safeData(): Flow<Preferences> = dataStore.data.catch { throwable ->
        if (throwable is IOException) emit(emptyPreferences()) else throw throwable
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        withContext(Dispatchers.IO) {
            dataStore.edit(block)
        }
    }

    companion object {
        const val DEFAULT_SKIP_BACK_SECONDS = 10
        const val DEFAULT_SKIP_FORWARD_SECONDS = 30
        private const val DEFAULT_STORAGE_CAP = 2L * 1024 * 1024 * 1024
        private val KEY_THEME_MODE = stringPreferencesKey("themeMode")
        private val KEY_REFRESH_INTERVAL = intPreferencesKey("refreshIntervalMinutes")
        private val KEY_WIFI_ONLY = booleanPreferencesKey("wifiOnly")
        private val KEY_NOTIFICATIONS = booleanPreferencesKey("notificationsEnabled")
        private val KEY_AUTO_DOWNLOAD_COUNT = intPreferencesKey("autoDownloadCount")
        private val KEY_AUTO_CLEANUP = booleanPreferencesKey("autoCleanupPlayed")
        private val KEY_STORAGE_CAP = longPreferencesKey("storageCapBytes")
        private val KEY_DEFAULT_SPEED = floatPreferencesKey("defaultSpeed")
        private val KEY_SKIP_SILENCE = booleanPreferencesKey("skipSilence")
        private val KEY_VOLUME_BOOST = booleanPreferencesKey("volumeBoost")
        private val KEY_SMART_DOWNLOAD = booleanPreferencesKey("smartDownload")
        private val KEY_HINT_BAR_STYLE = stringPreferencesKey("hintBarStyle")
        private val KEY_SKIP_BACK_SECONDS = intPreferencesKey("skipBackSeconds")
        private val KEY_SKIP_FORWARD_SECONDS = intPreferencesKey("skipForwardSeconds")
    }
}
