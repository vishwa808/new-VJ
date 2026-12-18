package com.example.data.service

import com.example.data.model.OrderEntity
import com.example.data.model.ProductVariantEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import java.util.Collections

/**
 * Real-time health state emitted by the 15-second heartbeat loop, NetworkMonitor,
 * and LiveSyncForegroundService into [LiveSyncStatusRegistry.SyncStatusStateFlow].
 */
enum class LiveSyncHealthStatus {
    LIVE_SYNCED,
    RECONNECTING,
    OFFLINE_QUEUE
}

/**
 * Scope configuration shared between [com.example.ui.AgencyViewModel] and [LiveSyncForegroundService]
 * so background snapshot listeners always match the currently active Admin or Employee session.
 */
data class LiveSyncScopeConfig(
    val isAdminScope: Boolean = true,
    val scopedStaffId: String = "",
    val scopedRoute: String = ""
) {
    val scopeKey: String get() = "$isAdminScope|${scopedStaffId.trim()}|${scopedRoute.trim()}"
}

/**
 * Lightweight product/cart change event emitted by [LiveSyncForegroundService] after Room commit
 * so [com.example.ui.AgencyViewModel] can recalculate open carts and stock alert badges cleanly.
 */
data class LiveProductSyncSignal(
    val productId: String,
    val productName: String,
    val sellingPrice: Double,
    val mrp: Double,
    val purchaseCost: Double,
    val stockQty: Int?,
    val updatedAt: Long,
    val deleted: Boolean = false
)

data class LiveVariantsSyncSignal(
    val productId: String,
    val variants: List<ProductVariantEntity>
)

/**
 * Unified observable telemetry state for 24/7 Foreground Live Sync.
 */
data class LiveSyncTelemetryState(
    val status: LiveSyncHealthStatus = LiveSyncHealthStatus.RECONNECTING,
    val pendingOutboxCount: Int = 0,
    val isForegroundServiceRunning: Boolean = false,
    val isNetworkOnline: Boolean = true,
    val networkTransport: String = "Online",
    val isFirebaseConfigured: Boolean = false,
    val isFirebaseAuthenticated: Boolean = false,
    val productsListenerActive: Boolean = false,
    val ordersListenerActive: Boolean = false,
    val retailersListenerActive: Boolean = false,
    val lastHeartbeatAtMs: Long = 0L,
    val lastPingLatencyMs: Long = 0L,
    val heartbeatCount: Long = 0L,
    val reconnectCount: Long = 0L,
    val lastSyncTriggerReason: String = "STANDBY",
    val lastError: String? = null
) {
    val activeCoreListenerCount: Int
        get() = listOf(
            productsListenerActive,
            ordersListenerActive,
            retailersListenerActive
        ).count { it }

    val statusDisplayLabel: String
        get() = when (status) {
            LiveSyncHealthStatus.LIVE_SYNCED -> "LIVE_SYNCED"
            LiveSyncHealthStatus.RECONNECTING -> "RECONNECTING"
            LiveSyncHealthStatus.OFFLINE_QUEUE -> "OFFLINE_QUEUE($pendingOutboxCount)"
        }

    val compactStatusLabel: String
        get() = when (status) {
            LiveSyncHealthStatus.LIVE_SYNCED -> "Live Synced"
            LiveSyncHealthStatus.RECONNECTING -> "Reconnecting"
            LiveSyncHealthStatus.OFFLINE_QUEUE -> "Queue ($pendingOutboxCount)"
        }
}

/**
 * Process-wide reactive bridge shared across [LiveSyncForegroundService], [NetworkMonitor],
 * [com.example.ui.AgencyViewModel], and Jetpack Compose status UI components.
 */
object LiveSyncStatusRegistry {

    private val _syncStatusStateFlow = MutableStateFlow(LiveSyncTelemetryState())
    @Suppress("PropertyName")
    val SyncStatusStateFlow: StateFlow<LiveSyncTelemetryState> = _syncStatusStateFlow.asStateFlow()

    /**
     * Deduplicated UI-facing sync status stream that ignores noisy heartbeat counters,
     * timestamps, and retry reasons so background heartbeats never trigger full-screen
     * Compose recompositions.
     */
    val distinctUiStatusFlow: Flow<LiveSyncTelemetryState> = _syncStatusStateFlow
        .distinctUntilChanged { old, new ->
            old.status == new.status &&
                old.pendingOutboxCount == new.pendingOutboxCount &&
                old.isForegroundServiceRunning == new.isForegroundServiceRunning &&
                old.isFirebaseAuthenticated == new.isFirebaseAuthenticated &&
                old.isNetworkOnline == new.isNetworkOnline &&
                old.productsListenerActive == new.productsListenerActive &&
                old.ordersListenerActive == new.ordersListenerActive &&
                old.retailersListenerActive == new.retailersListenerActive
        }

    private val _scopeConfig = MutableStateFlow(LiveSyncScopeConfig())
    val scopeConfig: StateFlow<LiveSyncScopeConfig> = _scopeConfig.asStateFlow()

    private val _inboundRemoteOrders = MutableSharedFlow<OrderEntity>(extraBufferCapacity = 32)
    val inboundRemoteOrders: SharedFlow<OrderEntity> = _inboundRemoteOrders.asSharedFlow()

    private val _productSyncSignals = MutableSharedFlow<LiveProductSyncSignal>(extraBufferCapacity = 64)
    val productSyncSignals: SharedFlow<LiveProductSyncSignal> = _productSyncSignals.asSharedFlow()

    private val _variantSyncSignals = MutableSharedFlow<LiveVariantsSyncSignal>(extraBufferCapacity = 32)
    val variantSyncSignals: SharedFlow<LiveVariantsSyncSignal> = _variantSyncSignals.asSharedFlow()

    val locallySubmittedOrderIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    val inFlightProductIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    fun updateScope(isAdminScope: Boolean, scopedStaffId: String, scopedRoute: String) {
        val next = LiveSyncScopeConfig(
            isAdminScope = isAdminScope,
            scopedStaffId = scopedStaffId.trim(),
            scopedRoute = scopedRoute.trim()
        )
        if (_scopeConfig.value != next) {
            _scopeConfig.value = next
        }
    }

    fun updateState(transform: (LiveSyncTelemetryState) -> LiveSyncTelemetryState) {
        _syncStatusStateFlow.update { current ->
            val next = transform(current)
            if (next == current) current else next
        }
    }

    fun resolveStatus(
        isNetworkOnline: Boolean,
        pendingOutboxCount: Int,
        isPingHealthy: Boolean,
        isReconnecting: Boolean,
        hasActiveListeners: Boolean
    ): LiveSyncHealthStatus {
        return when {
            !isNetworkOnline -> LiveSyncHealthStatus.OFFLINE_QUEUE
            isReconnecting -> LiveSyncHealthStatus.RECONNECTING
            !isPingHealthy || !hasActiveListeners -> LiveSyncHealthStatus.RECONNECTING
            pendingOutboxCount > 0 -> LiveSyncHealthStatus.OFFLINE_QUEUE
            else -> LiveSyncHealthStatus.LIVE_SYNCED
        }
    }

    fun emitInboundRemoteOrder(order: OrderEntity) {
        _inboundRemoteOrders.tryEmit(order)
    }

    fun emitProductSignal(signal: LiveProductSyncSignal) {
        _productSyncSignals.tryEmit(signal)
    }

    fun emitVariantSignal(productId: String, variants: List<ProductVariantEntity>) {
        _variantSyncSignals.tryEmit(LiveVariantsSyncSignal(productId, variants))
    }

    internal fun resetForTest() {
        _syncStatusStateFlow.value = LiveSyncTelemetryState()
        _scopeConfig.value = LiveSyncScopeConfig()
        locallySubmittedOrderIds.clear()
        inFlightProductIds.clear()
        CloudSyncTelemetryStore.resetForTest()
    }
}

/**
 * Process-wide Firestore server telemetry snapshot shared across [com.example.data.firestore.FirestoreSyncManager]
 * instances, [LiveSyncForegroundService], [com.example.data.firestore.OutboxReplayProcessor],
 * [CloudHeartbeatMonitor], and [com.example.data.firestore.FirestoreCashClosingRepository].
 * Prevents throwaway manager instances from losing confirmed server read/write/probe evidence.
 */
data class CloudTelemetrySnapshot(
    val hasServerConfirmedSnapshot: Boolean = false,
    val lastServerReadAtMs: Long = 0L,
    val lastServerWriteAtMs: Long = 0L,
    val lastServerPingOk: Boolean = false,
    val lastPingLatencyMs: Long = 0L,
    val lastListenerError: String? = null,
    val lastListenerErrorCode: String? = null,
    val lastProbeAtMs: Long = 0L,
    val lastProbeReadOk: Boolean = false,
    val lastProbeWriteOk: Boolean = false,
    val lastProbeError: String? = null,
    val lastProbeErrorCode: String? = null
)

object CloudSyncTelemetryStore {

    private val defaultLogs = listOf(
        com.example.data.firestore.SyncLogItem(
            eventType = "SYSTEM_INIT",
            source = "FIRESTORE_LIVE",
            details = "Cloud Firestore (default) telemetry ready",
            latencyMs = 0L,
            isSuccess = true
        )
    )

    private val _snapshot = MutableStateFlow(CloudTelemetrySnapshot())
    val snapshot: StateFlow<CloudTelemetrySnapshot> = _snapshot.asStateFlow()

    private val _hasServerConfirmedSnapshot = MutableStateFlow(false)
    val hasServerConfirmedSnapshot: StateFlow<Boolean> = _hasServerConfirmedSnapshot.asStateFlow()

    private val _lastServerReadAtMs = MutableStateFlow(0L)
    val lastServerReadAtMs: StateFlow<Long> = _lastServerReadAtMs.asStateFlow()

    private val _lastServerWriteAtMs = MutableStateFlow(0L)
    val lastServerWriteAtMs: StateFlow<Long> = _lastServerWriteAtMs.asStateFlow()

    private val _lastServerPingOk = MutableStateFlow(false)
    val lastServerPingOk: StateFlow<Boolean> = _lastServerPingOk.asStateFlow()

    private val _lastPingLatencyMs = MutableStateFlow(0L)
    val lastPingLatencyMs: StateFlow<Long> = _lastPingLatencyMs.asStateFlow()

    private val _lastListenerError = MutableStateFlow<String?>(null)
    val lastListenerError: StateFlow<String?> = _lastListenerError.asStateFlow()

    private val _lastListenerErrorCode = MutableStateFlow<String?>(null)
    val lastListenerErrorCode: StateFlow<String?> = _lastListenerErrorCode.asStateFlow()

    private val _syncLogs = MutableStateFlow(defaultLogs)
    val syncLogs: StateFlow<List<com.example.data.firestore.SyncLogItem>> = _syncLogs.asStateFlow()

    fun markServerRead(isFromServer: Boolean, atMs: Long = System.currentTimeMillis()) {
        if (!isFromServer) return
        _hasServerConfirmedSnapshot.value = true
        _lastServerReadAtMs.value = atMs
        _lastListenerError.value = null
        _lastListenerErrorCode.value = null
        _snapshot.update {
            it.copy(
                hasServerConfirmedSnapshot = true,
                lastServerReadAtMs = atMs,
                lastListenerError = null,
                lastListenerErrorCode = null
            )
        }
    }

    fun markServerWrite(atMs: Long = System.currentTimeMillis()) {
        _lastServerWriteAtMs.value = atMs
        _snapshot.update {
            it.copy(lastServerWriteAtMs = atMs)
        }
    }

    fun recordPingResult(ok: Boolean, latencyMs: Long, errorMessage: String? = null, errorCode: String? = null) {
        val now = System.currentTimeMillis()
        _lastServerPingOk.value = ok
        _lastPingLatencyMs.value = latencyMs
        if (ok) {
            _hasServerConfirmedSnapshot.value = true
            _lastServerReadAtMs.value = now
            _lastListenerError.value = null
            _lastListenerErrorCode.value = null
        } else if (!errorMessage.isNullOrBlank()) {
            _lastListenerError.value = errorMessage
            _lastListenerErrorCode.value = errorCode
        }
        _snapshot.update {
            it.copy(
                hasServerConfirmedSnapshot = if (ok) true else it.hasServerConfirmedSnapshot,
                lastServerReadAtMs = if (ok) now else it.lastServerReadAtMs,
                lastServerPingOk = ok,
                lastPingLatencyMs = latencyMs,
                lastListenerError = if (ok) null else (errorMessage ?: it.lastListenerError),
                lastListenerErrorCode = if (ok) null else (errorCode ?: it.lastListenerErrorCode)
            )
        }
    }

    fun recordProbeResult(
        readOk: Boolean,
        writeOk: Boolean,
        latencyMs: Long,
        errorMessage: String? = null,
        errorCode: String? = null
    ) {
        val now = System.currentTimeMillis()
        if (readOk) {
            _hasServerConfirmedSnapshot.value = true
            _lastServerReadAtMs.value = now
            _lastServerPingOk.value = true
        }
        if (writeOk) {
            _lastServerWriteAtMs.value = now
        }
        _lastPingLatencyMs.value = latencyMs
        if (readOk && writeOk) {
            _lastListenerError.value = null
            _lastListenerErrorCode.value = null
        } else if (!errorMessage.isNullOrBlank()) {
            _lastListenerError.value = errorMessage
            _lastListenerErrorCode.value = errorCode
        }
        _snapshot.update {
            it.copy(
                hasServerConfirmedSnapshot = if (readOk) true else it.hasServerConfirmedSnapshot,
                lastServerReadAtMs = if (readOk) now else it.lastServerReadAtMs,
                lastServerWriteAtMs = if (writeOk) now else it.lastServerWriteAtMs,
                lastServerPingOk = readOk && writeOk,
                lastPingLatencyMs = latencyMs,
                lastListenerError = if (readOk && writeOk) null else (errorMessage ?: it.lastListenerError),
                lastListenerErrorCode = if (readOk && writeOk) null else (errorCode ?: it.lastListenerErrorCode),
                lastProbeAtMs = now,
                lastProbeReadOk = readOk,
                lastProbeWriteOk = writeOk,
                lastProbeError = if (readOk && writeOk) null else errorMessage,
                lastProbeErrorCode = if (readOk && writeOk) null else errorCode
            )
        }
    }

    fun markListenerError(message: String?, errorCode: String? = null) {
        if (message.isNullOrBlank()) return
        _lastListenerError.value = message
        _lastListenerErrorCode.value = errorCode
        _snapshot.update {
            it.copy(
                lastListenerError = message,
                lastListenerErrorCode = errorCode ?: it.lastListenerErrorCode
            )
        }
    }

    fun clearErrors() {
        _lastListenerError.value = null
        _lastListenerErrorCode.value = null
        _snapshot.update {
            it.copy(
                lastListenerError = null,
                lastListenerErrorCode = null
            )
        }
    }

    fun clearAllOnSignOut() {
        _hasServerConfirmedSnapshot.value = false
        _lastServerPingOk.value = false
        _lastListenerError.value = null
        _lastListenerErrorCode.value = null
        _snapshot.update {
            it.copy(
                hasServerConfirmedSnapshot = false,
                lastServerPingOk = false,
                lastListenerError = null,
                lastListenerErrorCode = null,
                lastProbeReadOk = false,
                lastProbeWriteOk = false,
                lastProbeError = null,
                lastProbeErrorCode = null
            )
        }
    }

    fun logEvent(
        eventType: String,
        source: String,
        details: String,
        latencyMs: Long,
        isSuccess: Boolean = true
    ) {
        val item = com.example.data.firestore.SyncLogItem(
            eventType = eventType,
            source = source,
            details = details,
            latencyMs = latencyMs,
            isSuccess = isSuccess
        )
        _syncLogs.update { current -> (listOf(item) + current).take(60) }
    }

    fun resetForTest() {
        _snapshot.value = CloudTelemetrySnapshot()
        _hasServerConfirmedSnapshot.value = false
        _lastServerReadAtMs.value = 0L
        _lastServerWriteAtMs.value = 0L
        _lastServerPingOk.value = false
        _lastPingLatencyMs.value = 0L
        _lastListenerError.value = null
        _lastListenerErrorCode.value = null
        _syncLogs.value = defaultLogs
    }
}

