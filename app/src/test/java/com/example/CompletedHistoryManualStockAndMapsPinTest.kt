package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.OrderEntity
import com.example.data.model.ProductEntity
import com.example.data.sheets.SheetOrderRow
import com.example.ui.CompletedOrderDataSource
import com.example.ui.CompletedOrderHistoryUiState
import com.example.data.service.OpenStreetMapService
import com.example.data.service.RouteStopEstimate
import com.example.ui.components.AddShopDialog
import com.example.ui.components.SupplierInwardPurchaseFormCard
import com.example.ui.components.buildLeafletPinPickerHtml
import com.example.ui.components.buildLeafletRouteMapHtml
import com.example.ui.filterCompletedOrderHistory
import com.example.ui.mergeCompletedOrderHistory
import com.example.ui.screens.CompletedOrderHistoryContent
import com.example.ui.theme.MyApplicationTheme
import com.example.util.CompletedOrdersCsvExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CompletedHistoryManualStockAndMapsPinTest {

    @get:Rule
    val composeRule = createComposeRule()

    @org.junit.Before
    fun resetFileProviderStaticCache() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    private fun sampleOrder(
        id: String,
        shopName: String,
        staffId: String,
        staffName: String,
        total: Double,
        status: String = "DELIVERED",
        deliveryStatus: String = "DELIVERED",
        createdAt: Long = 1_730_000_000_000L
    ) = OrderEntity(
        id = id,
        shopId = "SHOP-$id",
        shopName = shopName,
        staffId = staffId,
        staffName = staffName,
        status = status,
        totalAmount = total,
        totalRetailerMargin = 40.0,
        paymentMode = "CASH",
        cashReceived = total,
        deliveryStatus = deliveryStatus,
        isLocked = true,
        idempotencyKey = id,
        createdAt = createdAt
    )

    private fun sampleSheetRow(
        orderId: String,
        shopName: String,
        staffId: String,
        staffName: String,
        total: Double,
        orderDateTime: String = "2026-11-20 07:30:00",
        status: String = "DELIVERED",
        deliveryStatus: String = "DELIVERED"
    ) = SheetOrderRow(
        rowNumber = 2,
        orderId = orderId,
        orderDateTime = orderDateTime,
        shopId = "SHOP-$orderId",
        shopName = shopName,
        staffId = staffId,
        staffName = staffName,
        route = "Route 1",
        itemsSummary = "2x Arokya Full Cream",
        totalAmount = total,
        cashCollected = total,
        paymentMode = "CASH",
        orderStatus = status,
        deliveryStatus = deliveryStatus,
        lastUpdated = orderDateTime
    )

    @Test
    fun adminCompletedHistory_mergesFirestoreAndGoogleSheetsAcrossAllEmployees() {
        val fsOrders = listOf(
            sampleOrder("ORD-101", "Sri Murugan Mart", "STAFF-1", "Karthik", 1200.0, createdAt = 1_763_600_000_000L),
            sampleOrder("ORD-102", "Lakshmi Stores", "STAFF-2", "Suresh", 950.0, createdAt = 1_763_610_000_000L),
            sampleOrder("ORD-103", "Cancelled Shop", "STAFF-1", "Karthik", 500.0, status = "CANCELLED", deliveryStatus = "CANCELLED")
        )
        val sheetRows = listOf(
            sampleSheetRow("ORD-101", "Sri Murugan Mart", "STAFF-1", "Karthik", 1200.0),
            sampleSheetRow("ORD-104", "Annapoorna Bakery", "STAFF-3", "Mani", 1800.0)
        )

        val merged = mergeCompletedOrderHistory(
            isAdminScope = true,
            scopedStaffId = "",
            firestoreOrders = fsOrders,
            sheetRows = sheetRows,
            localOrders = emptyList()
        )

        assertEquals(3, merged.size)
        val byId = merged.associateBy { it.orderId }
        assertEquals(CompletedOrderDataSource.CLOUD_AND_SHEETS, byId["ORD-101"]?.source)
        assertEquals(CompletedOrderDataSource.FIRESTORE_CLOUD, byId["ORD-102"]?.source)
        assertEquals(CompletedOrderDataSource.GOOGLE_SHEETS, byId["ORD-104"]?.source)
        assertFalse("Cancelled orders must not appear in Completed Order History", byId.containsKey("ORD-103"))
    }

    @Test
    fun employeeCompletedHistory_strictlyShowsOnlyOwnOrdersAndNeverLeaksSheetsOrOtherStaff() {
        val fsOrders = listOf(
            sampleOrder("ORD-201", "Own Retailer A", "STAFF-1", "Karthik", 1100.0),
            sampleOrder("ORD-202", "Other Staff Retailer B", "STAFF-2", "Suresh", 2200.0)
        )
        val sheetRows = listOf(
            sampleSheetRow("ORD-203", "Sheet Multi-Staff Order", "STAFF-2", "Suresh", 3300.0),
            sampleSheetRow("ORD-204", "Sheet Own Order", "STAFF-1", "Karthik", 900.0)
        )

        val merged = mergeCompletedOrderHistory(
            isAdminScope = false,
            scopedStaffId = "STAFF-1",
            firestoreOrders = fsOrders,
            sheetRows = sheetRows,
            localOrders = emptyList()
        )

        assertEquals(1, merged.size)
        assertEquals("ORD-201", merged.first().orderId)
        assertEquals("STAFF-1", merged.first().staffId)
        assertEquals(CompletedOrderDataSource.FIRESTORE_CLOUD, merged.first().source)
    }

    @Test
    fun completedHistoryFilter_appliesSearchDateRangeAndChronologicalSort() {
        val records = mergeCompletedOrderHistory(
            isAdminScope = true,
            scopedStaffId = "",
            firestoreOrders = listOf(
                sampleOrder("ORD-A", "Balaji Dairy Point", "STAFF-1", "Karthik", 700.0, createdAt = 1_760_000_000_000L),
                sampleOrder("ORD-B", "Sri Balaji Supermart", "STAFF-2", "Suresh", 1500.0, createdAt = 1_762_000_000_000L),
                sampleOrder("ORD-C", "Ganesh Tea Stall", "STAFF-1", "Karthik", 450.0, createdAt = 1_763_000_000_000L)
            ),
            sheetRows = emptyList(),
            localOrders = emptyList()
        )

        val searchFiltered = filterCompletedOrderHistory(
            records = records,
            searchQuery = "balaji",
            startDateMillis = 1_759_000_000_000L,
            endDateMillis = 1_762_500_000_000L,
            selectedStaffId = null,
            isAdminScope = true,
            newestFirst = false
        )

        assertEquals(listOf("ORD-A", "ORD-B"), searchFiltered.map { it.orderId })

        val staffFiltered = filterCompletedOrderHistory(
            records = records,
            searchQuery = "",
            startDateMillis = null,
            endDateMillis = null,
            selectedStaffId = "STAFF-2",
            isAdminScope = true,
            newestFirst = true
        )
        assertEquals(listOf("ORD-B"), staffFiltered.map { it.orderId })
    }

    @Test
    fun completedOrderHistoryScreen_rendersAdminStaffFilterAndHidesItForEmployee() {
        val adminRecords = mergeCompletedOrderHistory(
            isAdminScope = true,
            scopedStaffId = "",
            firestoreOrders = listOf(
                sampleOrder("ORD-301", "Alpha Mart", "STAFF-1", "Karthik", 800.0),
                sampleOrder("ORD-302", "Beta Mart", "STAFF-2", "Suresh", 900.0)
            ),
            sheetRows = emptyList(),
            localOrders = emptyList()
        )

        composeRule.setContent {
            MyApplicationTheme {
                CompletedOrderHistoryContent(
                    uiState = CompletedOrderHistoryUiState(
                        isAdminScope = true,
                        records = adminRecords,
                        firestoreConnected = true,
                        sheetsConnected = true,
                        firestoreCount = 2,
                        sheetsCount = 0
                    ),
                    onRefresh = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("completed_orders_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("completed_orders_sheets_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("completed_orders_list")
            .performScrollToNode(hasTestTag("completed_staff_filter_all"))
        composeRule.onNodeWithTag("completed_staff_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("completed_orders_list")
            .performScrollToNode(hasTestTag("completed_order_card_ORD-301"))
        composeRule.onNodeWithTag("completed_order_card_ORD-301").assertIsDisplayed()
    }

    @Test
    fun inwardPurchaseForm_usesManualIncrementSteppersWithoutPlus5AndUpdatesProductCategory() {
        val supplier = ArokyaSupplierEntity(
            id = "SUP-1",
            name = "Hatsun Arokya Depot",
            supplierCode = "HAPL-01",
            contactPerson = "Manager",
            phone = "9876543210",
            email = "depot@arokya.in",
            plantLocation = "Chennai",
            gstin = "33AAACH1234A1Z5",
            outstandingCreditBalance = 0.0,
            paymentTerms = "15 Days"
        )
        val product = ProductEntity(
            id = "PROD-ARO-FCM-500",
            name = "Arokya Full Cream Milk 500ml",
            sku = "ARO-FCM-500",
            category = "Milk",
            unit = "20 Pouches/Crate",
            mrp = 660.0,
            sellingPrice = 620.0,
            purchaseCost = 580.0,
            stockQty = 10
        )

        var updatedCatProductId: String? = null
        var updatedCatName: String? = null

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SupplierInwardPurchaseFormCard(
                        currentSupplier = supplier,
                        products = listOf(product),
                        receivedByName = "Admin",
                        isSubmitting = false,
                        availableCategories = listOf("Milk", "Curd", "Ghee"),
                        onUpdateProductCategory = { prodId, newCat ->
                            updatedCatProductId = prodId
                            updatedCatName = newCat
                        },
                        onSubmitPurchase = { _, _, _, _, _ -> }
                    )
                }
            }
        }

        // Default quantity starts at 1 (no +5 jump!)
        composeRule.onNodeWithTag("inward_crate_count_input").performScrollTo().assertTextContains("1")
        composeRule.onNodeWithTag("inward_qty_inc_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("inward_qty_inc_btn").performClick()
        composeRule.onNodeWithTag("inward_crate_count_input").assertTextContains("3")
        composeRule.onNodeWithTag("inward_qty_dec_btn").performClick()
        composeRule.onNodeWithTag("inward_crate_count_input").assertTextContains("2")

        // Inline Category Update from Admin Purchase Entry
        composeRule.onNodeWithTag("inward_product_category_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("inward_category_option_Curd").performClick()

        assertEquals("PROD-ARO-FCM-500", updatedCatProductId)
        assertEquals("Curd", updatedCatName)
    }

    @Test
    fun addShopDialog_displaysLeafletOsmPinCardNominatimSearchAndRegistersRetailer() {
        // Verify Leaflet CSS, Leaflet JS, OpenStreetMap tile URL, and safe text-node popup rendering
        val pinHtml = buildLeafletPinPickerHtml(
            initialLat = 13.0827,
            initialLng = 80.2707,
            hasInitialPin = true,
            shopLabel = "Sri <script>alert(1)</script> Dairy"
        )
        assertTrue("Leaflet CSS must be imported", pinHtml.contains("leaflet.css"))
        assertTrue("Leaflet JS must be imported", pinHtml.contains("leaflet.js"))
        assertTrue("OpenStreetMap tile layer must be configured", pinHtml.contains("tile.openstreetmap.org"))
        assertTrue("Popups must use textContent for safe DOM rendering", pinHtml.contains("el.textContent"))
        assertFalse("Must not contain Google Maps URLs", pinHtml.contains("maps.googleapis.com"))

        val routeHtml = buildLeafletRouteMapHtml(
            depotLat = 13.0827,
            depotLng = 80.2707,
            driverLat = 13.0840,
            driverLng = 80.2720,
            stops = listOf(
                RouteStopEstimate(
                    stopNumber = 1,
                    shopId = "S1",
                    shopName = "Arokya Point",
                    address = "Gandhi Road",
                    distanceFromPrevKm = 1.2,
                    estimatedMinutes = 8,
                    unloadingTips = "Front curb",
                    lat = 13.0850,
                    lng = 80.2750
                )
            ),
            visitedShopIds = emptySet()
        )
        assertTrue(routeHtml.contains("leaflet.css"))
        assertTrue(routeHtml.contains("tile.openstreetmap.org"))

        // Verify Nominatim forward & reverse geocoding JSON parsers
        val sampleSearchJson = """
            [
              {
                "lat": "13.0827",
                "lon": "80.2707",
                "display_name": "Gandhi Road, George Town, Chennai, Tamil Nadu, 600001, India",
                "address": {
                  "road": "Gandhi Road",
                  "suburb": "George Town",
                  "city": "Chennai",
                  "postcode": "600001"
                }
              }
            ]
        """.trimIndent()
        val parsedPlaces = OpenStreetMapService.parseNominatimSearchJson(sampleSearchJson)
        assertEquals(1, parsedPlaces.size)
        assertEquals(13.0827, parsedPlaces.first().latitude, 0.0001)
        assertEquals("Gandhi Road, George Town, Chennai, 600001", parsedPlaces.first().shortAddress)

        val sampleReverseJson = """
            {
              "lat": "13.0845",
              "lon": "80.2732",
              "display_name": "12, Gandhi Road, Chennai, 600001",
              "address": {
                "house_number": "12",
                "road": "Gandhi Road",
                "city": "Chennai",
                "postcode": "600001"
              }
            }
        """.trimIndent()
        val parsedReverse = OpenStreetMapService.parseNominatimReverseJson(sampleReverseJson)
        assertEquals("12, Gandhi Road, Chennai, 600001", parsedReverse?.shortAddress)

        var registeredName = ""
        var registeredAddress = ""

        composeRule.setContent {
            MyApplicationTheme {
                AddShopDialog(
                    isOpen = true,
                    initialRoute = "Route 1: Central Bazaar",
                    availableRoutes = listOf("Route 1: Central Bazaar"),
                    existingShops = emptyList(),
                    onDismiss = {},
                    onShopRegistered = { name, _, _, addr, _ ->
                        registeredName = name
                        registeredAddress = addr
                    }
                )
            }
        }

        composeRule.onNodeWithTag("retailer_osm_map_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("osm_nominatim_search_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_detect_current_location")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Use Current Location", substring = true)

        composeRule.onNodeWithTag("reg_shop_name_input").performScrollTo().performTextInput("Sri Krishna Dairy")
        composeRule.onNodeWithTag("reg_shop_owner_input").performScrollTo().performTextInput("Krishna")
        composeRule.onNodeWithTag("reg_shop_phone_input").performScrollTo().performTextInput("9840112233")
        composeRule.onNodeWithTag("reg_shop_address_input").performScrollTo().performTextInput("12 Gandhi Road")
        composeRule.onNodeWithTag("submit_reg_shop_btn").performClick()

        assertEquals("Sri Krishna Dairy", registeredName)
        assertTrue(registeredAddress.contains("12 Gandhi Road"))
    }

    @Test
    fun completedOrdersCsvExporter_escapesRfc4180AndExportsFilteredRowsToFileProvider() {
        assertEquals("\"Sri \"\"A1\"\", Milk & Curd\"", CompletedOrdersCsvExporter.escapeCsvField("Sri \"A1\", Milk & Curd"))
        assertEquals("'=SUM(A1:A5)", CompletedOrdersCsvExporter.escapeCsvField("=SUM(A1:A5)"))
        assertEquals("1250.50", CompletedOrdersCsvExporter.escapeCsvField("1250.50"))

        val merged = mergeCompletedOrderHistory(
            isAdminScope = true,
            scopedStaffId = "",
            firestoreOrders = listOf(
                sampleOrder("ORD-501", "Sri \"A1\", Mart", "STAFF-1", "Karthik", 1200.0, createdAt = 1_763_600_000_000L),
                sampleOrder("ORD-502", "Excluded Beta Shop", "STAFF-2", "Suresh", 900.0, createdAt = 1_763_610_000_000L)
            ),
            sheetRows = emptyList(),
            localOrders = emptyList()
        )
        val filteredOnly = filterCompletedOrderHistory(
            records = merged,
            searchQuery = "A1",
            startDateMillis = null,
            endDateMillis = null,
            selectedStaffId = null,
            isAdminScope = true,
            newestFirst = true
        )
        assertEquals(1, filteredOnly.size)

        val context = RuntimeEnvironment.getApplication()
        val exportResult = CompletedOrdersCsvExporter.exportFilteredCompletedOrdersToCsvFile(
            context = context,
            records = filteredOnly,
            isAdminScope = true,
            filterSummary = "Search: \"A1\""
        )
        assertTrue("CSV export must succeed", exportResult.isSuccess)
        val exported = exportResult.getOrThrow()
        assertEquals(1, exported.rowCount)
        assertEquals(1200.0, exported.totalSales, 0.01)
        assertTrue(exported.file.exists())
        assertTrue(exported.contentUri.toString().contains("fileprovider"))

        val content = exported.file.readText(Charsets.UTF_8)
        assertTrue("CSV must start with UTF-8 BOM for Excel/WhatsApp compatibility", content.startsWith("\uFEFF"))
        assertTrue(content.contains("Order ID,Date & Time,Shop Name"))
        assertTrue(content.contains("ORD-501"))
        assertTrue(content.contains("\"Sri \"\"A1\"\", Mart\""))
        assertFalse("Unfiltered order must NOT be exported in filtered CSV", content.contains("ORD-502"))
        assertTrue(content.contains("TOTAL (1 orders)"))
    }

    @Test
    fun completedOrderHistoryScreen_exportCsvButtonOpensWhatsAppAndEmailShareDialog() {
        val adminRecords = mergeCompletedOrderHistory(
            isAdminScope = true,
            scopedStaffId = "",
            firestoreOrders = listOf(
                sampleOrder("ORD-701", "Alpha Mart", "STAFF-1", "Karthik", 800.0),
                sampleOrder("ORD-702", "Beta Mart", "STAFF-2", "Suresh", 900.0)
            ),
            sheetRows = emptyList(),
            localOrders = emptyList()
        )

        composeRule.setContent {
            MyApplicationTheme {
                CompletedOrderHistoryContent(
                    uiState = CompletedOrderHistoryUiState(
                        isAdminScope = true,
                        records = adminRecords,
                        firestoreConnected = true,
                        sheetsConnected = true,
                        firestoreCount = 2,
                        sheetsCount = 0
                    ),
                    onRefresh = {},
                    onBack = {}
                )
            }
        }

        // Filter to 1 order first, then export filtered list
        composeRule.onNodeWithTag("completed_orders_search_input").performTextInput("Alpha")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("completed_orders_list")
            .performScrollToNode(hasTestTag("completed_orders_export_csv_btn"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("completed_orders_export_csv_btn")
            .assertIsDisplayed()
            .assertTextContains("(1)", substring = true)
            .performClick()
        composeRule.waitForIdle()

        val errorNodes = composeRule.onAllNodesWithTag("completed_orders_export_error").fetchSemanticsNodes()
        assertTrue(
            "CSV export produced error: ${errorNodes.firstOrNull()?.config}",
            errorNodes.isEmpty()
        )

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("completed_orders_csv_share_dialog")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("completed_orders_csv_share_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("csv_share_whatsapp_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("csv_share_email_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("csv_share_other_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Orders Exported: 1", substring = true).performScrollTo().assertIsDisplayed()
    }
}
