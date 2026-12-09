package com.example.util

import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import java.util.Locale
import kotlin.math.abs

enum class OwnerAlertSeverity { CRITICAL, WARNING }

enum class OwnerAlertCategory {
    MARGIN_PROTECTION,
    CASH_HANDOVER,
    SILENT_SHOP,
    BACKUP_FRESHNESS
}

data class OwnerRiskAlert(
    val id: String,
    val category: OwnerAlertCategory,
    val severity: OwnerAlertSeverity,
    val title: String,
    val detail: String,
    val actionLabel: String,
    val targetEntityId: String = "",
    val targetPhone: String = ""
)

data class RoutePerformanceCardData(
    val routeKey: String,
    val routeDisplayName: String,
    val staffName: String,
    val weeklyCrateVolume: Double,
    val weeklyRevenue: Double,
    val weeklyOrders: Int,
    val averageBillValue: Double,
    val cashCollectionPercent: Double,
    val silentShopCount: Int
)

data class OwnerProfitRiskSnapshot(
    val alerts: List<OwnerRiskAlert> = emptyList(),
    val lowMarginProducts: List<ProductEntity> = emptyList(),
    val pendingHandoverClosings: List<DailyClosingEntity> = emptyList(),
    val mismatchedClosings: List<DailyClosingEntity> = emptyList(),
    val silentShops: List<ShopEntity> = emptyList(),
    val routeScorecards: List<RoutePerformanceCardData> = emptyList(),
    val isBackupStale: Boolean = false,
    val hoursSinceLastBackup: Long? = null
) {
    val criticalCount: Int get() = alerts.count { it.severity == OwnerAlertSeverity.CRITICAL }
    val warningCount: Int get() = alerts.count { it.severity == OwnerAlertSeverity.WARNING }
}

/**
 * Pure, deterministic on-device intelligence engine for the VJ Agency Admin Dashboard.
 * Evaluates margin protection, daily cash handover accountability, 3-day silent-shop churn,
 * backup freshness, and 4-line 7-day route scorecards without requiring cloud latency.
 */
object OwnerProfitRiskEngine {

    const val DEFAULT_MIN_AGENCY_MARGIN_PERCENT = 5.0
    const val SILENT_SHOP_DAYS_THRESHOLD = 3L
    const val BACKUP_STALE_HOURS_THRESHOLD = 24L
    private const val ONE_HOUR_MS = 60L * 60L * 1000L
    private const val ONE_DAY_MS = 24L * ONE_HOUR_MS

    fun evaluate(
        products: List<ProductEntity>,
        orders: List<OrderEntity>,
        orderItems: List<OrderItemEntity>,
        shops: List<ShopEntity>,
        closings: List<DailyClosingEntity>,
        users: List<UserEntity>,
        lastBackupTimestampMs: Long? = null,
        minMarginPercent: Double = DEFAULT_MIN_AGENCY_MARGIN_PERCENT,
        nowMs: Long = System.currentTimeMillis()
    ): OwnerProfitRiskSnapshot {
        val alerts = mutableListOf<OwnerRiskAlert>()

        // 1. Margin Protection Alerts (agency margin < 5% or negative)
        val lowMarginProducts = products.filter { p ->
            p.sellingPrice <= p.purchaseCost || p.agencyMarginPercentage < minMarginPercent
        }.sortedBy { it.agencyMarginPercentage }

        lowMarginProducts.take(4).forEach { prod ->
            val isLoss = prod.sellingPrice <= prod.purchaseCost
            alerts.add(
                OwnerRiskAlert(
                    id = "margin_${prod.id}",
                    category = OwnerAlertCategory.MARGIN_PROTECTION,
                    severity = if (isLoss) OwnerAlertSeverity.CRITICAL else OwnerAlertSeverity.WARNING,
                    title = if (isLoss) {
                        "Loss Pricing: ${prod.name}"
                    } else {
                        "Low Margin (${String.format(Locale.getDefault(), "%.1f", prod.agencyMarginPercentage)}%): ${prod.name}"
                    },
                    detail = "Sell ₹${prod.sellingPrice.toInt()} vs Cost ₹${prod.purchaseCost.toInt()} (Floor ${minMarginPercent.toInt()}%)",
                    actionLabel = "Fix Price",
                    targetEntityId = prod.id
                )
            )
        }

        // 2. Daily Cash Handover & Variance Accountability Alerts
        val pendingHandovers = closings.filter {
            it.handoverStatus.equals("PENDING_ADMIN_HANDOVER", ignoreCase = true)
        }
        val mismatchedClosings = closings.filter { abs(it.variance) >= 1.0 }

        pendingHandovers.take(4).forEach { cls ->
            val hasVariance = abs(cls.variance) >= 1.0
            val varianceDesc = when {
                cls.variance < -0.5 -> "Shortage ₹${abs(cls.variance).toInt()}"
                cls.variance > 0.5 -> "Surplus +₹${cls.variance.toInt()}"
                else -> "Exact Cash Match"
            }
            alerts.add(
                OwnerRiskAlert(
                    id = "handover_${cls.id}",
                    category = OwnerAlertCategory.CASH_HANDOVER,
                    severity = if (hasVariance) OwnerAlertSeverity.CRITICAL else OwnerAlertSeverity.WARNING,
                    title = "Verify Cash Handover: ${cls.staffName}",
                    detail = "${cls.dateStr} • Counted ₹${cls.actualCountedCash.toInt()} ($varianceDesc)",
                    actionLabel = "Verify PIN",
                    targetEntityId = cls.id
                )
            )
        }

        // Flag any verified closing from last 2 days that still carried a shortage >= ₹100
        val recentShortages = mismatchedClosings.filter { cls ->
            cls.variance <= -100.0 &&
                !cls.handoverStatus.equals("PENDING_ADMIN_HANDOVER", ignoreCase = true) &&
                (nowMs - cls.closedAt) <= 2L * ONE_DAY_MS
        }
        recentShortages.take(2).forEach { cls ->
            alerts.add(
                OwnerRiskAlert(
                    id = "shortage_${cls.id}",
                    category = OwnerAlertCategory.CASH_HANDOVER,
                    severity = OwnerAlertSeverity.CRITICAL,
                    title = "Cash Shortage Logged: ${cls.staffName}",
                    detail = "${cls.dateStr} • Short by ₹${abs(cls.variance).toInt()} — ${cls.notes.ifBlank { "Audit closing" }}",
                    actionLabel = "Inspect",
                    targetEntityId = cls.id
                )
            )
        }

        // 3. Backup Freshness Guard (> 24 hours since last verified cloud/Drive backup)
        val hoursSinceBackup = lastBackupTimestampMs?.takeIf { it > 0L }?.let {
            ((nowMs - it).coerceAtLeast(0L)) / ONE_HOUR_MS
        }
        val isBackupStale = hoursSinceBackup == null || hoursSinceBackup >= BACKUP_STALE_HOURS_THRESHOLD
        if (isBackupStale) {
            alerts.add(
                OwnerRiskAlert(
                    id = "backup_stale",
                    category = OwnerAlertCategory.BACKUP_FRESHNESS,
                    severity = OwnerAlertSeverity.WARNING,
                    title = if (hoursSinceBackup == null) "No Cloud Backup Recorded Yet" else "Backup Overdue (${hoursSinceBackup}h ago)",
                    detail = "Run an automated Drive/Cloud snapshot so morning ledgers stay protected.",
                    actionLabel = "Sync & Backup"
                )
            )
        }

        // 4. Silent-Shop Churn Detection (active shops with 0 orders in last 3 days)
        val silentCutoffMs = nowMs - (SILENT_SHOP_DAYS_THRESHOLD * ONE_DAY_MS)
        val latestOrderByShop = orders.groupBy { it.shopId }.mapValues { (_, list) ->
            list.maxOf { it.createdAt }
        }
        val silentShops = shops.filter { shop ->
            val lastOrderTime = latestOrderByShop[shop.id]
            // Only flag shops that have either ordered previously and stopped for 3+ days,
            // or if the agency already has orders overall and this shop hasn't ordered in 3+ days
            (lastOrderTime != null && lastOrderTime < silentCutoffMs) ||
                (lastOrderTime == null && orders.isNotEmpty())
        }
        if (silentShops.isNotEmpty()) {
            val topSilent = silentShops.first()
            val extraCount = (silentShops.size - 1).coerceAtLeast(0)
            val suffix = if (extraCount > 0) " + $extraCount more" else ""
            alerts.add(
                OwnerRiskAlert(
                    id = "silent_shops_${topSilent.id}",
                    category = OwnerAlertCategory.SILENT_SHOP,
                    severity = OwnerAlertSeverity.WARNING,
                    title = "${silentShops.size} Silent Shop${if (silentShops.size > 1) "s" else ""} (${SILENT_SHOP_DAYS_THRESHOLD}d+ Inactive)",
                    detail = "${topSilent.name}$suffix (${topSilent.route.substringBefore(":")}) hasn't ordered recently.",
                    actionLabel = "WhatsApp",
                    targetEntityId = topSilent.id,
                    targetPhone = topSilent.phone
                )
            )
        }

        // 5. 4-Line Performance Scorecards (7-day rolling comparison)
        val staffUsers = users.filter { it.role == UserRole.STAFF && it.isActive }
        val adminDummy = users.firstOrNull { it.role == UserRole.ADMIN }
            ?: UserEntity("ADMIN", "Admin", "", "0000", UserRole.ADMIN, "HQ")

        val routeKeys = listOf("Line 1", "Line 2", "Line 3", "Line 4")
        val scorecards = routeKeys.map { lineKey ->
            val staff = staffUsers.firstOrNull {
                DailyRouteSalesCalculator.normalizeRouteKey(it.route) == DailyRouteSalesCalculator.normalizeRouteKey(lineKey)
            }
            val weekly = DailyRouteSalesCalculator.computeLast7Days(
                orders = orders,
                orderItems = orderItems,
                shops = shops,
                currentUser = adminDummy,
                adminSelectedRoute = lineKey,
                nowMs = nowMs
            )
            val avgBill = if (weekly.total7DayOrders > 0) {
                weekly.total7DayRevenue / weekly.total7DayOrders
            } else 0.0
            val cashRatio = if (weekly.total7DayRevenue > 0.0) {
                ((weekly.total7DayCashCollected / weekly.total7DayRevenue) * 100.0).coerceIn(0.0, 100.0)
            } else 100.0
            val routeSilentCount = silentShops.count {
                DailyRouteSalesCalculator.normalizeRouteKey(it.route) == DailyRouteSalesCalculator.normalizeRouteKey(lineKey)
            }

            RoutePerformanceCardData(
                routeKey = lineKey,
                routeDisplayName = staff?.route?.ifBlank { lineKey } ?: lineKey,
                staffName = staff?.name ?: "Unassigned",
                weeklyCrateVolume = weekly.total7DayCrateVolume,
                weeklyRevenue = weekly.total7DayRevenue,
                weeklyOrders = weekly.total7DayOrders,
                averageBillValue = avgBill,
                cashCollectionPercent = cashRatio,
                silentShopCount = routeSilentCount
            )
        }

        val sortedAlerts = alerts.sortedBy { if (it.severity == OwnerAlertSeverity.CRITICAL) 0 else 1 }

        return OwnerProfitRiskSnapshot(
            alerts = sortedAlerts,
            lowMarginProducts = lowMarginProducts,
            pendingHandoverClosings = pendingHandovers,
            mismatchedClosings = mismatchedClosings,
            silentShops = silentShops,
            routeScorecards = scorecards,
            isBackupStale = isBackupStale,
            hoursSinceLastBackup = hoursSinceBackup
        )
    }
}
