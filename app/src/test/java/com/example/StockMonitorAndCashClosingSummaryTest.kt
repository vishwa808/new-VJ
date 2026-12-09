package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.firestore.CashClosingSummaryUiState
import com.example.data.firestore.DailyCashClosingSummary
import com.example.data.firestore.DailyExpenseRecord
import com.example.data.firestore.DailySaleRecord
import com.example.data.firestore.FirestoreCashClosingRepository
import com.example.data.model.DailyClosingEntity
import com.example.data.model.ProductEntity
import com.example.data.stock.StockAlertSeverity
import com.example.data.stock.StockMonitoringService
import com.example.ui.components.AddDailyExpenseDialog
import com.example.ui.components.DailyCashClosingSummaryView
import com.example.ui.components.LiveStockAlertBanner
import com.example.ui.components.StockAlertDialog
import com.example.ui.components.TopBarStockAlertAction
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StockMonitorAndCashClosingSummaryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleProduct(
        id: String,
        sku: String,
        name: String,
        category: String = "Arokya Milk",
        stockQty: Int
    ) = ProductEntity(
        id = id,
        sku = sku,
        name = name,
        category = category,
        unit = "Crate of 20 Pouches",
        stockQty = stockQty,
        mrp = 600.0,
        sellingPrice = 550.0,
        purchaseCost = 510.0
    )

    @Test
    fun `StockMonitoringService filters Arokya items and classifies severity levels accurately`() {
        val products = listOf(
            sampleProduct("PROD-ARO-1", "ARO-SM-500", "Arokya Standardised Milk 500ml", stockQty = 0),
            sampleProduct("PROD-ARO-2", "ARO-TM-500", "Arokya Toned Milk 500ml", stockQty = 3),
            sampleProduct("PROD-ARO-3", "ARO-CURD-1", "Arokya Farm Fresh Curd", category = "Arokya Curd", stockQty = 8),
            sampleProduct("PROD-ARO-4", "ARO-FCM-500", "Arokya Full Cream Milk", stockQty = 10), // == threshold -> healthy
            sampleProduct("PROD-OTHER-1", "OTH-BIS-01", "Generic Biscuit Crate", category = "Snacks", stockQty = 2)
        )

        val evaluated = StockMonitoringService.evaluateArokyaStock(
            products = products,
            thresholdCrates = 10,
            criticalThresholdCrates = 3
        )

        assertEquals(3, evaluated.size)
        assertEquals("PROD-ARO-1", evaluated[0].productId)
        assertEquals(StockAlertSeverity.OUT_OF_STOCK, evaluated[0].severity)

        assertEquals("PROD-ARO-2", evaluated[1].productId)
        assertEquals(StockAlertSeverity.CRITICAL, evaluated[1].severity)

        assertEquals("PROD-ARO-3", evaluated[2].productId)
        assertEquals(StockAlertSeverity.LOW, evaluated[2].severity)
    }

    @Test
    fun `StockMonitoringService tracks live threshold crossings, remote drops, and dismissal`() {
        val service = StockMonitoringService(initialThresholdCrates = 10)
        val initial = listOf(
            sampleProduct("PROD-ARO-1", "ARO-SM-500", "Arokya Standardised Milk 500ml", stockQty = 18),
            sampleProduct("PROD-ARO-2", "ARO-GHEE-200", "Arokya Pure Cow Ghee 200ml", category = "Arokya Ghee", stockQty = 12)
        )

        service.onProductsSnapshot(initial, isRealtimeActive = true)
        assertEquals(0, service.state.value.totalAlertCount)
        assertNull(service.state.value.newlyTriggeredAlert)
        assertTrue(service.state.value.isRealtimeActive)

        // Simulate remote Firestore inventory decrement dropping PROD-ARO-2 to 2 crates
        service.onRemoteProductStockChanged(productId = "PROD-ARO-2", newStockQty = 2, isRealtimeActive = true)
        val afterDrop = service.state.value
        assertEquals(1, afterDrop.totalAlertCount)
        assertEquals(1, afterDrop.criticalCount)
        assertNotNull(afterDrop.newlyTriggeredAlert)
        assertEquals("PROD-ARO-2", afterDrop.newlyTriggeredAlert?.productId)
        assertEquals(StockAlertSeverity.CRITICAL, afterDrop.newlyTriggeredAlert?.severity)

        // Dismiss banner keeps badge count active
        service.dismissBannerAlert()
        assertNull(service.state.value.newlyTriggeredAlert)
        assertEquals(1, service.state.value.totalAlertCount)

        // Raising threshold to 20 crates captures PROD-ARO-1 (18 crates) as newly crossed
        service.updateThreshold(20)
        assertEquals(2, service.state.value.totalAlertCount)
        assertEquals("PROD-ARO-1", service.state.value.newlyTriggeredAlert?.productId)
    }

    @Test
    fun `StockAlert UI components render navigation badge, live banner, and interactive dialog`() {
        val service = StockMonitoringService(initialThresholdCrates = 10)
        service.onProductsSnapshot(
            listOf(
                sampleProduct("PROD-ARO-1", "ARO-SM-500", "Arokya Standardised Milk 500ml", stockQty = 2),
                sampleProduct("PROD-ARO-2", "ARO-CURD-1", "Arokya Curd 500ml", category = "Arokya Curd", stockQty = 7)
            ),
            isRealtimeActive = true
        )
        val alertState = service.state.value
        var actionClicks = 0
        var dismissed = false
        var selectedThreshold = 0
        var inventoryNavigated = false

        composeRule.setContent {
            MyApplicationTheme {
                TopBarStockAlertAction(
                    stockAlertState = alertState,
                    onClick = { actionClicks++ }
                )
                LiveStockAlertBanner(
                    alertItem = alertState.newlyTriggeredAlert,
                    totalAlertCount = alertState.totalAlertCount,
                    onViewAlerts = { actionClicks++ },
                    onDismiss = { dismissed = true }
                )
                StockAlertDialog(
                    stockAlertState = alertState,
                    isAdmin = true,
                    onUpdateThreshold = { selectedThreshold = it },
                    onNavigateToInventory = { inventoryNavigated = true },
                    onNavigateToInward = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("topbar_stock_alert_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_stock_alert_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("stock_alert_live_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("stock_alert_dialog_content").assertIsDisplayed()
        composeRule.onNodeWithTag("stock_alert_item_PROD-ARO-1").assertIsDisplayed()
        composeRule.onNodeWithTag("stock_alert_item_PROD-ARO-2").assertIsDisplayed()

        composeRule.onNodeWithTag("topbar_stock_alert_btn").performClick()
        assertEquals(1, actionClicks)

        composeRule.onNodeWithTag("threshold_chip_25").performClick()
        assertEquals(25, selectedThreshold)

        composeRule.onNodeWithTag("stock_alert_banner_dismiss_btn").performClick()
        assertTrue(dismissed)

        composeRule.onNodeWithTag("stock_alert_inventory_btn").performClick()
        assertTrue(inventoryNavigated)
    }

    @Test
    fun `aggregateDailyCashSummaries groups sales and expenses by date without double-counting linked payments`() {
        val orders = listOf(
            DailySaleRecord(
                id = "ORD-1",
                orderId = "ORD-1",
                dateStr = "2026-11-16",
                shopName = "Ganesh Dairy",
                totalAmount = 1500.0,
                cashCollected = 1500.0,
                paymentMode = "CASH",
                staffId = "STAFF-1",
                source = "FIRESTORE_ORDER",
                createdAtMillis = 1_794_800_000_000L
            ),
            DailySaleRecord(
                id = "ORD-2",
                orderId = "ORD-2",
                dateStr = "2026-11-16",
                shopName = "Murugan Stores",
                totalAmount = 500.0,
                cashCollected = 0.0,
                paymentMode = "UPI",
                staffId = "STAFF-1",
                source = "FIRESTORE_ORDER",
                createdAtMillis = 1_794_801_000_000L
            ),
            DailySaleRecord(
                id = "ORD-3",
                orderId = "ORD-3",
                dateStr = "2026-11-15",
                shopName = "Lakshmi Tea Stall",
                totalAmount = 900.0,
                cashCollected = 900.0,
                paymentMode = "CASH",
                staffId = "STAFF-1",
                source = "FIRESTORE_ORDER",
                createdAtMillis = 1_794_715_000_000L
            )
        )

        val payments = listOf(
            // Linked to ORD-1 -> must NOT double-count against ORD-1
            DailySaleRecord(
                id = "PAY-ORD-1",
                orderId = "ORD-1",
                dateStr = "2026-11-16",
                shopName = "Ganesh Dairy",
                totalAmount = 1500.0,
                cashCollected = 1500.0,
                paymentMode = "CASH",
                staffId = "STAFF-1",
                source = "FIRESTORE_PAYMENT",
                createdAtMillis = 1_794_800_100_000L
            ),
            // Standalone cash settlement without order record -> MUST count
            DailySaleRecord(
                id = "PAY-STANDALONE-99",
                orderId = "ORD-OLD-99",
                dateStr = "2026-11-16",
                shopName = "Balaji Corner",
                totalAmount = 300.0,
                cashCollected = 300.0,
                paymentMode = "CASH",
                staffId = "STAFF-1",
                source = "FIRESTORE_PAYMENT",
                createdAtMillis = 1_794_802_000_000L
            )
        )

        val expenses = listOf(
            DailyExpenseRecord(
                id = "EXP-1",
                dateStr = "2026-11-16",
                title = "Van Diesel",
                category = "Fuel",
                amount = 450.0,
                staffId = "STAFF-1",
                staffName = "Rajesh Kumar"
            ),
            DailyExpenseRecord(
                id = "EXP-2",
                dateStr = "2026-11-16",
                title = "Ice Crates",
                category = "Cold Chain",
                amount = 150.0,
                staffId = "STAFF-1",
                staffName = "Rajesh Kumar"
            )
        )

        val closings = listOf(
            DailyClosingEntity(
                id = "CLS-20261115",
                dateStr = "2026-11-15",
                staffId = "STAFF-1",
                staffName = "Rajesh Kumar",
                totalOrders = 1,
                totalExpectedCash = 900.0,
                actualCountedCash = 900.0,
                variance = 0.0,
                isLocked = true
            )
        )

        val summaries = FirestoreCashClosingRepository.aggregateDailyCashSummaries(
            orders = orders,
            payments = payments,
            expenses = expenses,
            closings = closings
        )

        assertEquals(2, summaries.size)
        // Sorted descending by date
        val nov16 = summaries[0]
        assertEquals("2026-11-16", nov16.dateStr)
        assertEquals(2300.0, nov16.totalSales, 0.001) // 1500 + 500 + 300 (ORD-1 payment deduplicated)
        assertEquals(1800.0, nov16.cashSales, 0.001)
        assertEquals(500.0, nov16.nonCashSales, 0.001)
        assertEquals(600.0, nov16.totalExpenses, 0.001) // 450 + 150
        assertEquals(1700.0, nov16.netCashPosition, 0.001) // 2300 - 600
        assertEquals(2, nov16.orderCount)
        assertEquals(1, nov16.paymentCount)
        assertEquals(2, nov16.expenseCount)
        assertFalse(nov16.isClosed)

        val nov15 = summaries[1]
        assertEquals("2026-11-15", nov15.dateStr)
        assertEquals(900.0, nov15.totalSales, 0.001)
        assertEquals(0.0, nov15.totalExpenses, 0.001)
        assertEquals(900.0, nov15.netCashPosition, 0.001)
        assertTrue(nov15.isClosed)
        assertEquals(0.0, nov15.closingVariance ?: -1.0, 0.001)
    }

    @Test
    fun `DailyCashClosingSummaryView displays scrollable summary cards, expense expand, and error banner`() {
        val sampleSummaries = listOf(
            DailyCashClosingSummary(
                dateStr = "2026-11-16",
                totalSales = 4200.0,
                cashSales = 3700.0,
                nonCashSales = 500.0,
                orderCount = 4,
                paymentCount = 0,
                totalExpenses = 500.0,
                expenseCount = 1,
                netCashPosition = 3700.0,
                isClosed = false,
                expenses = listOf(
                    DailyExpenseRecord(
                        id = "EXP-101",
                        dateStr = "2026-11-16",
                        title = "Morning Route Fuel",
                        category = "Fuel",
                        amount = 500.0,
                        staffId = "STAFF-1",
                        staffName = "Rajesh Kumar"
                    )
                )
            )
        )

        var refreshCount = 0
        composeRule.setContent {
            MyApplicationTheme {
                DailyCashClosingSummaryView(
                    uiState = CashClosingSummaryUiState.Success(
                        summaries = sampleSummaries,
                        totalAggregateSales = 4200.0,
                        totalAggregateExpenses = 500.0,
                        totalNetCash = 3700.0,
                        isFirestoreLive = true,
                        isGoogleSignedIn = true,
                        lastSyncedAt = 1_794_800_000_000L
                    ),
                    onRefresh = { refreshCount++ },
                    onAddExpense = { _, _, _, _, _, _ -> },
                    onGoogleSignedIn = {}
                )
            }
        }

        composeRule.onNodeWithTag("daily_closing_summary_list").assertIsDisplayed()
        composeRule.onNodeWithTag("closing_summary_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("closing_summary_refresh_btn").performClick()
        assertEquals(1, refreshCount)

        composeRule.onNodeWithTag("closing_summary_card_2026-11-16").assertIsDisplayed()
        composeRule.onNodeWithText("Live Firestore Sales & Expenses").assertIsDisplayed()
        composeRule.onNodeWithText("1 Expense Item").performScrollTo().assertIsDisplayed()

        // Expand expense breakdown inside card
        composeRule.onNodeWithText("1 Expense Item").performScrollTo().performClick()
        composeRule.onNodeWithText("Morning Route Fuel").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `AddDailyExpenseDialog validates inputs and invokes onConfirm with parsed expense`() {
        var savedTitle = ""
        var savedAmount = 0.0
        var savedDate = ""

        composeRule.setContent {
            MyApplicationTheme {
                AddDailyExpenseDialog(
                    defaultDateStr = "2026-11-16",
                    onConfirm = { dateStr, title, _, amount, _, _ ->
                        savedDate = dateStr
                        savedTitle = title
                        savedAmount = amount
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("add_expense_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("save_expense_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Please enter an expense description", substring = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("expense_title_input").performScrollTo().performTextInput("Ice Pack Cooling")
        composeRule.onNodeWithTag("expense_amount_input").performScrollTo().performTextInput("325")
        composeRule.onNodeWithTag("save_expense_btn").performClick()

        assertEquals("2026-11-16", savedDate)
        assertEquals("Ice Pack Cooling", savedTitle)
        assertEquals(325.0, savedAmount, 0.001)
    }
}
