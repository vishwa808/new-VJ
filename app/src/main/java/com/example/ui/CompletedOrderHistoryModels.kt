package com.example.ui

import com.example.data.model.OrderEntity
import com.example.data.sheets.SheetOrderRow
import java.text.SimpleDateFormat
import java.util.Locale

enum class CompletedOrderDataSource(val label: String) {
    CLOUD_AND_SHEETS("Cloud + Sheets"),
    FIRESTORE_CLOUD("Firestore Cloud"),
    GOOGLE_SHEETS("Google Sheets"),
    LOCAL_CACHE("Local Cache")
}

enum class CompletedOrderDatePreset(val label: String) {
    ALL("All Dates"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days"),
    THIS_MONTH("This Month"),
    CUSTOM("Custom Range")
}

data class CompletedOrderHistoryRecord(
    val orderId: String,
    val shopId: String,
    val shopName: String,
    val staffId: String,
    val staffName: String,
    val route: String = "",
    val itemsSummary: String = "",
    val totalAmount: Double,
    val cashReceived: Double,
    val paymentMode: String,
    val status: String,
    val deliveryStatus: String,
    val createdAt: Long,
    val source: CompletedOrderDataSource
)

data class CompletedOrderHistoryUiState(
    val isLoading: Boolean = false,
    val isAdminScope: Boolean = false,
    val scopedStaffId: String = "",
    val scopedStaffName: String = "",
    val records: List<CompletedOrderHistoryRecord> = emptyList(),
    val firestoreConnected: Boolean = false,
    val sheetsConnected: Boolean = false,
    val firestoreCount: Int = 0,
    val sheetsCount: Int = 0,
    val lastRefreshedAt: Long = 0L,
    val errorMessage: String? = null
)

/**
 * Determines whether an order qualifies as "Completed" for the chronological Completed Order History screen.
 */
fun isCompletedOrderStatus(status: String, deliveryStatus: String): Boolean {
    val normStatus = status.trim().uppercase(Locale.US)
    val normDelivery = deliveryStatus.trim().uppercase(Locale.US)
    if (normStatus == "CANCELLED" || normStatus == "VOID" || normDelivery == "CANCELLED") {
        return false
    }
    val completedDeliveries = setOf("DELIVERED", "COMPLETED", "COLLECTED", "PAID")
    val completedStatuses = setOf("DELIVERED", "PAID", "COMPLETED", "DELIVERED_PAID", "COLLECTED")
    return normDelivery in completedDeliveries || normStatus in completedStatuses
}

fun parseSheetOrderTimestamp(raw: String, fallbackMillis: Long = System.currentTimeMillis()): Long {
    if (raw.isBlank()) return fallbackMillis
    val trimmed = raw.trim()
    val formats = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "dd/MM/yyyy HH:mm:ss",
        "dd/MM/yyyy HH:mm",
        "yyyy-MM-dd",
        "dd/MM/yyyy"
    )
    for (pattern in formats) {
        try {
            val sdf = SimpleDateFormat(pattern, Locale.US)
            sdf.isLenient = false
            val parsed = sdf.parse(trimmed)
            if (parsed != null) return parsed.time
        } catch (_: Exception) {
        }
    }
    return fallbackMillis
}

/**
 * Role-scoped merger for Completed Order History:
 * - Admin scope (`isAdminScope = true`): merges ALL employees' completed orders across Firestore Cloud,
 *   Google Sheets (`Orders` tab), and local Room cache, tagging source provenance cleanly.
 * - Employee scope (`isAdminScope = false`): strictly returns ONLY completed orders belonging to
 *   `scopedStaffId` from Firestore Cloud (plus own offline Room fallback) and NEVER ingests multi-employee
 *   Google Sheets rows.
 */
fun mergeCompletedOrderHistory(
    isAdminScope: Boolean,
    scopedStaffId: String,
    firestoreOrders: List<OrderEntity>,
    sheetRows: List<SheetOrderRow>,
    localOrders: List<OrderEntity>,
    shopRouteById: Map<String, String> = emptyMap()
): List<CompletedOrderHistoryRecord> {
    val cleanStaffId = scopedStaffId.trim()

    fun matchesRoleScope(staffId: String): Boolean {
        return if (isAdminScope) true else staffId.trim() == cleanStaffId && cleanStaffId.isNotEmpty()
    }

    val mergedByOrderId = LinkedHashMap<String, CompletedOrderHistoryRecord>()

    // 1. Primary source: Firestore Cloud completed orders
    firestoreOrders
        .filter { isCompletedOrderStatus(it.status, it.deliveryStatus) && matchesRoleScope(it.staffId) }
        .forEach { order ->
            mergedByOrderId[order.id] = CompletedOrderHistoryRecord(
                orderId = order.id,
                shopId = order.shopId,
                shopName = order.shopName.ifBlank { "Retailer Shop" },
                staffId = order.staffId,
                staffName = order.staffName.ifBlank { order.staffId },
                route = shopRouteById[order.shopId].orEmpty(),
                itemsSummary = "",
                totalAmount = order.totalAmount,
                cashReceived = order.cashReceived,
                paymentMode = order.paymentMode.ifBlank { "CASH" },
                status = order.status,
                deliveryStatus = order.deliveryStatus,
                createdAt = order.createdAt,
                source = CompletedOrderDataSource.FIRESTORE_CLOUD
            )
        }

    // 2. Admin-only secondary live source: Google Sheets Orders tab
    if (isAdminScope) {
        sheetRows
            .filter { row ->
                row.orderId.isNotBlank() && isCompletedOrderStatus(row.orderStatus, row.deliveryStatus)
            }
            .forEach { row ->
                val existing = mergedByOrderId[row.orderId]
                if (existing != null) {
                    mergedByOrderId[row.orderId] = existing.copy(
                        route = existing.route.ifBlank { row.route },
                        itemsSummary = existing.itemsSummary.ifBlank { row.itemsSummary },
                        staffName = existing.staffName.ifBlank { row.staffName },
                        source = CompletedOrderDataSource.CLOUD_AND_SHEETS
                    )
                } else {
                    val parsedTime = parseSheetOrderTimestamp(row.orderDateTime, fallbackMillis = 0L)
                    mergedByOrderId[row.orderId] = CompletedOrderHistoryRecord(
                        orderId = row.orderId,
                        shopId = row.shopId,
                        shopName = row.shopName.ifBlank { "Retailer Shop" },
                        staffId = row.staffId,
                        staffName = row.staffName.ifBlank { row.staffId.ifBlank { "Staff" } },
                        route = row.route.ifBlank { shopRouteById[row.shopId].orEmpty() },
                        itemsSummary = row.itemsSummary,
                        totalAmount = row.totalAmount,
                        cashReceived = row.cashCollected,
                        paymentMode = row.paymentMode.ifBlank { "CASH" },
                        status = row.orderStatus.ifBlank { "COMPLETED" },
                        deliveryStatus = row.deliveryStatus.ifBlank { "DELIVERED" },
                        createdAt = parsedTime,
                        source = CompletedOrderDataSource.GOOGLE_SHEETS
                    )
                }
            }
    }

    // 3. Offline fallback: Local Room completed orders (respecting role scope!)
    localOrders
        .filter { isCompletedOrderStatus(it.status, it.deliveryStatus) && matchesRoleScope(it.staffId) }
        .forEach { order ->
            if (order.id !in mergedByOrderId) {
                mergedByOrderId[order.id] = CompletedOrderHistoryRecord(
                    orderId = order.id,
                    shopId = order.shopId,
                    shopName = order.shopName.ifBlank { "Retailer Shop" },
                    staffId = order.staffId,
                    staffName = order.staffName.ifBlank { order.staffId },
                    route = shopRouteById[order.shopId].orEmpty(),
                    itemsSummary = "",
                    totalAmount = order.totalAmount,
                    cashReceived = order.cashReceived,
                    paymentMode = order.paymentMode.ifBlank { "CASH" },
                    status = order.status,
                    deliveryStatus = order.deliveryStatus,
                    createdAt = order.createdAt,
                    source = CompletedOrderDataSource.LOCAL_CACHE
                )
            }
        }

    return mergedByOrderId.values.sortedByDescending { it.createdAt }
}

/**
 * Applies search query, date window, optional admin staff filter, and chronological ordering.
 */
fun filterCompletedOrderHistory(
    records: List<CompletedOrderHistoryRecord>,
    searchQuery: String,
    startDateMillis: Long?,
    endDateMillis: Long?,
    selectedStaffId: String?,
    isAdminScope: Boolean,
    newestFirst: Boolean = true
): List<CompletedOrderHistoryRecord> {
    val q = searchQuery.trim().lowercase(Locale.US)
    val filtered = records.filter { rec ->
        val matchesStaff = !isAdminScope || selectedStaffId.isNullOrBlank() || rec.staffId == selectedStaffId
        val matchesStart = startDateMillis == null || rec.createdAt >= startDateMillis
        val matchesEnd = endDateMillis == null || rec.createdAt <= endDateMillis
        val matchesQuery = q.isEmpty() ||
            rec.shopName.lowercase(Locale.US).contains(q) ||
            rec.orderId.lowercase(Locale.US).contains(q) ||
            rec.paymentMode.lowercase(Locale.US).contains(q) ||
            rec.route.lowercase(Locale.US).contains(q) ||
            rec.itemsSummary.lowercase(Locale.US).contains(q) ||
            (isAdminScope && rec.staffName.lowercase(Locale.US).contains(q))
        matchesStaff && matchesStart && matchesEnd && matchesQuery
    }
    return if (newestFirst) {
        filtered.sortedByDescending { it.createdAt }
    } else {
        filtered.sortedBy { it.createdAt }
    }
}
