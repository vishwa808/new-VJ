package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.repository.PurchaseCartItem
import com.example.ui.SupplierInwardSyncState
import com.example.ui.components.SupplierInwardFirestoreStatusBanner
import com.example.ui.components.SupplierInwardPurchaseFormCard
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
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
class SupplierInwardPurchaseTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    private val adminUser = UserEntity(
        id = "USR-ADMIN-TEST",
        name = "Vijay Sharma",
        phone = "9826011111",
        pin = "1234",
        role = UserRole.ADMIN,
        route = "HQ Admin"
    )

    private val supplier = ArokyaSupplierEntity(
        id = "SUP-ARO-PLANT-01",
        name = "Hatsun Agro Product Ltd. - Arokya Dairy Plant",
        supplierCode = "HAPL-ARO-01",
        contactPerson = "Murugan K.",
        phone = "044-24501234",
        plantLocation = "Central Dairy Plant",
        gstin = "33AAACH1234A1Z5",
        outstandingCreditBalance = 10000.0
    )

    private val productMilk = ProductEntity(
        id = "PROD-ARO-SM500",
        sku = "ARO-SM-500",
        name = "Arokya Standardised Milk 500ml",
        category = "Arokya Milk",
        unit = "Crate of 20 Pouches",
        stockQty = 65,
        mrp = 600.0,
        sellingPrice = 550.0,
        purchaseCost = 510.0,
        updatedAt = 1_000L
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `recordArokyaPurchaseInvoice persists batch numbers, aggregates stock, and updates supplier credit`() = runBlocking {
        database.arokyaSupplierDao().insertSupplier(supplier)
        database.productDao().upsertProduct(productMilk)

        val items = listOf(
            PurchaseCartItem(
                product = productMilk,
                quantityCrates = 25,
                unitPurchaseCost = 510.0,
                batchNumber = "BCH-20261117-A1"
            ),
            PurchaseCartItem(
                product = productMilk,
                quantityCrates = 15,
                unitPurchaseCost = 505.0,
                batchNumber = "BCH-20261117-B2"
            )
        )

        val result = repository.recordArokyaPurchaseInvoice(
            supplier = supplier,
            invoiceNumber = "HAPL/DEP/20261117-101",
            items = items,
            notes = "Cold chain checked",
            admin = adminUser,
            invoiceDateOverride = "2026-11-17"
        )

        assertTrue(result.isSuccess)
        val invoice = result.getOrThrow()
        assertEquals("2026-11-17", invoice.invoiceDate)
        assertEquals(40, invoice.totalCratesOrUnits)
        assertEquals("BCH-20261117-A1, BCH-20261117-B2", invoice.batchSummary)
        assertEquals(20325.0, invoice.totalPurchaseCost, 0.001)

        val persistedItems = database.arokyaPurchaseDao().getItemsForPurchase(invoice.id)
        assertEquals(2, persistedItems.size)
        assertEquals("BCH-20261117-A1", persistedItems[0].batchNumber)
        assertEquals(25, persistedItems[0].quantityReceived)
        assertEquals("BCH-20261117-B2", persistedItems[1].batchNumber)
        assertEquals(15, persistedItems[1].quantityReceived)

        val updatedProduct = database.productDao().getProductById("PROD-ARO-SM500")!!
        assertEquals(105, updatedProduct.stockQty) // 65 + 25 + 15
        assertTrue(updatedProduct.updatedAt > 1_000L)

        val updatedSupplier = database.arokyaSupplierDao().getSupplierById(supplier.id)!!
        assertEquals(30325.0, updatedSupplier.outstandingCreditBalance, 0.001)
    }

    @Test
    fun `recordArokyaPurchaseInvoice rejects non-positive crate quantities`() = runBlocking {
        database.arokyaSupplierDao().insertSupplier(supplier)
        database.productDao().upsertProduct(productMilk)

        val result = repository.recordArokyaPurchaseInvoice(
            supplier = supplier,
            invoiceNumber = "HAPL/INVALID/01",
            items = listOf(
                PurchaseCartItem(
                    product = productMilk,
                    quantityCrates = 0,
                    unitPurchaseCost = 510.0,
                    batchNumber = "BCH-00"
                )
            ),
            notes = "Invalid zero qty",
            admin = adminUser
        )

        assertTrue(result.isFailure)
        val productAfter = database.productDao().getProductById("PROD-ARO-SM500")!!
        assertEquals(65, productAfter.stockQty)
    }

    @Test
    fun `SupplierInwardPurchaseFormCard validates blank batch and zero qty, supports multi-batch manifest and submits`() {
        var submittedInvoice = ""
        var submittedDate = ""
        var submittedItems: List<PurchaseCartItem> = emptyList()

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SupplierInwardPurchaseFormCard(
                        currentSupplier = supplier,
                        products = listOf(productMilk),
                        receivedByName = adminUser.name,
                        isSubmitting = false,
                        onSubmitPurchase = { _, invoiceNum, invoiceDate, items, _ ->
                            submittedInvoice = invoiceNum
                            submittedDate = invoiceDate
                            submittedItems = items
                        }
                    )
                }
            }
        }

        // 1. Blank batch number shows validation error
        composeRule.onNodeWithTag("inward_batch_number_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("add_item_to_inward_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inward_form_validation_error").assertIsDisplayed()
        composeRule.onNodeWithTag("inward_form_validation_error").assertTextContains("batch number", substring = true)

        // 2. Valid batch + zero quantity shows validation error
        composeRule.onNodeWithTag("inward_batch_number_input").performScrollTo().performTextInput("BCH-LOT-901")
        composeRule.onNodeWithTag("inward_crate_count_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("add_item_to_inward_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inward_form_validation_error").assertTextContains("positive quantity", substring = true)

        // 3. Add first batch & quantity
        composeRule.onNodeWithTag("inward_crate_count_input").performScrollTo().performTextInput("30")
        composeRule.onNodeWithTag("add_item_to_inward_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inward_manifest_item_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Batch: BCH-LOT-901", substring = true).performScrollTo().assertIsDisplayed()

        // 4. Add second distinct batch for same SKU
        composeRule.onNodeWithTag("inward_batch_number_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_batch_number_input").performTextInput("BCH-LOT-902")
        composeRule.onNodeWithTag("inward_crate_count_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_crate_count_input").performTextInput("12")
        composeRule.onNodeWithTag("add_item_to_inward_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inward_manifest_item_1").performScrollTo().assertIsDisplayed()

        // 5. Remove second line and verify only first remains on submission
        composeRule.onNodeWithTag("inward_manifest_remove_1").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("inward_invoice_num_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_invoice_num_input").performTextInput("HAPL/TEST/901")
        composeRule.onNodeWithTag("inward_date_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("inward_date_input").performTextInput("2026-11-17")

        composeRule.onNodeWithTag("confirm_inward_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("HAPL/TEST/901", submittedInvoice)
        assertEquals("2026-11-17", submittedDate)
        assertEquals(1, submittedItems.size)
        assertEquals("BCH-LOT-901", submittedItems[0].batchNumber)
        assertEquals(30, submittedItems[0].quantityCrates)
    }

    @Test
    fun `SupplierInwardFirestoreStatusBanner displays Live Sync info when signed out and Synced pill when live`() {
        composeRule.setContent {
            MyApplicationTheme {
                Column {
                    SupplierInwardFirestoreStatusBanner(
                        isGoogleSignedIn = false,
                        syncState = SupplierInwardSyncState.Idle,
                        onGoogleSignedIn = {}
                    )
                    SupplierInwardFirestoreStatusBanner(
                        isGoogleSignedIn = true,
                        syncState = SupplierInwardSyncState.SyncedToFirestore(
                            invoiceNumber = "HAPL/LIVE/88",
                            totalCrates = 40,
                            batchSummary = "BCH-LIVE-1",
                            timestamp = 1_794_800_000_000L
                        ),
                        onGoogleSignedIn = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inward_google_signin_btn").assertDoesNotExist()
        composeRule.onNodeWithText("Live Firestore Sync", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Real-Time Firestore Inventory Sync Active").assertIsDisplayed()
        composeRule.onNodeWithTag("inward_sync_success_pill").assertIsDisplayed()
        composeRule.onNodeWithText("BCH-LIVE-1", substring = true).assertIsDisplayed()
    }
}
