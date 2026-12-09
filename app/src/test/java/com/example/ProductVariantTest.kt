package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.repository.CartItem
import com.example.ui.AgencyViewModel
import com.example.util.ThermalReceiptPrinter
import com.example.util.WhatsAppHelper
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [36])
class ProductVariantTest {

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: AgencyRepository

    private val adminUser = UserEntity(
        id = "USR-ADMIN-VAR",
        name = "Vijay Admin",
        phone = "9826011111",
        pin = "1234",
        role = UserRole.ADMIN,
        route = "HQ"
    )

    private val staffUser = UserEntity(
        id = "USR-STAFF-VAR",
        name = "Rajesh Staff",
        phone = "9826022222",
        pin = "1111",
        role = UserRole.STAFF,
        route = "Line 1"
    )

    private val testShop = ShopEntity(
        id = "SHP-VAR-01",
        name = "Sri Lakshmi Dairy Store",
        ownerName = "Karthik",
        phone = "9876543210",
        address = "12 Bazaar Street",
        route = "Line 1",
        creditLimit = 0.0,
        registeredByStaffId = staffUser.id,
        registeredByStaffName = staffUser.name
    )

    private val baseProduct = ProductEntity(
        id = "PROD-ARO-VAR-1",
        sku = "ARO-CURD",
        name = "Arokya Fresh Curd",
        category = "Arokya Curd",
        unit = "Crate of 20 Packs",
        stockQty = 30,
        mrp = 600.0,
        sellingPrice = 540.0,
        purchaseCost = 490.0
    )

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = AgencyRepository(db)
        runBlocking {
            db.userDao().insertUsers(listOf(adminUser, staffUser))
            db.shopDao().insertShop(testShop)
            db.productDao().upsertProducts(listOf(baseProduct))
        }
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `admin can create edit adjust stock and delete variants while staff is blocked`() = runBlocking {
        val smallVariant = ProductVariantEntity(
            id = "VAR-500ML",
            productId = baseProduct.id,
            attributeType = "Size",
            attributeValue = "500ml Cup",
            variantName = "Size: 500ml Cup",
            sku = "ARO-CURD-500",
            stockQty = 12,
            priceAdjustment = 0.0,
            mrpAdjustment = 0.0
        )
        val familyVariant = ProductVariantEntity(
            id = "VAR-1000ML",
            productId = baseProduct.id,
            attributeType = "Size",
            attributeValue = "1000ml Tub",
            variantName = "Size: 1000ml Tub",
            sku = "ARO-CURD-1000",
            stockQty = 8,
            priceAdjustment = 60.0,
            mrpAdjustment = 80.0
        )

        // Staff mutation must be rejected
        val staffAttempt = repo.saveProductVariant(smallVariant, staffUser)
        assertTrue(staffAttempt.isFailure)
        assertTrue(staffAttempt.exceptionOrNull() is SecurityException)

        // Admin saves both variants
        assertTrue(repo.saveProductVariant(smallVariant, adminUser).isSuccess)
        assertTrue(repo.saveProductVariant(familyVariant, adminUser).isSuccess)

        val variants = repo.getVariantsForProduct(baseProduct.id)
        assertEquals(2, variants.size)
        // Parent product stock must sync to sum of active variants (12 + 8 = 20)
        assertEquals(20, repo.getProductById(baseProduct.id)?.stockQty)

        // Verify effective prices
        val fetchedFamily = repo.getVariantById("VAR-1000ML")!!
        assertEquals(600.0, fetchedFamily.effectiveSellingPrice(baseProduct.sellingPrice), 0.01)
        assertEquals(680.0, fetchedFamily.effectiveMrp(baseProduct.mrp), 0.01)

        // Quick stock adjustment
        val adjRes = repo.adjustVariantStock("VAR-500ML", +3, adminUser)
        assertTrue(adjRes.isSuccess)
        assertEquals(15, repo.getVariantById("VAR-500ML")?.stockQty)
        assertEquals(23, repo.getProductById(baseProduct.id)?.stockQty)

        // Delete one variant
        assertTrue(repo.deleteProductVariant("VAR-1000ML", adminUser).isSuccess)
        assertEquals(1, repo.getVariantsForProduct(baseProduct.id).size)
        assertEquals(15, repo.getProductById(baseProduct.id)?.stockQty)
    }

    @Test
    fun `confirmOrder validates variant stock deducts only ordered variant and persists variant fields`() = runBlocking {
        val bluePack = ProductVariantEntity(
            id = "VAR-BLUE",
            productId = baseProduct.id,
            attributeType = "Color",
            attributeValue = "Blue Pack",
            variantName = "Color: Blue Pack",
            sku = "ARO-CURD-BLU",
            stockQty = 4,
            priceAdjustment = -20.0,
            mrpAdjustment = -20.0
        )
        val goldPack = ProductVariantEntity(
            id = "VAR-GOLD",
            productId = baseProduct.id,
            attributeType = "Color",
            attributeValue = "Gold Pack",
            variantName = "Color: Gold Pack",
            sku = "ARO-CURD-GLD",
            stockQty = 25,
            priceAdjustment = 40.0,
            mrpAdjustment = 50.0
        )
        repo.saveProductVariant(bluePack, adminUser)
        repo.saveProductVariant(goldPack, adminUser)

        // Attempt to order 6 Trays of Blue Pack (only 4 available, even though Gold has 25) -> must fail
        val overOrderResult = repo.confirmOrder(
            shop = testShop,
            staff = staffUser,
            cartItems = listOf(CartItem(product = baseProduct, quantity = 6, unitType = "Tray", variant = bluePack))
        )
        assertTrue(overOrderResult.isFailure)
        assertTrue(overOrderResult.exceptionOrNull()?.message?.contains("Insufficient stock") == true)

        // Valid order: 3 Trays of Blue Pack (540 - 20 = 520/tray) + 2 Trays of Gold Pack (540 + 40 = 580/tray)
        val validCart = listOf(
            CartItem(product = baseProduct, quantity = 3, unitType = "Tray", variant = bluePack),
            CartItem(product = baseProduct, quantity = 2, unitType = "Tray", variant = goldPack)
        )
        val confirmRes = repo.confirmOrder(testShop, staffUser, validCart)
        assertTrue("Expected confirmOrder success, got ${confirmRes.exceptionOrNull()}", confirmRes.isSuccess)

        val savedOrder = confirmRes.getOrThrow()
        assertEquals(3 * 520.0 + 2 * 580.0, savedOrder.totalAmount, 0.01)

        val savedItems = repo.getOrderItems(savedOrder.id)
        assertEquals(2, savedItems.size)
        val blueLine = savedItems.find { it.variantId == "VAR-BLUE" }
        val goldLine = savedItems.find { it.variantId == "VAR-GOLD" }
        assertNotNull(blueLine)
        assertNotNull(goldLine)
        assertEquals("ARO-CURD-BLU", blueLine?.sku)
        assertEquals("Color: Blue Pack", blueLine?.variantName)
        assertEquals("ARO-CURD-GLD", goldLine?.sku)
        assertEquals("Color: Gold Pack", goldLine?.variantName)

        // Check per-variant stock deduction & parent stock synchronization
        assertEquals(1, repo.getVariantById("VAR-BLUE")?.stockQty) // 4 - 3 = 1
        assertEquals(23, repo.getVariantById("VAR-GOLD")?.stockQty) // 25 - 2 = 23
        assertEquals(24, repo.getProductById(baseProduct.id)?.stockQty) // 1 + 23 = 24
    }

    @Test
    fun `viewModel keeps distinct variants of same product as separate cart lines`() {
        val vm = AgencyViewModel(app)
        vm.clearCart()

        val v1 = ProductVariantEntity(
            id = "VAR-VM-1",
            productId = baseProduct.id,
            attributeType = "Size",
            attributeValue = "500ml",
            variantName = "Size: 500ml",
            sku = "ARO-CURD-500",
            stockQty = 10,
            priceAdjustment = 0.0
        )
        val v2 = ProductVariantEntity(
            id = "VAR-VM-2",
            productId = baseProduct.id,
            attributeType = "Size",
            attributeValue = "1000ml",
            variantName = "Size: 1000ml",
            sku = "ARO-CURD-1000",
            stockQty = 10,
            priceAdjustment = 50.0
        )

        vm.addToCart(baseProduct, 2, "Tray", variant = v1)
        vm.addToCart(baseProduct, 3, "Tray", variant = v2)

        assertEquals(2, vm.cartItems.value.size)
        val cartV1 = vm.cartItems.value.find { it.variant?.id == v1.id }
        val cartV2 = vm.cartItems.value.find { it.variant?.id == v2.id }
        assertEquals(2, cartV1?.quantity)
        assertEquals(540.0, cartV1?.effectiveUnitPrice ?: 0.0, 0.01)
        assertEquals(3, cartV2?.quantity)
        assertEquals(590.0, cartV2?.effectiveUnitPrice ?: 0.0, 0.01)

        // Update qty of v1 only
        vm.updateCartItemQuantity(baseProduct.id, 4, "Tray", variantId = v1.id)
        assertEquals(4, vm.cartItems.value.find { it.variant?.id == v1.id }?.quantity)
        assertEquals(3, vm.cartItems.value.find { it.variant?.id == v2.id }?.quantity)

        // Remove v1 only
        vm.removeCartItem(baseProduct.id, "Tray", variantId = v1.id)
        assertEquals(1, vm.cartItems.value.size)
        assertEquals(v2.id, vm.cartItems.value.first().variant?.id)
    }

    @Test
    fun `whatsapp summary and thermal receipt include variant name and sku`() {
        val order = OrderEntity(
            id = "VJ-ORD-TEST-VAR",
            shopId = testShop.id,
            shopName = testShop.name,
            staffId = staffUser.id,
            staffName = staffUser.name,
            totalAmount = 1160.0,
            totalRetailerMargin = 200.0,
            cashReceived = 1160.0,
            idempotencyKey = "KEY-1"
        )
        val orderItems = listOf(
            OrderItemEntity(
                orderId = order.id,
                productId = baseProduct.id,
                productName = baseProduct.name,
                sku = "ARO-CURD-GLD",
                unit = "Tray",
                mrp = 680.0,
                sellingPrice = 580.0,
                quantity = 2,
                lineTotal = 1160.0,
                lineRetailerMargin = 200.0,
                variantId = "VAR-GOLD",
                variantName = "Color: Gold Pack"
            )
        )

        val whatsappMsg = WhatsAppHelper.generateStructuredOrderSummary(order, orderItems, testShop)
        assertTrue(whatsappMsg.contains("Color: Gold Pack"))
        assertTrue(whatsappMsg.contains("ARO-CURD-GLD"))

        val receipt = ThermalReceiptPrinter.formatOrderReceipt(order, orderItems, testShop)
        assertTrue(receipt.receiptText.contains("Color: Gold Pack"))
        assertTrue(receipt.receiptText.contains("ARO-CURD-GLD"))
    }
}
