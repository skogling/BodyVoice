package com.liangji.bodymeasure.domain.repository

import com.liangji.bodymeasure.domain.model.ThemeMode
import com.liangji.bodymeasure.domain.sync.SyncSettings
import java.time.Instant
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val themeMode: Flow<ThemeMode>

    val lastMetricId: Flow<String?>

    val syncSettings: Flow<SyncSettings>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setLastMetricId(metricId: String)

    suspend fun saveSyncSettings(settings: SyncSettings)

    suspend fun markSyncedAt(instant: Instant)
}
