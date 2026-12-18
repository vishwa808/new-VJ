package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.drive.DriveHttpResponse
import com.example.data.drive.GoogleDriveApiClient
import com.example.data.drive.GoogleDriveApiException
import com.example.data.drive.GoogleDriveBackupRepository
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.drive.GoogleDriveConfig
import com.example.data.drive.GoogleDrivePreferences
import com.example.data.drive.GoogleDriveTransport
import com.example.data.firestore.OutboxReplayProcessor
import com.example.data.local.AppDatabase
import com.example.data.model.SyncOutboxEntity
import com.example.data.repository.AgencyRepository
import com.example.data.service.CloudHeartbeatProber
import com.example.data.service.CloudServiceProbeStatus
import com.example.data.sheets.AppsScriptHtmlResponseException
import com.example.data.sheets.AppsScriptWebhookClient
import com.example.data.sheets.AppsScriptWebhookPayload
import com.example.data.sheets.GoogleSheetsApiClient
import com.example.data.sheets.GoogleSheetsApiException
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.data.sheets.GoogleSheetsPreferences
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.example.data.sheets.GoogleSheetsTransport
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.sheets.SheetsHttpResponse
import com.example.data.sheets.WebhookPostResult
import com.example.data.sheets.WebhookTransport
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleStatusPill
import com.example.ui.screens.resolveSheetsWebhookCardState
import com.example.ui.theme.VJAgencyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriveSheetsIsolationAndHardeningTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("vj_google_sheets_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("vj_google_drive_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        GoogleSheetsOAuthHelper.clearAllCachedTokensForTest()
        database = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
    }

    @After
    fun tearDown() {
        GoogleSheetsOAuthHelper.clearAllCachedTokensForTest()
        database.close()
    }

    // 1. Sheets failure does not change Drive state.
    @Test
    fun `test01 sheets failure does not change drive state`() {
        val vm = AgencyViewModel(app)
        val initialDriveState = vm.googleDriveState.value

        vm.reportSheetsAuthError("Sheets API (403, accessNotConfigured): Google Sheets API is not enabled")

        assertTrue(vm.googleSheetsState.value is GoogleSheetsConnectionState.Error)
        assertEquals(initialDriveState, vm.googleDriveState.value)
        assertFalse(vm.googleDriveState.value is GoogleDriveBackupState.Error)
    }

    // 2. Drive failure does not change Sheets state.
    @Test
    fun `test02 drive failure does not change sheets state`() {
        val vm = AgencyViewModel(app)
        val initialSheetsState = vm.googleSheetsState.value

        vm.reportDriveAuthError("Drive API (403, accessNotConfigured): Google Drive API is not enabled")

        assertTrue(vm.googleDriveState.value is GoogleDriveBackupState.Error)
        assertEquals(initialSheetsState, vm.googleSheetsState.value)
        assertFalse(vm.googleSheetsState.value is GoogleSheetsConnectionState.Error)
    }

    // 3. Drive and Sheets tokens are isolated.
    @Test
    fun `test03 drive and sheets tokens are strictly isolated`() {
        assertEquals(listOf(GoogleDriveConfig.DRIVE_FILE_SCOPE), GoogleDriveConfig.ALL_DRIVE_SCOPES)
        assertEquals(listOf(GoogleSheetsConfig.SHEETS_SCOPE), GoogleSheetsConfig.SHEETS_ONLY_SCOPES)
        assertFalse(GoogleDriveConfig.ALL_DRIVE_SCOPES.contains(GoogleDriveConfig.DRIVE_FULL_SCOPE))
        assertFalse(GoogleSheetsConfig.ALL_WORKSPACE_SCOPES.contains(GoogleDriveConfig.DRIVE_FILE_SCOPE))
        assertFalse(GoogleSheetsConfig.ALL_WORKSPACE_SCOPES.contains(GoogleDriveConfig.DRIVE_FULL_SCOPE))

        GoogleSheetsOAuthHelper.cacheDriveToken("drive-tok-123", GoogleDriveConfig.ALL_DRIVE_SCOPES)
        GoogleSheetsOAuthHelper.cacheSheetsToken("sheets-tok-456", GoogleSheetsConfig.SHEETS_ONLY_SCOPES)

        assertEquals("drive-tok-123", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
        assertEquals("sheets-tok-456", GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())

        GoogleSheetsOAuthHelper.clearSheetsCachedToken()
        assertNull(GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
        assertEquals("drive-tok-123", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())

        GoogleSheetsOAuthHelper.cacheSheetsToken("sheets-tok-789", GoogleSheetsConfig.SHEETS_ONLY_SCOPES)
        GoogleSheetsOAuthHelper.clearDriveCachedToken()
        assertNull(GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
        assertEquals("sheets-tok-789", GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
    }

    // 4. HTTP 403 does not clear shared or unrelated service token.
    @Test
    fun `test04 http 403 does not clear drive or sheets cached tokens and preserves errorReason`() = runBlocking {
        GoogleSheetsOAuthHelper.cacheDriveToken("drive-tok-keep", GoogleDriveConfig.ALL_DRIVE_SCOPES)
        GoogleSheetsOAuthHelper.cacheSheetsToken("sheets-tok-keep", GoogleSheetsConfig.SHEETS_ONLY_SCOPES)

        val drive403Transport = object : GoogleDriveTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                contentType: String,
                rawBody: String?
            ) = DriveHttpResponse(
                statusCode = 403,
                body = """{"error":{"code":403,"message":"Google Drive API has not been used","errors":[{"reason":"accessNotConfigured"}]}}"""
            )
        }
        val driveRepo = GoogleDriveBackupRepository(
            context = app,
            apiClient = GoogleDriveApiClient(drive403Transport),
            preferences = GoogleDrivePreferences(app)
        )
        val driveRes = driveRepo.verifyDriveAccount(app, explicitAccessToken = "drive-tok-keep")
        assertTrue(driveRes.isFailure)
        val driveErr = driveRes.exceptionOrNull() as GoogleDriveApiException
        assertEquals(403, driveErr.statusCode)
        assertEquals("accessNotConfigured", driveErr.errorReason)
        assertEquals("drive-tok-keep", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
        assertEquals("sheets-tok-keep", GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())

        val sheets403Transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ) = SheetsHttpResponse(
                statusCode = 403,
                body = """{"error":{"code":403,"message":"Insufficient permission","errors":[{"reason":"insufficientPermissions"}]}}"""
            )
        }
        val sheetsRepo = GoogleSheetsSyncRepository(
            context = app,
            apiClient = GoogleSheetsApiClient(sheets403Transport),
            preferences = GoogleSheetsPreferences(app)
        )
        val sheetsRes = sheetsRepo.ensureWorkbookConfigured("sheets-tok-keep", "owner@example.com")
        assertTrue(sheetsRes.isFailure)
        val sheetsErr = sheetsRes.exceptionOrNull() as GoogleSheetsApiException
        assertEquals(403, sheetsErr.statusCode)
        assertEquals("insufficientPermissions", sheetsErr.errorReason)
        assertEquals("sheets-tok-keep", GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
        assertEquals("drive-tok-keep", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
    }

    // 5. HTTP 401 triggers service-specific reauthorization only.
    @Test
    fun `test05 http 401 clears only the failing service token`() = runBlocking {
        GoogleSheetsOAuthHelper.cacheDriveToken("drive-tok-valid", GoogleDriveConfig.ALL_DRIVE_SCOPES)
        GoogleSheetsOAuthHelper.cacheSheetsToken("sheets-tok-expired", GoogleSheetsConfig.SHEETS_ONLY_SCOPES)

        val sheets401Transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ) = SheetsHttpResponse(
                statusCode = 401,
                body = """{"error":{"code":401,"message":"Invalid Credentials","errors":[{"reason":"authError"}]}}"""
            )
        }
        val sheetsRepo = GoogleSheetsSyncRepository(
            context = app,
            apiClient = GoogleSheetsApiClient(sheets401Transport),
            preferences = GoogleSheetsPreferences(app)
        )
        val sheetsRes = sheetsRepo.ensureWorkbookConfigured("sheets-tok-expired", "owner@example.com")
        assertTrue(sheetsRes.isFailure)
        assertNull(GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
        assertEquals("drive-tok-valid", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())

        // Now verify Drive 401 clears ONLY Drive token
        GoogleSheetsOAuthHelper.cacheSheetsToken("sheets-tok-valid", GoogleSheetsConfig.SHEETS_ONLY_SCOPES)
        GoogleSheetsOAuthHelper.cacheDriveToken("drive-tok-expired", GoogleDriveConfig.ALL_DRIVE_SCOPES)
        val drive401Transport = object : GoogleDriveTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                contentType: String,
                rawBody: String?
            ) = DriveHttpResponse(
                statusCode = 401,
                body = """{"error":{"code":401,"message":"Invalid Credentials","errors":[{"reason":"authError"}]}}"""
            )
        }
        val driveRepo = GoogleDriveBackupRepository(
            context = app,
            apiClient = GoogleDriveApiClient(drive401Transport),
            preferences = GoogleDrivePreferences(app)
        )
        val driveRes = driveRepo.verifyDriveAccount(app, explicitAccessToken = "drive-tok-expired")
        assertTrue(driveRes.isFailure)
        assertNull(GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
        assertEquals("sheets-tok-valid", GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
    }

    // 6. Missing webhook URL results in OPTIONAL_STANDBY.
    @Test
    fun `test06 missing webhook URL results in OPTIONAL_STANDBY`() {
        val prefs = GoogleSheetsPreferences(app)
        assertEquals("", prefs.getSheetWebhookUrl())

        val vm = AgencyViewModel(app)
        assertTrue(vm.googleSheetsState.value is GoogleSheetsConnectionState.NeedsSetup)

        val cardUi = resolveSheetsWebhookCardState(
            sheetsState = vm.googleSheetsState.value,
            hasWebhook = false,
            isSheetSyncing = false
        )
        assertEquals(OptionalIntegrationStatus.OPTIONAL_STANDBY, cardUi.status)
        assertEquals("OPTIONAL STANDBY", cardUi.label)
        assertFalse(cardUi.isConnected)
        assertFalse(cardUi.isError)
    }

    // 7. No automatic polling occurs for an unset webhook.
    @Test
    fun `test07 unset webhook skips HTTP calls without polling errors`() = runBlocking {
        val httpCalls = AtomicInteger(0)
        val countingTransport = object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String): WebhookPostResult {
                httpCalls.incrementAndGet()
                return WebhookPostResult(statusCode = 200, responseBody = """{"ok":true}""")
            }
        }
        val client = AppsScriptWebhookClient(transport = countingTransport)
        val payload = AppsScriptWebhookPayload(action = "ORDER_CONFIRMED", branchId = "VJ-HQ")

        val blankRes = client.postPayload("", payload)
        assertTrue(blankRes.isSuccess)
        assertTrue(blankRes.getOrThrow().skipped)

        val unsetRes = client.postPayload("UNSET", payload)
        assertTrue(unsetRes.isSuccess)
        assertTrue(unsetRes.getOrThrow().skipped)

        assertEquals(0, httpCalls.get())
    }

    // 8. Invalid JSON, HTML, empty body, missing success flag, 401/403 token rejection, timeout, and secret redaction.
    @Test
    fun `test08 webhook rejects invalid JSON, HTML, empty, missing success, auth failures, and redacts secrets`() = runBlocking {
        val fakeUrl = "https://script.google.com/macros/s/AKfycbxTestFake/exec"
        val payload = AppsScriptWebhookPayload(action = "ORDER_CONFIRMED", branchId = "VJ-HQ", token = "super-secret-tok-999")

        val htmlClient = AppsScriptWebhookClient(object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String) =
                WebhookPostResult(statusCode = 200, responseBody = "<!doctype html><html><title>Sign in</title></html>")
        })
        assertTrue(htmlClient.postPayload(fakeUrl, payload).exceptionOrNull() is AppsScriptHtmlResponseException)

        val emptyClient = AppsScriptWebhookClient(object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String) =
                WebhookPostResult(statusCode = 200, responseBody = "   ")
        })
        assertTrue(emptyClient.postPayload(fakeUrl, payload).isFailure)

        val badJsonClient = AppsScriptWebhookClient(object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String) =
                WebhookPostResult(statusCode = 200, responseBody = "{not-valid-json")
        })
        assertTrue(badJsonClient.postPayload(fakeUrl, payload).isFailure)

        val missingOkClient = AppsScriptWebhookClient(object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String) =
                WebhookPostResult(statusCode = 200, responseBody = """{"message":"received"}""")
        })
        assertTrue(missingOkClient.postPayload(fakeUrl, payload).isFailure)

        val rejectedTokenClient = AppsScriptWebhookClient(object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String) =
                WebhookPostResult(statusCode = 403, responseBody = """{"error":"forbidden"}""")
        })
        val rejectedErr = rejectedTokenClient.postPayload(fakeUrl, payload).exceptionOrNull()
        assertNotNull(rejectedErr)
        assertTrue(rejectedErr?.message?.contains("403") == true)

        val timeoutClient = AppsScriptWebhookClient(object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String): WebhookPostResult {
                throw SocketTimeoutException("read timed out")
            }
        })
        assertTrue(timeoutClient.postPayload(fakeUrl, payload).exceptionOrNull() is SocketTimeoutException)

        // Secret redaction check
        val redacted = GoogleSheetsOAuthHelper.redactSensitiveText(
            "Authorization: Bearer ya29.a0AfH6SMFakeToken&access_token=abc123&token=secret999"
        )
        assertFalse(redacted.contains("ya29.a0AfH6SMFakeToken"))
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("secret999"))
    }

    // 9. A Sheets failure does not alter successful Firestore delivery.
    @Test
    fun `test09 sheets failure does not alter successful firestore delivery`() = runBlocking {
        val outbox = SyncOutboxEntity(
            id = "OUT-ISO-1",
            eventType = "ORDER_CONFIRMED",
            entityId = "ORD-1",
            payloadJson = "{}",
            idempotencyKey = "OUT-ISO-1",
            status = "SYNCED",
            firestoreStatus = "SYNCED",
            sheetsStatus = "PENDING",
            retryCount = 0,
            lastError = null,
            syncedAt = 1700000000000L
        )
        database.syncOutboxDao().insertEvent(outbox)

        // Simulate Sheets-only failure update
        repository.updateOutboxSheetsStatusOnly(outbox.id, "FAILED")
        val reloaded = database.syncOutboxDao().getAllOutboxEventsFlow().first().first { it.id == outbox.id }

        assertEquals("SYNCED", reloaded.status)
        assertEquals("SYNCED", reloaded.firestoreStatus)
        assertEquals("FAILED", reloaded.sheetsStatus)
        assertEquals(0, reloaded.retryCount)
        assertNull(reloaded.lastError)
        assertEquals(1700000000000L, reloaded.syncedAt)

        val outcome = OutboxReplayProcessor.computeIsolatedOutboxOutcome(
            nextFsStatus = "SYNCED",
            fsAttemptedAgainstServer = true,
            fsError = null,
            existingSyncedAt = null,
            nowMs = 1700000005000L
        )
        assertEquals("SYNCED", outcome.overallStatus)
        assertEquals(0, outcome.firestoreRetryIncrement)
        assertNull(outcome.firestoreLastError)
        assertEquals(1700000005000L, outcome.syncedAt)
    }

    // 10. Sheets retries do not increment Firestore retry counts.
    @Test
    fun `test10 sheets retries track independently without incrementing firestore retryCount`() {
        val prefs = GoogleSheetsPreferences(app)
        val eventId = "OUT-RETRY-42"

        assertEquals(0, prefs.getSheetsRetryCount(eventId))
        assertEquals(1, prefs.incrementSheetsRetryCount(eventId))
        assertEquals(2, prefs.incrementSheetsRetryCount(eventId))
        prefs.saveSheetsLastError(eventId, "Webhook timeout with Bearer ya29.secretTokenVal")

        assertEquals(2, prefs.getSheetsRetryCount(eventId))
        val savedErr = prefs.getSheetsLastError(eventId)
        assertNotNull(savedErr)
        assertFalse(savedErr!!.contains("ya29.secretTokenVal"))

        val outcomeWhenFsSkipped = OutboxReplayProcessor.computeIsolatedOutboxOutcome(
            nextFsStatus = "SYNCED",
            fsAttemptedAgainstServer = false,
            fsError = null,
            existingSyncedAt = 1700000001000L
        )
        assertEquals(0, outcomeWhenFsSkipped.firestoreRetryIncrement)
        assertEquals("SYNCED", outcomeWhenFsSkipped.overallStatus)

        prefs.clearSheetsRetryState(eventId)
        assertEquals(0, prefs.getSheetsRetryCount(eventId))
        assertNull(prefs.getSheetsLastError(eventId))
    }

    // 11. A configured webhook does not automatically mean ONLINE.
    @Test
    fun `test11 configured webhook alone reports STANDBY not ONLINE in CloudHeartbeatProber`() = runBlocking {
        val prefs = GoogleSheetsPreferences(app)
        prefs.saveSheetWebhookUrl("https://script.google.com/macros/s/AKfycbxTestFake/exec")

        val probeResult = CloudHeartbeatProber.defaultGoogleSheetsProbe(
            context = app,
            accessToken = null
        )

        assertEquals(CloudServiceProbeStatus.STANDBY, probeResult.status)
        assertNull(probeResult.latencyMs)
        assertFalse(probeResult.status == CloudServiceProbeStatus.ONLINE)
    }

    // 12. Diagnostics UI displays actual error instead of WEBHOOK LIVE.
    @Test
    fun `test12 diagnostics card displays CONFIGURED ERROR and message instead of WEBHOOK LIVE`() {
        val errorMsg = "Apps Script webhook token/access rejected (HTTP 403)."
        val pillUi = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Error(message = errorMsg),
            hasWebhook = true,
            isSheetSyncing = false
        )

        assertEquals(OptionalIntegrationStatus.CONFIGURED_ERROR, pillUi.status)
        assertEquals("CONFIGURED ERROR", pillUi.label)
        assertTrue(pillUi.isError)
        assertFalse(pillUi.isConnected)
        assertEquals(errorMsg, pillUi.errorMessage)

        composeRule.setContent {
            VJAgencyTheme {
                Column {
                    AppleStatusPill(
                        text = pillUi.label,
                        modifier = Modifier.testTag("pill_google_sheets_status")
                    )
                    if (pillUi.isError && !pillUi.errorMessage.isNullOrBlank()) {
                        Text(
                            text = pillUi.errorMessage,
                            modifier = Modifier.testTag("txt_google_sheets_error")
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pill_google_sheets_status")
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("CONFIGURED ERROR")))
        composeRule.onNodeWithText("WEBHOOK LIVE").assertDoesNotExist()
        composeRule.onNodeWithTag("txt_google_sheets_error")
            .assertIsDisplayed()
            .assertTextEquals(errorMsg)
    }
}
