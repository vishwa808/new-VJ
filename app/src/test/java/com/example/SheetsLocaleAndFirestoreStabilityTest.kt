package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.CloudDiagnosticState
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.firestore.computeCloudSyncHealthSnapshot
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.service.CloudSyncTelemetryStore
import com.example.data.sheets.GoogleSheetsApiClient
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsPreferences
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.example.data.sheets.GoogleSheetsTransport
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.data.sheets.SheetsHttpResponse
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SheetsLocaleAndFirestoreStabilityTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        appContext.getSharedPreferences("vj_google_sheets_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        CloudSyncTelemetryStore.resetForTest()
    }

    @After
    fun tearDown() {
        CloudSyncTelemetryStore.resetForTest()
    }

    private fun sampleOrder(id: String, createdAt: Long = 1735000000000L) = OrderEntity(
        id = id,
        shopId = "SHOP-1",
        shopName = "Sri Murugan Stores",
        staffId = "STAFF-1",
        staffName = "Ravi",
        customerType = "RETAIL",
        totalAmount = 420.0,
        totalPurchaseCost = 380.0,
        netProfit = 40.0,
        totalRetailerMargin = 30.0,
        cashReceived = 420.0,
        paymentMode = "CASH",
        status = "CONFIRMED",
        deliveryStatus = "DELIVERED",
        idempotencyKey = "IDEM-$id",
        createdAt = createdAt
    )

    private fun sampleItems(orderId: String) = listOf(
        OrderItemEntity(
            orderId = orderId,
            productId = "P-1",
            productName = "Arokya Full Cream",
            category = "Milk",
            sku = "ARO-FCM-500",
            quantity = 10,
            unit = "pkt",
            mrp = 45.0,
            sellingPrice = 42.0,
            unitPurchaseCost = 38.0,
            lineTotal = 420.0,
            netProfit = 40.0,
            lineRetailerMargin = 30.0
        )
    )

    // ==================== GOOGLE SHEETS TESTS ====================

    @Test
    fun `sheets01 en_IN is never sent in spreadsheet creation payload`() = runBlocking {
        val capturedBodies = mutableListOf<Pair<String, String?>>()
        val transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ): SheetsHttpResponse {
                capturedBodies += "$method $url" to jsonBody
                return if (url.endsWith("/spreadsheets")) {
                    SheetsHttpResponse(
                        200,
                        JSONObject()
                            .put("spreadsheetId", "ss-new-1")
                            .put("spreadsheetUrl", "https://docs.google.com/spreadsheets/d/ss-new-1")
                            .put("properties", JSONObject().put("title", GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE))
                            .toString()
                    )
                } else {
                    SheetsHttpResponse(200, "{}")
                }
            }
        }
        val client = GoogleSheetsApiClient(transport)

        val defaultRes = client.createAgencySpreadsheet("tok-1")
        assertTrue(defaultRes.isSuccess)
        val defaultProps = JSONObject(capturedBodies[0].second!!).getJSONObject("properties")
        assertFalse(defaultProps.has("locale"))
        assertEquals("Asia/Kolkata", defaultProps.getString("timeZone"))

        // Even if caller explicitly passes en_IN, it must be omitted rather than sent to Google Sheets API.
        capturedBodies.clear()
        val explicitEnInRes = client.createAgencySpreadsheet("tok-1", explicitSupportedLocale = "en_IN")
        assertTrue(explicitEnInRes.isSuccess)
        val enInProps = JSONObject(capturedBodies[0].second!!).getJSONObject("properties")
        assertFalse(enInProps.has("locale"))
        assertEquals("Asia/Kolkata", enInProps.getString("timeZone"))
    }

    @Test
    fun `sheets02 existing spreadsheet locale is preserved with zero updateSpreadsheetProperties call`() = runBlocking {
        val calls = mutableListOf<Pair<String, String?>>()
        val transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ): SheetsHttpResponse {
                calls += "$method $url" to jsonBody
                return SheetsHttpResponse(
                    200,
                    JSONObject()
                        .put("spreadsheetId", "ss-existing-99")
                        .put(
                            "properties",
                            JSONObject()
                                .put("title", "VJ Existing Workbook")
                                .put("locale", "en_GB")
                                .put("timeZone", "Asia/Kolkata")
                        )
                        .toString()
                )
            }
        }
        val client = GoogleSheetsApiClient(transport)
        val prefs = GoogleSheetsPreferences(appContext)
        val repo = GoogleSheetsSyncRepository(appContext, client, prefs)

        val existingWb = GoogleSheetsWorkbookConfig(
            spreadsheetId = "ss-existing-99",
            spreadsheetTitle = "VJ Existing Workbook",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/ss-existing-99"
        )
        val ensureRes = repo.ensureWorkbookConfigured("tok-1", "owner@example.com", existingWb)
        assertTrue(ensureRes.isSuccess)
        assertEquals("ss-existing-99", ensureRes.getOrThrow().spreadsheetId)

        val meta = client.fetchSpreadsheetProperties("tok-1", "ss-existing-99").getOrThrow()
        assertEquals("en_GB", meta.locale)
        assertEquals("Asia/Kolkata", meta.timeZone)
        assertTrue(calls.none { (it.second ?: "").contains("updateSpreadsheetProperties") })
    }

    @Test
    fun `sheets03 Asia Kolkata timezone is preserved in workbook creation and IST timestamp formatting`() {
        // 2024-12-24 00:00:00 UTC == 2024-12-24 05:30:00 IST (UTC+05:30)
        val utcMidnightMs = 1735000000000L // 2024-12-24T00:26:40Z -> 05:56:40 IST
        val formatted = GoogleSheetsApiClient.formatTimestamp(utcMidnightMs)
        assertEquals("2024-12-24 05:56:40", formatted)
        assertEquals("Asia/Kolkata", GoogleSheetsConfig.DEFAULT_TIMEZONE)
    }

    @Test
    fun `sheets04 workbook initialization succeeds without locale update and initializes tabs and headers`() = runBlocking {
        val requests = mutableListOf<Pair<String, String>>()
        val transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ): SheetsHttpResponse {
                requests += "$method $url" to jsonBody.orEmpty()
                return if (method == "POST" && url.endsWith("/spreadsheets")) {
                    SheetsHttpResponse(
                        200,
                        JSONObject()
                            .put("spreadsheetId", "ss-init-42")
                            .put("spreadsheetUrl", "https://docs.google.com/spreadsheets/d/ss-init-42")
                            .put("properties", JSONObject().put("title", "VJ Agency Live Orders"))
                            .toString()
                    )
                } else {
                    SheetsHttpResponse(200, JSONObject().put("totalUpdatedCells", 21).toString())
                }
            }
        }
        val repo = GoogleSheetsSyncRepository(appContext, GoogleSheetsApiClient(transport), GoogleSheetsPreferences(appContext))
        val res = repo.ensureWorkbookConfigured("tok-1", "admin@example.com")

        assertTrue(res.isSuccess)
        assertEquals("ss-init-42", res.getOrThrow().spreadsheetId)
        assertEquals(2, requests.size)
        val createdProps = JSONObject(requests[0].second).getJSONObject("properties")
        assertFalse(createdProps.has("locale"))
        assertEquals("Asia/Kolkata", createdProps.getString("timeZone"))
        assertTrue(requests[1].first.contains("values:batchUpdate"))
        assertTrue(requests[1].second.contains("Orders!A1:N1"))
        assertTrue(requests[1].second.contains("Order_Items!A1:G1"))
    }

    @Test
    fun `sheets05 failed writes are not counted as synced and surface detailed fieldViolation errors`() = runBlocking {
        val prefs = GoogleSheetsPreferences(appContext)
        prefs.saveWorkbookConfig(
            GoogleSheetsWorkbookConfig(
                spreadsheetId = "ss-fail-1",
                spreadsheetTitle = "VJ Sheet",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/ss-fail-1"
            )
        )
        val transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ): SheetsHttpResponse {
                return when {
                    method == "GET" && url.contains("/values/") ->
                        SheetsHttpResponse(200, JSONObject().put("values", JSONArray()).toString())
                    method == "POST" && url.contains(":append") ->
                        SheetsHttpResponse(
                            400,
                            """{"error":{"code":400,"status":"INVALID_ARGUMENT","message":"Invalid value","details":[{"fieldViolations":[{"field":"properties.locale","description":"Unsupported locale: en_IN"}]}]}}"""
                        )
                    else -> SheetsHttpResponse(200, "{}")
                }
            }
        }
        val repo = GoogleSheetsSyncRepository(appContext, GoogleSheetsApiClient(transport), prefs)
        val syncRes = repo.syncAllOrdersWithSheet(
            context = appContext,
            localOrders = listOf(sampleOrder("ORD-FAIL-1")),
            itemsProvider = { sampleItems(it) },
            routeResolver = { "North Beat" },
            explicitAccessToken = "tok-1"
        )

        assertTrue(syncRes.isFailure)
        val msg = syncRes.exceptionOrNull()?.message.orEmpty()
        assertTrue(msg.contains("INVALID_ARGUMENT"))
        assertTrue(msg.contains("Unsupported locale"))
        assertFalse(prefs.getSyncedOrderIds().contains("ORD-FAIL-1"))
    }

    @Test
    fun `sheets06 retried writes do not create duplicate rows and lookup failure aborts append`() = runBlocking {
        val appendedIds = mutableListOf<String>()
        var lookupFails = false
        val rows = mutableListOf<String>()

        val transport = object : GoogleSheetsTransport {
            override suspend fun execute(
                method: String,
                url: String,
                accessToken: String,
                jsonBody: String?
            ): SheetsHttpResponse {
                return when {
                    method == "GET" && url.contains("Orders%21A2%3AA") -> {
                        if (lookupFails) {
                            SheetsHttpResponse(503, """{"error":{"code":503,"status":"UNAVAILABLE","message":"Backend busy"}}""")
                        } else {
                            val arr = JSONArray()
                            rows.forEach { id -> arr.put(JSONArray().put(id)) }
                            SheetsHttpResponse(200, JSONObject().put("values", arr).toString())
                        }
                    }
                    method == "POST" && url.contains(":append") -> {
                        val orderId = JSONObject(jsonBody!!).getJSONArray("values").getJSONArray(0).getString(0)
                        appendedIds += orderId
                        rows += orderId
                        SheetsHttpResponse(
                            200,
                            JSONObject().put("updates", JSONObject().put("updatedRange", "Orders!A${rows.size + 1}:N${rows.size + 1}")).toString()
                        )
                    }
                    method == "PUT" -> {
                        SheetsHttpResponse(200, JSONObject().put("updatedRows", 1).toString())
                    }
                    else -> SheetsHttpResponse(200, "{}")
                }
            }
        }
        val client = GoogleSheetsApiClient(transport)
        val ord = sampleOrder("ORD-DUP-1")

        // 1. Lookup failure MUST abort append instead of appending a duplicate blindly.
        lookupFails = true
        val lookupFailRes = client.appendOrUpsertOrderToSheet("tok-1", "ss-1", ord, emptyList(), "Beat A")
        assertTrue(lookupFailRes.isFailure)
        assertTrue(appendedIds.isEmpty())

        // 2. First real insert appends once.
        lookupFails = false
        assertTrue(client.appendOrUpsertOrderToSheet("tok-1", "ss-1", ord, emptyList(), "Beat A").isSuccess)
        assertEquals(listOf("ORD-DUP-1"), appendedIds)

        // 3. Retry after insert finds existing row and uses PUT upsert instead of appending a duplicate.
        val retryRes = client.appendOrUpsertOrderToSheet("tok-1", "ss-1", ord, emptyList(), "Beat A")
        assertTrue(retryRes.isSuccess)
        assertEquals(2, retryRes.getOrThrow())
        assertEquals(listOf("ORD-DUP-1"), appendedIds)
    }

    // ==================== FIRESTORE HEALTH STABILITY TESTS ====================

    private fun healthySnapshot(
        isNetworkOnline: Boolean = true,
        activeListenerCount: Int = 3,
        hasServerConfirmedSnapshot: Boolean = CloudSyncTelemetryStore.snapshot.value.hasServerConfirmedSnapshot,
        lastFailureReason: String? = CloudSyncTelemetryStore.snapshot.value.lastListenerError
            ?: CloudSyncTelemetryStore.snapshot.value.lastProbeError,
        lastErrorCode: String? = CloudSyncTelemetryStore.snapshot.value.lastListenerErrorCode
            ?: CloudSyncTelemetryStore.snapshot.value.lastProbeErrorCode,
        sheetsStatus: OptionalIntegrationStatus = OptionalIntegrationStatus.OPTIONAL_STANDBY,
        sheetsDetail: String = "Standby"
    ) = computeCloudSyncHealthSnapshot(
        firebaseConfigured = true,
        isPlaceholderConfig = false,
        projectId = "gen-lang-client-0123639539",
        isGoogleSignedIn = true,
        signedInEmail = "capvishwavs360d@gmail.com",
        isEmailVerified = true,
        isRoleAuthorized = true,
        roleLabel = "ADMIN",
        isNetworkOnline = isNetworkOnline,
        activeListenerCount = activeListenerCount,
        hasServerConfirmedSnapshot = hasServerConfirmedSnapshot,
        isCacheOnlySnapshot = !hasServerConfirmedSnapshot,
        lastServerReadAtMs = CloudSyncTelemetryStore.snapshot.value.lastServerReadAtMs,
        lastServerWriteAtMs = CloudSyncTelemetryStore.snapshot.value.lastServerWriteAtMs,
        lastFailureReason = lastFailureReason,
        lastErrorCode = lastErrorCode,
        sheetsIntegrationStatus = sheetsStatus,
        sheetsDetail = sheetsDetail
    )

    @Test
    fun `fs01 one transient timeout followed by server verification stays LIVE without flapping`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 1000L)
        CloudSyncTelemetryStore.markServerWrite(atMs = 1100L)
        assertEquals(CloudDiagnosticState.LIVE, healthySnapshot().diagnosticState)

        // Single transient timeout while server connection was already verified healthy
        CloudSyncTelemetryStore.recordPingResult(
            ok = false,
            latencyMs = 4000L,
            errorMessage = "PING_TIMEOUT_4S",
            errorCode = "DEADLINE_EXCEEDED"
        )
        val duringBlip = healthySnapshot()
        assertEquals(CloudDiagnosticState.LIVE, duringBlip.diagnosticState)
        assertEquals(1, CloudSyncTelemetryStore.snapshot.value.consecutiveTransientFailures)
        assertEquals(1000L, duringBlip.lastServerReadAtMs)
        assertEquals(1100L, duringBlip.lastServerWriteAtMs)

        // Next server ping succeeds and clears the buffered blip
        CloudSyncTelemetryStore.recordPingResult(ok = true, latencyMs = 140L)
        assertEquals(CloudDiagnosticState.LIVE, healthySnapshot().diagnosticState)
        assertEquals(0, CloudSyncTelemetryStore.snapshot.value.consecutiveTransientFailures)
        assertTrue(CloudSyncTelemetryStore.healthTransitions.value.any { it.recoveryResult == "RECOVERED" })
    }

    @Test
    fun `fs02 realtime listener reconnect single hiccup stays LIVE while repeated failures degrade`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 2000L)
        CloudSyncTelemetryStore.markListenerError("Temporary UNAVAILABLE", "UNAVAILABLE")
        assertEquals(CloudDiagnosticState.LIVE, healthySnapshot().diagnosticState)

        // Second consecutive transient error escalates honestly to DEGRADED
        CloudSyncTelemetryStore.markListenerError("Still UNAVAILABLE", "UNAVAILABLE")
        val degraded = healthySnapshot()
        assertEquals(CloudDiagnosticState.DEGRADED, degraded.diagnosticState)
        assertEquals("UNAVAILABLE", degraded.errorCode)
        assertEquals(2000L, degraded.lastServerReadAtMs)
    }

    @Test
    fun `fs03 genuine offline condition reports OFFLINE and preserves timestamps`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 3000L)
        CloudSyncTelemetryStore.markServerWrite(atMs = 3100L)

        val offlineSnap = healthySnapshot(isNetworkOnline = false)
        assertEquals(CloudDiagnosticState.OFFLINE, offlineSnap.diagnosticState)
        assertFalse(offlineSnap.isGenuineCloudSyncHealthy)
        assertEquals(3000L, offlineSnap.lastServerReadAtMs)
        assertEquals(3100L, offlineSnap.lastServerWriteAtMs)
    }

    @Test
    fun `fs04 repeated server write failure escalates to DEGRADED and keeps last read and write timestamps`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 4000L)
        CloudSyncTelemetryStore.markServerWrite(atMs = 4100L)

        CloudSyncTelemetryStore.recordProbeResult(
            readOk = true,
            writeOk = false,
            latencyMs = 500L,
            errorMessage = "Write timed out",
            errorCode = "DEADLINE_EXCEEDED"
        )
        assertEquals(CloudDiagnosticState.LIVE, healthySnapshot().diagnosticState)

        CloudSyncTelemetryStore.recordProbeResult(
            readOk = true,
            writeOk = false,
            latencyMs = 520L,
            errorMessage = "Write timed out again",
            errorCode = "DEADLINE_EXCEEDED"
        )
        val degraded = healthySnapshot()
        assertEquals(CloudDiagnosticState.DEGRADED, degraded.diagnosticState)
        assertEquals("DEADLINE_EXCEEDED", degraded.errorCode)
        assertEquals(4100L, degraded.lastServerWriteAtMs)
    }

    @Test
    fun `fs05 permission denied immediately degrades and is NOT wiped by unrelated server read or clearTransientErrors`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 5000L)
        CloudSyncTelemetryStore.recordProbeResult(
            readOk = true,
            writeOk = false,
            latencyMs = 90L,
            errorMessage = "PERMISSION_DENIED writing sync_probes",
            errorCode = "PERMISSION_DENIED"
        )
        assertEquals(CloudDiagnosticState.DEGRADED, healthySnapshot().diagnosticState)
        assertEquals("PERMISSION_DENIED", healthySnapshot().errorCode)

        // Unrelated snapshot read or outbox transient clear must NOT hide PERMISSION_DENIED.
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 5500L)
        CloudSyncTelemetryStore.clearTransientErrors()
        assertEquals(CloudDiagnosticState.DEGRADED, healthySnapshot().diagnosticState)
        assertEquals("PERMISSION_DENIED", healthySnapshot().errorCode)
    }

    @Test
    fun `fs06 optional Google Sheets failure leaves Firestore strictly LIVE`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 6000L)
        val snap = healthySnapshot(
            sheetsStatus = OptionalIntegrationStatus.CONFIGURED_ERROR,
            sheetsDetail = "Sheets API (400, INVALID_ARGUMENT): Unsupported locale: en_IN"
        )
        assertEquals(CloudDiagnosticState.LIVE, snap.diagnosticState)
        assertTrue(snap.isGenuineCloudSyncHealthy)
        assertEquals(OptionalIntegrationStatus.CONFIGURED_ERROR, snap.sheetsIntegrationStatus)
    }

    @Test
    fun `fs07 recovery from DEGRADED to LIVE happens after full server read and write probe verification`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = true, atMs = 7000L)
        CloudSyncTelemetryStore.recordProbeResult(
            readOk = true,
            writeOk = false,
            latencyMs = 100L,
            errorMessage = "PERMISSION_DENIED on sync_probes",
            errorCode = "PERMISSION_DENIED"
        )
        assertEquals(CloudDiagnosticState.DEGRADED, healthySnapshot().diagnosticState)

        // Full authenticated read + write probe succeeds -> recovers cleanly to LIVE and logs transition
        CloudSyncTelemetryStore.recordProbeResult(
            readOk = true,
            writeOk = true,
            latencyMs = 120L
        )
        val recovered = healthySnapshot()
        assertEquals(CloudDiagnosticState.LIVE, recovered.diagnosticState)
        assertNull(recovered.errorCode)
        val topTransition = CloudSyncTelemetryStore.healthTransitions.value.firstOrNull()
        assertNotNull(topTransition)
        assertEquals("DEGRADED", topTransition!!.previousState)
        assertEquals("LIVE", topTransition.newState)
        assertEquals("RECOVERED", topTransition.recoveryResult)
    }

    @Test
    fun `fs08 cache-only snapshot never falsely reports LIVE`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = false, atMs = 8000L)
        assertFalse(CloudSyncTelemetryStore.hasServerConfirmedSnapshot.value)

        val snap = healthySnapshot(hasServerConfirmedSnapshot = false)
        assertEquals(CloudDiagnosticState.CACHE_ONLY, snap.diagnosticState)
        assertFalse(snap.isGenuineCloudSyncHealthy)
        assertTrue(snap.isCacheOnlySnapshot)
    }
}
