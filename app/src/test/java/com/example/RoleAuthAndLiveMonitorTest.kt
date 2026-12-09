package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.ui.auth.AuthorizedEmailRecord
import com.example.ui.auth.FirebaseAuthRoleResolver
import com.example.ui.auth.FirebaseAuthenticatedRole
import com.example.ui.screens.AdminLiveMonitorAggregator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RoleAuthAndLiveMonitorTest {

    private lateinit var appContext: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun firebaseAuthRoleResolver_immediatelyFlagsDeactivatedEmployeeAccount() {
        val activeRecord = AuthorizedEmailRecord(
            email = "ravi.driver@agency.com",
            staffId = "USR-STAFF-01",
            displayName = "Ravi Kumar",
            role = UserRole.STAFF,
            route = "North Beat",
            isActive = true
        )
        val activeState = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-ravi",
            email = "ravi.driver@agency.com",
            displayName = "Ravi Kumar",
            persistedRole = UserRole.STAFF,
            persistedUserId = "USR-STAFF-01",
            authorizedEmailRecord = activeRecord,
            cloudDirectoryChecked = true
        )
        assertEquals(FirebaseAuthenticatedRole.EMPLOYEE, activeState.role)
        assertFalse(activeState.isDeactivated)

        val deactivatedRecord = activeRecord.copy(isActive = false)
        val blockedState = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-ravi",
            email = "ravi.driver@agency.com",
            displayName = "Ravi Kumar",
            persistedRole = UserRole.STAFF,
            persistedUserId = "USR-STAFF-01",
            authorizedEmailRecord = deactivatedRecord,
            cloudDirectoryChecked = true
        )
        assertEquals(FirebaseAuthenticatedRole.UNREGISTERED_EMAIL, blockedState.role)
        assertTrue(blockedState.isDeactivated)
        assertEquals("ACCOUNT_DEACTIVATED_BY_ADMIN", blockedState.resolutionSource)
    }

    @Test
    fun repository_toggleEmployeeActiveStatus_blocksAndRestoresLogin_andProtectsAdmin() = runBlocking {
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Agency Admin",
            phone = "9876500001",
            pin = "9999",
            role = UserRole.ADMIN,
            route = "HQ",
            isActive = true,
            email = "admin@agency.com"
        )
        val employee = UserEntity(
            id = "USR-STAFF-10",
            name = "Karthik S",
            phone = "9876500010",
            pin = "4321",
            role = UserRole.STAFF,
            route = "East Route",
            isActive = true,
            email = "karthik@agency.com"
        )
        database.userDao().insertUser(admin)
        database.userDao().insertUser(employee)

        // Active employee can log in
        val initialLogin = repository.authenticateStaff("USR-STAFF-10", "4321")
        assertTrue(initialLogin.isSuccess)

        // Admin cannot be deactivated
        val adminBlockAttempt = repository.toggleEmployeeActiveStatus(admin.id, false, admin)
        assertTrue(adminBlockAttempt.isFailure)

        // Admin blocks employee -> immediately visible in allUsersFlow and blocked on authenticateStaff
        val blockRes = repository.toggleEmployeeActiveStatus(employee.id, false, admin)
        assertTrue(blockRes.isSuccess)
        assertFalse(blockRes.getOrThrow().isActive)

        val allUsers = repository.allUsersFlow.first()
        val storedBlocked = allUsers.first { it.id == employee.id }
        assertFalse(storedBlocked.isActive)

        val blockedLogin = repository.authenticateStaff("USR-STAFF-10", "4321")
        assertTrue(blockedLogin.isFailure)
        assertTrue(
            "Expected ACCESS BLOCKED message, got: ${blockedLogin.exceptionOrNull()?.message}",
            blockedLogin.exceptionOrNull()?.message?.contains("ACCESS BLOCKED", ignoreCase = true) == true
        )

        // Admin re-activates employee -> login succeeds again
        val restoreRes = repository.toggleEmployeeActiveStatus(employee.id, true, admin)
        assertTrue(restoreRes.isSuccess)
        assertTrue(restoreRes.getOrThrow().isActive)

        val restoredLogin = repository.authenticateStaff("USR-STAFF-10", "4321")
        assertTrue(restoredLogin.isSuccess)
    }

    @Test
    fun adminLiveMonitorAggregator_filtersByEmployeeAndDateAcrossAllFourSections() {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val day1Morning = fmt.parse("2026-11-20 08:30")!!.time
        val day1Noon = fmt.parse("2026-11-20 12:15")!!.time
        val day2Morning = fmt.parse("2026-11-21 09:00")!!.time

        val emp1 = UserEntity(
            id = "EMP-01",
            name = "Rajesh Kumar",
            phone = "9826011111",
            pin = "1111",
            role = UserRole.STAFF,
            route = "North Line",
            isActive = true,
            email = "rajesh@agency.com"
        )
        val emp2 = UserEntity(
            id = "EMP-02",
            name = "Suresh Murugan",
            phone = "9826022222",
            pin = "2222",
            role = UserRole.STAFF,
            route = "South Line",
            isActive = true,
            email = "suresh@agency.com"
        )

        val shop1 = ShopEntity(
            id = "SHP-1",
            name = "Sri Amman Mart",
            ownerName = "Velu",
            phone = "9900112233",
            address = "Main Road",
            route = "North Line",
            registeredByStaffId = emp1.id,
            registeredByStaffName = emp1.name
        )
        val shop2 = ShopEntity(
            id = "SHP-2",
            name = "Kaveri Stores",
            ownerName = "Mani",
            phone = "9900445566",
            address = "Temple Street",
            route = "South Line",
            registeredByStaffId = emp2.id,
            registeredByStaffName = emp2.name
        )
        val shop3 = ShopEntity(
            id = "SHP-3",
            name = "Bharathi Supermarket",
            ownerName = "Ramesh",
            phone = "9900778899",
            address = "Bus Stand",
            route = "North Line",
            registeredByStaffId = emp1.id,
            registeredByStaffName = emp1.name
        )

        val order1Paid = OrderEntity(
            id = "ORD-1",
            shopId = shop1.id,
            shopName = shop1.name,
            staffId = emp1.id,
            staffName = emp1.name,
            status = "CONFIRMED",
            totalAmount = 1500.0,
            totalRetailerMargin = 120.0,
            paymentMode = "CASH",
            cashReceived = 1500.0,
            deliveryStatus = "DELIVERED",
            idempotencyKey = "k-1",
            createdAt = day1Morning
        )
        val order2Partial = OrderEntity(
            id = "ORD-2",
            shopId = shop2.id,
            shopName = shop2.name,
            staffId = emp2.id,
            staffName = emp2.name,
            status = "CONFIRMED",
            totalAmount = 2000.0,
            totalRetailerMargin = 180.0,
            paymentMode = "UPI",
            cashReceived = 1200.0,
            deliveryStatus = "DELIVERED",
            idempotencyKey = "k-2",
            createdAt = day1Noon
        )
        val order3OtherDay = OrderEntity(
            id = "ORD-3",
            shopId = shop1.id,
            shopName = shop1.name,
            staffId = emp1.id,
            staffName = emp1.name,
            status = "CONFIRMED",
            totalAmount = 900.0,
            totalRetailerMargin = 80.0,
            paymentMode = "CASH",
            cashReceived = 0.0,
            deliveryStatus = "PENDING",
            idempotencyKey = "k-3",
            createdAt = day2Morning
        )

        val orderItems = listOf(
            OrderItemEntity(
                id = 1L,
                orderId = "ORD-1",
                productId = "PRD-1",
                productName = "Arokya Full Cream Milk 500ml",
                sku = "ARO-FCM-500",
                unit = "Tray",
                mrp = 800.0,
                sellingPrice = 750.0,
                quantity = 2,
                lineTotal = 1500.0,
                lineRetailerMargin = 100.0
            ),
            OrderItemEntity(
                id = 2L,
                orderId = "ORD-2",
                productId = "PRD-2",
                productName = "Arokya Curd 500g",
                sku = "ARO-CURD-500",
                unit = "Tray",
                mrp = 1050.0,
                sellingPrice = 1000.0,
                quantity = 2,
                lineTotal = 2000.0,
                lineRetailerMargin = 100.0
            )
        )

        val closing1 = DailyClosingEntity(
            id = "CLS-1",
            dateStr = "2026-11-20",
            staffId = emp1.id,
            staffName = emp1.name,
            totalOrders = 1,
            totalExpectedCash = 1500.0,
            actualCountedCash = 1500.0,
            variance = 0.0,
            count500 = 2,
            count200 = 2,
            count100 = 1,
            handoverStatus = "PENDING_ADMIN_HANDOVER",
            closedAt = day1Noon
        )
        val closing2 = DailyClosingEntity(
            id = "CLS-2",
            dateStr = "2026-11-20",
            staffId = emp2.id,
            staffName = emp2.name,
            totalOrders = 1,
            totalExpectedCash = 1200.0,
            actualCountedCash = 1200.0,
            variance = 0.0,
            count500 = 2,
            count100 = 2,
            handoverStatus = "VERIFIED_LOCKED",
            closedAt = day1Noon
        )
        val collectionOtherDay = CashCollectionEntity(
            id = "COL-3",
            receiptNumber = "RCP-3",
            shopId = shop1.id,
            shopName = shop1.name,
            route = "North Line",
            staffId = emp1.id,
            staffName = emp1.name,
            amountCollected = 600.0,
            count500 = 1,
            count100 = 1,
            collectionDate = "2026-11-21",
            timestamp = day2Morning
        )

        // Full day snapshot for 2026-11-20 across ALL employees
        val day1All = AdminLiveMonitorAggregator.buildSnapshot(
            orders = listOf(order1Paid, order2Partial, order3OtherDay),
            orderItems = orderItems,
            closings = listOf(closing1, closing2),
            cashCollections = listOf(collectionOtherDay),
            shops = listOf(shop1, shop2, shop3),
            users = listOf(emp1, emp2),
            selectedEmployeeId = AdminLiveMonitorAggregator.FILTER_ALL_EMPLOYEES,
            selectedDateKey = "2026-11-20"
        )

        // 1. Booked Bills check
        assertEquals(2, day1All.bookedBills.size)
        assertEquals(3500.0, day1All.totalBookedAmount, 0.01)
        assertEquals(1, day1All.bookedBills.first { it.order.id == "ORD-1" }.items.size)

        // 2. Closed / Settled Bills check
        val settledOrd1 = day1All.settledBills.first { it.order.id == "ORD-1" }
        val settledOrd2 = day1All.settledBills.first { it.order.id == "ORD-2" }
        assertEquals("PAID", settledOrd1.paidStatus)
        assertEquals(0.0, settledOrd1.balanceAmount, 0.01)
        assertEquals("CASH", settledOrd1.paymentMode)
        assertEquals("PARTIAL", settledOrd2.paidStatus)
        assertEquals(800.0, settledOrd2.balanceAmount, 0.01)
        assertEquals("UPI", settledOrd2.paymentMode)

        // 3. Cash Counting check (denominations + per-employee + grand daily total)
        assertEquals(2700.0, day1All.cashCounting.grandDailyTotal, 0.01)
        assertEquals(1, day1All.cashCounting.totalPendingVerificationCount)
        val emp1Cash = day1All.cashCounting.employeeSummaries.first { it.employeeId == emp1.id }
        assertEquals(1500.0, emp1Cash.totalCashCollected, 0.01)
        assertEquals(2, emp1Cash.count500)
        assertEquals(2, emp1Cash.count200)
        assertEquals(1, emp1Cash.count100)

        // 4. Shop List check (COMPLETED vs PENDING, outstanding balance, visitedByEmployeeName)
        val s1Entry = day1All.shopList.first { it.shop.id == shop1.id }
        val s2Entry = day1All.shopList.first { it.shop.id == shop2.id }
        val s3Entry = day1All.shopList.first { it.shop.id == shop3.id }
        assertEquals("COMPLETED", s1Entry.deliveryStatus)
        assertEquals(900.0, s1Entry.outstandingBalance, 0.01) // unpaid ORD-3 balance
        assertEquals("Rajesh Kumar", s1Entry.visitedByEmployeeName)
        assertEquals("COMPLETED", s2Entry.deliveryStatus)
        assertEquals(800.0, s2Entry.outstandingBalance, 0.01)
        assertEquals("Suresh Murugan", s2Entry.visitedByEmployeeName)
        assertEquals("PENDING", s3Entry.deliveryStatus)
        assertEquals(null, s3Entry.visitedByEmployeeName)

        // Filtered by Employee (EMP-01) and Date (2026-11-20)
        val day1Emp1 = AdminLiveMonitorAggregator.buildSnapshot(
            orders = listOf(order1Paid, order2Partial, order3OtherDay),
            orderItems = orderItems,
            closings = listOf(closing1, closing2),
            cashCollections = listOf(collectionOtherDay),
            shops = listOf(shop1, shop2, shop3),
            users = listOf(emp1, emp2),
            selectedEmployeeId = emp1.id,
            selectedDateKey = "2026-11-20"
        )
        assertEquals(1, day1Emp1.bookedBills.size)
        assertEquals("ORD-1", day1Emp1.bookedBills.first().order.id)
        assertEquals(1500.0, day1Emp1.cashCounting.grandDailyTotal, 0.01)
        assertEquals(1, day1Emp1.cashCounting.employeeSummaries.size)
        assertEquals(2, day1Emp1.shopList.size) // North Line shops only (shop1 + shop3)
    }
}
