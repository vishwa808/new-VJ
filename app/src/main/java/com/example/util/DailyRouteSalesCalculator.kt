package com.example.util

import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Aggregated single-day distribution sales and volume metrics for a delivery route.
 */
data class DailyRouteSalesPoint(
    val dateKey: String,
    val shortDayLabel: String,
    val dateBadge: String,
    val isToday: Boolean,
    val totalUnits: Int,
    val crateEquivalentVolume: Double,
    val totalRevenue: Double,
    val cashCollected: Double,
    val orderCount: Int,
    val shopsServedCount: Int,
    val topProductName: String?
)

/**
 * 7-day rolling distribution volume and sales summary for the active route.
 */
data class WeeklyRouteSalesSummary(
    val routeLabel: String,
    val isRouteLocked: Boolean,
    val days: List<DailyRouteSalesPoint>,
    val total7DayUnits: Int,
    val total7DayCrateVolume: Double,
    val total7DayRevenue: Double,
    val total7DayCashCollected: Double,
    val total7DayOrders: Int,
    val averageDailyCrateVolume: Double,
    val averageDailyRevenue: Double,
    val peakDay: DailyRouteSalesPoint?,
    val todayVsAveragePercent: Double
)

/**
 * Pure, unit-testable aggregator that computes the last 7 days of distribution volume and sales
 * strictly scoped to the currently logged-in route (for Staff) or selected route filter (for Admin).
 */
object DailyRouteSalesCalculator {

    private const val PIECES_PER_CRATE = 20.0
    private val LINE_REGEX = Regex("""(?i)\b(line|route)\s*([1-9]\d*)\b""")

    /**
     * Normalizes route strings like "Line 1: Central Bazaar & Station Beat" and "Route 1"
     * to a canonical comparable key (e.g. "line 1").
     */
    fun normalizeRouteKey(route: String): String {
        val trimmed = route.trim()
        if (trimmed.isEmpty()) return ""
        val match = LINE_REGEX.find(trimmed)
        if (match != null) {
            return "line ${match.groupValues[2]}"
        }
        return trimmed.substringBefore(":").trim().lowercase(Locale.getDefault())
    }

    /**
     * Checks whether a given order belongs to the requested delivery route.
     */
    fun orderMatchesRoute(
        order: OrderEntity,
        shopsById: Map<String, ShopEntity>,
        targetRoute: String,
        targetStaffId: String? = null
    ): Boolean {
        val targetKey = normalizeRouteKey(targetRoute)
        if (targetKey.isEmpty() || targetKey == "all" || targetKey == "all lines" || targetKey == "all routes") {
            return true
        }
        val shopRoute = shopsById[order.shopId]?.route.orEmpty()
        val shopKey = normalizeRouteKey(shopRoute)
        if (shopKey.isNotEmpty() && shopKey == targetKey) {
            return true
        }
        if (shopRoute.isNotBlank() && (
                shopRoute.contains(targetRoute, ignoreCase = true) ||
                    targetRoute.contains(shopRoute, ignoreCase = true)
                )
        ) {
            return true
        }
        // Fallback: if shop record isn't locally cached yet, match by staffId when route-locked to that worker
        return !targetStaffId.isNullOrBlank() && order.staffId == targetStaffId
    }

    /**
     * Computes crate-equivalent distribution volume for a single order item using that product's
     * configured tray count when available (falling back to 20 pieces/crate for legacy items).
     */
    fun itemCrateEquivalent(
        item: OrderItemEntity,
        trayCountByProductId: Map<String, Int> = emptyMap()
    ): Double {
        val unitLower = item.unit.lowercase(Locale.getDefault())
        val isPieceUnit = unitLower.contains("piece") ||
            unitLower.contains("loose") ||
            unitLower.endsWith("pcs") ||
            unitLower == "pc"
        val piecesPerTray = trayCountByProductId[item.productId]?.coerceAtLeast(1)?.toDouble()
            ?: PIECES_PER_CRATE
        return if (isPieceUnit) {
            item.quantity / piecesPerTray
        } else {
            item.quantity.toDouble()
        }
    }

    /**
     * Computes the rolling 7-day daily sales and distribution volume series ending on [nowMs].
     *
     * - When [currentUser] is [UserRole.STAFF], strictly locks data to [currentUser.route].
     * - When [currentUser] is [UserRole.ADMIN], filters by [adminSelectedRoute] (or all routes when null / "All Lines").
     */
    fun computeLast7Days(
        orders: List<OrderEntity>,
        orderItems: List<OrderItemEntity>,
        shops: List<ShopEntity>,
        currentUser: UserEntity,
        adminSelectedRoute: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        trayCountByProductId: Map<String, Int> = emptyMap()
    ): WeeklyRouteSalesSummary {
        val isStaffLocked = currentUser.role == UserRole.STAFF
        val effectiveRouteFilter = if (isStaffLocked) {
            currentUser.route
        } else {
            adminSelectedRoute?.takeIf { it.isNotBlank() && !it.equals("All Lines", ignoreCase = true) } ?: "All Lines"
        }

        val shopsById = shops.associateBy { it.id }
        val itemsByOrderId = orderItems.groupBy { it.orderId }

        val dateKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortDayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val dateBadgeFormat = SimpleDateFormat("dd MMM", Locale.getDefault())

        // Build 7 consecutive calendar days ending today (local midnight anchored)
        val endCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val windowEndMs = endCal.timeInMillis

        val startCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -6)
        }
        val windowStartMs = startCal.timeInMillis

        val dayBuckets = LinkedHashMap<String, Triple<String, String, Boolean>>(7)
        val cursor = startCal.clone() as Calendar
        for (i in 0 until 7) {
            val d = cursor.time
            val key = dateKeyFormat.format(d)
            val isToday = (i == 6)
            val label = if (isToday) "Today" else shortDayFormat.format(d)
            val badge = dateBadgeFormat.format(d)
            dayBuckets[key] = Triple(label, badge, isToday)
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }

        val filteredOrders = orders.filter { order ->
            order.createdAt in windowStartMs..windowEndMs &&
                orderMatchesRoute(
                    order = order,
                    shopsById = shopsById,
                    targetRoute = effectiveRouteFilter,
                    targetStaffId = if (isStaffLocked) currentUser.id else null
                )
        }

        val ordersByDateKey = filteredOrders.groupBy { dateKeyFormat.format(Date(it.createdAt)) }

        val dailyPoints = dayBuckets.map { (dateKey, meta) ->
            val dayOrders = ordersByDateKey[dateKey].orEmpty()
            var totalUnits = 0
            var totalCrates = 0.0
            val productVolumeMap = HashMap<String, Double>()

            dayOrders.forEach { order ->
                val items = itemsByOrderId[order.id].orEmpty()
                if (items.isNotEmpty()) {
                    items.forEach { item ->
                        totalUnits += item.quantity
                        val crateEq = itemCrateEquivalent(item, trayCountByProductId)
                        totalCrates += crateEq
                        productVolumeMap[item.productName] =
                            (productVolumeMap[item.productName] ?: 0.0) + crateEq
                    }
                } else {
                    // Graceful fallback if an order was synced without line items
                    totalUnits += 1
                    totalCrates += 1.0
                }
            }

            val topProduct = productVolumeMap.maxByOrNull { it.value }?.key
            DailyRouteSalesPoint(
                dateKey = dateKey,
                shortDayLabel = meta.first,
                dateBadge = meta.second,
                isToday = meta.third,
                totalUnits = totalUnits,
                crateEquivalentVolume = totalCrates,
                totalRevenue = dayOrders.sumOf { it.totalAmount },
                cashCollected = dayOrders.sumOf { it.cashReceived },
                orderCount = dayOrders.size,
                shopsServedCount = dayOrders.map { it.shopId }.distinct().size,
                topProductName = topProduct
            )
        }

        val totalUnits7d = dailyPoints.sumOf { it.totalUnits }
        val totalCrates7d = dailyPoints.sumOf { it.crateEquivalentVolume }
        val totalRevenue7d = dailyPoints.sumOf { it.totalRevenue }
        val totalCash7d = dailyPoints.sumOf { it.cashCollected }
        val totalOrders7d = dailyPoints.sumOf { it.orderCount }
        val avgDailyCrates = totalCrates7d / 7.0
        val avgDailyRevenue = totalRevenue7d / 7.0
        val peak = dailyPoints.maxByOrNull { it.crateEquivalentVolume }?.takeIf { it.crateEquivalentVolume > 0.0 }
        val todayCrates = dailyPoints.lastOrNull()?.crateEquivalentVolume ?: 0.0
        val todayVsAvg = if (avgDailyCrates > 0.0) {
            ((todayCrates - avgDailyCrates) / avgDailyCrates) * 100.0
        } else 0.0

        val displayRouteLabel = if (isStaffLocked) {
            currentUser.route.ifBlank { "Assigned Route" }
        } else {
            if (effectiveRouteFilter.equals("All Lines", ignoreCase = true)) {
                "All Delivery Lines (Agency Network)"
            } else {
                effectiveRouteFilter
            }
        }

        return WeeklyRouteSalesSummary(
            routeLabel = displayRouteLabel,
            isRouteLocked = isStaffLocked,
            days = dailyPoints,
            total7DayUnits = totalUnits7d,
            total7DayCrateVolume = totalCrates7d,
            total7DayRevenue = totalRevenue7d,
            total7DayCashCollected = totalCash7d,
            total7DayOrders = totalOrders7d,
            averageDailyCrateVolume = avgDailyCrates,
            averageDailyRevenue = avgDailyRevenue,
            peakDay = peak,
            todayVsAveragePercent = todayVsAvg
        )
    }
}
