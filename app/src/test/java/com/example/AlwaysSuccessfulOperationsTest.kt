package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import com.example.data.firestore.BackgroundOutboxSyncWorker
import com.example.data.local.AppDatabase
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.util.OwnerAlertCategory
import com.example.util.OwnerAlertSeverity
import com.example.util.OwnerProfitRiskEngine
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
@Config(sdk = [34])
class AlwaysSuccessfulOperationsTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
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
    fun ownerProfitRiskEngine_detectsLowMargin_pendingHandover_staleBackup_silentShops_andScorecards() {
        val nowMs = 1_763_600_000_000L
        val oneDayMs = 24L * 60L * 60L * 1000L

        val healthyProduct = ProductEntity(
            id = "P-HEALTHY",
            sku = "ARK-FCM-500",
            name = "Arokya Full Cream Milk",
            category = "Arokya Milk",
            unit = "Crate",
            stockQty = 50,
            mrp = 660.0,
            sellingPrice = 620.0,
            purchaseCost = 550.0 // >11% agency margin
        )
        val lossProduct = ProductEntity(
            id = "P-LOSS",
            sku = "ARK-CURD-200",
            name = "Arokya Curd 200g",
            category = "Arokya Curd",
            unit = "Tray",
            stockQty = 20,
            mrp = 360.0,
            sellingPrice = 300.0,
            purchaseCost = 310.0 // negative margin -> CRITICAL
        )
        val lowMarginProduct = ProductEntity(
            id = "P-LOW",
            sku = "ARK-STD-500",
            name = "Arokya Standardized Milk",
            category = "Arokya Milk",
            unit = "Crate",
            stockQty = 30,
            mrp = 600.0,
            sellingPrice = 580.0,
            purchaseCost = 568.0 // ~2.1% margin -> WARNING
        )

        val admin = UserEntity("USR-ADMIN-01", "Vijay", "9826011111", "1234", UserRole.ADMIN, "HQ")
        val staff1 = UserEntity("USR-STAFF-01", "Rajesh Kumar", "9826022222", "1111", UserRole.STAFF, "Line 1: Central Bazaar")
        val staff2 = UserEntity("USR-STAFF-02", "Suresh Murugan", "9826033333", "2222", UserRole.STAFF, "Line 2: North Main Road")

        val activeShop = ShopEntity(
            id = "SHP-ACTIVE",
            name = "Active Dairy",
            ownerName = "Mani",
            phone = "9876543210",
            address = "Main Rd",
            route = "Line 1: Central Bazaar",
            registeredByStaffId = staff1.id,
            registeredByStaffName = staff1.name
        )
        val silentShop = ShopEntity(
            id = "SHP-SILENT",
            name = "Silent Tea Stall",
            ownerName = "Karthik",
            phone = "9876543211",
            address = "Station Rd",
            route = "Line 1: Central Bazaar",
            registeredByStaffId = staff1.id,
            registeredByStaffName = staff1.name
        )

        val orders = listOf(
            OrderEntity("ORD-1", activeShop.id, activeShop.name, staff1.id, staff1.name, "CONFIRMED", 3100.0, 200.0, "CASH", 3100.0, createdAt = nowMs - 2 * 60 * 60 * 1000L, idempotencyKey = "k1"),
            OrderEntity("ORD-OLD-SILENT", silentShop.id, silentShop.name, staff1.id, staff1.name, "CONFIRMED", 1200.0, 80.0, "CASH", 1200.0, createdAt = nowMs - 5 * oneDayMs, idempotencyKey = "k2")
        )
        val orderItems = listOf(
            OrderItemEntity(1, "ORD-1", healthyProduct.id, healthyProduct.name, healthyProduct.sku, "Tray", 660.0, 620.0, 5, 3100.0, 200.0)
        )

        val pendingClosing = DailyClosingEntity(
            id = "CLS-1",
            dateStr = "2026-11-19",
            staffId = staff1.id,
            staffName = staff1.name,
            totalOrders = 1,
            totalExpectedCash = 3100.0,
            actualCountedCash = 2950.0,
            variance = -150.0,
            notes = "Paid van fuel receipt submitted",
            handoverStatus = "PENDING_ADMIN_HANDOVER",
            closedAt = nowMs - 1000L
        )

        val staleBackupTimestamp = nowMs - (30L * 60L * 60L * 1000L) // 30 hours ago

        val snapshot = OwnerProfitRiskEngine.evaluate(
            products = listOf(healthyProduct, lossProduct, lowMarginProduct),
            orders = orders,
            orderItems = orderItems,
            shops = listOf(activeShop, silentShop),
            closings = listOf(pendingClosing),
            users = listOf(admin, staff1, staff2),
            lastBackupTimestampMs = staleBackupTimestamp,
            nowMs = nowMs
        )

        assertEquals(2, snapshot.lowMarginProducts.size)
        assertEquals(1, snapshot.pendingHandoverClosings.size)
        assertEquals(1, snapshot.silentShops.size)
        assertEquals(silentShop.id, snapshot.silentShops.first().id)
        assertTrue(snapshot.isBackupStale)
        assertEquals(30L, snapshot.hoursSinceLastBackup)

        assertTrue(snapshot.alerts.any { it.category == OwnerAlertCategory.MARGIN_PROTECTION && it.severity == OwnerAlertSeverity.CRITICAL })
        assertTrue(snapshot.alerts.any { it.category == OwnerAlertCategory.CASH_HANDOVER && it.severity == OwnerAlertSeverity.CRITICAL })
        assertTrue(snapshot.alerts.any { it.category == OwnerAlertCategory.BACKUP_FRESHNESS })
        assertTrue(snapshot.alerts.any { it.category == OwnerAlertCategory.SILENT_SHOP })

        // Verify 4-line scorecard structure and Line 1 metrics
        assertEquals(4, snapshot.routeScorecards.size)
        val line1Card = snapshot.routeScorecards.first { it.routeKey == "Line 1" }
        assertEquals(staff1.name, line1Card.staffName)
        assertEquals(6.0, line1Card.weeklyCrateVolume, 0.001)
        assertEquals(1, line1Card.silentShopCount)
        assertEquals(100.0, line1Card.cashCollectionPercent, 0.001)
    }

    @Test
    fun dailyClosing_rejectsVarianceWithoutReason_andCompletesTwoStepAdminPinVerification() = runBlocking {
        val staff = UserEntity("USR-STAFF-01", "Rajesh Kumar", "9826022222", "1111", UserRole.STAFF, "Line 1: Central Bazaar")
        val admin = UserEntity("USR-ADMIN-01", "Vijay Sharma", "9826011111", "1234", UserRole.ADMIN, "HQ")

        // 1. Variance >= ₹1 without >= 8-char explanation MUST be rejected
        val invalidClosing = DailyClosingEntity(
            id = "CLS-REJECT",
            dateStr = "2026-11-19",
            staffId = staff.id,
            staffName = staff.name,
            totalOrders = 3,
            totalExpectedCash = 5000.0,
            actualCountedCash = 4800.0,
            variance = -200.0,
            notes = "short" // < 8 chars
        )
        val rejected = repository.recordDailyClosing(invalidClosing, staff)
        assertTrue("Expected variance without valid explanation to fail", rejected.isFailure)

        // 2. Staff submission with valid explanation lands in PENDING_ADMIN_HANDOVER
        val validStaffClosing = invalidClosing.copy(
            id = "CLS-VALID",
            notes = "Paid ₹200 puncture repair bill enclosed"
        )
        val submitted = repository.recordDailyClosing(validStaffClosing, staff)
        assertTrue("Expected staff closing submission to succeed", submitted.isSuccess)
        val savedPending = submitted.getOrNull()!!
        assertEquals("PENDING_ADMIN_HANDOVER", savedPending.handoverStatus)
        assertTrue(savedPending.isLocked)
        assertEquals("", savedPending.verifiedByAdminId)
        assertEquals(0L, savedPending.verifiedAt)

        // 3. Wrong Admin PIN MUST be denied
        val wrongPinResult = repository.verifyDailyClosingHandoverWithPin(
            closingId = savedPending.id,
            admin = admin,
            enteredAdminPin = "9999",
            adminNotes = "Should fail"
        )
        assertTrue("Wrong Admin PIN must fail verification", wrongPinResult.isFailure)

        // 4. Correct Admin PIN transitions to VERIFIED_LOCKED and records verifier audit fields
        val verifiedResult = repository.verifyDailyClosingHandoverWithPin(
            closingId = savedPending.id,
            admin = admin,
            enteredAdminPin = "1234",
            adminNotes = "Fuel receipt verified & cash received"
        )
        assertTrue("Correct Admin PIN should lock handover", verifiedResult.isSuccess)
        val locked = verifiedResult.getOrNull()!!
        assertEquals("VERIFIED_LOCKED", locked.handoverStatus)
        assertTrue(locked.isLocked)
        assertEquals(admin.id, locked.verifiedByAdminId)
        assertEquals(admin.name, locked.verifiedByAdminName)
        assertTrue(locked.verifiedAt > 0L)

        // 5. WhatsApp bilingual handover slip renders status, denominations, and reason cleanly
        val slip = WhatsAppHelper.generateDailyClosingHandoverSummary(locked, staff.route)
        assertTrue(slip.contains("DAILY CASH HANDOVER"))
        assertTrue(slip.contains("VERIFIED & LOCKED"))
        assertTrue(slip.contains("Vijay Sharma"))
        assertTrue(slip.contains("SHORTAGE"))
    }

    @Test
    fun repeatLastOrder_retrievesLatestShopOrder_andSupportsLiveRateStockCheck() = runBlocking {
        val olderOrder = OrderEntity(
            id = "ORD-OLD",
            shopId = "SHP-01",
            shopName = "Sri Murugan Dairy",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh",
            status = "CONFIRMED",
            totalAmount = 600.0,
            totalRetailerMargin = 40.0,
            cashReceived = 600.0,
            createdAt = 1_763_000_000_000L,
            idempotencyKey = "k-old"
        )
        val latestOrder = olderOrder.copy(
            id = "ORD-NEW",
            totalAmount = 1800.0,
            cashReceived = 1800.0,
            createdAt = 1_763_500_000_000L,
            idempotencyKey = "k-new"
        )

        database.orderDao().insertOrder(olderOrder)
        database.orderDao().insertOrder(latestOrder)
        database.orderDao().insertOrderItems(
            listOf(
                OrderItemEntity(0, "ORD-OLD", "P1", "Arokya Milk", "SKU1", "Tray", 640.0, 600.0, 1, 600.0, 40.0),
                OrderItemEntity(0, "ORD-NEW", "P1", "Arokya Milk", "SKU1", "Tray", 640.0, 600.0, 3, 1800.0, 120.0)
            )
        )

        val latestPair = repository.getLatestOrderWithItemsForShop("SHP-01")
        assertNotNull(latestPair)
        assertEquals("ORD-NEW", latestPair!!.first.id)
        assertEquals(1, latestPair.second.size)
        assertEquals(3, latestPair.second.first().quantity)
    }

    @Test
    fun backgroundOutboxSyncWorker_enqueuesWithConnectedNetworkConstraint() {
        val request = BackgroundOutboxSyncWorker.buildConnectedSyncRequest()
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
    }
}
