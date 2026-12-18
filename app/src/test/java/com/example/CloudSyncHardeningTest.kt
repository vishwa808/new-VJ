package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.CloudSyncHealthLevel
import com.example.data.firestore.OutboxReplayProcessor
import com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID
import com.example.data.firestore.SyncDiagnosticKind
import com.example.data.firestore.buildSyncDiagnosticBanners
import com.example.data.firestore.computeCloudSyncHealthSnapshot
import com.example.data.local.AppDatabase
import com.example.data.model.SyncOutboxEntity
import com.example.data.repository.AgencyRepository
import com.example.ui.ConnectionHealthStatus
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.DualPrimaryOverallState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CloudSyncHardeningTest {

    @Test
    fun `computeCloudSyncHealthSnapshot never reports LIVE_HEALTHY when unauthenticated, unverified, unauthorized, placeholder, offline, or cache-only`() {
        val placeholder = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = true,
            projectId = PLACEHOLDER_FIREBASE_PROJECT_ID,
            isGoogleSignedIn = true,
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true
        )
        assertEquals(CloudSyncHealthLevel.PLACEHOLDER_CONFIG, placeholder.level)
        assertFalse(placeholder.isGenuineCloudSyncHealthy)

        val unconfigured = computeCloudSyncHealthSnapshot(
            firebaseConfigured = false,
            isPlaceholderConfig = false,
            isGoogleSignedIn = false,
            isEmailVerified = false,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false
        )
        assertEquals(CloudSyncHealthLevel.NOT_CONFIGURED, unconfigured.level)
        assertFalse(unconfigured.isGenuineCloudSyncHealthy)

        val signedOut = computeCloudSyncHealthSnapshot(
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
        assertEquals(CloudSyncHealthLevel.SIGN_IN_REQUIRED, signedOut.level)
        assertFalse(signedOut.isGenuineCloudSyncHealthy)

        val unverifiedEmail = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "fake@gmail.com",
            isEmailVerified = false,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true
        )
        assertEquals(CloudSyncHealthLevel.ACCESS_DENIED, unverifiedEmail.level)
        assertFalse(unverifiedEmail.isGenuineCloudSyncHealthy)

        val unauthorizedRole = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "stranger@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true
        )
        assertEquals(CloudSyncHealthLevel.ACCESS_DENIED, unauthorizedRole.level)
        assertFalse(unauthorizedRole.isGenuineCloudSyncHealthy)

        val offlineQueued = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "admin@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = false,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = true,
            firestorePendingCount = 4
        )
        assertEquals(CloudSyncHealthLevel.OFFLINE_QUEUE_WAITING, offlineQueued.level)
        assertFalse(offlineQueued.isGenuineCloudSyncHealthy)
        assertTrue(offlineQueued.detail.contains("4"))

        val cacheOnly = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = true,
            signedInEmail = "admin@gmail.com",
            isEmailVerified = true,
            isRoleAuthorized = true,
            isNetworkOnline = true,
            activeListenerCount = 12,
            hasServerConfirmedSnapshot = false,
            isCacheOnlySnapshot = true
        )
        assertEquals(CloudSyncHealthLevel.DEGRADED, cacheOnly.level)
        assertFalse(cacheOnly.isGenuineCloudSyncHealthy)

        val googleSignInUnavailable = computeCloudSyncHealthSnapshot(
            firebaseConfigured = true,
            isPlaceholderConfig = false,
            projectId = "gen-lang-client-0123639539",
            isGoogleSignedIn = false,
            isEmailVerified = false,
            isRoleAuthorized = false,
            isNetworkOnline = true,
            activeListenerCount = 0,
            hasServerConfirmedSnapshot = false,
            isGoogleSignInAvailable = false,
            googleSignInUnavailableReason = "Google Play Services unavailable on this device (code 1)."
        )
        assertEquals(CloudSyncHealthLevel.GOOGLE_SIGN_IN_UNAVAILABLE, googleSignInUnavailable.level)
        assertFalse(googleSignInUnavailable.isGenuineCloudSyncHealthy)
        assertFalse(googleSignInUnavailable.isGoogleSignInAvailable)
        assertTrue(googleSignInUnavailable.detail.contains("Play Services"))

        val genuineHealthy = computeCloudSyncHealthSnapshot(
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
            lastServerReadAtMs = 1_763_700_000_000L
        )
        assertEquals(CloudSyncHealthLevel.LIVE_HEALTHY, genuineHealthy.level)
        assertTrue(genuineHealthy.isGenuineCloudSyncHealthy)
    }

    @Test
    fun `buildSyncDiagnosticBanners surfaces EMAIL_VERIFICATION_REQUIRED, CLOUD_ROLE_UNAUTHORIZED, and GOOGLE_SIGN_IN_UNAVAILABLE`() {
        val signInUnavailable = buildSyncDiagnosticBanners(
            isPlaceholderConfig = false,
            isFirebaseSignedIn = false,
            lastFirestoreError = null,
            lastWebhookError = null,
            isEmailVerified = false,
            isRoleAuthorized = false,
            isGoogleSignInAvailable = false,
            googleSignInUnavailableReason = "Missing default_web_client_id OAuth Web Client configuration."
        )
        assertEquals(listOf(SyncDiagnosticKind.GOOGLE_SIGN_IN_UNAVAILABLE), signInUnavailable.map { it.kind })
        assertTrue(signInUnavailable.first().detail.contains("default_web_client_id"))

        val unverified = buildSyncDiagnosticBanners(
            isPlaceholderConfig = false,
            isFirebaseSignedIn = true,
            lastFirestoreError = null,
            lastWebhookError = null,
            isEmailVerified = false,
            isRoleAuthorized = true
        )
        assertEquals(listOf(SyncDiagnosticKind.EMAIL_VERIFICATION_REQUIRED), unverified.map { it.kind })

        val unauthorized = buildSyncDiagnosticBanners(
            isPlaceholderConfig = false,
            isFirebaseSignedIn = true,
            lastFirestoreError = null,
            lastWebhookError = null,
            isEmailVerified = true,
            isRoleAuthorized = false
        )
        assertEquals(listOf(SyncDiagnosticKind.CLOUD_ROLE_UNAUTHORIZED), unauthorized.map { it.kind })
    }

    @Test
    fun `google-services configuration resolves real Firebase project ID and default_web_client_id`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(com.example.data.firestore.isPlaceholderGoogleServices(context))
        assertEquals(
            "gen-lang-client-0123639539",
            com.example.data.firestore.resolveConfiguredFirebaseProjectId(context)
        )
        val webClientId = com.example.util.GoogleSignInHelper.resolveWebClientId(context)
        assertTrue(!webClientId.isNullOrBlank())
        assertTrue(webClientId!!.endsWith(".apps.googleusercontent.com"))
    }

    @Test
    fun `Room MIGRATION_14_15 upgrades sync_outbox with dual-channel columns and preserves queued events`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vj_mig14_15_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(14) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE sync_outbox (
                                id TEXT PRIMARY KEY NOT NULL,
                                eventType TEXT NOT NULL,
                                entityId TEXT NOT NULL,
                                payloadJson TEXT NOT NULL,
                                status TEXT NOT NULL,
                                idempotencyKey TEXT NOT NULL,
                                retryCount INTEGER NOT NULL,
                                createdAt INTEGER NOT NULL,
                                syncedAt INTEGER
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO sync_outbox (id, eventType, entityId, payloadJson, status, idempotencyKey, retryCount, createdAt, syncedAt)
                            VALUES ('evt-1', 'ORDER_CONFIRMED', 'ORD-1', '{}', 'PENDING', 'key-1', 0, 1700000000000, NULL)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        AppDatabase.MIGRATION_14_15.migrate(rawDb)

        rawDb.query(
            "SELECT firestoreStatus, sheetsStatus, lastError, lastAttemptAt FROM sync_outbox WHERE id = 'evt-1'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("PENDING", cursor.getString(0))
            assertEquals("NOT_APPLICABLE", cursor.getString(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
        }
        rawDb.close()
        helper.close()
        context.deleteDatabase(dbName)
        Unit
    }

    @Test
    fun `SyncOutboxDao updateChannelStatuses and OutboxReplayProcessor preserve unsynced rows when cloud auth is unavailable`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val outboxDao = db.syncOutboxDao()
            outboxDao.insertEvent(
                SyncOutboxEntity(
                    id = "evt-fs-pending",
                    eventType = "ORDER_CONFIRMED",
                    entityId = "ORD-99",
                    payloadJson = """{"orderId":"ORD-99"}""",
                    status = "PENDING",
                    idempotencyKey = "ORD-99",
                    firestoreStatus = "PENDING",
                    sheetsStatus = "SYNCED"
                )
            )
            outboxDao.updateChannelStatuses(
                id = "evt-fs-pending",
                status = "RETRY",
                firestoreStatus = "RETRY",
                sheetsStatus = "SYNCED",
                lastError = "Sign-in required",
                lastAttemptAt = 1_763_700_000_123L,
                syncedAt = null
            )

            val updated = outboxDao.getPendingEvents().single()
            assertEquals("RETRY", updated.status)
            assertEquals("RETRY", updated.firestoreStatus)
            assertEquals("SYNCED", updated.sheetsStatus)
            assertEquals("Sign-in required", updated.lastError)
            assertEquals(1_763_700_000_123L, updated.lastAttemptAt)

            // Calling AgencyRepository.syncPendingOutbox with remoteExecutor null must NOT mark PENDING rows SYNCED
            val repo = AgencyRepository(db)
            val nullSyncResult = repo.syncPendingOutbox(remoteExecutor = null)
            assertEquals(0, nullSyncResult.successCount)
            assertEquals(1, nullSyncResult.failedCount)
            assertEquals("RETRY", outboxDao.getPendingEvents().single().status)

            // Calling OutboxReplayProcessor when unauthenticated returns gracefully without crash or false SYNCED
            val replayRes = OutboxReplayProcessor.flushPendingOutbox(context)
            assertEquals(0, replayRes.successCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `DatabaseClusterStatusUiState remains OFFLINE_LOCAL_ONLY when Firestore is not connected even on Wi-Fi`() {
        val state = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 2,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = false,
            firestoreLatencyMs = 0L,
            networkTransport = "Wi-Fi",
            isDeviceOnline = true
        )
        assertEquals(DualPrimaryOverallState.OFFLINE_LOCAL_ONLY, state.overallState)
        assertEquals(ConnectionHealthStatus.OFFLINE, state.firestore.status)
    }
}
