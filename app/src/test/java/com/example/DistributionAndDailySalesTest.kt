package com.example

import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.service.DistributionLocationTracker
import com.example.util.DailyRouteSalesCalculator
import com.google.android.gms.location.Priority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DistributionAndDailySalesTest {

    @Test
    fun balancedLocationRequest_enforcesBalancedPowerAccuracyAndBatteryThrottling() {
        val request = DistributionLocationTracker.createBalancedTravelLocationRequest()

        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, request.priority)
        assertEquals(DistributionLocationTracker.UPDATE_INTERVAL_MS, request.intervalMillis)
        assertEquals(DistributionLocationTracker.MIN_UPDATE_INTERVAL_MS, request.minUpdateIntervalMillis)
        assertEquals(DistributionLocationTracker.MAX_UPDATE_DELAY_MS, request.maxUpdateDelayMillis)
        assertEquals(DistributionLocationTracker.MIN_DISPLACEMENT_METERS, request.minUpdateDistanceMeters, 0.001f)
        assertFalse(request.isWaitForAccurateLocation)
    }

    @Test
    fun travelDistanceCalculator_filtersStationaryJitterAndMeasuresRealMovement() {
        // Tiny 5m drift -> filtered to 0.0 km
        val jitterKm = DistributionLocationTracker.computeFilteredTravelDeltaKm(
            startLat = 13.082700,
            startLng = 80.270700,
            endLat = 13.082730,
            endLng = 80.270720
        )
        assertEquals(0.0, jitterKm, 0.0001)

        // ~1.11 km movement northward (~0.01 deg latitude)
        val travelKm = DistributionLocationTracker.computeFilteredTravelDeltaKm(
            startLat = 13.0827,
            startLng = 80.2707,
            endLat = 13.0927,
            endLng = 80.2707
        )
        assertTrue("Expected ~1.11 km travel distance, got $travelKm", travelKm in 1.05..1.18)
    }

    @Test
    fun dailyRouteSalesCalculator_strictlyIsolatesLoggedInRouteAndAggregatesLast7Days() {
        val anchorCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 19, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = anchorCal.timeInMillis
        val oneDayMs = 24L * 60L * 60L * 1000L

        val line1Staff = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Line 1: Central Bazaar"
        )
        val adminUser = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ"
        )

        val shopLine1 = ShopEntity(
            id = "SHP-L1",
            name = "Central Dairy",
            ownerName = "Kumar",
            phone = "9000000001",
            address = "Main Rd",
            route = "Line 1: Central Bazaar & Station Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )
        val shopLine2 = ShopEntity(
            id = "SHP-L2",
            name = "North Bakery",
            ownerName = "Suresh",
            phone = "9000000002",
            address = "North Rd",
            route = "Line 2: North Main Road Beat",
            registeredByStaffId = "USR-STAFF-02",
            registeredByStaffName = "Suresh Murugan"
        )

        val orders = listOf(
            // Today - Line 1 (included)
            OrderEntity("ORD-TODAY-L1", "SHP-L1", "Central Dairy", "USR-STAFF-01", "Rajesh", "CONFIRMED", 3600.0, 240.0, "CASH", 3600.0, createdAt = nowMs, idempotencyKey = "k1"),
            // 2 days ago - Line 1 (included)
            OrderEntity("ORD-2D-L1", "SHP-L1", "Central Dairy", "USR-STAFF-01", "Rajesh", "CONFIRMED", 1500.0, 100.0, "CASH", 1500.0, createdAt = nowMs - 2 * oneDayMs, idempotencyKey = "k2"),
            // Today - Line 2 (MUST BE EXCLUDED for Line 1 staff!)
            OrderEntity("ORD-TODAY-L2", "SHP-L2", "North Bakery", "USR-STAFF-02", "Suresh", "CONFIRMED", 9000.0, 500.0, "CASH", 9000.0, createdAt = nowMs, idempotencyKey = "k3"),
            // 8 days ago - Line 1 (outside 7-day window -> MUST BE EXCLUDED!)
            OrderEntity("ORD-OLD-L1", "SHP-L1", "Central Dairy", "USR-STAFF-01", "Rajesh", "CONFIRMED", 4000.0, 200.0, "CASH", 4000.0, createdAt = nowMs - 8 * oneDayMs, idempotencyKey = "k4")
        )

        val items = listOf(
            // 6 Trays = 6.0 crates
            OrderItemEntity(1, "ORD-TODAY-L1", "P1", "Arokya Full Cream", "SKU1", "Tray", 640.0, 600.0, 6, 3600.0, 240.0),
            // 2 Trays + 10 Pieces (= 2.5 crates, 12 units)
            OrderItemEntity(2, "ORD-2D-L1", "P1", "Arokya Full Cream", "SKU1", "Tray", 640.0, 600.0, 2, 1200.0, 80.0),
            OrderItemEntity(3, "ORD-2D-L1", "P2", "Arokya Curd", "SKU2", "Piece", 32.0, 30.0, 10, 300.0, 20.0),
            // Line 2 massive order (should never leak into Line 1 summary)
            OrderItemEntity(4, "ORD-TODAY-L2", "P1", "Arokya Full Cream", "SKU1", "Tray", 640.0, 600.0, 15, 9000.0, 500.0),
            // Old order item
            OrderItemEntity(5, "ORD-OLD-L1", "P1", "Arokya Full Cream", "SKU1", "Tray", 640.0, 600.0, 7, 4000.0, 200.0)
        )

        val staffSummary = DailyRouteSalesCalculator.computeLast7Days(
            orders = orders,
            orderItems = items,
            shops = listOf(shopLine1, shopLine2),
            currentUser = line1Staff,
            nowMs = nowMs
        )

        assertTrue(staffSummary.isRouteLocked)
        assertEquals(7, staffSummary.days.size)
        assertEquals(2, staffSummary.total7DayOrders)
        assertEquals(5100.0, staffSummary.total7DayRevenue, 0.001)
        assertEquals(8.5, staffSummary.total7DayCrateVolume, 0.001) // 6.0 + 2.5
        assertEquals(18, staffSummary.total7DayUnits) // 6 + 2 + 10
        assertEquals("Today", staffSummary.peakDay?.shortDayLabel)
        assertEquals(6.0, staffSummary.days.last().crateEquivalentVolume, 0.001)
        assertEquals(2.5, staffSummary.days[4].crateEquivalentVolume, 0.001) // 2 days ago

        // Admin viewing All Lines sees both Line 1 + Line 2 within the 7-day window (excludes 8-day-old order)
        val adminAllSummary = DailyRouteSalesCalculator.computeLast7Days(
            orders = orders,
            orderItems = items,
            shops = listOf(shopLine1, shopLine2),
            currentUser = adminUser,
            adminSelectedRoute = "All Lines",
            nowMs = nowMs
        )
        assertFalse(adminAllSummary.isRouteLocked)
        assertEquals(3, adminAllSummary.total7DayOrders)
        assertEquals(14100.0, adminAllSummary.total7DayRevenue, 0.001)
        assertEquals(23.5, adminAllSummary.total7DayCrateVolume, 0.001)

        // Admin filtering strictly to Line 2 sees only Line 2's 15 crates
        val adminLine2Summary = DailyRouteSalesCalculator.computeLast7Days(
            orders = orders,
            orderItems = items,
            shops = listOf(shopLine1, shopLine2),
            currentUser = adminUser,
            adminSelectedRoute = "Line 2",
            nowMs = nowMs
        )
        assertEquals(1, adminLine2Summary.total7DayOrders)
        assertEquals(15.0, adminLine2Summary.total7DayCrateVolume, 0.001)

        // Empty route yields 7 zeroed days and null peakDay
        val emptySummary = DailyRouteSalesCalculator.computeLast7Days(
            orders = emptyList(),
            orderItems = emptyList(),
            shops = listOf(shopLine1),
            currentUser = line1Staff,
            nowMs = nowMs
        )
        assertEquals(7, emptySummary.days.size)
        assertEquals(0, emptySummary.total7DayOrders)
        assertNull(emptySummary.peakDay)
    }
}
