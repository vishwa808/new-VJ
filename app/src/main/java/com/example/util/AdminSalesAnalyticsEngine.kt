package com.example.util

import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

enum class SalesAnalyticsPeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    ALL_TIME("All Time")
}

fun getDynamicGreeting(): String {
    val now = java.time.LocalTime.now()
    val totalMins = now.hour * 60 + now.minute
    return when {
        totalMins in 300..719 -> "Good morning"     // 05:00 to 11:59
        totalMins in 720..1019 -> "Good afternoon"  // 12:00 to 16:59
        totalMins in 1020..1259 -> "Good evening"   // 17:00 to 20:59
        else -> "Good night"                          // 21:00 to 04:59
    }
}

@androidx.compose.runtime.Composable
fun rememberDynamicGreeting(): String {
    var greeting by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(getDynamicGreeting()) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                greeting = getDynamicGreeting()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            greeting = getDynamicGreeting()
        }
    }
    return greeting
}

data class CategorySalesBreakdown(
    val category: String,
    val revenue: Double,
    val purchaseCost: Double,
    val netProfit: Double,
    val piecesSold: Int,
    val traysEquivalent: Double,
    val revenueShare: Float
)

data class ProductSalesPerformance(
    val productId: String,
    val productName: String,
    val category: String,
    val piecesSold: Int,
    val traysSold: Double,
    val revenue: Double,
    val purchaseCost: Double,
    val netProfit: Double
)

data class EmployeeSalesPerformance(
    val staffId: String,
    val employeeName: String,
    val billsCount: Int,
    val piecesSold: Int,
    val traysSold: Double,
    val revenue: Double,
    val netProfit: Double
)

data class AdminSalesAnalyticsSnapshot(
    val period: SalesAnalyticsPeriod,
    val periodDisplayLabel: String,
    val totalRevenue: Double,
    val totalPurchaseCost: Double,
    val netProfit: Double,
    val profitMarginPercent: Double,
    val totalBillsCount: Int,
    val totalPiecesSold: Int,
    val totalTraysSold: Double,
    val retailerBillsCount: Int,
    val customerMrpBillsCount: Int,
    val categoryBreakdown: List<CategorySalesBreakdown>,
    val productPerformance: List<ProductSalesPerformance>,
    val employeePerformance: List<EmployeeSalesPerformance>
)

/**
 * Pure Kotlin analytics engine aggregating VJ Agency employee bills into
 * Daily, Weekly, Monthly, and All-Time KPIs, Category breakdowns (Milk, Curd,
 * Buttermilk, Paneer), Product-wise rankings, and Employee-wise performance.
 */
object AdminSalesAnalyticsEngine {

    private val CORE_CATEGORIES = listOf("Milk", "Curd", "Buttermilk", "Paneer")

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun normalizeCategory(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return "Other"
        return when {
            clean.contains("buttermilk", ignoreCase = true) ||
                clean.contains("butter milk", ignoreCase = true) -> "Buttermilk"
            clean.contains("milk", ignoreCase = true) -> "Milk"
            clean.contains("curd", ignoreCase = true) -> "Curd"
            clean.contains("paneer", ignoreCase = true) -> "Paneer"
            else -> clean.substringBefore(",").trim().ifBlank { "Other" }
        }
    }

    fun startOfDayMillis(epochMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = epochMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun endOfDayMillis(epochMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = epochMs
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun monthRangeMillis(year: Int, monthZeroBased: Int): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased.coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = Calendar.getInstance().apply {
            timeInMillis = start.timeInMillis
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return start.timeInMillis to end.timeInMillis
    }

    fun compute(
        orders: List<OrderEntity>,
        orderItems: List<OrderItemEntity>,
        products: List<ProductEntity>,
        users: List<UserEntity>,
        period: SalesAnalyticsPeriod,
        selectedDayEpochMs: Long = System.currentTimeMillis(),
        selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR),
        selectedMonthZeroBased: Int = Calendar.getInstance().get(Calendar.MONTH),
        nowEpochMs: Long = System.currentTimeMillis()
    ): AdminSalesAnalyticsSnapshot {
        val dayFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val shortDayFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

        val (rangeStart, rangeEnd, displayLabel) = when (period) {
            SalesAnalyticsPeriod.DAILY -> {
                val start = startOfDayMillis(selectedDayEpochMs)
                val end = endOfDayMillis(selectedDayEpochMs)
                val isToday = start == startOfDayMillis(nowEpochMs)
                val label = if (isToday) "Today · ${dayFmt.format(Date(start))}" else dayFmt.format(Date(start))
                Triple(start, end, label)
            }
            SalesAnalyticsPeriod.WEEKLY -> {
                val end = endOfDayMillis(nowEpochMs)
                val startCal = Calendar.getInstance().apply {
                    timeInMillis = startOfDayMillis(nowEpochMs)
                    add(Calendar.DAY_OF_YEAR, -6)
                }
                val start = startCal.timeInMillis
                Triple(start, end, "Last 7 Days · ${shortDayFmt.format(Date(start))} – ${dayFmt.format(Date(end))}")
            }
            SalesAnalyticsPeriod.MONTHLY -> {
                val (start, end) = monthRangeMillis(selectedYear, selectedMonthZeroBased)
                Triple(start, end, monthFmt.format(Date(start)))
            }
            SalesAnalyticsPeriod.ALL_TIME -> {
                Triple(Long.MIN_VALUE, Long.MAX_VALUE, "All Recorded Sales")
            }
        }

        val filteredOrders = orders.filter { order ->
            order.createdAt in rangeStart..rangeEnd
        }
        val filteredOrderIds = filteredOrders.map { it.id }.toSet()
        val itemsByOrderId = orderItems
            .filter { it.orderId in filteredOrderIds }
            .groupBy { it.orderId }
        val productsById = products.associateBy { it.id }

        var totalRevenue = 0.0
        var totalPurchaseCost = 0.0
        var totalNetProfit = 0.0
        var totalPiecesSold = 0
        var totalTraysSold = 0.0
        var retailerBillsCount = 0
        var customerMrpBillsCount = 0

        data class MutableCatAcc(
            var revenue: Double = 0.0,
            var cost: Double = 0.0,
            var profit: Double = 0.0,
            var pieces: Int = 0,
            var trays: Double = 0.0
        )

        data class MutableProdAcc(
            val productId: String,
            var productName: String,
            var category: String,
            var pieces: Int = 0,
            var trays: Double = 0.0,
            var revenue: Double = 0.0,
            var cost: Double = 0.0,
            var profit: Double = 0.0
        )

        data class MutableEmpAcc(
            val staffId: String,
            var employeeName: String,
            var bills: Int = 0,
            var pieces: Int = 0,
            var trays: Double = 0.0,
            var revenue: Double = 0.0,
            var profit: Double = 0.0
        )

        val categoryAcc = linkedMapOf<String, MutableCatAcc>().apply {
            CORE_CATEGORIES.forEach { put(it, MutableCatAcc()) }
        }
        val productAcc = linkedMapOf<String, MutableProdAcc>()
        val employeeAcc = linkedMapOf<String, MutableEmpAcc>()

        // Pre-register active delivery employees so they appear even with 0 bills if needed,
        // while keeping billed employees sorted on top
        users.filter { it.role == UserRole.STAFF && it.isActive }.forEach { staff ->
            employeeAcc[staff.id] = MutableEmpAcc(staffId = staff.id, employeeName = staff.name)
        }

        for (order in filteredOrders) {
            if (order.customerType.equals("Customer", ignoreCase = true)) {
                customerMrpBillsCount++
            } else {
                retailerBillsCount++
            }

            val empKey = order.staffId.ifBlank { order.staffName.ifBlank { "STAFF" } }
            val emp = employeeAcc.getOrPut(empKey) {
                MutableEmpAcc(
                    staffId = empKey,
                    employeeName = order.staffName.ifBlank { "Employee" }
                )
            }
            if (order.staffName.isNotBlank()) {
                emp.employeeName = order.staffName
            }
            emp.bills += 1

            val lines = itemsByOrderId[order.id].orEmpty()
            if (lines.isEmpty()) {
                val orderRev = order.totalAmount
                val orderCost = order.totalPurchaseCost.coerceAtLeast(0.0)
                val orderProfit = if (order.totalPurchaseCost > 0.0 || order.netProfit != 0.0) {
                    order.netProfit
                } else {
                    0.0
                }
                totalRevenue += orderRev
                totalPurchaseCost += orderCost
                totalNetProfit += orderProfit
                emp.revenue += orderRev
                emp.profit += orderProfit
                continue
            }

            for (line in lines) {
                val prod = productsById[line.productId]
                val trayCount = (prod?.safeTrayCount ?: 1).coerceAtLeast(1)
                val isPieceLine = line.unit.equals("Piece", ignoreCase = true)
                val qtyPieces = when {
                    line.qtyPieces > 0 -> line.qtyPieces
                    isPieceLine -> line.quantity.coerceAtLeast(0)
                    else -> (line.quantity * trayCount).coerceAtLeast(0)
                }
                val traysEq = qtyPieces.toDouble() / trayCount.toDouble()
                val lineRevenue = line.lineTotal
                val unitCostPerPiece = when {
                    line.unitPurchaseCost > 0.0 -> line.unitPurchaseCost
                    prod != null && prod.piecePurchaseCost > 0.0 -> prod.piecePurchaseCost
                    else -> 0.0
                }
                val lineCost = unitCostPerPiece * qtyPieces
                val lineProfit = when {
                    line.unitPurchaseCost > 0.0 || line.netProfit != 0.0 -> line.netProfit
                    unitCostPerPiece > 0.0 -> lineRevenue - lineCost
                    else -> 0.0
                }

                val catName = normalizeCategory(line.category.ifBlank { prod?.category.orEmpty() })

                totalRevenue += lineRevenue
                totalPurchaseCost += lineCost
                totalNetProfit += lineProfit
                totalPiecesSold += qtyPieces
                totalTraysSold += traysEq

                val catEntry = categoryAcc.getOrPut(catName) { MutableCatAcc() }
                catEntry.revenue += lineRevenue
                catEntry.cost += lineCost
                catEntry.profit += lineProfit
                catEntry.pieces += qtyPieces
                catEntry.trays += traysEq

                val prodKey = line.productId.ifBlank { line.productName }
                val prodEntry = productAcc.getOrPut(prodKey) {
                    MutableProdAcc(
                        productId = prodKey,
                        productName = prod?.name ?: line.productName,
                        category = catName
                    )
                }
                prodEntry.pieces += qtyPieces
                prodEntry.trays += traysEq
                prodEntry.revenue += lineRevenue
                prodEntry.cost += lineCost
                prodEntry.profit += lineProfit

                emp.pieces += qtyPieces
                emp.trays += traysEq
                emp.revenue += lineRevenue
                emp.profit += lineProfit
            }
        }

        val safeTotalRev = round2(totalRevenue)
        val safeTotalCost = round2(totalPurchaseCost)
        val safeTotalProfit = round2(totalNetProfit)
        val profitMarginPct = if (safeTotalRev > 0.0) round2((safeTotalProfit / safeTotalRev) * 100.0) else 0.0

        val categoryBreakdown = categoryAcc.entries
            .filter { (cat, acc) -> cat in CORE_CATEGORIES || acc.revenue > 0.0 || acc.pieces > 0 }
            .map { (cat, acc) ->
                val rev = round2(acc.revenue)
                val share = if (safeTotalRev > 0.0) (rev / safeTotalRev).toFloat().coerceIn(0f, 1f) else 0f
                CategorySalesBreakdown(
                    category = cat,
                    revenue = rev,
                    purchaseCost = round2(acc.cost),
                    netProfit = round2(acc.profit),
                    piecesSold = acc.pieces,
                    traysEquivalent = round2(acc.trays),
                    revenueShare = share
                )
            }

        val productPerformance = productAcc.values
            .map { acc ->
                ProductSalesPerformance(
                    productId = acc.productId,
                    productName = acc.productName,
                    category = acc.category,
                    piecesSold = acc.pieces,
                    traysSold = round2(acc.trays),
                    revenue = round2(acc.revenue),
                    purchaseCost = round2(acc.cost),
                    netProfit = round2(acc.profit)
                )
            }
            .sortedWith(compareByDescending<ProductSalesPerformance> { it.revenue }.thenByDescending { it.netProfit })

        val employeePerformance = employeeAcc.values
            .map { acc ->
                EmployeeSalesPerformance(
                    staffId = acc.staffId,
                    employeeName = acc.employeeName,
                    billsCount = acc.bills,
                    piecesSold = acc.pieces,
                    traysSold = round2(acc.trays),
                    revenue = round2(acc.revenue),
                    netProfit = round2(acc.profit)
                )
            }
            .sortedWith(compareByDescending<EmployeeSalesPerformance> { it.revenue }.thenByDescending { it.billsCount })

        return AdminSalesAnalyticsSnapshot(
            period = period,
            periodDisplayLabel = displayLabel,
            totalRevenue = safeTotalRev,
            totalPurchaseCost = safeTotalCost,
            netProfit = safeTotalProfit,
            profitMarginPercent = profitMarginPct,
            totalBillsCount = filteredOrders.size,
            totalPiecesSold = totalPiecesSold,
            totalTraysSold = round2(totalTraysSold),
            retailerBillsCount = retailerBillsCount,
            customerMrpBillsCount = customerMrpBillsCount,
            categoryBreakdown = categoryBreakdown,
            productPerformance = productPerformance,
            employeePerformance = employeePerformance
        )
    }
}
