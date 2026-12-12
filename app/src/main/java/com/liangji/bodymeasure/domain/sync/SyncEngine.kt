package com.liangji.bodymeasure.domain.sync

import kotlinx.coroutines.flow.StateFlow

sealed interface SyncResult {
    data class Pulled(val metricsAdded: Int, val measurementsAdded: Int) : SyncResult

    data object Pushed : SyncResult

    data class Failed(val message: String) : SyncResult
}

sealed interface SyncActivity {
    data object Idle : SyncActivity

    data class Running(val direction: SyncDirection) : SyncActivity

    data class Finished(val direction: SyncDirection, val message: String, val isError: Boolean) : SyncActivity
}

interface SyncEngine {
    val activity: StateFlow<SyncActivity>

    suspend fun pull(): SyncResult

    suspend fun push(): SyncResult

    fun autoSync(direction: SyncDirection)
}
