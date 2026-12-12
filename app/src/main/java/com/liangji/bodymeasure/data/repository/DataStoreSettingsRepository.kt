package com.liangji.bodymeasure.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.liangji.bodymeasure.domain.model.ThemeMode
import com.liangji.bodymeasure.domain.repository.SettingsRepository
import com.liangji.bodymeasure.domain.sync.SyncSettings
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {
    private val preferences: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }

    override val themeMode: Flow<ThemeMode> = preferences.map { stored ->
        val value = stored[THEME_MODE]
        ThemeMode.entries.firstOrNull { it.name == value } ?: ThemeMode.SYSTEM
    }

    override val lastMetricId: Flow<String?> = preferences.map { it[LAST_METRIC_ID] }

    override val syncSettings: Flow<SyncSettings> = preferences.map { stored ->
        SyncSettings(
            enabled = stored[SYNC_ENABLED] ?: false,
            endpoint = stored[SYNC_ENDPOINT] ?: "",
            username = stored[SYNC_USERNAME] ?: "",
            password = stored[SYNC_PASSWORD] ?: "",
            fileName = stored[SYNC_FILE_NAME] ?: SyncSettings.DEFAULT_FILE_NAME,
            lastSyncAt = stored[SYNC_LAST_AT]?.let { value ->
                runCatching { Instant.parse(value) }.getOrNull()
            },
        )
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setLastMetricId(metricId: String) {
        dataStore.edit { it[LAST_METRIC_ID] = metricId }
    }

    override suspend fun saveSyncSettings(settings: SyncSettings) {
        dataStore.edit { stored ->
            stored[SYNC_ENABLED] = settings.enabled
            stored[SYNC_ENDPOINT] = settings.endpoint
            stored[SYNC_USERNAME] = settings.username
            stored[SYNC_PASSWORD] = settings.password
            stored[SYNC_FILE_NAME] = settings.fileName
            val lastSyncAt = settings.lastSyncAt
            if (lastSyncAt == null) stored.remove(SYNC_LAST_AT) else stored[SYNC_LAST_AT] = lastSyncAt.toString()
        }
    }

    override suspend fun markSyncedAt(instant: Instant) {
        dataStore.edit { stored -> stored[SYNC_LAST_AT] = instant.toString() }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_METRIC_ID = stringPreferencesKey("last_metric_id")
        val SYNC_ENABLED = booleanPreferencesKey("sync_enabled")
        val SYNC_ENDPOINT = stringPreferencesKey("sync_endpoint")
        val SYNC_USERNAME = stringPreferencesKey("sync_username")
        val SYNC_PASSWORD = stringPreferencesKey("sync_password")
        val SYNC_FILE_NAME = stringPreferencesKey("sync_file_name")
        val SYNC_LAST_AT = stringPreferencesKey("sync_last_at")
    }
}
