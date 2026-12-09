package com.example.data.stock

import com.example.data.model.ProductEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StockAlertSeverity {
    OUT_OF_STOCK,
    CRITICAL,
    LOW
}

data class StockAlertItem(
    val productId: String,
    val sku: String,
    val name: String,
    val category: String,
    val unit: String,
    val stockQty: Int,
    val thresholdCrates: Int,
    val severity: StockAlertSeverity
)

data class StockMonitoringState(
    val thresholdCrates: Int = StockMonitoringService.DEFAULT_LOW_STOCK_THRESHOLD,
    val criticalThresholdCrates: Int = StockMonitoringService.DEFAULT_CRITICAL_STOCK_THRESHOLD,
    val lowStockItems: List<StockAlertItem> = emptyList(),
    val totalAlertCount: Int = 0,
    val outOfStockCount: Int = 0,
    val criticalCount: Int = 0,
    val newlyTriggeredAlert: StockAlertItem? = null,
    val isRealtimeActive: Boolean = false,
    val lastEvaluatedAt: Long = 0L
)

/**
 * Real-time stock monitoring service that continuously evaluates Arokya product
 * inventory levels from live Room + Firestore product updates against a configurable
 * crate threshold and surfaces navigation badge counts and live alert banners.
 */
class StockMonitoringService(
    initialThresholdCrates: Int = DEFAULT_LOW_STOCK_THRESHOLD,
    private val criticalThresholdCrates: Int = DEFAULT_CRITICAL_STOCK_THRESHOLD
) {
    private val _state = MutableStateFlow(
        StockMonitoringState(
            thresholdCrates = initialThresholdCrates.coerceAtLeast(1),
            criticalThresholdCrates = criticalThresholdCrates.coerceAtLeast(1)
        )
    )
    val state: StateFlow<StockMonitoringState> = _state.asStateFlow()

    private var latestProducts: List<ProductEntity> = emptyList()
    private val previouslyBelowIds = mutableSetOf<String>()
    private var hasInitializedBaseline = false

    fun onProductsSnapshot(
        products: List<ProductEntity>,
        isRealtimeActive: Boolean
    ) {
        latestProducts = products
        reEvaluate(isRealtimeActive = isRealtimeActive)
    }

    fun onRemoteProductStockChanged(
        productId: String,
        newStockQty: Int,
        isRealtimeActive: Boolean = true
    ) {
        if (latestProducts.isEmpty()) return
        latestProducts = latestProducts.map { prod ->
            if (prod.id == productId) prod.copy(stockQty = newStockQty) else prod
        }
        reEvaluate(isRealtimeActive = isRealtimeActive)
    }

    fun setRealtimeActive(active: Boolean) {
        _state.value = _state.value.copy(isRealtimeActive = active)
    }

    fun updateThreshold(newThresholdCrates: Int) {
        val clamped = newThresholdCrates.coerceIn(1, 500)
        _state.value = _state.value.copy(thresholdCrates = clamped)
        reEvaluate(isRealtimeActive = _state.value.isRealtimeActive)
    }

    fun dismissBannerAlert() {
        _state.value = _state.value.copy(newlyTriggeredAlert = null)
    }

    private fun reEvaluate(isRealtimeActive: Boolean) {
        val threshold = _state.value.thresholdCrates
        val evaluated = evaluateArokyaStock(
            products = latestProducts,
            thresholdCrates = threshold,
            criticalThresholdCrates = criticalThresholdCrates
        )
        val currentBelowIds = evaluated.map { it.productId }.toSet()

        val newlyCrossed = if (hasInitializedBaseline) {
            evaluated.firstOrNull { it.productId !in previouslyBelowIds }
        } else {
            // On initial load, surface the most severe item if stock is already low
            evaluated.firstOrNull()
        }

        if (latestProducts.isNotEmpty()) {
            hasInitializedBaseline = true
        }
        previouslyBelowIds.clear()
        previouslyBelowIds.addAll(currentBelowIds)

        val currentBanner = _state.value.newlyTriggeredAlert
        val updatedBanner = when {
            newlyCrossed != null -> newlyCrossed
            currentBanner != null && currentBanner.productId in currentBelowIds ->
                evaluated.firstOrNull { it.productId == currentBanner.productId }
            else -> null
        }

        _state.value = StockMonitoringState(
            thresholdCrates = threshold,
            criticalThresholdCrates = criticalThresholdCrates,
            lowStockItems = evaluated,
            totalAlertCount = evaluated.size,
            outOfStockCount = evaluated.count { it.severity == StockAlertSeverity.OUT_OF_STOCK },
            criticalCount = evaluated.count { it.severity == StockAlertSeverity.CRITICAL },
            newlyTriggeredAlert = updatedBanner,
            isRealtimeActive = isRealtimeActive,
            lastEvaluatedAt = System.currentTimeMillis()
        )
    }

    companion object {
        const val DEFAULT_LOW_STOCK_THRESHOLD = 10
        const val DEFAULT_CRITICAL_STOCK_THRESHOLD = 3

        fun isArokyaProduct(product: ProductEntity): Boolean {
            return product.name.contains("Arokya", ignoreCase = true) ||
                product.category.contains("Arokya", ignoreCase = true) ||
                product.sku.startsWith("ARO", ignoreCase = true)
        }

        fun evaluateArokyaStock(
            products: List<ProductEntity>,
            thresholdCrates: Int = DEFAULT_LOW_STOCK_THRESHOLD,
            criticalThresholdCrates: Int = DEFAULT_CRITICAL_STOCK_THRESHOLD
        ): List<StockAlertItem> {
            val safeThreshold = thresholdCrates.coerceAtLeast(1)
            val safeCritical = criticalThresholdCrates.coerceAtLeast(1).coerceAtMost(safeThreshold)
            return products
                .asSequence()
                .filter { isArokyaProduct(it) }
                .filter { it.stockQty < safeThreshold }
                .map { product ->
                    val severity = when {
                        product.stockQty <= 0 -> StockAlertSeverity.OUT_OF_STOCK
                        product.stockQty <= safeCritical -> StockAlertSeverity.CRITICAL
                        else -> StockAlertSeverity.LOW
                    }
                    StockAlertItem(
                        productId = product.id,
                        sku = product.sku,
                        name = product.name,
                        category = product.category,
                        unit = product.unit,
                        stockQty = product.stockQty,
                        thresholdCrates = safeThreshold,
                        severity = severity
                    )
                }
                .sortedWith(compareBy<StockAlertItem> { it.stockQty }.thenBy { it.name })
                .toList()
        }
    }
}
