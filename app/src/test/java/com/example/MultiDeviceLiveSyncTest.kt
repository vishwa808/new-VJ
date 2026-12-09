package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.model.OrderEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.auth.FirebaseAuthRoleResolver
import com.example.ui.auth.FirebaseAuthRoleStore
import com.example.ui.auth.FirebaseAuthenticatedRole
import com.example.ui.components.CloudLiveSyncPromptBanner
import com.example.ui.components.GoogleDriveBackupCard
import com.example.ui.components.LiveInboundEmployeeOrderBanner
import com.example.ui.components.buildDynamicStaffFilterTabs
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.LiveOrdersScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MultiDeviceLiveSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildDynamicStaffFilterTabs_includesSeededAndRemoteEmployeesWithCounts() {
        val users = listOf(
            UserEntity("USR-ADMIN-01", "Vijay Sharma", "9826011111", "1234", UserRole.ADMIN, "HQ", deviceId = "DEV-A1"),
            UserEntity("USR-STAFF-01", "Rajesh Kumar", "9826022222", "1111", UserRole.STAFF, "Line 1", deviceId = "DEV-S1"),
            UserEntity("USR-STAFF-02", "Suresh Murugan", "9826033333", "2222", UserRole.STAFF, "Line 2", deviceId = "DEV-S2")
        )
        val orders = listOf(
            OrderEntity(
                id = "ORD-101",
                shopId = "SHP-1",
                shopName = "Sri Amman Mart",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh Kumar",
                totalAmount = 1450.0,
                totalRetailerMargin = 145.0,
                cashReceived = 1450.0,
                idempotencyKey = "key-101"
            ),
            OrderEntity(
                id = "ORD-102",
                shopId = "SHP-2",
                shopName = "Kaveri Dairy Mart",
                staffId = "USR-STAFF-REMOTE-99",
                staffName = "Arunachalam M",
                totalAmount = 2200.0,
                totalRetailerMargin = 220.0,
                cashReceived = 2200.0,
                idempotencyKey = "key-102"
            ),
            OrderEntity(
                id = "ORD-103",
                shopId = "SHP-3",
                shopName = "Bharathi Stores",
                staffId = "USR-STAFF-REMOTE-99",
                staffName = "Arunachalam M",
                totalAmount = 980.0,
                totalRetailerMargin = 98.0,
                cashReceived = 980.0,
                idempotencyKey = "key-103"
            )
        )

        val tabs = buildDynamicStaffFilterTabs(users, orders, allLabelPrefix = "All Staff")

        assertEquals(4, tabs.size)
        assertEquals(null, tabs[0].staffId)
        assertEquals("All Staff (3)", tabs[0].label)

        assertEquals("USR-STAFF-01", tabs[1].staffId)
        assertEquals("Rajesh (1)", tabs[1].label)

        assertEquals("USR-STAFF-02", tabs[2].staffId)
        assertEquals("Suresh", tabs[2].label)

        assertEquals("USR-STAFF-REMOTE-99", tabs[3].staffId)
        assertEquals("Arunachalam (2)", tabs[3].label)
    }

    @Test
    fun cloudLiveSyncPromptBanner_showsWhenSignedOutAndTriggersSignIn() {
        var signedIn by mutableStateOf(false)
        var signInClicks = 0

        composeRule.setContent {
            MyApplicationTheme {
                CloudLiveSyncPromptBanner(
                    isCloudSignedIn = signedIn,
                    isSigningIn = false,
                    isAdminSession = false,
                    onActivateGoogleSignIn = {
                        signInClicks++
                        signedIn = true
                    }
                )
            }
        }

        composeRule.onNodeWithTag("cloud_sync_prompt_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_activate_cloud_sync").assertIsDisplayed().performClick()
        assertEquals(1, signInClicks)

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_sync_prompt_banner").assertDoesNotExist()
    }

    @Test
    fun liveInboundEmployeeOrderBanner_displaysRemoteOrderAndHandlesActions() {
        val inboundOrder = OrderEntity(
            id = "ORD-REMOTE-8841",
            shopId = "SHP-88",
            shopName = "Lakshmi Milk Depot",
            staffId = "USR-STAFF-02",
            staffName = "Suresh Murugan",
            totalAmount = 3650.0,
            totalRetailerMargin = 365.0,
            cashReceived = 3650.0,
            idempotencyKey = "key-remote-8841"
        )
        var viewed = false
        var dismissed = false

        composeRule.setContent {
            MyApplicationTheme {
                LiveInboundEmployeeOrderBanner(
                    order = inboundOrder,
                    onViewOrder = { viewed = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("admin_inbound_order_alert_banner").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE ORDER • Suresh Murugan").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_view_inbound_order").performClick()
        assertTrue(viewed)
        assertFalse(dismissed)

        composeRule.onNodeWithTag("btn_dismiss_inbound_order").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun googleDriveBackupCard_hidesOAuthControlsForStaffDevices() {
        composeRule.setContent {
            MyApplicationTheme {
                GoogleDriveBackupCard(
                    driveState = GoogleDriveBackupState.NeedsSetup,
                    revisions = emptyList(),
                    isWorking = false,
                    autoBackupEnabled = true,
                    lastRestoreReport = null,
                    onConnectWorkspace = {},
                    onBackupNow = {},
                    onRefreshRevisions = {},
                    onOpenDriveFolder = {},
                    onToggleAutoBackup = {},
                    onRestoreRevision = {},
                    isAdminDevice = false
                )
            }
        }

        composeRule.onNodeWithTag("card_google_drive_backup").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_drive_connect_or_backup").assertDoesNotExist()
        composeRule.onNodeWithTag("switch_drive_auto_backup").assertDoesNotExist()
    }

    @Test
    fun liveOrdersScreen_rendersDateFilterChipAndDynamicStaffTabs() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AgencyViewModel(app)

        composeRule.setContent {
            MyApplicationTheme {
                LiveOrdersScreen(viewModel = vm)
            }
        }

        composeRule.onNodeWithTag("chip_live_orders_date_filter").assertIsDisplayed()
        composeRule.onNodeWithTag("live_orders_tab_0").assertIsDisplayed()
        composeRule.onNodeWithTag("chip_live_orders_date_filter").performClick()
        composeRule.onNodeWithText("Synced across Admin & Staff via Firestore").assertIsDisplayed()
    }

    @Test
    fun firebaseAuthRoleResolver_distinguishesAdminAndEmployeeAndRoutesConditionally() {
        val adminUser = UserEntity("USR-ADMIN-01", "Vijay Sharma", "9826011111", "1234", UserRole.ADMIN, "HQ")
        val staffUser = UserEntity("USR-STAFF-01", "Rajesh Kumar", "9826022222", "1111", UserRole.STAFF, "Line 1")
        val users = listOf(adminUser, staffUser)

        val adminState = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-admin-1",
            email = "admin@vjagency.com",
            displayName = "Vijay Sharma",
            customClaims = mapOf("role" to "ADMIN"),
            knownUsers = users
        )
        assertEquals(FirebaseAuthenticatedRole.ADMIN, adminState.role)
        assertEquals(
            AppRoute.AdminDashboard,
            FirebaseAuthRoleResolver.resolveConditionalRouteForRole(
                currentRoute = AppRoute.StaffLogin,
                authRoleState = adminState,
                activeAdminSession = adminUser,
                activeStaffSession = staffUser
            )
        )

        val workspaceAdminState = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-admin-2",
            email = "Owner@VJAgency.com",
            displayName = "Owner",
            workspaceAdminEmail = "owner@vjagency.com",
            knownUsers = users
        )
        assertEquals(FirebaseAuthenticatedRole.ADMIN, workspaceAdminState.role)

        val staffState = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-staff-1",
            email = "rajesh@vjagency.com",
            displayName = "Rajesh Kumar",
            customClaims = mapOf("role" to "STAFF"),
            knownUsers = users
        )
        assertEquals(FirebaseAuthenticatedRole.EMPLOYEE, staffState.role)
        assertEquals(
            AppRoute.StaffOrders,
            FirebaseAuthRoleResolver.resolveConditionalRouteForRole(
                currentRoute = AppRoute.AdminDashboard,
                authRoleState = staffState,
                activeAdminSession = null,
                activeStaffSession = staffUser
            )
        )

        val signedOut = FirebaseAuthRoleResolver.resolveRole(null, null, null)
        assertEquals(FirebaseAuthenticatedRole.UNAUTHENTICATED, signedOut.role)
        assertNull(
            FirebaseAuthRoleResolver.resolveConditionalRouteForRole(
                currentRoute = AppRoute.StaffLogin,
                authRoleState = signedOut,
                activeAdminSession = null,
                activeStaffSession = staffUser
            )
        )
    }

    @Test
    fun firebaseAuthRoleStore_persistsUidRoleAcrossSessions() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = FirebaseAuthRoleStore(app)
        store.saveRoleBinding("uid-persist-admin", "boss@vj.com", UserRole.ADMIN, "USR-ADMIN-01")

        assertEquals(UserRole.ADMIN, store.getSavedRole("uid-persist-admin", "boss@vj.com"))
        assertEquals("USR-ADMIN-01", store.getSavedMatchedUserId("uid-persist-admin"))

        store.clearRoleForUid("uid-persist-admin")
        assertNull(store.getSavedMatchedUserId("uid-persist-admin"))
    }

    @Test
    fun adminViewModel_liveOrderAlertUpdatesWhenAdminAuthorizedAndClearsCleanly() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AgencyViewModel(app)
        val remoteOrder1 = OrderEntity(
            id = "ORD-LIVE-001",
            shopId = "SHP-10",
            shopName = "Arokya Corner Shop",
            staffId = "USR-STAFF-02",
            staffName = "Suresh Murugan",
            totalAmount = 2400.0,
            totalRetailerMargin = 240.0,
            cashReceived = 2400.0,
            idempotencyKey = "k-live-001"
        )
        val remoteOrder2 = remoteOrder1.copy(
            id = "ORD-LIVE-002",
            shopName = "Metro Dairy Hub",
            totalAmount = 1850.0,
            idempotencyKey = "k-live-002"
        )

        // When no Admin role is active, inbound order alert is suppressed on staff-only sessions
        vm.handleIncomingRemoteOrderAlert(remoteOrder1)
        assertNull(vm.newInboundOrderAlert.value)
        assertEquals(0, vm.adminLiveOrderAlertState.value.unreadAlertCount)

        // Switch quickly into Admin role and verify real-time order alerts trigger and stack unread count
        val admin = UserEntity("USR-ADMIN-01", "Vijay Sharma", "9826011111", "1234", UserRole.ADMIN, "HQ")
        vm.switchUserQuickly(admin)
        vm.handleIncomingRemoteOrderAlert(remoteOrder2)
        assertEquals("ORD-LIVE-002", vm.newInboundOrderAlert.value?.id)
        assertEquals(1, vm.adminLiveOrderAlertState.value.unreadAlertCount)
        assertEquals("ORD-LIVE-002", vm.adminLiveOrderAlertState.value.activeAlertOrder?.id)

        vm.clearNewInboundOrderAlert()
        assertNull(vm.newInboundOrderAlert.value)
        assertEquals(0, vm.adminLiveOrderAlertState.value.unreadAlertCount)
    }

    @Test
    fun liveInboundEmployeeOrderBanner_showsMultiOrderUnreadSuffix() {
        val inboundOrder = OrderEntity(
            id = "ORD-REMOTE-9910",
            shopId = "SHP-99",
            shopName = "Cauvery Milk Bar",
            staffId = "USR-STAFF-03",
            staffName = "Vijay Anand",
            totalAmount = 4120.0,
            totalRetailerMargin = 412.0,
            cashReceived = 4120.0,
            idempotencyKey = "key-remote-9910"
        )

        composeRule.setContent {
            MyApplicationTheme {
                LiveInboundEmployeeOrderBanner(
                    order = inboundOrder,
                    unreadCount = 3,
                    onViewOrder = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("LIVE ORDER • Vijay Anand (+2 more)").assertIsDisplayed()
    }

    @Test
    fun calculateTraysToDeduct_handlesTrayAndPieceUnitsWithCeiling() {
        val trayItem = com.example.data.model.OrderItemEntity(
            orderId = "ORD-T1",
            productId = "PROD-1",
            productName = "Arokya Milk 500ml",
            sku = "ARO-500",
            unit = "Tray",
            mrp = 600.0,
            sellingPrice = 550.0,
            quantity = 4,
            lineTotal = 2200.0,
            lineRetailerMargin = 200.0
        )
        assertEquals(4, com.example.data.firestore.calculateTraysToDeduct(trayItem))

        val piecePartial = trayItem.copy(unit = "Piece", quantity = 21)
        assertEquals(2, com.example.data.firestore.calculateTraysToDeduct(piecePartial))

        val pieceExact = trayItem.copy(unit = "Piece", quantity = 40)
        assertEquals(2, com.example.data.firestore.calculateTraysToDeduct(pieceExact))

        val zeroQty = trayItem.copy(quantity = 0)
        assertEquals(0, com.example.data.firestore.calculateTraysToDeduct(zeroQty))
    }

    @Test
    fun repositoryConfirmOrderAndCloudReconcile_updateProductStockAndLowStockAlerts() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        val productId = "PROD-SYNC-TEST-${System.currentTimeMillis()}"
        val shopId = "SHP-SYNC-TEST-${System.currentTimeMillis()}"
        val testProduct = com.example.data.model.ProductEntity(
            id = productId,
            sku = "ARO-SYNC-TEST",
            name = "Arokya Full Cream Test",
            category = "Arokya Milk",
            unit = "Crate of 20 Pouches",
            stockQty = 15,
            mrp = 680.0,
            sellingPrice = 620.0,
            purchaseCost = 580.0
        )
        val testShop = com.example.data.model.ShopEntity(
            id = shopId,
            name = "Live Sync Dairy Shop",
            ownerName = "Karthik",
            phone = "9876543210",
            address = "Market Road",
            route = "Route 1",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Rajesh Kumar"
        )
        val staff = UserEntity(
            id = "USR-STAFF-01",
            name = "Rajesh Kumar",
            phone = "9826022222",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Route 1",
            deviceId = "DEV-STAFF-01"
        )

        db.productDao().upsertProduct(testProduct)
        db.shopDao().insertShop(testShop)

        val cartItem = com.example.data.repository.CartItem(
            product = testProduct,
            quantity = 7,
            unitType = "Tray"
        )
        val confirmResult = repo.confirmOrder(testShop, staff, listOf(cartItem))
        assertTrue(confirmResult.isSuccess)

        val afterConfirm = repo.getProductById(productId)
        assertEquals(8, afterConfirm?.stockQty)

        // Simulate concurrent remote order deduction broadcasted from another staff phone
        val monitor = com.example.data.stock.StockMonitoringService(
            initialThresholdCrates = 10,
            criticalThresholdCrates = 3
        )
        monitor.onProductsSnapshot(listOfNotNull(afterConfirm), isRealtimeActive = true)
        assertEquals(1, monitor.state.value.totalAlertCount)

        repo.reconcileProductStockFromCloud(productId, 2, System.currentTimeMillis() + 500L)
        val reconciled = repo.getProductById(productId)
        assertEquals(2, reconciled?.stockQty)

        monitor.onRemoteProductStockChanged(productId, 2, isRealtimeActive = true)
        assertEquals(1, monitor.state.value.criticalCount)
        assertEquals(2, monitor.state.value.lowStockItems.firstOrNull { it.productId == productId }?.stockQty)
    }

    @Test
    fun applyMutationKeyList_deduplicatesAndCapsHistorySize() {
        val base = (1..30).map { "KEY-$it" }
        val deduped = com.example.data.firestore.applyMutationKeyList(base, "KEY-15", maxSize = 30)
        assertEquals(30, deduped.size)
        assertEquals("KEY-30", deduped.last())

        val appended = com.example.data.firestore.applyMutationKeyList(base, "KEY-31", maxSize = 30)
        assertEquals(30, appended.size)
        assertFalse(appended.contains("KEY-1"))
        assertEquals("KEY-31", appended.last())
    }

    @Test
    fun adminPriceAndRestockMutations_queueOutboxAndHonorReplaySuccessOrRetry() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        val admin = UserEntity(
            id = "USR-ADMIN-01",
            name = "Vijay Sharma",
            phone = "9826011111",
            pin = "1234",
            role = UserRole.ADMIN,
            route = "HQ",
            deviceId = "DEV-ADMIN-01"
        )
        val productId = "PROD-OUTBOX-${System.currentTimeMillis()}"
        val prod = com.example.data.model.ProductEntity(
            id = productId,
            sku = "ARO-OUTBOX",
            name = "Arokya Toned Milk 500ml",
            category = "Arokya Milk",
            unit = "Crate of 20 Pouches",
            stockQty = 20,
            mrp = 620.0,
            sellingPrice = 540.0,
            purchaseCost = 500.0
        )
        db.productDao().upsertProduct(prod)

        // 1. Price update + manual restock queue distinct outbox events
        val priceKey = repo.updateSellingPriceWithOutbox(productId, 560.0, admin).getOrThrow()
        val restockKey = repo.restockProductWithOutbox(productId, 5, admin).getOrThrow()

        val pendingBefore = db.syncOutboxDao().getPendingEvents().filter { it.entityId == productId }
        assertEquals(2, pendingBefore.size)
        assertTrue(pendingBefore.any { it.eventType == "PRICE_UPDATED" && it.idempotencyKey == priceKey })
        assertTrue(pendingBefore.any { it.eventType == "RESTOCK_INVENTORY" && it.idempotencyKey == restockKey })

        // 2. Simulate offline executor failure -> events stay in RETRY (not falsely marked SYNCED)
        val failedRun = repo.syncPendingOutbox { event ->
            if (event.entityId == productId) Result.failure(IllegalStateException("Offline"))
            else Result.success(Unit)
        }
        assertTrue(failedRun.failedCount >= 2)
        val stillPending = db.syncOutboxDao().getPendingEvents().filter { it.entityId == productId }
        assertEquals(2, stillPending.size)
        assertTrue(stillPending.all { it.status == "RETRY" && it.retryCount >= 1 })

        // 3. Simulate connectivity restored -> atomic replay marks events SYNCED
        val replayed = mutableListOf<String>()
        val recoveredRun = repo.syncPendingOutbox { event ->
            if (event.entityId == productId) replayed.add(event.idempotencyKey)
            Result.success(Unit)
        }
        assertTrue(recoveredRun.successCount >= 2)
        assertEquals(listOf(priceKey, restockKey), replayed)
        assertTrue(db.syncOutboxDao().getPendingEvents().none { it.entityId == productId })
    }

    @Test
    fun employeeCart_autoRecalculatesTrayAndPieceRatesAndAlertsOnRemotePriceChange() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AgencyViewModel(app)

        val prod = com.example.data.model.ProductEntity(
            id = "PROD-CART-RECALC",
            sku = "ARO-RECALC",
            name = "Arokya Full Cream 500ml",
            category = "Arokya Milk",
            unit = "Crate of 20 Pouches",
            stockQty = 30,
            mrp = 680.0,
            sellingPrice = 600.0,
            purchaseCost = 560.0,
            trayCount = 20
        )
        val variant = com.example.data.model.ProductVariantEntity(
            id = "VAR-RECALC-1",
            productId = prod.id,
            attributeType = "Pack",
            attributeValue = "1L Pack",
            variantName = "Pack: 1L Pack",
            sku = "ARO-RECALC-1L",
            stockQty = 12,
            priceAdjustment = 20.0,
            mrpAdjustment = 20.0
        )

        vm.clearCart()
        vm.addToCart(product = prod, quantity = 2, unitType = "Tray", variant = null)
        vm.addToCart(product = prod, quantity = 10, unitType = "Piece", variant = variant)

        // Before Admin update: Tray = 600.0 * 2 = 1200.0, Piece = (620 / 20 = 31.0) * 10 = 310.0
        assertEquals(1510.0, vm.cartItems.value.sumOf { it.lineTotal }, 0.001)

        // Admin broadcasts remote selling price increase: 600.0 -> 640.0
        vm.recalculateCartForRemoteProductUpdate(
            productId = prod.id,
            productName = prod.name,
            sellingPrice = 640.0,
            mrp = 700.0,
            purchaseCost = 580.0,
            stockQty = 28,
            updatedAt = System.currentTimeMillis() + 1000L
        )

        val afterPriceUpdate = vm.cartItems.value
        assertEquals(640.0, afterPriceUpdate[0].effectiveUnitPrice, 0.001)
        assertEquals(1280.0, afterPriceUpdate[0].lineTotal, 0.001)
        assertEquals(33.0, afterPriceUpdate[1].effectiveUnitPrice, 0.001) // (640 + 20) / 20
        assertEquals(330.0, afterPriceUpdate[1].lineTotal, 0.001)
        assertTrue(vm.uiMessage.value is com.example.ui.UiMessage.Info)

        // Remote variant priceAdjustment update: +20 -> +40
        vm.recalculateCartForRemoteVariantsUpdate(
            productId = prod.id,
            parsedVariants = listOf(variant.copy(priceAdjustment = 40.0))
        )
        assertEquals(34.0, vm.cartItems.value[1].effectiveUnitPrice, 0.001) // (640 + 40) / 20
    }

    @Test
    fun mixedTrayAndPieceCart_enforcesCumulativeStockCapInCartAndConfirmOrder() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AgencyViewModel(app)
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        val productId = "PROD-MIXED-${System.currentTimeMillis()}"
        val shopId = "SHP-MIXED-${System.currentTimeMillis()}"
        val prod = com.example.data.model.ProductEntity(
            id = productId,
            sku = "ARO-MIXED",
            name = "Arokya Standardized Milk",
            category = "Arokya Milk",
            unit = "Crate of 20 Pouches",
            stockQty = 5,
            mrp = 640.0,
            sellingPrice = 600.0,
            purchaseCost = 550.0,
            trayCount = 20
        )
        val shop = com.example.data.model.ShopEntity(
            id = shopId,
            name = "Mixed Unit Test Mart",
            ownerName = "Mani",
            phone = "9876500001",
            address = "Ring Road",
            route = "Line 4: West Ring Road & Suburbs Beat",
            creditLimit = 0.0,
            registeredByStaffId = "USR-STAFF-04",
            registeredByStaffName = "Deepak"
        )
        val staff = UserEntity("USR-STAFF-04", "Deepak", "9826055555", "4444", UserRole.STAFF, "Line 4", deviceId = "VJ-LINE-04")
        db.productDao().upsertProduct(prod)
        db.shopDao().insertShop(shop)

        // Add 4 trays + 10 pieces (4 + 1 = 5 trays eq) -> allowed
        vm.clearCart()
        vm.addToCart(prod, 4, "Tray")
        vm.addToCart(prod, 10, "Piece")
        assertEquals(2, vm.cartItems.value.size)

        // Trying to add 1 more tray -> cumulative 6 trays > 5 -> rejected
        vm.addToCart(prod, 1, "Tray")
        assertEquals(4, vm.cartItems.value.first { it.unitType == "Tray" }.quantity)
        assertTrue(vm.uiMessage.value is com.example.ui.UiMessage.Error)

        // Repository confirmOrder rejects mixed items exceeding cumulative stock (5 trays + 5 pieces = 6 trays eq > 5)
        val overItems = listOf(
            com.example.data.repository.CartItem(prod, 5, "Tray"),
            com.example.data.repository.CartItem(prod, 5, "Piece")
        )
        assertTrue(repo.confirmOrder(shop, staff, overItems).isFailure)

        // Valid mixed order (3 trays + 15 pieces = 4 trays eq <= 5) succeeds and leaves exactly 1 tray
        val validItems = listOf(
            com.example.data.repository.CartItem(prod, 3, "Tray"),
            com.example.data.repository.CartItem(prod, 15, "Piece")
        )
        assertTrue(repo.confirmOrder(shop, staff, validItems).isSuccess)
        assertEquals(1, repo.getProductById(productId)?.stockQty)
    }

    @Test
    fun approveReplacement_enqueuesProductIdAndStockDeductedInOutbox() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        val productId = "PROD-REP-${System.currentTimeMillis()}"
        val prod = com.example.data.model.ProductEntity(
            id = productId,
            sku = "ARO-REP",
            name = "Arokya Curd 500ml",
            category = "Arokya Curd",
            unit = "Crate of 20 Pouches",
            stockQty = 10,
            mrp = 560.0,
            sellingPrice = 500.0,
            purchaseCost = 460.0
        )
        val staff = UserEntity("USR-STAFF-01", "Rajesh", "9826022222", "1111", UserRole.STAFF, "Line 1")
        val admin = UserEntity("USR-ADMIN-01", "Vijay", "9826011111", "1234", UserRole.ADMIN, "HQ")
        db.productDao().upsertProduct(prod)

        val reqRes = repo.requestReplacement(
            originalOrderId = "ORD-REP-1",
            shopId = "SHOP-REP-1",
            shopName = "Sri Balaji Dairy",
            productId = productId,
            productName = prod.name,
            quantity = 2,
            reason = "Damaged seal",
            staff = staff
        )
        assertTrue(reqRes.isSuccess)
        val repId = reqRes.getOrThrow().id

        val appRes = repo.approveReplacement(repId, admin, isApproved = true)
        assertTrue(appRes.isSuccess)
        assertEquals(8, repo.getProductById(productId)?.stockQty)

        val ev = db.syncOutboxDao().getPendingEvents().firstOrNull { it.entityId == repId && it.eventType == "REPLACEMENT_APPROVED" }
        assertTrue(ev != null)
        val payload = org.json.JSONObject(ev!!.payloadJson)
        assertEquals(productId, payload.getString("productId"))
        assertEquals(2, payload.getInt("stockDeducted"))
    }

    @Test
    fun strictAuthentication_rejectsWrongIdentifierEvenWithValidPin_andAcceptsLinkedGmail() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        val admin = UserEntity("USR-ADMIN-TEST", "Vijay Admin", "9999000011", "1234", UserRole.ADMIN, "HQ", email = "owner.test@gmail.com")
        val staff = UserEntity("USR-STAFF-TEST", "Rajesh Line1", "9999000022", "1111", UserRole.STAFF, "Line 1", email = "rajesh.line1@gmail.com")
        db.userDao().insertUser(admin)
        db.userDao().insertUser(staff)

        // Wrong ID with valid PIN MUST be rejected (no silent getUserByPin bypass)
        assertTrue(repo.authenticateStaff("WRONG-STAFF-ID", "1111").isFailure)
        assertTrue(repo.authenticateAdmin("WRONG-ADMIN-ID", "1234").isFailure)

        // Role isolation: Admin credentials cannot open Staff portal and vice versa
        assertTrue(repo.authenticateStaff("USR-ADMIN-TEST", "1234").isFailure)
        assertTrue(repo.authenticateAdmin("USR-STAFF-TEST", "1111").isFailure)

        // Valid case-insensitive ID + PIN succeeds
        assertEquals("USR-STAFF-TEST", repo.authenticateStaff("usr-staff-test", "1111").getOrThrow().id)
        assertEquals("USR-ADMIN-TEST", repo.authenticateAdmin("usr-admin-test", "1234").getOrThrow().id)

        // Valid linked personal Gmail (mixed case) + PIN succeeds
        assertEquals("USR-STAFF-TEST", repo.authenticateStaff("Rajesh.Line1@Gmail.com", "1111").getOrThrow().id)
    }

    @Test
    fun workerGmailManagement_normalizesRejectsDuplicatesAndSupportsRevocation() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        val admin = UserEntity("USR-ADMIN-GMAIL", "Vijay", "9800000001", "1234", UserRole.ADMIN, "HQ")
        val staff1 = UserEntity("USR-STAFF-G1", "Worker One", "9800000002", "1111", UserRole.STAFF, "Line 1")
        val staff2 = UserEntity("USR-STAFF-G2", "Worker Two", "9800000003", "2222", UserRole.STAFF, "Line 2")
        db.userDao().insertUser(admin)
        db.userDao().insertUser(staff1)
        db.userDao().insertUser(staff2)

        // Non-admin cannot update Gmail
        assertTrue(repo.updateEmployeeEmail(staff1.id, "worker1@gmail.com", staff2).isFailure)

        // Invalid email format rejected
        assertTrue(repo.updateEmployeeEmail(staff1.id, "not-an-email", admin).isFailure)

        // Valid Gmail linked & normalized to lowercase
        val linkRes = repo.updateEmployeeEmail(staff1.id, "  Worker.One@Gmail.COM ", admin)
        assertTrue(linkRes.isSuccess)
        assertEquals("worker.one@gmail.com", linkRes.getOrThrow().first.email)
        assertEquals("USR-STAFF-G1", repo.getUserByEmail("WORKER.ONE@GMAIL.COM")?.id)

        // Duplicate Gmail on another staff member rejected
        val dupRes = repo.updateEmployeeEmail(staff2.id, "worker.one@gmail.com", admin)
        assertTrue(dupRes.isFailure)

        // Revocation clears email and returns previous email for cloud cleanup
        val revokeRes = repo.updateEmployeeEmail(staff1.id, "", admin)
        assertTrue(revokeRes.isSuccess)
        assertEquals("", revokeRes.getOrThrow().first.email)
        assertEquals("worker.one@gmail.com", revokeRes.getOrThrow().second)
        assertEquals(null, repo.getUserByEmail("worker.one@gmail.com"))
    }

    @Test
    fun firebaseAuthRoleResolver_autoMatchesRegisteredWorkerAwaitingPin_andPausesUnregisteredOrRevokedEmail() {
        val knownUsers = listOf(
            UserEntity("USR-STAFF-01", "Rajesh Kumar", "9826022222", "1111", UserRole.STAFF, "Line 1", email = "rajesh@gmail.com")
        )
        val activeRecord = com.example.ui.auth.AuthorizedEmailRecord(
            email = "rajesh@gmail.com",
            staffId = "USR-STAFF-01",
            displayName = "Rajesh Kumar",
            role = UserRole.STAFF,
            route = "Line 1",
            isActive = true
        )

        // Registered worker Gmail with no persisted PIN unlock -> EMPLOYEE_VERIFIED_AWAITING_PIN (route matched, PIN still required)
        val awaitingPin = com.example.ui.auth.FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-worker-1",
            email = "rajesh@gmail.com",
            displayName = "Rajesh",
            knownUsers = knownUsers,
            authorizedEmailRecord = activeRecord,
            cloudDirectoryChecked = true
        )
        assertEquals(com.example.ui.auth.FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN, awaitingPin.role)
        assertEquals("USR-STAFF-01", awaitingPin.matchedUserId)
        assertEquals("Line 1", awaitingPin.matchedRoute)
        assertEquals(
            null,
            com.example.ui.auth.FirebaseAuthRoleResolver.resolveConditionalRouteForRole(
                currentRoute = com.example.ui.navigation.AppRoute.StaffLogin,
                authRoleState = awaitingPin,
                activeAdminSession = null,
                activeStaffSession = knownUsers.first()
            )
        )

        // Unregistered personal Gmail after cloud directory check -> UNREGISTERED_EMAIL
        val unregistered = com.example.ui.auth.FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-stranger",
            email = "stranger@gmail.com",
            displayName = "Stranger",
            knownUsers = knownUsers,
            authorizedEmailRecord = null,
            cloudDirectoryChecked = true
        )
        assertEquals(com.example.ui.auth.FirebaseAuthenticatedRole.UNREGISTERED_EMAIL, unregistered.role)
        assertEquals(null, unregistered.matchedUserId)

        // Revoked / inactive cloud record -> UNREGISTERED_EMAIL (cannot bypass sync gate)
        val revoked = com.example.ui.auth.FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-revoked",
            email = "revoked.worker@gmail.com",
            displayName = "Revoked",
            knownUsers = emptyList(),
            authorizedEmailRecord = activeRecord.copy(email = "revoked.worker@gmail.com", isActive = false),
            cloudDirectoryChecked = true
        )
        assertEquals(com.example.ui.auth.FirebaseAuthenticatedRole.UNREGISTERED_EMAIL, revoked.role)
        assertEquals(null, revoked.matchedUserId)
    }

    @Test
    fun firestoreLiveSnapshotRepository_emitsStandbyWhenUnauthenticatedAndSyncsDeltasToRoom() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = com.example.data.local.AppDatabase.getDatabase(app)
        val repo = com.example.data.repository.AgencyRepository(db)

        // Before FirebaseAuth sign-in / Firestore attach, SnapshotListener flows safely emit Standby
        assertTrue(
            firstSnapshotState(repo.observeLiveOrdersSnapshot(isAdminScope = true, scopedStaffId = ""))
                is com.example.data.repository.FirestoreLiveSnapshotRepository.LiveSnapshotState.Standby
        )
        assertTrue(
            firstSnapshotState(repo.observeLiveProductsSnapshot())
                is com.example.data.repository.FirestoreLiveSnapshotRepository.LiveSnapshotState.Standby
        )
        assertTrue(
            firstSnapshotState(repo.observeLiveVanInventorySnapshot(isAdminScope = false, scopedStaffId = "USR-STAFF-01"))
                is com.example.data.repository.FirestoreLiveSnapshotRepository.LiveSnapshotState.Standby
        )

        if (com.google.firebase.FirebaseApp.getApps(app).isEmpty()) {
            runCatching { com.google.firebase.FirebaseApp.initializeApp(app) }
        }
        val firestoreDb = if (com.google.firebase.FirebaseApp.getApps(app).isNotEmpty()) {
            com.google.firebase.firestore.FirebaseFirestore.getInstance(
                app.getString(R.string.firestore_database_id)
            )
        } else {
            return@runBlocking
        }

        // Direct Room snapshot delta persistence works even when no UI StateFlow is subscribed
        val snapshotRepo = com.example.data.repository.FirestoreLiveSnapshotRepository(
            db = firestoreDb,
            localRepository = repo
        )
        val suffix = System.currentTimeMillis()
        val prodId = "PROD-SNAP-$suffix"
        val orderId = "ORD-SNAP-$suffix"
        val now = System.currentTimeMillis()

        val initialProduct = com.example.data.model.ProductEntity(
            id = prodId,
            sku = "ARO-SNAP",
            name = "Arokya Live Snapshot Milk",
            category = "Milk",
            unit = "Tray (20 pcs)",
            stockQty = 25,
            mrp = 660.0,
            sellingPrice = 600.0,
            purchaseCost = 550.0,
            updatedAt = now
        )
        var appliedCount = 0
        snapshotRepo.syncProductsDeltaToRoom(
            delta = com.example.data.repository.FirestoreLiveSnapshotRepository.ProductSnapshotDelta(
                fullProducts = listOf(initialProduct),
                partialUpdates = emptyList(),
                variantsByProduct = emptyMap(),
                removedProductIds = emptyList(),
                isFromCache = false,
                syncedAtMs = now
            ),
            onProductApplied = { appliedCount++ }
        )
        assertEquals(1, appliedCount)
        assertEquals(25, repo.getProductById(prodId)?.stockQty)

        // Partial SnapshotListener stock & rate delta updates Room even without UI StateFlow active
        snapshotRepo.syncProductsDeltaToRoom(
            delta = com.example.data.repository.FirestoreLiveSnapshotRepository.ProductSnapshotDelta(
                fullProducts = emptyList(),
                partialUpdates = listOf(
                    com.example.data.repository.FirestoreLiveSnapshotRepository.PartialProductUpdate(
                        productId = prodId,
                        sellingPrice = 615.0,
                        mrp = 670.0,
                        purchaseCost = 560.0,
                        stockQty = 19,
                        category = "Milk",
                        updatedAt = now + 2_000L
                    )
                ),
                variantsByProduct = emptyMap(),
                removedProductIds = emptyList(),
                isFromCache = false,
                syncedAtMs = now + 2_000L
            )
        )
        val updatedProd = repo.getProductById(prodId)
        assertEquals(19, updatedProd?.stockQty)
        assertEquals(615.0, updatedProd?.sellingPrice ?: 0.0, 0.001)

        // Order SnapshotListener delta inserts new order and updates status/cash on subsequent change
        val streamedOrder = OrderEntity(
            id = orderId,
            shopId = "SHP-SNAP-1",
            shopName = "Arokya Live Retail",
            staffId = "USR-STAFF-01",
            staffName = "Rajesh Kumar",
            status = "CONFIRMED",
            totalAmount = 1230.0,
            totalRetailerMargin = 110.0,
            paymentMode = "CASH",
            cashReceived = 600.0,
            deliveryStatus = "IN_TRANSIT",
            isLocked = true,
            idempotencyKey = "idem-$orderId",
            createdAt = now
        )
        val streamedItems = listOf(
            com.example.data.model.OrderItemEntity(
                orderId = orderId,
                productId = prodId,
                productName = initialProduct.name,
                sku = initialProduct.sku,
                unit = "Tray",
                mrp = 670.0,
                sellingPrice = 615.0,
                quantity = 2,
                lineTotal = 1230.0,
                lineRetailerMargin = 110.0
            )
        )
        var newOrderCount = 0
        var updatedOrderCount = 0
        snapshotRepo.syncOrdersDeltaToRoom(
            delta = com.example.data.repository.FirestoreLiveSnapshotRepository.OrderSnapshotDelta(
                syncedOrders = listOf(streamedOrder to streamedItems),
                remoteInboundOrders = listOf(streamedOrder),
                isFromCache = false,
                syncedAtMs = now
            ),
            onNewOrderIngested = { _, _ -> newOrderCount++ }
        )
        assertEquals(1, newOrderCount)
        assertEquals("IN_TRANSIT", repo.getOrderById(orderId)?.deliveryStatus)

        snapshotRepo.syncOrdersDeltaToRoom(
            delta = com.example.data.repository.FirestoreLiveSnapshotRepository.OrderSnapshotDelta(
                syncedOrders = listOf(
                    streamedOrder.copy(deliveryStatus = "DELIVERED", cashReceived = 1230.0) to streamedItems
                ),
                remoteInboundOrders = emptyList(),
                isFromCache = false,
                syncedAtMs = now + 3_000L
            ),
            onOrderUpdatedIngested = { _, _ -> updatedOrderCount++ }
        )
        assertEquals(1, updatedOrderCount)
        assertEquals("DELIVERED", repo.getOrderById(orderId)?.deliveryStatus)
        assertEquals(1230.0, repo.getOrderById(orderId)?.cashReceived ?: 0.0, 0.001)

        // Van inventory SnapshotListener delta persists to Room
        snapshotRepo.syncVanInventoryDeltaToRoom(
            com.example.data.repository.FirestoreLiveSnapshotRepository.VanInventorySnapshotDelta(
                entries = listOf(
                    com.example.data.model.VanInventoryEntity(
                        staffId = "USR-STAFF-01",
                        productId = prodId,
                        productName = initialProduct.name,
                        trayStock = 9,
                        pieceStock = 4,
                        updatedAt = now + 3_500L
                    )
                ),
                isFromCache = false,
                syncedAtMs = now + 3_500L
            )
        )
        val vanEntries = db.vanDispatchDao().getVanInventory("USR-STAFF-01")
        assertEquals(9, vanEntries.firstOrNull { it.productId == prodId }?.trayStock)
    }
}

private suspend fun <T> firstSnapshotState(flow: kotlinx.coroutines.flow.Flow<T>): T? {
    var result: T? = null
    flow.collect {
        result = it
        return@collect
    }
    return result
}
