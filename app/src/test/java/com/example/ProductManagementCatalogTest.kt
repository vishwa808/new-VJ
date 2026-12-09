package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import com.example.data.firestore.calculateTraysToDeduct
import com.example.data.local.AppDatabase
import com.example.data.local.getArokyaDairyProducts
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.repository.CartItem
import com.example.ui.components.AdminProductEditorDialog
import com.example.ui.components.ProductQuantityTypeSelectionDialog
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductManagementCatalogTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun catalogReplacement_containsExact12CsvProductsAndZeroLegacyItems() {
        val catalog = getArokyaDairyProducts()
        assertEquals("Catalog must contain exactly the 12 CSV products", 12, catalog.size)

        // Ensure zero legacy Arokya/Hatsun IDs remain
        assertTrue(
            "No legacy PROD-ARO-* or PROD-HAT-* products may exist",
            catalog.none { it.id.startsWith("PROD-ARO-") || it.id.startsWith("PROD-HAT-") }
        )

        val byId = catalog.associateBy { it.id }

        // Verify exact CSV packSize, trayCount, Tray Purchase, Tray Retailer, Tray MRP, Retailer Profit, Customer Profit
        fun assertProductCsv(
            id: String,
            expectedName: String,
            expectedPackSize: String,
            expectedTrayCount: Int,
            expectedTrayPurchase: Double,
            expectedTrayRetailer: Double,
            expectedTrayMrp: Double,
            expectedRetailerProfit: Double,
            expectedCustomerProfit: Double
        ) {
            val p = requireNotNull(byId[id]) { "Missing product $id" }
            assertEquals(expectedName, p.name)
            assertEquals(expectedPackSize, p.packSize)
            assertEquals(expectedTrayCount, p.trayCount)
            assertEquals(expectedTrayCount, p.safeTrayCount)
            assertEquals(expectedTrayPurchase, p.purchaseCost, 0.01)
            assertEquals(expectedTrayRetailer, p.sellingPrice, 0.01)
            assertEquals(expectedTrayMrp, p.mrp, 0.01)
            assertEquals(expectedRetailerProfit, p.agencyMarginPerUnit, 0.01)
            assertEquals(expectedCustomerProfit, p.customerProfitPerTray, 0.01)
        }

        assertProductCsv("PROD-VJ-MLK-FC500", "500ML MILK (Full Cream)", "500ML", 28, 1106.00, 1148.00, 1204.00, 42.00, 98.00)
        assertProductCsv("PROD-VJ-MLK-TM500", "500ML MILK (Toned Milk)", "500ML", 28, 0.00, 0.00, 0.00, 0.00, 0.00)
        assertProductCsv("PROD-VJ-MLK-SM500", "500ML MILK (Standardized Milk)", "500ML", 28, 973.00, 1008.00, 1064.00, 35.00, 91.00)
        assertProductCsv("PROD-VJ-CRD-500", "500ML CURD", "500ML", 24, 948.00, 984.00, 1080.00, 36.00, 132.00)
        assertProductCsv("PROD-VJ-PNR-200", "200G Paneer", "200G", 12, 1171.92, 1320.00, 1680.00, 148.08, 508.08)
        assertProductCsv("PROD-VJ-BML-140", "140ML Jeera Butter Milk", "140ML", 12, 101.04, 108.00, 120.00, 6.96, 18.96)
        assertProductCsv("PROD-VJ-BML-180", "180ML Butter Milk", "180ML", 61, 449.57, 488.00, 610.00, 38.43, 160.43)
        assertProductCsv("PROD-VJ-CRD-75C", "75ML CURD (Cup)", "75ML", 12, 101.04, 108.00, 120.00, 6.96, 18.96)
        assertProductCsv("PROD-VJ-CRD-200C", "200ML CURD (Cup)", "200ML", 12, 257.16, 300.00, 360.00, 42.84, 102.84)
        assertProductCsv("PROD-VJ-CRD-400C", "400ML CURD (Cup)", "400ML", 6, 257.16, 300.00, 360.00, 42.84, 102.84)
        assertProductCsv("PROD-VJ-MLK-FC100", "100ML MILK (Full Cream)", "100ML", 108, 939.60, 972.00, 1080.00, 32.40, 140.40)
        assertProductCsv("PROD-VJ-CRD-100", "100ML CURD", "100ML", 108, 874.80, 972.00, 1080.00, 97.20, 205.20)
    }

    @Test
    fun individualTrayCounts_calculatePiecePricesAndStockDeductionsDynamically() {
        val byId = getArokyaDairyProducts().associateBy { it.id }

        // 180ML Butter Milk: 61 pcs/tray -> ₹488 / 61 = ₹8.00/pc
        val butterMilk180 = requireNotNull(byId["PROD-VJ-BML-180"])
        val bmPieceCart = CartItem(product = butterMilk180, quantity = 10, unitType = "Piece")
        assertEquals(8.00, bmPieceCart.effectiveUnitPrice, 0.01)
        assertEquals(10.00, bmPieceCart.effectiveMrp, 0.01)
        assertEquals(80.00, bmPieceCart.lineTotal, 0.01)

        val item61Pcs = OrderItemEntity(
            orderId = "ORD-1",
            productId = butterMilk180.id,
            productName = butterMilk180.name,
            sku = butterMilk180.sku,
            unit = "Piece",
            mrp = 10.0,
            sellingPrice = 8.0,
            quantity = 61,
            lineTotal = 488.0,
            lineRetailerMargin = 122.0
        )
        assertEquals(1, calculateTraysToDeduct(item61Pcs, butterMilk180.safeTrayCount))

        val item62Pcs = item61Pcs.copy(quantity = 62)
        assertEquals(2, calculateTraysToDeduct(item62Pcs, butterMilk180.safeTrayCount))

        // 400ML CURD (Cup): 6 pcs/tray -> ₹300 / 6 = ₹50.00/pc
        val curd400 = requireNotNull(byId["PROD-VJ-CRD-400C"])
        val curd400PieceCart = CartItem(product = curd400, quantity = 3, unitType = "Piece")
        assertEquals(50.00, curd400PieceCart.effectiveUnitPrice, 0.01)
        assertEquals(60.00, curd400PieceCart.effectiveMrp, 0.01)

        // 100ML CURD: 108 pcs/tray -> ₹972 / 108 = ₹9.00/pc
        val curd100 = requireNotNull(byId["PROD-VJ-CRD-100"])
        val curd100PieceCart = CartItem(product = curd100, quantity = 10, unitType = "Piece")
        assertEquals(9.00, curd100PieceCart.effectiveUnitPrice, 0.01)
        assertEquals(10.00, curd100PieceCart.effectiveMrp, 0.01)
    }

    @Test
    fun repositoryProductCrud_enforcesAdminOnlyAndBlocksStaff() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = AgencyRepository(db)
            val admin = UserEntity(
                id = "USR-ADMIN-01",
                name = "Vijay Admin",
                phone = "9826011111",
                pin = "1234",
                role = UserRole.ADMIN,
                route = "HQ",
                deviceId = "DEV-ADMIN"
            )
            val staff = UserEntity(
                id = "USR-STAFF-01",
                name = "Rajesh Staff",
                phone = "9826022222",
                pin = "1111",
                role = UserRole.STAFF,
                route = "Line 1",
                deviceId = "DEV-STAFF"
            )

            val customProduct = ProductEntity(
                id = "PROD-VJ-CUSTOM-01",
                name = "250ML Lassi",
                sku = "VJ-LAS-250",
                category = "Buttermilk",
                packSize = "250ML",
                trayCount = 15,
                unit = "Tray (15 x 250ML)",
                mrp = 375.0,
                sellingPrice = 300.0,
                purchaseCost = 270.0,
                stockQty = 20
            )

            // Staff cannot create product
            val staffCreate = repo.createProductWithOutbox(customProduct, staff)
            assertTrue(staffCreate.isFailure)
            assertTrue(staffCreate.exceptionOrNull() is SecurityException)

            // Admin can create product
            val adminCreate = repo.createProductWithOutbox(customProduct, admin)
            assertTrue(adminCreate.isSuccess)
            val created = adminCreate.getOrThrow().first
            assertEquals("250ML", created.packSize)
            assertEquals(15, created.trayCount)

            // Staff cannot update product
            val staffUpdate = repo.updateFullProductWithOutbox(created.copy(trayCount = 10), staff)
            assertTrue(staffUpdate.isFailure)
            assertTrue(staffUpdate.exceptionOrNull() is SecurityException)

            // Admin can update packSize, trayCount, and prices
            val adminUpdate = repo.updateFullProductWithOutbox(
                created.copy(packSize = "300ML", trayCount = 18, sellingPrice = 360.0, mrp = 450.0),
                admin
            )
            assertTrue(adminUpdate.isSuccess)
            val stored = db.productDao().getProductById(created.id)
            assertEquals("300ML", stored?.packSize)
            assertEquals(18, stored?.trayCount)
            assertEquals(360.0, stored?.sellingPrice ?: 0.0, 0.01)

            // Staff cannot delete product
            val staffDelete = repo.deleteProductWithOutbox(created.id, staff)
            assertTrue(staffDelete.isFailure)
            assertTrue(staffDelete.exceptionOrNull() is SecurityException)

            // Admin can delete product
            val adminDelete = repo.deleteProductWithOutbox(created.id, admin)
            assertTrue(adminDelete.isSuccess)
            assertNull(db.productDao().getProductById(created.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun quantityDialog_showsIndividualTrayCountAndDisablesConfirmWhenRatePending() {
        val byId = getArokyaDairyProducts().associateBy { it.id }
        val butterMilk180 = requireNotNull(byId["PROD-VJ-BML-180"])

        composeRule.setContent {
            MyApplicationTheme {
                ProductQuantityTypeSelectionDialog(
                    isOpen = true,
                    product = butterMilk180,
                    onDismiss = {},
                    onConfirm = { _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithText("180ML • 1 Tray = 61 pcs", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Tray (61 pcs)", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("₹8.00 / pc", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun quantityDialog_blocksOrderAddWhenRateIsZeroForTonedMilk() {
        val byId = getArokyaDairyProducts().associateBy { it.id }
        val tonedMilk = requireNotNull(byId["PROD-VJ-MLK-TM500"])
        assertFalse(tonedMilk.isRateConfigured)

        composeRule.setContent {
            MyApplicationTheme {
                ProductQuantityTypeSelectionDialog(
                    isOpen = true,
                    product = tonedMilk,
                    onDismiss = {},
                    onConfirm = { _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("btn_confirm_add_to_order").assertIsNotEnabled()
    }

    @Test
    fun adminProductEditorDialog_calculatesTrayTotalsFromCustomPackSizeAndTrayCount() {
        var savedName = ""
        var savedPack = ""
        var savedTrayCount = 0
        var savedPurchaseTray = 0.0
        var savedRetailerTray = 0.0
        var savedMrpTray = 0.0

        composeRule.setContent {
            MyApplicationTheme {
                AdminProductEditorDialog(
                    existingProduct = null,
                    availableCategories = listOf("Milk", "Curd", "Paneer", "Buttermilk"),
                    onDismiss = {},
                    onSave = { name, _, _, packSize, trayCount, mrpTray, sellingTray, purchaseTray, _ ->
                        savedName = name
                        savedPack = packSize
                        savedTrayCount = trayCount
                        savedPurchaseTray = purchaseTray
                        savedRetailerTray = sellingTray
                        savedMrpTray = mrpTray
                    }
                )
            }
        }

        composeRule.onNodeWithTag("product_editor_name_input").performScrollTo().performTextReplacement("250ML Lassi")
        composeRule.onNodeWithTag("product_editor_pack_size_input").performScrollTo().performTextReplacement("250ML")
        composeRule.onNodeWithTag("product_editor_tray_count_input").performScrollTo().performTextReplacement("15")
        composeRule.onNodeWithTag("product_editor_piece_cost_input").performScrollTo().performTextReplacement("18")
        composeRule.onNodeWithTag("product_editor_piece_retailer_input").performScrollTo().performTextReplacement("20")
        composeRule.onNodeWithTag("product_editor_piece_mrp_input").performScrollTo().performTextReplacement("25")
        composeRule.onNodeWithTag("product_editor_save_btn").performClick()

        assertEquals("250ML Lassi", savedName)
        assertEquals("250ML", savedPack)
        assertEquals(15, savedTrayCount)
        assertEquals(270.0, savedPurchaseTray, 0.01)
        assertEquals(300.0, savedRetailerTray, 0.01)
        assertEquals(375.0, savedMrpTray, 0.01)
    }
}
