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
    }
}
