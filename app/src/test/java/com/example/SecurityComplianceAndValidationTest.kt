package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.ui.components.AddShopDialog
import com.example.ui.components.LegalPrivacyNoticeDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ThermalReceiptPrinter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

/**
 * Audit regression tests covering Google Play metadata compliance,
 * Delivery Challan / Estimate receipt disclaimer, foreground GPS privacy notice,
 * in-app Privacy & Legal Notice modal, and strict wrong-input blocking.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SecurityComplianceAndValidationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appNameStringResource_meetsGooglePlayTitlePolicy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)

        assertEquals("VJ Agency", appName)
        assertTrue("App name must be 30 chars or fewer", appName.length <= 30)
        assertFalse("App name must not be ALL CAPS", appName == appName.uppercase())
    }

    @Test
    fun thermalReceiptPrinter_includesDeliveryChallanDisclaimer() {
        val order = OrderEntity(
            id = "ORD-AUDIT-001",
            shopId = "SHOP-01",
            shopName = "Sri Murugan Dairy Mart",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "DELIVERED_PAID",
            totalAmount = 660.0,
            totalRetailerMargin = 48.0,
            paymentMode = "CASH",
            cashReceived = 660.0,
            idempotencyKey = "IDEMP-AUDIT-001",
            createdAt = 1730000000000L
        )
        val items = listOf(
            OrderItemEntity(
                orderId = order.id,
                productId = "PRD-01",
                productName = "500ML MILK",
                sku = "VJ-MLK-FC500",
                unit = "Piece",
                mrp = 29.5,
                sellingPrice = 27.5,
                quantity = 24,
                lineTotal = 660.0,
                lineRetailerMargin = 48.0
            )
        )
        val shop = ShopEntity(
            id = "SHOP-01",
            name = "Sri Murugan Dairy Mart",
            ownerName = "Murugan",
            phone = "9840123456",
            address = "12 Main Rd",
            route = "Line 1",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )

        val formatted = ThermalReceiptPrinter.formatOrderReceipt(
            order = order,
            items = items,
            shop = shop
        )

        assertTrue(
            "Receipt text must contain Delivery Challan / Estimate disclaimer",
            formatted.receiptText.contains(ThermalReceiptPrinter.DELIVERY_CHALLAN_DISCLAIMER)
        )
        val escPosString = String(formatted.rawEscPosBytes, StandardCharsets.UTF_8)
        assertTrue(
            "ESC/POS raw bytes must contain Delivery Challan / Estimate disclaimer",
            escPosString.contains("Not a Statutory GST Tax Invoice")
        )
    }

    @Test
    fun addShopDialog_displaysForegroundGpsDisclosure_andBlocksInvalidInputsWithInlineFixPrompt() {
        var registeredCount = 0

        composeRule.setContent {
            MyApplicationTheme {
                AddShopDialog(
                    isOpen = true,
                    initialRoute = "Route 1: Central Bazaar & Station Beat",
                    availableRoutes = listOf("Route 1: Central Bazaar & Station Beat"),
                    existingShops = emptyList(),
                    onDismiss = {},
                    onShopRegistered = { _, _, _, _, _ -> registeredCount++ }
                )
            }
        }

        // Foreground GPS privacy disclosure banner must be visible
        composeRule.onNodeWithTag("gps_privacy_disclosure_banner").performScrollTo().assertIsDisplayed()

        // Enter invalid 5-digit phone and tap submit -> must block and show inline error
        composeRule.onNodeWithTag("reg_shop_name_input").performScrollTo().performTextInput("Sri Amman Store")
        composeRule.onNodeWithTag("reg_shop_owner_input").performScrollTo().performTextInput("Karthik")
        composeRule.onNodeWithTag("reg_shop_phone_input").performScrollTo().performTextInput("12345")
        composeRule.onNodeWithTag("submit_reg_shop_btn").performClick()

        composeRule.onNodeWithTag("reg_shop_validation_error").performScrollTo().assertIsDisplayed()
        assertEquals("Invalid phone must block registration", 0, registeredCount)
    }

    @Test
    fun addShopDialog_allowsSubmissionWhenAllInputsValid() {
        var capturedPhone = ""
        var capturedAddress = ""

        composeRule.setContent {
            MyApplicationTheme {
                AddShopDialog(
                    isOpen = true,
                    initialRoute = "Route 1: Central Bazaar & Station Beat",
                    availableRoutes = listOf("Route 1: Central Bazaar & Station Beat"),
                    existingShops = emptyList(),
                    onDismiss = {},
                    onShopRegistered = { _, _, phone, address, _ ->
                        capturedPhone = phone
                        capturedAddress = address
                    }
                )
            }
        }

        composeRule.onNodeWithTag("reg_shop_name_input").performScrollTo().performTextInput("Sri Amman Store")
        composeRule.onNodeWithTag("reg_shop_owner_input").performScrollTo().performTextInput("Karthik")
        composeRule.onNodeWithTag("reg_shop_phone_input").performScrollTo().performTextInput("9840123456")
        composeRule.onNodeWithTag("reg_shop_address_input").performScrollTo().performTextInput("No 42 Gandhi Road")
        composeRule.onNodeWithTag("submit_reg_shop_btn").performClick()

        assertEquals("9840123456", capturedPhone)
        assertEquals("No 42 Gandhi Road", capturedAddress)
    }

    @Test
    fun legalPrivacyNoticeDialog_rendersKeyDisclosuresAndDismisses() {
        var dismissed = false

        composeRule.setContent {
            MyApplicationTheme {
                LegalPrivacyNoticeDialog(
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("legal_privacy_notice_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Foreground-Only GPS Location").assertIsDisplayed()
        composeRule.onNodeWithText("Route-Scoped Cloud & Device Data Safety").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_close_legal_privacy_dialog").performClick()

        assertTrue("Dialog confirm button should trigger onDismiss", dismissed)
    }
}
