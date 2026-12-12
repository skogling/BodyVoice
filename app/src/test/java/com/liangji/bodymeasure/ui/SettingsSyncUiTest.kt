package com.liangji.bodymeasure.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.liangji.bodymeasure.core.designsystem.BodyMeasureTheme
import com.liangji.bodymeasure.core.designsystem.SoftGradientBackground
import com.liangji.bodymeasure.domain.model.ThemeMode
import com.liangji.bodymeasure.domain.sync.SyncSettings
import com.liangji.bodymeasure.ui.settings.BackupUiState
import com.liangji.bodymeasure.ui.settings.SettingsContent
import com.liangji.bodymeasure.ui.settings.SyncUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [37],
    qualifiers = "w393dp-h852dp-xxhdpi",
    application = Application::class,
)
class SettingsSyncUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun enabledSyncShowsActionsLastRunAndStatus() {
        var pushed = false
        setSettings(
            sync = SyncUiState(
                enabled = true,
                ready = true,
                endpoint = "https://dav.example.com/dav/身语",
                lastSyncText = "今天 09:12",
                statusText = "已把最新数据存到云端",
            ),
            onPushNow = { pushed = true },
        )

        composeRule.onNodeWithText("云端同步").performScrollTo()
        composeRule.onNodeWithText("自动同步").assertIsDisplayed()
        composeRule.onNodeWithText("https://dav.example.com/dav/身语").assertIsDisplayed()
        composeRule.onNodeWithText("今天 09:12").assertIsDisplayed()
        composeRule.onNodeWithText("立即上传").performClick()

        assertTrue(pushed)
        composeRule.onNodeWithText("已把最新数据存到云端").performScrollTo().assertIsDisplayed()
        captureScreenRoboImage("build/screenshots/settings-sync-on.png")
    }

    @Test
    fun disabledSyncHidesManualActions() {
        setSettings(sync = SyncUiState(endpoint = "https://dav.example.com/dav/身语"))

        composeRule.onNodeWithText("云端同步").performScrollTo()
        composeRule.onNodeWithText("网盘设置").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("https://dav.example.com/dav/身语").assertIsDisplayed()
        composeRule.onNodeWithText("立即读取").assertDoesNotExist()
        composeRule.onNodeWithText("立即上传").assertDoesNotExist()
    }

    @Test
    fun switchingSyncReportsTheNewState() {
        var enabled: Boolean? = null
        setSettings(
            sync = SyncUiState(enabled = false),
            onToggleSync = { enabled = it },
        )

        composeRule.onNodeWithContentDescription("自动同步").performClick()
        composeRule.waitForIdle()

        assertEquals(true, enabled)
    }

    @Test
    fun configDialogBlocksIncompleteWebDavAddress() {
        var saved: List<String>? = null
        setSettings(
            sync = SyncUiState(endpoint = "dav.example.com/dav", username = "skogling", password = "pw"),
            onSaveSyncConfig = { endpoint, user, pass, name -> saved = listOf(endpoint, user, pass, name) },
        )

        composeRule.onNodeWithText("网盘设置").performClick()
        composeRule.onNodeWithText("WebDAV 地址", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("地址要以", substring = true).assertExists()
        composeRule.onNodeWithText("保存").assertIsNotEnabled()

        assertNull(saved)
        captureScreenRoboImage("build/screenshots/settings-sync-config.png")
    }

    @Test
    fun configDialogWarnsButStillSavesAPlaintextAddress() {
        var saved: List<String>? = null
        setSettings(
            sync = SyncUiState(
                endpoint = "http://192.168.1.8:5005/dav/身语",
                username = "skogling",
                password = "pw",
            ),
            onSaveSyncConfig = { endpoint, user, pass, name -> saved = listOf(endpoint, user, pass, name) },
        )

        composeRule.onNodeWithText("网盘设置").performClick()
        composeRule.onNodeWithText("这个地址不加密", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("保存").assertIsEnabled().performClick()

        assertEquals(
            listOf("http://192.168.1.8:5005/dav/身语", "skogling", "pw", SyncSettings.DEFAULT_FILE_NAME),
            saved,
        )
        captureScreenRoboImage("build/screenshots/settings-sync-plain-http.png")
    }

    @Test
    fun configDialogSavesACompleteWebDavAddress() {
        var saved: List<String>? = null
        setSettings(
            sync = SyncUiState(
                endpoint = "https://dav.example.com/dav/身语",
                username = "skogling",
                password = "app-password",
                fileName = "身语备份",
            ),
            onSaveSyncConfig = { endpoint, user, pass, name -> saved = listOf(endpoint, user, pass, name) },
        )

        composeRule.onNodeWithText("网盘设置").performClick()
        composeRule.onNodeWithText("账号和密码只保存在这台手机上", substring = true).assertExists()
        composeRule.onNodeWithText("保存").performClick()

        assertEquals(
            listOf("https://dav.example.com/dav/身语", "skogling", "app-password", "身语备份"),
            saved,
        )
    }

    private fun setSettings(
        sync: SyncUiState,
        onToggleSync: (Boolean) -> Unit = {},
        onSaveSyncConfig: (String, String, String, String) -> Unit = { _, _, _, _ -> },
        onPullNow: () -> Unit = {},
        onPushNow: () -> Unit = {},
    ) {
        composeRule.setContent {
            BodyMeasureTheme(themeMode = ThemeMode.LIGHT) {
                SoftGradientBackground {
                    SettingsContent(
                        themeMode = ThemeMode.SYSTEM,
                        archivedCount = 0,
                        backup = BackupUiState(),
                        sync = sync,
                        onSelectTheme = {},
                        onOpenArchive = {},
                        onExportBackup = {},
                        onExportCsv = {},
                        onImportBackup = {},
                        onConfirmImport = {},
                        onCancelImport = {},
                        onDismissNotice = {},
                        onToggleSync = onToggleSync,
                        onSaveSyncConfig = onSaveSyncConfig,
                        onPullNow = onPullNow,
                        onPushNow = onPushNow,
                        onBack = {},
                    )
                }
            }
        }
    }
}
