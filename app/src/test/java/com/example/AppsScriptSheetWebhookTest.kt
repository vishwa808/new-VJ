package com.example

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CashCollectionEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.sheets.AppsScriptWebhookClient
import com.example.data.sheets.AppsScriptWebhookPayload
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.data.sheets.GoogleSheetsPreferences
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.example.data.sheets.SheetsAuthResult
import com.example.data.sheets.WebhookPostResult
import com.example.data.sheets.WebhookTransport
import com.example.util.GoogleSignInHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppsScriptSheetWebhookTest {

    private lateinit var appContext: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    private data class PostedCall(val url: String, val jsonBody: String)

    private class FakeWebhookTransport(
        private val statusCode: Int = 200,
        private val responseBody: String = """{"ok":true}"""
    ) : WebhookTransport {
        val calls = mutableListOf<PostedCall>()

        override suspend fun postJson(url: String, jsonBody: String): WebhookPostResult {
            calls.add(PostedCall(url, jsonBody))
            return WebhookPostResult(
                skipped = false,
                statusCode = statusCode,
                responseBody = responseBody,
                latencyMs = 18L
            )
        }
    }

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
        GoogleSheetsPreferences(appContext).clear()
        GoogleSheetsOAuthHelper.clearCachedToken()
    }

    @After
    fun teardown() {
        GoogleSheetsPreferences(appContext).clear()
        GoogleSheetsOAuthHelper.clearCachedToken()
        database.close()
    }

    @Test
    fun `blank sheetWebhookUrl skips silently without network calls or errors`() = runBlocking {
        val transport = FakeWebhookTransport()
        val client = AppsScriptWebhookClient(transport)
        val payload = AppsScriptWebhookPayload(
            action = "ORDER_CONFIRMED",
            branchId = "Line 1 - City Center",
            timestamp = System.currentTimeMillis(),
            items = JSONArray(),
            totalAmount = 1032.0,
            staffName = "Raju"
        )

        val res = client.postPayload("", payload)
        assertTrue(res.isSuccess)
        assertTrue(res.getOrThrow().skipped)
        assertEquals(0, transport.calls.size)
    }

    @Test
    fun `Apps Script webhook accepts 302 redirect and includes required JSON fields`() = runBlocking {
        val transport = FakeWebhookTransport(statusCode = 302)
        val client = AppsScriptWebhookClient(transport)
        val sheetsRepo = GoogleSheetsSyncRepository(
            context = appContext,
            webhookClient = client
        )

        val url = "https://script.google.com/macros/s/AKfycbxTestWebhook/exec"
        sheetsRepo.saveSheetWebhookUrl(url)

        val shop = ShopEntity(
            id = "SHP-TEST-1",
            name = "Sri Balaji Dairy",
            ownerName = "Kumar",
            phone = "9876543210",
            address = "Main Road",
            route = "Line 1 - City Center",
            registeredByStaffId = "USR-STAFF-1",
            registeredByStaffName = "Arun Kumar"
        )
        database.shopDao().insertShop(shop)

        val order = OrderEntity(
            id = "ORD-WH-101",
            shopId = shop.id,
            shopName = shop.name,
            staffId = "USR-STAFF-1",
            staffName = "Arun Kumar",
            status = "CONFIRMED",
            totalAmount = 1450.0,
            totalRetailerMargin = 95.0,
            paymentMode = "CASH",
            cashReceived = 1450.0,
            deliveryStatus = "DELIVERED",
            idempotencyKey = "ORD-WH-101"
        )
        val items = listOf(
            OrderItemEntity(
                id = 0L,
                orderId = order.id,
                productId = "PROD-FCM-500",
                productName = "Full Cream Milk 500ml",
                sku = "FCM-500",
                unit = "Crate",
                quantity = 2,
                mrp = 760.0,
                sellingPrice = 725.0,
                lineTotal = 1450.0,
                lineRetailerMargin = 70.0
            )
        )
        database.orderDao().insertOrder(order)
        database.orderDao().insertOrderItems(items)

        val outboxOrderEvent = SyncOutboxEntity(
            id = "OUT-ORD-1",
            eventType = "ORDER_CONFIRMED",
            entityId = order.id,
            payloadJson = """{"action":"ORDER_CONFIRMED","orderId":"${order.id}","branchId":"${shop.route}"}""",
            idempotencyKey = "OUT-ORD-1"
        )
        val orderPostRes = sheetsRepo.postOutboxEventToWebhook(outboxOrderEvent, repository)
        assertTrue(orderPostRes.isSuccess)
        assertFalse(orderPostRes.getOrThrow().skipped)
        assertEquals(1, transport.calls.size)
        assertEquals(url, transport.calls[0].url)

        val sentOrderJson = JSONObject(transport.calls[0].jsonBody)
        assertEquals("ORDER_CONFIRMED", sentOrderJson.getString("action"))
        assertEquals("Line 1 - City Center", sentOrderJson.getString("branchId"))
        assertTrue(sentOrderJson.getString("timestamp").isNotBlank())
        assertEquals(1, sentOrderJson.getJSONArray("items").length())
        assertEquals(1450.0, sentOrderJson.getDouble("totalAmount"), 0.01)
        assertEquals("Arun Kumar", sentOrderJson.getString("staffName"))

        // Cash collection outbox webhook check
        val cash = CashCollectionEntity(
            id = "CASH-WH-1",
            receiptNumber = "RCP-001",
            shopId = shop.id,
            shopName = shop.name,
            route = "Line 2 - East",
            staffId = "USR-STAFF-1",
            staffName = "Arun Kumar",
            amountCollected = 900.0,
            paymentMode = "CASH",
            collectedFromPerson = "Kumar",
            notes = "",
            count500 = 1,
            count200 = 2,
            count100 = 0,
            count50 = 0,
            count20 = 0,
            count10 = 0,
            countCoins = 0,
            collectionDate = "2026-12-09"
        )
        database.cashCollectionDao().insertCollection(cash)
        val cashOutbox = SyncOutboxEntity(
            id = "OUT-CASH-1",
            eventType = "CASH_COLLECTION",
            entityId = cash.id,
            payloadJson = """{"collectionId":"${cash.id}","receiptNumber":"RCP-001","amount":900.0}""",
            idempotencyKey = "OUT-CASH-1"
        )
        val cashRes = sheetsRepo.postOutboxEventToWebhook(cashOutbox, repository)
        assertTrue(cashRes.isSuccess)
        val sentCashJson = JSONObject(transport.calls[1].jsonBody)
        assertEquals("CASH_COLLECTION", sentCashJson.getString("action"))
        assertEquals("Line 2 - East", sentCashJson.getString("branchId"))
        assertEquals(900.0, sentCashJson.getDouble("totalAmount"), 0.01)
        assertEquals("Arun Kumar", sentCashJson.getString("staffName"))

        // Stock update outbox webhook check
        val prod = ProductEntity(
            id = "PROD-CURD-1",
            name = "Arokya Curd 500ml",
            sku = "CRD-500",
            category = "Curd",
            unit = "Tray",
            mrp = 450.0,
            sellingPrice = 420.0,
            purchaseCost = 390.0,
            stockQty = 35
        )
        database.productDao().upsertProduct(prod)
        val stockOutbox = SyncOutboxEntity(
            id = "OUT-STK-1",
            eventType = "RESTOCK_INVENTORY",
            entityId = prod.id,
            payloadJson = """{"action":"RESTOCK_INVENTORY","productId":"${prod.id}","branchId":"VJ-HQ","staffName":"VJ Admin","deltaQty":10,"totalAmount":4200.0}""",
            idempotencyKey = "OUT-STK-1"
        )
        val stockRes = sheetsRepo.postOutboxEventToWebhook(stockOutbox, repository)
        assertTrue(stockRes.isSuccess)
        val sentStockJson = JSONObject(transport.calls[2].jsonBody)
        assertEquals("RESTOCK_INVENTORY", sentStockJson.getString("action"))
        assertEquals("VJ-HQ", sentStockJson.getString("branchId"))
        assertEquals(1, sentStockJson.getJSONArray("items").length())
        assertEquals("VJ Admin", sentStockJson.getString("staffName"))
    }

    @Test
    fun `GoogleSheetsPreferences persists sheetWebhookUrl and builds virtual workbook`() {
        val prefs = GoogleSheetsPreferences(appContext)
        val repo = GoogleSheetsSyncRepository(appContext, preferences = prefs)
        assertEquals(GoogleSheetsConfig.DEFAULT_SHEET_WEBHOOK_URL, repo.getSheetWebhookUrl())
        assertEquals(GoogleSheetsConfig.DEFAULT_SHEET_WEBHOOK_URL, BuildConfig.SHEET_WEBHOOK_URL)

        val url = "https://script.google.com/macros/s/AKfycbyCustomSheetUrl/exec"

        val saved = repo.saveSheetWebhookUrl(url)
        assertNotNull(saved)
        assertEquals(url, repo.getSheetWebhookUrl())
        assertEquals(url, saved?.sheetWebhookUrl)
        assertEquals(GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID, saved?.spreadsheetId)

        repo.saveSheetWebhookUrl("UNSET")
        assertEquals("", repo.getSheetWebhookUrl())

        repo.saveSheetWebhookUrl("")
        assertEquals("", repo.getSheetWebhookUrl())
    }

    @Test
    fun `Apps Script webhook accepts both ok true and status success JSON responses`() = runBlocking {
        val okClient = AppsScriptWebhookClient(FakeWebhookTransport(statusCode = 200, responseBody = """{"ok":true}"""))
        val statusSuccessClient = AppsScriptWebhookClient(FakeWebhookTransport(statusCode = 200, responseBody = """{"status":"success","row":12}"""))
        val errorStatusClient = AppsScriptWebhookClient(FakeWebhookTransport(statusCode = 200, responseBody = """{"status":"error","message":"Denied"}"""))
        val payload = AppsScriptWebhookPayload(action = "ORDER_CONFIRMED", branchId = "VJ-HQ")

        assertTrue(okClient.postPayload(GoogleSheetsConfig.DEFAULT_SHEET_WEBHOOK_URL, payload).isSuccess)
        assertTrue(statusSuccessClient.postPayload(GoogleSheetsConfig.DEFAULT_SHEET_WEBHOOK_URL, payload).isSuccess)
        assertTrue(errorStatusClient.postPayload(GoogleSheetsConfig.DEFAULT_SHEET_WEBHOOK_URL, payload).isFailure)
    }

    @Test
    fun `OAuth helpers fail gracefully without crashing when Firebase is uninitialized`() = runBlocking {
        var unauthCalled = false
        GoogleSignInHelper.attemptAutoSignIn(
            context = appContext,
            credentialManager = CredentialManager.create(appContext),
            onAuthSuccess = {},
            onUnauthenticated = { unauthCalled = true },
            scope = CoroutineScope(Dispatchers.Unconfined)
        )
        assertTrue(unauthCalled)

        var signInError = ""
        GoogleSignInHelper.onGoogleSignInClicked(
            context = appContext,
            credentialManager = CredentialManager.create(appContext),
            onAuthSuccess = {},
            onAuthError = { signInError = it },
            scope = CoroutineScope(Dispatchers.Unconfined)
        )
        assertTrue(signInError.isNotBlank())
    }

    @Test
    fun `local PIN login works without any Google account on device`() = runBlocking {
        database.userDao().insertUsers(
            listOf(
                UserEntity(
                    id = "ADMIN",
                    name = "VJ Admin",
                    phone = "9876500001",
                    pin = "1234",
                    role = UserRole.ADMIN,
                    route = "HQ",
                    isActive = true,
                    email = ""
                ),
                UserEntity(
                    id = "USR-STAFF-1",
                    name = "Arun Kumar",
                    phone = "9876500011",
                    pin = "1111",
                    role = UserRole.STAFF,
                    route = "Line 1 - City Center",
                    isActive = true,
                    email = ""
                )
            )
        )
        val adminRes = repository.authenticateAdmin("ADMIN", "1234")
        val staffRes = repository.authenticateStaff("USR-STAFF-1", "1111")
        assertTrue(adminRes.isSuccess)
        assertTrue(staffRes.isSuccess)
    }
}
