package com.example

import android.content.Context
import android.os.Environment
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.update.OtaReleaseInfo
import com.example.data.update.OtaUpdateManager
import com.example.data.update.OtaUpdateUiState
import com.example.data.update.OtaVersionTransport
import com.example.ui.components.OtaUpdateDialog
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OtaUpdateManagerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeVersionTransport(
        private val responseProvider: (String) -> String
    ) : OtaVersionTransport {
        val requestedUrls = mutableListOf<String>()
        override suspend fun fetchVersionJson(url: String): String {
            requestedUrls.add(url)
            return responseProvider(url)
        }
    }

    @Test
    fun `parseJson parses snake_case and camelCase version metadata cleanly`() {
        val raw = """
            {
              "latest_version_code": 12,
              "latest_version_name": "2.4.0",
              "apk_url": "https://github.com/vishwa808/vj-agency-releases/releases/download/v2.4.0/vj-agency.apk",
              "release_notes": "- Faster cold-store stock sync\n- Updated thermal receipt layout"
            }
        """.trimIndent()

        val parsed = OtaReleaseInfo.parseJson(raw).getOrThrow()
        assertEquals(12, parsed.latestVersionCode)
        assertEquals("2.4.0", parsed.latestVersionName)
        assertEquals(
            "https://github.com/vishwa808/vj-agency-releases/releases/download/v2.4.0/vj-agency.apk",
            parsed.apkUrl
        )
        assertTrue(parsed.releaseNotes.contains("Faster cold-store stock sync"))
        assertFalse(parsed.isMandatory)

        val invalid = OtaReleaseInfo.parseJson("""{"latest_version_code": 5, "apk_url": ""}""")
        assertTrue(invalid.isFailure)
    }

    @Test
    fun `checkForUpdates emits Available only when latest_version_code exceeds installed versionCode`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transport = FakeVersionTransport {
            """
            {
              "latest_version_code": 5,
              "latest_version_name": "2.2.0",
              "apk_url": "https://github.com/vishwa808/vj-agency-releases/releases/download/v2.2.0/app-release.apk",
              "release_notes": "Improved route tracking and receipt stability."
            }
            """.trimIndent()
        }

        // 1. Installed version 5 -> up to date -> Hidden
        val upToDateManager = OtaUpdateManager(
            context = context,
            transport = transport,
            currentVersionCodeProvider = { 5 }
        )
        val noUpdateRes = upToDateManager.checkForUpdates(force = true)
        assertTrue(noUpdateRes.isSuccess)
        assertFalse(noUpdateRes.getOrThrow())
        assertEquals(OtaUpdateUiState.Hidden, upToDateManager.uiState.value)

        // 2. Installed version 1 -> newer version 5 available -> Available
        val outdatedManager = OtaUpdateManager(
            context = context,
            transport = transport,
            currentVersionCodeProvider = { 1 }
        )
        val hasUpdateRes = outdatedManager.checkForUpdates(force = true)
        assertTrue(hasUpdateRes.isSuccess)
        assertTrue(hasUpdateRes.getOrThrow())
        val state = outdatedManager.uiState.value
        assertTrue(state is OtaUpdateUiState.Available)
        assertEquals(5, (state as OtaUpdateUiState.Available).info.latestVersionCode)
        assertEquals(OtaUpdateManager.DEFAULT_VERSION_JSON_URL, transport.requestedUrls.last())

        // 3. Dismissing Later hides dialog for version 5 on passive checks, but force=true re-shows
        outdatedManager.dismissDialog()
        assertEquals(OtaUpdateUiState.Hidden, outdatedManager.uiState.value)
        outdatedManager.checkForUpdates(force = false)
        assertEquals(OtaUpdateUiState.Hidden, outdatedManager.uiState.value)
        outdatedManager.checkForUpdates(force = true)
        assertTrue(outdatedManager.uiState.value is OtaUpdateUiState.Available)
    }

    @Test
    fun `buildFileProviderApkUri generates valid content URI for downloaded APK`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)!!
        if (!downloadsDir.exists()) downloadsDir.mkdirs()
        val fakeApk = File(downloadsDir, "vj-agency-v9.apk").apply {
            writeText("dummy-apk")
        }

        val uri = OtaUpdateManager.buildFileProviderApkUri(context, fakeApk)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        assertTrue(uri.toString().contains("vj-agency-v9.apk"))

        fakeApk.delete()
    }

    @Test
    fun `OtaUpdateDialog renders Apple HIG New Version Available content and triggers actions`() {
        val info = OtaReleaseInfo(
            latestVersionCode = 8,
            latestVersionName = "2.3.0",
            apkUrl = "https://github.com/vishwa808/vj-agency-releases/releases/download/v2.3.0/app.apk",
            releaseNotes = "- Instant crate bill sync\n- Improved thermal Bluetooth printing"
        )
        var updateClicked = false
        var dismissClicked = false

        composeRule.setContent {
            MyApplicationTheme {
                OtaUpdateDialog(
                    uiState = OtaUpdateUiState.Available(info),
                    installedVersionCode = 1,
                    installedVersionName = "2.1.0",
                    onUpdateNow = { updateClicked = true },
                    onCancelDownload = {},
                    onInstallDownloadedApk = { _, _ -> },
                    onOpenInstallSettings = {},
                    onDismiss = { dismissClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("ota_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("New Version Available").assertIsDisplayed()
        composeRule.onNodeWithText("Update Now").assertIsDisplayed()
        composeRule.onNodeWithTag("ota_release_notes_text").assertIsDisplayed()

        composeRule.onNodeWithTag("ota_update_now_button").performClick()
        assertTrue(updateClicked)

        composeRule.onNodeWithTag("ota_update_later_button").performClick()
        assertTrue(dismissClicked)
    }
}
