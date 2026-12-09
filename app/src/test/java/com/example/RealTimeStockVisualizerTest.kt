package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.VanInventoryEntity
import com.example.data.stock.StockFlowVisualizerEngine
import com.example.data.stock.StockMovementType
import com.example.ui.components.RealTimeStockVisualizerCard
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealTimeStockVisualizerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `StockFlowVisualizerEngine parses crate unit counts and computes crate and unit flows`() {
        assertEquals(20, StockFlowVisualizerEngine.parseUnitsPerCrate("Crate of 20 Pouches (10L)"))
        assertEquals(6, StockFlowVisualizerEngine.parseUnitsPerCrate("Box of 6 Tubs"))
        assertEquals(24, StockFlowVisualizerEngine.parseUnitsPerCrate("Crate of 24 Pouches"))
        assertEquals(20, StockFlowVisualizerEngine.parseUnitsPerCrate("Standard Pack"))

        assertTrue(StockFlowVisualizerEngine.isIndividualUnitOrderItem("Piece"))
        assertTrue(StockFlowVisualizerEngine.isIndividualUnitOrderItem("Pouch"))
        assertFalse(StockFlowVisualizerEngine.isIndividualUnitOrderItem("Tray"))
        assertFalse(StockFlowVisualizerEngine.isIndividualUnitOrderItem("Crate of 20 Pouches (10L)"))

        val products = listOf(
            ProductEntity(
                id = "PROD-ARO-SM500",
                sku = "ARO-SM-500",
                name = "Arokya Standardised Milk 500ml",
                category = "Arokya Milk",
                unit = "Crate of 20 Pouches (10L)",
                stockQty = 50,
                mrp = 600.0,
                sellingPrice = 550.0,
                purchaseCost = 510.0
            ),
            ProductEntity(
                id = "PROD-ARO-CURD1K",
                sku = "ARO-CRD-1000",
                name = "Arokya Fresh Curd Tub 1kg",
                category = "Arokya Curd",
                unit = "Box of 6 Tubs",
                stockQty = 8,
                mrp = 540.0,
                sellingPrice = 480.0,
                purchaseCost = 440.0
            )
        )

        val now = 1_760_000_000_000L
        val orders = listOf(
            OrderEntity(
                id = "VJ-ORD-001",
                shopId = "SHP-001",
                shopName = "Shree Ganesh Kirana",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 5500.0,
                totalRetailerMargin = 500.0,
                cashReceived = 5500.0,
                idempotencyKey = "K1",
                createdAt = now - 5_000L
            ),
            OrderEntity(
                id = "VJ-ORD-002",
                shopId = "SHP-002",
                shopName = "Balaji Dairy Point",
                staffId = "USR-STAFF-02",
                staffName = "Suresh Murugan",
                totalAmount = 160.0,
                totalRetailerMargin = 20.0,
                cashReceived = 160.0,
                idempotencyKey = "K2",
                createdAt = now - 1_000L
            )
        )

        val orderItems = listOf(
            // 10 crates of milk -> 10 crates / 200 units deducted
            OrderItemEntity(
                id = 1L,
                orderId = "VJ-ORD-001",
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                sku = "ARO-SM-500",
                unit = "Tray",
                mrp = 600.0,
                sellingPrice = 550.0,
                quantity = 10,
                lineTotal = 5500.0,
                lineRetailerMargin = 500.0
            ),
            // 3 individual tubs of curd -> ceil(3/6) = 1 crate / 3 units deducted
            OrderItemEntity(
                id = 2L,
                orderId = "VJ-ORD-002",
                productId = "PROD-ARO-CURD1K",
                productName = "Arokya Fresh Curd Tub 1kg",
                sku = "ARO-CRD-1000",
                unit = "Piece",
                mrp = 90.0,
                sellingPrice = 80.0,
                quantity = 3,
                lineTotal = 240.0,
                lineRetailerMargin = 30.0
            )
        )

        val purchases = listOf(
            ArokyaPurchaseInvoiceEntity(
                id = "PUR-ARO-101",
                invoiceNumber = "INV-101",
                supplierId = "SUP-1",
                supplierName = "Hatsun Dairy Plant",
                invoiceDate = "2026-11-17",
                totalCratesOrUnits = 25,
                totalPurchaseCost = 12340.0,
                receivedByAdminId = "USR-ADMIN-01",
                receivedByAdminName = "Vijay Sharma",
                batchSummary = "BCH-991",
                createdAt = now - 10_000L
            )
        )

        val purchaseItems = listOf(
            ArokyaPurchaseItemEntity(
                id = 1L,
                purchaseId = "PUR-ARO-101",
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                packSize = "Crate of 20 Pouches (10L)",
                quantityReceived = 20,
                unitPurchaseCost = 510.0,
                lineTotalCost = 10200.0,
                batchNumber = "BCH-991-M"
            ),
            ArokyaPurchaseItemEntity(
                id = 2L,
                purchaseId = "PUR-ARO-101",
                productId = "PROD-ARO-CURD1K",
                productName = "Arokya Fresh Curd Tub 1kg",
                packSize = "Box of 6 Tubs",
                quantityReceived = 5,
                unitPurchaseCost = 440.0,
                lineTotalCost = 2200.0,
                batchNumber = "BCH-991-C"
            )
        )

        val vanInventories = listOf(
            VanInventoryEntity(
                staffId = "USR-STAFF-01",
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                trayStock = 4,
                pieceStock = 8
            )
        )

        val snapshot = StockFlowVisualizerEngine.computeSnapshot(
            products = products,
            orderItems = orderItems,
            purchaseItems = purchaseItems,
            orders = orders,
            purchases = purchases,
            vanInventories = vanInventories,
            thresholdCrates = 10,
            isRealtimeActive = true,
            evaluatedAtMs = now
        )

        assertEquals(58, snapshot.totalWarehouseCrates)
        assertEquals(50 * 20 + 8 * 6, snapshot.totalWarehouseUnits) // 1048 units
        assertEquals(4, snapshot.totalTransitCrates)
        assertEquals(8, snapshot.totalTransitLooseUnits)
        assertEquals(25, snapshot.totalInwardAddedCrates)
        assertEquals(20 * 20 + 5 * 6, snapshot.totalInwardAddedUnits) // 430 units
        assertEquals(11, snapshot.totalOrderDeductedCrates)
        assertEquals(200 + 3, snapshot.totalOrderDeductedUnits) // 203 units
        assertEquals(14, snapshot.netFlowCrates)
        assertEquals(227, snapshot.netFlowUnits)
        assertEquals(1, snapshot.lowStockCount) // Curd is 8 < 10

        val milkFlow = snapshot.productFlows.first { it.productId == "PROD-ARO-SM500" }
        assertEquals(40, milkFlow.impliedOpeningCrates) // 50 - 20 + 10
        assertEquals(20, milkFlow.inwardAddedCrates)
        assertEquals(10, milkFlow.orderDeductedCrates)
        assertEquals("BCH-991-M", milkFlow.latestBatchNumber)

        val curdFlow = snapshot.productFlows.first { it.productId == "PROD-ARO-CURD1K" }
        assertTrue(curdFlow.isLowStock)
        assertEquals(3, curdFlow.orderDeductedUnits)
        assertEquals(1, curdFlow.orderDeductedCrates)
        assertEquals("BCH-991-C", curdFlow.latestBatchNumber)

        // Most recent movement is VJ-ORD-002 (now - 1s), across 2 inward + 2 order items
        assertEquals(4, snapshot.recentMovements.size)
        assertEquals(StockMovementType.ORDER_DEDUCTION, snapshot.recentMovements[0].type)
        assertEquals(-3, snapshot.recentMovements[0].unitsDelta)
    }

    @Test
    fun `RealTimeStockVisualizerCard toggles Crates vs Units, selects SKU flow, and invokes navigation actions`() {
        val products = listOf(
            ProductEntity(
                id = "PROD-ARO-SM500",
                sku = "ARO-SM-500",
                name = "Arokya Standardised Milk 500ml",
                category = "Arokya Milk",
                unit = "Crate of 20 Pouches (10L)",
                stockQty = 50,
                mrp = 600.0,
                sellingPrice = 550.0,
                purchaseCost = 510.0
            ),
            ProductEntity(
                id = "PROD-ARO-CURD1K",
                sku = "ARO-CRD-1000",
                name = "Arokya Fresh Curd Tub 1kg",
                category = "Arokya Curd",
                unit = "Box of 6 Tubs",
                stockQty = 6,
                mrp = 540.0,
                sellingPrice = 480.0,
                purchaseCost = 440.0
            )
        )
        val purchaseItems = listOf(
            ArokyaPurchaseItemEntity(
                id = 1L,
                purchaseId = "PUR-1",
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                packSize = "Crate of 20 Pouches (10L)",
                quantityReceived = 30,
                unitPurchaseCost = 510.0,
                lineTotalCost = 15300.0,
                batchNumber = "BCH-MILK-01"
            ),
            ArokyaPurchaseItemEntity(
                id = 2L,
                purchaseId = "PUR-1",
                productId = "PROD-ARO-CURD1K",
                productName = "Arokya Fresh Curd Tub 1kg",
                packSize = "Box of 6 Tubs",
                quantityReceived = 4,
                unitPurchaseCost = 440.0,
                lineTotalCost = 1760.0,
                batchNumber = "BCH-CURD-77"
            )
        )
        val orderItems = listOf(
            OrderItemEntity(
                id = 1L,
                orderId = "VJ-ORD-99",
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                sku = "ARO-SM-500",
                unit = "Tray",
                mrp = 600.0,
                sellingPrice = 550.0,
                quantity = 15,
                lineTotal = 8250.0,
                lineRetailerMargin = 750.0
            )
        )

        val snapshot = StockFlowVisualizerEngine.computeSnapshot(
            products = products,
            orderItems = orderItems,
            purchaseItems = purchaseItems,
            thresholdCrates = 10,
            isRealtimeActive = true
        )

        var selectedCat by mutableStateOf("All")
        var inwardClicked = false
        var inventoryClicked = false

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    RealTimeStockVisualizerCard(
                        snapshot = snapshot,
                        categories = listOf("All", "Arokya Milk", "Arokya Curd"),
                        selectedCategory = selectedCat,
                        onSelectCategory = { selectedCat = it },
                        onManageCategories = {},
                        onNavigateToInward = { inwardClicked = true },
                        onNavigateToInventory = { inventoryClicked = true }
                    )
                }
            }
        }

        composeRule.waitForIdle()

        // Default Crates mode KPIs
        composeRule.onNodeWithTag("stock_flow_visualizer_card").assertIsDisplayed()
        composeRule.onNodeWithTag("stock_viz_kpi_warehouse").assertTextContains("56 Crates", substring = true)
        composeRule.onNodeWithTag("stock_viz_kpi_inward").assertTextContains("+34 Crates", substring = true)
        composeRule.onNodeWithTag("stock_viz_kpi_orders").assertTextContains("−15 Crates", substring = true)

        composeRule.onNodeWithTag("stock_viz_canvas_chart").performScrollTo().assertIsDisplayed()

        // Switch to Individual Units mode
        composeRule.onNodeWithTag("stock_viz_mode_units").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stock_viz_kpi_warehouse").performScrollTo().assertTextContains("1,036 Units", substring = true)
        composeRule.onNodeWithTag("stock_viz_kpi_inward").assertTextContains("+624 Units", substring = true)
        composeRule.onNodeWithTag("stock_viz_kpi_orders").assertTextContains("−300 Units", substring = true)

        // Tap Curd SKU row and inspect detail card + batch number
        composeRule.onNodeWithTag("stock_viz_sku_row_PROD-ARO-CURD1K").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stock_viz_selected_detail").performScrollTo()
            .assertTextContains("Batch BCH-CURD-77", substring = true)

        // Toggle movements ledger closed and back open
        composeRule.onNodeWithTag("stock_viz_movements_list").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stock_viz_movements_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stock_viz_movements_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stock_viz_movements_list").performScrollTo().assertIsDisplayed()

        // Quick navigation actions
        composeRule.onNodeWithTag("stock_viz_inward_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("stock_viz_inventory_btn").performScrollTo().performClick()
        assertTrue(inwardClicked)
        assertTrue(inventoryClicked)
    }
}
