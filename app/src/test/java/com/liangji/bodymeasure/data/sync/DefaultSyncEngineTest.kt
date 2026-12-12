package com.liangji.bodymeasure.data.sync

import com.liangji.bodymeasure.core.common.AppClock
import com.liangji.bodymeasure.domain.backup.BackupBuildResult
import com.liangji.bodymeasure.domain.backup.BackupExportResult
import com.liangji.bodymeasure.domain.backup.BackupImportResult
import com.liangji.bodymeasure.domain.backup.BackupPreviewResult
import com.liangji.bodymeasure.domain.backup.BackupSummary
import com.liangji.bodymeasure.domain.backup.CsvExportResult
import com.liangji.bodymeasure.domain.backup.ImportMode
import com.liangji.bodymeasure.domain.backup.ImportSummary
import com.liangji.bodymeasure.domain.model.ThemeMode
import com.liangji.bodymeasure.domain.repository.BackupRepository
import com.liangji.bodymeasure.domain.repository.SettingsRepository
import com.liangji.bodymeasure.domain.sync.DownloadOutcome
import com.liangji.bodymeasure.domain.sync.SyncActivity
import com.liangji.bodymeasure.domain.sync.SyncDirection
import com.liangji.bodymeasure.domain.sync.SyncFailure
import com.liangji.bodymeasure.domain.sync.SyncResult
import com.liangji.bodymeasure.domain.sync.SyncSettings
import com.liangji.bodymeasure.domain.sync.UploadOutcome
import com.liangji.bodymeasure.domain.sync.WebDavGateway
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSyncEngineTest {
    private val configured = SyncSettings(
        enabled = true,
        endpoint = "https://dav.example.com/dav/身语",
        username = "skogling",
        password = "app-password",
    )

    @Test
    fun `pull merges cloud backup and records the sync time`() = runBlocking {
        val backups = FakeBackups()
        val gateway = FakeGateway(download = DownloadOutcome.Success("{cloud}"))
        val settings = FakeSettings(configured)
        val engine = DefaultSyncEngine(backups, gateway, settings, FixedClock)

        val result = engine.pull()

        assertEquals(SyncResult.Pulled(1, 4), result)
        assertEquals("{cloud}", backups.importedText)
        assertEquals(ImportMode.MERGE, backups.importMode)
        assertEquals(INSTANT, settings.markedAt)
        val activity = engine.activity.value as SyncActivity.Finished
        assertEquals(SyncActivity.Finished(SyncDirection.PULL, "已从云端读到 4 条记录", isError = false), activity)
    }

    @Test
    fun `missing cloud file is not an error`() = runBlocking {
        val gateway = FakeGateway(
            download = DownloadOutcome.Failure(SyncFailure.NOT_FOUND, "云端还没有备份文件，可以先手动上传一次。"),
        )
        val settings = FakeSettings(configured)
        val engine = DefaultSyncEngine(FakeBackups(), gateway, settings, FixedClock)

        assertEquals(SyncResult.Pulled(0, 0), engine.pull())
        assertEquals(INSTANT, settings.markedAt)
        assertEquals("云端还没有新内容", (engine.activity.value as SyncActivity.Finished).message)
    }

    @Test
    fun `network failure surfaces the gateway message`() = runBlocking {
        val gateway = FakeGateway(
            download = DownloadOutcome.Failure(SyncFailure.UNAUTHORIZED, "网盘拒绝了这次连接。"),
        )
        val engine = DefaultSyncEngine(FakeBackups(), gateway, FakeSettings(configured), FixedClock)

        assertEquals(SyncResult.Failed("网盘拒绝了这次连接。"), engine.pull())
        assertTrue((engine.activity.value as SyncActivity.Finished).isError)
    }

    @Test
    fun `push uploads the freshly built backup`() = runBlocking {
        val backups = FakeBackups(build = BackupBuildResult.Success("{local}", summary()))
        val gateway = FakeGateway(upload = UploadOutcome.Success)
        val settings = FakeSettings(configured)
        val engine = DefaultSyncEngine(backups, gateway, settings, FixedClock)

        assertEquals(SyncResult.Pushed, engine.push())
        assertEquals("{local}", gateway.uploadedContent)
        assertEquals(INSTANT, settings.markedAt)
        assertEquals(
            SyncActivity.Finished(SyncDirection.PUSH, "已把最新数据存到云端", isError = false),
            engine.activity.value,
        )
    }

    @Test
    fun `incomplete configuration stops before the network`() = runBlocking {
        val gateway = FakeGateway(upload = UploadOutcome.Success)
        val settings = FakeSettings(configured.copy(endpoint = ""))
        val engine = DefaultSyncEngine(FakeBackups(), gateway, settings, FixedClock)

        val result = engine.push()

        assertTrue(result is SyncResult.Failed)
        assertNull(gateway.uploadedContent)
        assertNull(settings.markedAt)
        assertTrue((engine.activity.value as SyncActivity.Finished).isError)
    }

    @Test
    fun `import failure keeps the cloud text visible to the caller`() = runBlocking {
        val backups = FakeBackups(
            import = BackupImportResult.Failure("这不是身语的备份文件，或文件已经损坏。"),
        )
        val gateway = FakeGateway(download = DownloadOutcome.Success("not json"))
        val engine = DefaultSyncEngine(backups, gateway, FakeSettings(configured), FixedClock)

        assertEquals(SyncResult.Failed("这不是身语的备份文件，或文件已经损坏。"), engine.pull())
    }

    private companion object {
        val INSTANT: Instant = Instant.parse("2026-11-09T01:30:00Z")

        fun summary() = BackupSummary(
            metricCount = 3,
            derivedCount = 1,
            measurementCount = 12,
            formulaHistoryCount = 0,
            exportedAt = INSTANT,
            appVersion = "0.6.0",
        )

        object FixedClock : AppClock {
            override fun now(): Instant = INSTANT

            override fun today(): LocalDate = LocalDate.of(2026, 11, 9)
        }
    }

    private class FakeBackups(
        private val build: BackupBuildResult = BackupBuildResult.Failure("没有内容"),
        private val import: BackupImportResult = BackupImportResult.Success(
            ImportSummary(
                mode = ImportMode.MERGE,
                metricsAdded = 1,
                metricsMatched = 2,
                measurementsAdded = 4,
                measurementsSkipped = 0,
                historyAdded = 0,
            ),
        ),
    ) : BackupRepository {
        var importedText: String? = null
        var importMode: ImportMode? = null

        override suspend fun exportBackup(uri: String): BackupExportResult =
            BackupExportResult.Failure("not used")

        override suspend fun buildBackup(): BackupBuildResult = build

        override suspend fun exportCsv(uri: String): CsvExportResult = CsvExportResult.Failure("not used")

        override suspend fun previewBackup(uri: String): BackupPreviewResult =
            BackupPreviewResult.Failure("not used")

        override suspend fun importBackup(uri: String, mode: ImportMode): BackupImportResult = import

        override suspend fun importBackupText(text: String, mode: ImportMode): BackupImportResult {
            importedText = text
            importMode = mode
            return import
        }
    }

    private class FakeGateway(
        private val download: DownloadOutcome = DownloadOutcome.Failure(SyncFailure.NOT_FOUND, "没有"),
        private val upload: UploadOutcome = UploadOutcome.Failure(SyncFailure.NETWORK, "没有"),
    ) : WebDavGateway {
        var uploadedContent: String? = null

        override suspend fun upload(settings: SyncSettings, content: String): UploadOutcome {
            uploadedContent = content
            return upload
        }

        override suspend fun download(settings: SyncSettings): DownloadOutcome = download
    }

    private class FakeSettings(initial: SyncSettings) : SettingsRepository {
        override val themeMode: Flow<ThemeMode> = flowOf(ThemeMode.SYSTEM)
        override val lastMetricId: Flow<String?> = flowOf(null)
        val stored = MutableStateFlow(initial)
        var markedAt: Instant? = null

        override val syncSettings: Flow<SyncSettings> = stored

        override suspend fun setThemeMode(mode: ThemeMode) = Unit

        override suspend fun setLastMetricId(metricId: String) = Unit

        override suspend fun saveSyncSettings(settings: SyncSettings) {
            stored.value = settings
        }

        override suspend fun markSyncedAt(instant: Instant) {
            markedAt = instant
            stored.value = stored.value.copy(lastSyncAt = instant)
        }
    }
}
