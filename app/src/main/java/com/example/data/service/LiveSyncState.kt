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
    val scopedRoute: String = "",
    val isScopeConfirmed: Boolean = false
) {
    val scopeKey: String get() = "$isAdminScope|${scopedStaffId.trim()}|${scopedRoute.trim()}|$isScopeConfirmed"
}

/**
 * Prevents cold-start / boot listeners from attaching with the default Admin scope before
 * [com.example.ui.AgencyViewModel] has confirmed the active user's role/route scope and auth readiness.
 */
fun canBindCloudListeners(
    hasVerifiedAuth: Boolean,
    isScopeConfirmed: Boolean,
    isAutoRetryHalted: Boolean
): Boolean = hasVerifiedAuth && isScopeConfirmed && !isAutoRetryHalted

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
    val productsListenerError: String? = null,
    val ordersListenerError: String? = null,
    val retailersListenerError: String? = null,
    val lastHeartbeatAtMs: Long = 0L,
    val lastPingLatencyMs: Long = 0L,
    val heartbeatCount: Long = 0L,
    val reconnectCount: Long = 0L,
    val lastSyncTriggerReason: String = "STANDBY",
    val lastError: String? = null,
    val lastErrorCode: String? = null,
    val lastFailedCollection: String? = null,
    val hasServerConfirmedSnapshot: Boolean = false,
    val autoRetryHaltCode: String? = null
) {
    val activeCoreListenerCount: Int
        get() = listOf(
            productsListenerActive && productsListenerError == null,
            ordersListenerActive && ordersListenerError == null,
            retailersListenerActive && retailersListenerError == null
        ).count { it }

    val statusDisplayLabel: String
        get() = when {
            !autoRetryHaltCode.isNullOrBlank() -> "PAUSED ($autoRetryHaltCode)"
            status == LiveSyncHealthStatus.LIVE_SYNCED -> "LIVE_SYNCED"
            status == LiveSyncHealthStatus.RECONNECTING -> "RECONNECTING"
            else -> "OFFLINE_QUEUE($pendingOutboxCount)"
        }

    val compactStatusLabel: String
        get() = when {
            !autoRetryHaltCode.isNullOrBlank() -> "PAUSED ($autoRetryHaltCode)"
            status == LiveSyncHealthStatus.LIVE_SYNCED -> "Live Synced"
            status == LiveSyncHealthStatus.RECONNECTING -> "Reconnecting"
            else -> "Queue ($pendingOutboxCount)"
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
                old.retailersListenerActive == new.retailersListenerActive &&
                old.productsListenerError == new.productsListenerError &&
                old.ordersListenerError == new.ordersListenerError &&
                old.retailersListenerError == new.retailersListenerError &&
                old.lastErrorCode == new.lastErrorCode &&
                old.lastFailedCollection == new.lastFailedCollection &&
                old.hasServerConfirmedSnapshot == new.hasServerConfirmedSnapshot &&
                old.autoRetryHaltCode == new.autoRetryHaltCode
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
            scopedRoute = scopedRoute.trim(),
            isScopeConfirmed = true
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
data class CloudHealthTransitionEvent(
    val id: String = java.util.UUID.randomUUID().toString(),
    val previousState: String,
    val newState: String,
    val reason: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val errorCode: String? = null,
    val recoveryResult: String? = null
)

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
    val lastProbeErrorCode: String? = null,
    val consecutiveTransientFailures: Int = 0,
    val lastTransientError: String? = null,
    val lastTransientErrorCode: String? = null,
    val lastTransientErrorAtMs: Long = 0L
)

object CloudSyncTelemetryStore {

    const val TRANSIENT_FAILURE_THRESHOLD = 2
    private const val MAX_TRANSITIONS = 40

    private val FATAL_CODES = setOf(
        "PERMISSION_DENIED",
        "UNAUTHENTICATED",
        "INVALID_ARGUMENT",
        "FAILED_PRECONDITION",
        "NOT_FOUND",
        "EMAIL_NOT_VERIFIED",
        "NOT_AUTHORIZED"
    )

    private val TRANSIENT_CODES = setOf(
        "UNAVAILABLE",
        "DEADLINE_EXCEEDED",
        "ABORTED",
        "INTERNAL",
        "UNKNOWN",
        "RESOURCE_EXHAUSTED",
        "TIMEOUT",
        "PING_TIMEOUT",
        "PING_TIMEOUT_4S",
        "CACHE_ONLY"
    )

    internal fun isTransientFirestoreError(errorCode: String?, message: String?): Boolean {
        val code = errorCode?.trim()?.uppercase().orEmpty()
        if (code in FATAL_CODES) return false
        if (code in TRANSIENT_CODES) return true
        val lower = message.orEmpty().lowercase()
        if (lower.contains("permission_denied") || lower.contains("unauthenticated") || lower.contains("not verified")) {
            return false
        }
        return lower.contains("timeout") ||
            lower.contains("timed out") ||
            lower.contains("unavailable") ||
            lower.contains("deadline_exceeded") ||
            lower.contains("unable to resolve host") ||
            lower.contains("connection reset") ||
            lower.contains("network error") ||
            lower.contains("reconnecting")
    }

    private fun isFatalCode(errorCode: String?, message: String? = null): Boolean {
        val code = errorCode?.trim()?.uppercase().orEmpty()
        if (code in FATAL_CODES) return true
        val upperMsg = message.orEmpty().uppercase()
        return upperMsg.contains("PERMISSION_DENIED") || upperMsg.contains("UNAUTHENTICATED")
    }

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

    private val _healthTransitions = MutableStateFlow<List<CloudHealthTransitionEvent>>(emptyList())
    val healthTransitions: StateFlow<List<CloudHealthTransitionEvent>> = _healthTransitions.asStateFlow()

    fun markServerRead(isFromServer: Boolean, atMs: Long = System.currentTimeMillis()) {
        if (!isFromServer) return
        _hasServerConfirmedSnapshot.value = true
        _lastServerReadAtMs.value = atMs
        _snapshot.update { current ->
            val preserveFatalListener = isFatalCode(current.lastListenerErrorCode, current.lastListenerError)
            val preserveFatalProbe = isFatalCode(current.lastProbeErrorCode, current.lastProbeError)
            val nextListenerErr = if (preserveFatalListener) current.lastListenerError else null
            val nextListenerCode = if (preserveFatalListener) current.lastListenerErrorCode else null
            _lastListenerError.value = nextListenerErr
            _lastListenerErrorCode.value = nextListenerCode
            current.copy(
                hasServerConfirmedSnapshot = true,
                lastServerReadAtMs = atMs,
                lastListenerError = nextListenerErr,
                lastListenerErrorCode = nextListenerCode,
                lastProbeError = if (preserveFatalProbe) current.lastProbeError else null,
                lastProbeErrorCode = if (preserveFatalProbe) current.lastProbeErrorCode else null,
                consecutiveTransientFailures = 0,
                lastTransientError = null,
                lastTransientErrorCode = null
            )
        }
    }

    fun markServerWrite(atMs: Long = System.currentTimeMillis()) {
        _lastServerWriteAtMs.value = atMs
        _snapshot.update { current ->
            val preserveFatalProbe = isFatalCode(current.lastProbeErrorCode, current.lastProbeError)
            current.copy(
                lastServerWriteAtMs = atMs,
                lastProbeError = if (preserveFatalProbe) current.lastProbeError else null,
                lastProbeErrorCode = if (preserveFatalProbe) current.lastProbeErrorCode else null,
                consecutiveTransientFailures = 0,
                lastTransientError = null,
                lastTransientErrorCode = null
            )
        }
    }

    fun recordPingResult(ok: Boolean, latencyMs: Long, errorMessage: String? = null, errorCode: String? = null) {
        val now = System.currentTimeMillis()
        _lastPingLatencyMs.value = latencyMs
        if (ok) {
            _lastServerPingOk.value = true
            _hasServerConfirmedSnapshot.value = true
            _lastServerReadAtMs.value = now
            _snapshot.update { current ->
                val hadTransient = current.consecutiveTransientFailures > 0 ||
                    (current.lastListenerError != null && !isFatalCode(current.lastListenerErrorCode, current.lastListenerError))
                val preserveFatalListener = isFatalCode(current.lastListenerErrorCode, current.lastListenerError)
                val preserveFatalProbe = isFatalCode(current.lastProbeErrorCode, current.lastProbeError)
                val nextListenerErr = if (preserveFatalListener) current.lastListenerError else null
                val nextListenerCode = if (preserveFatalListener) current.lastListenerErrorCode else null
                _lastListenerError.value = nextListenerErr
                _lastListenerErrorCode.value = nextListenerCode
                if (hadTransient) {
                    recordHealthTransition(
                        previousState = if (current.consecutiveTransientFailures >= TRANSIENT_FAILURE_THRESHOLD) "DEGRADED" else "LIVE",
                        newState = if (preserveFatalListener || preserveFatalProbe) "DEGRADED" else "LIVE",
                        reason = "Server ping verified (${latencyMs}ms)",
                        errorCode = null,
                        recoveryResult = if (preserveFatalListener || preserveFatalProbe) "FATAL_ERROR_STILL_ACTIVE" else "RECOVERED",
                        atMs = now
                    )
                }
                current.copy(
                    hasServerConfirmedSnapshot = true,
                    lastServerReadAtMs = now,
                    lastServerPingOk = true,
                    lastPingLatencyMs = latencyMs,
                    lastListenerError = nextListenerErr,
                    lastListenerErrorCode = nextListenerCode,
                    lastProbeError = if (preserveFatalProbe) current.lastProbeError else null,
                    lastProbeErrorCode = if (preserveFatalProbe) current.lastProbeErrorCode else null,
                    consecutiveTransientFailures = 0,
                    lastTransientError = null,
                    lastTransientErrorCode = null
                )
            }
        } else {
            val isTransient = isTransientFirestoreError(errorCode, errorMessage)
            _snapshot.update { current ->
                val nextTransientCount = if (isTransient) current.consecutiveTransientFailures + 1 else current.consecutiveTransientFailures
                val shouldEscalate = !isTransient ||
                    !current.hasServerConfirmedSnapshot ||
                    nextTransientCount >= TRANSIENT_FAILURE_THRESHOLD
                val effectiveCode = errorCode ?: if (isTransient) "TIMEOUT" else null
                val effectiveMsg = errorMessage?.takeIf { it.isNotBlank() }
                if (shouldEscalate) {
                    _lastServerPingOk.value = false
                    if (effectiveMsg != null) {
                        _lastListenerError.value = effectiveMsg
                        _lastListenerErrorCode.value = effectiveCode
                    }
                    current.copy(
                        lastServerPingOk = false,
                        lastPingLatencyMs = latencyMs,
                        lastListenerError = effectiveMsg ?: current.lastListenerError,
                        lastListenerErrorCode = effectiveCode ?: current.lastListenerErrorCode,
                        consecutiveTransientFailures = nextTransientCount,
                        lastTransientError = if (isTransient) effectiveMsg else current.lastTransientError,
                        lastTransientErrorCode = if (isTransient) effectiveCode else current.lastTransientErrorCode,
                        lastTransientErrorAtMs = if (isTransient) now else current.lastTransientErrorAtMs
                    )
                } else {
                    recordHealthTransition(
                        previousState = "LIVE",
                        newState = "LIVE",
                        reason = "Transient ping blip buffered ($nextTransientCount/$TRANSIENT_FAILURE_THRESHOLD): ${effectiveMsg ?: "timeout"}",
                        errorCode = effectiveCode,
                        recoveryResult = "RECHECK_SCHEDULED",
                        atMs = now
                    )
                    current.copy(
                        lastPingLatencyMs = latencyMs,
                        consecutiveTransientFailures = nextTransientCount,
                        lastTransientError = effectiveMsg ?: current.lastTransientError,
                        lastTransientErrorCode = effectiveCode ?: current.lastTransientErrorCode,
                        lastTransientErrorAtMs = now
                    )
                }
            }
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
            _snapshot.update { current ->
                if (current.lastListenerError != null || current.lastProbeError != null || current.consecutiveTransientFailures > 0) {
                    recordHealthTransition(
                        previousState = "DEGRADED",
                        newState = "LIVE",
                        reason = "Authenticated server read & write probe verified (${latencyMs}ms)",
                        errorCode = null,
                        recoveryResult = "RECOVERED",
                        atMs = now
                    )
                }
                current.copy(
                    hasServerConfirmedSnapshot = true,
                    lastServerReadAtMs = now,
                    lastServerWriteAtMs = now,
                    lastServerPingOk = true,
                    lastPingLatencyMs = latencyMs,
                    lastListenerError = null,
                    lastListenerErrorCode = null,
                    lastProbeAtMs = now,
                    lastProbeReadOk = true,
                    lastProbeWriteOk = true,
                    lastProbeError = null,
                    lastProbeErrorCode = null,
                    consecutiveTransientFailures = 0,
                    lastTransientError = null,
                    lastTransientErrorCode = null
                )
            }
        } else {
            val isTransient = isTransientFirestoreError(errorCode, errorMessage)
            _snapshot.update { current ->
                val nextTransientCount = if (isTransient) current.consecutiveTransientFailures + 1 else current.consecutiveTransientFailures
                val shouldEscalate = !isTransient ||
                    !current.hasServerConfirmedSnapshot ||
                    nextTransientCount >= TRANSIENT_FAILURE_THRESHOLD
                val nextListenerErr = if (shouldEscalate && !errorMessage.isNullOrBlank()) errorMessage else current.lastListenerError
                val nextListenerCode = if (shouldEscalate && !errorMessage.isNullOrBlank()) errorCode else current.lastListenerErrorCode
                _lastListenerError.value = nextListenerErr
                _lastListenerErrorCode.value = nextListenerCode
                if (!shouldEscalate) {
                    recordHealthTransition(
                        previousState = "LIVE",
                        newState = "LIVE",
                        reason = "Transient probe blip buffered ($nextTransientCount/$TRANSIENT_FAILURE_THRESHOLD): ${errorMessage ?: "timeout"}",
                        errorCode = errorCode,
                        recoveryResult = "RECHECK_SCHEDULED",
                        atMs = now
                    )
                }
                current.copy(
                    hasServerConfirmedSnapshot = if (readOk) true else current.hasServerConfirmedSnapshot,
                    lastServerReadAtMs = if (readOk) now else current.lastServerReadAtMs,
                    lastServerWriteAtMs = if (writeOk) now else current.lastServerWriteAtMs,
                    lastServerPingOk = if (shouldEscalate) (readOk && writeOk) else current.lastServerPingOk,
                    lastPingLatencyMs = latencyMs,
                    lastListenerError = nextListenerErr,
                    lastListenerErrorCode = nextListenerCode,
                    lastProbeAtMs = now,
                    lastProbeReadOk = readOk,
                    lastProbeWriteOk = writeOk,
                    lastProbeError = if (shouldEscalate) errorMessage else current.lastProbeError,
                    lastProbeErrorCode = if (shouldEscalate) errorCode else current.lastProbeErrorCode,
                    consecutiveTransientFailures = nextTransientCount,
                    lastTransientError = if (isTransient) errorMessage else current.lastTransientError,
                    lastTransientErrorCode = if (isTransient) errorCode else current.lastTransientErrorCode,
                    lastTransientErrorAtMs = if (isTransient) now else current.lastTransientErrorAtMs
                )
            }
        }
    }

    fun markListenerError(message: String?, errorCode: String? = null) {
        if (message.isNullOrBlank()) return
        val now = System.currentTimeMillis()
        val isTransient = isTransientFirestoreError(errorCode, message)
        _snapshot.update { current ->
            val nextTransientCount = if (isTransient) current.consecutiveTransientFailures + 1 else current.consecutiveTransientFailures
            val shouldEscalate = !isTransient ||
                !current.hasServerConfirmedSnapshot ||
                nextTransientCount >= TRANSIENT_FAILURE_THRESHOLD
            if (shouldEscalate) {
                _lastListenerError.value = message
                _lastListenerErrorCode.value = errorCode
                current.copy(
                    lastListenerError = message,
                    lastListenerErrorCode = errorCode ?: current.lastListenerErrorCode,
                    consecutiveTransientFailures = nextTransientCount,
                    lastTransientError = if (isTransient) message else current.lastTransientError,
                    lastTransientErrorCode = if (isTransient) errorCode else current.lastTransientErrorCode,
                    lastTransientErrorAtMs = if (isTransient) now else current.lastTransientErrorAtMs
                )
            } else {
                recordHealthTransition(
                    previousState = "LIVE",
                    newState = "LIVE",
                    reason = "Transient listener hiccup buffered ($nextTransientCount/$TRANSIENT_FAILURE_THRESHOLD): ${message.take(70)}",
                    errorCode = errorCode,
                    recoveryResult = "AUTO_RECONNECTING",
                    atMs = now
                )
                current.copy(
                    consecutiveTransientFailures = nextTransientCount,
                    lastTransientError = message,
                    lastTransientErrorCode = errorCode,
                    lastTransientErrorAtMs = now
                )
            }
        }
    }

    fun clearTransientErrors() {
        _snapshot.update { current ->
            val preserveFatalListener = isFatalCode(current.lastListenerErrorCode, current.lastListenerError)
            val preserveFatalProbe = isFatalCode(current.lastProbeErrorCode, current.lastProbeError)
            val nextListenerErr = if (preserveFatalListener) current.lastListenerError else null
            val nextListenerCode = if (preserveFatalListener) current.lastListenerErrorCode else null
            _lastListenerError.value = nextListenerErr
            _lastListenerErrorCode.value = nextListenerCode
            current.copy(
                lastListenerError = nextListenerErr,
                lastListenerErrorCode = nextListenerCode,
                lastProbeError = if (preserveFatalProbe) current.lastProbeError else null,
                lastProbeErrorCode = if (preserveFatalProbe) current.lastProbeErrorCode else null,
                consecutiveTransientFailures = 0,
                lastTransientError = null,
                lastTransientErrorCode = null
            )
        }
    }

    fun clearErrors() {
        _lastListenerError.value = null
        _lastListenerErrorCode.value = null
        _snapshot.update {
            it.copy(
                lastListenerError = null,
                lastListenerErrorCode = null,
                lastProbeError = null,
                lastProbeErrorCode = null,
                consecutiveTransientFailures = 0,
                lastTransientError = null,
                lastTransientErrorCode = null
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
                lastProbeErrorCode = null,
                consecutiveTransientFailures = 0,
                lastTransientError = null,
                lastTransientErrorCode = null,
                lastTransientErrorAtMs = 0L
            )
        }
    }

    fun recordHealthTransition(
        previousState: String,
        newState: String,
        reason: String,
        errorCode: String? = null,
        recoveryResult: String? = null,
        atMs: Long = System.currentTimeMillis()
    ) {
        val event = CloudHealthTransitionEvent(
            previousState = previousState,
            newState = newState,
            reason = reason.take(140),
            timestampMs = atMs,
            errorCode = errorCode?.takeIf { it.isNotBlank() },
            recoveryResult = recoveryResult?.takeIf { it.isNotBlank() }
        )
        _healthTransitions.update { current ->
            val top = current.firstOrNull()
            if (top != null &&
                top.previousState == event.previousState &&
                top.newState == event.newState &&
                top.reason == event.reason &&
                top.errorCode == event.errorCode &&
                (event.timestampMs - top.timestampMs) < 5_000L
            ) {
                current
            } else {
                (listOf(event) + current).take(MAX_TRANSITIONS)
            }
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

    @Volatile
    private var autoRetryHaltedUntilMs: Long = 0L

    @Volatile
    private var autoRetryHaltReasonCode: String? = null

    private const val AUTO_RETRY_COOLDOWN_MS = 20L * 60L * 1000L // 20 minutes

    fun tripAutoRetryBreaker(errorCode: String?, reason: String? = null, nowMs: Long = System.currentTimeMillis()) {
        val normCode = errorCode?.trim()?.uppercase()
        if (normCode == "PERMISSION_DENIED" || normCode == "RESOURCE_EXHAUSTED") {
            autoRetryHaltedUntilMs = nowMs + AUTO_RETRY_COOLDOWN_MS
            autoRetryHaltReasonCode = normCode
            recordHealthTransition(
                previousState = "RETRYING",
                newState = "HALTED($normCode)",
                reason = reason?.take(120) ?: "Auto-retries halted for 20m due to $normCode",
                errorCode = normCode,
                recoveryResult = "BREAKER_OPEN",
                atMs = nowMs
            )
        }
    }

    fun isAutoRetryHalted(nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = autoRetryHaltedUntilMs
        return until > 0L && nowMs < until
    }

    fun autoRetryHaltCode(nowMs: Long = System.currentTimeMillis()): String? {
        return if (isAutoRetryHalted(nowMs)) autoRetryHaltReasonCode else null
    }

    fun clearAutoRetryBreaker() {
        autoRetryHaltedUntilMs = 0L
        autoRetryHaltReasonCode = null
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
        _healthTransitions.value = emptyList()
        clearAutoRetryBreaker()
    }
}

/**
 * Rate-limiter for active `sync_probes` Firestore read/write checks.
 * Periodic 15s/45s heartbeats are ALWAYS blocked (zero Spark quota burn).
 * Only manual refresh, offline->online reconnect, or foreground resume are permitted,
 * capped at 1 probe per 10 minutes and max 20 probes per rolling hour.
 */
object SyncProbeRateLimiter {
    const val MIN_INTERVAL_MS = 10L * 60L * 1000L // 10 minutes
    const val HOUR_WINDOW_MS = 60L * 60L * 1000L
    const val MAX_PROBES_PER_HOUR = 20

    private val allowedTriggers = setOf(
        "MANUAL",
        "MANUAL_REFRESH",
        "NETWORK_RECONNECT",
        "NETWORK_SWITCH",
        "FOREGROUND_RESUME",
        "RESUME"
    )

    private val probeTimestampsMs = ArrayDeque<Long>()

    @Synchronized
    fun shouldAllowActiveProbe(triggerReason: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val norm = triggerReason.trim().uppercase()
        if (norm !in allowedTriggers) return false
        if (CloudSyncTelemetryStore.isAutoRetryHalted(nowMs)) return false

        while (probeTimestampsMs.isNotEmpty() && (nowMs - probeTimestampsMs.first()) >= HOUR_WINDOW_MS) {
            probeTimestampsMs.removeFirst()
        }
        if (probeTimestampsMs.size >= MAX_PROBES_PER_HOUR) return false

        val lastProbeAt = probeTimestampsMs.lastOrNull()
        if (lastProbeAt != null && (nowMs - lastProbeAt) < MIN_INTERVAL_MS && norm != "MANUAL" && norm != "MANUAL_REFRESH") {
            return false
        }
        if (lastProbeAt != null && (nowMs - lastProbeAt) < 5_000L) {
            // Even manual taps are debounced within 5s to prevent double-tap quota spikes
            return false
        }

        probeTimestampsMs.addLast(nowMs)
        return true
    }

    @Synchronized
    fun resetForTest() {
        probeTimestampsMs.clear()
    }
}



