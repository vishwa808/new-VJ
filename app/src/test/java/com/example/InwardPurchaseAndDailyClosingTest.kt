package com.example

import android.content.Context
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.repository.PurchaseCartItem
import com.example.data.sheets.GoogleSheetsApiClient
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsPreferences
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.example.data.sheets.GoogleSheetsTransport
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.data.sheets.SheetsHttpResponse
import com.example.ui.components.SupplierInwardPurchaseFormCard
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InwardPurchaseAndDailyClosingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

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

    @Test
    fun inwardPurchaseForm_supportsBatchNumber_cratesOrUnits_andPurchaseDate_directSave() {
        val supplier = ArokyaSupplierEntity(
            id = "SUP-ARO-01",
            name = "Hatsun Agro Salem Dairy Plant",
            supplierCode = "HAPL-SLM-01",
            contactPerson = "M. Karthikeyan",
            phone = "9840112233",
            email = "dispatch@hatsun.com",
            plantLocation = "Salem Plant",
            gstin = "33AAACH1234A1Z5",
            paymentTerms = "15 Days Credit",
            outstandingCreditBalance = 12000.0
        )
        val product = ProductEntity(
            id = "PRD-FCM-500",
            name = "Arokya Full Cream Milk 500ml",
            sku = "ARO-FCM-500",
            category = "Milk",
            unit = "12L Crate (24x500ml)",
            mrp = 620.0,
            sellingPrice = 580.0,
            purchaseCost = 520.0,
            stockQty = 10
        )

        var submittedDate: String? = null
        var submittedItems: List<PurchaseCartItem> = emptyList()
        var submittedNotes: String? = null

        composeRule.setContent {
            MyApplicationTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.verticalScroll(
                        androidx.compose.foundation.rememberScrollState()
                    )
                ) {
                    SupplierInwardPurchaseFormCard(
                        currentSupplier = supplier,
                        products = listOf(product),
                        receivedByName = "Admin Vijay",
                        isSubmitting = false,
                        onSubmitPurchase = { _, _, invDate, items, notes ->
                            submittedDate = invDate
                            submittedItems = items
                            submittedNotes = notes
                        }
                    )
                }
            }
        }

        // Verify Purchase Date picker button, Batch Number field, and Crates/Units chips are visible
        composeRule.onNodeWithTag("inward_purchase_date_picker_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("inward_unit_crates_chip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("inward_unit_units_chip").performScrollTo().assertIsDisplayed()

        // Enter custom Purchase Date, Batch Number, select Units, and enter quantity
        composeRule.onNodeWithTag("inward_date_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_date_input").performScrollTo().performTextInput("2026-11-18")

        composeRule.onNodeWithTag("inward_batch_number_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_batch_number_input").performScrollTo().performTextInput("ARO-20261118-LOT9")

        composeRule.onNodeWithTag("inward_unit_units_chip").performScrollTo().performClick()

        composeRule.onNodeWithTag("inward_crate_count_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_crate_count_input").performScrollTo().performTextInput("48")

        // 1-tap Save directly to Firestore callback without extra manifest step
        composeRule.onNodeWithTag("confirm_inward_btn").performScrollTo().performClick()

        assertEquals("2026-11-18", submittedDate)
        assertEquals(1, submittedItems.size)
        assertEquals("ARO-20261118-LOT9", submittedItems[0].batchNumber)
        assertEquals(48, submittedItems[0].quantityCrates)
        assertEquals("Units", submittedItems[0].unitType)
        assertTrue(submittedNotes.orEmpty().contains("Unit: Units"))
    }

    @Test
    fun inwardPurchaseRepository_persistsBatchPurchaseDateAndIncrementsStock() = runBlocking {
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Admin Vijay",
            phone = "9876543210",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ",
            deviceId = "DEV-ADMIN"
        )
        val supplier = ArokyaSupplierEntity(
            id = "SUP-ARO-01",
            name = "Hatsun Agro Chilling Center",
            supplierCode = "HAPL-01",
            contactPerson = "Senthil",
            phone = "9876500000",
            email = "chilling@hatsun.com",
            plantLocation = "Erode",
            gstin = "33AAACH1234A1Z5",
            paymentTerms = "15 Days",
            outstandingCreditBalance = 5000.0
        )
        val product = ProductEntity(
            id = "PRD-CURD-500",
            name = "Arokya Fresh Curd 500g",
            sku = "ARO-CRD-500",
            category = "Curd",
            unit = "10kg Crate",
            mrp = 440.0,
            sellingPrice = 400.0,
            purchaseCost = 360.0,
            stockQty = 15
        )
        database.userDao().insertUsers(listOf(admin))
        database.supplierDao().insertSupplier(supplier)
        database.productDao().insertProducts(listOf(product))

        val res = repository.recordArokyaPurchaseInvoice(
            supplier = supplier,
            invoiceNumber = "HAPL/2026/089",
            items = listOf(
                PurchaseCartItem(
                    product = product,
                    quantityCrates = 25,
                    unitPurchaseCost = 360.0,
                    batchNumber = "ARO-CURD-B22",
                    unitType = "Crates"
                )
            ),
            notes = "Cold chain 3.9C | Unit: Crates",
            admin = admin,
            invoiceDateOverride = "2026-11-19"
        )

        assertTrue(res.isSuccess)
        val savedInvoice = res.getOrThrow()
        assertEquals("2026-11-19", savedInvoice.invoiceDate)
        assertEquals("ARO-CURD-B22", savedInvoice.batchSummary)
        assertEquals(25, savedInvoice.totalCratesOrUnits)

        val updatedProduct = database.productDao().getProductById(product.id)
        assertNotNull(updatedProduct)
        assertEquals(40, updatedProduct!!.stockQty)
    }

    @Test
    fun dailyCashClosing_savesToRoom_andSyncsSummaryReportToGoogleSheets() = runBlocking {
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Admin Vijay",
            phone = "9876543210",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "All Routes",
            deviceId = "DEV-ADMIN"
        )
        database.userDao().insertUsers(listOf(admin))

        val expectedCash = 8450.0
        val actualCash = 8300.0
        val variance = actualCash - expectedCash // -150.0 shortage

        val closing = DailyClosingEntity(
            id = "VJ-CLS-2026-11-20-0001",
            dateStr = "2026-11-20",
            staffId = admin.id,
            staffName = admin.name,
            totalOrders = 14,
            totalExpectedCash = expectedCash,
            actualCountedCash = actualCash,
            variance = variance,
            notes = "Paid ₹150 diesel voucher with receipt",
            count500 = 16,
            count200 = 1,
            count100 = 1,
            count50 = 0,
            count20 = 0,
            count10 = 0,
            countCoins = 0,
            isLocked = true,
            closedAt = 1795140000000L
        )

        // 1. Save daily cash closing summary report to local Room DB
        val roomRes = repository.recordDailyClosing(closing, admin)
        assertTrue(roomRes.isSuccess)
        val storedClosings = database.dailyClosingDao().getAllClosingsList()
        assertEquals(1, storedClosings.size)
        assertEquals(-150.0, storedClosings[0].variance, 0.001)
        assertEquals("VERIFIED_LOCKED", storedClosings[0].handoverStatus)

        // 2. Sync saved Room report to Google Sheets Cash_Closing tab
        val fakeTransport = FakeGoogleSheetsTransport { call ->
            when {
                call.method == "GET" && call.url.contains("fields=sheets.properties.title") -> {
                    val meta = JSONObject().put(
                        "sheets",
                        JSONArray()
                            .put(JSONObject().put("properties", JSONObject().put("title", GoogleSheetsConfig.ORDERS_TAB)))
                            .put(JSONObject().put("properties", JSONObject().put("title", GoogleSheetsConfig.STOCK_SUMMARY_TAB)))
                            .put(JSONObject().put("properties", JSONObject().put("title", GoogleSheetsConfig.CASH_CLOSING_TAB)))
                    )
                    SheetsHttpResponse(200, meta.toString())
                }
                call.method == "POST" && call.url.contains("/values:batchUpdate") -> {
                    SheetsHttpResponse(200, """{"totalUpdatedRows":2}""")
                }
                else -> SheetsHttpResponse(200, "{}")
            }
        }

        val prefs = GoogleSheetsPreferences(appContext)
        prefs.saveWorkbookConfig(
            GoogleSheetsWorkbookConfig(
                spreadsheetId = "sheet_vj_closing_001",
                spreadsheetTitle = "VJ Agency Daily Ledger",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet_vj_closing_001/edit",
                connectedEmail = "admin@vjagency.com"
            )
        )
        val sheetsRepo = GoogleSheetsSyncRepository(
            context = appContext,
            apiClient = GoogleSheetsApiClient(fakeTransport),
            preferences = prefs
        )

        val sheetsRes = sheetsRepo.syncDailyClosingsToSheet(
            context = appContext,
            closings = storedClosings,
            connectedEmail = "admin@vjagency.com",
            explicitAccessToken = "test_oauth_token_123"
        )

        assertTrue("Expected Google Sheets sync to succeed: ${sheetsRes.exceptionOrNull()}", sheetsRes.isSuccess)
        val syncSummary = sheetsRes.getOrThrow()
        assertEquals(1, syncSummary.syncedClosingCount)
        assertEquals("sheet_vj_closing_001", syncSummary.spreadsheetId)

        // Inspect exact Google Sheets batchUpdate payload targeting Cash_Closing tab
        val batchCall = fakeTransport.calls.firstOrNull { it.url.contains("/values:batchUpdate") }
        assertNotNull(batchCall)
        val payload = JSONObject(batchCall!!.jsonBody!!)
        val data = payload.getJSONArray("data")
        assertEquals(1, data.length())
        val rangeObj = data.getJSONObject(0)
        assertEquals("${GoogleSheetsConfig.CASH_CLOSING_TAB}!A1:I2", rangeObj.getString("range"))

        val values = rangeObj.getJSONArray("values")
        assertEquals(2, values.length()) // Header row + 1 closing report row
        val dataRow = values.getJSONArray(1)
        assertEquals("VJ-CLS-2026-11-20-0001", dataRow.getString(0))
        assertEquals("2026-11-20", dataRow.getString(1))
        assertEquals("8450.00", dataRow.getString(5))
        assertEquals("8300.00", dataRow.getString(6))
        assertEquals("-150.00", dataRow.getString(7))
        assertEquals("LOCKED", dataRow.getString(8))
    }
}
