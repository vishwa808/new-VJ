package com.example.ui.screens

import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class AdminLiveMonitorTab(val label: String) {
    BOOKED_BILLS("Booked"),
    SETTLED_BILLS("Closed"),
    CASH_COUNTING("Cash"),
    SHOP_LIST("Shops")
}

data class LiveBookedBillEntry(
    val order: OrderEntity,
    val items: List<OrderItemEntity>,
    val employeeId: String,
    val employeeName: String,
    val dateKey: String,
    val formattedTimestamp: String
)

data class LiveSettledBillEntry(
    val order: OrderEntity,
    val employeeId: String,
    val employeeName: String,
    val paidStatus: String, // PAID, PARTIAL, PENDING
    val paidAmount: Double,
    val balanceAmount: Double,
    val paymentMode: String,
    val dateKey: String,
    val formattedTimestamp: String
)

data class LiveEmployeeCashSummary(
    val employeeId: String,
    val employeeName: String,
    val route: String,
    val closings: List<DailyClosingEntity>,
    val cashCollections: List<CashCollectionEntity>,
    val totalCashCollected: Double,
    val totalExpectedCash: Double,
    val totalVariance: Double,
    val count500: Int,
    val count200: Int,
    val count100: Int,
    val count50: Int,
    val count20: Int,
    val count10: Int,
    val countCoins: Int
)

data class LiveCashCountingSnapshot(
    val employeeSummaries: List<LiveEmployeeCashSummary>,
    val grandDailyTotal: Double,
    val totalExpectedDaily: Double,
    val totalPendingVerificationCount: Int
)

data class LiveShopMonitorEntry(
    val shop: ShopEntity,
    val deliveryStatus: String, // COMPLETED or PENDING
    val outstandingBalance: Double,
    val visitedByEmployeeId: String?,
    val visitedByEmployeeName: String?,
    val lastVisitTimestamp: Long?,
    val billCountInPeriod: Int,
    val periodSalesTotal: Double
)

data class AdminLiveMonitorSnapshot(
    val bookedBills: List<LiveBookedBillEntry>,
    val settledBills: List<LiveSettledBillEntry>,
    val cashCounting: LiveCashCountingSnapshot,
    val shopList: List<LiveShopMonitorEntry>,
    val availableDates: List<String>,
    val totalBookedAmount: Double,
    val totalCollectedAmount: Double,
    val totalPendingBalance: Double
)

object AdminLiveMonitorAggregator {

    const val FILTER_ALL_EMPLOYEES = "ALL"
    const val FILTER_ALL_DATES = "ALL"

    fun formatDateKey(epochMillis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
    }

    fun todayDateKey(nowMillis: Long = System.currentTimeMillis()): String = formatDateKey(nowMillis)

    fun yesterdayDateKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.add(Calendar.DAY_OF_YEAR, -1)
        return formatDateKey(cal.timeInMillis)
    }

    fun formatDateTime(epochMillis: Long): String {
        return SimpleDateFormat("dd MMM • hh:mm a", Locale.US).format(Date(epochMillis))
    }

    fun computePaidStatus(totalAmount: Double, cashReceived: Double): Triple<String, Double, Double> {
        val paid = cashReceived.coerceAtLeast(0.0)
        val balance = (totalAmount - paid).coerceAtLeast(0.0)
        val status = when {
            balance <= 0.01 && totalAmount > 0.0 -> "PAID"
            paid > 0.01 -> "PARTIAL"
            else -> "PENDING"
        }
        return Triple(status, paid, balance)
    }

    fun buildSnapshot(
        orders: List<OrderEntity>,
        orderItems: List<OrderItemEntity>,
        closings: List<DailyClosingEntity>,
        cashCollections: List<CashCollectionEntity>,
        shops: List<ShopEntity>,
        users: List<UserEntity>,
        selectedEmployeeId: String = FILTER_ALL_EMPLOYEES,
        selectedDateKey: String = todayDateKey()
    ): AdminLiveMonitorSnapshot {
        val staffUsers = users.filter { it.role == UserRole.STAFF }
        val staffById = staffUsers.associateBy { it.id }
        val selectedEmployee = if (selectedEmployeeId == FILTER_ALL_EMPLOYEES) null else staffById[selectedEmployeeId]

        val itemsByOrderId = orderItems.groupBy { it.orderId }

        val dateSet = sortedSetOf(compareByDescending<String> { it })
        dateSet.add(todayDateKey())
        dateSet.add(yesterdayDateKey())
        orders.forEach { dateSet.add(formatDateKey(it.createdAt)) }
        closings.forEach { if (it.dateStr.isNotBlank()) dateSet.add(it.dateStr) }
        cashCollections.forEach { dateSet.add(formatDateKey(it.timestamp)) }

        fun matchesEmployee(staffId: String): Boolean {
            return selectedEmployeeId == FILTER_ALL_EMPLOYEES || staffId == selectedEmployeeId
        }

        fun matchesDate(dateKey: String): Boolean {
            return selectedDateKey == FILTER_ALL_DATES || dateKey == selectedDateKey
        }

        // 1. Booked Bills
        val filteredOrders = orders
            .filter { order ->
                matchesEmployee(order.staffId) && matchesDate(formatDateKey(order.createdAt))
            }
            .sortedByDescending { it.createdAt }

        val bookedBills = filteredOrders.map { order ->
            val empName = order.staffName.ifBlank { staffById[order.staffId]?.name ?: order.staffId }
            LiveBookedBillEntry(
                order = order,
                items = itemsByOrderId[order.id].orEmpty(),
                employeeId = order.staffId,
                employeeName = empName,
                dateKey = formatDateKey(order.createdAt),
                formattedTimestamp = formatDateTime(order.createdAt)
            )
        }

        // 2. Closed / Settled Bills
        val settledBills = filteredOrders.map { order ->
            val empName = order.staffName.ifBlank { staffById[order.staffId]?.name ?: order.staffId }
            val (paidStatus, paidAmt, balanceAmt) = computePaidStatus(order.totalAmount, order.cashReceived)
            LiveSettledBillEntry(
                order = order,
                employeeId = order.staffId,
                employeeName = empName,
                paidStatus = paidStatus,
                paidAmount = paidAmt,
                balanceAmount = balanceAmt,
                paymentMode = order.paymentMode.ifBlank { "CASH" },
                dateKey = formatDateKey(order.createdAt),
                formattedTimestamp = formatDateTime(order.createdAt)
            )
        }

        // 3. Cash Counting (Denomination breakdown + Per-Employee Totals + Grand Daily Total)
        val filteredClosings = closings
            .filter { closing ->
                matchesEmployee(closing.staffId) && matchesDate(closing.dateStr)
            }
            .sortedByDescending { it.closedAt }

        val filteredCollections = cashCollections
            .filter { col ->
                matchesEmployee(col.staffId) && matchesDate(formatDateKey(col.timestamp))
            }
            .sortedByDescending { it.timestamp }

        val employeeIdsForCash = linkedSetOf<String>()
        if (selectedEmployeeId != FILTER_ALL_EMPLOYEES) {
            employeeIdsForCash.add(selectedEmployeeId)
        } else {
            staffUsers.forEach { employeeIdsForCash.add(it.id) }
            filteredClosings.forEach { employeeIdsForCash.add(it.staffId) }
            filteredCollections.forEach { employeeIdsForCash.add(it.staffId) }
            filteredOrders.forEach { employeeIdsForCash.add(it.staffId) }
        }

        val employeeCashSummaries = employeeIdsForCash.mapNotNull { empId ->
            val emp = staffById[empId]
            val empClosings = filteredClosings.filter { it.staffId == empId }
            val empCollections = filteredCollections.filter { it.staffId == empId }
            val empOrders = filteredOrders.filter { it.staffId == empId }

            if (emp == null && empClosings.isEmpty() && empCollections.isEmpty() && empOrders.isEmpty()) {
                return@mapNotNull null
            }

            val empName = emp?.name
                ?: empClosings.firstOrNull()?.staffName
                ?: empCollections.firstOrNull()?.staffName
                ?: empOrders.firstOrNull()?.staffName
                ?: empId

            val expectedFromOrders = empOrders
                .filter { it.paymentMode.equals("CASH", ignoreCase = true) }
                .sumOf { it.cashReceived }

            val totalExpected = if (empClosings.isNotEmpty()) {
                empClosings.sumOf { it.totalExpectedCash }
            } else {
                expectedFromOrders
            }

            val countedFromClosings = empClosings.sumOf { it.actualCountedCash }
            val countedFromCollections = empCollections.sumOf { it.amountCollected }
            val totalCashCollected = when {
                empClosings.isNotEmpty() -> countedFromClosings
                empCollections.isNotEmpty() -> countedFromCollections
                else -> expectedFromOrders
            }

            // Sum denominations from closings if present, else from cashCollections
            val useClosingsDenoms = empClosings.any {
                it.count500 > 0 || it.count200 > 0 || it.count100 > 0 ||
                    it.count50 > 0 || it.count20 > 0 || it.count10 > 0 || it.countCoins > 0
            }
            val c500 = if (useClosingsDenoms) empClosings.sumOf { it.count500 } else empCollections.sumOf { it.count500 }
            val c200 = if (useClosingsDenoms) empClosings.sumOf { it.count200 } else empCollections.sumOf { it.count200 }
            val c100 = if (useClosingsDenoms) empClosings.sumOf { it.count100 } else empCollections.sumOf { it.count100 }
            val c50 = if (useClosingsDenoms) empClosings.sumOf { it.count50 } else empCollections.sumOf { it.count50 }
            val c20 = if (useClosingsDenoms) empClosings.sumOf { it.count20 } else empCollections.sumOf { it.count20 }
            val c10 = if (useClosingsDenoms) empClosings.sumOf { it.count10 } else empCollections.sumOf { it.count10 }
            val cCoins = if (useClosingsDenoms) empClosings.sumOf { it.countCoins } else empCollections.sumOf { it.countCoins }

            val variance = if (empClosings.isNotEmpty()) {
                empClosings.sumOf { it.variance }
            } else {
                totalCashCollected - totalExpected
            }

            LiveEmployeeCashSummary(
                employeeId = empId,
                employeeName = empName,
                route = emp?.route ?: "Assigned Beat",
                closings = empClosings,
                cashCollections = empCollections,
                totalCashCollected = totalCashCollected,
                totalExpectedCash = totalExpected,
                totalVariance = variance,
                count500 = c500,
                count200 = c200,
                count100 = c100,
                count50 = c50,
                count20 = c20,
                count10 = c10,
                countCoins = cCoins
            )
        }.sortedByDescending { it.totalCashCollected }

        val cashCountingSnapshot = LiveCashCountingSnapshot(
            employeeSummaries = employeeCashSummaries,
            grandDailyTotal = employeeCashSummaries.sumOf { it.totalCashCollected },
            totalExpectedDaily = employeeCashSummaries.sumOf { it.totalExpectedCash },
            totalPendingVerificationCount = filteredClosings.count { it.handoverStatus == "PENDING_ADMIN_HANDOVER" }
        )

        // 4. Shop List (Delivery Status Pending/Completed, Outstanding Balance, Visited By Employee)
        val filteredShops = if (selectedEmployee != null) {
            shops.filter { shop ->
                shop.route.equals(selectedEmployee.route, ignoreCase = true) ||
                    filteredOrders.any { it.shopId == shop.id }
            }
        } else {
            shops
        }

        val allOrdersByShopId = orders.groupBy { it.shopId }
        val periodOrdersByShopId = filteredOrders.groupBy { it.shopId }

        val shopMonitorEntries = filteredShops.map { shop ->
            val periodShopOrders = periodOrdersByShopId[shop.id].orEmpty().sortedByDescending { it.createdAt }
            val latestPeriodOrder = periodShopOrders.firstOrNull()
            val latestEverOrder = allOrdersByShopId[shop.id].orEmpty().maxByOrNull { it.createdAt }

            val isDeliveredInPeriod = periodShopOrders.any {
                it.deliveryStatus.equals("DELIVERED", ignoreCase = true) ||
                    it.status.equals("CONFIRMED", ignoreCase = true) ||
                    it.status.equals("COMPLETED", ignoreCase = true)
            }
            val deliveryStatus = if (isDeliveredInPeriod) "COMPLETED" else "PENDING"

            val unpaidFromOrders = allOrdersByShopId[shop.id].orEmpty().sumOf {
                (it.totalAmount - it.cashReceived).coerceAtLeast(0.0)
            }
            val effectiveOutstanding = unpaidFromOrders

            val visitOrder = latestPeriodOrder ?: latestEverOrder
            val visitedEmpId = visitOrder?.staffId
            val visitedEmpName = visitOrder?.let { o ->
                o.staffName.ifBlank { staffById[o.staffId]?.name ?: o.staffId }
            }

            LiveShopMonitorEntry(
                shop = shop,
                deliveryStatus = deliveryStatus,
                outstandingBalance = effectiveOutstanding,
                visitedByEmployeeId = visitedEmpId,
                visitedByEmployeeName = visitedEmpName,
                lastVisitTimestamp = visitOrder?.createdAt,
                billCountInPeriod = periodShopOrders.size,
                periodSalesTotal = periodShopOrders.sumOf { it.totalAmount }
            )
        }.sortedWith(
            compareByDescending<LiveShopMonitorEntry> { it.deliveryStatus == "COMPLETED" }
                .thenByDescending { it.outstandingBalance }
                .thenBy { it.shop.name }
        )

        val totalBooked = bookedBills.sumOf { it.order.totalAmount }
        val totalCollected = settledBills.sumOf { it.paidAmount }
        val totalPending = settledBills.sumOf { it.balanceAmount }

        return AdminLiveMonitorSnapshot(
            bookedBills = bookedBills,
            settledBills = settledBills,
            cashCounting = cashCountingSnapshot,
            shopList = shopMonitorEntries,
            availableDates = dateSet.toList(),
            totalBookedAmount = totalBooked,
            totalCollectedAmount = totalCollected,
            totalPendingBalance = totalPending
        )
    }
}
