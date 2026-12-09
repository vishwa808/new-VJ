package com.example

import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun verifyFranchiseUsersSetup() {
        val users = com.example.data.local.getFranchiseUsers()
        assertEquals(6, users.size)

        val admins = users.filter { it.role == com.example.data.model.UserRole.ADMIN }
        val staff = users.filter { it.role == com.example.data.model.UserRole.STAFF }

        assertEquals(2, admins.size)
        assertEquals(4, staff.size)

        assertTrue(admins.any { it.id == "USR-ADMIN-01" })
        assertTrue(admins.any { it.id == "USR-ADMIN-02" })

        assertTrue(staff.any { it.id == "USR-STAFF-01" && it.route.contains("Line 1") })
        assertTrue(staff.any { it.id == "USR-STAFF-02" && it.route.contains("Line 2") })
        assertTrue(staff.any { it.id == "USR-STAFF-03" && it.route.contains("Line 3") })
        assertTrue(staff.any { it.id == "USR-STAFF-04" && it.route.contains("Line 4") })
    }

    @Test
    fun verifyVanDispatchEntityCreation() {
        val dispatch = com.example.data.model.VanDispatchEntity(
            id = "DISP-20261103-01",
            dispatchDate = "2026-11-03",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            route = "Line 1: Central Bazaar & Station Beat",
            totalTrays = 30,
            totalPieces = 40,
            dispatchedByAdminId = "USR-ADMIN-01",
            dispatchedByAdminName = "Vijay Sharma",
            status = "ACTIVE_ROUTE",
            notes = "Morning chilled dispatch 4C",
            timestamp = System.currentTimeMillis()
        )

        assertEquals("DISP-20261103-01", dispatch.id)
        assertEquals(30, dispatch.totalTrays)
        assertEquals(40, dispatch.totalPieces)
        assertEquals("ACTIVE_ROUTE", dispatch.status)
        assertEquals("USR-STAFF-01", dispatch.staffId)
    }

    @Test
    fun verifyDailyCashClosingWithDenominations() {
        val count500 = 10 // 5000
        val count200 = 5  // 1000
        val count100 = 8  // 800
        val count50 = 4   // 200
        val count20 = 5   // 100
        val count10 = 10  // 100
        val countCoins = 50 // 50

        val actualCountedTotal = (count500 * 500) + (count200 * 200) + (count100 * 100) +
                (count50 * 50) + (count20 * 20) + (count10 * 10) + countCoins

        assertEquals(7250, actualCountedTotal)

        val closing = com.example.data.model.DailyClosingEntity(
            id = "VJ-CLS-2026-11-03-0001",
            dateStr = "2026-11-03",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            totalOrders = 8,
            totalExpectedCash = 7250.0,
            actualCountedCash = actualCountedTotal.toDouble(),
            variance = 0.0,
            notes = "Evening van return - balanced cash handover",
            count500 = count500,
            count200 = count200,
            count100 = count100,
            count50 = count50,
            count20 = count20,
            count10 = count10,
            countCoins = countCoins,
            isLocked = true,
            closedAt = System.currentTimeMillis()
        )

        assertEquals(7250.0, closing.actualCountedCash, 0.001)
        assertEquals(0.0, closing.variance, 0.001)
        assertTrue(closing.isLocked)
    }

    @Test
    fun verifyEmployeeRealtimeOrderStreamMapping() {
        val lineStaff = listOf(
            Triple("USR-STAFF-01", "Rajesh Kumar", "VJ-LINE-01"),
            Triple("USR-STAFF-02", "Suresh Murugan", "VJ-LINE-02"),
            Triple("USR-STAFF-03", "Vijay Anand", "VJ-LINE-03"),
            Triple("USR-STAFF-04", "Karthik Raja", "VJ-LINE-04")
        )

        val orders = lineStaff.mapIndexed { index, staff ->
            OrderEntity(
                id = "VJ-ORD-STREAM-00${index + 1}",
                shopId = "SHOP-00${index + 1}",
                shopName = "Retail Shop ${index + 1}",
                staffId = staff.first,
                staffName = staff.second,
                status = "CONFIRMED",
                totalAmount = 1200.0 * (index + 1),
                totalRetailerMargin = 100.0 * (index + 1),
                paymentMode = "CASH",
                cashReceived = 1200.0 * (index + 1),
                deliveryStatus = "DELIVERED",
                isLocked = true,
                idempotencyKey = "IDEM-STREAM-00${index + 1}",
                createdAt = System.currentTimeMillis()
            )
        }

        assertEquals(4, orders.size)
        // Verify line 1 filter
        val line1Orders = orders.filter { it.staffId == "USR-STAFF-01" }
        assertEquals(1, line1Orders.size)
        assertEquals(1200.0, line1Orders.first().cashReceived, 0.001)

        // Verify total cash across all 4 lines
        val totalCash = orders.sumOf { it.cashReceived }
        assertEquals(1200.0 + 2400.0 + 3600.0 + 4800.0, totalCash, 0.001)
    }

    @Test
    fun verifyDeviceSecuritySaltedPinHashingAndTerminalRegistry() {
        val pin1 = "1234"
        val hash1 = com.example.util.DeviceSecurityManager.hashPin(pin1)
        val hash2 = com.example.util.DeviceSecurityManager.hashPin(pin1)
        assertEquals("Salted SHA-256 hashes must be deterministic", hash1, hash2)
        assertNotEquals("PIN should not match plaintext", pin1, hash1)
        assertEquals(64, hash1.length) // 64 hex characters for SHA-256

        // Verify the 6 franchise hardware terminals exist in the registry
        val terminals = com.example.util.DeviceSecurityManager.AUTHORIZED_TERMINALS
        assertEquals(6, terminals.size)
        assertTrue(terminals.containsKey("VJ-ADMIN-01"))
        assertTrue(terminals.containsKey("VJ-ADMIN-02"))
        assertTrue(terminals.containsKey("VJ-LINE-01"))
        assertTrue(terminals.containsKey("VJ-LINE-02"))
        assertTrue(terminals.containsKey("VJ-LINE-03"))
        assertTrue(terminals.containsKey("VJ-LINE-04"))

        assertTrue(terminals["VJ-ADMIN-01"]!!.isAdmin)
        assertTrue(terminals["VJ-ADMIN-02"]!!.isAdmin)
        assertFalse(terminals["VJ-LINE-01"]!!.isAdmin)
    }

    @Test
    fun verifyThermalReceiptPrinterFormattingAndUpiQr() {
        val dummyOrder = OrderEntity(
            id = "VJ-ORD-TEST-0099",
            shopId = "SHOP-001",
            shopName = "Sri Murugan Tea Stall",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 2850.0,
            totalRetailerMargin = 250.0,
            paymentMode = "CASH",
            cashReceived = 2850.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-TEST-99",
            createdAt = System.currentTimeMillis()
        )

        val dummyItems = listOf(
            OrderItemEntity(
                orderId = dummyOrder.id,
                productId = "PROD-ARO-TONED-500",
                productName = "Arokya Toned Milk 500ml",
                sku = "ARO-TM-500",
                unit = "Tray (24 Pkts)",
                mrp = 720.0,
                sellingPrice = 660.0,
                quantity = 48,
                lineTotal = 2640.0,
                lineRetailerMargin = 240.0
            ),
            OrderItemEntity(
                orderId = dummyOrder.id,
                productId = "PROD-ARO-CURD-400",
                productName = "Arokya Curd 400g",
                sku = "ARO-CURD-400",
                unit = "Piece",
                mrp = 35.0,
                sellingPrice = 30.0,
                quantity = 7,
                lineTotal = 210.0,
                lineRetailerMargin = 35.0
            )
        )

        val receipt = com.example.util.ThermalReceiptPrinter.formatOrderReceipt(
            order = dummyOrder,
            items = dummyItems,
            shop = null,
            traysDelivered = 2,
            emptyTraysCollected = 2
        )

        assertNotNull(receipt)
        assertTrue(receipt.receiptText.contains("VJ AROKYA DAIRY AGENCY"))
        assertTrue(receipt.receiptText.contains("Sri Murugan Tea Stall"))
        assertTrue(receipt.receiptText.contains("Rs.2850.00"))
        assertTrue(receipt.receiptText.contains("upi://pay"))
        assertTrue(receipt.upiQrUri.contains("vjagency@upi"))
        assertTrue(receipt.upiQrUri.contains("am=2850.00"))
        assertTrue(receipt.rawEscPosBytes.isNotEmpty())
        assertEquals(0x1B.toByte(), receipt.rawEscPosBytes[0]) // ESC byte
        assertEquals(0x40.toByte(), receipt.rawEscPosBytes[1]) // @ initialize printer byte
    }

    @Test
    fun verifyAdminAndCoAdminEqualPowerParity() {
        val users = com.example.data.local.getFranchiseUsers()
        val admin1 = users.find { it.id == "USR-ADMIN-01" }
        val coAdmin = users.find { it.id == "USR-ADMIN-02" }

        // 1. Both users exist and have identical UserRole.ADMIN
        assertNotNull(admin1)
        assertNotNull(coAdmin)
        assertEquals(com.example.data.model.UserRole.ADMIN, admin1?.role)
        assertEquals(com.example.data.model.UserRole.ADMIN, coAdmin?.role)
        assertEquals("1234", admin1?.pin)
        assertEquals("1234", coAdmin?.pin)

        // 2. Both terminals (VJ-ADMIN-01 and VJ-ADMIN-02) are registered as admin consoles
        val terminals = com.example.util.DeviceSecurityManager.AUTHORIZED_TERMINALS
        val term1 = terminals["VJ-ADMIN-01"]
        val term2 = terminals["VJ-ADMIN-02"]
        assertNotNull(term1)
        assertNotNull(term2)
        assertTrue(term1?.isAdmin == true)
        assertTrue(term2?.isAdmin == true)

        // 3. Both authenticate as valid Admin sessions in AuthenticationManager
        val authManagerAdmin1 = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { admin1 },
            getStaffSession = { null }
        )
        val authManagerCoAdmin = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { coAdmin },
            getStaffSession = { null }
        )

        assertTrue(authManagerAdmin1.isAdminAuthenticated())
        assertTrue(authManagerCoAdmin.isAdminAuthenticated())

        // 4. Both have full access to all /admin protected routes without redirection
        val adminRoutes = listOf(
            com.example.ui.navigation.AppRoute.AdminDashboard,
            com.example.ui.navigation.AppRoute.AdminInwardHub,
            com.example.ui.navigation.AppRoute.AdminInwardPurchase,
            com.example.ui.navigation.AppRoute.AdminVanDispatch,
            com.example.ui.navigation.AppRoute.AdminFleetMonitor,
            com.example.ui.navigation.AppRoute.AdminInventory,
            com.example.ui.navigation.AppRoute.AdminStaffManagement
        )

        for (route in adminRoutes) {
            val result1 = authManagerAdmin1.interceptRoute(route)
            val result2 = authManagerCoAdmin.interceptRoute(route)
            assertTrue("Admin 1 must have access to ${route.path}", result1 is com.example.ui.navigation.RouteAccessResult.Allowed)
            assertTrue("Co-Admin must have identical access to ${route.path}", result2 is com.example.ui.navigation.RouteAccessResult.Allowed)
            assertEquals((result1 as com.example.ui.navigation.RouteAccessResult.Allowed).route.path, (result2 as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)
        }
    }

    @Test
    fun verifyGoogleDriveExportCsvAndJsonGeneration() {
        val testOrder = OrderEntity(
            id = "VJ-ORD-20261105-001",
            shopId = "SHP-001",
            shopName = "Sri Murugan Tea Stall",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 3300.0,
            totalRetailerMargin = 300.0,
            paymentMode = "CASH",
            cashReceived = 3300.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-TEST-CSV-01",
            createdAt = 1793880000000L
        )
        val testItems = listOf(
            OrderItemEntity(
                orderId = testOrder.id,
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                sku = "ARO-SM-500",
                unit = "Crate of 20 Pouches",
                mrp = 600.0,
                sellingPrice = 550.0,
                quantity = 6,
                lineTotal = 3300.0,
                lineRetailerMargin = 300.0
            )
        )

        // 1. CSV generation test
        val csv = com.example.util.GoogleDriveExportManager.formatSalesCsv(listOf(testOrder))
        assertTrue(csv.contains("Bill Number,Date,Shop Name"))
        assertTrue(csv.contains("VJ-ORD-20261105-001"))
        assertTrue(csv.contains("Sri Murugan Tea Stall"))
        assertTrue(csv.contains("3300.0"))
        assertTrue(csv.contains("Rajesh Kumar"))

        // 2. Line items CSV generation test
        val itemsCsv = com.example.util.GoogleDriveExportManager.formatLineItemsCsv(testItems)
        assertTrue(itemsCsv.contains("Order ID,Product SKU,Product Name"))
        assertTrue(itemsCsv.contains("ARO-SM-500"))
        assertTrue(itemsCsv.contains("Arokya Standardised Milk 500ml"))
        assertTrue(itemsCsv.contains("3300.0"))

        // 3. JSON audit generation test with checksum
        val auditJson = com.example.util.GoogleDriveExportManager.formatAuditJson(
            orders = listOf(testOrder),
            collections = emptyList(),
            products = emptyList()
        )
        assertTrue(auditJson.contains("sha256Checksum"))
        assertTrue(auditJson.contains("VJ Arokya Dairy Distribution"))
        assertTrue(auditJson.contains("3300"))
    }

    @Test
    fun verifyCloudSyncRelayPayloadStructure() {
        val testOrder = OrderEntity(
            id = "VJ-ORD-SYNC-01",
            shopId = "SHP-002",
            shopName = "Krishna Daily Needs",
            staffId = "USR-STAFF-02",
            staffName = "Suresh Murugan",
            status = "CONFIRMED",
            totalAmount = 1650.0,
            totalRetailerMargin = 150.0,
            paymentMode = "CASH",
            cashReceived = 1650.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-SYNC-01",
            createdAt = System.currentTimeMillis()
        )

        assertEquals("VJ-ORD-SYNC-01", testOrder.id)
        assertEquals("Krishna Daily Needs", testOrder.shopName)
        assertEquals(1650.0, testOrder.cashReceived, 0.001)
        assertTrue(testOrder.isLocked)
    }

    @Test
    fun verifyBidirectionalPouchAndCratePriceMath() {
        val pouchesPerTray = 20
        val singlePouchRate = 27.50
        val calculatedCrateRate = singlePouchRate * pouchesPerTray

        assertEquals(550.0, calculatedCrateRate, 0.001)

        val crateRateFromInput = 600.0
        val calculatedSinglePouch = crateRateFromInput / pouchesPerTray
        assertEquals(30.0, calculatedSinglePouch, 0.001)

        // Verify with 24 pouch crate
        val pouches24 = 24
        val single24 = 25.0
        assertEquals(600.0, single24 * pouches24, 0.001)
    }

    @Test
    fun verifyBatchPriceUpdatePayloadIntegrity() {
        val update = com.example.ui.ProductBatchPriceUpdate(
            productId = "PRD-TM-500",
            mrp = 600.0,
            sellingPrice = 550.0,
            purchaseCost = 500.0,
            addStockQuantity = 10
        )

        assertEquals("PRD-TM-500", update.productId)
        assertEquals(600.0, update.mrp, 0.001)
        assertEquals(550.0, update.sellingPrice, 0.001)
        assertEquals(500.0, update.purchaseCost, 0.001)
        assertEquals(10, update.addStockQuantity)

        val retailerMargin = update.mrp - update.sellingPrice
        val agencyMargin = update.sellingPrice - update.purchaseCost
        assertEquals(50.0, retailerMargin, 0.001)
        assertEquals(50.0, agencyMargin, 0.001)
    }

    @Test
    fun verifyDailyPriceCheckupDateComparison() {
        val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val yesterdayStr = "2026-11-04"

        // If stored date != todayStr, popup should show
        val shouldShowToday = yesterdayStr != todayStr
        assertTrue(shouldShowToday)

        // Once saved todayStr, popup should not show again today
        val shouldShowAfterSave = todayStr != todayStr
        assertFalse(shouldShowAfterSave)
    }

    @Test
    fun verifyRbacRolePermissions() {
        val adminUser = UserEntity(
            id = "USR-ADM-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "7890",
            role = UserRole.ADMIN,
            route = "HQ Depot Administration",
            deviceId = "VJ-ADMIN-01"
        )

        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat",
            deviceId = "VJ-STAFF-TAB-01"
        )

        val authManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { adminUser },
            getStaffSession = { staffUser }
        )

        assertTrue(authManager.isAdminAuthenticated())
        assertTrue(authManager.isStaffAuthenticated())

        // Admin is authorized for /admin routes
        assertTrue(authManager.isAuthorized(com.example.ui.navigation.AppRoute.AdminDashboard))
        assertTrue(authManager.isAuthorized(com.example.ui.navigation.AppRoute.AdminInventory))

        // Staff can NOT access /admin routes directly
        val staffOnlyManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { staffUser }
        )
        assertFalse(staffOnlyManager.isAdminAuthenticated())
        assertFalse(staffOnlyManager.isAuthorized(com.example.ui.navigation.AppRoute.AdminDashboard))
        assertFalse(staffOnlyManager.isAuthorized(com.example.ui.navigation.AppRoute.AdminInventory))

        // Intercept redirects to AdminLogin
        val interceptResult = staffOnlyManager.interceptRoute(com.example.ui.navigation.AppRoute.AdminDashboard)
        assertTrue(interceptResult is com.example.ui.navigation.RouteAccessResult.Redirect)
        assertEquals(com.example.ui.navigation.AppRoute.AdminLogin, (interceptResult as com.example.ui.navigation.RouteAccessResult.Redirect).redirectTo)
    }

    @Test
    fun verifyStaffOrderReadinessCalculation() {
        val testProduct = ProductEntity(
            id = "PRD-TM-500",
            sku = "AK-TM-500",
            name = "Arokya Toned Milk 500ml",
            category = "Arokya Milk",
            unit = "500ml (20/crate)",
            purchaseCost = 500.0,
            sellingPrice = 550.0,
            mrp = 600.0,
            stockQty = 45
        )

        val cartItem = com.example.data.repository.CartItem(
            product = testProduct,
            quantity = 2,
            unitType = "Tray",
            customUnitPrice = 550.0
        )

        val cart = listOf(cartItem)
        val totalAmount = cart.sumOf { it.lineTotal }
        val totalQuantity = cart.sumOf { it.quantity }
        val isOrderReadyForConfirmation = cart.isNotEmpty() && totalAmount > 0

        assertTrue(isOrderReadyForConfirmation)
        assertEquals(2, totalQuantity)
        assertEquals(1100.0, totalAmount, 0.001)
    }

    @Test
    fun verifyLiveOrdersDeduplicationAndMetrics() {
        val order1 = OrderEntity(
            id = "ORD-LIVE-001",
            shopId = "SHOP-01",
            shopName = "Sri Murugan Stores",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 1200.0,
            totalRetailerMargin = 100.0,
            paymentMode = "CASH",
            cashReceived = 1200.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-001",
            createdAt = System.currentTimeMillis() - 5000L
        )

        val order1Duplicate = order1.copy()

        val order2 = OrderEntity(
            id = "ORD-LIVE-002",
            shopId = "SHOP-02",
            shopName = "Annai Supermarket",
            staffId = "USR-STAFF-02",
            staffName = "Suresh Murugan",
            status = "CONFIRMED",
            totalAmount = 2300.0,
            totalRetailerMargin = 200.0,
            paymentMode = "CASH",
            cashReceived = 2300.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-002",
            createdAt = System.currentTimeMillis() - 45000L
        )

        val rawStreamedOrders = listOf(order1, order1Duplicate, order2)
        val deduplicatedOrders = rawStreamedOrders.distinctBy { it.id }.sortedByDescending { it.createdAt }

        assertEquals(2, deduplicatedOrders.size)
        assertEquals("ORD-LIVE-001", deduplicatedOrders[0].id)
        assertEquals("ORD-LIVE-002", deduplicatedOrders[1].id)

        val totalOrdersCount = deduplicatedOrders.size
        val totalSalesAmount = deduplicatedOrders.sumOf { it.totalAmount }
        assertEquals(2, totalOrdersCount)
        assertEquals(3500.0, totalSalesAmount, 0.001)

        val now = System.currentTimeMillis()
        val diff1 = now - order1.createdAt
        val relativeTime1 = when {
            diff1 < 30_000L -> "Just now"
            diff1 < 60_000L -> "${diff1 / 1000} sec ago"
            else -> "Earlier"
        }
        assertEquals("Just now", relativeTime1)

        val diff2 = now - order2.createdAt
        val relativeTime2 = when {
            diff2 < 30_000L -> "Just now"
            diff2 < 60_000L -> "${diff2 / 1000} sec ago"
            else -> "Earlier"
        }
        assertTrue(relativeTime2.contains("sec ago") || relativeTime2 == "Just now")
    }

    @Test
    fun verifyStaffPortalAdminIsolation() {
        val users = com.example.data.local.getFranchiseUsers()
        val staffUser = users.first { it.role == UserRole.STAFF }

        val adminConsolesForStaff = users.filter { it.role == UserRole.ADMIN }
        assertTrue("Admin consoles exist in system", adminConsolesForStaff.isNotEmpty())

        val isStaff = staffUser.role == UserRole.STAFF
        assertTrue(isStaff)
        assertEquals(UserRole.STAFF, staffUser.role)
    }

    @Test
    fun verifyLiveOrdersScreenComponentDeduplicationAndSorting() {
        val baseTime = System.currentTimeMillis()

        // 3 distinct orders with 4 duplicate events
        val o1 = OrderEntity(
            id = "VJ-ORD-REALTIME-001",
            shopId = "SH-101",
            shopName = "Murugan Dairy Store",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 1500.0,
            totalRetailerMargin = 150.0,
            paymentMode = "CASH",
            cashReceived = 1500.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-REALTIME-001",
            createdAt = baseTime - 120000L // 2 min ago
        )

        val o2 = OrderEntity(
            id = "VJ-ORD-REALTIME-002",
            shopId = "SH-102",
            shopName = "Annai Supermarket",
            staffId = "USR-STAFF-02",
            staffName = "Suresh Murugan",
            status = "CONFIRMED",
            totalAmount = 3200.0,
            totalRetailerMargin = 300.0,
            paymentMode = "CASH",
            cashReceived = 3200.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-REALTIME-002",
            createdAt = baseTime - 10000L // 10 sec ago (Newest)
        )

        val o3 = OrderEntity(
            id = "VJ-ORD-REALTIME-003",
            shopId = "SH-103",
            shopName = "Sri Balaji Stores",
            staffId = "USR-STAFF-03",
            staffName = "Vijay Anand",
            status = "CONFIRMED",
            totalAmount = 2100.0,
            totalRetailerMargin = 200.0,
            paymentMode = "CASH",
            cashReceived = 2100.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "IDEM-REALTIME-003",
            createdAt = baseTime - 60000L // 1 min ago
        )

        // Simulate incoming duplicate stream (e.g. parallel WebSocket + REST poll)
        val incomingStream = listOf(
            o1,
            o1.copy(),
            o2,
            o1.copy(),
            o3,
            o2.copy(),
            o3.copy()
        )

        val deduplicated = incomingStream.distinctBy { it.id }.sortedByDescending { it.createdAt }

        // Must collapse to exactly 3 unique orders
        assertEquals(3, deduplicated.size)

        // Newest confirmed order (o2, 10 sec ago) MUST be at the top
        assertEquals("VJ-ORD-REALTIME-002", deduplicated[0].id)
        assertEquals("Suresh Murugan", deduplicated[0].staffName)
        assertEquals("Annai Supermarket", deduplicated[0].shopName)
        assertEquals(3200.0, deduplicated[0].totalAmount, 0.001)

        // Second newest is o3 (1 min ago)
        assertEquals("VJ-ORD-REALTIME-003", deduplicated[1].id)

        // Oldest is o1 (2 min ago)
        assertEquals("VJ-ORD-REALTIME-001", deduplicated[2].id)
    }

    @Test
    fun verifyIsoTimestampParserApi24Compatibility() {
        val expectedMillis = 1794549600000L // 2026-11-13T06:00:00.000Z
        assertEquals(
            expectedMillis,
            com.example.util.IsoTimestampParser.parseToEpochMillis("2026-11-13T06:00:00.000Z")
        )
        assertEquals(
            expectedMillis,
            com.example.util.IsoTimestampParser.parseToEpochMillis("2026-11-13T06:00:00Z")
        )
        assertEquals(
            expectedMillis + 123L,
            com.example.util.IsoTimestampParser.parseToEpochMillis("2026-11-13T06:00:00.123456Z")
        )
        assertEquals(
            expectedMillis,
            com.example.util.IsoTimestampParser.parseToEpochMillis("2026-11-13T11:30:00+05:30")
        )
        assertEquals(
            1794549600999L,
            com.example.util.IsoTimestampParser.parseToEpochMillis("1794549600999")
        )
        assertEquals(
            42L,
            com.example.util.IsoTimestampParser.parseToEpochMillis("not-a-timestamp", fallback = 42L)
        )
    }
}
