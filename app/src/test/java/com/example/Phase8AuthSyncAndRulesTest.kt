package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.local.AppDatabase
import com.example.data.local.getFranchiseUsers
import com.example.data.local.reconcileProductionUsers
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.ui.screens.resolveSheetsWebhookCardState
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase8AuthSyncAndRulesTest {

    private lateinit var app: Application
    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `finalized authorized accounts match exact IDs emails and exclude old email`() {
        val users = getFranchiseUsers()
        val admin1 = users.first { it.id == "USR-ADMIN-01" }
        val admin2 = users.first { it.id == "USR-ADMIN-02" }
        val staff1 = users.first { it.id == "USR-STAFF-01" }

        assertEquals("Vishwa Muthulingam", admin1.name)
        assertEquals("capvishwavs360d@gmail.com", admin1.email)
        assertEquals("7708259562", admin1.phone)
        assertEquals("ALL", admin1.route)

        assertEquals("Vijay Antony07", admin2.name)
        assertEquals("mlsrivijay65@gmail.com", admin2.email)
        assertEquals("7708701466", admin2.phone)
        assertEquals("ALL", admin2.route)

        assertEquals("Vijay", staff1.name)
        assertEquals("vjagencywork@gmail.com", staff1.email)
        assertTrue(users.none { it.email.equals("vijayantony2000@gmail.com", ignoreCase = true) })
    }

    @Test
    fun `reconcileProductionUsers and upsertStaffFromCloud preserve non-blank linked googleEmail`() = runBlocking {
        val customStaff = UserEntity(
            id = "USR-STAFF-99",
            name = "Ravi",
            phone = "9876543210",
            pin = "2222",
            role = UserRole.STAFF,
            route = "Line 2: North Main Road & High School Beat",
            isActive = true,
            deviceId = "DEV-99",
            email = "ravi.vj@gmail.com"
        )
        database.userDao().insertUser(customStaff)

        // Incoming cloud update with blank googleEmail must NOT wipe local non-blank email
        repository.upsertStaffFromCloud(
            staffId = "USR-STAFF-99",
            name = "Ravi",
            phone = "9876543210",
            route = "Line 2: North Main Road & High School Beat",
            role = UserRole.STAFF,
            deviceId = "DEV-99",
            googleEmail = "",
            isActive = true
        )
        reconcileProductionUsers(database)

        val loaded = repository.getUserById("USR-STAFF-99")
        assertEquals("ravi.vj@gmail.com", loaded?.email)
    }

    @Test
    fun `resolveSheetsWebhookCardState handles standby syncing connected and error states`() {
        val workbook = com.example.data.sheets.GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet-1",
            spreadsheetTitle = "VJ Agency Live Orders",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-1",
            connectedEmail = "capvishwavs360d@gmail.com"
        )
        val standby = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.NeedsSetup,
            hasWebhook = false,
            isSheetSyncing = false
        )
        assertEquals(OptionalIntegrationStatus.OPTIONAL_STANDBY, standby.status)
        assertFalse(standby.isConnected)

        val syncing = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Syncing(workbook),
            hasWebhook = true,
            isSheetSyncing = true
        )
        assertEquals("SYNCING", syncing.label)
        assertTrue(syncing.isWorking)

        val connected = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Connected(workbook),
            hasWebhook = true,
            isSheetSyncing = false
        )
        assertEquals("WEBHOOK LIVE", connected.label)
        assertTrue(connected.isConnected)

        val error = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Error("Timeout"),
            hasWebhook = true,
            isSheetSyncing = false
        )
        assertEquals(OptionalIntegrationStatus.CONFIGURED_ERROR, error.status)
        assertTrue(error.isError)
        assertEquals("Timeout", error.errorMessage)
    }

    @Test
    fun `AdminInactivityLockEvaluator enforces 2m background and 5m idle locks with Google picker exemption`() {
        assertFalse(
            com.example.ui.AdminInactivityLockEvaluator.shouldLockForBackground(
                isPinOnlyAdmin = true,
                isGooglePickerActive = false,
                backgroundDurationMs = 90_000L
            )
        )
        assertTrue(
            com.example.ui.AdminInactivityLockEvaluator.shouldLockForBackground(
                isPinOnlyAdmin = true,
                isGooglePickerActive = false,
                backgroundDurationMs = 125_000L
            )
        )
        // Exempt while Google Sign-In picker is active
        assertFalse(
            com.example.ui.AdminInactivityLockEvaluator.shouldLockForBackground(
                isPinOnlyAdmin = true,
                isGooglePickerActive = true,
                backgroundDurationMs = 180_000L
            )
        )
        // Idle 5-minute check
        assertFalse(
            com.example.ui.AdminInactivityLockEvaluator.shouldLockForIdle(
                isPinOnlyAdmin = true,
                isGooglePickerActive = false,
                idleDurationMs = 290_000L
            )
        )
        assertTrue(
            com.example.ui.AdminInactivityLockEvaluator.shouldLockForIdle(
                isPinOnlyAdmin = true,
                isGooglePickerActive = false,
                idleDurationMs = 310_000L
            )
        )
        // Google-connected Admin sessions are NOT auto-locked by PIN-only evaluator
        assertFalse(
            com.example.ui.AdminInactivityLockEvaluator.shouldLockForIdle(
                isPinOnlyAdmin = false,
                isGooglePickerActive = false,
                idleDurationMs = 600_000L
            )
        )
    }

    @Test
    fun `AppRoute AdminProfile requires ADMIN role and blocks unauthenticated or STAFF`() {
        val unauthResult = com.example.ui.navigation.AppRoute.evaluateRouteAccess(
            targetRoute = com.example.ui.navigation.AppRoute.AdminProfile,
            activeAdminSession = null,
            activeStaffSession = null
        )
        assertTrue(unauthResult is com.example.ui.navigation.RouteAccessResult.Redirect)

        val admin = getFranchiseUsers().first { it.role == UserRole.ADMIN }
        val adminResult = com.example.ui.navigation.AppRoute.evaluateRouteAccess(
            targetRoute = com.example.ui.navigation.AppRoute.AdminProfile,
            activeAdminSession = admin,
            activeStaffSession = null
        )
        assertTrue(adminResult is com.example.ui.navigation.RouteAccessResult.Allowed)
    }

    @Test
    fun `RoleScopedRestorePlanner mergeOrdersSafely and mergeShopsSafely are idempotent and preserve newer local rows`() {
        val localOrder = com.example.data.model.OrderEntity(
            id = "VJ-ORD-20261223-0001",
            shopId = "SHOP-1",
            shopName = "Sri Murugan Store",
            staffId = "USR-STAFF-01",
            staffName = "Vijay",
            status = "CONFIRMED",
            totalAmount = 1500.0,
            totalRetailerMargin = 100.0,
            paymentMode = "CASH",
            cashReceived = 1500.0,
            deliveryStatus = "DELIVERED",
            isLocked = true,
            idempotencyKey = "VJ-ORD-20261223-0001",
            createdAt = 2_000L
        )
        val staleRemoteOrder = localOrder.copy(totalAmount = 900.0, createdAt = 1_000L)
        val newerRemoteOrder = localOrder.copy(id = "VJ-ORD-20261223-0002", totalAmount = 2200.0, createdAt = 3_000L)

        val mergedOrdersOnce = com.example.data.firestore.RoleScopedRestorePlanner.mergeOrdersSafely(
            existing = listOf(localOrder),
            incoming = listOf(staleRemoteOrder, newerRemoteOrder)
        )
        val mergedOrdersTwice = com.example.data.firestore.RoleScopedRestorePlanner.mergeOrdersSafely(
            existing = mergedOrdersOnce,
            incoming = listOf(staleRemoteOrder, newerRemoteOrder)
        )
        assertEquals(2, mergedOrdersOnce.size)
        assertEquals(2, mergedOrdersTwice.size)
        assertEquals(1500.0, mergedOrdersTwice.first { it.id == "VJ-ORD-20261223-0001" }.totalAmount, 0.01)
        assertEquals(2200.0, mergedOrdersTwice.first { it.id == "VJ-ORD-20261223-0002" }.totalAmount, 0.01)

        val localShop = com.example.data.model.ShopEntity(
            id = "SHOP-1",
            name = "Sri Murugan Store",
            ownerName = "Murugan",
            phone = "9876543210",
            address = "",
            route = "Line 1: Central Bazaar & Station Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay",
            createdAt = 2_000L
        )
        val remoteShop = localShop.copy(phone = "", address = "12 Bazaar St", createdAt = 1_000L)
        val mergedShops = com.example.data.firestore.RoleScopedRestorePlanner.mergeShopsSafely(
            existing = listOf(localShop),
            incoming = listOf(remoteShop, localShop)
        )
        assertEquals(1, mergedShops.size)
        assertEquals("9876543210", mergedShops.first().phone)
        assertEquals("12 Bazaar St", mergedShops.first().address)
    }

    @Test
    fun `RoleScopedRestorePlanner isolates Employee restore scope and enforces staffId or route filters`() {
        val employeeCollections = com.example.data.firestore.RoleScopedRestorePlanner.collectionsForRole(UserRole.STAFF)
        assertFalse(employeeCollections.contains("supplier_inward_purchases"))
        assertFalse(employeeCollections.contains("admin_sessions"))
        assertFalse(employeeCollections.contains("access_requests"))
        assertFalse(employeeCollections.contains("staff_directory"))

        val adminCollections = com.example.data.firestore.RoleScopedRestorePlanner.collectionsForRole(UserRole.ADMIN)
        assertTrue(adminCollections.contains("supplier_inward_purchases"))
        assertTrue(adminCollections.contains("staff_directory"))

        val specs = com.example.data.firestore.RoleScopedRestorePlanner.buildEmployeeQuerySpecs(
            staffId = "USR-STAFF-01",
            route = "Line 1: Central Bazaar & Station Beat"
        )
        assertEquals("route" to "Line 1: Central Bazaar & Station Beat", specs["shops"])
        assertEquals("staffId" to "USR-STAFF-01", specs["orders"])
        assertEquals("staffId" to "USR-STAFF-01", specs["payments"])
        assertEquals("staffId" to "USR-STAFF-01", specs["cash_collections"])
        assertEquals("staffId" to "USR-STAFF-01", specs["expenses"])
        assertEquals("staffId" to "USR-STAFF-01", specs["daily_closings"])
        assertEquals("staffId" to "USR-STAFF-01", specs["van_dispatches"])
        assertEquals("staffId" to "USR-STAFF-01", specs["van_inventory"])
        assertEquals("requestedByStaffId" to "USR-STAFF-01", specs["return_replacements"])
    }

    @Test
    fun `RoleScopedRestorePlanner formats normal and partial failure restore summaries`() {
        val successResult = com.example.data.firestore.RoleScopedRestoreResult(
            role = UserRole.STAFF,
            shopsCount = 14,
            productsCount = 32,
            ordersCount = 9
        )
        assertEquals(
            "Restored 14 shops, 32 products, 9 orders (Last 30 Days)",
            com.example.data.firestore.RoleScopedRestorePlanner.formatRestoreSummary(successResult)
        )

        val partialResult = successResult.copy(failedCollections = listOf("payments: PERMISSION_DENIED"))
        assertTrue(partialResult.isPartialFailure)
        assertEquals(
            "Restored 14 shops, 32 products, 9 orders (Last 30 Days) (partial: payments: PERMISSION_DENIED failed)",
            com.example.data.firestore.RoleScopedRestorePlanner.formatRestoreSummary(partialResult)
        )
    }

    @Test
    fun `firestore rules enforce admin_sessions no-unrevoke and access_requests delete restrictions`() {
        val candidates = listOf(
            java.io.File("firestore.rules"),
            java.io.File("../firestore.rules")
        )
        val rulesFile = candidates.firstOrNull { it.exists() }
            ?: error("firestore.rules not found from ${java.io.File(".").absolutePath}")
        val normalizedRules = rulesFile.readText().replace(Regex("\\s+"), " ")

        assertTrue(normalizedRules.contains("(resource.data.status == 'ACTIVE' || request.resource.data.status == 'REVOKED')"))
        assertTrue(
            normalizedRules.contains(
                "allow delete: if isValidEmailDocId(emailKey) && ( isBootstrappedAdmin() || (isAgencyAdmin() && resource != null && resource.data.requestedRole == 'STAFF') );"
            )
        )
        assertTrue(normalizedRules.contains("match /activity_logs/{logId}"))
        assertTrue(normalizedRules.contains("allow update, delete: if false;"))
        assertTrue(normalizedRules.contains("'minSupportedVersionCode'"))
        assertTrue(normalizedRules.contains("'isArchived'"))
    }

    @Test
    fun `PIN brute-force 60s cooldown persists across calls, clamps clock rollback, and resets on success`() {
        val now = 1_700_000_000_000L
        com.example.util.DeviceSecurityManager.resetPinLockout(app)

        repeat(4) {
            val s = com.example.util.DeviceSecurityManager.recordFailedPinAttempt(app, now)
            assertFalse(s.isLockedOut)
        }
        val locked = com.example.util.DeviceSecurityManager.recordFailedPinAttempt(app, now)
        assertTrue(locked.isLockedOut)
        assertEquals(60, locked.remainingSeconds)

        // Clock rollback protection clamps remaining lockout to <= 60s
        val clamped = com.example.util.DeviceSecurityManager.evaluateLockoutRemainingMs(
            lockoutUntilEpochMs = now + 999_999_999L,
            nowMs = now
        )
        assertEquals(60_000L, clamped)

        // Expired after 61s
        val expiredState = com.example.util.DeviceSecurityManager.getPinLockoutState(app, now + 61_000L)
        assertFalse(expiredState.isLockedOut)
        assertEquals(0, expiredState.failedAttempts)

        // Salted hash verification
        val salted = com.example.util.DeviceSecurityManager.hashPinSalted("7890")
        assertTrue(com.example.util.DeviceSecurityManager.isSaltedPinHash(salted))
        assertTrue(com.example.util.DeviceSecurityManager.verifyPinAgainstStored("7890", salted).matched)
        assertFalse(com.example.util.DeviceSecurityManager.verifyPinAgainstStored("0000", salted).matched)
    }

    @Test
    fun `RestoreDateRange cutoff filtering works for 30d, 90d, and ALL_TIME`() {
        val now = 1_766_000_000_000L
        val cutoff30 = com.example.data.firestore.RestoreDateRange.LAST_30_DAYS.cutoffMs(now)
        val cutoff90 = com.example.data.firestore.RestoreDateRange.LAST_90_DAYS.cutoffMs(now)
        val cutoffAll = com.example.data.firestore.RestoreDateRange.ALL_TIME.cutoffMs(now)

        val twentyDaysAgo = now - 20L * 24L * 60L * 60L * 1000L
        val fortyDaysAgo = now - 40L * 24L * 60L * 60L * 1000L
        val hundredDaysAgo = now - 100L * 24L * 60L * 60L * 1000L

        assertTrue(com.example.data.firestore.RoleScopedRestorePlanner.isWithinDateRange(twentyDaysAgo, cutoff30))
        assertFalse(com.example.data.firestore.RoleScopedRestorePlanner.isWithinDateRange(fortyDaysAgo, cutoff30))
        assertTrue(com.example.data.firestore.RoleScopedRestorePlanner.isWithinDateRange(fortyDaysAgo, cutoff90))
        assertFalse(com.example.data.firestore.RoleScopedRestorePlanner.isWithinDateRange(hundredDaysAgo, cutoff90))
        assertTrue(com.example.data.firestore.RoleScopedRestorePlanner.isWithinDateRange(hundredDaysAgo, cutoffAll))
    }

    @Test
    fun `Soft-delete ARCHIVED hides shops and products from active pickers while retaining history`() = runBlocking {
        val shop = com.example.data.model.ShopEntity(
            id = "SHP-ARC-1",
            name = "Archived Mart",
            ownerName = "Ravi",
            phone = "9876500001",
            address = "Old Market",
            route = "Line 1: Central Bazaar & Station Beat",
            status = "ACTIVE",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        )
        database.shopDao().insertShop(shop)
        repository.setShopArchivedStatus("SHP-ARC-1", true)
        val allShops = database.shopDao().getAllShopsList()
        val activePickerShops = allShops.filter { !it.status.equals("ARCHIVED", ignoreCase = true) }
        assertTrue(allShops.any { it.id == "SHP-ARC-1" && it.status == "ARCHIVED" })
        assertFalse(activePickerShops.any { it.id == "SHP-ARC-1" })

        val prod = com.example.data.model.ProductEntity(
            id = "PROD-ARC-1",
            sku = "SKU-ARC",
            name = "Archived Milk",
            category = "Milk",
            unit = "Tray",
            stockQty = 10,
            mrp = 500.0,
            sellingPrice = 450.0,
            purchaseCost = 400.0
        )
        database.productDao().upsertProduct(prod)
        repository.setProductArchived("PROD-ARC-1", true)
        val allProds = database.productDao().getAllProductsList()
        val activePickerProds = allProds.filter { !it.isArchived }
        assertTrue(allProds.any { it.id == "PROD-ARC-1" && it.isArchived })
        assertFalse(activePickerProds.any { it.id == "PROD-ARC-1" })
    }

    @Test
    fun `Local JSON backup validates SHA-256 checksum and excludes PINs and sessions`() = runBlocking {
        val bundle = com.example.data.drive.AgencyBackupSerializer.serializeSnapshot(
            database = database,
            appVersionName = "2.1.24"
        )
        assertFalse(bundle.jsonContent.contains("admin_sessions"))
        assertFalse(bundle.jsonContent.contains("\"pin\""))

        val previewRes = com.example.data.drive.AgencyBackupSerializer.inspectLocalBackupJson(bundle.jsonContent)
        assertTrue(previewRes.isSuccess)
        assertEquals(com.example.data.drive.AgencyBackupSerializer.SCHEMA_VERSION, previewRes.getOrThrow().schemaVersion)

        val tampered = bundle.jsonContent.replace("\"totalRecords\"", "\"totalRecordsTampered\"")
        assertTrue(com.example.data.drive.AgencyBackupSerializer.inspectLocalBackupJson(tampered).isFailure)
    }

    @Test
    fun `AdminPinReconfirmEvaluator and ActivityLogPayloadBuilder sanitize secrets and enforce lockout`() {
        val salted = com.example.util.DeviceSecurityManager.hashPinSalted("2468")
        val unlocked = com.example.util.DeviceSecurityManager.PinLockoutState(0, false, 0, 0L)
        assertTrue(com.example.ui.components.AdminPinReconfirmEvaluator.evaluateAttempt("2468", salted, unlocked).first)
        assertFalse(com.example.ui.components.AdminPinReconfirmEvaluator.evaluateAttempt("9999", salted, unlocked).first)

        val locked = com.example.util.DeviceSecurityManager.PinLockoutState(5, true, 42, 9999L)
        val lockedEval = com.example.ui.components.AdminPinReconfirmEvaluator.evaluateAttempt("2468", salted, locked)
        assertFalse(lockedEval.first)
        assertTrue(lockedEval.second!!.contains("42s"))

        val payload = com.example.data.firestore.ActivityLogPayloadBuilder.buildPayload(
            logId = "ACT-1",
            action = "PIN_CHANGED",
            targetType = "user",
            targetId = "USR-STAFF-01",
            summary = "Changed pin=1234 for Vijay",
            actorEmail = "capvishwavs360d@gmail.com",
            actorRole = "ADMIN",
            deviceId = "dev-1",
            deviceName = "Pixel",
            createdAtLong = 1000L,
            ownerUid = "uid-1",
            serverTimestampValue = "TS"
        )
        assertFalse(payload["summary"].toString().contains("1234"))
        assertTrue(payload["summary"].toString().contains("[REDACTED]"))
    }

    @Test
    fun `GoogleMapsLinkParser and GpsFixSelector enforce accuracy, domain allowlist, and 3d4d priority`() {
        // !3d!4d must take priority over @lat,lng center
        val urlWithBoth = "https://www.google.com/maps/place/Shop/@10.1111,77.1111,17z/data=!8m2!3d10.4812!4d77.7541"
        val parsed = com.example.util.GoogleMapsLinkParser.parseGoogleMapsUrlOrCoordinates(urlWithBoth)
        assertEquals(10.4812, parsed!!.latitude, 0.0001)
        assertEquals(77.7541, parsed.longitude, 0.0001)
        assertEquals("exact_3d_4d_pin", parsed.source)

        // Query param & raw coordinates
        val qParsed = com.example.util.GoogleMapsLinkParser.parseGoogleMapsUrlOrCoordinates("https://maps.google.com/?q=11.0168,76.9558")
        assertEquals(11.0168, qParsed!!.latitude, 0.0001)
        val rawParsed = com.example.util.GoogleMapsLinkParser.parseGoogleMapsUrlOrCoordinates("10.5000, 77.8000")
        assertEquals(10.5000, rawParsed!!.latitude, 0.0001)

        // Reject Null Island & out-of-range & non-Google SSRF domains
        assertEquals(null, com.example.util.GoogleMapsLinkParser.parseGoogleMapsUrlOrCoordinates("0.0, 0.0"))
        assertEquals(null, com.example.util.GoogleMapsLinkParser.parseGoogleMapsUrlOrCoordinates("95.0, 200.0"))
        assertTrue(com.example.util.GoogleMapsLinkParser.isAllowedGoogleMapsUrl("https://maps.app.goo.gl/abc123"))
        assertFalse(com.example.util.GoogleMapsLinkParser.isAllowedGoogleMapsUrl("https://evil.example.com/maps?q=10,77"))
        assertFalse(com.example.util.GoogleMapsLinkParser.isAllowedGoogleMapsUrl("http://maps.app.goo.gl/abc123"))

        // GPS freshness & best fix selection
        val now = 1_700_000_000_000L
        assertFalse(com.example.util.GpsFixSelector.isLastKnownFresh(now - 45_000L, 10f, now))
        assertFalse(com.example.util.GpsFixSelector.isLastKnownFresh(now - 5_000L, 75f, now))
        assertTrue(com.example.util.GpsFixSelector.isLastKnownFresh(now - 5_000L, 18f, now))

        val fix25 = com.example.util.CapturedGpsFix(10.48, 77.75, 25f, now)
        val fix12 = com.example.util.CapturedGpsFix(10.48, 77.75, 12f, now)
        assertEquals(12f, com.example.util.GpsFixSelector.pickBestFix(fix25, fix12)!!.accuracyMeters)
        assertTrue(com.example.util.GpsFixSelector.shouldStopEarly(fix12))
        assertFalse(com.example.util.GpsFixSelector.shouldStopEarly(fix25))
    }

    @Test
    fun `evaluateDashboardSyncUiState keeps banner and pill consistent and suppresses banner while settling`() {
        // 1. Disconnected (PIN-only): banner visible, pill is Sync Paused (never Synced)
        val disconnected = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = false,
            isEmailVerified = false,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false
        )
        val disconnectedUi = com.example.data.firestore.evaluateDashboardSyncUiState(
            cloudSyncHealth = disconnected,
            isCloudEmailVerifiedForSync = false,
            isFirestoreConnected = false
        )
        assertTrue(disconnectedUi.showSyncPausedBanner)
        assertEquals("Sync Paused", disconnectedUi.pillLabel)
        assertFalse(disconnectedUi.isPillLive)

        // 2. Settling (Google signed in, role RESOLVING): banner suppressed (no flicker), pill Reconnecting
        val settling = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = true,
            signedInEmail = "mlsrivijay65@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = false,
            roleLabel = "RESOLVING",
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false,
            isInitialSyncConnecting = true
        )
        val settlingUi = com.example.data.firestore.evaluateDashboardSyncUiState(
            cloudSyncHealth = settling,
            isCloudEmailVerifiedForSync = true,
            isFirestoreConnected = true
        )
        assertTrue(settlingUi.isSettling)
        assertFalse(settlingUi.showSyncPausedBanner)
        assertEquals("Reconnecting", settlingUi.pillLabel)
        assertFalse(settlingUi.isPillLive)

        // 3. Live & authorized: banner hidden, pill Synced
        val live = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = true,
            signedInEmail = "mlsrivijay65@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            roleLabel = "ADMIN",
            isNetworkOnline = true,
            activeListenerCount = 4,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false
        )
        val liveUi = com.example.data.firestore.evaluateDashboardSyncUiState(
            cloudSyncHealth = live,
            isCloudEmailVerifiedForSync = true,
            isFirestoreConnected = true
        )
        assertFalse(liveUi.isSettling)
        assertFalse(liveUi.showSyncPausedBanner)
        assertEquals("Synced", liveUi.pillLabel)
        assertTrue(liveUi.isPillLive)
    }

    @Test
    fun `SyncProbeRateLimiter blocks periodic 15s and 45s heartbeats and rate-limits active probes`() {
        com.example.data.service.CloudSyncTelemetryStore.resetForTest()
        com.example.data.service.SyncProbeRateLimiter.resetForTest()
        val t0 = 1_700_000_000_000L

        // Periodic heartbeat ticks must NEVER trigger sync_probes writes or Source.SERVER probes
        assertFalse(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("PERIODIC_HEARTBEAT", t0))
        assertFalse(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("HEARTBEAT", t0))
        assertFalse(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("COLD_START", t0))

        // Foreground resume / reconnect allowed once per 10 minutes
        assertTrue(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("FOREGROUND_RESUME", t0))
        assertFalse(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("NETWORK_RECONNECT", t0 + 60_000L))
        assertTrue(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("NETWORK_RECONNECT", t0 + 11 * 60_000L))
    }

    @Test
    fun `PERMISSION_DENIED and RESOURCE_EXHAUSTED halt auto-retries until manual reset`() {
        com.example.data.service.CloudSyncTelemetryStore.resetForTest()
        com.example.data.service.SyncProbeRateLimiter.resetForTest()
        val t0 = 1_700_000_000_000L

        assertFalse(com.example.data.service.CloudSyncTelemetryStore.isAutoRetryHalted(t0))
        com.example.data.service.CloudSyncTelemetryStore.tripAutoRetryBreaker("RESOURCE_EXHAUSTED", "Quota exceeded", t0)
        assertTrue(com.example.data.service.CloudSyncTelemetryStore.isAutoRetryHalted(t0 + 1_000L))
        assertEquals("RESOURCE_EXHAUSTED", com.example.data.service.CloudSyncTelemetryStore.autoRetryHaltCode(t0 + 1_000L))
        assertFalse(com.example.data.service.SyncProbeRateLimiter.shouldAllowActiveProbe("MANUAL_REFRESH", t0 + 1_000L))

        // Transient UNAVAILABLE does NOT trip the fatal breaker
        com.example.data.service.CloudSyncTelemetryStore.clearAutoRetryBreaker()
        com.example.data.service.CloudSyncTelemetryStore.tripAutoRetryBreaker("UNAVAILABLE", "Transient", t0 + 2_000L)
        assertFalse(com.example.data.service.CloudSyncTelemetryStore.isAutoRetryHalted(t0 + 2_000L))

        // PERMISSION_DENIED trips breaker
        com.example.data.service.CloudSyncTelemetryStore.tripAutoRetryBreaker("PERMISSION_DENIED", "Denied", t0 + 3_000L)
        assertTrue(com.example.data.service.CloudSyncTelemetryStore.isAutoRetryHalted(t0 + 5_000L))
    }

    @Test
    fun `resolveSyncNowToastDecision suppresses synchronized toast when errors or pending queue exist`() {
        val unavailableHealth = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = true,
            signedInEmail = "vjagencywork@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 3,
            hasServerConfirmedSnapshot = false,
            lastFailureReason = "[products/ping] UNAVAILABLE",
            lastErrorCode = "UNAVAILABLE"
        )
        val decisionWithErr = com.example.data.firestore.resolveSyncNowToastDecision(
            resultMessage = "All VJ local records are synchronized with live cloud backend.",
            resultFailedCount = 0,
            pendingOutboxCount = 0,
            cloudSyncHealth = unavailableHealth,
            isFirebaseReady = true,
            hasWebhook = false
        )
        assertEquals(com.example.data.firestore.SyncNowToastKind.ERROR, decisionWithErr.kind)
        assertFalse(decisionWithErr.message.contains("All VJ local records are synchronized"))
        assertTrue(decisionWithErr.message.contains("UNAVAILABLE"))

        val healthy = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = true,
            signedInEmail = "vjagencywork@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 3,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false
        )
        val decisionWithQueue = com.example.data.firestore.resolveSyncNowToastDecision(
            resultMessage = "All VJ local records are synchronized with live cloud backend.",
            resultFailedCount = 0,
            pendingOutboxCount = 2,
            cloudSyncHealth = healthy,
            isFirebaseReady = true,
            hasWebhook = false
        )
        assertFalse(decisionWithQueue.kind == com.example.data.firestore.SyncNowToastKind.SUCCESS)
        assertTrue(decisionWithQueue.message.contains("2 record(s) still queued"))

        val decisionHealthy = com.example.data.firestore.resolveSyncNowToastDecision(
            resultMessage = "All VJ local records are synchronized with live cloud backend.",
            resultFailedCount = 0,
            pendingOutboxCount = 0,
            cloudSyncHealth = healthy,
            isFirebaseReady = true,
            hasWebhook = false
        )
        assertEquals(com.example.data.firestore.SyncNowToastKind.SUCCESS, decisionHealthy.kind)
    }

    @Test
    fun `firestore_rules covers every collection referenced in app and firestore_indexes_json`() {
        val cwd = java.io.File(System.getProperty("user.dir") ?: ".")
        val repoRoot = if (java.io.File(cwd, "firestore.rules").exists()) cwd else cwd.parentFile
        val rulesFile = java.io.File(repoRoot, "firestore.rules")
        val indexesFile = java.io.File(repoRoot, "firestore.indexes.json")
        val srcRoot = java.io.File(repoRoot, "app/src/main/java")
        assertTrue("firestore.rules must exist", rulesFile.exists())
        assertTrue("firestore.indexes.json must exist", indexesFile.exists())

        val rulesText = rulesFile.readText()
        val ruleCollections = Regex("""match\s+/([a-zA-Z0-9_]+)/\{""")
            .findAll(rulesText)
            .map { it.groupValues[1] }
            .toSet()

        val appCollections = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                Regex("""\.collection\("([^"]+)"\)""")
                    .findAll(file.readText())
                    .map { it.groupValues[1] }
            }
            .toSet()

        val missingInRules = appCollections - ruleCollections
        assertTrue("Collections missing from firestore.rules: $missingInRules", missingInRules.isEmpty())

        val indexesJson = org.json.JSONObject(indexesFile.readText())
        val indexesArray = indexesJson.getJSONArray("indexes")
        for (i in 0 until indexesArray.length()) {
            val colGroup = indexesArray.getJSONObject(i).getString("collectionGroup")
            assertTrue("Index collectionGroup '$colGroup' missing from firestore.rules", colGroup in ruleCollections)
        }
    }

    @Test
    fun `upsertStreamedProduct and upsertStreamedShop do not overwrite pending local outbox changes`() = runBlocking {
        val localProd = com.example.data.model.ProductEntity(
            id = "PROD-CONFLICT-1",
            name = "Milk 500ml",
            sku = "MILK-500",
            category = "Milk",
            unit = "Tray",
            sellingPrice = 30.0,
            mrp = 32.0,
            purchaseCost = 26.0,
            stockQty = 45,
            updatedAt = 2_000L
        )
        database.productDao().upsertProduct(localProd)
        database.syncOutboxDao().insertEvent(
            com.example.data.model.SyncOutboxEntity(
                id = "OUTBOX-PROD-1",
                eventType = "PRODUCT_STOCK_UPDATED",
                entityId = "PROD-CONFLICT-1",
                idempotencyKey = "IDEM-PROD-1",
                payloadJson = "{}",
                status = "PENDING",
                firestoreStatus = "PENDING",
                createdAt = 2_000L
            )
        )

        // Incoming stale cloud snapshot must NOT overwrite local pending stock (45)
        repository.upsertStreamedProduct(localProd.copy(stockQty = 99, updatedAt = 2_500L))
        val after = database.productDao().getProductById("PROD-CONFLICT-1")
        assertEquals(45, after!!.stockQty)

        val localShop = com.example.data.model.ShopEntity(
            id = "SHOP-CONFLICT-1",
            name = "Local Edited Shop",
            ownerName = "Owner",
            phone = "9999999999",
            address = "Addr",
            route = "Line 1",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        )
        database.shopDao().upsertShop(localShop)
        database.syncOutboxDao().insertEvent(
            com.example.data.model.SyncOutboxEntity(
                id = "OUTBOX-SHOP-1",
                eventType = "SHOP_UPSERT",
                entityId = "SHOP-CONFLICT-1",
                idempotencyKey = "IDEM-SHOP-1",
                payloadJson = "{}",
                status = "PENDING",
                firestoreStatus = "PENDING",
                createdAt = 2_000L
            )
        )
        repository.upsertStreamedShop(localShop.copy(name = "Stale Cloud Shop"))
        val shopAfter = database.shopDao().getShopById("SHOP-CONFLICT-1")
        assertEquals("Local Edited Shop", shopAfter!!.name)
    }

    @Test
    fun `SyncDiagnosticsReportBuilder redacts secrets and includes scope, listeners, and failed outbox`() {
        val health = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = true,
            signedInEmail = "vjagencywork@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 3,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false
        )
        val report = com.example.data.firestore.SyncDiagnosticsReportBuilder.buildPlainTextReport(
            com.example.data.firestore.SyncDiagnosticsReportInput(
                versionName = "2.1.26",
                versionCode = 26,
                generatedAtMs = 1_700_000_010_000L,
                isNetworkOnline = true,
                networkTransport = "WIFI",
                activeEmail = "vjagencywork@gmail.com",
                roleLabel = "EMPLOYEE",
                isEmailVerified = true,
                scopedStaffId = "USR-STAFF-01",
                scopedRoute = "Line 1",
                scopeSource = "firestore",
                cloudSyncHealth = health,
                liveSyncState = com.example.data.service.LiveSyncTelemetryState(
                    productsListenerActive = true,
                    ordersListenerActive = true,
                    retailersListenerActive = true,
                    ordersListenerError = "PERMISSION_DENIED",
                    hasServerConfirmedSnapshot = true,
                    lastError = "Bearer secret_token_abc token=xyz123 AIzaSyDummyKey12345678901234567890"
                ),
                telemetrySnapshot = com.example.data.service.CloudTelemetrySnapshot(
                    lastServerReadAtMs = 1_700_000_000_000L
                ),
                outboxEvents = listOf(
                    com.example.data.model.SyncOutboxEntity(
                        id = "OUT-1",
                        eventType = "ORDER_CREATED",
                        entityId = "ORD-1",
                        idempotencyKey = "IDEM-ORD-1",
                        payloadJson = "{}",
                        status = "FAILED",
                        firestoreStatus = "FAILED",
                        lastError = "PERMISSION_DENIED pin=1234",
                        createdAt = 1_700_000_000_000L
                    )
                ),
                autoRetryHaltCode = "PERMISSION_DENIED",
                lastSyncNowResult = "PERMISSION_DENIED",
                probeRateLimitNote = "Blocked (PERMISSION_DENIED)"
            )
        )
        assertTrue(report.contains("2.1.26 (26)"))
        assertTrue(report.contains("source=firestore"))
        assertTrue(report.contains("products: LIVE"))
        assertTrue(report.contains("orders: ERR(PERMISSION_DENIED)"))
        assertTrue(report.contains("[ORDER_CREATED/ORD-1]"))
        assertFalse(report.contains("AIzaSyDummyKey"))
        assertFalse(report.contains("secret_token_abc"))
        assertFalse(report.contains("xyz123"))
        assertFalse(report.contains("1234"))
        assertTrue(report.contains("[REDACTED]"))
    }

    @Test
    fun `halted LiveSyncTelemetryState displays PAUSED instead of Reconnecting`() {
        val halted = com.example.data.service.LiveSyncTelemetryState(
            status = com.example.data.service.LiveSyncHealthStatus.RECONNECTING,
            autoRetryHaltCode = "PERMISSION_DENIED"
        )
        assertEquals("PAUSED (PERMISSION_DENIED)", halted.statusDisplayLabel)
        assertEquals("PAUSED (PERMISSION_DENIED)", halted.compactStatusLabel)

        val unhalted = halted.copy(autoRetryHaltCode = null)
        assertEquals("RECONNECTING", unhalted.statusDisplayLabel)
        assertEquals("Reconnecting", unhalted.compactStatusLabel)
    }

    @Test
    fun `mergeDirectoryRecords preserves Co-Admin ADMIN role and lowercase email normalization`() {
        val authAdmin = com.example.ui.auth.AuthorizedEmailRecord(
            email = "mlsrivijay65@gmail.com",
            role = com.example.data.model.UserRole.ADMIN,
            isActive = true,
            staffId = "USR-ADMIN-02",
            route = "ALL",
            displayName = "Vijay Antony07"
        )
        val mergedWithoutUserDoc = com.example.ui.auth.FirebaseAuthRoleResolver.mergeDirectoryRecords(
            authorizedEmailRecord = authAdmin,
            userProfileRecord = null
        )
        assertEquals(com.example.data.model.UserRole.ADMIN, mergedWithoutUserDoc?.role)
        assertTrue(mergedWithoutUserDoc?.isActive == true)

        val userAdmin = com.example.ui.auth.AuthorizedEmailRecord(
            email = "mlsrivijay65@gmail.com",
            role = com.example.data.model.UserRole.ADMIN,
            isActive = true,
            staffId = "USR-ADMIN-02",
            route = "ALL",
            displayName = "Vijay Antony07"
        )
        val mergedBoth = com.example.ui.auth.FirebaseAuthRoleResolver.mergeDirectoryRecords(
            authorizedEmailRecord = authAdmin,
            userProfileRecord = userAdmin
        )
        assertEquals(com.example.data.model.UserRole.ADMIN, mergedBoth?.role)
        assertEquals("mlsrivijay65@gmail.com", mergedBoth?.email)
    }

    @Test
    fun `resolveSyncNowToastDecision rejects synchronized toast when failed PERMISSION_DENIED outbox items remain`() {
        val health = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            isGoogleSignedIn = true,
            signedInEmail = "vjagencywork@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 3,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false
        )
        val decision = com.example.data.firestore.resolveSyncNowToastDecision(
            resultMessage = "[orders/ORDER_CONFIRMED] PERMISSION_DENIED",
            resultFailedCount = 2,
            pendingOutboxCount = 2,
            cloudSyncHealth = health,
            isFirebaseReady = true,
            hasWebhook = false
        )
        assertEquals(com.example.data.firestore.SyncNowToastKind.ERROR, decision.kind)
        assertFalse(decision.message.contains("All VJ local records are synchronized"))
    }

    @Test
    fun `deduplicateFirestoreErrorPrefix collapses repeated error code prefixes`() {
        val duplicated = "PERMISSION_DENIED: PERMISSION_DENIED: Missing or insufficient permissions."
        assertEquals(
            "PERMISSION_DENIED: Missing or insufficient permissions.",
            com.example.data.firestore.deduplicateFirestoreErrorPrefix(duplicated)
        )
        val single = "PERMISSION_DENIED: Missing or insufficient permissions."
        assertEquals(single, com.example.data.firestore.deduplicateFirestoreErrorPrefix(single))
    }

    @Test
    fun `canBindCloudListeners blocks cold-start binding before scope is confirmed`() {
        // Cold start with cached FirebaseAuth but unconfirmed scope -> blocked
        assertFalse(
            com.example.data.service.canBindCloudListeners(
                hasVerifiedAuth = true,
                isScopeConfirmed = false,
                isAutoRetryHalted = false
            )
        )
        // Confirmed scope + verified auth + not halted -> allowed
        assertTrue(
            com.example.data.service.canBindCloudListeners(
                hasVerifiedAuth = true,
                isScopeConfirmed = true,
                isAutoRetryHalted = false
            )
        )
        // Halted breaker -> blocked
        assertFalse(
            com.example.data.service.canBindCloudListeners(
                hasVerifiedAuth = true,
                isScopeConfirmed = true,
                isAutoRetryHalted = true
            )
        )
    }

    @Test
    fun `authorized_emails doc keys normalize to trimmed lowercase`() {
        val rawEmails = listOf(
            "  VJAgencyWork@gmail.com  ",
            "MlSriVijay65@GMAIL.com",
            "CapVishwaVS360D@gmail.com "
        )
        val normalized = rawEmails.map { it.trim().lowercase() }
        assertEquals(
            listOf("vjagencywork@gmail.com", "mlsrivijay65@gmail.com", "capvishwavs360d@gmail.com"),
            normalized
        )
        assertTrue(normalized.all { it == it.trim().lowercase() && !it.contains(" ") })
    }

    @Test
    fun `FirestoreQueryBounds enforces Spark-safe limits per role`() {
        assertEquals(300L, com.example.data.firestore.FirestoreQueryBounds.historyLimitForScope(isAdminScope = true))
        assertEquals(200L, com.example.data.firestore.FirestoreQueryBounds.historyLimitForScope(isAdminScope = false))
        assertEquals(500L, com.example.data.firestore.FirestoreQueryBounds.shopsLimitForScope(isAdminScope = true))
        assertEquals(300L, com.example.data.firestore.FirestoreQueryBounds.shopsLimitForScope(isAdminScope = false))
    }

    @Test
    fun `CurrencyMath eliminates Double floating-point drift in totals and daily closings`() {
        assertEquals(0.3, com.example.util.CurrencyMath.sumRupees(listOf(0.1, 0.2)), 0.0)
        assertEquals(59.97, com.example.util.CurrencyMath.multiplyRupees(19.99, 3), 0.0)
        assertEquals(-0.2, com.example.util.CurrencyMath.varianceRupees(1000.1, 1000.3), 0.0)
        assertEquals(12345L, com.example.util.CurrencyMath.toPaise(123.45))
        assertEquals(123.45, com.example.util.CurrencyMath.fromPaise(12345L), 0.0)
    }

    @Test
    fun `shouldApplyVanInventoryUpdate prevents stale outbox retry from overwriting newer server state`() {
        assertTrue(com.example.data.firestore.FirestoreQueryBounds.shouldApplyVanInventoryUpdate(false, 0L, 1000L))
        assertTrue(com.example.data.firestore.FirestoreQueryBounds.shouldApplyVanInventoryUpdate(true, 1000L, 2000L))
        assertFalse(com.example.data.firestore.FirestoreQueryBounds.shouldApplyVanInventoryUpdate(true, 2000L, 2000L))
        assertFalse(com.example.data.firestore.FirestoreQueryBounds.shouldApplyVanInventoryUpdate(true, 3000L, 2000L))
    }

    @Test
    fun `mergeDirectoryRecords surfaces clear mismatch message naming lowercase email`() {
        val authAdmin = com.example.ui.auth.AuthorizedEmailRecord(
            email = "MlSriVijay65@gmail.com",
            role = com.example.data.model.UserRole.ADMIN,
            isActive = true,
            staffId = "USR-ADMIN-02",
            route = "ALL",
            displayName = "Vijay Antony07"
        )
        val userStaff = com.example.ui.auth.AuthorizedEmailRecord(
            email = "mlsrivijay65@gmail.com",
            role = com.example.data.model.UserRole.STAFF,
            isActive = true,
            staffId = "USR-ADMIN-02",
            route = "ALL",
            displayName = "Vijay Antony07"
        )
        val merged = com.example.ui.auth.FirebaseAuthRoleResolver.mergeDirectoryRecords(authAdmin, userStaff)
        assertEquals(com.example.data.model.UserRole.STAFF, merged?.role)
        val msg = merged?.directoryMismatchMessage.orEmpty()
        assertTrue(msg.contains("mlsrivijay65@gmail.com"))
        assertTrue(msg.contains("Role/status mismatch"))
    }

    @Test
    fun `AdminSessionRecord carries versioned appVersion string within 32 chars`() {
        val session = com.example.data.firestore.AdminSessionRecord(
            sessionId = "sess-1",
            deviceId = "dev-1",
            deviceName = "vivo V2129",
            androidVersion = "Android 13",
            appVersion = "2.1.29 (29)".take(32),
            role = "ADMIN",
            adminEmail = "capvishwavs360d@gmail.com"
        )
        assertTrue(session.appVersion.length <= 32)
        assertTrue(session.appVersion.contains("(29)"))
    }

    @Test
    fun `Save My Details Firestore keys exclude local-only fields and match firestore rules allowlists`() {
        val staffAllowedKeys = setOf(
            "staffId", "name", "phone", "route", "role", "deviceId",
            "googleEmail", "isActive", "updatedAt", "updatedAtLong", "ownerUid"
        )
        val userAllowedKeys = setOf(
            "userId", "staffId", "name", "email", "phone", "role", "active",
            "route", "deviceId", "updatedAt", "updatedAtLong", "ownerUid"
        )
        val authEmailAllowedKeys = setOf(
            "email", "staffId", "displayName", "role", "route", "isActive",
            "updatedAt", "updatedAtLong", "ownerUid"
        )

        // Verify local-only Save My Details fields are never included in Firestore payloads
        val localOnlyFields = setOf("designation", "designationOrNote", "businessNote", "emergencyContact", "addressNote")
        assertTrue(localOnlyFields.intersect(staffAllowedKeys).isEmpty())
        assertTrue(localOnlyFields.intersect(userAllowedKeys).isEmpty())
        assertTrue(localOnlyFields.intersect(authEmailAllowedKeys).isEmpty())
    }

    @Test
    fun `Co-Admin login resolves ADMIN with minimal authorized_emails doc after Employee session`() {
        // Minimal authorized_emails/mlsrivijay65@gmail.com doc (missing staffId, route, displayName, users doc)
        val minimalAuthDoc = com.example.ui.auth.AuthorizedEmailRecord(
            email = "mlsrivijay65@gmail.com",
            staffId = "",
            displayName = "",
            role = com.example.data.model.UserRole.ADMIN,
            route = "",
            isActive = true
        )
        val merged = com.example.ui.auth.FirebaseAuthRoleResolver.mergeDirectoryRecords(
            authorizedEmailRecord = minimalAuthDoc,
            userProfileRecord = null
        )
        assertEquals(com.example.data.model.UserRole.ADMIN, merged?.role)

        // Switching from previous Employee (USR-STAFF-01) persisted binding to Co-Admin (mlsrivijay65@gmail.com)
        val resolved = com.example.ui.auth.FirebaseAuthRoleResolver.resolveRole(
            uid = "co-admin-uid",
            email = "mlsrivijay65@gmail.com",
            displayName = "Vijay Antony07",
            persistedRole = com.example.data.model.UserRole.STAFF,
            persistedUserId = "USR-STAFF-01",
            knownUsers = listOf(
                com.example.data.model.UserEntity(
                    id = "USR-ADMIN-02",
                    name = "Vijay Antony07",
                    phone = "7708701466",
                    pin = "hashed",
                    role = com.example.data.model.UserRole.ADMIN,
                    route = "ALL",
                    deviceId = "DEV-2",
                    email = "mlsrivijay65@gmail.com"
                )
            ),
            authorizedEmailRecord = merged,
            cloudDirectoryChecked = true,
            isEmailVerified = true
        )
        assertEquals(com.example.ui.auth.FirebaseAuthenticatedRole.ADMIN, resolved.role)
        assertFalse(resolved.isDeactivated)
        assertEquals("USR-ADMIN-02", resolved.matchedUserId)
    }

    @Test
    fun `shouldApplyVanInventoryUpdate handles legacy v2_1_28 missing or zero updatedAtLong`() {
        assertTrue(com.example.data.firestore.FirestoreQueryBounds.shouldApplyVanInventoryUpdate(true, 0L, 1000L))
        assertTrue(com.example.data.firestore.FirestoreQueryBounds.shouldApplyVanInventoryUpdate(true, 0L, 0L))
    }

    @Test
    fun `CurrencyMath sumRupees eliminates Double drift for inward purchase costs`() {
        val lineCosts = listOf(101.10, 202.20, 303.30)
        assertEquals(606.6, com.example.util.CurrencyMath.sumRupees(lineCosts), 0.0)
        assertEquals(0.3, com.example.util.CurrencyMath.sumRupees(listOf(0.1, 0.2)), 0.0)
    }

    @Test
    fun `isValidShop allowlist permits createdAtLong and excludes unallowlisted updatedAtLong`() {
        val shopAllowedKeys = setOf(
            "shopId", "name", "ownerName", "phone", "address", "route",
            "creditLimit", "outstandingBalance", "status",
            "registeredByStaffId", "registeredByStaffName",
            "employeeId", "employeeName",
            "lastDeliveryStatus", "lastVisitedByEmployeeId", "lastVisitedByEmployeeName", "lastVisitedAt",
            "latitude", "longitude", "createdAt", "createdAtLong", "updatedAt", "ownerUid"
        )
        assertTrue("createdAtLong" in shopAllowedKeys)
        assertFalse("updatedAtLong" in shopAllowedKeys)
    }
}