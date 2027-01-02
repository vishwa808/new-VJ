package com.example.data.firestore

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.CashCollectionEntity
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ReturnReplacementEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.model.VanDispatchEntity
import com.example.data.model.VanDispatchItemEntity
import com.example.data.model.VanInventoryEntity
import com.example.data.repository.PurchaseCartItem
import com.example.data.service.CloudSyncTelemetryStore
import com.example.data.service.CloudTelemetrySnapshot
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.ui.auth.AuthorizedEmailRecord
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Diagnostic record representing a real-time sync event across devices.
 */
data class SyncLogItem(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val eventType: String,
    val source: String,
    val details: String,
    val latencyMs: Long,
    val isSuccess: Boolean = true
)

internal fun calculateTraysToDeduct(item: OrderItemEntity, piecesPerTray: Int = 20): Int {
    if (item.quantity <= 0) return 0
    val safePiecesPerTray = piecesPerTray.coerceAtLeast(1)
    return if (item.unit.equals("Piece", ignoreCase = true)) {
        kotlin.math.ceil(item.quantity / safePiecesPerTray.toDouble()).toInt().coerceAtLeast(1)
    } else {
        item.quantity
    }
}

internal fun applyMutationKeyList(
    existing: List<String>,
    newKey: String?,
    maxSize: Int = 30
): List<String> {
    if (newKey.isNullOrBlank()) return existing.takeLast(maxSize)
    if (newKey in existing) return existing.takeLast(maxSize)
    return (existing + newKey).takeLast(maxSize)
}

enum class VariantMutationType {
    UPSERT,
    ADJUST_DELTA,
    DELETE
}

data class StaffDirectoryRecord(
    val staffId: String,
    val name: String,
    val phone: String,
    val route: String,
    val role: UserRole,
    val deviceId: String,
    val googleEmail: String,
    val isActive: Boolean = true,
    val updatedAtLong: Long = 0L
)

data class AccessRequestRecord(
    val email: String,
    val uid: String = "",
    val displayName: String = "",
    val requestedRole: String = "STAFF",
    val note: String = "",
    val status: String = "PENDING",
    val requestedAtLong: Long = 0L,
    val reviewedBy: String = "",
    val reviewedAtLong: Long = 0L
)

data class AdminSessionRecord(
    val sessionId: String,
    val deviceId: String,
    val deviceName: String,
    val androidVersion: String,
    val appVersion: String,
    val role: String,
    val adminEmail: String,
    val status: String = "ACTIVE",
    val loginAtLong: Long = 0L,
    val lastSeenAtLong: Long = 0L,
    val revokedBy: String = "",
    val revokedAtLong: Long = 0L
)

data class CloudServerProbeResult(
    val readOk: Boolean,
    val writeOk: Boolean,
    val latencyMs: Long,
    val errorMessage: String? = null,
    val errorCode: String? = null
) {
    val isFullyVerified: Boolean
        get() = readOk && writeOk
}

object FirestoreQueryBounds {
    const val ADMIN_HISTORY_LIMIT = 300L
    const val STAFF_HISTORY_LIMIT = 200L
    const val ADMIN_SHOPS_LIMIT = 500L
    const val STAFF_SHOPS_LIMIT = 300L
    const val CATALOG_LIMIT = 500L

    fun historyLimitForScope(isAdminScope: Boolean): Long =
        com.example.data.config.AppRemoteConfigManager.effectiveSyncListenerLimit(isAdminScope)

    fun shopsLimitForScope(isAdminScope: Boolean): Long =
        if (isAdminScope) ADMIN_SHOPS_LIMIT else STAFF_SHOPS_LIMIT

    enum class CoreListenerOwner {
        NONE,
        FOREGROUND_SERVICE,
        REPOSITORY_FALLBACK
    }

    fun resolveCoreListenerOwner(
        isForegroundServiceRunning: Boolean,
        isKillSwitchEnabled: Boolean
    ): CoreListenerOwner = when {
        isKillSwitchEnabled -> CoreListenerOwner.NONE
        isForegroundServiceRunning -> CoreListenerOwner.FOREGROUND_SERVICE
        else -> CoreListenerOwner.REPOSITORY_FALLBACK
    }

    fun shouldApplyVanInventoryUpdate(
        remoteExists: Boolean,
        remoteUpdatedAtLong: Long,
        localUpdatedAtLong: Long
    ): Boolean = !(remoteExists && remoteUpdatedAtLong >= localUpdatedAtLong && localUpdatedAtLong > 0L)

    fun resolveBackfillUpdatedAtLong(
        existingUpdatedAtLong: Long?,
        createdAtLong: Long?,
        fallbackNowMs: Long = System.currentTimeMillis()
    ): Long? {
        if (existingUpdatedAtLong != null && existingUpdatedAtLong > 0L) return null
        return createdAtLong?.takeIf { it > 0L } ?: fallbackNowMs
    }
}

data class DirectoryDocObservation(
    val docExists: Boolean = false,
    val record: AuthorizedEmailRecord? = null,
    val error: String? = null,
    val errorCode: String? = null
)

data class DualDirectoryFetchResult(
    val authorizedEmail: DirectoryDocObservation = DirectoryDocObservation(),
    val userProfile: DirectoryDocObservation = DirectoryDocObservation()
)

internal fun extractMapList(raw: Any?): List<Map<String, Any?>> {
    val list = raw as? List<*> ?: return emptyList()
    return list.mapNotNull { entry ->
        val map = entry as? Map<*, *> ?: return@mapNotNull null
        buildMap(map.size) {
            for ((k, v) in map) {
                val keyStr = k as? String ?: continue
                put(keyStr, v)
            }
        }
    }
}

/**
 * High-Availability Instant Multi-Device Live Synchronization Engine powered by Firebase Firestore.
 * Establishes real-time duplex WebSocket channels between all employee delivery phones and
 * admin management consoles for immediate cross-device propagation of:
 * - Orders & Invoices
 * - Live Product Stock & Admin Pricing Updates
 * - Retailer Payments & Cash Settlements
 * - Retailer Shop Registrations
 */
class FirestoreSyncManager(private val context: Context) {

    private val tag = "FirestoreSyncManager"

    private fun isLegacyProductId(productId: String): Boolean =
        productId.startsWith("PROD-ARO-") || productId.startsWith("PROD-HAT-")

    private fun isFirebaseInitialized(): Boolean =
        runCatching { com.google.firebase.FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    @VisibleForTesting
    internal var cloudAuthVerifierOverride: (() -> String?)? = null

    private fun requireAuthenticatedUid(): String? {
        cloudAuthVerifierOverride?.let { overrideFn ->
            return overrideFn()?.takeIf { it.isNotBlank() }
        }
        if (!isFirebaseInitialized()) return null
        if (isPlaceholderGoogleServices(context)) return null
        return runCatching {
            val user = Firebase.auth.currentUser ?: return@runCatching null
            if (!user.isEmailVerified) return@runCatching null
            user.uid.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun hasVerifiedAuth(): Boolean = requireAuthenticatedUid() != null

    val databaseId: String get() = "(default)"

    val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance().apply {
            runCatching {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                    .build()
            }.onFailure { err ->
                Log.d(tag, "Firestore persistent cache already configured: ${err.message}")
            }
        }
    }

    private var ordersListenerReg: ListenerRegistration? = null
    private var productsListenerReg: ListenerRegistration? = null
    private var shopsListenerReg: ListenerRegistration? = null
    private var inwardPurchasesListenerReg: ListenerRegistration? = null
    private var cashCollectionsListenerReg: ListenerRegistration? = null
    private var paymentsListenerReg: ListenerRegistration? = null
    private var vanDispatchesListenerReg: ListenerRegistration? = null
    private var vanInventoryListenerReg: ListenerRegistration? = null
    private var replacementsListenerReg: ListenerRegistration? = null
    private var categoriesListenerReg: ListenerRegistration? = null
    private var suppliersListenerReg: ListenerRegistration? = null
    private var customerOrdersListenerReg: ListenerRegistration? = null
    private var agencyConfigListenerReg: ListenerRegistration? = null
    private var staffDirectoryListenerReg: ListenerRegistration? = null
    private var selfAuthorizedEmailListenerReg: ListenerRegistration? = null
    private var selfUserProfileListenerReg: ListenerRegistration? = null
    private var adminUsersListenerReg: ListenerRegistration? = null
    private var selfAccessRequestListenerReg: ListenerRegistration? = null
    private var adminPendingAccessRequestsListenerReg: ListenerRegistration? = null
    private var ownAdminSessionListenerReg: ListenerRegistration? = null
    private var activeAdminSessionsListenerReg: ListenerRegistration? = null

    @Volatile var repoOrdersSnapshotActive: Boolean = false
    @Volatile var repoProductsSnapshotActive: Boolean = false
    @Volatile var repoVanInventorySnapshotActive: Boolean = false
    @Volatile var serviceShopsSnapshotActive: Boolean = false
    @Volatile var activeSyncScopeKey: String = ""
        private set

    val telemetrySnapshot: StateFlow<CloudTelemetrySnapshot> = CloudSyncTelemetryStore.snapshot
    val lastServerReadAtMs: StateFlow<Long> = CloudSyncTelemetryStore.lastServerReadAtMs
    val lastServerWriteAtMs: StateFlow<Long> = CloudSyncTelemetryStore.lastServerWriteAtMs
    val hasServerConfirmedSnapshot: StateFlow<Boolean> = CloudSyncTelemetryStore.hasServerConfirmedSnapshot
    val lastListenerError: StateFlow<String?> = CloudSyncTelemetryStore.lastListenerError
    val lastListenerErrorCode: StateFlow<String?> = CloudSyncTelemetryStore.lastListenerErrorCode
    val lastServerPingOk: StateFlow<Boolean> = CloudSyncTelemetryStore.lastServerPingOk

    internal fun markServerRead(isFromServer: Boolean) {
        CloudSyncTelemetryStore.markServerRead(isFromServer)
    }

    internal fun markServerWrite() {
        CloudSyncTelemetryStore.markServerWrite()
    }

    internal fun markListenerError(
        message: String?,
        errorCode: String? = null,
        collectionName: String? = null
    ) {
        val resolvedCode = errorCode ?: extractErrorCodeFromMessage(message)
        val colPrefix = collectionName?.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
        val formattedMsg = "${colPrefix}${message.orEmpty().ifBlank { "Listener error" }}"
        Log.e("VJ_SYNC", "Firestore listener error $colPrefix(code=${resolvedCode ?: "UNKNOWN"}): ${message.orEmpty()}")
        CloudSyncTelemetryStore.tripAutoRetryBreaker(resolvedCode, formattedMsg)
        CloudSyncTelemetryStore.markListenerError(
            message = formattedMsg,
            errorCode = resolvedCode
        )
    }

    val isOrdersListening: Boolean get() = ordersListenerReg != null || repoOrdersSnapshotActive
    val isProductsListening: Boolean get() = productsListenerReg != null || repoProductsSnapshotActive
    val isShopsListening: Boolean get() = shopsListenerReg != null || serviceShopsSnapshotActive
    val isInwardPurchasesListening: Boolean get() = inwardPurchasesListenerReg != null
    val isCashCollectionsListening: Boolean get() = cashCollectionsListenerReg != null
    val isVanListening: Boolean get() = vanDispatchesListenerReg != null && (vanInventoryListenerReg != null || repoVanInventorySnapshotActive)
    val isReplacementsListening: Boolean get() = replacementsListenerReg != null
    val isCategoriesListening: Boolean get() = categoriesListenerReg != null
    val isSuppliersListening: Boolean get() = suppliersListenerReg != null
    val isCustomerOrdersListening: Boolean get() = customerOrdersListenerReg != null
    val activeListenerCount: Int
        get() = listOf(
            isOrdersListening,
            isProductsListening,
            isShopsListening,
            cashCollectionsListenerReg != null,
            paymentsListenerReg != null,
            vanDispatchesListenerReg != null,
            (vanInventoryListenerReg != null || repoVanInventorySnapshotActive),
            replacementsListenerReg != null,
            categoriesListenerReg != null,
            inwardPurchasesListenerReg != null,
            suppliersListenerReg != null,
            customerOrdersListenerReg != null
        ).count { it }
    val areAllCoreListenersActive: Boolean get() = isOrdersListening && isProductsListening && isShopsListening
    val isConnected: Boolean
        get() = hasVerifiedAuth() &&
            lastListenerError.value == null &&
            activeListenerCount > 0 &&
            (hasServerConfirmedSnapshot.value || lastServerPingOk.value)

    /**
     * Explicitly re-enables Firestore's network channel after OS network switches, Doze wakeups,
     * or foreground resumes so duplex snapshot streams and pending writes converge immediately.
     */
    suspend fun ensureNetworkEnabled(): Boolean = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) return@withContext false
        try {
            db.enableNetwork().await()
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(tag, "ensureNetworkEnabled failed: ${e.message}")
            false
        }
    }

    val syncLogs: StateFlow<List<SyncLogItem>> = CloudSyncTelemetryStore.syncLogs
    val lastPingLatencyMs: StateFlow<Long> = CloudSyncTelemetryStore.lastPingLatencyMs

    fun logSyncEvent(
        eventType: String,
        source: String,
        details: String,
        latencyMs: Long,
        isSuccess: Boolean = true
    ) {
        CloudSyncTelemetryStore.logEvent(
            eventType = eventType,
            source = source,
            details = details,
            latencyMs = latencyMs,
            isSuccess = isSuccess
        )
    }

    suspend fun measureFirestorePingLatency(allowServerFallbackToDefault: Boolean = true): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isFirebaseInitialized() || isPlaceholderGoogleServices(context)) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            CloudSyncTelemetryStore.recordPingResult(ok = false, latencyMs = elapsed)
            logSyncEvent(
                "PING_TEST",
                "FIRESTORE_LIVE",
                "Cloud standby: Firebase not configured",
                elapsed,
                false
            )
            return@withContext elapsed
        }
        if (!hasVerifiedAuth()) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            CloudSyncTelemetryStore.recordPingResult(ok = false, latencyMs = elapsed)
            logSyncEvent(
                "PING_TEST",
                "FIRESTORE_LIVE",
                "Cloud standby: Verified Google Sign-In required before Firestore ping",
                elapsed,
                false
            )
            return@withContext elapsed
        }
        try {
            val snap = try {
                kotlinx.coroutines.withTimeout(4_000L) {
                    db.collection("products")
                        .limit(1)
                        .get(Source.SERVER)
                        .await()
                }
            } catch (serverErr: Exception) {
                if (serverErr is CancellationException) throw serverErr
                val code = extractFirestoreErrorCode(serverErr)
                if (allowServerFallbackToDefault && code != "PERMISSION_DENIED" && code != "UNAUTHENTICATED") {
                    Log.w("VJ_SYNC", "[products/ping] Source.SERVER failed ($code), falling back to Source.DEFAULT")
                    db.collection("products")
                        .limit(1)
                        .get(Source.DEFAULT)
                        .await()
                } else {
                    throw serverErr
                }
            }
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(12L)
            val fromCache = snap.metadata.isFromCache
            if (!fromCache) {
                CloudSyncTelemetryStore.recordPingResult(ok = true, latencyMs = elapsed)
                logSyncEvent("PING_TEST", "FIRESTORE_LIVE", "Verified server roundtrip to Cloud Firestore (default)", elapsed, true)
            } else {
                logSyncEvent("PING_TEST", "FIRESTORE_LIVE", "Local cache reachable (Source.DEFAULT fallback)", elapsed, true)
            }
            elapsed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(25L)
            val errCode = extractFirestoreErrorCode(e)
            val rawMsg = e.localizedMessage ?: "Server ping failed"
            val prefixedMsg = "[products/ping] $rawMsg"
            Log.e("VJ_SYNC", "Ping failed [$errCode] $prefixedMsg")
            CloudSyncTelemetryStore.tripAutoRetryBreaker(errCode, prefixedMsg)
            CloudSyncTelemetryStore.recordPingResult(
                ok = false,
                latencyMs = elapsed,
                errorMessage = prefixedMsg,
                errorCode = errCode
            )
            handleFirestoreError(e, OperationType.LIST, "products")
            logSyncEvent(
                "PING_TEST",
                "FIRESTORE_LIVE",
                "Server ping unreachable (${errCode ?: "ERR"}): ${prefixedMsg.take(60)}",
                elapsed,
                false
            )
            elapsed
        }
    }

    /**
     * Executes a genuine authorized server read (`products` limit 1 via [Source.SERVER]) AND
     * an authorized server write+readback on `sync_probes/{uid}` so diagnostics can confirm both
     * cloud read and write paths without modifying operational business collections.
     */
    suspend fun runServerReadWriteProbe(
        email: String = "",
        roleLabel: String = "",
        triggerReason: String = "MANUAL_REFRESH"
    ): CloudServerProbeResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isFirebaseInitialized() || isPlaceholderGoogleServices(context)) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            CloudSyncTelemetryStore.recordProbeResult(
                readOk = false,
                writeOk = false,
                latencyMs = elapsed,
                errorMessage = "Firebase is not configured",
                errorCode = "NOT_CONFIGURED"
            )
            return@withContext CloudServerProbeResult(false, false, elapsed, "Firebase is not configured", "NOT_CONFIGURED")
        }
        val authUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (authUser == null) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            CloudSyncTelemetryStore.recordProbeResult(
                readOk = false,
                writeOk = false,
                latencyMs = elapsed,
                errorMessage = "Google Sign-In required before server probe",
                errorCode = "UNAUTHENTICATED"
            )
            return@withContext CloudServerProbeResult(false, false, elapsed, "Google Sign-In required", "UNAUTHENTICATED")
        }
        if (!authUser.isEmailVerified) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            CloudSyncTelemetryStore.recordProbeResult(
                readOk = false,
                writeOk = false,
                latencyMs = elapsed,
                errorMessage = "Verified email required before server probe",
                errorCode = "EMAIL_NOT_VERIFIED"
            )
            return@withContext CloudServerProbeResult(false, false, elapsed, "Email not verified", "EMAIL_NOT_VERIFIED")
        }

        val uid = authUser.uid
        var readOk = false
        var writeOk = false
        try {
            db.collection("products")
                .limit(1)
                .get(Source.SERVER)
                .await()
            readOk = true

            val probeRef = db.collection("sync_probes").document(uid)
            val nowMs = System.currentTimeMillis()
            val cleanEmail = email.ifBlank { authUser.email.orEmpty() }.trim().lowercase().take(128)
            val cleanRole = roleLabel.trim().ifBlank { "AUTHORIZED" }.take(32)
            probeRef.set(
                mapOf(
                    "probeUid" to uid,
                    "email" to cleanEmail,
                    "role" to cleanRole,
                    "checkedAt" to FieldValue.serverTimestamp(),
                    "checkedAtMs" to nowMs
                ),
                SetOptions.merge()
            ).await()
            val verifiedSnap = probeRef.get(Source.SERVER).await()
            writeOk = verifiedSnap.exists() && !verifiedSnap.metadata.isFromCache
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            CloudSyncTelemetryStore.recordProbeResult(
                readOk = readOk,
                writeOk = writeOk,
                latencyMs = elapsed,
                errorMessage = if (writeOk) null else "Probe readback returned from cache",
                errorCode = if (writeOk) null else "CACHE_ONLY"
            )
            logSyncEvent(
                "SERVER_PROBE",
                "FIRESTORE_LIVE",
                if (writeOk) {
                    "Verified server read & write roundtrip (sync_probes/$uid)"
                } else {
                    "Server read OK; probe write awaiting server confirmation"
                },
                elapsed,
                writeOk
            )
            CloudServerProbeResult(readOk = readOk, writeOk = writeOk, latencyMs = elapsed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(20L)
            val errCode = extractFirestoreErrorCode(e)
            val opPrefix = if (readOk) "[sync_probes/$uid/probe_write]" else "[products/probe_read]"
            val baseMsg = e.localizedMessage ?: "Firestore probe failed"
            val detailedMsg = if (readOk && errCode == "PERMISSION_DENIED") {
                "$opPrefix PERMISSION_DENIED — deploy updated firestore.rules in Firebase Console"
            } else {
                "$opPrefix $baseMsg"
            }
            Log.e("VJ_SYNC", "Server probe failed ($errCode) $detailedMsg (trigger=$triggerReason)")
            CloudSyncTelemetryStore.tripAutoRetryBreaker(errCode, detailedMsg)
            handleFirestoreError(e, if (readOk) OperationType.WRITE else OperationType.GET, if (readOk) "sync_probes/$uid" else "products")
            CloudSyncTelemetryStore.recordProbeResult(
                readOk = readOk,
                writeOk = false,
                latencyMs = elapsed,
                errorMessage = detailedMsg,
                errorCode = errCode
            )
            logSyncEvent(
                "SERVER_PROBE",
                "FIRESTORE_LIVE",
                "Server probe failed (${errCode ?: "ERR"}): ${detailedMsg.take(80)}",
                elapsed,
                false
            )
            CloudServerProbeResult(
                readOk = readOk,
                writeOk = false,
                latencyMs = elapsed,
                errorMessage = detailedMsg,
                errorCode = errCode
            )
        }
    }

    /**
     * Initializes real-time snapshot listeners across collections.
     * New incoming data updates the local Room SQLite cache silently and updates UI StateFlows.
     */
    fun startRealtimeListeners(
        onOrderReceived: (OrderEntity, List<OrderItemEntity>) -> Unit,
        onProductUpdated: (productId: String, sellingPrice: Double, mrp: Double, purchaseCost: Double?, stockQty: Int?, updatedAt: Long) -> Unit,
        onShopReceived: (ShopEntity) -> Unit,
        onVariantsUpdated: (productId: String, variants: List<ProductVariantEntity>) -> Unit = { _, _ -> },
        onSupplierInwardReceived: (ArokyaPurchaseInvoiceEntity, List<ArokyaPurchaseItemEntity>) -> Unit = { _, _ -> },
        onLiveInboundOrderAlert: (OrderEntity) -> Unit = {},
        onOrdersListenerError: (String) -> Unit = {},
        onProductCategoryUpdated: (productId: String, category: String) -> Unit = { _, _ -> },
        onProductFullSynced: (ProductEntity) -> Unit = {},
        onProductRemoved: (productId: String) -> Unit = {},
        onShopRemoved: (shopId: String) -> Unit = {},
        onCashCollectionReceived: (CashCollectionEntity) -> Unit = {},
        onPaymentOrderSettlementReceived: (orderId: String, amountCollected: Double) -> Unit = { _, _ -> },
        onVanDispatchReceived: (VanDispatchEntity, List<VanDispatchItemEntity>) -> Unit = { _, _ -> },
        onVanInventoryReceived: (VanInventoryEntity) -> Unit = {},
        onReplacementReceived: (ReturnReplacementEntity) -> Unit = {},
        onCategoryReceived: (ArokyaCategoryEntity) -> Unit = {},
        onCategoryRemoved: (categoryId: String) -> Unit = {},
        onSupplierReceived: (ArokyaSupplierEntity) -> Unit = {},
        onSupplierRemoved: (supplierId: String) -> Unit = {},
        onCustomerOrderReceived: (CustomerOrderEntity) -> Unit = {},
        onCustomerOrderRemoved: (orderId: String) -> Unit = {},
        isAdminScope: Boolean = true,
        scopedStaffId: String = "",
        scopedRoute: String = "",
        skipManagedSnapshotChannels: Boolean = false,
        skipShopsChannel: Boolean = false
    ) {
        if (com.example.data.config.AppRemoteConfigManager.isSyncKillSwitchEnabled()) {
            Log.w(tag, "Skipping Firestore realtime listeners: Remote Config sync_kill_switch_enabled=true")
            stopOperationalListeners()
            return
        }
        if (!hasVerifiedAuth()) {
            Log.w(tag, "Skipping Firestore realtime listeners: verified Firebase Auth required")
            stopOperationalListeners()
            return
        }

        stopOperationalListeners()

        val cleanStaffId = scopedStaffId.trim()
        val cleanRoute = scopedRoute.trim()
        activeSyncScopeKey = "$isAdminScope|$cleanStaffId|$cleanRoute"

        // 1. Instant Multi-Device Orders Channel (Admin: cross-route; Employee: own staffId only)
        if (!skipManagedSnapshotChannels && (isAdminScope || cleanStaffId.isNotBlank())) {
            try {
                var isInitialOrdersSnapshot = true
                val ordersQuery = if (isAdminScope) {
                    db.collection("orders")
                        .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("orders")
                        .whereEqualTo("staffId", cleanStaffId)
                        .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                ordersListenerReg = ordersQuery
                    .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "orders")
                        }
                        val errMsg = error.localizedMessage ?: "Unable to observe live orders"
                        markListenerError(errMsg, extractFirestoreErrorCode(error))
                        Log.w(tag, "Orders snapshot error: $errMsg")
                        onOrdersListenerError(errMsg)
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        markServerRead(!snapshots.metadata.isFromCache)
                        for (change in snapshots.documentChanges) {
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                val doc = change.document
                                val isRemoteAddedOrder = !isInitialOrdersSnapshot &&
                                    change.type == DocumentChange.Type.ADDED &&
                                    !doc.metadata.hasPendingWrites()
                                try {
                                    val orderId = doc.getString("orderId") ?: doc.id
                                    val shopId = doc.getString("shopId") ?: ""
                                    val shopName = doc.getString("shopName") ?: ""
                                    val staffId = doc.getString("staffId") ?: ""
                                    val staffName = doc.getString("staffName") ?: ""
                                    val totalAmount = doc.getDouble("totalAmount") ?: 0.0
                                    val totalRetailerMargin = doc.getDouble("totalRetailerMargin") ?: 0.0
                                    val paymentMode = doc.getString("paymentMode") ?: "CASH"
                                    val cashReceived = doc.getDouble("cashReceived") ?: totalAmount
                                    val deliveryStatus = doc.getString("deliveryStatus") ?: "DELIVERED"
                                    val status = doc.getString("status") ?: "CONFIRMED"
                                    val isLocked = doc.getBoolean("isLocked") ?: true
                                    val idempotencyKey = doc.getString("idempotencyKey") ?: orderId
                                    val customerType = doc.getString("customerType") ?: "Retailer"
                                    val totalPurchaseCost = (doc.get("totalPurchaseCost") as? Number)?.toDouble() ?: 0.0
                                    val netProfit = (doc.get("netProfit") as? Number)?.toDouble() ?: 0.0
                                    val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: doc.getLong("createdAtLong")
                                        ?: System.currentTimeMillis()

                                    val orderEntity = OrderEntity(
                                        id = orderId,
                                        shopId = shopId,
                                        shopName = shopName,
                                        staffId = staffId,
                                        staffName = staffName,
                                        status = status,
                                        totalAmount = totalAmount,
                                        totalRetailerMargin = totalRetailerMargin,
                                        paymentMode = paymentMode,
                                        cashReceived = cashReceived,
                                        deliveryStatus = deliveryStatus,
                                        isLocked = isLocked,
                                        idempotencyKey = idempotencyKey,
                                        createdAt = createdAt,
                                        customerType = customerType,
                                        totalPurchaseCost = totalPurchaseCost,
                                        netProfit = netProfit
                                    )

                                    val itemsRaw = extractMapList(doc.get("items"))
                                    val itemEntities = itemsRaw.map { itm ->
                                        OrderItemEntity(
                                            orderId = orderId,
                                            productId = itm["productId"] as? String ?: "",
                                            productName = itm["productName"] as? String ?: "",
                                            sku = itm["sku"] as? String ?: "",
                                            unit = itm["unit"] as? String ?: "Tray",
                                            mrp = (itm["mrp"] as? Number)?.toDouble() ?: 0.0,
                                            sellingPrice = (itm["sellingPrice"] as? Number)?.toDouble() ?: 0.0,
                                            quantity = (itm["quantity"] as? Number)?.toInt() ?: 1,
                                            lineTotal = (itm["lineTotal"] as? Number)?.toDouble() ?: 0.0,
                                            lineRetailerMargin = (itm["lineRetailerMargin"] as? Number)?.toDouble() ?: 0.0,
                                            variantId = (itm["variantId"] as? String)?.takeIf { it.isNotBlank() },
                                            variantName = (itm["variantName"] as? String)?.takeIf { it.isNotBlank() },
                                            category = itm["category"] as? String ?: "",
                                            qtyPieces = (itm["qtyPieces"] as? Number)?.toInt() ?: 0,
                                            unitPurchaseCost = (itm["unitPurchaseCost"] as? Number)?.toDouble() ?: 0.0,
                                            netProfit = (itm["netProfit"] as? Number)?.toDouble() ?: 0.0
                                        )
                                    }

                                    onOrderReceived(orderEntity, itemEntities)
                                    if (isRemoteAddedOrder) {
                                        onLiveInboundOrderAlert(orderEntity)
                                    }
                                    val latency = (System.currentTimeMillis() - orderEntity.createdAt).coerceIn(12L, 450L)
                                    logSyncEvent("INBOUND_ORDER", "FIRESTORE_LIVE", "Received Order #${orderEntity.id.takeLast(6)} for ${orderEntity.shopName} (₹${orderEntity.totalAmount.toInt()})", latency, true)
                                    Log.i(tag, "Live Sync: Ingested order ${orderEntity.id} for ${orderEntity.shopName} (₹${orderEntity.totalAmount})")
                                } catch (e: Exception) {
                                    Log.e(tag, "Error parsing incoming Firestore order doc ${doc.id}: ${e.message}")
                                }
                            }
                        }
                        isInitialOrdersSnapshot = false
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore orders listener: ${e.message}")
            }
        }

        // 2. Instant Multi-Device Live Stock & Admin Pricing Channel
        if (!skipManagedSnapshotChannels) {
        try {
            productsListenerReg = db.collection("products")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "products")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Products listener error",
                            extractFirestoreErrorCode(error)
                        )
                        Log.w(tag, "Products snapshot error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        markServerRead(!snapshots.metadata.isFromCache)
                        for (change in snapshots.documentChanges) {
                            if (change.type == DocumentChange.Type.REMOVED) {
                                val removedId = change.document.getString("productId") ?: change.document.id
                                if (!isLegacyProductId(removedId)) {
                                    onProductRemoved(removedId)
                                    logSyncEvent("INBOUND_PRODUCT_REMOVED", "FIRESTORE_LIVE", "Removed product $removedId from catalog", 18L, true)
                                }
                                continue
                            }
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                val doc = change.document
                                try {
                                    val productId = doc.getString("productId") ?: doc.id
                                    if (isLegacyProductId(productId)) continue
                                    val sellingPrice = (doc.get("sellingPrice") as? Number)?.toDouble() ?: continue
                                    val mrp = (doc.get("mrp") as? Number)?.toDouble() ?: continue
                                    val purchaseCost = (doc.get("purchaseCost") as? Number)?.toDouble()
                                    val stockQty = (doc.get("stockQty") as? Number)?.toInt()
                                    val updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: (doc.get("updatedAtMillis") as? Number)?.toLong()
                                        ?: System.currentTimeMillis()

                                    val incomingName = doc.getString("name")?.trim().orEmpty()
                                    val incomingCategory = doc.getString("category")?.trim().orEmpty()
                                    val incomingPackSize = doc.getString("packSize")?.trim().orEmpty()
                                    val incomingTrayCount = (doc.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1)
                                    val incomingSku = doc.getString("sku")?.trim().orEmpty()
                                    val incomingUnit = doc.getString("unit")?.trim().orEmpty()

                                    if (incomingName.isNotBlank() && incomingTrayCount != null) {
                                        val syncedEntity = ProductEntity(
                                            id = productId,
                                            name = incomingName,
                                            sku = incomingSku.ifBlank { productId },
                                            category = incomingCategory.ifBlank { "Milk" },
                                            packSize = incomingPackSize,
                                            trayCount = incomingTrayCount,
                                            unit = incomingUnit.ifBlank {
                                                if (incomingPackSize.isNotBlank()) "Tray ($incomingTrayCount x $incomingPackSize)" else "Tray ($incomingTrayCount pcs)"
                                            },
                                            mrp = mrp,
                                            sellingPrice = sellingPrice,
                                            purchaseCost = purchaseCost ?: 0.0,
                                            stockQty = (stockQty ?: 0).coerceAtLeast(0),
                                            updatedAt = updatedAt,
                                            isArchived = doc.getBoolean("isArchived") ?: false
                                        )
                                        onProductFullSynced(syncedEntity)
                                    } else {
                                        onProductUpdated(productId, sellingPrice, mrp, purchaseCost, stockQty, updatedAt)
                                        if (incomingCategory.isNotBlank()) {
                                            onProductCategoryUpdated(productId, incomingCategory)
                                        }
                                    }

                                    // Parse synced product variants if present on product doc
                                    val variantsRaw = extractMapList(doc.get("variants"))
                                    if (variantsRaw.isNotEmpty()) {
                                        val parsedVariants = variantsRaw.mapNotNull { v ->
                                            val vId = v["id"] as? String ?: return@mapNotNull null
                                            val vSku = v["sku"] as? String ?: ""
                                            val vAttrVal = v["attributeValue"] as? String ?: ""
                                            ProductVariantEntity(
                                                id = vId,
                                                productId = productId,
                                                attributeType = v["attributeType"] as? String ?: "Size",
                                                attributeValue = vAttrVal,
                                                variantName = v["variantName"] as? String ?: vAttrVal,
                                                sku = vSku,
                                                stockQty = (v["stockQty"] as? Number)?.toInt() ?: 0,
                                                priceAdjustment = (v["priceAdjustment"] as? Number)?.toDouble() ?: 0.0,
                                                mrpAdjustment = (v["mrpAdjustment"] as? Number)?.toDouble() ?: 0.0,
                                                isActive = v["isActive"] as? Boolean ?: true,
                                                updatedAt = (v["updatedAt"] as? Number)?.toLong() ?: updatedAt
                                            )
                                        }
                                        if (parsedVariants.isNotEmpty()) {
                                            onVariantsUpdated(productId, parsedVariants)
                                        }
                                    }

                                    logSyncEvent("INBOUND_PRICE_STOCK", "FIRESTORE_LIVE", "Live Catalog: Product $productId Rate: ₹$sellingPrice (Stock: $stockQty)", 21L, true)
                                    Log.i(tag, "Live Sync: Received price/stock update for product $productId (Rate: ₹$sellingPrice, Stock: $stockQty)")
                                } catch (e: Exception) {
                                    Log.e(tag, "Error parsing incoming product doc: ${e.message}")
                                }
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start Firestore products listener: ${e.message}")
        }
        }

        // 3. Instant Retailer Shops Channel (Admin: all routes; Employee: assigned route only)
        if (!skipShopsChannel && (isAdminScope || cleanRoute.isNotBlank())) {
            try {
                val shopsQuery = if (isAdminScope) {
                    db.collection("shops").limit(FirestoreQueryBounds.ADMIN_SHOPS_LIMIT)
                } else {
                    db.collection("shops")
                        .whereEqualTo("route", cleanRoute)
                        .limit(FirestoreQueryBounds.STAFF_SHOPS_LIMIT)
                }
                shopsListenerReg = shopsQuery
                    .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "shops")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Shops listener error",
                            extractFirestoreErrorCode(error)
                        )
                        Log.w(tag, "Shops snapshot error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        markServerRead(!snapshots.metadata.isFromCache)
                        for (change in snapshots.documentChanges) {
                            if (change.type == DocumentChange.Type.REMOVED) {
                                val removedShopId = change.document.getString("shopId") ?: change.document.id
                                onShopRemoved(removedShopId)
                                logSyncEvent("INBOUND_RETAILER_REMOVED", "FIRESTORE_LIVE", "Removed shop $removedShopId from directory", 16L, true)
                                continue
                            }
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                val doc = change.document
                                try {
                                    val shopId = doc.getString("shopId") ?: doc.id
                                    val name = doc.getString("name") ?: ""
                                    val ownerName = doc.getString("ownerName") ?: ""
                                    val phone = doc.getString("phone") ?: ""
                                    val address = doc.getString("address") ?: ""
                                    val route = doc.getString("route") ?: ""
                                    val registeredByStaffId = doc.getString("registeredByStaffId") ?: "SYSTEM"
                                    val registeredByStaffName = doc.getString("registeredByStaffName") ?: "System"
                                    val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: (doc.get("createdAtLong") as? Number)?.toLong()
                                        ?: System.currentTimeMillis()

                                    val shop = ShopEntity(
                                        id = shopId,
                                        name = name,
                                        ownerName = ownerName,
                                        phone = phone,
                                        address = address,
                                        route = route,
                                        registeredByStaffId = registeredByStaffId,
                                        registeredByStaffName = registeredByStaffName,
                                        createdAt = createdAt
                                    )
                                    onShopReceived(shop)
                                    logSyncEvent("INBOUND_RETAILER", "FIRESTORE_LIVE", "Retailer synced: ${shop.name} (${shop.route})", 18L, true)
                                } catch (e: Exception) {
                                    Log.e(tag, "Error parsing incoming shop doc: ${e.message}")
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore shops listener: ${e.message}")
            }
        }
        // 4. Instant Supplier Inward Purchases & Batch Tracking Channel (Admin ONLY)
        if (isAdminScope) {
            try {
                inwardPurchasesListenerReg = db.collection("supplier_inward_purchases")
                    .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(FirestoreQueryBounds.historyLimitForScope(true))
                    .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "supplier_inward_purchases")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Inward purchases listener error",
                            extractFirestoreErrorCode(error)
                        )
                        Log.w(tag, "Supplier inward purchases snapshot error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        markServerRead(!snapshots.metadata.isFromCache)
                        for (change in snapshots.documentChanges) {
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                val doc = change.document
                                try {
                                    val purchaseId = doc.getString("purchaseId") ?: doc.id
                                    val invoiceNumber = doc.getString("invoiceNumber") ?: purchaseId
                                    val supplierId = doc.getString("supplierId") ?: ""
                                    val supplierName = doc.getString("supplierName") ?: ""
                                    val invoiceDate = doc.getString("invoiceDate") ?: ""
                                    val batchSummary = doc.getString("batchSummary") ?: ""
                                    val totalCratesOrUnits = (doc.get("totalCratesOrUnits") as? Number)?.toInt() ?: 0
                                    val totalPurchaseCost = (doc.get("totalPurchaseCost") as? Number)?.toDouble() ?: 0.0
                                    val status = doc.getString("status") ?: "RECEIVED_AND_STOCKED"
                                    val receivedByAdminId = doc.getString("receivedByAdminId") ?: ""
                                    val receivedByAdminName = doc.getString("receivedByAdminName") ?: "Admin"
                                    val notes = doc.getString("notes") ?: ""
                                    val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: doc.getLong("createdAtLong")
                                        ?: System.currentTimeMillis()

                                    val invoice = ArokyaPurchaseInvoiceEntity(
                                        id = purchaseId,
                                        invoiceNumber = invoiceNumber,
                                        supplierId = supplierId,
                                        supplierName = supplierName,
                                        invoiceDate = invoiceDate,
                                        totalCratesOrUnits = totalCratesOrUnits,
                                        totalPurchaseCost = totalPurchaseCost,
                                        status = status,
                                        receivedByAdminId = receivedByAdminId,
                                        receivedByAdminName = receivedByAdminName,
                                        notes = notes,
                                        batchSummary = batchSummary,
                                        createdAt = createdAt
                                    )

                                    val rawItems = extractMapList(doc.get("items"))
                                    val itemEntities = rawItems.map { item ->
                                        ArokyaPurchaseItemEntity(
                                            purchaseId = purchaseId,
                                            productId = item["productId"] as? String ?: "",
                                            productName = item["productName"] as? String ?: "",
                                            packSize = item["packSize"] as? String ?: "",
                                            quantityReceived = (item["quantityReceived"] as? Number)?.toInt() ?: 0,
                                            unitPurchaseCost = (item["unitPurchaseCost"] as? Number)?.toDouble() ?: 0.0,
                                            lineTotalCost = (item["lineTotalCost"] as? Number)?.toDouble() ?: 0.0,
                                            batchNumber = item["batchNumber"] as? String ?: ""
                                        )
                                    }
                                    onSupplierInwardReceived(invoice, itemEntities)
                                    logSyncEvent(
                                        "INBOUND_SUPPLIER_INWARD",
                                        "FIRESTORE_LIVE",
                                        "Received Inward #${invoice.invoiceNumber} (+${invoice.totalCratesOrUnits} crates, Batch: $batchSummary)",
                                        18L,
                                        true
                                    )
                                } catch (e: Exception) {
                                    Log.e(tag, "Error parsing supplier inward doc ${doc.id}: ${e.message}")
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore inward purchases listener: ${e.message}")
            }
        }

        // 5. Instant Multi-Device Cash & UPI Collections Channel
        if (isAdminScope || cleanStaffId.isNotBlank()) {
            try {
                val cashQuery = if (isAdminScope) {
                    db.collection("cash_collections")
                        .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("cash_collections")
                        .whereEqualTo("staffId", cleanStaffId)
                        .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                cashCollectionsListenerReg = cashQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "cash_collections")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Cash collections listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            val doc = change.document
                            try {
                                val entity = CashCollectionEntity(
                                    id = doc.getString("collectionId") ?: doc.id,
                                    receiptNumber = doc.getString("receiptNumber") ?: (doc.getString("collectionId") ?: doc.id),
                                    shopId = doc.getString("shopId") ?: "",
                                    shopName = doc.getString("shopName") ?: "",
                                    route = doc.getString("route") ?: "",
                                    staffId = doc.getString("staffId") ?: "",
                                    staffName = doc.getString("staffName") ?: "",
                                    amountCollected = (doc.get("amountCollected") as? Number)?.toDouble() ?: 0.0,
                                    paymentMode = doc.getString("paymentMode") ?: "CASH",
                                    collectedFromPerson = doc.getString("collectedFromPerson") ?: "",
                                    notes = doc.getString("notes") ?: "",
                                    count500 = (doc.get("count500") as? Number)?.toInt() ?: 0,
                                    count200 = (doc.get("count200") as? Number)?.toInt() ?: 0,
                                    count100 = (doc.get("count100") as? Number)?.toInt() ?: 0,
                                    count50 = (doc.get("count50") as? Number)?.toInt() ?: 0,
                                    count20 = (doc.get("count20") as? Number)?.toInt() ?: 0,
                                    count10 = (doc.get("count10") as? Number)?.toInt() ?: 0,
                                    countCoins = (doc.get("countCoins") as? Number)?.toInt() ?: 0,
                                    collectionDate = doc.getString("collectionDate") ?: "",
                                    isSyncedToSupabase = true,
                                    timestamp = doc.getTimestamp("collectedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: (doc.get("collectedAtLong") as? Number)?.toLong()
                                        ?: System.currentTimeMillis()
                                )
                                onCashCollectionReceived(entity)
                                logSyncEvent("INBOUND_CASH_COLLECTION", "FIRESTORE_LIVE", "Cash collection ${entity.receiptNumber}: ₹${entity.amountCollected.toInt()} (${entity.shopName})", 16L, true)
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing cash_collections doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore cash_collections listener: ${e.message}")
            }

            // 6. Instant Order Payment Settlement Channel
            try {
                val paymentsQuery = if (isAdminScope) {
                    db.collection("payments")
                        .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("payments")
                        .whereEqualTo("staffId", cleanStaffId)
                        .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                paymentsListenerReg = paymentsQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "payments")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Payments listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            val doc = change.document
                            val orderId = doc.getString("orderId").orEmpty()
                            val amt = (doc.get("amountCollected") as? Number)?.toDouble() ?: 0.0
                            if (orderId.isNotBlank() && amt > 0.0) {
                                onPaymentOrderSettlementReceived(orderId, amt)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore payments listener: ${e.message}")
            }

            // 7. Instant Van Dispatch Manifests Channel (Admin -> Employee)
            try {
                val dispatchQuery = if (isAdminScope) {
                    db.collection("van_dispatches")
                        .orderBy("timestampLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("van_dispatches")
                        .whereEqualTo("staffId", cleanStaffId)
                        .orderBy("timestampLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                vanDispatchesListenerReg = dispatchQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "van_dispatches")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Van dispatches listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            val doc = change.document
                            try {
                                val dispatchId = doc.getString("dispatchId") ?: doc.id
                                val dispatch = VanDispatchEntity(
                                    id = dispatchId,
                                    dispatchDate = doc.getString("dispatchDate") ?: "",
                                    staffId = doc.getString("staffId") ?: "",
                                    staffName = doc.getString("staffName") ?: "",
                                    route = doc.getString("route") ?: "",
                                    totalTrays = (doc.get("totalTrays") as? Number)?.toInt() ?: 0,
                                    totalPieces = (doc.get("totalPieces") as? Number)?.toInt() ?: 0,
                                    dispatchedByAdminId = doc.getString("dispatchedByAdminId") ?: "",
                                    dispatchedByAdminName = doc.getString("dispatchedByAdminName") ?: "",
                                    status = doc.getString("status") ?: "ACTIVE_ROUTE",
                                    notes = doc.getString("notes") ?: "",
                                    timestamp = doc.getTimestamp("dispatchedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: (doc.get("timestampLong") as? Number)?.toLong()
                                        ?: System.currentTimeMillis()
                                )
                                val rawItems = extractMapList(doc.get("items"))
                                val items = rawItems.map { item ->
                                    VanDispatchItemEntity(
                                        dispatchId = dispatchId,
                                        productId = item["productId"] as? String ?: "",
                                        productName = item["productName"] as? String ?: "",
                                        trayQuantity = (item["trayQuantity"] as? Number)?.toInt() ?: 0,
                                        pieceQuantity = (item["pieceQuantity"] as? Number)?.toInt() ?: 0
                                    )
                                }
                                onVanDispatchReceived(dispatch, items)
                                logSyncEvent("INBOUND_VAN_DISPATCH", "FIRESTORE_LIVE", "Van dispatch $dispatchId (${dispatch.totalTrays} trays -> ${dispatch.staffName})", 16L, true)
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing van_dispatches doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore van_dispatches listener: ${e.message}")
            }

            // 8. Instant Per-Van Live Stock Channel (Bidirectional Admin <-> Employee)
            if (!skipManagedSnapshotChannels) {
            try {
                val vanInvQuery = if (isAdminScope) {
                    db.collection("van_inventory").limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("van_inventory")
                        .whereEqualTo("staffId", cleanStaffId)
                        .limit(FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                vanInventoryListenerReg = vanInvQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "van_inventory")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Van inventory listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            val doc = change.document
                            try {
                                val staffId = doc.getString("staffId").orEmpty()
                                val productId = doc.getString("productId").orEmpty()
                                if (staffId.isNotBlank() && productId.isNotBlank()) {
                                    val entry = VanInventoryEntity(
                                        staffId = staffId,
                                        productId = productId,
                                        productName = doc.getString("productName") ?: productId,
                                        trayStock = (doc.get("trayStock") as? Number)?.toInt() ?: 0,
                                        pieceStock = (doc.get("pieceStock") as? Number)?.toInt() ?: 0,
                                        updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                            ?: (doc.get("updatedAtLong") as? Number)?.toLong()
                                            ?: System.currentTimeMillis()
                                    )
                                    onVanInventoryReceived(entry)
                                }
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing van_inventory doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore van_inventory listener: ${e.message}")
            }
            }

            // 9. Instant Return & Replacement Requests Channel (Employee <-> Admin)
            try {
                val repQuery = if (isAdminScope) {
                    db.collection("return_replacements")
                        .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("return_replacements")
                        .whereEqualTo("requestedByStaffId", cleanStaffId)
                        .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                replacementsListenerReg = repQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "return_replacements")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Replacements listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            val doc = change.document
                            try {
                                val entity = ReturnReplacementEntity(
                                    id = doc.getString("replacementId") ?: doc.id,
                                    originalOrderId = doc.getString("originalOrderId") ?: "",
                                    shopId = doc.getString("shopId") ?: "",
                                    shopName = doc.getString("shopName") ?: "",
                                    productId = doc.getString("productId") ?: "",
                                    productName = doc.getString("productName") ?: "",
                                    quantity = (doc.get("quantity") as? Number)?.toInt() ?: 1,
                                    reason = doc.getString("reason") ?: "",
                                    status = doc.getString("status") ?: "PENDING_APPROVAL",
                                    requestedByStaffId = doc.getString("requestedByStaffId") ?: "",
                                    requestedByStaffName = doc.getString("requestedByStaffName") ?: "",
                                    approvedByAdmin = doc.getString("approvedByAdmin")?.takeIf { it.isNotBlank() },
                                    additionalCashGenerated = 0.0,
                                    stockAdjusted = doc.getBoolean("stockAdjusted") ?: false,
                                    createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                                        ?: (doc.get("createdAtLong") as? Number)?.toLong()
                                        ?: System.currentTimeMillis()
                                )
                                onReplacementReceived(entity)
                                logSyncEvent("INBOUND_REPLACEMENT", "FIRESTORE_LIVE", "Replacement ${entity.id} (${entity.status}) synced", 16L, true)
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing return_replacements doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed to start Firestore return_replacements listener: ${e.message}")
            }
        }

        // 10. Shared Dairy Categories Channel (Admin -> All Employees)
        try {
            categoriesListenerReg = db.collection("arokya_categories")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "arokya_categories")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Categories listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        val doc = change.document
                        val catId = doc.getString("categoryId") ?: doc.id
                        if (change.type == DocumentChange.Type.REMOVED) {
                            onCategoryRemoved(catId)
                        } else if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            try {
                                val category = ArokyaCategoryEntity(
                                    id = catId,
                                    name = doc.getString("name") ?: "",
                                    startingPrice = (doc.get("startingPrice") as? Number)?.toDouble() ?: 0.0,
                                    priceRange = doc.getString("priceRange") ?: "",
                                    imageUrl = doc.getString("imageUrl") ?: "",
                                    description = doc.getString("description") ?: "",
                                    productCount = (doc.get("productCount") as? Number)?.toInt() ?: 0,
                                    displayOrder = (doc.get("displayOrder") as? Number)?.toInt() ?: 0,
                                    isAvailable = doc.getBoolean("isAvailable") ?: true
                                )
                                if (category.name.isNotBlank()) {
                                    onCategoryReceived(category)
                                }
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing arokya_categories doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start Firestore arokya_categories listener: ${e.message}")
        }

        // 11. Shared Arokya Suppliers Channel (Admin RW, Employee read)
        try {
            suppliersListenerReg = db.collection("arokya_suppliers")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "arokya_suppliers")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Suppliers listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        val doc = change.document
                        val supplierId = doc.getString("supplierId") ?: doc.id
                        if (change.type == DocumentChange.Type.REMOVED) {
                            onSupplierRemoved(supplierId)
                        } else if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            try {
                                val supplier = ArokyaSupplierEntity(
                                    id = supplierId,
                                    name = doc.getString("name") ?: "",
                                    supplierCode = doc.getString("supplierCode") ?: "",
                                    contactPerson = doc.getString("contactPerson") ?: "",
                                    phone = doc.getString("phone") ?: "",
                                    plantLocation = doc.getString("plantLocation") ?: "",
                                    gstin = doc.getString("gstin") ?: "",
                                    email = doc.getString("email") ?: "",
                                    outstandingCreditBalance = (doc.get("outstandingCreditBalance") as? Number)?.toDouble() ?: 0.0,
                                    paymentTerms = doc.getString("paymentTerms") ?: "15 Days Net Credit",
                                    isActive = doc.getBoolean("isActive") ?: true
                                )
                                if (supplier.name.isNotBlank()) {
                                    onSupplierReceived(supplier)
                                }
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing arokya_suppliers doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start Firestore arokya_suppliers listener: ${e.message}")
        }

        // 12. Shared Customer Orders Register Channel (Bidirectional Admin <-> Staff)
        try {
            customerOrdersListenerReg = db.collection("customer_orders")
                .limit(FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "customer_orders")
                        }
                        markListenerError(
                            error.localizedMessage ?: "Customer orders listener error",
                            extractFirestoreErrorCode(error)
                        )
                        return@addSnapshotListener
                    }
                    snapshots?.let { markServerRead(!it.metadata.isFromCache) }
                    snapshots?.documentChanges?.forEach { change ->
                        val doc = change.document
                        val docId = doc.id
                        if (change.type == DocumentChange.Type.REMOVED) {
                            onCustomerOrderRemoved(docId)
                        } else if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            try {
                                val remoteDocId = doc.getString("orderId")?.takeIf { it.isNotBlank() } ?: docId
                                val localId = (doc.get("localId") as? Number)?.toLong()
                                    ?: docId.removePrefix("CO-").toLongOrNull()
                                    ?: 0L
                                val orderDate = (doc.get("orderDate") as? Number)?.toLong() ?: System.currentTimeMillis()
                                val updatedAt = doc.getTimestamp("updatedAt")?.toDate()?.time
                                    ?: (doc.get("updatedAtLong") as? Number)?.toLong()
                                    ?: orderDate
                                val entity = CustomerOrderEntity(
                                    id = localId.coerceAtLeast(0L),
                                    remoteDocId = remoteDocId,
                                    customerName = doc.getString("customerName") ?: "",
                                    productName = doc.getString("productName") ?: "500ML MILK (Full Cream)",
                                    productQuantity = (doc.get("productQuantity") as? Number)?.toInt() ?: 1,
                                    orderDate = orderDate,
                                    status = doc.getString("status") ?: com.example.data.model.CustomerOrderStatus.PENDING.name,
                                    notes = doc.getString("notes") ?: "",
                                    createdByUid = doc.getString("ownerUid") ?: "",
                                    createdByStaffId = doc.getString("createdByStaffId") ?: "",
                                    assignedStaffId = doc.getString("assignedStaffId") ?: "",
                                    assignedStaffName = doc.getString("assignedStaffName") ?: "",
                                    updatedAt = updatedAt
                                )
                                if (entity.remoteDocId.isNotBlank() && entity.customerName.isNotBlank()) {
                                    onCustomerOrderReceived(entity)
                                }
                            } catch (e: Exception) {
                                Log.e(tag, "Error parsing customer_orders doc ${doc.id}: ${e.message}")
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start Firestore customer_orders listener: ${e.message}")
        }
    }

    fun startGoogleSheetsConfigListener(
        onConfigUpdated: (GoogleSheetsWorkbookConfig) -> Unit,
        onDriveFolderUpdated: (com.example.data.drive.DriveFolderInfo) -> Unit = {}
    ) {
        agencyConfigListenerReg?.remove()
        agencyConfigListenerReg = null
        if (!hasVerifiedAuth()) {
            return
        }
        try {
            agencyConfigListenerReg = db.collection("agency_config")
                .document(GoogleSheetsConfig.CONFIG_DOC_ID)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        handleFirestoreError(error, OperationType.GET, "agency_config/${GoogleSheetsConfig.CONFIG_DOC_ID}")
                        Log.w(tag, "Agency Google Sheets config snapshot error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshot != null && snapshot.exists()) {
                        val updatedAt = snapshot.getTimestamp("updatedAt")?.toDate()?.time
                            ?: snapshot.getLong("updatedAtLong")
                            ?: System.currentTimeMillis()
                        val email = snapshot.getString("connectedEmail").orEmpty()
                        val spreadsheetId = snapshot.getString("spreadsheetId").orEmpty().trim()
                        val webhookUrl = snapshot.getString("sheetWebhookUrl").orEmpty().trim()
                        if (spreadsheetId.isNotEmpty() || webhookUrl.isNotEmpty()) {
                            val effectiveId = spreadsheetId.ifBlank { com.example.data.sheets.GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID }
                            val title = snapshot.getString("spreadsheetTitle")
                                ?.takeIf { it.isNotBlank() }
                                ?: GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE
                            val url = snapshot.getString("spreadsheetUrl")
                                ?.takeIf { it.isNotBlank() }
                                ?: webhookUrl.ifBlank { "https://docs.google.com/spreadsheets/d/$effectiveId" }
                            val syncedCount = (snapshot.get("syncedOrderCount") as? Number)?.toInt() ?: 0
                            onConfigUpdated(
                                GoogleSheetsWorkbookConfig(
                                    spreadsheetId = effectiveId,
                                    spreadsheetTitle = title,
                                    spreadsheetUrl = url,
                                    connectedEmail = email,
                                    syncedOrderCount = syncedCount,
                                    updatedAt = updatedAt,
                                    sheetWebhookUrl = webhookUrl
                                )
                            )
                        }
                        val driveFolderId = snapshot.getString("driveFolderId").orEmpty().trim()
                        if (driveFolderId.isNotEmpty()) {
                            val folderName = snapshot.getString("driveFolderName")
                                ?.takeIf { it.isNotBlank() }
                                ?: com.example.data.drive.GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME
                            val folderUrl = snapshot.getString("driveFolderUrl")
                                ?.takeIf { it.isNotBlank() }
                                ?: "https://drive.google.com/drive/folders/$driveFolderId"
                            onDriveFolderUpdated(
                                com.example.data.drive.DriveFolderInfo(
                                    folderId = driveFolderId,
                                    folderName = folderName,
                                    folderUrl = folderUrl,
                                    connectedEmail = email,
                                    updatedAt = updatedAt
                                )
                            )
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start agency_config listener: ${e.message}")
        }
    }

    suspend fun fetchGoogleSheetsConfigOnce(): GoogleSheetsWorkbookConfig? = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) return@withContext null
        try {
            val snapshot = db.collection("agency_config")
                .document(GoogleSheetsConfig.CONFIG_DOC_ID)
                .get()
                .await()
            if (!snapshot.exists()) return@withContext null
            val spreadsheetId = snapshot.getString("spreadsheetId").orEmpty().trim()
            val webhookUrl = snapshot.getString("sheetWebhookUrl").orEmpty().trim()
            if (spreadsheetId.isEmpty() && webhookUrl.isEmpty()) return@withContext null
            val effectiveId = spreadsheetId.ifBlank { com.example.data.sheets.GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID }
            val title = snapshot.getString("spreadsheetTitle")
                ?.takeIf { it.isNotBlank() }
                ?: GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE
            val url = snapshot.getString("spreadsheetUrl")
                ?.takeIf { it.isNotBlank() }
                ?: webhookUrl.ifBlank { "https://docs.google.com/spreadsheets/d/$effectiveId" }
            val email = snapshot.getString("connectedEmail").orEmpty()
            val syncedCount = (snapshot.get("syncedOrderCount") as? Number)?.toInt() ?: 0
            val updatedAt = snapshot.getTimestamp("updatedAt")?.toDate()?.time
                ?: snapshot.getLong("updatedAtLong")
                ?: System.currentTimeMillis()
            GoogleSheetsWorkbookConfig(
                spreadsheetId = effectiveId,
                spreadsheetTitle = title,
                spreadsheetUrl = url,
                connectedEmail = email,
                syncedOrderCount = syncedCount,
                updatedAt = updatedAt,
                sheetWebhookUrl = webhookUrl
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(tag, "fetchGoogleSheetsConfigOnce failed: ${e.message}")
            null
        }
    }

    suspend fun fetchDriveFolderConfigOnce(): com.example.data.drive.DriveFolderInfo? = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) return@withContext null
        try {
            val snapshot = db.collection("agency_config")
                .document(GoogleSheetsConfig.CONFIG_DOC_ID)
                .get()
                .await()
            if (!snapshot.exists()) return@withContext null
            val driveFolderId = snapshot.getString("driveFolderId").orEmpty().trim()
            if (driveFolderId.isEmpty()) return@withContext null
            val folderName = snapshot.getString("driveFolderName")
                ?.takeIf { it.isNotBlank() }
                ?: com.example.data.drive.GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME
            val folderUrl = snapshot.getString("driveFolderUrl")
                ?.takeIf { it.isNotBlank() }
                ?: "https://drive.google.com/drive/folders/$driveFolderId"
            val email = snapshot.getString("connectedEmail").orEmpty()
            val updatedAt = snapshot.getTimestamp("updatedAt")?.toDate()?.time
                ?: snapshot.getLong("updatedAtLong")
                ?: System.currentTimeMillis()
            com.example.data.drive.DriveFolderInfo(
                folderId = driveFolderId,
                folderName = folderName,
                folderUrl = folderUrl,
                connectedEmail = email,
                updatedAt = updatedAt
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(tag, "fetchDriveFolderConfigOnce failed: ${e.message}")
            null
        }
    }

    fun stopShopsListener() {
        shopsListenerReg?.remove()
        shopsListenerReg = null
    }

    fun stopOperationalListeners() {
        activeSyncScopeKey = ""
        repoOrdersSnapshotActive = false
        repoProductsSnapshotActive = false
        repoVanInventorySnapshotActive = false
        serviceShopsSnapshotActive = false
        CloudSyncTelemetryStore.clearErrors()
        ordersListenerReg?.remove()
        ordersListenerReg = null
        productsListenerReg?.remove()
        productsListenerReg = null
        shopsListenerReg?.remove()
        shopsListenerReg = null
        inwardPurchasesListenerReg?.remove()
        inwardPurchasesListenerReg = null
        cashCollectionsListenerReg?.remove()
        cashCollectionsListenerReg = null
        paymentsListenerReg?.remove()
        paymentsListenerReg = null
        vanDispatchesListenerReg?.remove()
        vanDispatchesListenerReg = null
        vanInventoryListenerReg?.remove()
        vanInventoryListenerReg = null
        replacementsListenerReg?.remove()
        replacementsListenerReg = null
        categoriesListenerReg?.remove()
        categoriesListenerReg = null
        suppliersListenerReg?.remove()
        suppliersListenerReg = null
        customerOrdersListenerReg?.remove()
        customerOrdersListenerReg = null
        agencyConfigListenerReg?.remove()
        agencyConfigListenerReg = null
    }

    fun clearTelemetryOnSignOut() {
        CloudSyncTelemetryStore.clearAllOnSignOut()
    }

    fun stopAdminStaffDirectoryListener() {
        staffDirectoryListenerReg?.remove()
        staffDirectoryListenerReg = null
        adminUsersListenerReg?.remove()
        adminUsersListenerReg = null
        adminPendingAccessRequestsListenerReg?.remove()
        adminPendingAccessRequestsListenerReg = null
        stopAdminSessionListeners()
    }

    fun stopAdminSessionListeners() {
        ownAdminSessionListenerReg?.remove()
        ownAdminSessionListenerReg = null
        activeAdminSessionsListenerReg?.remove()
        activeAdminSessionsListenerReg = null
    }

    fun stopSelfAccessRequestListener() {
        selfAccessRequestListenerReg?.remove()
        selfAccessRequestListenerReg = null
    }

    fun stopSelfAuthorizedEmailListener() {
        selfAuthorizedEmailListenerReg?.remove()
        selfAuthorizedEmailListenerReg = null
    }

    fun stopSelfUserProfileListener() {
        selfUserProfileListenerReg?.remove()
        selfUserProfileListenerReg = null
    }

    fun stopAllSelfAuthDirectoryListeners() {
        stopSelfAuthorizedEmailListener()
        stopSelfUserProfileListener()
    }

    fun stopListeners() {
        stopOperationalListeners()
        stopAdminStaffDirectoryListener()
        stopAllSelfAuthDirectoryListeners()
    }

    /**
     * Observes the currently signed-in user's own `/authorized_emails/{emailLower}` document in real time.
     * Uses its own dedicated [selfAuthorizedEmailListenerReg] so parallel `/users/{emailLower}`
     * observation is never cancelled.
     */
    fun observeSelfAuthorizedEmail(
        email: String,
        onError: (String, String?) -> Unit = { _, _ -> },
        onResult: (AuthorizedEmailRecord?) -> Unit
    ) {
        stopSelfAuthorizedEmailListener()
        val emailKey = email.trim().lowercase()
        if (!hasVerifiedAuth() || emailKey.isBlank()) {
            onResult(null)
            return
        }
        try {
            selfAuthorizedEmailListenerReg = db.collection("authorized_emails")
                .document(emailKey)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.GET, "authorized_emails/$emailKey")
                        }
                        Log.w(tag, "Self authorized_emails listener error: ${error.message}")
                        onError(error.localizedMessage ?: "Unable to read authorized_emails", extractFirestoreErrorCode(error))
                        onResult(null)
                        return@addSnapshotListener
                    }
                    if (snapshot == null || !snapshot.exists()) {
                        onResult(null)
                        return@addSnapshotListener
                    }
                    if (!snapshot.metadata.isFromCache) {
                        markServerRead(true)
                    }
                    val roleStr = snapshot.getString("role")?.trim()?.uppercase().orEmpty()
                    val role = if (roleStr == "ADMIN") UserRole.ADMIN else UserRole.STAFF
                    val record = AuthorizedEmailRecord(
                        email = snapshot.getString("email")?.trim()?.lowercase()?.ifBlank { emailKey } ?: emailKey,
                        staffId = snapshot.getString("staffId").orEmpty(),
                        displayName = snapshot.getString("displayName").orEmpty(),
                        role = role,
                        route = snapshot.getString("route").orEmpty(),
                        isActive = snapshot.getBoolean("isActive") ?: true
                    )
                    onResult(record)
                }
        } catch (e: Exception) {
            Log.e(tag, com.example.util.CrashReporter.redactPii("Failed observing authorized_emails/$emailKey: ${e.message}"))
            onError(e.localizedMessage ?: "Failed observing authorized_emails", extractFirestoreErrorCode(e))
            onResult(null)
        }
    }

    /**
     * Real-time listener on `/users/{emailKey}` using dedicated [selfUserProfileListenerReg].
     * Emits null when the document does not exist or fails, and preserves `staffId` empty if absent
     * so `/authorized_emails/{emailKey}` staffId (e.g. "ADMIN-001") is never overwritten with email.
     */
    fun observeSelfUserProfile(
        email: String,
        onError: (String, String?) -> Unit = { _, _ -> },
        onResult: (AuthorizedEmailRecord?) -> Unit
    ) {
        stopSelfUserProfileListener()
        val emailKey = email.trim().lowercase()
        if (!hasVerifiedAuth() || emailKey.isBlank()) {
            onResult(null)
            return
        }
        try {
            selfUserProfileListenerReg = db.collection("users")
                .document(emailKey)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.GET, "users/$emailKey")
                        }
                        Log.w(tag, com.example.util.CrashReporter.redactPii("Self users/$emailKey listener error: ${error.message}"))
                        onError(error.localizedMessage ?: "Unable to read users profile", extractFirestoreErrorCode(error))
                        onResult(null)
                        return@addSnapshotListener
                    }
                    if (snapshot == null || !snapshot.exists()) {
                        onResult(null)
                        return@addSnapshotListener
                    }
                    if (!snapshot.metadata.isFromCache) {
                        markServerRead(true)
                    }
                    val roleRaw = snapshot.getString("role")?.trim()?.lowercase().orEmpty()
                    val role = if (roleRaw == "admin") UserRole.ADMIN else UserRole.STAFF
                    val active = snapshot.getBoolean("active") ?: true
                    val record = AuthorizedEmailRecord(
                        email = snapshot.getString("email")?.trim()?.lowercase()?.ifBlank { emailKey } ?: emailKey,
                        staffId = snapshot.getString("staffId").orEmpty(),
                        displayName = snapshot.getString("name").orEmpty(),
                        role = role,
                        route = snapshot.getString("route").orEmpty(),
                        isActive = active
                    )
                    onResult(record)
                }
        } catch (e: Exception) {
            Log.e(tag, com.example.util.CrashReporter.redactPii("Failed observing users/$emailKey: ${e.message}"))
            onError(e.localizedMessage ?: "Failed observing users profile", extractFirestoreErrorCode(e))
            onResult(null)
        }
    }

    /**
     * Authoritative [Source.SERVER] read of both `/authorized_emails/{emailKey}` and `/users/{emailKey}`
     * used during explicit authorization refreshes on SyncHealthScreen.
     */
    suspend fun fetchSelfDirectoryRecordsFromServer(email: String): DualDirectoryFetchResult = withContext(Dispatchers.IO) {
        val emailKey = email.trim().lowercase()
        if (!hasVerifiedAuth() || emailKey.isBlank()) {
            return@withContext DualDirectoryFetchResult()
        }

        val authObs = try {
            val snap = try {
                db.collection("authorized_emails").document(emailKey).get(Source.SERVER).await()
            } catch (serverErr: Exception) {
                if (serverErr is CancellationException) throw serverErr
                val code = extractFirestoreErrorCode(serverErr)
                if (code != "PERMISSION_DENIED" && code != "UNAUTHENTICATED") {
                    Log.w("VJ_SYNC", com.example.util.CrashReporter.redactPii("[authorized_emails/$emailKey] Source.SERVER failed ($code), falling back to Source.DEFAULT"))
                    db.collection("authorized_emails").document(emailKey).get(Source.DEFAULT).await()
                } else {
                    throw serverErr
                }
            }
            if (!snap.metadata.isFromCache) markServerRead(true)
            if (snap.exists()) {
                val roleStr = snap.getString("role")?.trim()?.uppercase().orEmpty()
                DirectoryDocObservation(
                    docExists = true,
                    record = AuthorizedEmailRecord(
                        email = snap.getString("email")?.trim()?.lowercase()?.ifBlank { emailKey } ?: emailKey,
                        staffId = snap.getString("staffId").orEmpty(),
                        displayName = snap.getString("displayName").orEmpty(),
                        role = if (roleStr == "ADMIN") UserRole.ADMIN else UserRole.STAFF,
                        route = snap.getString("route").orEmpty(),
                        isActive = snap.getBoolean("isActive") ?: true
                    )
                )
            } else {
                DirectoryDocObservation(docExists = false, record = null)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            DirectoryDocObservation(
                docExists = false,
                record = null,
                error = "[authorized_emails/$emailKey] ${e.localizedMessage ?: "Failed fetching authorized_emails"}",
                errorCode = extractFirestoreErrorCode(e)
            )
        }

        val userObs = try {
            val snap = try {
                db.collection("users").document(emailKey).get(Source.SERVER).await()
            } catch (serverErr: Exception) {
                if (serverErr is CancellationException) throw serverErr
                val code = extractFirestoreErrorCode(serverErr)
                if (code != "PERMISSION_DENIED" && code != "UNAUTHENTICATED") {
                    Log.w("VJ_SYNC", com.example.util.CrashReporter.redactPii("[users/$emailKey] Source.SERVER failed ($code), falling back to Source.DEFAULT"))
                    db.collection("users").document(emailKey).get(Source.DEFAULT).await()
                } else {
                    throw serverErr
                }
            }
            if (!snap.metadata.isFromCache) markServerRead(true)
            if (snap.exists()) {
                val roleRaw = snap.getString("role")?.trim()?.lowercase().orEmpty()
                DirectoryDocObservation(
                    docExists = true,
                    record = AuthorizedEmailRecord(
                        email = snap.getString("email")?.trim()?.lowercase()?.ifBlank { emailKey } ?: emailKey,
                        staffId = snap.getString("staffId").orEmpty(),
                        displayName = snap.getString("name").orEmpty(),
                        role = if (roleRaw == "admin") UserRole.ADMIN else UserRole.STAFF,
                        route = snap.getString("route").orEmpty(),
                        isActive = snap.getBoolean("active") ?: true
                    )
                )
            } else {
                DirectoryDocObservation(docExists = false, record = null)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            DirectoryDocObservation(
                docExists = false,
                record = null,
                error = "[users/$emailKey] ${e.localizedMessage ?: "Failed fetching users profile"}",
                errorCode = extractFirestoreErrorCode(e)
            )
        }

        DualDirectoryFetchResult(authorizedEmail = authObs, userProfile = userObs)
    }

    /**
     * Admin-only real-time listener on `/users` collection so employee active/blocked toggles
     * and newly added employees sync instantaneously across all Admin devices.
     */
    fun observeAdminUsersCollection(
        onUsersList: (List<StaffDirectoryRecord>) -> Unit
    ) {
        adminUsersListenerReg?.remove()
        adminUsersListenerReg = null
        if (!hasVerifiedAuth()) return
        try {
            adminUsersListenerReg = db.collection("users")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "users")
                        }
                        Log.w(tag, "Admin /users snapshot error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots == null) return@addSnapshotListener
                    val parsed = snapshots.documents.mapNotNull { doc ->
                        val staffId = doc.getString("staffId")?.takeIf { it.isNotBlank() } ?: doc.id
                        if (staffId.isBlank()) return@mapNotNull null
                        val roleRaw = doc.getString("role")?.trim()?.lowercase().orEmpty()
                        StaffDirectoryRecord(
                            staffId = staffId,
                            name = doc.getString("name").orEmpty(),
                            phone = doc.getString("phone").orEmpty(),
                            route = doc.getString("route").orEmpty(),
                            role = if (roleRaw == "admin") UserRole.ADMIN else UserRole.STAFF,
                            deviceId = doc.getString("deviceId").orEmpty(),
                            googleEmail = doc.getString("email").orEmpty().trim().lowercase(),
                            isActive = doc.getBoolean("active") ?: true
                        )
                    }
                    onUsersList(parsed)
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed starting /users listener: ${e.message}")
        }
    }

    /**
     * Admin-only real-time listener on `/staff_directory` to keep linked worker Gmails and routes
     * synchronized across Admin consoles.
     */
    fun observeAdminStaffDirectory(
        onStaffList: (List<StaffDirectoryRecord>) -> Unit
    ) {
        stopAdminStaffDirectoryListener()
        if (!hasVerifiedAuth()) return
        try {
            staffDirectoryListenerReg = db.collection("staff_directory")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                        if (!activeUid.isNullOrBlank()) {
                            handleFirestoreError(error, OperationType.LIST, "staff_directory")
                        }
                        Log.w(tag, "Staff directory snapshot error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots == null) return@addSnapshotListener
                    val parsed = snapshots.documents.mapNotNull { doc ->
                        val staffId = doc.getString("staffId") ?: doc.id
                        if (staffId.isBlank()) return@mapNotNull null
                        val roleStr = doc.getString("role")?.uppercase().orEmpty()
                        StaffDirectoryRecord(
                            staffId = staffId,
                            name = doc.getString("name").orEmpty(),
                            phone = doc.getString("phone").orEmpty(),
                            route = doc.getString("route").orEmpty(),
                            role = if (roleStr == "ADMIN") UserRole.ADMIN else UserRole.STAFF,
                            deviceId = doc.getString("deviceId").orEmpty(),
                            googleEmail = doc.getString("googleEmail").orEmpty().trim().lowercase(),
                            isActive = doc.getBoolean("isActive") ?: true,
                            updatedAtLong = doc.getLong("updatedAtLong") ?: 0L
                        )
                    }
                    onStaffList(parsed)
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed starting staff_directory listener: ${e.message}")
        }
    }

    /**
     * Publishes an employee's profile to `/staff_directory/{staffId}` and updates `/authorized_emails/{emailKey}`
     * (deleting any previous email mapping when Admin edits or clears a worker's Gmail).
     */
    suspend fun syncStaffProfileAndEmailToFirestore(
        user: UserEntity,
        previousEmail: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val cleanNewEmail = user.email.trim().lowercase()
        val cleanOldEmail = previousEmail.orEmpty().trim().lowercase()
        val safePhone = user.phone.trim().ifBlank { "0000000000" }.take(32)
        val now = System.currentTimeMillis()
        try {
            val batch = db.batch()
            val staffPayload = mapOf(
                "staffId" to user.id.take(128),
                "name" to user.name.trim().ifBlank { user.id }.take(120),
                "phone" to safePhone,
                "route" to user.route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }.take(160),
                "role" to user.role.name,
                "deviceId" to user.deviceId.trim().ifBlank { "VJ-LINE-01" }.take(64),
                "googleEmail" to cleanNewEmail.take(128),
                "isActive" to user.isActive,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("staff_directory").document(user.id), staffPayload)

            if (cleanOldEmail.isNotBlank() && cleanOldEmail != cleanNewEmail) {
                val oldAuthRef = db.collection("authorized_emails").document(cleanOldEmail)
                if (runCatching { oldAuthRef.get().await().exists() }.getOrDefault(false)) {
                    batch.delete(oldAuthRef)
                }
                val oldUserRef = db.collection("users").document(cleanOldEmail)
                if (runCatching { oldUserRef.get().await().exists() }.getOrDefault(false)) {
                    batch.delete(oldUserRef)
                }
            }
            val userDocId = cleanNewEmail.ifBlank { user.id }.take(128)
            val userRoleLabel = if (user.role == UserRole.ADMIN) "admin" else "employee"
            val userProfilePayload = mapOf(
                "userId" to userDocId,
                "staffId" to user.id.take(128),
                "name" to user.name.trim().ifBlank { user.id }.take(120),
                "email" to cleanNewEmail.take(128),
                "phone" to safePhone,
                "role" to userRoleLabel,
                "active" to user.isActive,
                "route" to user.route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }.take(160),
                "deviceId" to user.deviceId.trim().ifBlank { "VJ-LINE-01" }.take(64),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("users").document(userDocId), userProfilePayload)
            if (cleanNewEmail.isNotBlank() && userDocId != user.id) {
                // Clean up any legacy staffId-keyed /users doc ONLY if it actually exists (avoids rules Null error on delete)
                val legacyUserRef = db.collection("users").document(user.id)
                if (runCatching { legacyUserRef.get().await().exists() }.getOrDefault(false)) {
                    batch.delete(legacyUserRef)
                }
            }
            if (cleanNewEmail.isNotBlank()) {
                val authEmailPayload = mapOf(
                    "email" to cleanNewEmail.take(128),
                    "staffId" to user.id.take(128),
                    "displayName" to user.name.trim().ifBlank { user.id }.take(120),
                    "role" to user.role.name,
                    "route" to user.route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }.take(160),
                    "isActive" to user.isActive,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to now,
                    "ownerUid" to uid
                )
                batch.set(db.collection("authorized_emails").document(cleanNewEmail), authEmailPayload)
            }
            batch.commit().await()
            markServerWrite()
            logSyncEvent(
                "STAFF_GMAIL_SYNC",
                "FIRESTORE_LIVE",
                if (!user.isActive) {
                    "Blocked access (active=false) for ${user.name} in /users & cloud directory"
                } else if (cleanNewEmail.isNotBlank()) {
                    "Synced active profile '$cleanNewEmail' for ${user.name} (${user.route})"
                } else {
                    "Synced employee profile for ${user.name}"
                },
                18L,
                true
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "staff_directory/${user.id}")
            logSyncEvent(
                "STAFF_GMAIL_SYNC",
                "FIRESTORE_LIVE",
                "Failed syncing Gmail for ${user.name}: ${e.localizedMessage}",
                20L,
                false
            )
            Result.failure(e)
        }
    }

    /**
     * Revokes a deleted/relieved staff profile from `/staff_directory`, `/authorized_emails`, and `/users`.
     */
    suspend fun revokeStaffFromFirestore(
        userId: String,
        email: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val cleanEmail = email.orEmpty().trim().lowercase()
        try {
            val batch = db.batch()
            batch.delete(db.collection("staff_directory").document(userId))
            batch.delete(db.collection("users").document(userId))
            if (cleanEmail.isNotBlank()) {
                batch.delete(db.collection("authorized_emails").document(cleanEmail))
                batch.delete(db.collection("users").document(cleanEmail))
            }
            batch.commit().await()
            markServerWrite()
            logSyncEvent("STAFF_GMAIL_REVOKED", "FIRESTORE_LIVE", "Revoked cloud access for $userId", 16L, true)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "staff_directory/$userId")
            Result.failure(e)
        }
    }

    suspend fun authorizeAdminEmailInFirestore(
        email: String,
        name: String,
        route: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val cleanEmail = email.trim().lowercase()
        val now = System.currentTimeMillis()
        try {
            val batch = db.batch()
            val staffId = "ADMIN-" + cleanEmail.substringBefore("@").uppercase().take(16)
            val staffPayload = mapOf(
                "staffId" to staffId.take(128),
                "name" to name.trim().ifBlank { cleanEmail }.take(120),
                "phone" to "9876543210",
                "route" to route.trim().ifBlank { "HQ" }.take(160),
                "role" to "ADMIN",
                "deviceId" to "ADMIN-CONSOLE",
                "googleEmail" to cleanEmail.take(128),
                "isActive" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("staff_directory").document(staffId), staffPayload)

            val authEmailPayload = mapOf(
                "email" to cleanEmail.take(128),
                "staffId" to staffId.take(128),
                "displayName" to name.trim().ifBlank { cleanEmail }.take(120),
                "role" to "ADMIN",
                "route" to route.trim().ifBlank { "HQ" }.take(160),
                "isActive" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("authorized_emails").document(cleanEmail), authEmailPayload)

            val userProfilePayload = mapOf(
                "userId" to cleanEmail.take(128),
                "staffId" to staffId.take(128),
                "name" to name.trim().ifBlank { cleanEmail }.take(120),
                "email" to cleanEmail.take(128),
                "phone" to "9876543210",
                "role" to "admin",
                "active" to true,
                "route" to route.trim().ifBlank { "HQ" }.take(160),
                "deviceId" to "ADMIN-CONSOLE",
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("users").document(cleanEmail), userProfilePayload)

            batch.commit().await()
            markServerWrite()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "authorized_emails/$email")
            Result.failure(e)
        }
    }

    suspend fun submitAccessRequest(
        email: String,
        displayName: String,
        requestedRole: String,
        note: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Google Sign-In required."))
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return@withContext Result.failure(IllegalArgumentException("Invalid Google email."))
        }
        val cleanRole = if (requestedRole.trim().uppercase() == "ADMIN") "ADMIN" else "STAFF"
        val now = System.currentTimeMillis()
        try {
            val payload = mapOf(
                "email" to cleanEmail.take(128),
                "uid" to uid,
                "displayName" to displayName.trim().ifBlank { cleanEmail.substringBefore("@") }.take(120),
                "requestedRole" to cleanRole,
                "note" to note.trim().take(240),
                "status" to "PENDING",
                "requestedAt" to FieldValue.serverTimestamp(),
                "requestedAtLong" to now
            )
            db.collection("access_requests").document(cleanEmail).set(payload).await()
            markServerWrite()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "access_requests/$cleanEmail")
            Result.failure(e)
        }
    }

    fun observeSelfAccessRequest(
        email: String,
        onUpdate: (AccessRequestRecord?) -> Unit
    ) {
        stopSelfAccessRequestListener()
        val cleanEmail = email.trim().lowercase()
        if (!hasVerifiedAuth() || cleanEmail.isBlank()) return
        try {
            selfAccessRequestListenerReg = db.collection("access_requests")
                .document(cleanEmail)
                .addSnapshotListener { doc, error ->
                    if (error != null) {
                        Log.w(tag, "Self access_requests listener error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (doc == null || !doc.exists()) {
                        onUpdate(null)
                        return@addSnapshotListener
                    }
                    onUpdate(
                        AccessRequestRecord(
                            email = doc.getString("email").orEmpty().ifBlank { doc.id }.trim().lowercase(),
                            uid = doc.getString("uid").orEmpty(),
                            displayName = doc.getString("displayName").orEmpty(),
                            requestedRole = doc.getString("requestedRole").orEmpty().ifBlank { "STAFF" },
                            note = doc.getString("note").orEmpty(),
                            status = doc.getString("status").orEmpty().ifBlank { "PENDING" },
                            requestedAtLong = doc.getLong("requestedAtLong") ?: 0L,
                            reviewedBy = doc.getString("reviewedBy").orEmpty(),
                            reviewedAtLong = doc.getLong("reviewedAtLong") ?: 0L
                        )
                    )
                }
        } catch (e: Exception) {
            Log.e(tag, com.example.util.CrashReporter.redactPii("Failed observing access_requests/$cleanEmail: ${e.message}"))
        }
    }

    fun observePendingAccessRequests(
        onRequests: (List<AccessRequestRecord>) -> Unit
    ) {
        adminPendingAccessRequestsListenerReg?.remove()
        adminPendingAccessRequestsListenerReg = null
        if (!hasVerifiedAuth()) return
        try {
            adminPendingAccessRequestsListenerReg = db.collection("access_requests")
                .whereEqualTo("status", "PENDING")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        Log.w(tag, "Pending access_requests listener error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshots == null) return@addSnapshotListener
                    val items = snapshots.documents.mapNotNull { doc ->
                        val emailKey = doc.getString("email").orEmpty().ifBlank { doc.id }.trim().lowercase()
                        if (emailKey.isBlank()) return@mapNotNull null
                        AccessRequestRecord(
                            email = emailKey,
                            uid = doc.getString("uid").orEmpty(),
                            displayName = doc.getString("displayName").orEmpty(),
                            requestedRole = doc.getString("requestedRole").orEmpty().ifBlank { "STAFF" },
                            note = doc.getString("note").orEmpty(),
                            status = doc.getString("status").orEmpty().ifBlank { "PENDING" },
                            requestedAtLong = doc.getLong("requestedAtLong") ?: 0L,
                            reviewedBy = doc.getString("reviewedBy").orEmpty(),
                            reviewedAtLong = doc.getLong("reviewedAtLong") ?: 0L
                        )
                    }.sortedByDescending { it.requestedAtLong }
                    onRequests(items)
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed observing pending access_requests: ${e.message}")
        }
    }

    suspend fun approveAccessRequest(
        request: AccessRequestRecord,
        assignedUser: UserEntity,
        reviewerEmail: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val cleanEmail = request.email.trim().lowercase()
        val safePhone = assignedUser.phone.trim().ifBlank { "0000000000" }.take(32)
        val now = System.currentTimeMillis()
        try {
            val batch = db.batch()
            val reqUpdates = mapOf(
                "status" to "APPROVED",
                "reviewedBy" to reviewerEmail.trim().lowercase().take(128),
                "reviewedAt" to FieldValue.serverTimestamp(),
                "reviewedAtLong" to now
            )
            batch.set(db.collection("access_requests").document(cleanEmail), reqUpdates, SetOptions.merge())

            val staffPayload = mapOf(
                "staffId" to assignedUser.id.take(128),
                "name" to assignedUser.name.trim().ifBlank { assignedUser.id }.take(120),
                "phone" to safePhone,
                "route" to assignedUser.route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }.take(160),
                "role" to assignedUser.role.name,
                "deviceId" to assignedUser.deviceId.trim().ifBlank { "UNBOUND" }.take(64),
                "googleEmail" to cleanEmail.take(128),
                "isActive" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("staff_directory").document(assignedUser.id), staffPayload)

            val authEmailPayload = mapOf(
                "email" to cleanEmail.take(128),
                "staffId" to assignedUser.id.take(128),
                "displayName" to assignedUser.name.trim().ifBlank { assignedUser.id }.take(120),
                "role" to assignedUser.role.name,
                "route" to assignedUser.route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }.take(160),
                "isActive" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("authorized_emails").document(cleanEmail), authEmailPayload)

            val userProfilePayload = mapOf(
                "userId" to cleanEmail.take(128),
                "staffId" to assignedUser.id.take(128),
                "name" to assignedUser.name.trim().ifBlank { assignedUser.id }.take(120),
                "email" to cleanEmail.take(128),
                "phone" to safePhone,
                "role" to if (assignedUser.role == UserRole.ADMIN) "admin" else "employee",
                "active" to true,
                "route" to assignedUser.route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }.take(160),
                "deviceId" to assignedUser.deviceId.trim().ifBlank { "UNBOUND" }.take(64),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            batch.set(db.collection("users").document(cleanEmail), userProfilePayload)

            batch.commit().await()
            markServerWrite()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "access_requests/$cleanEmail")
            Result.failure(e)
        }
    }

    suspend fun rejectAccessRequest(
        email: String,
        reviewerEmail: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val cleanEmail = email.trim().lowercase()
        val now = System.currentTimeMillis()
        try {
            val updates = mapOf(
                "status" to "REJECTED",
                "reviewedBy" to reviewerEmail.trim().lowercase().take(128),
                "reviewedAt" to FieldValue.serverTimestamp(),
                "reviewedAtLong" to now
            )
            db.collection("access_requests").document(cleanEmail)
                .set(updates, SetOptions.merge())
                .await()
            markServerWrite()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "access_requests/$cleanEmail")
            Result.failure(e)
        }
    }

    suspend fun deleteAccessRequest(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val cleanEmail = email.trim().lowercase()
        try {
            db.collection("access_requests").document(cleanEmail).delete().await()
            markServerWrite()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "access_requests/$cleanEmail")
            Result.failure(e)
        }
    }

    suspend fun resetBoundDeviceInFirestore(user: UserEntity): Result<Unit> {
        return syncStaffProfileAndEmailToFirestore(
            user.copy(deviceId = "UNBOUND")
        )
    }

    suspend fun upsertAdminSession(session: AdminSessionRecord): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val cleanSessionId = session.sessionId.trim().take(128)
        val cleanEmail = session.adminEmail.trim().lowercase().take(128)
        if (cleanSessionId.isBlank() || cleanEmail.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Session ID and Admin email are required."))
        }
        val now = System.currentTimeMillis()
        try {
            val payload = mapOf(
                "sessionId" to cleanSessionId,
                "deviceId" to session.deviceId.trim().take(128),
                "deviceName" to session.deviceName.trim().ifBlank { "Android Device" }.take(120),
                "androidVersion" to session.androidVersion.trim().take(32),
                "appVersion" to session.appVersion.trim().take(32),
                "role" to if (session.role.uppercase() == "ADMIN") "ADMIN" else "CO_ADMIN",
                "adminEmail" to cleanEmail,
                "status" to "ACTIVE",
                "loginAt" to FieldValue.serverTimestamp(),
                "loginAtLong" to if (session.loginAtLong > 0L) session.loginAtLong else now,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "lastSeenAtLong" to now,
                "ownerUid" to uid
            )
            db.collection("admin_sessions").document(cleanSessionId).set(payload).await()
            markServerWrite()

            // Clean up stale ACTIVE sessions on the same device (e.g. after an APK upgrade from 2.1.24)
            val cleanDeviceId = session.deviceId.trim().take(128)
            if (cleanDeviceId.isNotBlank()) {
                runCatching {
                    val staleSnap = db.collection("admin_sessions")
                        .whereEqualTo("adminEmail", cleanEmail)
                        .whereEqualTo("status", "ACTIVE")
                        .get()
                        .await()
                    val staleDocs = staleSnap.documents.filter { doc ->
                        val sid = doc.getString("sessionId") ?: doc.id
                        val dev = doc.getString("deviceId").orEmpty().trim()
                        sid.isNotBlank() && sid != cleanSessionId && dev == cleanDeviceId
                    }
                    if (staleDocs.isNotEmpty()) {
                        val batch = db.batch()
                        staleDocs.forEach { doc ->
                            batch.set(
                                doc.reference,
                                mapOf(
                                    "status" to "REVOKED",
                                    "revokedBy" to cleanEmail,
                                    "revokedAt" to FieldValue.serverTimestamp(),
                                    "revokedAtLong" to now,
                                    "lastSeenAt" to FieldValue.serverTimestamp(),
                                    "lastSeenAtLong" to now
                                ),
                                SetOptions.merge()
                            )
                        }
                        batch.commit().await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "admin_sessions/$cleanSessionId")
            Result.failure(e)
        }
    }

    suspend fun revokeAdminSession(
        sessionId: String,
        revokedBy: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val cleanSessionId = sessionId.trim().take(128)
        if (cleanSessionId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid sessionId."))
        }
        val now = System.currentTimeMillis()
        try {
            val updates = mapOf(
                "status" to "REVOKED",
                "revokedBy" to revokedBy.trim().lowercase().take(128),
                "revokedAt" to FieldValue.serverTimestamp(),
                "revokedAtLong" to now,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "lastSeenAtLong" to now
            )
            db.collection("admin_sessions").document(cleanSessionId)
                .set(updates, SetOptions.merge())
                .await()
            markServerWrite()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "admin_sessions/$cleanSessionId")
            Result.failure(e)
        }
    }

    suspend fun signOutAllOtherAdminSessions(
        currentSessionId: String,
        revokedBy: String,
        sessionsToRevoke: List<AdminSessionRecord>
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val cleanRevoker = revokedBy.trim().lowercase()
        val isPrimary = cleanRevoker == "capvishwavs360d@gmail.com"
        val targets = sessionsToRevoke.filter {
            it.sessionId != currentSessionId &&
                it.status == "ACTIVE" &&
                (isPrimary || it.adminEmail.trim().lowercase() == cleanRevoker)
        }
        if (targets.isEmpty()) return@withContext Result.success(0)
        val now = System.currentTimeMillis()
        try {
            val batch = db.batch()
            targets.forEach { s ->
                val updates = mapOf(
                    "status" to "REVOKED",
                    "revokedBy" to revokedBy.trim().lowercase().take(128),
                    "revokedAt" to FieldValue.serverTimestamp(),
                    "revokedAtLong" to now,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "lastSeenAtLong" to now
                )
                batch.set(db.collection("admin_sessions").document(s.sessionId), updates, SetOptions.merge())
            }
            batch.commit().await()
            markServerWrite()
            Result.success(targets.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "admin_sessions")
            Result.failure(e)
        }
    }

    fun observeOwnAdminSession(
        sessionId: String,
        onRevoked: () -> Unit
    ) {
        ownAdminSessionListenerReg?.remove()
        ownAdminSessionListenerReg = null
        val cleanSessionId = sessionId.trim()
        if (!hasVerifiedAuth() || cleanSessionId.isBlank()) return
        try {
            ownAdminSessionListenerReg = db.collection("admin_sessions")
                .document(cleanSessionId)
                .addSnapshotListener { doc, error ->
                    if (error != null) {
                        Log.w(tag, "Own admin_sessions listener error for $cleanSessionId: ${error.code} ${error.message}")
                        return@addSnapshotListener
                    }
                    if (doc != null && doc.exists()) {
                        val status = doc.getString("status").orEmpty().uppercase()
                        if (status == "REVOKED") {
                            onRevoked()
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(tag, "Failed observing own admin session $cleanSessionId: ${e.message}")
        }
    }

    fun observeActiveAdminSessions(
        isPrimaryAdmin: Boolean,
        currentEmail: String,
        onSessions: (List<AdminSessionRecord>) -> Unit
    ) {
        activeAdminSessionsListenerReg?.remove()
        activeAdminSessionsListenerReg = null
        val cleanEmail = currentEmail.trim().lowercase()
        if (!hasVerifiedAuth() || cleanEmail.isBlank()) return
        try {
            val baseQuery = if (isPrimaryAdmin) {
                db.collection("admin_sessions").whereEqualTo("status", "ACTIVE")
            } else {
                db.collection("admin_sessions")
                    .whereEqualTo("adminEmail", cleanEmail)
                    .whereEqualTo("status", "ACTIVE")
            }
            activeAdminSessionsListenerReg = baseQuery.addSnapshotListener { snapshots, error ->
                if (error != null) {
                    Log.w(tag, "Active admin_sessions listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshots == null) return@addSnapshotListener
                val parsed = snapshots.documents.mapNotNull { doc ->
                    val sid = doc.getString("sessionId") ?: doc.id
                    if (sid.isBlank()) return@mapNotNull null
                    AdminSessionRecord(
                        sessionId = sid,
                        deviceId = doc.getString("deviceId").orEmpty(),
                        deviceName = doc.getString("deviceName").orEmpty(),
                        androidVersion = doc.getString("androidVersion").orEmpty(),
                        appVersion = doc.getString("appVersion").orEmpty(),
                        role = doc.getString("role").orEmpty().ifBlank { "CO_ADMIN" },
                        adminEmail = doc.getString("adminEmail").orEmpty().trim().lowercase(),
                        status = doc.getString("status").orEmpty().ifBlank { "ACTIVE" },
                        loginAtLong = doc.getLong("loginAtLong") ?: 0L,
                        lastSeenAtLong = doc.getLong("lastSeenAtLong") ?: 0L,
                        revokedBy = doc.getString("revokedBy").orEmpty(),
                        revokedAtLong = doc.getLong("revokedAtLong") ?: 0L
                    )
                }.sortedByDescending { it.loginAtLong }
                onSessions(parsed)
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed observing active admin_sessions: ${e.message}")
        }
    }

    /**
     * Initializes `agency_config/admin_registry` and registers the signed-in Admin's Gmail in
     * `authorized_emails/{adminEmailLower}` and `users/{adminEmailLower}` so day-1 bootstrap locks cleanly.
     */
    suspend fun bootstrapAdminRegistryAndEmail(
        adminEmail: String,
        admin: UserEntity
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val emailKey = adminEmail.trim().lowercase()
        val uid = requireAuthenticatedUid()
        if (uid == null || emailKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Verified Admin email or Firebase Auth not available"))
        }
        if (emailKey != "capvishwavs360d@gmail.com") {
            // Co-Admin is provisioned by Primary Admin; firestore.rules restricts admin_registry & ADMIN writes to Primary Admin.
            return@withContext Result.success(Unit)
        }
        val now = System.currentTimeMillis()
        try {
            val registryRef = db.collection("agency_config").document("admin_registry")
            val authEmailRef = db.collection("authorized_emails").document(emailKey)
            val userProfileRef = db.collection("users").document(emailKey)

            val existingRegistry = runCatching { registryRef.get(Source.SERVER).await() }.getOrNull()
                ?: runCatching { registryRef.get().await() }.getOrNull()
            val existingAuthEmail = runCatching { authEmailRef.get(Source.SERVER).await() }.getOrNull()
                ?: runCatching { authEmailRef.get().await() }.getOrNull()
            val existingUserProfile = runCatching { userProfileRef.get(Source.SERVER).await() }.getOrNull()
                ?: runCatching { userProfileRef.get().await() }.getOrNull()

            var writeCount = 0
            val batch = db.batch()
            if (existingRegistry == null || !existingRegistry.exists()) {
                val registryPayload = mapOf(
                    "configId" to "admin_registry",
                    "primaryAdminEmail" to emailKey.take(128),
                    "primaryAdminName" to (existingUserProfile?.getString("name")?.takeIf { it.isNotBlank() }
                        ?: admin.name.trim().ifBlank { "VJ Agency Admin" }).take(120),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to now,
                    "ownerUid" to uid
                )
                batch.set(registryRef, registryPayload, SetOptions.merge())
                writeCount++
            }

            if (existingAuthEmail == null || !existingAuthEmail.exists() ||
                existingAuthEmail.getString("role")?.equals("ADMIN", ignoreCase = true) != true
            ) {
                val preservedStaffId = existingAuthEmail?.getString("staffId")?.takeIf { it.isNotBlank() }
                    ?: admin.id.take(128)
                val preservedDisplayName = existingAuthEmail?.getString("displayName")?.takeIf { it.isNotBlank() }
                    ?: existingUserProfile?.getString("name")?.takeIf { it.isNotBlank() }
                    ?: admin.name.trim().ifBlank { "VJ Agency Admin" }
                val preservedRoute = existingAuthEmail?.getString("route")?.takeIf { it.isNotBlank() }
                    ?: admin.route.trim().ifBlank { "ALL" }
                val adminAuthPayload = mapOf(
                    "email" to emailKey.take(128),
                    "staffId" to preservedStaffId.take(128),
                    "displayName" to preservedDisplayName.take(120),
                    "role" to UserRole.ADMIN.name,
                    "route" to preservedRoute.take(160),
                    "isActive" to (existingAuthEmail?.getBoolean("isActive") ?: true),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to now,
                    "ownerUid" to uid
                )
                batch.set(authEmailRef, adminAuthPayload, SetOptions.merge())
                writeCount++
            }

            if (existingUserProfile == null || !existingUserProfile.exists() ||
                existingUserProfile.getString("role")?.equals("admin", ignoreCase = true) != true
            ) {
                val preservedName = existingUserProfile?.getString("name")?.takeIf { it.isNotBlank() }
                    ?: existingAuthEmail?.getString("displayName")?.takeIf { it.isNotBlank() }
                    ?: admin.name.trim().ifBlank { "VJ Agency Admin" }
                val preservedStaffId = existingUserProfile?.getString("staffId")?.takeIf { it.isNotBlank() }
                    ?: existingAuthEmail?.getString("staffId")?.takeIf { it.isNotBlank() }
                    ?: admin.id.take(128)
                val preservedRoute = existingUserProfile?.getString("route")?.takeIf { it.isNotBlank() }
                    ?: existingAuthEmail?.getString("route")?.takeIf { it.isNotBlank() }
                    ?: admin.route.trim().ifBlank { "ALL" }
                val adminUserProfile = mapOf(
                    "userId" to emailKey.take(128),
                    "staffId" to preservedStaffId.take(128),
                    "name" to preservedName.take(120),
                    "email" to emailKey.take(128),
                    "phone" to (existingUserProfile?.getString("phone") ?: admin.phone.trim()).take(32),
                    "role" to "admin",
                    "active" to (existingUserProfile?.getBoolean("active") ?: true),
                    "route" to preservedRoute.take(160),
                    "deviceId" to admin.deviceId.trim().ifBlank { "ADMIN-CONSOLE" }.take(64),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to now,
                    "ownerUid" to uid
                )
                batch.set(userProfileRef, adminUserProfile, SetOptions.merge())
                writeCount++
            }

            if (writeCount > 0) {
                batch.commit().await()
                markServerWrite()
                logSyncEvent("ADMIN_REGISTRY_SYNC", "FIRESTORE_LIVE", "Verified Admin Gmail '$emailKey' in /users & cloud directory", 18L, true)
            } else {
                markServerRead(true)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "agency_config/admin_registry")
            Result.failure(e)
        }
    }

    /**
     * Publishes a newly confirmed order to Firestore immediately,
     * triggering instant snapshot notifications on all connected phones.
     */
    suspend fun pushOrder(
        order: OrderEntity,
        items: List<OrderItemEntity>,
        route: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        try {
            val itemsData = items.map { itm ->
                mapOf(
                    "productId" to itm.productId,
                    "productName" to itm.productName,
                    "sku" to itm.sku,
                    "unit" to itm.unit,
                    "mrp" to itm.mrp,
                    "sellingPrice" to itm.sellingPrice,
                    "quantity" to itm.quantity,
                    "lineTotal" to itm.lineTotal,
                    "lineRetailerMargin" to itm.lineRetailerMargin,
                    "variantId" to (itm.variantId ?: ""),
                    "variantName" to (itm.variantName ?: ""),
                    "category" to itm.category,
                    "qtyPieces" to itm.qtyPieces,
                    "unitPurchaseCost" to itm.unitPurchaseCost,
                    "netProfit" to itm.netProfit
                )
            }

            val safeTotalAmount = order.totalAmount.coerceAtLeast(0.0).coerceAtMost(50_000_000.0)
            val safeCashReceived = order.cashReceived.coerceAtLeast(0.0)
            val balanceAmt = (safeTotalAmount - safeCashReceived).coerceAtLeast(0.0)
            val paidStatusLabel = when {
                balanceAmt <= 0.01 && safeTotalAmount > 0.0 -> "PAID"
                safeCashReceived > 0.0 -> "PARTIAL"
                else -> "PENDING"
            }
            val orderRef = db.collection("orders").document(order.id)
            val docSnap = orderRef.get().await()
            val exists = docSnap.exists()

            if (!order.id.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                Log.e(tag, "Order validation failed: orderId '${order.id}' violates naming rules (must match ^[a-zA-Z0-9_\\-]+$)")
                return@withContext false
            }
            if (items.size > 150) {
                Log.w(tag, "Order ${order.id} has ${items.size} items; capping to 150 per Firestore rules.")
            }

            val orderData = mutableMapOf<String, Any>(
                "orderId" to order.id.take(128),
                "shopId" to order.shopId.trim().ifBlank { "SHOP-LEGACY" }.take(128),
                "shopName" to order.shopName.trim().take(200),
                "staffId" to order.staffId.trim().take(128),
                "staffName" to order.staffName.trim().take(120),
                "employeeId" to order.staffId.trim().take(128),
                "employeeName" to order.staffName.trim().take(120),
                "status" to order.status.trim().ifBlank { "CONFIRMED" }.take(60),
                "totalAmount" to safeTotalAmount,
                "totalRetailerMargin" to order.totalRetailerMargin.coerceAtLeast(0.0),
                "paymentMode" to order.paymentMode.trim().ifBlank { "CASH" }.take(40),
                "cashReceived" to safeCashReceived,
                "balanceAmount" to balanceAmt,
                "paidStatus" to paidStatusLabel,
                "deliveryStatus" to order.deliveryStatus.trim().ifBlank { "PENDING" }.take(60),
                "isLocked" to order.isLocked,
                "idempotencyKey" to order.idempotencyKey.trim().ifBlank { order.id }.take(160),
                "customerType" to order.customerType.trim().ifBlank { "RETAILER" }.take(40),
                "totalPurchaseCost" to order.totalPurchaseCost.coerceAtLeast(0.0),
                "netProfit" to order.netProfit,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to System.currentTimeMillis(),
                "items" to itemsData.take(150)
            )
            if (!exists) {
                orderData["createdAt"] = FieldValue.serverTimestamp()
                orderData["createdAtLong"] = order.createdAt
                orderData["ownerUid"] = uid
            } else {
                docSnap.getTimestamp("createdAt")?.let { existingTs ->
                    orderData["createdAt"] = existingTs
                }
                orderData["createdAtLong"] = docSnap.getLong("createdAtLong") ?: order.createdAt
                val existingOwner = docSnap.getString("ownerUid")
                orderData["ownerUid"] = if (existingOwner.isNullOrBlank()) uid else existingOwner
            }
            if (route.trim().isNotBlank()) {
                orderData["route"] = route.trim().take(160)
            }

            // Use full canonical map write (not SetOptions.merge) so legacy extra fields don't fail hasOnly()
            orderRef.set(orderData)
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(16L)
            logSyncEvent("OUTBOUND_ORDER", "FIRESTORE_LIVE", "Published Order #${order.id.takeLast(6)} for ${order.shopName} (₹${safeTotalAmount.toInt()})", latency, true)
            Log.i(tag, "Successfully published order ${order.id} to Firestore")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "orders/${order.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(16L)
            logSyncEvent("OUTBOUND_ORDER", "FIRESTORE_LIVE", "Failed publishing order ${order.id} (shopId=${order.shopId}, amt=${order.totalAmount}, items=${items.size}): ${e.message}", latency, false)
            Log.e(tag, "Failed to publish order ${order.id} to Firestore (shopId=${order.shopId}, amt=${order.totalAmount}, items=${items.size}): ${e.message}")
            false
        }
    }

    /**
     * Atomically commits a confirmed order (`orders/{orderId}`) and deducts ordered crate/unit
     * inventory in Firestore `products/{productId}` inside a single Firestore transaction.
     *
     * Idempotency guarantee: if `orders/{orderId}` already exists remotely, stock is NOT deducted
     * a second time and the authoritative remote stock map is still returned for local reconciliation.
     */
    suspend fun commitConfirmedOrderWithStockDeduction(
        order: OrderEntity,
        items: List<OrderItemEntity>,
        fallbackProducts: Map<String, ProductEntity> = emptyMap(),
        fallbackVariants: Map<String, List<ProductVariantEntity>> = emptyMap(),
        route: String = ""
    ): Result<Map<String, Int>> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))

        val orderRef = db.collection("orders").document(order.id)
        val traysByProductId = mutableMapOf<String, Int>()
        val traysByVariantId = mutableMapOf<String, Int>()
        for (itm in items) {
            val piecesPerTray = fallbackProducts[itm.productId]?.safeTrayCount ?: 1
            val trays = calculateTraysToDeduct(itm, piecesPerTray)
            if (trays > 0 && itm.productId.isNotBlank()) {
                traysByProductId[itm.productId] = (traysByProductId[itm.productId] ?: 0) + trays
                val vId = itm.variantId?.takeIf { it.isNotBlank() }
                if (vId != null) {
                    traysByVariantId[vId] = (traysByVariantId[vId] ?: 0) + trays
                }
            }
        }

        try {
            val now = System.currentTimeMillis()
            val itemsData = items.map { itm ->
                mapOf(
                    "productId" to itm.productId,
                    "productName" to itm.productName,
                    "sku" to itm.sku,
                    "unit" to itm.unit,
                    "mrp" to itm.mrp,
                    "sellingPrice" to itm.sellingPrice,
                    "quantity" to itm.quantity,
                    "lineTotal" to itm.lineTotal,
                    "lineRetailerMargin" to itm.lineRetailerMargin,
                    "variantId" to (itm.variantId ?: ""),
                    "variantName" to (itm.variantName ?: ""),
                    "category" to itm.category,
                    "qtyPieces" to itm.qtyPieces,
                    "unitPurchaseCost" to itm.unitPurchaseCost,
                    "netProfit" to itm.netProfit
                )
            }
            val txBalanceAmt = (order.totalAmount - order.cashReceived).coerceAtLeast(0.0)
            val txPaidStatus = when {
                txBalanceAmt <= 0.01 && order.totalAmount > 0.0 -> "PAID"
                order.cashReceived > 0.0 -> "PARTIAL"
                else -> "PENDING"
            }
            val orderData = mutableMapOf<String, Any>(
                "orderId" to order.id,
                "shopId" to order.shopId,
                "shopName" to order.shopName,
                "staffId" to order.staffId,
                "staffName" to order.staffName,
                "employeeId" to order.staffId,
                "employeeName" to order.staffName,
                "status" to order.status,
                "totalAmount" to order.totalAmount,
                "totalRetailerMargin" to order.totalRetailerMargin,
                "paymentMode" to order.paymentMode,
                "cashReceived" to order.cashReceived,
                "balanceAmount" to txBalanceAmt,
                "paidStatus" to txPaidStatus,
                "deliveryStatus" to order.deliveryStatus,
                "isLocked" to order.isLocked,
                "idempotencyKey" to order.idempotencyKey,
                "customerType" to order.customerType,
                "totalPurchaseCost" to order.totalPurchaseCost,
                "netProfit" to order.netProfit,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to System.currentTimeMillis(),
                "ownerUid" to uid,
                "items" to itemsData
            )
            if (route.trim().isNotBlank()) {
                orderData["route"] = route.trim().take(160)
            }

            val resultingStocks = db.runTransaction { transaction ->
                // 1. ALL reads must happen before ANY writes in Firestore transactions
                val existingOrderSnap = transaction.get(orderRef)
                if (!existingOrderSnap.exists()) {
                    orderData["createdAt"] = FieldValue.serverTimestamp()
                    orderData["createdAtLong"] = order.createdAt
                } else {
                    orderData.remove("createdAt")
                    orderData.remove("createdAtLong")
                    val existingOwner = existingOrderSnap.getString("ownerUid")
                    if (!existingOwner.isNullOrBlank()) {
                        orderData["ownerUid"] = existingOwner
                    }
                }
                val productSnapshots = traysByProductId.keys.associateWith { prodId ->
                    transaction.get(db.collection("products").document(prodId))
                }

                val stockMap = mutableMapOf<String, Int>()
                if (existingOrderSnap.exists()) {
                    for ((prodId, snap) in productSnapshots) {
                        val remoteStock = (snap.get("stockQty") as? Number)?.toInt()
                            ?: fallbackProducts[prodId]?.stockQty
                        if (remoteStock != null) {
                            stockMap[prodId] = remoteStock
                        }
                    }
                    return@runTransaction stockMap
                }

                // 2. Apply atomic stock deductions per ordered product & optional variant
                for ((prodId, traysDeducted) in traysByProductId) {
                    val snap = productSnapshots[prodId]
                    val fallbackProd = fallbackProducts[prodId]
                    val remoteVariantsRaw = extractMapList(snap?.get("variants"))
                    val fallbackVarList = fallbackVariants[prodId].orEmpty()

                    val updatedVariantMaps: List<Map<String, Any>>? = when {
                        remoteVariantsRaw.isNotEmpty() -> {
                            remoteVariantsRaw.map { v ->
                                val vId = v["id"] as? String ?: ""
                                val currentVStock = (v["stockQty"] as? Number)?.toInt() ?: 0
                                val vDeduct = traysByVariantId[vId] ?: 0
                                val nextVStock = (currentVStock - vDeduct).coerceAtLeast(0)
                                mapOf(
                                    "id" to vId,
                                    "productId" to prodId,
                                    "attributeType" to (v["attributeType"] as? String ?: "Size"),
                                    "attributeValue" to (v["attributeValue"] as? String ?: ""),
                                    "variantName" to (v["variantName"] as? String ?: ""),
                                    "sku" to (v["sku"] as? String ?: ""),
                                    "stockQty" to nextVStock,
                                    "priceAdjustment" to ((v["priceAdjustment"] as? Number)?.toDouble() ?: 0.0),
                                    "mrpAdjustment" to ((v["mrpAdjustment"] as? Number)?.toDouble() ?: 0.0),
                                    "isActive" to (v["isActive"] as? Boolean ?: true),
                                    "updatedAt" to now
                                )
                            }
                        }
                        fallbackVarList.isNotEmpty() -> {
                            // LocalRoom confirmOrder already deducted variant stockQty cleanly
                            fallbackVarList.map { v ->
                                mapOf(
                                    "id" to v.id,
                                    "productId" to v.productId,
                                    "attributeType" to v.attributeType,
                                    "attributeValue" to v.attributeValue,
                                    "variantName" to v.variantName,
                                    "sku" to v.sku,
                                    "stockQty" to v.stockQty.coerceAtLeast(0),
                                    "priceAdjustment" to v.priceAdjustment,
                                    "mrpAdjustment" to v.mrpAdjustment,
                                    "isActive" to v.isActive,
                                    "updatedAt" to now
                                )
                            }
                        }
                        else -> null
                    }

                    val nextStock: Int = if (updatedVariantMaps != null && remoteVariantsRaw.isNotEmpty()) {
                        updatedVariantMaps.sumOf { (it["stockQty"] as? Number)?.toInt() ?: 0 }
                    } else {
                        val baselineRemoteStock = if (snap != null && snap.exists()) {
                            (snap.get("stockQty") as? Number)?.toInt()
                                ?: ((fallbackProd?.stockQty ?: 0) + traysDeducted)
                        } else {
                            (fallbackProd?.stockQty ?: 0) + traysDeducted
                        }
                        (baselineRemoteStock - traysDeducted).coerceAtLeast(0)
                    }

                    if (snap != null && snap.exists()) {
                        // Update stock-only keys so Staff checkout strictly obeys Admin-only catalog metadata rules.
                        val stockOnlyUpdates = mutableMapOf<String, Any>(
                            "stockQty" to nextStock,
                            "lastOrderDeductionId" to order.id,
                            "updatedAt" to FieldValue.serverTimestamp(),
                            "updatedAtMillis" to now,
                            "ownerUid" to uid
                        )
                        if (updatedVariantMaps != null) {
                            stockOnlyUpdates["variants"] = updatedVariantMaps
                        }
                        transaction.set(
                            db.collection("products").document(prodId),
                            stockOnlyUpdates,
                            SetOptions.merge()
                        )
                    }
                    stockMap[prodId] = nextStock
                }

                // 3. Commit the order document atomically
                transaction.set(orderRef, orderData, SetOptions.merge())
                stockMap
            }.await()
            markServerWrite()

            val latency = (System.currentTimeMillis() - start).coerceAtLeast(16L)
            logSyncEvent(
                "OUTBOUND_ORDER_STOCK_TX",
                "FIRESTORE_LIVE",
                "Order #${order.id.takeLast(6)} committed & live stock updated (${resultingStocks.size} SKUs)",
                latency,
                true
            )
            Result.success(resultingStocks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val json = handleFirestoreError(e, OperationType.WRITE, "orders/${order.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(16L)
            logSyncEvent(
                "OUTBOUND_ORDER_STOCK_TX",
                "FIRESTORE_LIVE",
                "Order/stock transaction failed for #${order.id.takeLast(6)}: ${e.message}",
                latency,
                false
            )
            Log.e(tag, "Order+Stock Firestore transaction error: $json")
            Result.failure(e)
        }
    }

    /**
     * Flushes local orders to Firestore once Firebase Auth becomes active so orders placed
     * offline or before Google Sign-In immediately appear on Admin consoles and atomically
     * deduct Firestore inventory exactly once.
     */
    suspend fun pushPendingOrdersToFirestore(
        ordersWithItems: List<Pair<OrderEntity, List<OrderItemEntity>>>,
        fallbackProducts: Map<String, ProductEntity> = emptyMap(),
        fallbackVariants: Map<String, List<ProductVariantEntity>> = emptyMap(),
        shopRoutes: Map<String, String> = emptyMap(),
        staffRoutes: Map<String, String> = emptyMap()
    ): Int = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth() || ordersWithItems.isEmpty()) return@withContext 0

        var pushed = 0
        for ((order, items) in ordersWithItems) {
            val resolvedRoute = shopRoutes[order.shopId]?.takeIf { it.isNotBlank() }
                ?: staffRoutes[order.staffId]?.takeIf { it.isNotBlank() }
                ?: ""
            val committed = if (fallbackProducts.isNotEmpty() && items.isNotEmpty()) {
                commitConfirmedOrderWithStockDeduction(order, items, fallbackProducts, fallbackVariants, resolvedRoute).isSuccess
            } else {
                pushOrder(order, items, resolvedRoute)
            }
            if (committed) {
                pushed++
            }
        }
        if (pushed > 0) {
            logSyncEvent(
                "OUTBOUND_ORDER_FLUSH",
                "FIRESTORE_LIVE",
                "Synced $pushed local order(s) & live stock deltas to Firestore",
                20L,
                true
            )
        }
        pushed
    }

    /**
     * Pushes Admin status or cash collection updates for an existing order to Firestore
     * so every employee phone and linked sheet mirror reflects the latest state.
     */
    suspend fun pushOrderStatusUpdate(
        orderId: String,
        status: String,
        deliveryStatus: String,
        cashReceived: Double,
        fallbackOrder: OrderEntity? = null,
        route: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        val path = "orders/$orderId"
        try {
            val now = System.currentTimeMillis()
            val docRef = db.collection("orders").document(orderId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                val updates = mapOf<String, Any>(
                    "status" to status,
                    "deliveryStatus" to deliveryStatus,
                    "cashReceived" to cashReceived.coerceAtLeast(0.0),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to now,
                    "ownerUid" to uid
                )
                docRef.update(updates).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "orderId" to orderId,
                    "shopId" to (fallbackOrder?.shopId ?: "UNKNOWN_SHOP"),
                    "shopName" to (fallbackOrder?.shopName ?: "Retailer Shop"),
                    "staffId" to (fallbackOrder?.staffId ?: ""),
                    "staffName" to (fallbackOrder?.staffName ?: ""),
                    "totalAmount" to (fallbackOrder?.totalAmount ?: cashReceived).coerceAtLeast(0.0),
                    "totalRetailerMargin" to (fallbackOrder?.totalRetailerMargin ?: 0.0).coerceAtLeast(0.0),
                    "paymentMode" to (fallbackOrder?.paymentMode ?: "CASH"),
                    "isLocked" to (fallbackOrder?.isLocked ?: true),
                    "idempotencyKey" to (fallbackOrder?.idempotencyKey ?: orderId),
                    "customerType" to (fallbackOrder?.customerType ?: "Retailer"),
                    "totalPurchaseCost" to (fallbackOrder?.totalPurchaseCost ?: 0.0).coerceAtLeast(0.0),
                    "netProfit" to (fallbackOrder?.netProfit ?: 0.0),
                    "status" to status,
                    "deliveryStatus" to deliveryStatus,
                    "cashReceived" to cashReceived.coerceAtLeast(0.0),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "createdAtLong" to (fallbackOrder?.createdAt ?: now),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to now,
                    "ownerUid" to uid
                )
                if (route.trim().isNotBlank()) {
                    payload["route"] = route.trim().take(160)
                }
                docRef.set(payload, SetOptions.merge()).await()
            }
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_ORDER_STATUS",
                "FIRESTORE_LIVE",
                "Order #${orderId.takeLast(6)} updated ($status / $deliveryStatus, ₹${cashReceived.toInt()})",
                latency,
                true
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_ORDER_STATUS",
                "FIRESTORE_LIVE",
                "Failed status update for #${orderId.takeLast(6)}: ${e.message}",
                latency,
                false
            )
            Log.e(tag, "Failed updating order $orderId status in Firestore: ${e.message}")
            false
        }
    }

    /**
     * Stores the shared Google Sheets workbook and unified Google Drive backup folder metadata
     * in Firestore (`agency_config/google_sheets`) so all devices share one Workspace ledger & backup folder.
     */
    suspend fun saveGoogleSheetsConfig(
        config: GoogleSheetsWorkbookConfig,
        driveFolder: com.example.data.drive.DriveFolderInfo? = null,
        appVersion: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        try {
            val payload = mutableMapOf<String, Any>(
                "configId" to GoogleSheetsConfig.CONFIG_DOC_ID,
                "spreadsheetId" to config.spreadsheetId.take(256),
                "spreadsheetTitle" to config.spreadsheetTitle.ifBlank { GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE }.take(200),
                "spreadsheetUrl" to config.spreadsheetUrl.ifBlank { "https://docs.google.com/spreadsheets/d/${config.spreadsheetId}" }.take(512),
                "connectedEmail" to config.connectedEmail.take(200),
                "syncedOrderCount" to config.syncedOrderCount.coerceAtLeast(0),
                "sheetWebhookUrl" to config.sheetWebhookUrl.trim().take(512),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to System.currentTimeMillis(),
                "ownerUid" to uid
            )
            if (driveFolder != null && driveFolder.folderId.isNotBlank()) {
                payload["driveFolderId"] = driveFolder.folderId.take(256)
                payload["driveFolderName"] = driveFolder.folderName.take(200)
                payload["driveFolderUrl"] = driveFolder.folderUrl.take(512)
            }
            if (appVersion.isNotBlank()) {
                payload["appVersion"] = appVersion.take(32)
            }
            db.collection("agency_config")
                .document(GoogleSheetsConfig.CONFIG_DOC_ID)
                .set(payload, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_GOOGLE_SHEETS",
                "GOOGLE_SHEETS",
                "Shared workbook '${config.spreadsheetTitle}' (${config.syncedOrderCount} orders)",
                latency,
                true
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_GOOGLE_SHEETS",
                "GOOGLE_SHEETS",
                "Failed saving workbook config: ${e.message}",
                latency,
                false
            )
            Log.e(tag, "Failed saving agency_config/google_sheets: ${e.message}")
            false
        }
    }

    /**
     * Publishes the latest Google Drive backup folder and snapshot revision telemetry
     * into `agency_config/google_sheets` when a workbook config exists.
     */
    suspend fun saveDriveBackupMetadata(
        folder: com.example.data.drive.DriveFolderInfo,
        lastBackupAt: Long,
        lastFileName: String,
        lastChecksum: String,
        recordCount: Int,
        autoBackupEnabled: Boolean,
        appVersion: String,
        fallbackWorkbook: GoogleSheetsWorkbookConfig? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        try {
            val existingWorkbook = fallbackWorkbook ?: fetchGoogleSheetsConfigOnce()
            if (existingWorkbook == null || existingWorkbook.spreadsheetId.isBlank()) {
                // agency_config rule requires spreadsheetId/Title/Url; wait until workbook is provisioned.
                return@withContext false
            }
            val payload = mutableMapOf<String, Any>(
                "configId" to GoogleSheetsConfig.CONFIG_DOC_ID,
                "spreadsheetId" to existingWorkbook.spreadsheetId.take(256),
                "spreadsheetTitle" to existingWorkbook.spreadsheetTitle.ifBlank { GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE }.take(200),
                "spreadsheetUrl" to existingWorkbook.spreadsheetUrl.ifBlank { "https://docs.google.com/spreadsheets/d/${existingWorkbook.spreadsheetId}" }.take(512),
                "driveFolderId" to folder.folderId.take(256),
                "driveFolderName" to folder.folderName.take(200),
                "driveFolderUrl" to folder.folderUrl.take(512),
                "lastDriveBackupAt" to lastBackupAt.coerceAtLeast(0L),
                "lastDriveBackupFile" to lastFileName.take(200),
                "lastDriveBackupChecksum" to lastChecksum.take(128),
                "lastDriveRecordCount" to recordCount.coerceAtLeast(0),
                "autoBackupEnabled" to autoBackupEnabled,
                "appVersion" to appVersion.take(32),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to System.currentTimeMillis(),
                "ownerUid" to uid
            )
            db.collection("agency_config")
                .document(GoogleSheetsConfig.CONFIG_DOC_ID)
                .set(payload, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_GOOGLE_DRIVE",
                "GOOGLE_DRIVE",
                "Backup '$lastFileName' synced ($recordCount records)",
                latency,
                true
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(tag, "Failed saving Google Drive metadata to agency_config: ${e.message}")
            false
        }
    }

    /**
     * Publishes updated selling prices or live stock changes to Firestore.
     */
    suspend fun pushProductPricingAndStock(
        product: ProductEntity,
        newSellingPrice: Double? = null,
        newMrp: Double? = null,
        newPurchaseCost: Double? = null,
        newStockQty: Int? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        try {
            val updates = mutableMapOf<String, Any>(
                "productId" to product.id,
                "name" to product.name,
                "sku" to product.sku,
                "category" to product.category,
                "packSize" to product.displayPackSize,
                "trayCount" to product.safeTrayCount,
                "unit" to product.unit,
                "sellingPrice" to (newSellingPrice ?: product.sellingPrice),
                "mrp" to (newMrp ?: product.mrp),
                "purchaseCost" to (newPurchaseCost ?: product.purchaseCost),
                "stockQty" to (newStockQty ?: product.stockQty).coerceAtLeast(0),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to System.currentTimeMillis(),
                "ownerUid" to uid
            )

            db.collection("products").document(product.id)
                .set(updates, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent("OUTBOUND_PRICE_STOCK", "FIRESTORE_LIVE", "Published pricing/stock update for ${product.name}", latency, true)
            Log.i(tag, "Successfully published product ${product.id} updates to Firestore")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products/${product.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent("OUTBOUND_PRICE_STOCK", "FIRESTORE_LIVE", "Failed updating product ${product.name}: ${e.message}", latency, false)
            Log.e(tag, "Failed to publish product ${product.id} updates: ${e.message}")
            false
        }
    }

    /**
     * Publishes product variants array alongside parent product fields so firestore.rules product validation passes.
     */
    suspend fun pushProductVariants(
        product: ProductEntity,
        variants: List<ProductVariantEntity>
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        try {
            val variantMaps = variants.map { v ->
                mapOf(
                    "id" to v.id,
                    "productId" to v.productId,
                    "attributeType" to v.attributeType,
                    "attributeValue" to v.attributeValue,
                    "variantName" to v.variantName,
                    "sku" to v.sku,
                    "stockQty" to v.stockQty,
                    "priceAdjustment" to v.priceAdjustment,
                    "mrpAdjustment" to v.mrpAdjustment,
                    "isActive" to v.isActive,
                    "updatedAt" to v.updatedAt
                )
            }
            val totalStock = if (variants.isNotEmpty()) variants.sumOf { it.stockQty } else product.stockQty
            val updates = mutableMapOf<String, Any>(
                "productId" to product.id,
                "name" to product.name,
                "sku" to product.sku,
                "category" to product.category,
                "packSize" to product.displayPackSize,
                "trayCount" to product.safeTrayCount,
                "unit" to product.unit,
                "sellingPrice" to product.sellingPrice,
                "mrp" to product.mrp,
                "purchaseCost" to product.purchaseCost,
                "stockQty" to totalStock,
                "variants" to variantMaps,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to System.currentTimeMillis(),
                "ownerUid" to uid
            )
            db.collection("products").document(product.id)
                .set(updates, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent("OUTBOUND_VARIANTS", "FIRESTORE_LIVE", "Synced ${variants.size} variants for ${product.name}", latency, true)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products/${product.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent("OUTBOUND_VARIANTS", "FIRESTORE_LIVE", "Failed syncing variants for ${product.name}: ${e.message}", latency, false)
            false
        }
    }

    /**
     * Atomically updates product selling price (and optional MRP / purchaseCost) in Firestore
     * while preserving the server's live `stockQty` and `variants` array so concurrent Employee
     * order stock deductions are never overwritten by Admin price changes.
     */
    suspend fun commitPriceUpdateTransaction(
        product: ProductEntity,
        newSellingPrice: Double,
        newMrp: Double? = null,
        newPurchaseCost: Double? = null,
        idempotencyKey: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required"))
        }
        val prodRef = db.collection("products").document(product.id)
        try {
            val now = System.currentTimeMillis()
            val authoritativeStock = db.runTransaction { transaction ->
                val snap = transaction.get(prodRef)
                val existingKeys = (snap.get("appliedMutationKeys") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val remoteStock = (snap.get("stockQty") as? Number)?.toInt() ?: product.stockQty

                if (!idempotencyKey.isNullOrBlank() && idempotencyKey in existingKeys) {
                    return@runTransaction remoteStock
                }

                val nextMrp = newMrp ?: (snap.get("mrp") as? Number)?.toDouble() ?: product.mrp
                val nextCost = newPurchaseCost ?: (snap.get("purchaseCost") as? Number)?.toDouble() ?: product.purchaseCost
                val payload = mutableMapOf<String, Any>(
                    "productId" to product.id,
                    "name" to (snap.getString("name") ?: product.name),
                    "sku" to (snap.getString("sku") ?: product.sku),
                    "category" to (snap.getString("category") ?: product.category),
                    "packSize" to (snap.getString("packSize") ?: product.displayPackSize),
                    "trayCount" to ((snap.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1) ?: product.safeTrayCount),
                    "unit" to (snap.getString("unit") ?: product.unit),
                    "sellingPrice" to newSellingPrice,
                    "mrp" to nextMrp,
                    "purchaseCost" to nextCost,
                    "stockQty" to remoteStock,
                    "appliedMutationKeys" to applyMutationKeyList(existingKeys, idempotencyKey),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMillis" to now
                )
                transaction.set(prodRef, payload, SetOptions.merge())
                remoteStock
            }.await()

            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_PRICE_TX",
                "FIRESTORE_LIVE",
                "Atomic price update for ${product.name}: ₹$newSellingPrice (live stock kept: $authoritativeStock)",
                latency,
                true
            )
            Result.success(authoritativeStock)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products/${product.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_PRICE_TX", "FIRESTORE_LIVE", "Failed price tx for ${product.name}: ${e.message}", latency, false)
            Result.failure(e)
        }
    }

    /**
     * Atomically applies an additive crate restock (`deltaCrates`) on top of Firestore's live
     * `stockQty` inside a transaction while preserving remote prices unless explicitly edited.
     */
    suspend fun commitStockDeltaTransaction(
        product: ProductEntity,
        deltaCrates: Int,
        newSellingPrice: Double? = null,
        newMrp: Double? = null,
        newPurchaseCost: Double? = null,
        idempotencyKey: String? = null,
        preDeltaStockFallback: Int = product.stockQty
    ): Result<Int> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required"))
        }
        val prodRef = db.collection("products").document(product.id)
        try {
            val now = System.currentTimeMillis()
            val resultingStock = db.runTransaction { transaction ->
                val snap = transaction.get(prodRef)
                val existingKeys = (snap.get("appliedMutationKeys") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val remoteStock = (snap.get("stockQty") as? Number)?.toInt() ?: preDeltaStockFallback

                if (!idempotencyKey.isNullOrBlank() && idempotencyKey in existingKeys) {
                    return@runTransaction remoteStock
                }

                val nextStock = (remoteStock + deltaCrates).coerceAtLeast(0)
                val nextSellingPrice = newSellingPrice ?: (snap.get("sellingPrice") as? Number)?.toDouble() ?: product.sellingPrice
                val nextMrp = newMrp ?: (snap.get("mrp") as? Number)?.toDouble() ?: product.mrp
                val nextCost = newPurchaseCost ?: (snap.get("purchaseCost") as? Number)?.toDouble() ?: product.purchaseCost

                val payload = mutableMapOf<String, Any>(
                    "productId" to product.id,
                    "name" to (snap.getString("name") ?: product.name),
                    "sku" to (snap.getString("sku") ?: product.sku),
                    "category" to (snap.getString("category") ?: product.category),
                    "packSize" to (snap.getString("packSize") ?: product.displayPackSize),
                    "trayCount" to ((snap.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1) ?: product.safeTrayCount),
                    "unit" to (snap.getString("unit") ?: product.unit),
                    "sellingPrice" to nextSellingPrice,
                    "mrp" to nextMrp,
                    "purchaseCost" to nextCost,
                    "stockQty" to nextStock,
                    "appliedMutationKeys" to applyMutationKeyList(existingKeys, idempotencyKey),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMillis" to now
                )
                transaction.set(prodRef, payload, SetOptions.merge())
                nextStock
            }.await()

            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_RESTOCK_TX",
                "FIRESTORE_LIVE",
                "Atomic restock delta ($deltaCrates) for ${product.name} -> live stock: $resultingStock",
                latency,
                true
            )
            Result.success(resultingStock)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products/${product.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_RESTOCK_TX", "FIRESTORE_LIVE", "Failed stock delta tx for ${product.name}: ${e.message}", latency, false)
            Result.failure(e)
        }
    }

    /**
     * Atomically applies an explicit Admin absolute stock count override inside a Firestore
     * transaction, guarded by idempotency keys for safe outbox replay.
     */
    suspend fun commitAbsoluteStockOverrideTransaction(
        product: ProductEntity,
        absoluteStockQty: Int,
        newSellingPrice: Double? = null,
        newMrp: Double? = null,
        newPurchaseCost: Double? = null,
        idempotencyKey: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required"))
        }
        val prodRef = db.collection("products").document(product.id)
        try {
            val now = System.currentTimeMillis()
            val targetStock = absoluteStockQty.coerceAtLeast(0)
            val resultingStock = db.runTransaction { transaction ->
                val snap = transaction.get(prodRef)
                val existingKeys = (snap.get("appliedMutationKeys") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val remoteStock = (snap.get("stockQty") as? Number)?.toInt() ?: targetStock

                if (!idempotencyKey.isNullOrBlank() && idempotencyKey in existingKeys) {
                    return@runTransaction remoteStock
                }

                val nextSellingPrice = newSellingPrice ?: (snap.get("sellingPrice") as? Number)?.toDouble() ?: product.sellingPrice
                val nextMrp = newMrp ?: (snap.get("mrp") as? Number)?.toDouble() ?: product.mrp
                val nextCost = newPurchaseCost ?: (snap.get("purchaseCost") as? Number)?.toDouble() ?: product.purchaseCost

                val payload = mutableMapOf<String, Any>(
                    "productId" to product.id,
                    "name" to (snap.getString("name") ?: product.name),
                    "sku" to (snap.getString("sku") ?: product.sku),
                    "category" to (snap.getString("category") ?: product.category),
                    "packSize" to (snap.getString("packSize") ?: product.displayPackSize),
                    "trayCount" to ((snap.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1) ?: product.safeTrayCount),
                    "unit" to (snap.getString("unit") ?: product.unit),
                    "sellingPrice" to nextSellingPrice,
                    "mrp" to nextMrp,
                    "purchaseCost" to nextCost,
                    "stockQty" to targetStock,
                    "appliedMutationKeys" to applyMutationKeyList(existingKeys, idempotencyKey),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMillis" to now
                )
                transaction.set(prodRef, payload, SetOptions.merge())
                targetStock
            }.await()

            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_STOCK_SET_TX",
                "FIRESTORE_LIVE",
                "Atomic stock count override for ${product.name} -> $resultingStock crates",
                latency,
                true
            )
            Result.success(resultingStock)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products/${product.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_STOCK_SET_TX", "FIRESTORE_LIVE", "Failed stock override for ${product.name}: ${e.message}", latency, false)
            Result.failure(e)
        }
    }

    /**
     * Atomically mutates a single variant inside Firestore `products/{productId}.variants` while
     * preserving all sibling variants' live server stock and recomputing parent `stockQty`.
     */
    suspend fun commitVariantMutationTransaction(
        product: ProductEntity,
        mutationType: VariantMutationType,
        variant: ProductVariantEntity? = null,
        variantId: String? = variant?.id,
        deltaQty: Int = 0,
        localFallbackVariants: List<ProductVariantEntity> = emptyList(),
        idempotencyKey: String? = null
    ): Result<Pair<Int, List<ProductVariantEntity>>> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required"))
        }
        val prodRef = db.collection("products").document(product.id)
        try {
            val now = System.currentTimeMillis()
            val txResult = db.runTransaction { transaction ->
                val snap = transaction.get(prodRef)
                val existingKeys = (snap.get("appliedMutationKeys") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()

                val remoteVariantsRaw = extractMapList(snap.get("variants"))
                val remoteVariants: List<ProductVariantEntity> = if (remoteVariantsRaw.isNotEmpty()) {
                    remoteVariantsRaw.mapNotNull { v ->
                        val vId = v["id"] as? String ?: return@mapNotNull null
                        val vAttrVal = v["attributeValue"] as? String ?: ""
                        ProductVariantEntity(
                            id = vId,
                            productId = product.id,
                            attributeType = v["attributeType"] as? String ?: "Size",
                            attributeValue = vAttrVal,
                            variantName = v["variantName"] as? String ?: vAttrVal,
                            sku = v["sku"] as? String ?: "",
                            stockQty = (v["stockQty"] as? Number)?.toInt() ?: 0,
                            priceAdjustment = (v["priceAdjustment"] as? Number)?.toDouble() ?: 0.0,
                            mrpAdjustment = (v["mrpAdjustment"] as? Number)?.toDouble() ?: 0.0,
                            isActive = v["isActive"] as? Boolean ?: true,
                            updatedAt = (v["updatedAt"] as? Number)?.toLong() ?: now
                        )
                    }
                } else {
                    localFallbackVariants
                }

                val currentRemoteStock = (snap.get("stockQty") as? Number)?.toInt()
                    ?: if (remoteVariants.isNotEmpty()) remoteVariants.sumOf { it.stockQty } else product.stockQty

                if (!idempotencyKey.isNullOrBlank() && idempotencyKey in existingKeys) {
                    return@runTransaction currentRemoteStock to remoteVariants
                }

                val mergedVariants: List<ProductVariantEntity> = when (mutationType) {
                    VariantMutationType.UPSERT -> {
                        val target = variant ?: return@runTransaction currentRemoteStock to remoteVariants
                        val exists = remoteVariants.any { it.id == target.id }
                        if (exists) {
                            remoteVariants.map { if (it.id == target.id) target.copy(updatedAt = now) else it }
                        } else {
                            remoteVariants + target.copy(updatedAt = now)
                        }
                    }
                    VariantMutationType.ADJUST_DELTA -> {
                        val tId = variantId ?: return@runTransaction currentRemoteStock to remoteVariants
                        val exists = remoteVariants.any { it.id == tId }
                        if (exists) {
                            remoteVariants.map { v ->
                                if (v.id == tId) {
                                    v.copy(stockQty = (v.stockQty + deltaQty).coerceAtLeast(0), updatedAt = now)
                                } else v
                            }
                        } else if (variant != null) {
                            remoteVariants + variant.copy(updatedAt = now)
                        } else {
                            remoteVariants
                        }
                    }
                    VariantMutationType.DELETE -> {
                        val tId = variantId ?: return@runTransaction currentRemoteStock to remoteVariants
                        remoteVariants.filterNot { it.id == tId }
                    }
                }

                val nextParentStock = if (mergedVariants.isNotEmpty()) {
                    mergedVariants.sumOf { it.stockQty }.coerceAtLeast(0)
                } else {
                    currentRemoteStock
                }

                val variantMaps = mergedVariants.map { v ->
                    mapOf(
                        "id" to v.id,
                        "productId" to v.productId,
                        "attributeType" to v.attributeType,
                        "attributeValue" to v.attributeValue,
                        "variantName" to v.variantName,
                        "sku" to v.sku,
                        "stockQty" to v.stockQty,
                        "priceAdjustment" to v.priceAdjustment,
                        "mrpAdjustment" to v.mrpAdjustment,
                        "isActive" to v.isActive,
                        "updatedAt" to v.updatedAt
                    )
                }

                val nextSellingPrice = (snap.get("sellingPrice") as? Number)?.toDouble() ?: product.sellingPrice
                val nextMrp = (snap.get("mrp") as? Number)?.toDouble() ?: product.mrp
                val nextCost = (snap.get("purchaseCost") as? Number)?.toDouble() ?: product.purchaseCost

                val updates = mutableMapOf<String, Any>(
                    "productId" to product.id,
                    "name" to (snap.getString("name") ?: product.name),
                    "sku" to (snap.getString("sku") ?: product.sku),
                    "category" to (snap.getString("category") ?: product.category),
                    "packSize" to (snap.getString("packSize") ?: product.displayPackSize),
                    "trayCount" to ((snap.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1) ?: product.safeTrayCount),
                    "unit" to (snap.getString("unit") ?: product.unit),
                    "sellingPrice" to nextSellingPrice,
                    "mrp" to nextMrp,
                    "purchaseCost" to nextCost,
                    "stockQty" to nextParentStock,
                    "variants" to variantMaps,
                    "appliedMutationKeys" to applyMutationKeyList(existingKeys, idempotencyKey),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMillis" to now
                )
                transaction.set(prodRef, updates, SetOptions.merge())
                nextParentStock to mergedVariants
            }.await()

            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent(
                "OUTBOUND_VARIANTS_TX",
                "FIRESTORE_LIVE",
                "Atomic variant ${mutationType.name} for ${product.name} (${txResult.second.size} variants, stock: ${txResult.first})",
                latency,
                true
            )
            Result.success(txResult)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products/${product.id}")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent("OUTBOUND_VARIANTS_TX", "FIRESTORE_LIVE", "Failed variant tx for ${product.name}: ${e.message}", latency, false)
            Result.failure(e)
        }
    }

    /**
     * Publishes a newly registered shop to Firestore with proper auth guard, server timestamps, and await.
     */
    suspend fun pushShop(shop: ShopEntity): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        val path = "shops/${shop.id}"
        try {
            val docRef = db.collection("shops").document(shop.id)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val shopData = mutableMapOf<String, Any>(
                "shopId" to shop.id.take(128),
                "name" to shop.name.trim().take(200),
                "ownerName" to shop.ownerName.trim().take(120),
                "phone" to shop.phone.trim().take(32),
                "address" to shop.address.trim().take(400),
                "route" to shop.route.trim().take(160),
                "registeredByStaffId" to shop.registeredByStaffId.take(128),
                "registeredByStaffName" to shop.registeredByStaffName.take(120),
                "employeeId" to shop.registeredByStaffId.take(128),
                "employeeName" to shop.registeredByStaffName.take(120),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to start,
                "ownerUid" to uid
            )
            if (existing != null && existing.exists()) {
                docRef.update(shopData).await()
            } else {
                shopData["createdAt"] = FieldValue.serverTimestamp()
                shopData["createdAtLong"] = shop.createdAt
                docRef.set(shopData, SetOptions.merge()).await()
            }
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_RETAILER", "FIRESTORE_LIVE", "Published retailer ${shop.name} to Cloud", latency, true)
            Log.i(tag, "Successfully published shop ${shop.id} to Firestore")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_RETAILER", "FIRESTORE_LIVE", "Failed publishing retailer ${shop.name}: ${e.message}", latency, false)
            Log.e(tag, "Failed to publish shop ${shop.id} to Firestore: ${e.message}")
            false
        }
    }

    /**
     * Publishes a cash settlement / collection to Firestore with proper auth guard, server timestamp, and await.
     */
    suspend fun pushPayment(
        orderId: String,
        shopId: String,
        shopName: String,
        staffId: String,
        amountCollected: Double,
        changeReturned: Double,
        route: String = "",
        staffName: String = "",
        paymentMode: String = "CASH"
    ): Boolean = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid() ?: return@withContext false
        val paymentId = "PAY-$orderId"
        val path = "payments/$paymentId"
        try {
            val now = System.currentTimeMillis()
            val paymentData = mutableMapOf<String, Any>(
                "paymentId" to paymentId.take(128),
                "orderId" to orderId.take(128),
                "shopId" to shopId.take(128),
                "shopName" to shopName.trim().take(200),
                "staffId" to staffId.take(128),
                "employeeId" to staffId.take(128),
                "paymentMode" to paymentMode.trim().ifBlank { "CASH" }.take(40),
                "amountCollected" to amountCollected.coerceAtLeast(0.0),
                "changeReturned" to changeReturned.coerceAtLeast(0.0),
                "collectedAt" to FieldValue.serverTimestamp(),
                "collectedAtLong" to now,
                "ownerUid" to uid
            )
            if (staffName.trim().isNotBlank()) {
                paymentData["employeeName"] = staffName.trim().take(120)
            }
            if (route.trim().isNotBlank()) {
                paymentData["route"] = route.trim().take(160)
            }

            db.collection("payments").document(paymentId)
                .set(paymentData, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(16L)
            logSyncEvent("OUTBOUND_PAYMENT", "FIRESTORE_LIVE", "Published cash settlement for $shopName (₹${amountCollected.toInt()})", latency, true)
            Log.i(tag, "Successfully published payment $paymentId to Firestore")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(16L)
            logSyncEvent("OUTBOUND_PAYMENT", "FIRESTORE_LIVE", "Failed publishing payment: ${e.message}", latency, false)
            Log.e(tag, "Failed to publish payment for order $orderId: ${e.message}")
            false
        }
    }

    /**
     * Atomically commits a Supplier Inward Purchase (with batch numbers and quantities)
     * and increments live inventory in Firestore `products/{productId}` inside a single
     * Firestore transaction so all connected devices receive real-time stock updates immediately.
     *
     * Returns Result containing a map of productId -> updated live stockQty in Firestore.
     */
    suspend fun commitSupplierInwardPurchaseAndInventory(
        invoice: ArokyaPurchaseInvoiceEntity,
        items: List<PurchaseCartItem>,
        prePurchaseStocks: Map<String, Int> = emptyMap()
    ): Result<Map<String, Int>> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))

        if (items.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No inward items to sync to Firestore"))
        }

        val purchasePath = "supplier_inward_purchases/${invoice.id}"
        try {
            val qtyByProductId = items.groupBy { it.product.id }
            val now = System.currentTimeMillis()

            val purchaseRef = db.collection("supplier_inward_purchases").document(invoice.id)
            val updatedStockMap = db.runTransaction { transaction ->
                // 1. Perform ALL reads first (Firestore transaction invariant)
                val existingPurchaseSnap = transaction.get(purchaseRef)
                val productSnapshots = qtyByProductId.keys.associateWith { prodId ->
                    transaction.get(db.collection("products").document(prodId))
                }

                val resultingStocks = mutableMapOf<String, Int>()
                // Idempotency check for offline outbox replay safety
                if (existingPurchaseSnap.exists()) {
                    for ((prodId, prodItems) in qtyByProductId) {
                        val snap = productSnapshots[prodId]
                        val remoteStock = (snap?.get("stockQty") as? Number)?.toInt()
                            ?: prodItems.first().product.stockQty
                        resultingStocks[prodId] = remoteStock
                    }
                    return@runTransaction resultingStocks
                }

                // 2. Compute incremented stock and batch metadata preserving remote prices, then perform ALL writes
                for ((prodId, prodItems) in qtyByProductId) {
                    val baseProduct = prodItems.first().product
                    val snap = productSnapshots[prodId]
                    val fallbackPreStock = prePurchaseStocks[prodId] ?: baseProduct.stockQty
                    val currentRemoteStock = if (snap != null && snap.exists()) {
                        (snap.get("stockQty") as? Number)?.toInt() ?: fallbackPreStock
                    } else {
                        fallbackPreStock
                    }
                    val remoteSellingPrice = (snap?.get("sellingPrice") as? Number)?.toDouble() ?: baseProduct.sellingPrice
                    val remoteMrp = (snap?.get("mrp") as? Number)?.toDouble() ?: baseProduct.mrp
                    val totalAdded = prodItems.sumOf { it.quantityCrates }
                    val newRemoteStock = currentRemoteStock + totalAdded
                    val latestCost = prodItems.last().unitPurchaseCost
                    val latestBatch = prodItems.last().batchNumber.trim().ifBlank { invoice.batchSummary }

                    val prodUpdates = mutableMapOf<String, Any>(
                        "productId" to baseProduct.id,
                        "name" to (snap?.getString("name") ?: baseProduct.name),
                        "sku" to (snap?.getString("sku") ?: baseProduct.sku),
                        "category" to (snap?.getString("category") ?: baseProduct.category),
                        "packSize" to (snap?.getString("packSize") ?: baseProduct.displayPackSize),
                        "trayCount" to ((snap?.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1) ?: baseProduct.safeTrayCount),
                        "unit" to (snap?.getString("unit") ?: baseProduct.unit),
                        "sellingPrice" to remoteSellingPrice,
                        "mrp" to remoteMrp,
                        "purchaseCost" to latestCost,
                        "stockQty" to newRemoteStock,
                        "lastBatchNumber" to latestBatch,
                        "lastInwardInvoice" to invoice.invoiceNumber,
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMillis" to now
                    )
                    transaction.set(
                        db.collection("products").document(prodId),
                        prodUpdates,
                        SetOptions.merge()
                    )
                    resultingStocks[prodId] = newRemoteStock
                }

                // 3. Write supplier_inward_purchases/{purchaseId} matching firestore.rules
                val itemsPayload = items.mapIndexed { idx, item ->
                    val cleanBatch = item.batchNumber.trim().ifBlank { "BCH-${invoice.invoiceDate.replace("-", "")}-${idx + 1}" }
                    val cleanUnitType = item.unitType.trim().ifBlank { "Crates" }
                    mapOf(
                        "productId" to item.product.id,
                        "productName" to item.product.name,
                        "sku" to item.product.sku,
                        "packSize" to item.product.unit,
                        "batchNumber" to cleanBatch,
                        "quantityReceived" to item.quantityCrates,
                        "unitType" to cleanUnitType,
                        "unitPurchaseCost" to item.unitPurchaseCost,
                        "lineTotalCost" to item.lineTotalCost
                    )
                }

                val safeDate = invoice.invoiceDate.takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                    ?: java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                val safeBatches = invoice.batchSummary.trim().ifBlank {
                    itemsPayload.joinToString(", ") { it["batchNumber"].toString() }
                }.take(400)

                val purchasePayload = mutableMapOf<String, Any>(
                    "purchaseId" to invoice.id,
                    "invoiceNumber" to invoice.invoiceNumber.take(128),
                    "supplierId" to invoice.supplierId.take(128),
                    "supplierName" to invoice.supplierName.take(150),
                    "invoiceDate" to safeDate,
                    "batchSummary" to safeBatches,
                    "totalCratesOrUnits" to invoice.totalCratesOrUnits,
                    "totalPurchaseCost" to invoice.totalPurchaseCost,
                    "receivedByAdminId" to invoice.receivedByAdminId.take(128),
                    "receivedByAdminName" to invoice.receivedByAdminName.take(120),
                    "status" to "RECEIVED_AND_STOCKED",
                    "items" to itemsPayload,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "createdAtLong" to invoice.createdAt,
                    "ownerUid" to uid
                )
                if (invoice.notes.isNotBlank()) {
                    purchasePayload["notes"] = invoice.notes.trim().take(500)
                }

                transaction.set(
                    db.collection("supplier_inward_purchases").document(invoice.id),
                    purchasePayload,
                    SetOptions.merge()
                )

                resultingStocks
            }.await()

            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(18L)
            logSyncEvent(
                "OUTBOUND_SUPPLIER_INWARD",
                "FIRESTORE_LIVE",
                "Inward ${invoice.invoiceNumber} (+${invoice.totalCratesOrUnits} crates, Batch: ${invoice.batchSummary}) synced live",
                latency,
                true
            )
            Result.success(updatedStockMap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, purchasePath)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(18L)
            logSyncEvent(
                "OUTBOUND_SUPPLIER_INWARD",
                "FIRESTORE_LIVE",
                "Failed committing inward ${invoice.invoiceNumber}: ${e.localizedMessage}",
                latency,
                false
            )
            Result.failure(e)
        }
    }

    /**
     * Fetches completed orders directly from Firestore (`orders` collection on the named DB)
     * with strict role scoping:
     * - Admin scope (`isAdminScope = true`): fetches all employees' completed orders.
     * - Employee scope (`isAdminScope = false`): queries strictly `whereEqualTo("staffId", scopedStaffId)`
     *   and enforces a client-side safety guard so an employee device can NEVER read other employees' orders.
     */
    suspend fun fetchCompletedOrdersFromFirestore(
        isAdminScope: Boolean,
        scopedStaffId: String?
    ): Result<List<OrderEntity>> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val cleanStaffId = scopedStaffId.orEmpty().trim()
        if (!isAdminScope && cleanStaffId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Employee ID missing for self-scoped order history query."))
        }
        try {
            val snapshot = if (isAdminScope) {
                db.collection("orders").get().await()
            } else {
                db.collection("orders")
                    .whereEqualTo("staffId", cleanStaffId)
                    .get()
                    .await()
            }

            val parsed = snapshot.documents.mapNotNull { doc ->
                try {
                    val orderId = doc.getString("orderId") ?: doc.id
                    val shopId = doc.getString("shopId") ?: ""
                    val shopName = doc.getString("shopName") ?: ""
                    val staffId = doc.getString("staffId") ?: ""
                    val staffName = doc.getString("staffName") ?: ""
                    val totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0
                    val totalRetailerMargin = (doc.get("totalRetailerMargin") as? Number)?.toDouble() ?: 0.0
                    val paymentMode = doc.getString("paymentMode") ?: "CASH"
                    val cashReceived = (doc.get("cashReceived") as? Number)?.toDouble() ?: totalAmount
                    val deliveryStatus = doc.getString("deliveryStatus") ?: "DELIVERED"
                    val status = doc.getString("status") ?: "CONFIRMED"
                    val isLocked = doc.getBoolean("isLocked") ?: true
                    val idempotencyKey = doc.getString("idempotencyKey") ?: orderId
                    val customerType = doc.getString("customerType") ?: "Retailer"
                    val totalPurchaseCost = (doc.get("totalPurchaseCost") as? Number)?.toDouble() ?: 0.0
                    val netProfit = (doc.get("netProfit") as? Number)?.toDouble() ?: 0.0
                    val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                        ?: (doc.get("createdAtLong") as? Number)?.toLong()
                        ?: System.currentTimeMillis()

                    if (!isAdminScope && staffId != cleanStaffId) return@mapNotNull null
                    if (!com.example.ui.isCompletedOrderStatus(status, deliveryStatus)) return@mapNotNull null

                    OrderEntity(
                        id = orderId,
                        shopId = shopId,
                        shopName = shopName,
                        staffId = staffId,
                        staffName = staffName,
                        status = status,
                        totalAmount = totalAmount,
                        totalRetailerMargin = totalRetailerMargin,
                        paymentMode = paymentMode,
                        cashReceived = cashReceived,
                        deliveryStatus = deliveryStatus,
                        isLocked = isLocked,
                        idempotencyKey = idempotencyKey,
                        createdAt = createdAt,
                        customerType = customerType,
                        totalPurchaseCost = totalPurchaseCost,
                        netProfit = netProfit
                    )
                } catch (e: Exception) {
                    Log.w(tag, "Skipped malformed completed order doc ${doc.id}: ${e.message}")
                    null
                }
            }.sortedByDescending { it.createdAt }

            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            val scopeTag = if (isAdminScope) "ALL STAFF" else "STAFF:$cleanStaffId"
            logSyncEvent(
                "FETCH_COMPLETED_ORDERS",
                "FIRESTORE_LIVE",
                "Loaded ${parsed.size} completed order(s) from Firestore [$scopeTag]",
                latency,
                true
            )
            Result.success(parsed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "orders")
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "FETCH_COMPLETED_ORDERS",
                "FIRESTORE_LIVE",
                "Failed loading completed orders: ${e.localizedMessage}",
                latency,
                false
            )
            Result.failure(e)
        }
    }

    /**
     * Updates a product's category in Firestore (`products/{productId}`), including core required
     * schema fields (`productId`, `name`, `sellingPrice`, `stockQty`) so `isValidProduct` rules pass
     * even if the product document was not previously created in Firestore.
     */
    suspend fun updateProductCategoryInFirestore(
        product: ProductEntity,
        newCategory: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val cleanCategory = newCategory.trim().take(80)
        if (cleanCategory.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Product category cannot be empty"))
        }
        val path = "products/${product.id}"
        try {
            val now = System.currentTimeMillis()
            val payload = mapOf(
                "productId" to product.id.take(128),
                "name" to product.name.take(200),
                "sku" to product.sku,
                "category" to cleanCategory,
                "packSize" to product.displayPackSize.take(60),
                "trayCount" to product.safeTrayCount,
                "unit" to product.unit,
                "sellingPrice" to product.sellingPrice.coerceAtLeast(0.0),
                "mrp" to product.mrp.coerceAtLeast(0.0),
                "purchaseCost" to product.purchaseCost.coerceAtLeast(0.0),
                "stockQty" to product.stockQty.coerceAtLeast(0),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to now,
                "ownerUid" to uid
            )
            db.collection("products")
                .document(product.id)
                .set(payload, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_CATEGORY_UPDATE",
                "FIRESTORE_LIVE",
                "Updated category of ${product.name} -> $cleanCategory",
                latency,
                true
            )
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_CATEGORY_UPDATE",
                "FIRESTORE_LIVE",
                "Category update sync failed for ${product.name}: ${e.localizedMessage}",
                latency,
                false
            )
            Result.failure(e)
        }
    }

    /**
     * Admin-only full product upsert to Firestore `products/{productId}`, including flexible
     * `packSize` and per-product `trayCount`.
     */
    suspend fun pushFullProduct(product: ProductEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "products/${product.id}"
        try {
            val now = System.currentTimeMillis()
            val payload = mapOf(
                "productId" to product.id.take(128),
                "name" to product.name.trim().take(200),
                "sku" to product.sku.trim().take(80),
                "category" to product.category.trim().take(80),
                "packSize" to product.displayPackSize.take(60),
                "trayCount" to product.safeTrayCount,
                "unit" to product.unit.trim().take(80),
                "sellingPrice" to product.sellingPrice.coerceAtLeast(0.0),
                "mrp" to product.mrp.coerceAtLeast(0.0),
                "purchaseCost" to product.purchaseCost.coerceAtLeast(0.0),
                "stockQty" to product.stockQty.coerceAtLeast(0),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to now,
                "ownerUid" to uid
            )
            db.collection("products")
                .document(product.id)
                .set(payload, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_PRODUCT_SAVE",
                "FIRESTORE_LIVE",
                "Published product ${product.name} (${product.displayPackSize}, ${product.safeTrayCount}/tray)",
                latency,
                true
            )
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_PRODUCT_SAVE",
                "FIRESTORE_LIVE",
                "Failed publishing product ${product.name}: ${e.localizedMessage}",
                latency,
                false
            )
            Result.failure(e)
        }
    }

    /**
     * Admin-only product removal in Firestore `products/{productId}`.
     */
    suspend fun deleteProductInFirestore(productId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val path = "products/$productId"
        try {
            db.collection("products")
                .document(productId)
                .delete()
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_PRODUCT_DELETE",
                "FIRESTORE_LIVE",
                "Removed product $productId from cloud catalog",
                latency,
                true
            )
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent(
                "OUTBOUND_PRODUCT_DELETE",
                "FIRESTORE_LIVE",
                "Failed deleting product $productId: ${e.localizedMessage}",
                latency,
                false
            )
            Result.failure(e)
        }
    }

    /**
     * Admin-only one-time cloud migration helper: purges legacy PROD-ARO-* / PROD-HAT-* documents
     * from Firestore and seeds any missing products from the new catalog so all employee devices
     * immediately receive the updated catalog with per-product tray counts.
     */
    suspend fun syncCatalogReplacementToFirestore(newProducts: List<ProductEntity>): Result<Int> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        try {
            val existingDocs = db.collection("products").get().await()
            val docsById = mutableMapOf<String, com.google.firebase.firestore.DocumentSnapshot>()
            var changedCount = 0

            for (doc in existingDocs.documents) {
                val id = doc.id
                if (isLegacyProductId(id)) {
                    runCatching { doc.reference.delete().await() }
                    changedCount++
                } else {
                    docsById[id] = doc
                }
            }

            val now = System.currentTimeMillis()
            for (product in newProducts) {
                if (isLegacyProductId(product.id)) continue
                val existingDoc = docsById[product.id]
                val needsMetadataBackfill = existingDoc != null &&
                    (existingDoc.get("trayCount") == null || existingDoc.getString("packSize").isNullOrBlank())
                if (existingDoc == null) {
                    val payload = mapOf(
                        "productId" to product.id.take(128),
                        "name" to product.name.trim().take(200),
                        "sku" to product.sku.trim().take(80),
                        "category" to product.category.trim().take(80),
                        "packSize" to product.displayPackSize.take(60),
                        "trayCount" to product.safeTrayCount,
                        "unit" to product.unit.trim().take(80),
                        "sellingPrice" to product.sellingPrice.coerceAtLeast(0.0),
                        "mrp" to product.mrp.coerceAtLeast(0.0),
                        "purchaseCost" to product.purchaseCost.coerceAtLeast(0.0),
                        "stockQty" to product.stockQty.coerceAtLeast(0),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMillis" to now,
                        "ownerUid" to uid
                    )
                    db.collection("products").document(product.id).set(payload, SetOptions.merge()).await()
                    changedCount++
                } else if (needsMetadataBackfill) {
                    val patchPayload = mapOf(
                        "productId" to product.id.take(128),
                        "name" to (existingDoc.getString("name")?.takeIf { it.isNotBlank() } ?: product.name.trim()).take(200),
                        "packSize" to product.displayPackSize.take(60),
                        "trayCount" to product.safeTrayCount,
                        "unit" to product.unit.trim().take(80),
                        "sellingPrice" to ((existingDoc.get("sellingPrice") as? Number)?.toDouble() ?: product.sellingPrice).coerceAtLeast(0.0),
                        "stockQty" to ((existingDoc.get("stockQty") as? Number)?.toInt() ?: product.stockQty).coerceAtLeast(0),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMillis" to now,
                        "ownerUid" to uid
                    )
                    db.collection("products").document(product.id).set(patchPayload, SetOptions.merge()).await()
                    changedCount++
                }
            }
            if (changedCount > 0) {
                markServerWrite()
                logSyncEvent(
                    "CATALOG_REPLACEMENT_SYNC",
                    "FIRESTORE_LIVE",
                    "Synchronized updated VJ catalog ($changedCount cloud catalog changes)",
                    22L,
                    true
                )
            }
            Result.success(changedCount)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products")
            Result.failure(e)
        }
    }

    suspend fun deleteShopInFirestore(shopId: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required"))
        try {
            db.collection("shops").document(shopId).delete().await()
            markServerWrite()
            logSyncEvent("OUTBOUND_RETAILER_DELETE", "FIRESTORE_LIVE", "Removed shop $shopId from cloud directory", 14L, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "shops/$shopId")
            Result.failure(e)
        }
    }

    suspend fun pushCashCollection(collection: CashCollectionEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "cash_collections/${collection.id}"
        try {
            val docRef = db.collection("cash_collections").document(collection.id)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val safeDate = collection.collectionDate.takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                ?: java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val safeMode = collection.paymentMode.trim().uppercase(java.util.Locale.US)
                .takeIf { it in setOf("CASH", "UPI", "BANK") } ?: "CASH"
            val payload = mutableMapOf<String, Any>(
                "collectionId" to collection.id.take(128),
                "receiptNumber" to collection.receiptNumber.take(128),
                "shopId" to collection.shopId.take(128),
                "shopName" to collection.shopName.take(200),
                "route" to collection.route.take(160),
                "staffId" to collection.staffId.take(128),
                "staffName" to collection.staffName.take(120),
                "amountCollected" to collection.amountCollected.coerceAtLeast(0.0),
                "paymentMode" to safeMode,
                "collectedFromPerson" to collection.collectedFromPerson.take(120),
                "notes" to collection.notes.take(400),
                "count500" to collection.count500.coerceAtLeast(0),
                "count200" to collection.count200.coerceAtLeast(0),
                "count100" to collection.count100.coerceAtLeast(0),
                "count50" to collection.count50.coerceAtLeast(0),
                "count20" to collection.count20.coerceAtLeast(0),
                "count10" to collection.count10.coerceAtLeast(0),
                "countCoins" to collection.countCoins.coerceAtLeast(0),
                "collectionDate" to safeDate,
                "collectedAtLong" to collection.timestamp,
                "ownerUid" to uid
            )
            if (existing != null && existing.exists()) {
                docRef.update(payload).await()
            } else {
                payload["collectedAt"] = FieldValue.serverTimestamp()
                docRef.set(payload, SetOptions.merge()).await()
            }
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_CASH_COLLECTION", "FIRESTORE_LIVE", "Published collection ${collection.receiptNumber}: ₹${collection.amountCollected.toInt()}", latency, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun pushVanDispatchAndInventory(
        dispatch: VanDispatchEntity,
        items: List<VanDispatchItemEntity>,
        vanInventory: List<VanInventoryEntity>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        try {
            val safeDate = dispatch.dispatchDate.takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                ?: java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val safeStatus = dispatch.status.takeIf { it in setOf("ACTIVE_ROUTE", "RETURNED_CLOSED") } ?: "ACTIVE_ROUTE"
            val itemMaps = items.map { item ->
                mapOf(
                    "productId" to item.productId,
                    "productName" to item.productName,
                    "trayQuantity" to item.trayQuantity.coerceAtLeast(0),
                    "pieceQuantity" to item.pieceQuantity.coerceAtLeast(0)
                )
            }
            val dispatchPayload = mutableMapOf<String, Any>(
                "dispatchId" to dispatch.id.take(128),
                "dispatchDate" to safeDate,
                "staffId" to dispatch.staffId.take(128),
                "staffName" to dispatch.staffName.take(120),
                "route" to dispatch.route.take(160),
                "totalTrays" to dispatch.totalTrays.coerceAtLeast(0),
                "totalPieces" to dispatch.totalPieces.coerceAtLeast(0),
                "dispatchedByAdminId" to dispatch.dispatchedByAdminId.take(128),
                "dispatchedByAdminName" to dispatch.dispatchedByAdminName.take(120),
                "status" to safeStatus,
                "notes" to dispatch.notes.take(400),
                "items" to itemMaps,
                "dispatchedAt" to FieldValue.serverTimestamp(),
                "timestampLong" to dispatch.timestamp,
                "updatedAt" to FieldValue.serverTimestamp(),
                "ownerUid" to uid
            )
            val batch = db.batch()
            batch.set(db.collection("van_dispatches").document(dispatch.id), dispatchPayload, SetOptions.merge())
            for (entry in vanInventory) {
                val entryId = "${entry.staffId}__${entry.productId}"
                val entryPayload = mutableMapOf<String, Any>(
                    "entryId" to entryId,
                    "staffId" to entry.staffId.take(128),
                    "productId" to entry.productId.take(128),
                    "productName" to entry.productName.take(200),
                    "route" to dispatch.route.take(160),
                    "trayStock" to entry.trayStock.coerceAtLeast(0),
                    "pieceStock" to entry.pieceStock.coerceAtLeast(0),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtLong" to entry.updatedAt,
                    "ownerUid" to uid
                )
                batch.set(db.collection("van_inventory").document(entryId), entryPayload, SetOptions.merge())
            }
            batch.commit().await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            logSyncEvent("OUTBOUND_VAN_DISPATCH", "FIRESTORE_LIVE", "Synced Van Dispatch ${dispatch.id} (${dispatch.totalTrays} trays -> ${dispatch.staffName})", latency, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "van_dispatches/${dispatch.id}")
            Result.failure(e)
        }
    }

    suspend fun pushVanInventoryEntries(
        entries: List<VanInventoryEntity>,
        route: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        if (entries.isEmpty()) return@withContext Result.success(Unit)
        try {
            var writtenCount = 0
            for (entry in entries) {
                val entryId = "${entry.staffId}__${entry.productId}"
                val docRef = db.collection("van_inventory").document(entryId)
                val wrote = db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    val remoteUpdatedAt = snap.getLong("updatedAtLong") ?: 0L
                    if (!FirestoreQueryBounds.shouldApplyVanInventoryUpdate(snap.exists(), remoteUpdatedAt, entry.updatedAt)) {
                        return@runTransaction false
                    }
                    val payload = mutableMapOf<String, Any>(
                        "entryId" to entryId,
                        "staffId" to entry.staffId.take(128),
                        "productId" to entry.productId.take(128),
                        "productName" to entry.productName.take(200),
                        "trayStock" to entry.trayStock.coerceAtLeast(0),
                        "pieceStock" to entry.pieceStock.coerceAtLeast(0),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtLong" to entry.updatedAt,
                        "ownerUid" to uid
                    )
                    if (route.trim().isNotBlank()) {
                        payload["route"] = route.trim().take(160)
                    }
                    tx.set(docRef, payload, SetOptions.merge())
                    true
                }.await()
                if (wrote) writtenCount++
            }
            markServerWrite()
            logSyncEvent("OUTBOUND_VAN_STOCK", "FIRESTORE_LIVE", "Committed $writtenCount/${entries.size} live van stock entries", 14L, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "van_inventory")
            Result.failure(e)
        }
    }

    suspend fun pushReturnReplacement(
        replacement: ReturnReplacementEntity,
        route: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "return_replacements/${replacement.id}"
        try {
            val docRef = db.collection("return_replacements").document(replacement.id)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val payload = mutableMapOf<String, Any>(
                "replacementId" to replacement.id.take(128),
                "originalOrderId" to replacement.originalOrderId.take(128),
                "shopId" to replacement.shopId.take(128),
                "shopName" to replacement.shopName.take(200),
                "productId" to replacement.productId.take(128),
                "productName" to replacement.productName.take(200),
                "quantity" to replacement.quantity.coerceAtLeast(1),
                "reason" to replacement.reason.take(400),
                "status" to replacement.status,
                "requestedByStaffId" to replacement.requestedByStaffId.take(128),
                "requestedByStaffName" to replacement.requestedByStaffName.take(120),
                "additionalCashGenerated" to 0.0,
                "stockAdjusted" to replacement.stockAdjusted,
                "createdAtLong" to replacement.createdAt,
                "updatedAt" to FieldValue.serverTimestamp(),
                "ownerUid" to uid
            )
            if (route.trim().isNotBlank()) {
                payload["route"] = route.trim().take(160)
            }
            replacement.approvedByAdmin?.takeIf { it.isNotBlank() }?.let {
                payload["approvedByAdmin"] = it.take(120)
            }
            if (existing != null && existing.exists()) {
                docRef.update(payload).await()
            } else {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload, SetOptions.merge()).await()
            }
            markServerWrite()
            logSyncEvent("OUTBOUND_REPLACEMENT", "FIRESTORE_LIVE", "Synced replacement ${replacement.id} (${replacement.status})", 14L, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReturnReplacementDecision(
        replacementId: String,
        status: String,
        approvedBy: String,
        stockAdjusted: Boolean,
        replacementFallback: ReturnReplacementEntity? = null,
        route: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "return_replacements/$replacementId"
        try {
            val docRef = db.collection("return_replacements").document(replacementId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                docRef.update(
                    mapOf(
                        "status" to status,
                        "approvedByAdmin" to approvedBy.take(120),
                        "stockAdjusted" to stockAdjusted,
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "ownerUid" to uid
                    )
                ).await()
                markServerWrite()
                Result.success(Unit)
            } else if (replacementFallback != null) {
                pushReturnReplacement(
                    replacementFallback.copy(
                        status = status,
                        approvedByAdmin = approvedBy,
                        stockAdjusted = stockAdjusted
                    ),
                    route = route
                )
            } else {
                Result.success(Unit)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun pushCategory(category: ArokyaCategoryEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "arokya_categories/${category.id}"
        try {
            val payload = mapOf(
                "categoryId" to category.id.take(128),
                "name" to category.name.trim().take(120),
                "startingPrice" to category.startingPrice.coerceAtLeast(0.0),
                "priceRange" to category.priceRange.take(120),
                "imageUrl" to category.imageUrl.take(512),
                "description" to category.description.take(500),
                "productCount" to category.productCount.coerceAtLeast(0),
                "displayOrder" to category.displayOrder.coerceAtLeast(0),
                "isAvailable" to category.isAvailable,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to System.currentTimeMillis(),
                "ownerUid" to uid
            )
            db.collection("arokya_categories").document(category.id).set(payload, SetOptions.merge()).await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCategoryInFirestore(categoryId: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        try {
            db.collection("arokya_categories").document(categoryId).delete().await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "arokya_categories/$categoryId")
            Result.failure(e)
        }
    }

    suspend fun syncAllCategoriesToFirestore(categories: List<ArokyaCategoryEntity>): Result<Int> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        try {
            val existingIds = db.collection("arokya_categories").get().await().documents.map { it.id }.toSet()
            var pushed = 0
            for (cat in categories) {
                if (cat.id !in existingIds) {
                    if (pushCategory(cat).isSuccess) pushed++
                }
            }
            Result.success(pushed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "arokya_categories")
            Result.failure(e)
        }
    }

    suspend fun pushSupplier(supplier: ArokyaSupplierEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "arokya_suppliers/${supplier.id}"
        try {
            val payload = mapOf(
                "supplierId" to supplier.id.take(128),
                "name" to supplier.name.trim().take(150),
                "supplierCode" to supplier.supplierCode.trim().take(64),
                "contactPerson" to supplier.contactPerson.trim().take(120),
                "phone" to supplier.phone.trim().take(32),
                "plantLocation" to supplier.plantLocation.trim().take(160),
                "gstin" to supplier.gstin.trim().take(32),
                "email" to supplier.email.trim().take(128),
                "outstandingCreditBalance" to supplier.outstandingCreditBalance.coerceAtLeast(0.0),
                "paymentTerms" to supplier.paymentTerms.trim().take(120),
                "isActive" to supplier.isActive,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to System.currentTimeMillis(),
                "ownerUid" to uid
            )
            db.collection("arokya_suppliers")
                .document(supplier.id)
                .set(payload, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_SUPPLIER", "FIRESTORE_LIVE", "Published supplier ${supplier.name}", latency, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun pushCustomerOrder(order: CustomerOrderEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val docId = order.effectiveRemoteDocId
        val path = "customer_orders/$docId"
        try {
            val effectiveOwnerUid = order.createdByUid.ifBlank { uid }
            val payload = mapOf(
                "orderId" to docId,
                "localId" to order.id.coerceAtLeast(1L),
                "customerName" to order.customerName.trim().take(160),
                "productName" to order.productName.trim().take(200),
                "productQuantity" to order.productQuantity.coerceAtLeast(1),
                "orderDate" to order.orderDate,
                "status" to order.status.trim().take(40),
                "notes" to order.notes.trim().take(500),
                "createdByStaffId" to order.createdByStaffId.trim().take(128),
                "assignedStaffId" to order.assignedStaffId.trim().take(128),
                "assignedStaffName" to order.assignedStaffName.trim().take(120),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to order.updatedAt.coerceAtLeast(System.currentTimeMillis()),
                "ownerUid" to effectiveOwnerUid
            )
            db.collection("customer_orders")
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()
            markServerWrite()
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(14L)
            logSyncEvent("OUTBOUND_CUSTOMER_ORDER", "FIRESTORE_LIVE", "Synced customer order $docId (${order.customerName})", latency, true)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomerOrderInFirestore(remoteDocOrLocalId: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        val clean = remoteDocOrLocalId.trim()
        if (clean.isBlank()) return@withContext Result.success(Unit)
        val docId = if (clean.startsWith("CO-")) clean else "CO-$clean"
        try {
            db.collection("customer_orders").document(docId).delete().await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "customer_orders/$docId")
            Result.failure(e)
        }
    }

    suspend fun deleteCustomerOrderInFirestore(orderId: Long): Result<Unit> =
        deleteCustomerOrderInFirestore("CO-$orderId")

    suspend fun fetchAppVersionPolicyFromServer(): Result<AppVersionPolicy?> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        try {
            val docRef = db.collection("agency_config").document("app_version_policy")
            val doc = try {
                docRef.get(com.google.firebase.firestore.Source.SERVER).await()
            } catch (serverErr: Exception) {
                if (serverErr is CancellationException) throw serverErr
                val code = extractFirestoreErrorCode(serverErr)
                if (code != "PERMISSION_DENIED" && code != "UNAUTHENTICATED") {
                    Log.w("VJ_SYNC", "[agency_config/app_version_policy] Source.SERVER failed ($code), falling back to Source.DEFAULT")
                    docRef.get(com.google.firebase.firestore.Source.DEFAULT).await()
                } else {
                    throw serverErr
                }
            }
            if (!doc.exists()) return@withContext Result.success(null)
            val minVer = (doc.get("minSupportedVersionCode") as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            val latestVer = (doc.get("latestVersionCode") as? Number)?.toInt()?.coerceAtLeast(minVer) ?: minVer
            val message = doc.getString("updateMessage").orEmpty().ifBlank {
                "A newer version of VJ Agency is required to continue."
            }
            val url = doc.getString("updateUrl").orEmpty().trim()
            Result.success(
                AppVersionPolicy(
                    minSupportedVersionCode = minVer,
                    latestVersionCode = latestVer,
                    updateMessage = message,
                    updateUrl = if (url.startsWith("https://")) url else ""
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveAppVersionPolicy(policy: AppVersionPolicy): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val safeUrl = policy.updateUrl.trim().take(512)
        if (safeUrl.isNotEmpty() && !safeUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Update URL must start with https://"))
        }
        val minVer = policy.minSupportedVersionCode.coerceIn(1, 1_000_000)
        val latestVer = policy.latestVersionCode.coerceIn(minVer, 1_000_000)
        val now = System.currentTimeMillis()
        try {
            val payload = mapOf(
                "configId" to "app_version_policy",
                "spreadsheetId" to "1vj_agency_app_version_policy",
                "spreadsheetTitle" to "VJ Agency App Version Policy",
                "spreadsheetUrl" to "https://gen-lang-client-0123639539.firebaseapp.com",
                "minSupportedVersionCode" to minVer,
                "latestVersionCode" to latestVer,
                "updateMessage" to policy.updateMessage.trim().take(300),
                "updateUrl" to safeUrl,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to now,
                "ownerUid" to uid
            )
            db.collection("agency_config")
                .document("app_version_policy")
                .set(payload)
                .await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "agency_config/app_version_policy")
            Result.failure(e)
        }
    }

    suspend fun setProductArchivedInFirestore(product: ProductEntity, isArchived: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "products/${product.id}"
        try {
            val now = System.currentTimeMillis()
            val payload = mapOf(
                "productId" to product.id.take(128),
                "name" to product.name.trim().take(200),
                "sku" to product.sku.trim().take(80),
                "category" to product.category.trim().take(80),
                "packSize" to product.displayPackSize.take(60),
                "trayCount" to product.safeTrayCount,
                "unit" to product.unit.trim().take(80),
                "sellingPrice" to product.sellingPrice.coerceAtLeast(0.0),
                "mrp" to product.mrp.coerceAtLeast(0.0),
                "purchaseCost" to product.purchaseCost.coerceAtLeast(0.0),
                "stockQty" to product.stockQty.coerceAtLeast(0),
                "isArchived" to isArchived,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMillis" to now,
                "ownerUid" to uid
            )
            db.collection("products").document(product.id).set(payload, com.google.firebase.firestore.SetOptions.merge()).await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setShopArchivedStatusInFirestore(shop: ShopEntity, newStatus: String): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val path = "shops/${shop.id}"
        try {
            val payload = mapOf(
                "shopId" to shop.id.take(128),
                "name" to shop.name.trim().take(200),
                "ownerName" to shop.ownerName.trim().take(120),
                "phone" to shop.phone.trim().take(32),
                "address" to shop.address.trim().take(400),
                "route" to shop.route.trim().take(160),
                "creditLimit" to shop.creditLimit.coerceAtLeast(0.0),
                "status" to newStatus.trim().take(40),
                "registeredByStaffId" to shop.registeredByStaffId.trim().take(128),
                "registeredByStaffName" to shop.registeredByStaffName.trim().take(120),
                "createdAtLong" to shop.createdAt,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtLong" to System.currentTimeMillis(),
                "ownerUid" to uid
            )
            db.collection("shops").document(shop.id).set(payload, com.google.firebase.firestore.SetOptions.merge()).await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun backfillLegacyUpdatedAtLong(): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        try {
            var updatedCount = 0
            var skippedCount = 0
            val nowMs = System.currentTimeMillis()
            for (collectionName in listOf("shops", "van_inventory")) {
                val docs = db.collection(collectionName).get().await().documents
                val pendingWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
                for (doc in docs) {
                    val existingUpdatedAt = doc.getLong("updatedAtLong")
                    val createdAtLong = doc.getLong("createdAtLong")
                    val resolved = FirestoreQueryBounds.resolveBackfillUpdatedAtLong(
                        existingUpdatedAtLong = existingUpdatedAt,
                        createdAtLong = createdAtLong,
                        fallbackNowMs = nowMs
                    )
                    if (resolved == null) {
                        skippedCount++
                    } else {
                        val patch = mapOf(
                            "updatedAtLong" to resolved,
                            "updatedAt" to FieldValue.serverTimestamp(),
                            "ownerUid" to uid
                        )
                        pendingWrites.add(doc.reference to patch)
                    }
                }
                for (chunk in pendingWrites.chunked(400)) {
                    val batch = db.batch()
                    for ((ref, patch) in chunk) {
                        batch.set(ref, patch, SetOptions.merge())
                    }
                    batch.commit().await()
                    updatedCount += chunk.size
                }
            }
            if (updatedCount > 0) markServerWrite()
            Result.success(updatedCount to skippedCount)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "shops/van_inventory")
            Result.failure(e)
        }
    }

    suspend fun logCriticalActivity(
        action: String,
        targetType: String,
        targetId: String,
        summary: String,
        actorEmail: String,
        actorRole: String,
        deviceId: String,
        deviceName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireAuthenticatedUid()
            ?: return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        val cleanEmail = actorEmail.trim().lowercase()
        if (cleanEmail.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Actor email required."))
        }
        val logId = "ACT-${System.currentTimeMillis()}-${java.util.UUID.randomUUID().toString().take(6)}"
        val now = System.currentTimeMillis()
        val payload = ActivityLogPayloadBuilder.buildPayload(
            logId = logId,
            action = action,
            targetType = targetType,
            targetId = targetId,
            summary = summary,
            actorEmail = cleanEmail,
            actorRole = actorRole,
            deviceId = deviceId,
            deviceName = deviceName,
            createdAtLong = now,
            ownerUid = uid,
            serverTimestampValue = FieldValue.serverTimestamp()
        )
        try {
            db.collection("activity_logs").document(logId).set(payload).await()
            markServerWrite()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("FirestoreSyncManager", "Best-effort activity_log failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun fetchLatestActivityLogs(limit: Long = 50L): Result<List<ActivityLogRecord>> = withContext(Dispatchers.IO) {
        if (!hasVerifiedAuth()) {
            return@withContext Result.failure(IllegalStateException("Verified Firebase Auth required."))
        }
        try {
            val snap = db.collection("activity_logs")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(limit)
                .get()
                .await()
            val list = snap.documents.mapNotNull { doc ->
                val action = doc.getString("action").orEmpty()
                if (action.isBlank()) return@mapNotNull null
                ActivityLogRecord(
                    logId = doc.getString("logId") ?: doc.id,
                    action = action,
                    targetType = doc.getString("targetType").orEmpty(),
                    targetId = doc.getString("targetId").orEmpty(),
                    summary = doc.getString("summary").orEmpty(),
                    actorEmail = doc.getString("actorEmail").orEmpty(),
                    actorRole = doc.getString("actorRole").orEmpty(),
                    deviceName = doc.getString("deviceName").orEmpty(),
                    createdAtLong = doc.getLong("createdAtLong")
                        ?: doc.getTimestamp("createdAt")?.toDate()?.time
                        ?: 0L
                )
            }
            Result.success(list)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val ffe = e as? com.google.firebase.firestore.FirebaseFirestoreException
            if (ffe?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
                Result.failure(IllegalStateException("Missing Firestore index for activity_logs — create in Firebase Console", e))
            } else {
                Result.failure(e)
            }
        }
    }
}

data class AppVersionPolicy(
    val minSupportedVersionCode: Int = 1,
    val latestVersionCode: Int = 1,
    val updateMessage: String = "",
    val updateUrl: String = ""
)

data class ActivityLogRecord(
    val logId: String,
    val action: String,
    val targetType: String,
    val targetId: String,
    val summary: String,
    val actorEmail: String,
    val actorRole: String,
    val deviceName: String,
    val createdAtLong: Long
)

object ActivityLogPayloadBuilder {
    private val SENSITIVE_PATTERN = Regex("(?i)(pin|password|secret|token)\\s*[:=]\\s*\\S+")

    fun sanitizeSummary(raw: String): String {
        return raw.replace(SENSITIVE_PATTERN, "[REDACTED]")
            .trim()
            .take(240)
            .ifBlank { "Critical action recorded" }
    }

    fun buildPayload(
        logId: String,
        action: String,
        targetType: String,
        targetId: String,
        summary: String,
        actorEmail: String,
        actorRole: String,
        deviceId: String,
        deviceName: String,
        createdAtLong: Long,
        ownerUid: String,
        serverTimestampValue: Any
    ): Map<String, Any> = mapOf(
        "logId" to logId.trim().take(128),
        "action" to action.trim().take(64),
        "targetType" to targetType.trim().take(64),
        "targetId" to targetId.trim().take(128),
        "summary" to sanitizeSummary(summary),
        "actorEmail" to actorEmail.trim().lowercase(),
        "actorRole" to if (actorRole.uppercase() == "ADMIN") "ADMIN" else "CO_ADMIN",
        "deviceId" to deviceId.trim().take(128),
        "deviceName" to deviceName.trim().take(120),
        "createdAt" to serverTimestampValue,
        "createdAtLong" to createdAtLong,
        "ownerUid" to ownerUid.trim()
    )
}
