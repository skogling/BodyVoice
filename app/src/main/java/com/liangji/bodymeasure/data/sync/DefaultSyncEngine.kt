package com.liangji.bodymeasure.data.sync

import com.liangji.bodymeasure.core.common.AppClock
import com.liangji.bodymeasure.domain.backup.BackupBuildResult
import com.liangji.bodymeasure.domain.backup.BackupImportResult
import com.liangji.bodymeasure.domain.backup.ImportMode
import com.liangji.bodymeasure.domain.repository.BackupRepository
import com.liangji.bodymeasure.domain.repository.SettingsRepository
import com.liangji.bodymeasure.domain.sync.DownloadOutcome
import com.liangji.bodymeasure.domain.sync.SyncActivity
import com.liangji.bodymeasure.domain.sync.SyncDirection
import com.liangji.bodymeasure.domain.sync.SyncEngine
import com.liangji.bodymeasure.domain.sync.SyncFailure
import com.liangji.bodymeasure.domain.sync.SyncMessages
import com.liangji.bodymeasure.domain.sync.SyncResult
import com.liangji.bodymeasure.domain.sync.SyncSettings
import com.liangji.bodymeasure.domain.sync.UploadOutcome
import com.liangji.bodymeasure.domain.sync.WebDavGateway
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DefaultSyncEngine @Inject constructor(
    private val backupRepository: BackupRepository,
    private val webDavGateway: WebDavGateway,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
) : SyncEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    private val _activity = MutableStateFlow<SyncActivity>(SyncActivity.Idle)
    override val activity: StateFlow<SyncActivity> = _activity.asStateFlow()

    override suspend fun pull(): SyncResult = execute(SyncDirection.PULL) { settings -> pullFromCloud(settings) }

    override suspend fun push(): SyncResult = execute(SyncDirection.PUSH) { settings -> pushToCloud(settings) }

    override fun autoSync(direction: SyncDirection) {
        scope.launch {
            if (!settingsRepository.syncSettings.first().enabled) return@launch
            when (direction) {
                SyncDirection.PULL -> pull()
                SyncDirection.PUSH -> push()
            }
        }
    }

    private suspend fun pullFromCloud(settings: SyncSettings): SyncResult =
        when (val downloaded = webDavGateway.download(settings)) {
            is DownloadOutcome.Failure -> if (downloaded.failure == SyncFailure.NOT_FOUND) {
                SyncResult.Pulled(0, 0)
            } else {
                SyncResult.Failed(downloaded.message)
            }

            is DownloadOutcome.Success ->
                when (val imported = backupRepository.importBackupText(downloaded.content, ImportMode.MERGE)) {
                    is BackupImportResult.Success -> SyncResult.Pulled(
                        metricsAdded = imported.summary.metricsAdded,
                        measurementsAdded = imported.summary.measurementsAdded,
                    )

                    is BackupImportResult.Failure -> SyncResult.Failed(imported.message)
                }
        }

    private suspend fun pushToCloud(settings: SyncSettings): SyncResult =
        when (val built = backupRepository.buildBackup()) {
            is BackupBuildResult.Failure -> SyncResult.Failed(built.message)
            is BackupBuildResult.Success ->
                when (val uploaded = webDavGateway.upload(settings, built.text)) {
                    is UploadOutcome.Success -> SyncResult.Pushed
                    is UploadOutcome.Failure -> SyncResult.Failed(uploaded.message)
                }
        }

    private suspend fun execute(
        direction: SyncDirection,
        block: suspend (SyncSettings) -> SyncResult,
    ): SyncResult = mutex.withLock {
        val settings = settingsRepository.syncSettings.first()
        if (!settings.isReady) {
            val message = "请先填好网盘地址、账号和密码。"
            _activity.update { SyncActivity.Finished(direction, message, isError = true) }
            return@withLock SyncResult.Failed(message)
        }
        _activity.update { SyncActivity.Running(direction) }
        val result = try {
            block(settings)
        } catch (_: Exception) {
            SyncResult.Failed("同步没有完成，数据仍然安全地留在本机。")
        }
        if (result !is SyncResult.Failed) settingsRepository.markSyncedAt(clock.now())
        _activity.update {
            SyncActivity.Finished(direction, SyncMessages.of(result), isError = result is SyncResult.Failed)
        }
        result
    }
}
