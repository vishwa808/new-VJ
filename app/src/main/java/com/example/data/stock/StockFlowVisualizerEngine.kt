package com.example.data.stock

import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.VanInventoryEntity
import kotlin.math.ceil

enum class StockDisplayUnit {
    CRATES,
    UNITS
}

enum class StockMovementType {
    INWARD_ADDITION,
    ORDER_DEDUCTION
}

data class StockMovementEvent(
    val id: String,
    val type: StockMovementType,
    val productId: String,
    val productName: String,
    val cratesDelta: Int,
    val unitsDelta: Int,
    val referenceLabel: String,
    val actorLabel: String,
    val timestamp: Long
)

data class ProductStockFlowItem(
    val productId: String,
    val sku: String,
    val name: String,
    val category: String,
    val unitLabel: String,
    val unitsPerCrate: Int,
    val currentCrates: Int,
    val currentUnits: Int,
    val transitCrates: Int,
    val transitLooseUnits: Int,
    val inwardAddedCrates: Int,
    val inwardAddedUnits: Int,
    val orderDeductedCrates: Int,
    val orderDeductedUnits: Int,
    val impliedOpeningCrates: Int,
    val impliedOpeningUnits: Int,
    val netDeltaCrates: Int,
    val netDeltaUnits: Int,
    val isLowStock: Boolean,
    val latestBatchNumber: String? = null
) {
    fun matchesCategory(filterCategory: String): Boolean {
        if (filterCategory.isBlank() || filterCategory.equals("All", ignoreCase = true)) return true
        val cleanFilter = filterCategory.trim().removePrefix("Arokya ").removePrefix("Hatsun ").trim()
        return category.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .any { cat ->
                val cleanCat = cat.removePrefix("Arokya ").removePrefix("Hatsun ").trim()
                cat.equals(filterCategory, ignoreCase = true) ||
                    cleanCat.equals(cleanFilter, ignoreCase = true) ||
                    cat.contains(filterCategory, ignoreCase = true) ||
                    (cleanFilter.isNotEmpty() && cat.contains(cleanFilter, ignoreCase = true))
            } || category.contains(filterCategory, ignoreCase = true) ||
            (cleanFilter.isNotEmpty() && category.contains(cleanFilter, ignoreCase = true))
    }
}

data class StockFlowSnapshot(
    val totalWarehouseCrates: Int = 0,
    val totalWarehouseUnits: Int = 0,
    val totalTransitCrates: Int = 0,
    val totalTransitLooseUnits: Int = 0,
    val totalInwardAddedCrates: Int = 0,
    val totalInwardAddedUnits: Int = 0,
    val totalOrderDeductedCrates: Int = 0,
    val totalOrderDeductedUnits: Int = 0,
    val netFlowCrates: Int = 0,
    val netFlowUnits: Int = 0,
    val lowStockCount: Int = 0,
    val thresholdCrates: Int = StockMonitoringService.DEFAULT_LOW_STOCK_THRESHOLD,
    val isRealtimeActive: Boolean = false,
    val productFlows: List<ProductStockFlowItem> = emptyList(),
    val recentMovements: List<StockMovementEvent> = emptyList(),
    val lastUpdatedAt: Long = 0L
)

/**
 * Pure domain calculator translating Room/Firestore products, van inventories,
 * order line-item deductions, and supplier inward purchase additions into a
 * unified real-time crate + individual unit stock flow snapshot.
 */
object StockFlowVisualizerEngine {

    private val UNITS_OF_REGEX = Regex("\\bof\\s+(\\d+)\\b", RegexOption.IGNORE_CASE)
    private const val DEFAULT_UNITS_PER_CRATE = 20

    fun parseUnitsPerCrate(unitDescription: String, fallback: Int = DEFAULT_UNITS_PER_CRATE): Int {
        val match = UNITS_OF_REGEX.find(unitDescription)
        val parsed = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        return if (parsed != null && parsed in 1..500) parsed else fallback.coerceAtLeast(1)
    }

    fun isIndividualUnitOrderItem(unitLabel: String): Boolean {
        val normalized = unitLabel.trim().lowercase()
        if (normalized.isEmpty()) return false
        val hasContainerKeyword = normalized.contains("crate") ||
            normalized.contains("tray") ||
            normalized.contains("box") ||
            normalized.contains("carton")
        if (hasContainerKeyword) return false
        return normalized == "piece" ||
            normalized == "pieces" ||
            normalized == "pcs" ||
            normalized == "pouch" ||
            normalized == "pouches" ||
            normalized == "pack" ||
            normalized == "packs" ||
            normalized == "tub" ||
            normalized == "tubs" ||
            normalized == "unit" ||
            normalized == "units"
    }

    fun computeSnapshot(
        products: List<ProductEntity>,
        orderItems: List<OrderItemEntity>,
        purchaseItems: List<ArokyaPurchaseItemEntity>,
        orders: List<OrderEntity> = emptyList(),
        purchases: List<ArokyaPurchaseInvoiceEntity> = emptyList(),
        vanInventories: List<VanInventoryEntity> = emptyList(),
        thresholdCrates: Int = StockMonitoringService.DEFAULT_LOW_STOCK_THRESHOLD,
        isRealtimeActive: Boolean = false,
        evaluatedAtMs: Long = System.currentTimeMillis()
    ): StockFlowSnapshot {
        val safeThreshold = thresholdCrates.coerceAtLeast(1)
        val ordersById = orders.associateBy { it.id }
        val purchasesById = purchases.associateBy { it.id }
        val productsById = products.associateBy { it.id }

        val orderItemsByProduct = orderItems.groupBy { it.productId }
        val purchaseItemsByProduct = purchaseItems.groupBy { it.productId }
        val vanByProduct = vanInventories.groupBy { it.productId }

        val productFlows = products.map { product ->
            val unitsPerCrate = parseUnitsPerCrate(product.unit)
            val currentCrates = product.stockQty.coerceAtLeast(0)
            val currentUnits = currentCrates * unitsPerCrate

            val transitForProd = vanByProduct[product.id].orEmpty()
            val transitCrates = transitForProd.sumOf { it.trayStock.coerceAtLeast(0) }
            val transitLooseUnits = transitForProd.sumOf { it.pieceStock.coerceAtLeast(0) }

            val inwardForProd = purchaseItemsByProduct[product.id].orEmpty()
            val inwardAddedCrates = inwardForProd.sumOf { it.quantityReceived.coerceAtLeast(0) }
            val inwardAddedUnits = inwardAddedCrates * unitsPerCrate

            val ordersForProd = orderItemsByProduct[product.id].orEmpty()
            var orderDeductedCrates = 0
            var orderDeductedUnits = 0
            for (item in ordersForProd) {
                val qty = item.quantity.coerceAtLeast(0)
                if (qty == 0) continue
                if (isIndividualUnitOrderItem(item.unit)) {
                    orderDeductedUnits += qty
                    orderDeductedCrates += ceil(qty / unitsPerCrate.toDouble()).toInt().coerceAtLeast(1)
                } else {
                    orderDeductedCrates += qty
                    orderDeductedUnits += qty * unitsPerCrate
                }
            }

            val impliedOpeningCrates = (currentCrates - inwardAddedCrates + orderDeductedCrates).coerceAtLeast(0)
            val impliedOpeningUnits = (currentUnits - inwardAddedUnits + orderDeductedUnits).coerceAtLeast(0)

            val latestBatch = inwardForProd
                .sortedByDescending { item ->
                    purchasesById[item.purchaseId]?.createdAt ?: item.id
                }
                .firstOrNull { it.batchNumber.isNotBlank() }
                ?.batchNumber

            ProductStockFlowItem(
                productId = product.id,
                sku = product.sku,
                name = product.name,
                category = product.category,
                unitLabel = product.unit,
                unitsPerCrate = unitsPerCrate,
                currentCrates = currentCrates,
                currentUnits = currentUnits,
                transitCrates = transitCrates,
                transitLooseUnits = transitLooseUnits,
                inwardAddedCrates = inwardAddedCrates,
                inwardAddedUnits = inwardAddedUnits,
                orderDeductedCrates = orderDeductedCrates,
                orderDeductedUnits = orderDeductedUnits,
                impliedOpeningCrates = impliedOpeningCrates,
                impliedOpeningUnits = impliedOpeningUnits,
                netDeltaCrates = inwardAddedCrates - orderDeductedCrates,
                netDeltaUnits = inwardAddedUnits - orderDeductedUnits,
                isLowStock = currentCrates < safeThreshold,
                latestBatchNumber = latestBatch
            )
        }

        val movementEvents = buildList {
            purchaseItems.forEachIndexed { idx, item ->
                val qtyCrates = item.quantityReceived.coerceAtLeast(0)
                if (qtyCrates <= 0) return@forEachIndexed
                val prod = productsById[item.productId]
                val unitsPerCrate = parseUnitsPerCrate(prod?.unit ?: item.packSize)
                val invoice = purchasesById[item.purchaseId]
                val batchPart = item.batchNumber.takeIf { it.isNotBlank() }?.let { " • Batch $it" } ?: ""
                val invLabel = invoice?.invoiceNumber ?: item.purchaseId.takeLast(8)
                add(
                    StockMovementEvent(
                        id = "INW-${item.purchaseId}-${item.productId}-${item.id}-$idx",
                        type = StockMovementType.INWARD_ADDITION,
                        productId = item.productId,
                        productName = item.productName.ifBlank { prod?.name ?: item.productId },
                        cratesDelta = qtyCrates,
                        unitsDelta = qtyCrates * unitsPerCrate,
                        referenceLabel = "Inward $invLabel$batchPart",
                        actorLabel = invoice?.supplierName ?: "Arokya Supplier",
                        timestamp = invoice?.createdAt ?: item.id
                    )
                )
            }

            orderItems.forEachIndexed { idx, item ->
                val qty = item.quantity.coerceAtLeast(0)
                if (qty <= 0) return@forEachIndexed
                val prod = productsById[item.productId]
                val unitsPerCrate = parseUnitsPerCrate(prod?.unit ?: "")
                val isPiece = isIndividualUnitOrderItem(item.unit)
                val unitsDeducted = if (isPiece) qty else qty * unitsPerCrate
                val cratesDeducted = if (isPiece) {
                    ceil(qty / unitsPerCrate.toDouble()).toInt().coerceAtLeast(1)
                } else {
                    qty
                }
                val order = ordersById[item.orderId]
                val shopLabel = order?.shopName?.takeIf { it.isNotBlank() } ?: "Retailer Order"
                val staffLabel = order?.staffName?.takeIf { it.isNotBlank() } ?: "Delivery Staff"
                add(
                    StockMovementEvent(
                        id = "ORD-${item.orderId}-${item.productId}-${item.id}-$idx",
                        type = StockMovementType.ORDER_DEDUCTION,
                        productId = item.productId,
                        productName = item.productName.ifBlank { prod?.name ?: item.productId },
                        cratesDelta = -cratesDeducted,
                        unitsDelta = -unitsDeducted,
                        referenceLabel = "Order #${item.orderId.takeLast(8)} • $shopLabel",
                        actorLabel = staffLabel,
                        timestamp = order?.createdAt ?: item.id
                    )
                )
            }
        }.sortedByDescending { it.timestamp }.take(12)

        val totalWarehouseCrates = productFlows.sumOf { it.currentCrates }
        val totalWarehouseUnits = productFlows.sumOf { it.currentUnits }
        val totalTransitCrates = productFlows.sumOf { it.transitCrates }
        val totalTransitLooseUnits = productFlows.sumOf { it.transitLooseUnits }
        val totalInwardCrates = productFlows.sumOf { it.inwardAddedCrates }
        val totalInwardUnits = productFlows.sumOf { it.inwardAddedUnits }
        val totalOrderCrates = productFlows.sumOf { it.orderDeductedCrates }
        val totalOrderUnits = productFlows.sumOf { it.orderDeductedUnits }

        return StockFlowSnapshot(
            totalWarehouseCrates = totalWarehouseCrates,
            totalWarehouseUnits = totalWarehouseUnits,
            totalTransitCrates = totalTransitCrates,
            totalTransitLooseUnits = totalTransitLooseUnits,
            totalInwardAddedCrates = totalInwardCrates,
            totalInwardAddedUnits = totalInwardUnits,
            totalOrderDeductedCrates = totalOrderCrates,
            totalOrderDeductedUnits = totalOrderUnits,
            netFlowCrates = totalInwardCrates - totalOrderCrates,
            netFlowUnits = totalInwardUnits - totalOrderUnits,
            lowStockCount = productFlows.count { it.isLowStock },
            thresholdCrates = safeThreshold,
            isRealtimeActive = isRealtimeActive,
            productFlows = productFlows,
            recentMovements = movementEvents,
            lastUpdatedAt = evaluatedAtMs
        )
    }
}
