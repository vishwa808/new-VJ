package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.CloudDiagnosticState
import com.example.data.firestore.CloudMigrationManager
import com.example.data.firestore.FinanceSyncStatus
import com.example.data.firestore.FirestoreSyncManager
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.firestore.OutboxReplayProcessor
import com.example.data.firestore.computeCloudSyncHealthSnapshot
import com.example.data.local.AppDatabase
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.service.CloudSyncTelemetryStore
import com.example.data.service.LiveSyncStatusRegistry
import com.example.ui.auth.AuthorizedEmailRecord
import com.example.ui.auth.FirebaseAuthRoleResolver
import com.example.ui.auth.FirebaseAuthenticatedRole
import kotlinx.coroutines.runBlocking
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
class CloudDiagnosticsAndRecoveryTest {

    @Before
    fun setUp() {
        LiveSyncStatusRegistry.resetForTest()
    }

    @Test
    fun `computeCloudSyncHealthSnapshot emits all 9 explicit CloudDiagnosticStates cleanly`() {
        val notConfigured = computeCloudSyncHealthSnapshot(
            firebaseConfigured = false,
            isPlaceholderConfig = false,
            isGoogleSignedIn = false,
            isEmailVerified = false,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false
        )
        assertEquals(CloudDiagnosticState.NOT_CONFIGURED, notConfigured.diagnosticState)

        val signInRequired = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = false,
            isEmailVerified = false,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false
        )
        assertEquals(CloudDiagnosticState.SIGN_IN_REQUIRED, signInRequired.diagnosticState)

        val emailNotVerified = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "capvishwavs360d@gmail.com",
            isEmailVerified = false,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false
        )
        assertEquals(CloudDiagnosticState.EMAIL_NOT_VERIFIED, emailNotVerified.diagnosticState)

        val notAuthorized = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "stranger@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false
        )
        assertEquals(CloudDiagnosticState.NOT_AUTHORIZED, notAuthorized.diagnosticState)

        val offline = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "capvishwavs360d@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = false,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false
        )
        assertEquals(CloudDiagnosticState.OFFLINE, offline.diagnosticState)

        val connecting = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "capvishwavs360d@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false,
            isCacheOnlySnapshot = false,
            isInitialSyncConnecting = true
        )
        assertEquals(CloudDiagnosticState.CONNECTING, connecting.diagnosticState)

        val cacheOnly = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "capvishwavs360d@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = false,
            isCacheOnlySnapshot = true
        )
        assertEquals(CloudDiagnosticState.CACHE_ONLY, cacheOnly.diagnosticState)

        val degraded = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "capvishwavs360d@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false,
            firestoreFailedCount = 2,
            lastFailureReason = "PERMISSION_DENIED: Missing rules permission"
        )
        assertEquals(CloudDiagnosticState.DEGRADED, degraded.diagnosticState)
        assertEquals("PERMISSION_DENIED", degraded.errorCode)

        val live = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "capvishwavs360d@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            roleLabel = "ADMIN",
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true,
            isCacheOnlySnapshot = false,
            lastServerReadAtMs = 1_765_000_000_000L
        )
        assertEquals(CloudDiagnosticState.LIVE, live.diagnosticState)
        assertTrue(live.isGenuineCloudSyncHealthy)
    }

    @Test
    fun `mergeDirectoryRecords preserves ADMIN-001 metadata, enforces active=false revocation, and blocks unverified email`() {
        val authRec = AuthorizedEmailRecord(
            email = "capvishwavs360d@gmail.com",
            staffId = "ADMIN-001",
            displayName = "VJ Agency Admin",
            role = UserRole.ADMIN,
            route = "ALL",
            isActive = true
        )
        val userDoc = AuthorizedEmailRecord(
            email = "capvishwavs360d@gmail.com",
            staffId = "",
            displayName = "VJ Agency Admin",
            role = UserRole.ADMIN,
            route = "",
            isActive = true
        )

        val mergedActive = FirebaseAuthRoleResolver.mergeDirectoryRecords(authRec, userDoc)!!
        assertEquals("ADMIN-001", mergedActive.staffId)
        assertEquals("ALL", mergedActive.route)
        assertEquals(UserRole.ADMIN, mergedActive.role)
        assertTrue(mergedActive.isActive)

        val deactivatedUserDoc = userDoc.copy(isActive = false)
        val mergedRevoked = FirebaseAuthRoleResolver.mergeDirectoryRecords(authRec, deactivatedUserDoc)!!
        assertFalse(mergedRevoked.isActive)

        val roleSplit = FirebaseAuthRoleResolver.mergeDirectoryRecords(authRec, userDoc.copy(role = UserRole.STAFF))!!
        assertEquals(UserRole.STAFF, roleSplit.role)

        val unverifiedState = FirebaseAuthRoleResolver.resolveRole(
            uid = "pVYEBDRC2GWnQO3kFqNdCJgq4",
            email = "capvishwavs360d@gmail.com",
            displayName = "VJ Agency Admin",
            authorizedEmailRecord = mergedActive,
            cloudDirectoryChecked = true,
            isEmailVerified = false
        )
        assertEquals(FirebaseAuthenticatedRole.ROLE_UNASSIGNED, unverifiedState.role)
        assertEquals("EMAIL_NOT_VERIFIED", unverifiedState.resolutionSource)
        assertFalse(unverifiedState.isEmailVerified)
    }

    @Test
    fun `CloudSyncTelemetryStore synchronizes server reads, writes, probe results, and errors across components`() {
        CloudSyncTelemetryStore.markServerRead(isFromServer = false)
        assertFalse(CloudSyncTelemetryStore.hasServerConfirmedSnapshot.value)

        CloudSyncTelemetryStore.markServerRead(isFromServer = true)
        assertTrue(CloudSyncTelemetryStore.hasServerConfirmedSnapshot.value)
        assertTrue(CloudSyncTelemetryStore.lastServerReadAtMs.value > 0L)

        CloudSyncTelemetryStore.markServerWrite()
        assertTrue(CloudSyncTelemetryStore.lastServerWriteAtMs.value > 0L)

        CloudSyncTelemetryStore.recordProbeResult(
            readOk = true,
            writeOk = false,
            latencyMs = 45L,
            errorMessage = "PERMISSION_DENIED on sync_probes",
            errorCode = "PERMISSION_DENIED"
        )
        assertEquals("PERMISSION_DENIED", CloudSyncTelemetryStore.snapshot.value.lastProbeErrorCode)

        CloudSyncTelemetryStore.clearAllOnSignOut()
        assertFalse(CloudSyncTelemetryStore.hasServerConfirmedSnapshot.value)
        assertEquals(null, CloudSyncTelemetryStore.lastListenerError.value)
        CloudSyncTelemetryStore.resetForTest()
    }

    @Test
    fun `SyncOutboxDao queries failed events and resets them to pending while Finance and Drive-Sheets isolation stay accurate`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(5, OutboxReplayProcessor.MAX_RETRY_COUNT)
            val dao = db.syncOutboxDao()
            val repo = AgencyRepository(db)

            dao.insertEvent(
                SyncOutboxEntity(
                    id = "evt-failed-1",
                    eventType = "ORDER_CONFIRMED",
                    entityId = "ORD-FAIL-1",
                    payloadJson = "{}",
                    status = "FAILED",
                    idempotencyKey = "ORD-FAIL-1",
                    firestoreStatus = "FAILED",
                    sheetsStatus = "NOT_APPLICABLE",
                    retryCount = 5,
                    lastError = "PERMISSION_DENIED: Rules rejected"
                )
            )
            assertEquals(1, repo.getFailedOutboxEvents().size)

            val resetCount = repo.retryFailedOutboxEvents()
            assertEquals(1, resetCount)
            assertTrue(repo.getFailedOutboxEvents().isEmpty())
            val pending = repo.getPendingOutboxEvents().single()
            assertEquals("PENDING", pending.status)
            assertEquals("PENDING", pending.firestoreStatus)
            assertEquals(0, pending.retryCount)
            assertEquals(null, pending.lastError)

            // Finance status & optional Drive/Sheets isolation
            val financeLiveOptionalError = computeCloudSyncHealthSnapshot(
                firebaseConfigured = true,
                isPlaceholderConfig = false,
                projectId = "gen-lang-client-0123639539",
                isGoogleSignedIn = true,
                signedInEmail = "capvishwavs360d@gmail.com",
                isEmailVerified = true,
                isRoleAuthorized = true,
                isNetworkOnline = true,
                activeListenerCount = 12,
                hasServerConfirmedSnapshot = true,
                isCacheOnlySnapshot = false,
                financePendingCount = 0,
                financeFailedCount = 0,
                financeError = null,
                financeIsLive = true,
                driveIntegrationStatus = OptionalIntegrationStatus.CONFIGURED_ERROR,
                driveDetail = "Optional backup error",
                sheetsIntegrationStatus = OptionalIntegrationStatus.OPTIONAL_STANDBY,
                sheetsDetail = "Optional standby"
            )
            assertEquals(CloudDiagnosticState.LIVE, financeLiveOptionalError.diagnosticState)
            assertEquals(FinanceSyncStatus.LIVE, financeLiveOptionalError.financeSyncStatus)

            val financeQueued = computeCloudSyncHealthSnapshot(
                firebaseConfigured = true,
                isPlaceholderConfig = false,
                projectId = "gen-lang-client-0123639539",
                isGoogleSignedIn = true,
                signedInEmail = "capvishwavs360d@gmail.com",
                isEmailVerified = true,
                isRoleAuthorized = true,
                isNetworkOnline = true,
                activeListenerCount = 12,
                hasServerConfirmedSnapshot = true,
                isCacheOnlySnapshot = false,
                financePendingCount = 2,
                financeFailedCount = 0,
                financeError = null,
                financeIsLive = true
            )
            assertEquals(FinanceSyncStatus.QUEUED, financeQueued.financeSyncStatus)

            val financeFailed = computeCloudSyncHealthSnapshot(
                firebaseConfigured = true,
                isPlaceholderConfig = false,
                projectId = "gen-lang-client-0123639539",
                isGoogleSignedIn = true,
                signedInEmail = "capvishwavs360d@gmail.com",
                isEmailVerified = true,
                isRoleAuthorized = true,
                isNetworkOnline = true,
                activeListenerCount = 12,
                hasServerConfirmedSnapshot = true,
                isCacheOnlySnapshot = false,
                financePendingCount = 0,
                financeFailedCount = 1,
                financeError = "PERMISSION_DENIED on daily_closings",
                financeIsLive = false
            )
            assertEquals(FinanceSyncStatus.FAILED, financeFailed.financeSyncStatus)
        } finally {
            db.close()
        }
    }

    @Test
    fun `CloudMigrationManager previewLocalToCloudMigration classifies new, matching, and conflicting records without writing and rejects non-Admin`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.productDao().upsertProduct(
                ProductEntity(
                    id = "PROD-NEW",
                    name = "Arokya Full Cream",
                    sku = "ARO-FCM",
                    category = "Milk",
                    packSize = "500ml",
                    trayCount = 24,
                    unit = "Tray",
                    mrp = 660.0,
                    sellingPrice = 620.0,
                    purchaseCost = 580.0,
                    stockQty = 10,
                    updatedAt = 2_000L
                )
            )
            db.productDao().upsertProduct(
                ProductEntity(
                    id = "PROD-MATCH",
                    name = "Arokya Toned",
                    sku = "ARO-TM",
                    category = "Milk",
                    packSize = "500ml",
                    trayCount = 24,
                    unit = "Tray",
                    mrp = 560.0,
                    sellingPrice = 520.0,
                    purchaseCost = 490.0,
                    stockQty = 8,
                    updatedAt = 1_500L
                )
            )
            db.productDao().upsertProduct(
                ProductEntity(
                    id = "PROD-CONFLICT",
                    name = "Arokya Curd",
                    sku = "ARO-CURD",
                    category = "Curd",
                    packSize = "500ml",
                    trayCount = 24,
                    unit = "Tray",
                    mrp = 720.0,
                    sellingPrice = 680.0,
                    purchaseCost = 640.0,
                    stockQty = 12,
                    updatedAt = 3_000L
                )
            )
            db.shopDao().insertShop(
                ShopEntity(
                    id = "SHOP-1",
                    name = "Sri Murugan Mart",
                    ownerName = "Murugan",
                    phone = "9876543210",
                    route = "Line 1",
                    address = "Main Road",
                    registeredByStaffId = "STAFF-1",
                    registeredByStaffName = "Rajesh Kumar",
                    createdAt = 1_000L
                )
            )

            val manager = CloudMigrationManager(
                context = context,
                database = db,
                firestoreSyncManager = FirestoreSyncManager(context)
            )
            manager.previewRemoteTimestampProvider = { collectionName ->
                when (collectionName) {
                    "products" -> mapOf(
                        "PROD-MATCH" to 2_000L,
                        "PROD-CONFLICT" to 1_000L
                    )
                    else -> emptyMap()
                }
            }

            // Non-admin rejected
            manager.verifiedAdminOverrideForTest = { Result.success(false) }
            val denied = manager.previewLocalToCloudMigration(isAdminCaller = false)
            assertTrue(denied.isFailure)
            assertTrue(denied.exceptionOrNull() is SecurityException)

            // Admin dry-run succeeds
            manager.verifiedAdminOverrideForTest = { Result.success(true) }
            val preview = manager.previewLocalToCloudMigration(isAdminCaller = true).getOrThrow()
            val prodPreview = preview.collections.first { it.collectionName == "products" }
            assertEquals(3, prodPreview.localCount)
            assertEquals(1, prodPreview.newToUploadCount)
            assertEquals(1, prodPreview.matchingUpToDateCount)
            assertEquals(1, prodPreview.conflictingCount)

            val shopPreview = preview.collections.first { it.collectionName == "shops" }
            assertEquals(1, shopPreview.localCount)
            assertEquals(1, shopPreview.newToUploadCount)
            assertEquals(4, preview.totalLocal)
            assertEquals(2, preview.totalNewToUpload)
            assertEquals(1, preview.totalMatchingUpToDate)
            assertEquals(1, preview.totalConflicting)
        } finally {
            db.close()
        }
    }
}
