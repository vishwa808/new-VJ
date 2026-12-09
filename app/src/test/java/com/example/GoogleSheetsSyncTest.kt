package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.repository.AgencyRepository
import com.example.data.sheets.GoogleSheetsApiClient
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsPreferences
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.example.data.sheets.GoogleSheetsTransport
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.data.sheets.SheetsHttpResponse
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.HeaderRedundancyStatusStrip
import com.example.ui.components.HeaderRedundancyStatuses
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleSheetsSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository
    private lateinit var appContext: Context

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
        GoogleSheetsPreferences(appContext).clear()
    }

    @After
    fun teardown() {
        GoogleSheetsPreferences(appContext).clear()
        database.close()
    }

    private data class RecordedCall(
        val method: String,
        val url: String,
        val accessToken: String,
        val jsonBody: String?
    )

    private class FakeGoogleSheetsTransport(
        private val responder: (RecordedCall) -> SheetsHttpResponse
    ) : GoogleSheetsTransport {
        val calls = mutableListOf<RecordedCall>()

        override suspend fun execute(
            method: String,
            url: String,
            accessToken: String,
            jsonBody: String?
        ): SheetsHttpResponse {
            val call = RecordedCall(method, url, accessToken, jsonBody)
            calls.add(call)
            return responder(call)
        }
    }

    @Test
    fun `createAgencySpreadsheet creates Orders and Order_Items tabs and writes headers`() = runBlocking {
        val transport = FakeGoogleSheetsTransport { call ->
            when {
                call.method == "POST" && call.url == "https://sheets.googleapis.com/v4/spreadsheets" -> {
                    SheetsHttpResponse(
                        200,
                        JSONObject().apply {
                            put("spreadsheetId", "sheet-vj-001")
                            put("spreadsheetUrl", "https://docs.google.com/spreadsheets/d/sheet-vj-001")
                            put("properties", JSONObject().put("title", GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE))
                        }.toString()
                    )
                }
                call.method == "POST" && call.url.endsWith("/values:batchUpdate") -> {
                    SheetsHttpResponse(200, "{}")
                }
                else -> SheetsHttpResponse(404, "{}")
            }
        }

        val apiClient = GoogleSheetsApiClient(transport)
        val result = apiClient.createAgencySpreadsheet(
            accessToken = "oauth-token-123",
            connectedEmail = "admin@vjagency.in"
        )

        assertTrue(result.isSuccess)
        val workbook = result.getOrThrow()
        assertEquals("sheet-vj-001", workbook.spreadsheetId)
        assertEquals(GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE, workbook.spreadsheetTitle)
        assertEquals("https://docs.google.com/spreadsheets/d/sheet-vj-001", workbook.spreadsheetUrl)

        assertEquals(2, transport.calls.size)
        val createBody = JSONObject(transport.calls[0].jsonBody!!)
        val sheets = createBody.getJSONArray("sheets")
        assertEquals(2, sheets.length())
        assertEquals("Orders", sheets.getJSONObject(0).getJSONObject("properties").getString("title"))
        assertEquals("Order_Items", sheets.getJSONObject(1).getJSONObject("properties").getString("title"))

        val headerBatchBody = JSONObject(transport.calls[1].jsonBody!!)
        val dataArr = headerBatchBody.getJSONArray("data")
        assertEquals("Orders!A1:N1", dataArr.getJSONObject(0).getString("range"))
        assertEquals("Order_Items!A1:G1", dataArr.getJSONObject(1).getString("range"))
    }

    @Test
    fun `appendOrUpsertOrderToSheet appends new order and itemized rows when not in sheet`() = runBlocking {
        val transport = FakeGoogleSheetsTransport { call ->
            when {
                call.method == "GET" && call.url.contains("Orders%21A2%3AA") -> {
                    SheetsHttpResponse(200, JSONObject().put("values", JSONArray()).toString())
                }
                call.method == "POST" && call.url.contains(":append") && call.url.contains("Orders") -> {
                    SheetsHttpResponse(
                        200,
                        JSONObject().put("updates", JSONObject().put("updatedRange", "Orders!A2:N2")).toString()
                    )
                }
                call.method == "POST" && call.url.contains(":append") && call.url.contains("Order_Items") -> {
                    SheetsHttpResponse(200, "{}")
                }
                else -> SheetsHttpResponse(400, "Unexpected call: ${call.method} ${call.url}")
            }
        }

        val order = OrderEntity(
            id = "VJ-ORD-20261116-1001",
            shopId = "SHP-001",
            shopName = "Shree Ganesh Kirana & Dairy",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 1100.0,
            totalRetailerMargin = 100.0,
            paymentMode = "CASH",
            cashReceived = 1100.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-1",
            createdAt = 1_760_000_000_000L
        )
        val items = listOf(
            OrderItemEntity(
                orderId = order.id,
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                sku = "ARO-SM-500",
                unit = "Tray",
                mrp = 600.0,
                sellingPrice = 550.0,
                quantity = 2,
                lineTotal = 1100.0,
                lineRetailerMargin = 100.0
            )
        )

        val apiClient = GoogleSheetsApiClient(transport)
        val rowNum = apiClient.appendOrUpsertOrderToSheet(
            accessToken = "oauth-token-123",
            spreadsheetId = "sheet-vj-001",
            order = order,
            items = items,
            route = "Line 1"
        ).getOrThrow()

        assertEquals(2, rowNum)
        assertEquals(3, transport.calls.size)
        val appendPayload = JSONObject(transport.calls[1].jsonBody!!)
        val rowArr = appendPayload.getJSONArray("values").getJSONArray(0)
        assertEquals("VJ-ORD-20261116-1001", rowArr.getString(0))
        assertEquals("Shree Ganesh Kirana & Dairy", rowArr.getString(3))
        assertEquals("1100.00", rowArr.getString(8))
        assertEquals("CONFIRMED", rowArr.getString(11))
    }

    @Test
    fun `updateOrderStatusInSheet locates order row and updates cash and status via batchUpdate`() = runBlocking {
        val transport = FakeGoogleSheetsTransport { call ->
            when {
                call.method == "GET" && call.url.contains("Orders%21A2%3AA") -> {
                    val values = JSONArray().apply {
                        put(JSONArray().put("VJ-ORD-OLD-01"))
                        put(JSONArray().put("VJ-ORD-20261116-1002"))
                    }
                    SheetsHttpResponse(200, JSONObject().put("values", values).toString())
                }
                call.method == "POST" && call.url.endsWith("/values:batchUpdate") -> {
                    SheetsHttpResponse(200, "{}")
                }
                else -> SheetsHttpResponse(404, "{}")
            }
        }

        val apiClient = GoogleSheetsApiClient(transport)
        val updatedRow = apiClient.updateOrderStatusInSheet(
            accessToken = "oauth-token-123",
            spreadsheetId = "sheet-vj-001",
            orderId = "VJ-ORD-20261116-1002",
            status = "DELIVERED_PAID",
            deliveryStatus = "DELIVERED",
            cashReceived = 1650.0
        ).getOrThrow()

        assertEquals(3, updatedRow)
        val batchJson = JSONObject(transport.calls[1].jsonBody!!)
        val data = batchJson.getJSONArray("data")
        assertEquals("Orders!J3", data.getJSONObject(0).getString("range"))
        assertEquals("1650.00", data.getJSONObject(0).getJSONArray("values").getJSONArray(0).getString(0))
        assertEquals("Orders!L3:N3", data.getJSONObject(1).getString("range"))
        assertEquals("DELIVERED_PAID", data.getJSONObject(1).getJSONArray("values").getJSONArray(0).getString(0))
        assertEquals("DELIVERED", data.getJSONObject(1).getJSONArray("values").getJSONArray(0).getString(1))
    }

    @Test
    fun `fetchOrdersFromSheet parses sheet rows accurately`() = runBlocking {
        val sheetJson = JSONObject().put(
            "values",
            JSONArray().apply {
                put(
                    JSONArray().apply {
                        put("VJ-ORD-20261116-1009")
                        put("2026-11-16 06:30:00")
                        put("SHP-002")
                        put("Balaji Super Daily Needs")
                        put("USR-STAFF-01")
                        put("Rajesh Kumar")
                        put("Line 1")
                        put("Arokya Toned Milk x3 Tray")
                        put("1485.00")
                        put("1485.00")
                        put("CASH")
                        put("DELIVERED_PAID")
                        put("DELIVERED")
                        put("2026-11-16 07:15:00")
                    }
                )
            }
        ).toString()

        val transport = FakeGoogleSheetsTransport {
            SheetsHttpResponse(200, sheetJson)
        }
        val apiClient = GoogleSheetsApiClient(transport)
        val rows = apiClient.fetchOrdersFromSheet("oauth-token-123", "sheet-vj-001").getOrThrow()

        assertEquals(1, rows.size)
        val row = rows[0]
        assertEquals(2, row.rowNumber)
        assertEquals("VJ-ORD-20261116-1009", row.orderId)
        assertEquals("Balaji Super Daily Needs", row.shopName)
        assertEquals(1485.0, row.totalAmount, 0.01)
        assertEquals(1485.0, row.cashCollected, 0.01)
        assertEquals("DELIVERED_PAID", row.orderStatus)
    }

    @Test
    fun `syncAllOrdersWithSheet auto-creates VJ Agency Live Orders and syncs new orders bidirectionally`() = runBlocking {
        val sheetRows = mutableListOf(
            JSONArray(
                listOf(
                    "VJ-ORD-FROM-SHEET-01",
                    "2026-11-17 06:00:00",
                    "SHP-003",
                    "Jai Maa Provision",
                    "USR-STAFF-02",
                    "Suresh Murugan",
                    "Line 2",
                    "Arokya Curd 400g x2 Tray",
                    "1488.00",
                    "1488.00",
                    "CASH",
                    "CONFIRMED",
                    "DELIVERED",
                    "2026-11-17 06:05:00"
                )
            )
        )

        val transport = FakeGoogleSheetsTransport { call ->
            when {
                call.method == "POST" && call.url == "https://sheets.googleapis.com/v4/spreadsheets" -> {
                    SheetsHttpResponse(
                        200,
                        JSONObject()
                            .put("spreadsheetId", "auto-vj-sheet-99")
                            .put("spreadsheetUrl", "https://docs.google.com/spreadsheets/d/auto-vj-sheet-99")
                            .put("properties", JSONObject().put("title", GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE))
                            .toString()
                    )
                }
                call.method == "POST" && call.url.endsWith("/values:batchUpdate") -> SheetsHttpResponse(200, "{}")
                call.method == "GET" && call.url.contains("Orders%21A2%3AN") -> {
                    val arr = JSONArray()
                    sheetRows.forEach { arr.put(it) }
                    SheetsHttpResponse(200, JSONObject().put("values", arr).toString())
                }
                call.method == "GET" && call.url.contains("Orders%21A2%3AA") -> {
                    val ids = JSONArray().apply {
                        sheetRows.forEach { put(JSONArray().put(it.getString(0))) }
                    }
                    SheetsHttpResponse(200, JSONObject().put("values", ids).toString())
                }
                call.method == "POST" && call.url.contains(":append") && call.url.contains("Orders") -> {
                    val payload = JSONObject(call.jsonBody!!)
                    val row = payload.getJSONArray("values").getJSONArray(0)
                    sheetRows.add(row)
                    SheetsHttpResponse(
                        200,
                        JSONObject().put("updates", JSONObject().put("updatedRange", "Orders!A3:N3")).toString()
                    )
                }
                call.method == "POST" && call.url.contains(":append") && call.url.contains("Order_Items") -> {
                    SheetsHttpResponse(200, "{}")
                }
                else -> SheetsHttpResponse(404, "{}")
            }
        }

        val syncRepo = GoogleSheetsSyncRepository(
            context = appContext,
            apiClient = GoogleSheetsApiClient(transport),
            preferences = GoogleSheetsPreferences(appContext)
        )

        val localOrder = OrderEntity(
            id = "VJ-ORD-APP-NEW-02",
            shopId = "SHP-001",
            shopName = "Shree Ganesh Kirana",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 550.0,
            totalRetailerMargin = 50.0,
            paymentMode = "CASH",
            cashReceived = 550.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-APP-02"
        )

        val summary = syncRepo.syncAllOrdersWithSheet(
            context = appContext,
            localOrders = listOf(localOrder),
            itemsProvider = { emptyList() },
            routeResolver = { "Line 1" },
            connectedEmail = "admin@vjagency.in",
            explicitAccessToken = "oauth-token-abc"
        ).getOrThrow()

        assertEquals("auto-vj-sheet-99", summary.workbook.spreadsheetId)
        assertEquals(GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE, summary.workbook.spreadsheetTitle)
        assertEquals(1, summary.pushedCount)
        assertEquals(2, summary.totalSheetOrders)
        assertTrue(summary.pulledRows.any { it.orderId == "VJ-ORD-FROM-SHEET-01" })
        assertTrue(summary.pulledRows.any { it.orderId == "VJ-ORD-APP-NEW-02" })
    }

    @Test
    fun `syncAllOrdersWithSheet auto-recreates spreadsheet when saved ID returns HTTP 404`() = runBlocking {
        val prefs = GoogleSheetsPreferences(appContext)
        prefs.saveWorkbookConfig(
            GoogleSheetsWorkbookConfig(
                spreadsheetId = "deleted-sheet-old",
                spreadsheetTitle = GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE
            )
        )

        val transport = FakeGoogleSheetsTransport { call ->
            when {
                call.method == "GET" && call.url.contains("deleted-sheet-old") -> {
                    SheetsHttpResponse(404, """{"error":{"message":"Requested entity was not found."}}""")
                }
                call.method == "POST" && call.url == "https://sheets.googleapis.com/v4/spreadsheets" -> {
                    SheetsHttpResponse(
                        200,
                        JSONObject()
                            .put("spreadsheetId", "recreated-sheet-100")
                            .put("spreadsheetUrl", "https://docs.google.com/spreadsheets/d/recreated-sheet-100")
                            .put("properties", JSONObject().put("title", GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE))
                            .toString()
                    )
                }
                call.method == "POST" && call.url.endsWith("/values:batchUpdate") -> SheetsHttpResponse(200, "{}")
                call.method == "GET" && call.url.contains("recreated-sheet-100") -> {
                    SheetsHttpResponse(200, JSONObject().put("values", JSONArray()).toString())
                }
                else -> SheetsHttpResponse(404, "{}")
            }
        }

        val syncRepo = GoogleSheetsSyncRepository(
            context = appContext,
            apiClient = GoogleSheetsApiClient(transport),
            preferences = prefs
        )

        val summary = syncRepo.syncAllOrdersWithSheet(
            context = appContext,
            localOrders = emptyList(),
            itemsProvider = { emptyList() },
            routeResolver = { "Line 1" },
            explicitAccessToken = "oauth-token-abc"
        ).getOrThrow()

        assertEquals("recreated-sheet-100", summary.workbook.spreadsheetId)
        assertEquals("recreated-sheet-100", prefs.getWorkbookConfig()?.spreadsheetId)
    }

    @Test
    fun `upsertStreamedOrder deduplicates line items and updateOrderStatusAndCash updates order`() = runBlocking {
        val order = OrderEntity(
            id = "VJ-ORD-DEDUP-1",
            shopId = "SHP-001",
            shopName = "Shree Ganesh Kirana",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 550.0,
            totalRetailerMargin = 50.0,
            paymentMode = "CASH",
            cashReceived = 0.0,
            deliveryStatus = "PENDING",
            isLocked = true,
            idempotencyKey = "IDEM-DEDUP-1"
        )
        val items = listOf(
            OrderItemEntity(
                orderId = order.id,
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                sku = "ARO-SM-500",
                unit = "Tray",
                mrp = 600.0,
                sellingPrice = 550.0,
                quantity = 1,
                lineTotal = 550.0,
                lineRetailerMargin = 50.0
            )
        )

        repository.upsertStreamedOrder(order, items)
        repository.upsertStreamedOrder(order.copy(status = "DISPATCHED"), items)

        val storedItems = repository.getOrderItems(order.id)
        assertEquals(1, storedItems.size)

        repository.updateOrderStatusAndCash(
            orderId = order.id,
            status = "DELIVERED_PAID",
            deliveryStatus = "DELIVERED",
            cashReceived = 550.0
        )
        val updated = repository.getOrderById(order.id)!!
        assertEquals("DELIVERED_PAID", updated.status)
        assertEquals("DELIVERED", updated.deliveryStatus)
        assertEquals(550.0, updated.cashReceived, 0.01)
    }

    @Test
    fun `HeaderRedundancyStatusStrip invokes click handler for Firestore and Google Sheets badges only`() {
        val clickedBadges = mutableListOf<String>()
        composeRule.setContent {
            MyApplicationTheme {
                HeaderRedundancyStatusStrip(
                    statuses = HeaderRedundancyStatuses(
                        firestore = HeaderNodeStatus.ONLINE,
                        googleSheets = HeaderNodeStatus.SYNCING
                    ),
                    onBadgeClick = { clickedBadges.add(it) }
                )
            }
        }

        composeRule.onNodeWithTag("header_badge_firestore").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("header_badge_google_sheets").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Firestore").assertIsDisplayed()
        composeRule.onNodeWithText("Google Sheets").assertIsDisplayed()
        composeRule.onNodeWithTag("header_badge_supabase").assertDoesNotExist()
        composeRule.onNodeWithTag("header_badge_neon").assertDoesNotExist()
        composeRule.onNodeWithTag("header_badge_cloudflare").assertDoesNotExist()
        assertEquals(listOf("firestore", "google_sheets"), clickedBadges)
    }
}
