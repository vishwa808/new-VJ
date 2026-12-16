package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.example.data.update.OtaReleaseInfo
import com.example.data.update.OtaUpdateManager
import com.example.data.update.OtaUpdateUiState
import com.example.data.update.OtaVersionTransport
import com.example.ui.components.OtaUpdateDialog
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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

    @Before
    @After
    fun resetFileProviderStaticCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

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
    fun `parseJson parses camelCase PythonAnywhere version metadata and enforces HTTPS`() {
        assertEquals(
            "https://vishwa808.pythonanywhere.com/version.json",
            OtaUpdateManager.DEFAULT_VERSION_JSON_URL
        )

        val camelRaw = """
            {
              "latestVersionCode": 14,
              "latestVersionName": "2.5.0",
              "apkDownloadUrl": "https://vishwa808.pythonanywhere.com/releases/vj-agency-2.5.0.apk",
              "forceUpdate": true,
              "releaseNotes": "- Production credential login\n- Faster sync engine"
            }
        """.trimIndent()

        val camelParsed = OtaReleaseInfo.parseJson(camelRaw).getOrThrow()
        assertEquals(14, camelParsed.latestVersionCode)
        assertEquals("2.5.0", camelParsed.latestVersionName)
        assertEquals(
            "https://vishwa808.pythonanywhere.com/releases/vj-agency-2.5.0.apk",
            camelParsed.apkUrl
        )
        assertTrue(camelParsed.isMandatory)
        assertTrue(camelParsed.releaseNotes.contains("Production credential login"))

        val snakeRaw = """
            {
              "latest_version_code": 12,
              "latest_version_name": "2.4.0",
              "apk_url": "https://vishwa808.pythonanywhere.com/releases/vj-agency.apk",
              "release_notes": "- Faster cold-store stock sync"
            }
        """.trimIndent()

        val snakeParsed = OtaReleaseInfo.parseJson(snakeRaw).getOrThrow()
        assertEquals(12, snakeParsed.latestVersionCode)
        assertFalse(snakeParsed.isMandatory)

        val insecureHttp = OtaReleaseInfo.parseJson(
            """{"latestVersionCode": 15, "apkDownloadUrl": "http://vishwa808.pythonanywhere.com/app.apk"}"""
        )
        assertTrue(insecureHttp.isFailure)

        val missingUrl = OtaReleaseInfo.parseJson("""{"latestVersionCode": 5, "apkDownloadUrl": ""}""")
        assertTrue(missingUrl.isFailure)
    }

    @Test
    fun `checkForUpdates emits Available only when latestVersionCode exceeds installed versionCode`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transport = FakeVersionTransport {
            """
            {
              "latestVersionCode": 5,
              "latestVersionName": "2.2.0",
              "apkDownloadUrl": "https://vishwa808.pythonanywhere.com/releases/app-release.apk",
              "forceUpdate": false,
              "releaseNotes": "Improved route tracking and receipt stability."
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
        assertEquals("https://vishwa808.pythonanywhere.com/version.json", transport.requestedUrls.last())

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
        val exportCacheDir = File(context.cacheDir, "exports").apply {
            if (!exists()) mkdirs()
        }
        val fakeApk = File(exportCacheDir, "vj-agency-v9.apk").apply {
            writeText("dummy-apk")
        }

        val uri = OtaUpdateManager.buildFileProviderApkUri(context, fakeApk)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        assertTrue(uri.toString().contains("vj-agency-v9.apk"))

        fakeApk.delete()
    }

    @Test
    fun `OtaUpdateDialog hides Later button when forceUpdate is true`() {
        val info = OtaReleaseInfo(
            latestVersionCode = 8,
            latestVersionName = "2.3.0",
            apkUrl = "https://vishwa808.pythonanywhere.com/releases/app.apk",
            releaseNotes = "- Critical production security update",
            isMandatory = true
        )
        var updateClicked = false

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
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("ota_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("Update Now").assertIsDisplayed()
        composeRule.onNodeWithTag("ota_update_later_button").assertDoesNotExist()

        composeRule.onNodeWithTag("ota_update_now_button").performClick()
        assertTrue(updateClicked)
    }
}
