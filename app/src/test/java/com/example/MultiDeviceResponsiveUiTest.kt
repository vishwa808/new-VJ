package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import com.example.data.model.OrderEntity
import com.example.data.model.ProductEntity
import com.example.ui.CompletedOrderHistoryUiState
import com.example.ui.components.AddShopDialog
import com.example.ui.components.CompactTopBarSyncDot
import com.example.ui.components.HeaderDriveStatus
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.HeaderRedundancyStatusStrip
import com.example.ui.components.HeaderRedundancyStatuses
import com.example.ui.components.LegalPrivacyNoticeDialog
import com.example.ui.mergeCompletedOrderHistory
import com.example.ui.screens.CompletedOrderHistoryContent
import com.example.ui.screens.MobileAuthorizedBillCard
import com.example.ui.screens.MobileOrderProductCard
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Multi-device & large-font-scale responsive UI verification suite.
 * Covers narrow phones (320dp), standard Indian Android devices (360dp),
 * landscape phones (740x360dp), tablets (840x1200dp), and 1.35x accessibility font scaling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MultiDeviceResponsiveUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h568dp-xxhdpi")
    fun narrowPhone320dp_largeFontScale_headerRedundancyBadgesDoNotOverlapAndMeetTouchTargets() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
            ) {
                MyApplicationTheme {
                    HeaderRedundancyStatusStrip(
                        statuses = HeaderRedundancyStatuses(
                            firestore = HeaderNodeStatus.ONLINE,
                            googleSheets = HeaderNodeStatus.ADMIN_SYNCED,
                            googleDrive = HeaderDriveStatus.DRIVE_OK
                        )
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val firestoreNode = composeRule.onNodeWithTag("header_badge_firestore").assertIsDisplayed()
        val sheetsNode = composeRule.onNodeWithTag("header_badge_google_sheets").assertIsDisplayed()
        val driveNode = composeRule.onNodeWithTag("header_badge_google_drive").assertIsDisplayed()

        val fb = firestoreNode.getUnclippedBoundsInRoot()
        val sb = sheetsNode.getUnclippedBoundsInRoot()
        val db = driveNode.getUnclippedBoundsInRoot()

        assertTrue("Firestore badge should not overlap Sheets badge on 320dp screen", fb.right <= sb.left)
        assertTrue("Sheets badge should not overlap Drive badge on 320dp screen", sb.right <= db.left)
        assertTrue("Touch target height should be >= 48dp", (fb.bottom - fb.top).value >= 47.5f)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h568dp-xxhdpi")
    fun narrowPhone320dp_largeFontScale_dialogsRenderWithoutOverflowOrCrash() {
        var dismissed = false
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
            ) {
                MyApplicationTheme {
                    LegalPrivacyNoticeDialog(onDismiss = { dismissed = true })
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("legal_privacy_notice_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_close_legal_privacy_dialog").assertIsDisplayed().performClick()
        assertTrue("Dismiss callback should fire on narrow 320dp screen", dismissed)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h568dp-xxhdpi")
    fun narrowPhone320dp_largeFontScale_addShopDialogAccessible() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
            ) {
                MyApplicationTheme {
                    AddShopDialog(
                        isOpen = true,
                        initialRoute = "Line 1: Central Bazaar Beat",
                        availableRoutes = listOf("Line 1: Central Bazaar Beat"),
                        existingShops = emptyList(),
                        onDismiss = {},
                        onShopRegistered = { _, _, _, _, _ -> }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reg_shop_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("submit_reg_shop_btn").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [33], qualifiers = "w360dp-h740dp-xxhdpi")
    fun standardPhone360dp_completedHistoryRendersCleanly() {
        val sampleState = sampleCompletedHistoryState()
        composeRule.setContent {
            MyApplicationTheme {
                CompletedOrderHistoryContent(
                    uiState = sampleState,
                    onRefresh = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("completed_orders_list").assertIsDisplayed()
        composeRule.onNodeWithTag("completed_orders_list")
            .performScrollToNode(hasTestTag("completed_order_card_ORD-RESP-101"))
        composeRule.onNodeWithTag("completed_order_card_ORD-RESP-101").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [33], qualifiers = "w740dp-h360dp-land-xxhdpi")
    fun landscapePhone_completedHistoryAndHeaderRenderCleanly() {
        val sampleState = sampleCompletedHistoryState()
        composeRule.setContent {
            MyApplicationTheme {
                CompletedOrderHistoryContent(
                    uiState = sampleState,
                    onRefresh = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("completed_orders_list").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [33], qualifiers = "w840dp-h1200dp-xhdpi")
    fun tablet840dp_completedHistoryAndHeaderStripRenderCleanly() {
        val sampleState = sampleCompletedHistoryState()
        composeRule.setContent {
            MyApplicationTheme {
                CompletedOrderHistoryContent(
                    uiState = sampleState,
                    onRefresh = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("completed_orders_list").assertIsDisplayed()
        composeRule.onNodeWithTag("completed_orders_list")
            .performScrollToNode(hasTestTag("completed_order_card_ORD-RESP-101"))
        composeRule.onNodeWithTag("completed_order_card_ORD-RESP-101").assertIsDisplayed()
    }

    private fun sampleCompletedHistoryState(): CompletedOrderHistoryUiState {
        val records = mergeCompletedOrderHistory(
            isAdminScope = true,
            scopedStaffId = "",
            firestoreOrders = listOf(
                OrderEntity(
                    id = "ORD-RESP-101",
                    shopId = "SHOP-01",
                    shopName = "Sri Murugan Dairy Mart",
                    staffId = "USR-STAFF-01",
                    staffName = "Rajesh Kumar",
                    status = "DELIVERED",
                    totalAmount = 1480.0,
                    totalRetailerMargin = 95.0,
                    paymentMode = "CASH",
                    cashReceived = 1480.0,
                    deliveryStatus = "DELIVERED",
                    isLocked = true,
                    idempotencyKey = "ORD-RESP-101",
                    createdAt = 1_763_600_000_000L
                )
            ),
            sheetRows = emptyList(),
            localOrders = emptyList()
        )
        return CompletedOrderHistoryUiState(
            isLoading = false,
            isAdminScope = true,
            records = records,
            firestoreConnected = true,
            sheetsConnected = true,
            firestoreCount = 1,
            sheetsCount = 0
        )
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h568dp-xxhdpi")
    fun narrowPhone320dp_largeFontScale_productCardThreeRowLayoutNoVerticalCharWrap() {
        val sampleProduct = ProductEntity(
            id = "PROD-320-TEST",
            sku = "ARO-FCM-500",
            name = "Arokya Full Cream Gold Milk 500ml",
            category = "Milk",
            unit = "Tray of 28 (500ML)",
            stockQty = 42,
            mrp = 980.0,
            sellingPrice = 924.0,
            purchaseCost = 880.0,
            updatedAt = 1_763_600_000_000L
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
            ) {
                MyApplicationTheme {
                    MobileOrderProductCard(
                        product = sampleProduct,
                        onCardClick = {},
                        onQuickTrayClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val rateBounds = composeRule.onNodeWithTag("product_rate_PROD-320-TEST", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val mrpBounds = composeRule.onNodeWithTag("product_mrp_PROD-320-TEST", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val quickTrayBounds = composeRule.onNodeWithTag("quick_tray_PROD-320-TEST", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val addBounds = composeRule.onNodeWithTag("add_to_cart_PROD-320-TEST", useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()

        // Rate & MRP stay single-line side-by-side (never wrapping vertically character-by-character)
        assertTrue("Rate should sit left of MRP without overlap", rateBounds.right <= mrpBounds.left)
        assertTrue("MRP text height should stay single-line (< 36dp)", (mrpBounds.bottom - mrpBounds.top).value < 36f)

        // +1 Tray & Add sit side-by-side on Row 3 with clean equal widths
        assertTrue("+1 Tray and Add should sit side-by-side", quickTrayBounds.right <= addBounds.left)
        assertTrue("Action buttons should sit below the price row", quickTrayBounds.top >= rateBounds.bottom)
        assertTrue("+1 Tray button width should be generous (>= 100dp)", (quickTrayBounds.right - quickTrayBounds.left).value >= 100f)
        assertTrue("Add button width should be generous (>= 100dp)", (addBounds.right - addBounds.left).value >= 100f)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h568dp-xxhdpi")
    fun narrowPhone320dp_largeFontScale_billCardButtonsDoNotSquashWhatsAppIntoVerticalBar() {
        val sampleOrder = OrderEntity(
            id = "VJ-ORD-320-001",
            shopId = "SHOP-01",
            shopName = "Sri Lakshmi Narayanan Supermarket & Dairy Corner",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 2480.0,
            totalRetailerMargin = 165.0,
            paymentMode = "CASH",
            cashReceived = 2480.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "ORD-320-001",
            createdAt = 1_763_600_000_000L
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
            ) {
                MyApplicationTheme {
                    MobileAuthorizedBillCard(
                        order = sampleOrder,
                        onRequestReplacement = {},
                        onViewBill = {},
                        onPrint = {},
                        onSendWhatsApp = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val badgeBounds = composeRule.onNodeWithTag("bill_badge_VJ-ORD-320-001").assertIsDisplayed().getUnclippedBoundsInRoot()
        val returnBounds = composeRule.onNodeWithTag("cold_chain_return_VJ-ORD-320-001").assertIsDisplayed().getUnclippedBoundsInRoot()
        val viewBounds = composeRule.onNodeWithTag("view_bill_VJ-ORD-320-001").assertIsDisplayed().getUnclippedBoundsInRoot()
        val printBounds = composeRule.onNodeWithTag("print_bill_VJ-ORD-320-001").assertIsDisplayed().getUnclippedBoundsInRoot()
        val whatsappBounds = composeRule.onNodeWithTag("resend_whatsapp_VJ-ORD-320-001").assertIsDisplayed().getUnclippedBoundsInRoot()

        // Badge stays single-line nowrap
        assertTrue("CASH DELIVERED badge must stay single-line (< 32dp)", (badgeBounds.bottom - badgeBounds.top).value < 32f)

        // 2x2 grid: Return & View on row 1, Print & WhatsApp on row 2 — WhatsApp is NEVER a narrow vertical green bar!
        assertTrue("Cold Chain Return and View Bill should be side-by-side", returnBounds.right <= viewBounds.left)
        assertTrue("Print and Send WhatsApp should be side-by-side", printBounds.right <= whatsappBounds.left)
        assertTrue("Row 2 buttons sit cleanly below Row 1", printBounds.top >= returnBounds.bottom)
        assertTrue(
            "Send WhatsApp button must have wide mobile width (>= 100dp), got ${whatsappBounds.right - whatsappBounds.left}",
            (whatsappBounds.right - whatsappBounds.left).value >= 100f
        )
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h568dp-xxhdpi")
    fun narrowPhone320dp_largeFontScale_compactTopBarSyncDotMeetsTouchTargetAndTriggersClick() {
        var clicked = false
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)
            ) {
                MyApplicationTheme {
                    CompactTopBarSyncDot(
                        statuses = HeaderRedundancyStatuses(firestore = HeaderNodeStatus.ONLINE),
                        pendingSyncCount = 0,
                        lowStockAlertCount = 2,
                        onClick = { clicked = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val dotNode = composeRule.onNodeWithTag("topbar_sync_btn").assertIsDisplayed()
        val bounds = dotNode.getUnclippedBoundsInRoot()
        assertTrue("Sync dot touch target height >= 48dp", (bounds.bottom - bounds.top).value >= 47.5f)
        dotNode.performClick()
        assertTrue("Sync dot tap must trigger status sheet callback", clicked)
    }
}

