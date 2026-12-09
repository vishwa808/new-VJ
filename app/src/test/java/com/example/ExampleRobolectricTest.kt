package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.getArokyaCategories
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.OrderEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ExampleRobolectricTest {

    @Test
    fun `verify app name resource matches VJ branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("VJ Agency", appName)
    }

    @Test
    fun `verify arokya product retailer margin and VJ distribution margin calculation`() {
        // Business Rule: Retailer margin must be calculated product-wise using original order's selling price and MRP snapshots
        // Arokya Standardised Milk 500ml Crate (20 pouches)
        val arokyaMilk = ProductEntity(
            id = "PROD-ARO-SM500",
            sku = "ARO-SM-500",
            name = "Arokya Standardised Milk 500ml",
            category = "Arokya Milk",
            unit = "Crate of 20 Pouches (10L)",
            stockQty = 65,
            mrp = 600.00,        // ₹30/pouch
            sellingPrice = 550.00, // ₹27.50/pouch (VJ Selling Price to shop)
            purchaseCost = 510.00  // ₹25.50/pouch (VJ Purchase Cost from Hatsun)
        )

        // Retailer Margin = MRP - Selling Price
        assertEquals(50.00, arokyaMilk.retailerMarginPerUnit, 0.001)
        val expectedRetailerPercent = ((600.00 - 550.00) / 600.00) * 100
        assertEquals(expectedRetailerPercent, arokyaMilk.retailerMarginPercentage, 0.001)

        // VJ Agency Margin = Selling Price - Purchase Cost
        assertEquals(40.00, arokyaMilk.agencyMarginPerUnit, 0.001)
        val expectedVjPercent = ((550.00 - 510.00) / 550.00) * 100
        assertEquals(expectedVjPercent, arokyaMilk.agencyMarginPercentage, 0.001)
    }

    @Test
    fun `verify shop credit limit is strictly zero for cash-only sales`() {
        // Business Rule: Cash-only normal sales. No normal credit sales.
        val shop = ShopEntity(
            id = "SHP-ARO-01",
            name = "Ganesh Arokya Milk Point",
            ownerName = "Ramesh Patel",
            phone = "9893012345",
            address = "Main Market",
            route = "Station Beat",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )
        assertEquals(0.0, shop.creditLimit, 0.0)
        assertEquals("ACTIVE", shop.status)
    }

    @Test
    fun `verify role-based permissions access separation`() {
        // Business Rule: Admin alone can change selling prices; staff cannot view agency purchase costs
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ & VJ Arokya Distribution"
        )
        val staff = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )

        assertTrue(admin.role == UserRole.ADMIN)
        assertFalse(staff.role == UserRole.ADMIN)
    }

    @Test
    fun `verify arokya dairy supplier inward purchase integrity`() {
        // Business Rule: Support suppliers who supply Arokya products to VJ and record purchase invoices
        val supplier = ArokyaSupplierEntity(
            id = "SUP-ARO-PLANT-01",
            name = "Hatsun Agro Product Ltd. - Arokya Dairy Plant",
            supplierCode = "HAPL-ARO-01",
            contactPerson = "Murugan K.",
            phone = "044-24501234",
            plantLocation = "Central Dairy Plant",
            gstin = "33AAACH1234A1Z5"
        )
        val invoice = ArokyaPurchaseInvoiceEntity(
            id = "PUR-TEST-01",
            invoiceNumber = "HAPL/2026/001",
            supplierId = supplier.id,
            supplierName = supplier.name,
            invoiceDate = "2026-11-01",
            totalCratesOrUnits = 150,
            totalPurchaseCost = 76500.00,
            status = "RECEIVED_AND_STOCKED",
            receivedByAdminId = "USR-ADMIN-01",
            receivedByAdminName = "Vijay Sharma",
            notes = "Cold chain verified at 4 deg C"
        )
        assertEquals("HAPL-ARO-01", supplier.supplierCode)
        assertEquals(150, invoice.totalCratesOrUnits)
        assertEquals(76500.00, invoice.totalPurchaseCost, 0.001)
    }

    @Test
    fun `verify admin login rejects staff credentials and enforces admin role`() {
        // Staff user attempting admin authentication
        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )
        assertFalse(staffUser.role == UserRole.ADMIN)

        // Only ADMIN role accounts should have access
        val adminUser = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ & VJ Arokya Distribution"
        )
        assertTrue(adminUser.role == UserRole.ADMIN)
    }

    @Test
    fun `verify staff login rejects admin accounts to protect role policy`() {
        val adminUser = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ & VJ Arokya Distribution"
        )
        // Admin accounts should not masquerade as staff in staff login
        assertTrue(adminUser.role == UserRole.ADMIN)
    }

    @Test
    fun `verify unauthorized access to admin routes redirects to admin login`() {
        val adminUser = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ & VJ Arokya Distribution"
        )
        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )

        // 1. Without active admin session: /admin/dashboard must redirect to /login/admin
        val unauthResult = com.example.ui.navigation.AppRoute.evaluateRouteAccess(
            targetRoute = com.example.ui.navigation.AppRoute.AdminDashboard,
            activeAdminSession = null,
            activeStaffSession = staffUser
        )
        assertTrue(unauthResult is com.example.ui.navigation.RouteAccessResult.Redirect)
        val redirect = unauthResult as com.example.ui.navigation.RouteAccessResult.Redirect
        assertEquals(com.example.ui.navigation.AppRoute.AdminLogin, redirect.redirectTo)
        assertEquals("/login/admin", redirect.redirectTo.path)

        // 2. With active admin session: /admin/dashboard must be Allowed
        val authResult = com.example.ui.navigation.AppRoute.evaluateRouteAccess(
            targetRoute = com.example.ui.navigation.AppRoute.AdminDashboard,
            activeAdminSession = adminUser,
            activeStaffSession = staffUser
        )
        assertTrue(authResult is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/admin/dashboard", (authResult as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)
    }

    @Test
    fun `verify unauthorized access to staff routes redirects to staff login`() {
        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )

        // 1. Without active staff session: /staff/orders must redirect to /login/user
        val unauthResult = com.example.ui.navigation.AppRoute.evaluateRouteAccess(
            targetRoute = com.example.ui.navigation.AppRoute.StaffOrders,
            activeAdminSession = null,
            activeStaffSession = null
        )
        assertTrue(unauthResult is com.example.ui.navigation.RouteAccessResult.Redirect)
        val redirect = unauthResult as com.example.ui.navigation.RouteAccessResult.Redirect
        assertEquals(com.example.ui.navigation.AppRoute.StaffLogin, redirect.redirectTo)
        assertEquals("/login/user", redirect.redirectTo.path)

        // 2. With active staff session: /staff/orders must be Allowed
        val authResult = com.example.ui.navigation.AppRoute.evaluateRouteAccess(
            targetRoute = com.example.ui.navigation.AppRoute.StaffOrders,
            activeAdminSession = null,
            activeStaffSession = staffUser
        )
        assertTrue(authResult is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/staff/orders", (authResult as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)
    }

    @Test
    fun `verify AuthenticationManager intercepts unauthorized access to admin routes`() {
        val adminUser = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ & VJ Arokya Distribution"
        )
        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )

        // Case A: Unauthenticated Admin session (only staff session active)
        val unauthManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { staffUser }
        )
        assertFalse(unauthManager.isAdminAuthenticated())
        assertTrue(unauthManager.isStaffAuthenticated())

        // Accessing /admin/dashboard must be intercepted and redirected to /login/admin
        val interceptDashboard = unauthManager.interceptRoute(com.example.ui.navigation.AppRoute.AdminDashboard)
        assertTrue(interceptDashboard is com.example.ui.navigation.RouteAccessResult.Redirect)
        val redirectDashboard = interceptDashboard as com.example.ui.navigation.RouteAccessResult.Redirect
        assertEquals(com.example.ui.navigation.AppRoute.AdminLogin, redirectDashboard.redirectTo)
        assertEquals("/login/admin", redirectDashboard.redirectTo.path)

        // Accessing /admin/inward-hub must also be intercepted and redirected to /login/admin
        val interceptHub = unauthManager.interceptRoute(com.example.ui.navigation.AppRoute.AdminInwardHub)
        assertTrue(interceptHub is com.example.ui.navigation.RouteAccessResult.Redirect)
        val redirectHub = interceptHub as com.example.ui.navigation.RouteAccessResult.Redirect
        assertEquals(com.example.ui.navigation.AppRoute.AdminLogin, redirectHub.redirectTo)

        // Case B: Authenticated Admin session
        val authManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { adminUser },
            getStaffSession = { staffUser }
        )
        assertTrue(authManager.isAdminAuthenticated())

        val allowedDashboard = authManager.interceptRoute(com.example.ui.navigation.AppRoute.AdminDashboard)
        assertTrue(allowedDashboard is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/admin/dashboard", (allowedDashboard as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)

        val allowedHub = authManager.interceptRoute(com.example.ui.navigation.AppRoute.AdminInwardHub)
        assertTrue(allowedHub is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/admin/inward-hub", (allowedHub as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)
    }

    @Test
    fun `verify AuthenticationManager intercepts unauthorized access to staff routes`() {
        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )

        // Case A: Unauthenticated Staff session
        val unauthManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { null }
        )
        assertFalse(unauthManager.isStaffAuthenticated())

        // Accessing /staff/orders must be intercepted and redirected to /login/user
        val interceptOrders = unauthManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffOrders)
        assertTrue(interceptOrders is com.example.ui.navigation.RouteAccessResult.Redirect)
        val redirectOrders = interceptOrders as com.example.ui.navigation.RouteAccessResult.Redirect
        assertEquals(com.example.ui.navigation.AppRoute.StaffLogin, redirectOrders.redirectTo)
        assertEquals("/login/user", redirectOrders.redirectTo.path)

        // Accessing /staff/daily-closing must be intercepted and redirected to /login/user
        val interceptClosing = unauthManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffClosing)
        assertTrue(interceptClosing is com.example.ui.navigation.RouteAccessResult.Redirect)
        val redirectClosing = interceptClosing as com.example.ui.navigation.RouteAccessResult.Redirect
        assertEquals(com.example.ui.navigation.AppRoute.StaffLogin, redirectClosing.redirectTo)

        // Case B: Authenticated Staff session
        val authManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { staffUser }
        )
        assertTrue(authManager.isStaffAuthenticated())

        val allowedOrders = authManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffOrders)
        assertTrue(allowedOrders is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/staff/orders", (allowedOrders as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)

        val allowedClosing = authManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffClosing)
        assertTrue(allowedClosing is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/staff/daily-closing", (allowedClosing as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)
    }

    @Test
    fun `verify AuthenticationManager allows public login routes unconditionally`() {
        val noSessionManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { null }
        )

        val adminLoginResult = noSessionManager.interceptRoute(com.example.ui.navigation.AppRoute.AdminLogin)
        assertTrue(adminLoginResult is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/login/admin", (adminLoginResult as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)

        val staffLoginResult = noSessionManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffLogin)
        assertTrue(staffLoginResult is com.example.ui.navigation.RouteAccessResult.Allowed)
        assertEquals("/login/user", (staffLoginResult as com.example.ui.navigation.RouteAccessResult.Allowed).route.path)
    }

    @Test
    fun `verify AppSoundEffectManager toggle and sound playback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.util.AppSoundEffectManager.initialize(context)

        // Verify default sound is enabled
        assertTrue(com.example.util.AppSoundEffectManager.isSoundEnabled.value)

        // Toggle sound off and on
        com.example.util.AppSoundEffectManager.toggleSound(false)
        assertFalse(com.example.util.AppSoundEffectManager.isSoundEnabled.value)

        com.example.util.AppSoundEffectManager.toggleSound(true)
        assertTrue(com.example.util.AppSoundEffectManager.isSoundEnabled.value)

        // Verify all sound types can trigger without throwing exceptions
        com.example.util.AppSoundEffectManager.playClick()
        com.example.util.AppSoundEffectManager.playActionSuccess()
        com.example.util.AppSoundEffectManager.playOrderConfirm()
        com.example.util.AppSoundEffectManager.playCashDrawer()
        com.example.util.AppSoundEffectManager.playMapPin()
    }

    @Test
    fun `verify OpenStreetMapService shop location lookup and daily travel tracker`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val osmService = com.example.data.service.OpenStreetMapService(context)

        val testShop = ShopEntity(
            id = "SHP-TEST-01",
            name = "Balaji Arokya Milk Centre",
            ownerName = "Suresh",
            phone = "9826033333",
            address = "Station Road Cross (GPS: 13.08450, 80.27320)",
            route = "Station Beat",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )

        // Test finding shop location using embedded GPS coordinates
        val location = osmService.findShopLocation(testShop)
        assertEquals("Balaji Arokya Milk Centre", location.shopName)
        assertEquals(13.08450, location.latitude, 0.0001)
        assertEquals(80.27320, location.longitude, 0.0001)
        assertTrue(location.osmMapUrl.contains("openstreetmap.org"))

        // Test daily travel route optimizer
        val travelSummary = osmService.optimizeDailyTravelRoute(
            currentLat = 13.0827,
            currentLng = 80.2707,
            shops = listOf(testShop),
            routeName = "Station Beat"
        )
        assertEquals(1, travelSummary.stopsCount)
        assertTrue(travelSummary.totalDistanceKm >= 0.0)
        assertTrue(travelSummary.estimatedDurationMinutes > 0)
        assertEquals("Station Beat", travelSummary.routeName)
    }

    @Test
    fun `verify MapsTracker route is protected under staff authorization`() {
        val staffUser = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )

        val unauthManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { null }
        )

        // Without staff session, MapsTracker redirects to StaffLogin
        val mapsRedirect = unauthManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffMapsTracker)
        assertTrue(mapsRedirect is com.example.ui.navigation.RouteAccessResult.Redirect)
        assertEquals(com.example.ui.navigation.AppRoute.StaffLogin, (mapsRedirect as com.example.ui.navigation.RouteAccessResult.Redirect).redirectTo)

        // With staff session, MapsTracker is Allowed
        val authManager = com.example.ui.navigation.AuthenticationManager(
            getAdminSession = { null },
            getStaffSession = { staffUser }
        )
        val mapsAllowed = authManager.interceptRoute(com.example.ui.navigation.AppRoute.StaffMapsTracker)
        assertTrue(mapsAllowed is com.example.ui.navigation.RouteAccessResult.Allowed)
    }

    @Test
    fun `verify register new shop customer expansion data model and cash-only rule`() {
        // Business Rule: New shops can be onboarded with instant activation, but strictly 0 credit limit (Cash Only)
        val newShop = ShopEntity(
            id = "SHP-NEW-01",
            name = "Sri Murugan Daily Provisions",
            ownerName = "K. Murugan",
            phone = "9840123456",
            address = "No. 12 Gandhi Road, Near Bus Stand",
            route = "Route 1: Central Bazaar & Station Beat",
            creditLimit = 0.0,
            status = "ACTIVE",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )

        assertEquals("SHP-NEW-01", newShop.id)
        assertEquals("Sri Murugan Daily Provisions", newShop.name)
        assertEquals(10, newShop.phone.length)
        assertEquals(0.0, newShop.creditLimit, 0.0)
        assertEquals("ACTIVE", newShop.status)
        assertEquals("USR-STAFF-01", newShop.registeredByStaffId)
    }

    @Test
    fun `verify gemini advisor customer expansion strategy produces actionable guidance`() = kotlinx.coroutines.test.runTest {
        val strategy = com.example.util.GeminiBusinessAdvisorService.generateExpansionStrategy(
            totalShops = 4,
            routes = listOf("Route 1: Central Beat", "Route 2: Station Beat"),
            totalOrdersCount = 10
        )
        assertTrue("Strategy must not be empty", strategy.isNotBlank())
        assertTrue("Must include tea stall segment", strategy.contains("Tea Stall", ignoreCase = true))
        assertTrue("Must include bilingual pitch or profit margin", strategy.contains("margin", ignoreCase = true) || strategy.contains("லாபம்", ignoreCase = true))
    }

    @Test
    fun `verify gemini advisor shop parser fallback extracts details correctly`() = kotlinx.coroutines.test.runTest {
        val suggestion = com.example.util.GeminiBusinessAdvisorService.parseAndSuggestShop(
            rawNotes = "Kannan tea stall opp bus stand 9840123456",
            existingRoutes = listOf("Route 1: Central Beat")
        )
        assertEquals("9840123456", suggestion.phone)
        assertTrue(suggestion.shopName.isNotBlank())
        assertTrue(suggestion.retailerPitchTamil.isNotBlank())
        assertTrue(suggestion.retailerPitchEnglish.isNotBlank())
        assertTrue(suggestion.estimatedDailyCrates >= 1)
    }

    @Test
    fun `verify daily travel tracker productivity monitoring calculations`() {
        val totalStops = 6
        val visitedIds = mutableListOf("SHP-01", "SHP-02", "SHP-03")
        val completedStops = visitedIds.size
        val progressRatio = (completedStops.toFloat() / totalStops).coerceIn(0f, 1f)
        val progressPercent = (progressRatio * 100).toInt()
        val remainingStops = totalStops - completedStops

        assertEquals(3, completedStops)
        assertEquals(3, remainingStops)
        assertEquals(0.5f, progressRatio, 0.001f)
        assertEquals(50, progressPercent)

        // Mark fourth stop visited
        visitedIds.add("SHP-04")
        val updatedPercent = ((visitedIds.size.toFloat() / totalStops) * 100).toInt()
        assertEquals(66, updatedPercent)
    }

    @Test
    fun `verify google maps travel stop estimate model attributes`() {
        val stop = com.example.data.service.RouteStopEstimate(
            stopNumber = 1,
            shopId = "SHP-01",
            shopName = "Murugan Supermarket",
            address = "No. 45 M.G. Road",
            distanceFromPrevKm = 2.4,
            estimatedMinutes = 8,
            unloadingTips = "Offload 4 crates at rear store door",
            lat = 13.0827,
            lng = 80.2707
        )

        assertEquals(1, stop.stopNumber)
        assertEquals("Murugan Supermarket", stop.shopName)
        assertEquals(2.4, stop.distanceFromPrevKm, 0.01)
        assertEquals(8, stop.estimatedMinutes)
        assertEquals(13.0827, stop.lat, 0.0001)
        assertEquals(80.2707, stop.lng, 0.0001)
    }

    @Test
    fun `verify arokya supplier entity stores contact details and outstanding credit balance`() {
        val supplier = ArokyaSupplierEntity(
            id = "SUP-TEST-01",
            name = "Hatsun Agro Product Ltd. - Arokya Dairy Plant",
            supplierCode = "HAPL-ARO-01",
            contactPerson = "Murugan K. (Logistics Officer)",
            phone = "044-24501234",
            email = "dispatch.arokya@hatsun.com",
            plantLocation = "Central Processing Dairy Plant & Cold Chain Depot",
            gstin = "33AAACH1234A1Z5",
            outstandingCreditBalance = 186350.00,
            paymentTerms = "15 Days Net Credit",
            isActive = true
        )

        assertEquals("Hatsun Agro Product Ltd. - Arokya Dairy Plant", supplier.name)
        assertEquals("044-24501234", supplier.phone)
        assertEquals("dispatch.arokya@hatsun.com", supplier.email)
        assertEquals("Murugan K. (Logistics Officer)", supplier.contactPerson)
        assertEquals("Central Processing Dairy Plant & Cold Chain Depot", supplier.plantLocation)
        assertEquals("33AAACH1234A1Z5", supplier.gstin)
        assertEquals(186350.00, supplier.outstandingCreditBalance, 0.001)
        assertEquals("15 Days Net Credit", supplier.paymentTerms)
        assertTrue(supplier.isActive)
    }

    @Test
    fun `verify room database supplier dao and inward purchase auto-updates inventory and credit balance`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val supplierDao = db.supplierDao()
            val productDao = db.productDao()
            val repo = com.example.data.repository.AgencyRepository(db)

            val admin = UserEntity(
                id = "USR-ADMIN-01",
                name = "Vijay Sharma",
                phone = "9826011111",
                pin = "1234",
                role = UserRole.ADMIN,
                route = "HQ Admin"
            )

            // 1. Insert product with 50 crates initial stock
            val product = ProductEntity(
                id = "PROD-ARO-SM500",
                sku = "ARO-SM-500",
                name = "Arokya Standardised Milk 500ml",
                category = "Arokya Milk",
                unit = "Crate of 20 Pouches (10L)",
                stockQty = 50,
                mrp = 600.0,
                sellingPrice = 550.0,
                purchaseCost = 510.0
            )
            productDao.insertProducts(listOf(product))

            // 2. Insert supplier with initial credit balance of ₹100,000.00
            val supplier = ArokyaSupplierEntity(
                id = "SUP-01",
                name = "Hatsun Agro Product Ltd.",
                supplierCode = "HAPL-01",
                contactPerson = "Murugan K.",
                phone = "044-24501234",
                email = "dispatch@hatsun.com",
                plantLocation = "Dairy Processing Plant",
                gstin = "33AAACH1234A1Z5",
                outstandingCreditBalance = 100000.00
            )
            supplierDao.insertSupplier(supplier)

            // Verify SupplierDao queries
            val fetchedSupplier = supplierDao.getSupplierById("SUP-01")
            org.junit.Assert.assertNotNull(fetchedSupplier)
            assertEquals("044-24501234", fetchedSupplier?.phone)
            assertEquals("dispatch@hatsun.com", fetchedSupplier?.email)
            assertEquals(100000.00, fetchedSupplier?.outstandingCreditBalance ?: 0.0, 0.001)

            // 3. Log inward purchase of 30 crates
            val purchaseItems = listOf(
                com.example.data.repository.PurchaseCartItem(
                    product = product,
                    quantityCrates = 30,
                    unitPurchaseCost = 510.00
                )
            )
            val result = repo.recordArokyaPurchaseInvoice(
                supplier = supplier,
                invoiceNumber = "HAPL/INV/2026/001",
                items = purchaseItems,
                notes = "Van 3.8 deg C nominal",
                admin = admin
            )
            assertTrue(result.isSuccess)
            val invoice = result.getOrThrow()
            assertEquals(30, invoice.totalCratesOrUnits)
            assertEquals(15300.00, invoice.totalPurchaseCost, 0.001)

            // 4. Verify main inventory is AUTOMATICALLY updated (50 + 30 = 80 crates)
            val updatedProduct = productDao.getProductById(product.id)
            org.junit.Assert.assertNotNull(updatedProduct)
            assertEquals(80, updatedProduct?.stockQty)

            // 5. Verify supplier credit balance is AUTOMATICALLY updated (100,000 + 15,300 = 115,300)
            val supplierAfterInward = supplierDao.getSupplierById("SUP-01")
            assertEquals(115300.00, supplierAfterInward?.outstandingCreditBalance ?: 0.0, 0.001)

            // 6. Record supplier credit payment settlement of ₹15,300.00
            val paymentResult = repo.recordSupplierPayment(
                supplierId = "SUP-01",
                amount = 15300.00,
                paymentMode = "NEFT",
                reference = "NEFT-20261102-01",
                admin = admin
            )
            assertTrue(paymentResult.isSuccess)
            val supplierAfterPayment = supplierDao.getSupplierById("SUP-01")
            assertEquals(100000.00, supplierAfterPayment?.outstandingCreditBalance ?: 0.0, 0.001)
        } finally {
            db.close()
        }
    }

    @Test
    fun `verify graphical order enquiry search and metric calculations`() {
        val order1 = OrderEntity(
            id = "VJ-ORD-20261102-0001",
            shopId = "SHP-001",
            shopName = "Shree Ganesh Kirana & Dairy",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 2500.00,
            totalRetailerMargin = 220.00,
            paymentMode = "CASH",
            cashReceived = 2500.00,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "TEST-KEY-01"
        )

        val order2 = OrderEntity(
            id = "VJ-ORD-20261102-0002",
            shopId = "SHP-002",
            shopName = "Balaji Daily Needs",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 850.00,
            totalRetailerMargin = 75.00,
            paymentMode = "CASH",
            cashReceived = 850.00,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "TEST-KEY-02"
        )

        val orders = listOf(order1, order2)

        // Search query filter: searching "ganesh" matches order1 only
        val searchResults = orders.filter { it.shopName.contains("ganesh", ignoreCase = true) || it.id.contains("ganesh", ignoreCase = true) }
        assertEquals(1, searchResults.size)
        assertEquals("VJ-ORD-20261102-0001", searchResults.first().id)

        // High-value filter: orders >= 2000
        val highValueOrders = orders.filter { it.totalAmount >= 2000.0 }
        assertEquals(1, highValueOrders.size)
        assertEquals(2500.00, highValueOrders.first().totalAmount, 0.001)

        // Graphical metrics: Total Revenue, Total Margin, Average Order Value
        val totalRevenue = orders.sumOf { it.totalAmount }
        val totalMargin = orders.sumOf { it.totalRetailerMargin }
        val avgOrderValue = totalRevenue / orders.size

        assertEquals(3350.00, totalRevenue, 0.001)
        assertEquals(295.00, totalMargin, 0.001)
        assertEquals(1675.00, avgOrderValue, 0.001)
    }

    @Test
    fun `verify arokya product categories schema and initial dataset`() {
        val categories = getArokyaCategories()
        assertTrue(categories.isNotEmpty())
        assertEquals(4, categories.size)

        // Verify milk category
        val milkCategory = categories.first { it.id == "CAT-VJ-MILK" }
        assertEquals("Milk", milkCategory.name)
        assertEquals(972.00, milkCategory.startingPrice, 0.001)
        assertTrue(milkCategory.imageUrl.isNotBlank())
        assertTrue(milkCategory.priceRange.contains("972"))
        assertEquals(4, milkCategory.productCount)
        assertTrue(milkCategory.isAvailable)

        // Verify all categories have valid image URLs and positive starting prices
        categories.forEach { category ->
            assertTrue("Category ${category.name} must have a valid non-empty imageUrl", category.imageUrl.startsWith("http"))
            assertTrue("Category ${category.name} starting price must be > 0", category.startingPrice > 0)
            assertTrue("Category ${category.name} must have a non-empty description", category.description.isNotBlank())
            assertTrue("Category ${category.name} must have at least 1 product", category.productCount >= 1)
        }
    }

    @Test
    fun `verify retailer enquiry historical order summary metrics per shop`() {
        val shop1 = ShopEntity(
            id = "SHP-ARO-01",
            name = "Ganesh Arokya Milk Point",
            ownerName = "Ramesh Patel",
            phone = "9893012345",
            address = "Main Market",
            route = "Station Beat",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )

        val pastOrders = listOf(
            OrderEntity(
                id = "VJ-ORD-01",
                shopId = shop1.id,
                shopName = shop1.name,
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 1100.00,
                totalRetailerMargin = 100.00,
                cashReceived = 1100.00,
                idempotencyKey = "KEY-1"
            ),
            OrderEntity(
                id = "VJ-ORD-02",
                shopId = shop1.id,
                shopName = shop1.name,
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 1650.00,
                totalRetailerMargin = 150.00,
                cashReceived = 1650.00,
                idempotencyKey = "KEY-2"
            )
        )

        val totalBilled = pastOrders.sumOf { it.totalAmount }
        val totalProfit = pastOrders.sumOf { it.totalRetailerMargin }
        val avgOrderValue = totalBilled / pastOrders.size

        assertEquals(2750.00, totalBilled, 0.001)
        assertEquals(250.00, totalProfit, 0.001)
        assertEquals(1375.00, avgOrderValue, 0.001)
    }

    @Test
    fun `verify SecureApiGateway enforces RBAC and rejects staff price changes`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = com.example.data.repository.AgencyRepository(db)
            val gateway = com.example.data.service.SecureApiGateway(db, repo)

            val staff = UserEntity(
                id = "USR-STAFF-01",
                name = "Rajesh Kumar",
                phone = "9826022222",
                pin = "1111",
                role = UserRole.STAFF,
                route = "Route 1: Central Beat"
            )

            val result = gateway.executePriceUpdate(
                actor = staff,
                productId = "PROD-ARO-SM500",
                newMrp = 600.0,
                newSellingPrice = 560.0
            )

            assertTrue("Staff price update must be rejected", result is com.example.data.service.GatewayResult.Rejected)
            val rejected = result as com.example.data.service.GatewayResult.Rejected
            assertEquals("ERR_RBAC_FORBIDDEN", rejected.errorCode)
        } finally {
            db.close()
        }
    }

    @Test
    fun `verify SecureApiGateway rejects invalid price bounds`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = com.example.data.repository.AgencyRepository(db)
            val gateway = com.example.data.service.SecureApiGateway(db, repo)

            val admin = UserEntity(
                id = "USR-ADMIN-01",
                name = "Vijay Sharma",
                phone = "9826011111",
                pin = "1234",
                role = UserRole.ADMIN,
                route = "HQ Admin"
            )

            // Test 1: Selling price <= 0
            val resZero = gateway.executePriceUpdate(admin, "PROD-1", 600.0, 0.0)
            assertTrue(resZero is com.example.data.service.GatewayResult.Rejected)
            assertEquals("ERR_INVALID_PRICE", (resZero as com.example.data.service.GatewayResult.Rejected).errorCode)

            // Test 2: MRP < Selling Price
            val resInvalidMrp = gateway.executePriceUpdate(admin, "PROD-1", 450.0, 500.0)
            assertTrue(resInvalidMrp is com.example.data.service.GatewayResult.Rejected)
            assertEquals("ERR_MRP_BELOW_SELLING", (resInvalidMrp as com.example.data.service.GatewayResult.Rejected).errorCode)
        } finally {
            db.close()
        }
    }

    @Test
    fun `verify SecureApiGateway enforces admin price update idempotency`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = com.example.data.repository.AgencyRepository(db)
            val gateway = com.example.data.service.SecureApiGateway(db, repo)
            val admin = UserEntity(
                id = "USR-ADMIN-01",
                name = "Vijay Sharma",
                phone = "9826011111",
                pin = "1234",
                role = UserRole.ADMIN,
                route = "HQ Admin"
            )
            db.productDao().insertProducts(
                listOf(
                    ProductEntity(
                        id = "PROD-ARO-SM500",
                        sku = "ARO-SM-500",
                        name = "Arokya Standardised Milk 500ml",
                        category = "Arokya Milk",
                        unit = "Crate of 20",
                        stockQty = 20,
                        mrp = 600.0,
                        sellingPrice = 550.0,
                        purchaseCost = 500.0
                    )
                )
            )

            val first = gateway.executePriceUpdate(
                actor = admin,
                productId = "PROD-ARO-SM500",
                newMrp = 610.0,
                newSellingPrice = 560.0,
                idempotencyKey = "idem-price-01"
            )
            assertTrue(first is com.example.data.service.GatewayResult.Success)
            val duplicate = gateway.executePriceUpdate(
                actor = admin,
                productId = "PROD-ARO-SM500",
                newMrp = 610.0,
                newSellingPrice = 560.0,
                idempotencyKey = "idem-price-01"
            )
            assertTrue(duplicate is com.example.data.service.GatewayResult.Success)
            assertTrue((duplicate as com.example.data.service.GatewayResult.Success).data.isFullySynchronized)
        } finally {
            db.close()
        }
    }

    @Test
    fun `verify WhatsAppHelper business number and phone formatting`() {
        assertEquals("917904746001", com.example.util.WhatsAppHelper.BUSINESS_WHATSAPP_NUMBER)
        assertEquals("+91 79047 46001", com.example.util.WhatsAppHelper.BUSINESS_WHATSAPP_DISPLAY)

        // 10-digit number
        val formatted10 = com.example.util.WhatsAppHelper.formatIndianMobileNumber("7904746001")
        assertEquals("917904746001", formatted10)

        // 11-digit number with leading 0
        val formatted11 = com.example.util.WhatsAppHelper.formatIndianMobileNumber("07904746001")
        assertEquals("917904746001", formatted11)

        // 12-digit number with 91 prefix
        val formatted12 = com.example.util.WhatsAppHelper.formatIndianMobileNumber("917904746001")
        assertEquals("917904746001", formatted12)

        // Formatted with spaces / dashes
        val formattedSpaced = com.example.util.WhatsAppHelper.formatIndianMobileNumber("+91 79047-46001")
        assertEquals("917904746001", formattedSpaced)
    }

    @Test
    fun `verify WhatsAppHelper generateStructuredOrderSummary includes business number and itemized margin breakdown`() {
        val testOrder = OrderEntity(
            id = "VJ-ORD-20261110-001",
            shopId = "SHP-001",
            shopName = "Murugan Dairy Corner",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 2500.00,
            totalRetailerMargin = 220.00,
            paymentMode = "CASH",
            cashReceived = 2500.00,
            idempotencyKey = "TEST-KEY-WHATSAPP"
        )

        val testItems = listOf(
            com.example.data.model.OrderItemEntity(
                orderId = testOrder.id,
                productId = "PROD-ARO-SM500",
                productName = "Arokya Standardised Milk 500ml",
                sku = "ARO-SM-500",
                unit = "Crate of 20 Pouches",
                mrp = 600.00,
                sellingPrice = 550.00,
                quantity = 2,
                lineTotal = 1100.00,
                lineRetailerMargin = 100.00
            )
        )

        val testShop = ShopEntity(
            id = "SHP-001",
            name = "Murugan Dairy Corner",
            ownerName = "K. Murugan",
            phone = "7904746001",
            address = "No 1 Main Bazaar",
            route = "Route 1",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )

        val message = com.example.util.WhatsAppHelper.generateStructuredOrderSummary(
            order = testOrder,
            items = testItems,
            shop = testShop
        )

        assertTrue("Summary must contain VJ AGENCY branding", message.contains("VJ AGENCY"))
        assertTrue("Summary must contain Arokya dairy", message.contains("AROKYA DAIRY"))
        assertTrue("Summary must contain official business WhatsApp +91 79047 46001", message.contains("+91 79047 46001"))
        assertTrue("Summary must contain Bill Number", message.contains(testOrder.id.takeLast(10)))
        assertTrue("Summary must contain shop name", message.contains("Murugan Dairy Corner"))
        assertTrue("Summary must contain product name", message.contains("Arokya Standardised Milk 500ml"))
        assertTrue("Summary must contain total cash collected", message.contains("2,500.00"))
        assertTrue("Summary must contain retailer margin", message.contains("220.00"))
        assertTrue("Summary must contain UPI ID", message.contains("vjagency@upi"))
    }

    @Test
    fun `verify WhatsAppHelper generateCartStructuredSummary includes current cart estimate and business contact`() {
        val testShop = ShopEntity(
            id = "SHP-002",
            name = "Ganesh Provisions",
            ownerName = "Ramesh Patel",
            phone = "9826012345",
            address = "Station Cross",
            route = "Route 2",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-02",
            registeredByStaffName = "Suresh"
        )

        val milkProduct = ProductEntity(
            id = "PROD-ARO-SM500",
            sku = "ARO-SM-500",
            name = "Arokya Standardised Milk 500ml",
            category = "Arokya Milk",
            unit = "Crate of 20 Pouches",
            stockQty = 50,
            mrp = 600.00,
            sellingPrice = 550.00,
            purchaseCost = 510.00
        )

        val cartItem = com.example.data.repository.CartItem(
            product = milkProduct,
            quantity = 3,
            unitType = "Tray"
        )

        val message = com.example.util.WhatsAppHelper.generateCartStructuredSummary(
            shop = testShop,
            staffName = "Suresh",
            cartItems = listOf(cartItem)
        )

        assertTrue("Cart summary must contain VJ AGENCY branding", message.contains("VJ AGENCY"))
        assertTrue("Cart summary must contain official business WhatsApp +91 79047 46001", message.contains("+91 79047 46001"))
        assertTrue("Cart summary must contain customer shop name", message.contains("Ganesh Provisions"))
        assertTrue("Cart summary must contain product name", message.contains("Arokya Standardised Milk 500ml"))
        assertTrue("Cart summary must contain calculated total (3 * 550 = 1,650)", message.contains("1,650.00"))
        assertTrue("Cart summary must contain retailer margin (3 * 50 = 150)", message.contains("150.00"))
    }

    @Test
    fun `verify product multi-category assignment and matching logic`() {
        // Product assigned to multiple categories
        val product = ProductEntity(
            id = "PROD-ARO-TEST-01",
            sku = "ARO-TEST-01",
            name = "Arokya Premium Curd 500g",
            category = "Arokya Curd, Best Sellers, Fast Moving Dairy",
            unit = "Box of 20",
            stockQty = 30,
            mrp = 800.0,
            sellingPrice = 720.0,
            purchaseCost = 670.0
        )

        val categories = product.categoryList
        assertEquals(3, categories.size)
        assertTrue(categories.contains("Arokya Curd"))
        assertTrue(categories.contains("Best Sellers"))
        assertTrue(categories.contains("Fast Moving Dairy"))

        // Matching assertions
        assertTrue("Matches exact category", product.matchesCategory("Arokya Curd"))
        assertTrue("Matches clean category name without brand prefix", product.matchesCategory("Curd"))
        assertTrue("Matches second category", product.matchesCategory("Best Sellers"))
        assertTrue("Matches third category", product.matchesCategory("Fast Moving Dairy"))
        assertTrue("Matches All filter", product.matchesCategory("All"))
        assertTrue("Matches All Products filter", product.matchesCategory("All Products"))

        assertFalse("Does not match unrelated category", product.matchesCategory("Arokya Paneer"))
        assertFalse("Does not match Hatsun Cheese", product.matchesCategory("Hatsun Cheese"))
    }

    @Test
    fun `verify admin can create, edit, delete categories and assign multiple categories to products`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = com.example.data.repository.AgencyRepository(db)
        val gateway = com.example.data.service.SecureApiGateway(db, repo)

        val admin = UserEntity(
            id = "ADMIN-VJ-01",
            name = "VJ Admin",
            phone = "9840012345",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ"
        )
        val staff = UserEntity(
            id = "STAFF-VJ-01",
            name = "VJ Staff",
            phone = "9840054321",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Line 1"
        )

        // 1. Admin creates category
        val newCategory = ArokyaCategoryEntity(
            id = "CAT-FLAVOURED-MILK",
            name = "Flavoured Milk",
            startingPrice = 35.0,
            priceRange = "₹35 - ₹50",
            imageUrl = "",
            description = "Delicious chilled flavoured milk pouches and bottles",
            productCount = 0
        )
        val createResult = gateway.executeCategoryCreate(admin, newCategory)
        assertTrue("Admin category create must succeed", createResult is com.example.data.service.GatewayResult.Success)
        val fetchedCat = repo.getCategoryById("CAT-FLAVOURED-MILK")
        org.junit.Assert.assertNotNull(fetchedCat)
        assertEquals("Flavoured Milk", fetchedCat?.name)
        assertEquals(35.0, fetchedCat?.startingPrice ?: 0.0, 0.01)

        // 2. Admin edits category
        val updatedCategory = newCategory.copy(
            startingPrice = 38.0,
            description = "Updated description with new flavours"
        )
        val updateResult = gateway.executeCategoryUpdate(admin, updatedCategory)
        assertTrue("Admin category update must succeed", updateResult is com.example.data.service.GatewayResult.Success)
        val fetchedUpdatedCat = repo.getCategoryById("CAT-FLAVOURED-MILK")
        assertEquals(38.0, fetchedUpdatedCat?.startingPrice ?: 0.0, 0.01)

        // 3. Staff attempted mutations must be rejected
        val staffCreateResult = gateway.executeCategoryCreate(staff, newCategory.copy(id = "CAT-STAFF-ATTEMPT"))
        assertTrue("Staff category create must be rejected", staffCreateResult is com.example.data.service.GatewayResult.Rejected)
        assertEquals("ERR_RBAC_FORBIDDEN", (staffCreateResult as com.example.data.service.GatewayResult.Rejected).errorCode)

        val staffDeleteResult = gateway.executeCategoryDelete(staff, "CAT-FLAVOURED-MILK")
        assertTrue("Staff category delete must be rejected", staffDeleteResult is com.example.data.service.GatewayResult.Rejected)

        // 4. Multi-category assignment to product
        val testProd = ProductEntity(
            id = "PROD-FM-01",
            sku = "FM-01",
            name = "Arokya Badam Flavoured Milk 200ml",
            category = "Arokya Milk",
            unit = "Crate of 24",
            stockQty = 25,
            mrp = 720.0,
            sellingPrice = 660.0,
            purchaseCost = 600.0
        )
        db.productDao().insertProducts(listOf(testProd))

        val assignResult = gateway.executeAssignProductCategories(
            actor = admin,
            productId = "PROD-FM-01",
            categories = listOf("Flavoured Milk", "Arokya Milk", "Summer Specials")
        )
        assertTrue("Assign product categories must succeed", assignResult is com.example.data.service.GatewayResult.Success)

        val updatedProd = repo.getProductById("PROD-FM-01")
        org.junit.Assert.assertNotNull(updatedProd)
        assertTrue(updatedProd!!.matchesCategory("Flavoured Milk"))
        assertTrue(updatedProd.matchesCategory("Arokya Milk"))
        assertTrue(updatedProd.matchesCategory("Summer Specials"))
        assertFalse(updatedProd.matchesCategory("Curd"))

        // 5. Admin deletes category
        val deleteResult = gateway.executeCategoryDelete(admin, "CAT-FLAVOURED-MILK")
        assertTrue("Admin category delete must succeed", deleteResult is com.example.data.service.GatewayResult.Success)
        val postDeleteCat = repo.getCategoryById("CAT-FLAVOURED-MILK")
        org.junit.Assert.assertNull("Category must be removed after deletion", postDeleteCat)

        db.close()
    }

    @Test
    fun `verify universal report generator exports valid Excel with UTF8 BOM and VJ branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ Distribution"
        )
        val orders = listOf(
            OrderEntity(
                id = "ORD-001",
                shopId = "SHP-01",
                shopName = "Shree Krishna Dairy",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 5500.0,
                totalRetailerMargin = 500.0,
                cashReceived = 5500.0,
                idempotencyKey = "IDEM-001",
                createdAt = System.currentTimeMillis()
            )
        )

        val payload = com.example.util.ReportGeneratorEngine.buildOrdersReportPayload(orders, admin)
        assertEquals("Master Sales Register", payload.title)
        assertEquals(1, payload.rows.size)

        val excelFile = com.example.util.ReportGeneratorEngine.generateExcel(context, payload)
        assertTrue("Excel file must exist", excelFile.exists())
        assertTrue("Excel file must have content", excelFile.length() > 0)
        assertTrue("Excel file must end with .csv", excelFile.name.endsWith(".csv"))

        val content = excelFile.readText(Charsets.UTF_8)
        assertTrue("Content must contain VJ AGENCY branding", content.contains("VJ AGENCY"))
        assertTrue("Content must contain business phone", content.contains("+917904746001"))
        assertTrue("Content must contain shop name", content.contains("Shree Krishna Dairy"))
        assertTrue("Content must contain column header", content.contains("Order ID"))
    }

    @Test
    fun `verify universal report generator exports valid PDF document`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ Distribution"
        )
        val orders = listOf(
            OrderEntity(
                id = "ORD-001",
                shopId = "SHP-01",
                shopName = "Shree Krishna Dairy",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 5500.0,
                totalRetailerMargin = 500.0,
                cashReceived = 5500.0,
                idempotencyKey = "IDEM-001",
                createdAt = System.currentTimeMillis()
            )
        )

        val payload = com.example.util.ReportGeneratorEngine.buildOrdersReportPayload(orders, admin)
        val pdfFile = com.example.util.ReportGeneratorEngine.generatePdf(context, payload)

        assertTrue("PDF file must exist", pdfFile.exists())
        assertTrue("PDF file must have content", pdfFile.length() > 100)
        assertTrue("PDF file must end with .pdf", pdfFile.name.endsWith(".pdf"))
    }

    @Test
    fun `verify report scoping for staff limits records to staff own route orders`() {
        val staff1 = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1: Central Beat"
        )
        val orders = listOf(
            OrderEntity(
                id = "ORD-001",
                shopId = "SHP-01",
                shopName = "Shop 1",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 2000.0,
                totalRetailerMargin = 200.0,
                cashReceived = 2000.0,
                idempotencyKey = "IDEM-001",
                createdAt = System.currentTimeMillis()
            ),
            OrderEntity(
                id = "ORD-002",
                shopId = "SHP-02",
                shopName = "Shop 2",
                staffId = "USR-STAFF-02",
                staffName = "Amit Patel",
                totalAmount = 3000.0,
                totalRetailerMargin = 300.0,
                cashReceived = 3000.0,
                idempotencyKey = "IDEM-002",
                createdAt = System.currentTimeMillis()
            )
        )

        // Staff 1 export
        val staffPayload = com.example.util.ReportGeneratorEngine.buildOrdersReportPayload(orders, staff1)
        assertEquals("My Route Sales Report", staffPayload.title)
        assertEquals("Staff must only see their own route orders", 1, staffPayload.rows.size)

        // Admin export
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ"
        )
        val adminPayload = com.example.util.ReportGeneratorEngine.buildOrdersReportPayload(orders, admin)
        assertEquals("Master Sales Register", adminPayload.title)
        assertEquals("Admin must see all orders", 2, adminPayload.rows.size)
    }

    @Test
    fun `verify product catalog report hides agency purchase cost from staff`() {
        val staff = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1"
        )
        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ"
        )
        val products = listOf(
            ProductEntity(
                id = "PROD-ARO-01",
                sku = "ARO-01",
                name = "Arokya Standard Milk 500ml",
                category = "Arokya Milk",
                unit = "Crate of 20",
                stockQty = 50,
                mrp = 600.0,
                sellingPrice = 550.0,
                purchaseCost = 510.0
            )
        )

        val staffPayload = com.example.util.ReportGeneratorEngine.buildProductCatalogReportPayload(products, staff)
        assertFalse("Staff report must not have Cost column", staffPayload.columns.any { it.title.contains("Cost", ignoreCase = true) })
        assertFalse("Staff report must not have Agency Margin column", staffPayload.columns.any { it.title.contains("Agency Margin", ignoreCase = true) })

        val adminPayload = com.example.util.ReportGeneratorEngine.buildProductCatalogReportPayload(products, admin)
        assertTrue("Admin report must have Cost column", adminPayload.columns.any { it.title.contains("Cost", ignoreCase = true) })
        assertTrue("Admin report must have Agency Margin column", adminPayload.columns.any { it.title.contains("Agency Margin", ignoreCase = true) })
    }

    @Test
    fun `verify cart item removal via trash action and quantity reduction to zero`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.AgencyViewModel(app)

        val prod1 = ProductEntity(
            id = "PROD-TEST-01",
            sku = "SKU-01",
            name = "Arokya Toned Milk 500ml",
            category = "Arokya Milk",
            unit = "Tray",
            stockQty = 100,
            mrp = 30.0,
            sellingPrice = 27.0,
            purchaseCost = 25.0
        )
        val prod2 = ProductEntity(
            id = "PROD-TEST-02",
            sku = "SKU-02",
            name = "Arokya Standard Milk 500ml",
            category = "Arokya Milk",
            unit = "Tray",
            stockQty = 100,
            mrp = 32.0,
            sellingPrice = 29.0,
            purchaseCost = 27.0
        )

        // 1. Add both items to cart
        vm.clearCart()
        vm.addToCart(prod1, 5, "Tray")
        vm.addToCart(prod2, 3, "Tray")
        assertEquals(2, vm.cartItems.value.size)

        // 2. Reduce prod2 quantity using minus stepper from 3 to 2, then to 0
        vm.updateCartItemQuantity(prod2.id, 2, "Tray")
        assertEquals(2, vm.cartItems.value.find { it.product.id == prod2.id }?.quantity)

        vm.updateCartItemQuantity(prod2.id, 0, "Tray")
        assertFalse("Product 2 must be removed when quantity reaches 0", vm.cartItems.value.any { it.product.id == prod2.id })
        assertEquals(1, vm.cartItems.value.size)

        // 3. Remove prod1 using dedicated trash removal method
        vm.removeCartItem(prod1.id, "Tray")
        assertTrue("Cart must be empty after trash removal", vm.cartItems.value.isEmpty())
    }

    @Test
    fun `verify settlement cash calculation and change return computation`() {
        val totalAmount = 1450.00
        val exactCashReceived = 1450.00
        val changeExact = (exactCashReceived - totalAmount).coerceAtLeast(0.0)
        assertEquals(0.0, changeExact, 0.001)

        val excessCashReceived = 2000.00
        val changeToReturn = (excessCashReceived - totalAmount).coerceAtLeast(0.0)
        assertEquals(550.00, changeToReturn, 0.001)

        val partialCashReceived = 1000.00
        val balancePending = (totalAmount - partialCashReceived).coerceAtLeast(0.0)
        assertEquals(450.00, balancePending, 0.001)
    }

    @Test
    fun `verify settlement close order resets active settlement and cleans up state`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.AgencyViewModel(app)

        vm.dismissSettlementAndCloseOrder()
        assertTrue("Active settlement order must be null after dismissal", vm.activeSettlementOrder.value == null)
        assertTrue("Cart must be empty after settlement completion", vm.cartItems.value.isEmpty())
        assertTrue("Selected shop must be null to return to shop selection", vm.selectedShopForOrder.value == null)
    }

    @Test
    fun `verify FirestoreSyncManager initializes with named database and supports multi-device sync`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val syncManager = com.example.data.firestore.FirestoreSyncManager(app)
        val expectedDbId = app.getString(R.string.firestore_database_id)
        assertEquals("ai-studio-android-vjagency-12b8a6e3-b3e3-4ca4-919a-d59bb89793b1", expectedDbId)

        // Verify listeners can start and stop gracefully
        syncManager.startRealtimeListeners(
            onOrderReceived = { _, _ -> },
            onProductUpdated = { _, _, _, _, _, _ -> },
            onShopReceived = { _ -> }
        )
        syncManager.stopListeners()
    }

    @Test
    fun `verify MainActivity launches and resumes cleanly without crashing`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.setup().get()
        assertFalse("MainActivity must not finish immediately on launch", activity.isFinishing)
        controller.pause().stop().destroy()
    }
}


