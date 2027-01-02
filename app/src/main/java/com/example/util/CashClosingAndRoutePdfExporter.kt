package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.firestore.CashClosingSummaryUiState
import com.example.data.firestore.DailyCashClosingSummary
import com.example.data.firestore.DailyExpenseRecord
import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.model.VanDispatchEntity
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Report time window for Daily Cash Closing & Route Distribution PDF exports.
 */
enum class CashAndRouteReportScope(val label: String, val badge: String) {
    TODAY("Today's Summary", "TODAY"),
    LAST_7_DAYS("Last 7 Days", "7 DAYS"),
    ALL_RECORDED("All Recorded", "ALL TIME")
}

/**
 * Optional visual sections included in the generated vector PDF report.
 */
data class CashAndRoutePdfOptions(
    val includeDenominations: Boolean = true,
    val includeRouteChart: Boolean = true,
    val includeTopProducts: Boolean = true,
    val includeSignOffBlock: Boolean = true
)

data class CashClosingPdfRow(
    val dateStr: String,
    val staffName: String,
    val routeName: String,
    val orderCount: Int,
    val expectedCash: Double,
    val countedCash: Double,
    val variance: Double,
    val statusLabel: String,
    val notes: String,
    val count500: Int,
    val count200: Int,
    val count100: Int,
    val count50: Int,
    val count20: Int,
    val count10: Int,
    val countCoins: Int
)

data class RouteDistributionPdfRow(
    val routeName: String,
    val staffNames: String,
    val shopsServed: Int,
    val orderCount: Int,
    val crateVolume: Double,
    val totalUnits: Int,
    val dispatchedTrays: Int,
    val billedAmount: Double,
    val cashCollected: Double,
    val balanceDue: Double
)

data class TopProductPdfRow(
    val productName: String,
    val sku: String,
    val crateVolume: Double,
    val unitsSold: Int,
    val revenue: Double,
    val revenueSharePercent: Double
)

data class DenominationSummary(
    val count500: Int = 0,
    val count200: Int = 0,
    val count100: Int = 0,
    val count50: Int = 0,
    val count20: Int = 0,
    val count10: Int = 0,
    val countCoins: Int = 0
) {
    val totalAmount: Long
        get() = count500 * 500L + count200 * 200L + count100 * 100L +
            count50 * 50L + count20 * 20L + count10 * 10L + countCoins.toLong()

    val hasAnyCounts: Boolean
        get() = count500 > 0 || count200 > 0 || count100 > 0 ||
            count50 > 0 || count20 > 0 || count10 > 0 || countCoins > 0
}

/**
 * Complete, immutable report snapshot rendered into a multi-page A4 PDF using Android [PdfDocument].
 */
data class CashAndRoutePdfReportData(
    val title: String,
    val subtitle: String,
    val periodLabel: String,
    val dateRangeTag: String,
    val routeScopeLabel: String,
    val generatedByName: String,
    val generatedByRole: String,
    val generatedAtLabel: String,
    val totalGrossSales: Double,
    val totalCashCollected: Double,
    val totalUpiOrNonCash: Double,
    val totalBalanceDue: Double,
    val totalRouteExpenses: Double,
    val netCashPosition: Double,
    val totalOrdersCount: Int,
    val totalShopsServed: Int,
    val totalCratesDistributed: Double,
    val totalVanTraysDispatched: Int,
    val totalClosingExpected: Double,
    val totalClosingCounted: Double,
    val totalClosingVariance: Double,
    val closingRows: List<CashClosingPdfRow>,
    val denominations: DenominationSummary,
    val expenses: List<DailyExpenseRecord>,
    val routeRows: List<RouteDistributionPdfRow>,
    val topProducts: List<TopProductPdfRow>
)

/**
 * Dedicated vector PDF exporter for VJ AGENCY Daily Cash Closing & Route Distribution Summaries.
 * Built natively on [android.graphics.pdf.PdfDocument] with A4 typography, brand header banner,
 * semantic KPI cards, currency denomination breakdown, route distribution ledger + bar chart,
 * top SKU mix, and formal audit sign-off block.
 */
object CashClosingAndRoutePdfExporter {

    private const val TAG = "CashRoutePdfExporter"
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_LEFT = 32f
    private const val MARGIN_RIGHT = 32f
    private const val MARGIN_TOP = 32f
    private const val MARGIN_BOTTOM = 44f
    private const val PRINTABLE_WIDTH = PAGE_WIDTH - MARGIN_LEFT - MARGIN_RIGHT

    // Brand & Semantic Print Palette
    private val COLOR_FOREST = Color.rgb(29, 91, 55)         // #1D5B37
    private val COLOR_FOREST_DARK = Color.rgb(20, 68, 40)    // #144428
    private val COLOR_EMERALD = Color.rgb(21, 128, 61)       // #15803D
    private val COLOR_EMERALD_BG = Color.rgb(220, 252, 231)  // #DCFCE7
    private val COLOR_SAGE_BG = Color.rgb(232, 245, 238)     // #E8F5EE
    private val COLOR_SLATE_INK = Color.rgb(15, 23, 42)      // #0F172A
    private val COLOR_SLATE_BODY = Color.rgb(51, 65, 85)     // #334155
    private val COLOR_SLATE_MUTED = Color.rgb(100, 116, 139) // #64748B
    private val COLOR_SLATE_BG = Color.rgb(248, 250, 252)    // #F8FAFC
    private val COLOR_BORDER = Color.rgb(226, 232, 240)      // #E2E8F0
    private val COLOR_AMBER = Color.rgb(180, 83, 9)          // #B45309
    private val COLOR_AMBER_BG = Color.rgb(254, 243, 199)    // #FEF3C7
    private val COLOR_CRIMSON = Color.rgb(185, 28, 28)       // #B91C1C
    private val COLOR_CRIMSON_BG = Color.rgb(254, 226, 226)  // #FEE2E2
    private val COLOR_TEAL = Color.rgb(15, 118, 110)         // #0F766E

    private val ROUTE_BAR_PALETTE = intArrayOf(
        Color.rgb(29, 91, 55),
        Color.rgb(15, 118, 110),
        Color.rgb(37, 99, 235),
        Color.rgb(180, 83, 9),
        Color.rgb(124, 58, 237),
        Color.rgb(5, 150, 105)
    )

    // =========================================================================
    // DATA AGGREGATION BUILDER
    // =========================================================================

    fun buildReportData(
        orders: List<OrderEntity>,
        orderItems: List<OrderItemEntity>,
        shops: List<ShopEntity>,
        products: List<ProductEntity>,
        closings: List<DailyClosingEntity>,
        dispatches: List<VanDispatchEntity>,
        cashCollections: List<CashCollectionEntity>,
        allUsers: List<UserEntity>,
        cashClosingSummaryState: CashClosingSummaryUiState,
        currentUser: UserEntity,
        scope: CashAndRouteReportScope = CashAndRouteReportScope.TODAY,
        specificDateStr: String? = null,
        selectedRouteFilter: String = "All Lines"
    ): CashAndRoutePdfReportData {
        val isStaff = currentUser.role == UserRole.STAFF
        val effectiveRouteFilter = if (isStaff) {
            currentUser.route.ifBlank { "My Route" }
        } else {
            selectedRouteFilter.ifBlank { "All Lines" }
        }
        val isAllRoutes = !isStaff && (
            effectiveRouteFilter.equals("All Lines", ignoreCase = true) ||
                effectiveRouteFilter.equals("All Routes", ignoreCase = true) ||
                effectiveRouteFilter.equals("All", ignoreCase = true)
            )

        val dateKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val prettyDateFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val now = Date()
        val todayKey = dateKeyFmt.format(now)

        val allowedDateKeys: Set<String>? = when {
            !specificDateStr.isNullOrBlank() -> setOf(specificDateStr.trim())
            scope == CashAndRouteReportScope.TODAY -> setOf(todayKey)
            scope == CashAndRouteReportScope.LAST_7_DAYS -> {
                val cal = Calendar.getInstance()
                (0 until 7).map { offset ->
                    val dayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
                    dateKeyFmt.format(dayCal.time)
                }.toSet()
            }
            else -> null
        }

        val shopsById = shops.associateBy { it.id }
        val usersById = allUsers.associateBy { it.id }
        val trayCountByProductId = products.associate { it.id to it.safeTrayCount }

        fun matchesRoute(routeRaw: String, staffId: String): Boolean {
            if (isAllRoutes) return true
            if (isStaff && staffId == currentUser.id) return true
            val targetKey = DailyRouteSalesCalculator.normalizeRouteKey(effectiveRouteFilter)
            val candidateKey = DailyRouteSalesCalculator.normalizeRouteKey(routeRaw)
            if (targetKey.isNotEmpty() && candidateKey == targetKey) return true
            return routeRaw.contains(effectiveRouteFilter, ignoreCase = true) ||
                effectiveRouteFilter.contains(routeRaw, ignoreCase = true)
        }

        // 1. Filter Orders by Date & Route/Role
        val filteredOrders = orders.filter { order ->
            val orderDate = dateKeyFmt.format(Date(order.createdAt))
            val dateOk = allowedDateKeys == null || orderDate in allowedDateKeys
            val routeOk = if (isAllRoutes) {
                true
            } else {
                DailyRouteSalesCalculator.orderMatchesRoute(
                    order = order,
                    shopsById = shopsById,
                    targetRoute = effectiveRouteFilter,
                    targetStaffId = if (isStaff) currentUser.id else null
                )
            }
            dateOk && routeOk
        }
        val filteredOrderIds = filteredOrders.map { it.id }.toSet()
        val filteredOrderItems = orderItems.filter { it.orderId in filteredOrderIds }
        val itemsByOrderId = filteredOrderItems.groupBy { it.orderId }

        // 2. Filter Closings by Date & Route/Role
        val filteredClosings = closings.filter { closing ->
            val dateOk = allowedDateKeys == null || closing.dateStr in allowedDateKeys
            val staffRoute = usersById[closing.staffId]?.route.orEmpty()
            val roleOk = if (isStaff) {
                closing.staffId == currentUser.id
            } else {
                matchesRoute(staffRoute, closing.staffId)
            }
            dateOk && roleOk
        }.sortedWith(compareByDescending<DailyClosingEntity> { it.dateStr }.thenBy { it.staffName })

        // 3. Filter Van Dispatches by Date & Route/Role
        val filteredDispatches = dispatches.filter { dispatch ->
            val dateOk = allowedDateKeys == null || dispatch.dispatchDate in allowedDateKeys
            val roleOk = if (isStaff) {
                dispatch.staffId == currentUser.id || matchesRoute(dispatch.route, dispatch.staffId)
            } else {
                matchesRoute(dispatch.route, dispatch.staffId)
            }
            dateOk && roleOk
        }

        // 4. Filter Standalone Cash Collections (to capture extra cash/UPI collections & denominations)
        val filteredCollections = cashCollections.filter { col ->
            val dateOk = allowedDateKeys == null || col.collectionDate in allowedDateKeys
            val roleOk = if (isStaff) {
                col.staffId == currentUser.id
            } else {
                matchesRoute(col.route, col.staffId)
            }
            dateOk && roleOk
        }

        // 5. Extract Firestore / Cached Daily Expenses
        val summaryList: List<DailyCashClosingSummary> = when (cashClosingSummaryState) {
            is CashClosingSummaryUiState.Success -> cashClosingSummaryState.summaries
            is CashClosingSummaryUiState.Error -> cashClosingSummaryState.fallbackSummaries
            CashClosingSummaryUiState.Loading -> emptyList()
        }
        val filteredExpenses = summaryList
            .filter { allowedDateKeys == null || it.dateStr in allowedDateKeys }
            .flatMap { it.expenses }
            .filter { exp ->
                if (isStaff) {
                    exp.staffId == currentUser.id
                } else {
                    val staffRoute = usersById[exp.staffId]?.route.orEmpty()
                    isAllRoutes || staffRoute.isBlank() || matchesRoute(staffRoute, exp.staffId)
                }
            }
            .sortedWith(compareByDescending<DailyExpenseRecord> { it.dateStr }.thenByDescending { it.amount })

        // 6. Build Cash Closing Ledger Rows
        val closingRows = filteredClosings.map { c ->
            val staffRoute = usersById[c.staffId]?.route?.substringBefore(":")?.trim().orEmpty()
            val statusLabel = when {
                c.handoverStatus.equals("VERIFIED_LOCKED", ignoreCase = true) -> "VERIFIED"
                c.isLocked -> "PENDING"
                else -> "OPEN"
            }
            CashClosingPdfRow(
                dateStr = c.dateStr,
                staffName = c.staffName,
                routeName = staffRoute.ifBlank { "Assigned Route" },
                orderCount = c.totalOrders,
                expectedCash = c.totalExpectedCash,
                countedCash = c.actualCountedCash,
                variance = c.variance,
                statusLabel = statusLabel,
                notes = c.notes,
                count500 = c.count500,
                count200 = c.count200,
                count100 = c.count100,
                count50 = c.count50,
                count20 = c.count20,
                count10 = c.count10,
                countCoins = c.countCoins
            )
        }

        // Aggregate currency denominations from closings (fallback to cash collections if closings used direct entry)
        val closingDenoms = DenominationSummary(
            count500 = filteredClosings.sumOf { it.count500 },
            count200 = filteredClosings.sumOf { it.count200 },
            count100 = filteredClosings.sumOf { it.count100 },
            count50 = filteredClosings.sumOf { it.count50 },
            count20 = filteredClosings.sumOf { it.count20 },
            count10 = filteredClosings.sumOf { it.count10 },
            countCoins = filteredClosings.sumOf { it.countCoins }
        )
        val denominations = if (closingDenoms.hasAnyCounts) {
            closingDenoms
        } else {
            DenominationSummary(
                count500 = filteredCollections.sumOf { it.count500 },
                count200 = filteredCollections.sumOf { it.count200 },
                count100 = filteredCollections.sumOf { it.count100 },
                count50 = filteredCollections.sumOf { it.count50 },
                count20 = filteredCollections.sumOf { it.count20 },
                count10 = filteredCollections.sumOf { it.count10 },
                countCoins = filteredCollections.sumOf { it.countCoins }
            )
        }

        // 7. Build Route Distribution Summary Rows (grouped cleanly by normalized route)
        val routeLabelsByKey = linkedMapOf<String, String>()
        fun canonicalRouteDisplay(rawRoute: String): Pair<String, String> {
            val cleaned = rawRoute.trim().ifBlank { "General Route" }
            val key = DailyRouteSalesCalculator.normalizeRouteKey(cleaned).ifBlank { cleaned.lowercase(Locale.US) }
            val existing = routeLabelsByKey[key]
            val preferred = when {
                existing == null -> cleaned
                cleaned.length > existing.length -> cleaned
                else -> existing
            }
            routeLabelsByKey[key] = preferred
            return key to preferred
        }

        val ordersByRouteKey = filteredOrders.groupBy { order ->
            val shopRoute = shopsById[order.shopId]?.route
                ?.takeIf { it.isNotBlank() }
                ?: usersById[order.staffId]?.route
                ?: "General Route"
            canonicalRouteDisplay(shopRoute).first
        }

        val dispatchesByRouteKey = filteredDispatches.groupBy { dispatch ->
            canonicalRouteDisplay(dispatch.route).first
        }

        val allRouteKeys = (ordersByRouteKey.keys + dispatchesByRouteKey.keys).toSortedSet()
        val routeRows = allRouteKeys.map { key ->
            val rOrders = ordersByRouteKey[key].orEmpty()
            val rDispatches = dispatchesByRouteKey[key].orEmpty()
            val displayRoute = routeLabelsByKey[key] ?: key.replaceFirstChar { it.uppercase() }

            val staffSet = (rOrders.map { it.staffName } + rDispatches.map { it.staffName })
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
            val staffText = if (staffSet.isEmpty()) "Unassigned" else staffSet.joinToString(", ")

            val shopsCount = rOrders.map { it.shopId.ifBlank { it.shopName } }.distinct().size
            val rItems = rOrders.flatMap { itemsByOrderId[it.id].orEmpty() }
            val crateVol = rItems.sumOf { DailyRouteSalesCalculator.itemCrateEquivalent(it, trayCountByProductId) }
            val units = rItems.sumOf { it.quantity }
            val dispatchedTrays = rDispatches.sumOf { it.totalTrays }
            val billed = rOrders.sumOf { it.totalAmount }
            val collected = rOrders.sumOf { it.cashReceived }
            val due = (billed - collected).coerceAtLeast(0.0)

            RouteDistributionPdfRow(
                routeName = displayRoute,
                staffNames = staffText,
                shopsServed = shopsCount,
                orderCount = rOrders.size,
                crateVolume = crateVol,
                totalUnits = units,
                dispatchedTrays = dispatchedTrays,
                billedAmount = billed,
                cashCollected = collected,
                balanceDue = due
            )
        }.sortedByDescending { it.billedAmount }

        // 8. Top Distributed Products (SKU Mix)
        val totalGrossSales = filteredOrders.sumOf { it.totalAmount }
        val totalCashOnOrders = filteredOrders.sumOf { order ->
            if (order.paymentMode.equals("CASH", ignoreCase = true)) order.cashReceived else 0.0
        }
        val totalUpiOnOrders = filteredOrders.sumOf { order ->
            if (!order.paymentMode.equals("CASH", ignoreCase = true)) order.cashReceived else 0.0
        }
        val totalOrderCashReceived = filteredOrders.sumOf { it.cashReceived }
        val totalBalanceDue = (totalGrossSales - totalOrderCashReceived).coerceAtLeast(0.0)
        val totalRouteExpenses = filteredExpenses.sumOf { it.amount }
        val netCashPosition = totalOrderCashReceived - totalRouteExpenses
        val totalShopsServed = filteredOrders.map { it.shopId.ifBlank { it.shopName } }.distinct().size
        val totalCrates = filteredOrderItems.sumOf {
            DailyRouteSalesCalculator.itemCrateEquivalent(it, trayCountByProductId)
        }
        val totalDispatchedTrays = filteredDispatches.sumOf { it.totalTrays }

        val topProducts = filteredOrderItems
            .groupBy { it.productId.ifBlank { it.productName } }
            .values
            .map { group ->
                val sample = group.first()
                val rev = group.sumOf { it.lineTotal }
                val crates = group.sumOf { DailyRouteSalesCalculator.itemCrateEquivalent(it, trayCountByProductId) }
                val units = group.sumOf { it.quantity }
                val share = if (totalGrossSales > 0.0) (rev / totalGrossSales) * 100.0 else 0.0
                TopProductPdfRow(
                    productName = sample.productName,
                    sku = sample.sku,
                    crateVolume = crates,
                    unitsSold = units,
                    revenue = rev,
                    revenueSharePercent = share
                )
            }
            .sortedByDescending { it.revenue }
            .take(8)

        val periodLabel = when {
            !specificDateStr.isNullOrBlank() -> "Date: $specificDateStr"
            scope == CashAndRouteReportScope.TODAY -> "Today (${prettyDateFmt.format(now)})"
            scope == CashAndRouteReportScope.LAST_7_DAYS -> "Rolling 7-Day Window (Ending ${prettyDateFmt.format(now)})"
            else -> "All Recorded Ledger History"
        }
        val dateRangeTag = when {
            !specificDateStr.isNullOrBlank() -> specificDateStr.trim()
            else -> scope.badge
        }

        return CashAndRoutePdfReportData(
            title = "Daily Cash Closing & Route Distribution Report",
            subtitle = "Arokya Milk & Dairy Distribution • Financial Reconciliation & Fleet Delivery Ledger",
            periodLabel = periodLabel,
            dateRangeTag = dateRangeTag,
            routeScopeLabel = if (isAllRoutes) "All Delivery Lines" else effectiveRouteFilter,
            generatedByName = currentUser.name,
            generatedByRole = currentUser.role.name,
            generatedAtLabel = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(now),
            totalGrossSales = totalGrossSales,
            totalCashCollected = totalOrderCashReceived,
            totalUpiOrNonCash = totalUpiOnOrders,
            totalBalanceDue = totalBalanceDue,
            totalRouteExpenses = totalRouteExpenses,
            netCashPosition = netCashPosition,
            totalOrdersCount = filteredOrders.size,
            totalShopsServed = totalShopsServed,
            totalCratesDistributed = totalCrates,
            totalVanTraysDispatched = totalDispatchedTrays,
            totalClosingExpected = filteredClosings.sumOf { it.totalExpectedCash },
            totalClosingCounted = filteredClosings.sumOf { it.actualCountedCash },
            totalClosingVariance = filteredClosings.sumOf { it.variance },
            closingRows = closingRows,
            denominations = denominations,
            expenses = filteredExpenses,
            routeRows = routeRows,
            topProducts = topProducts
        )
    }

    // =========================================================================
    // ANDROID PdfDocument VECTOR RENDERER
    // =========================================================================

    fun exportToPdf(
        context: Context,
        report: CashAndRoutePdfReportData,
        options: CashAndRoutePdfOptions = CashAndRoutePdfOptions()
    ): File {
        val exportDir = File(context.filesDir, "exports").apply { if (!exists()) mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeScope = report.dateRangeTag.replace(Regex("[^a-zA-Z0-9_-]"), "_").lowercase(Locale.US)
        val outFile = File(exportDir, "vj_agency_cash_route_${safeScope}_$stamp.pdf")

        val pdfDocument = PdfDocument()
        try {
            val renderer = VectorPdfRenderer(pdfDocument, report, options)
            renderer.render()

            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
            }
            Log.i(TAG, "Exported Cash Closing & Route Distribution PDF: ${outFile.absolutePath} (${outFile.length()} bytes)")
        } finally {
            pdfDocument.close()
        }
        return outFile
    }

    /**
     * Saves a permanent copy of the generated PDF into public Android Downloads/VJ_Agency_Reports
     * using zero-permission MediaStore.Downloads on Android 10+ (API 29+).
     */
    fun saveCopyToDownloads(context: Context, pdfFile: File): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, pdfFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/VJ_Agency_Reports"
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                resolver.openOutputStream(uri)?.use { outStream ->
                    pdfFile.inputStream().use { inStream ->
                        inStream.copyTo(outStream)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/VJ_Agency_Reports/${pdfFile.name}"
            } else {
                val extDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                    "VJ_Agency_Reports"
                ).apply { if (!exists()) mkdirs() }
                val copy = File(extDir, pdfFile.name)
                pdfFile.copyTo(copy, overwrite = true)
                copy.absolutePath
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to copy PDF to Downloads: ${err.message}")
        }.getOrNull()
    }

    fun createSharePdfIntent(
        context: Context,
        pdfFile: File,
        report: CashAndRoutePdfReportData
    ): Intent {
        val uri = getFileProviderUri(context, pdfFile)
        val inr = inrFormat()
        val caption = buildString {
            append("${ReportGeneratorEngine.BRAND_NAME} — ${report.title}\n")
            append("Period: ${report.periodLabel}\n")
            append("Route Scope: ${report.routeScopeLabel}\n")
            append("Gross Sales: ${inr.format(report.totalGrossSales)} (${report.totalOrdersCount} bills)\n")
            append("Cash Collected: ${inr.format(report.totalCashCollected)}\n")
            append("Route Expenses: ${inr.format(report.totalRouteExpenses)}\n")
            append("Net Cash Position: ${inr.format(report.netCashPosition)}\n")
            append("Prepared by: ${report.generatedByName} (${report.generatedByRole})")
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${ReportGeneratorEngine.BRAND_NAME} - Cash & Route Report (${report.dateRangeTag})")
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share Daily Cash & Route PDF")
    }

    fun createViewPdfIntent(context: Context, pdfFile: File): Intent {
        val uri = getFileProviderUri(context, pdfFile)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
        }
        return Intent.createChooser(viewIntent, "Open PDF Report")
    }

    private fun getFileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun inrFormat(): NumberFormat =
        NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 0
        }

    // =========================================================================
    // INTERNAL VECTOR LAYOUT RENDERER
    // =========================================================================

    private class VectorPdfRenderer(
        private val pdfDoc: PdfDocument,
        private val report: CashAndRoutePdfReportData,
        private val options: CashAndRoutePdfOptions
    ) {
        private val inr = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            maximumFractionDigits = 0
        }
        private val inrExact = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }

        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas = Canvas()
        private var cursorY = MARGIN_TOP

        // Reusable Paints
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        private val brandWordmarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val brandSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 255, 255, 255)
            textSize = 8.5f
            typeface = Typeface.SANS_SERIF
        }
        private val monogramPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_INK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val sectionSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_MUTED
            textSize = 8f
            typeface = Typeface.SANS_SERIF
        }
        private val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_MUTED
            textSize = 7.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_INK
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val kpiNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_MUTED
            textSize = 7.5f
            typeface = Typeface.SANS_SERIF
        }
        private val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_BODY
            textSize = 8f
            typeface = Typeface.SANS_SERIF
        }
        private val cellBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_INK
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 7f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE_MUTED
            textSize = 7.5f
            typeface = Typeface.SANS_SERIF
        }

        fun render() {
            startNewPage(isFirstPage = true)
            drawExecutiveHeaderBanner()
            drawMetadataStrip()
            drawKpiSummaryCards()
            drawCashClosingSection()
            if (options.includeDenominations && report.denominations.hasAnyCounts) {
                drawDenominationGrid()
            }
            if (report.expenses.isNotEmpty()) {
                drawExpensesSection()
            }
            drawRouteDistributionSection()
            if (options.includeRouteChart && report.routeRows.isNotEmpty()) {
                drawRouteRevenueChart()
            }
            if (options.includeTopProducts && report.topProducts.isNotEmpty()) {
                drawTopProductsSection()
            }
            if (options.includeSignOffBlock) {
                drawAuditSignOffBlock()
            }
            finishCurrentPage()
        }

        private fun startNewPage(isFirstPage: Boolean) {
            if (currentPage != null) {
                finishCurrentPage()
            }
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val startedPage = pdfDoc.startPage(pageInfo)
            currentPage = startedPage
            canvas = startedPage.canvas
            cursorY = MARGIN_TOP

            if (!isFirstPage) {
                // Sleek compact continuation header
                fillPaint.color = COLOR_FOREST
                canvas.drawRoundRect(
                    RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + 24f),
                    6f, 6f, fillPaint
                )
                val contTitlePaint = Paint(brandSubPaint).apply {
                    color = Color.WHITE
                    textSize = 8.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText(
                    "${ReportGeneratorEngine.BRAND_NAME}  •  ${report.title}",
                    MARGIN_LEFT + 10f,
                    cursorY + 15f,
                    contTitlePaint
                )
                val rightTag = "${report.routeScopeLabel}  |  Page $pageNumber"
                canvas.drawText(
                    rightTag,
                    MARGIN_LEFT + PRINTABLE_WIDTH - 10f - brandSubPaint.measureText(rightTag),
                    cursorY + 15f,
                    brandSubPaint
                )
                cursorY += 34f
            }
        }

        private fun finishCurrentPage() {
            val page = currentPage ?: return
            val footerTop = PAGE_HEIGHT - MARGIN_BOTTOM + 8f
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.75f
            canvas.drawLine(MARGIN_LEFT, footerTop, MARGIN_LEFT + PRINTABLE_WIDTH, footerTop, strokePaint)

            val leftFooter = "${ReportGeneratorEngine.BRAND_NAME} Official Distribution Ledger  •  WhatsApp: ${ReportGeneratorEngine.BUSINESS_PHONE}"
            canvas.drawText(leftFooter, MARGIN_LEFT, footerTop + 14f, footerPaint)

            val rightFooter = "Page $pageNumber  •  ${report.generatedAtLabel}"
            canvas.drawText(
                rightFooter,
                MARGIN_LEFT + PRINTABLE_WIDTH - footerPaint.measureText(rightFooter),
                footerTop + 14f,
                footerPaint
            )

            pdfDoc.finishPage(page)
            currentPage = null
        }

        private fun ensureSpace(requiredHeight: Float, onNewPage: (() -> Unit)? = null) {
            if (cursorY + requiredHeight > PAGE_HEIGHT - MARGIN_BOTTOM) {
                startNewPage(isFirstPage = false)
                onNewPage?.invoke()
            }
        }

        private fun drawExecutiveHeaderBanner() {
            val bannerHeight = 72f
            val bannerRect = RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + bannerHeight)
            fillPaint.color = COLOR_FOREST
            canvas.drawRoundRect(bannerRect, 10f, 10f, fillPaint)

            // Bottom subtle emerald accent bar
            fillPaint.color = COLOR_FOREST_DARK
            canvas.drawRoundRect(
                RectF(MARGIN_LEFT, cursorY + bannerHeight - 7f, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + bannerHeight),
                0f, 0f, fillPaint
            )

            // Crisp White Monogram Badge "VJ"
            val badgeSize = 36f
            val badgeX = MARGIN_LEFT + 14f
            val badgeY = cursorY + 15f
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(RectF(badgeX, badgeY, badgeX + badgeSize, badgeY + badgeSize), 8f, 8f, fillPaint)
            canvas.drawText("VJ", badgeX + badgeSize / 2f, badgeY + 23.5f, monogramPaint)

            // Brand Title & Report Name
            val textStartX = badgeX + badgeSize + 12f
            canvas.drawText(ReportGeneratorEngine.BRAND_NAME, textStartX, cursorY + 26f, brandWordmarkPaint)

            val reportTitlePaint = Paint(brandSubPaint).apply {
                color = Color.WHITE
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(report.title, textStartX, cursorY + 42f, reportTitlePaint)
            canvas.drawText(report.subtitle, textStartX, cursorY + 55f, brandSubPaint)

            // Right-side Scope & Period Pills
            val pill1Text = report.dateRangeTag.uppercase(Locale.US)
            val pill1W = pillTextPaint.measureText(pill1Text) + 18f
            val pill1X = MARGIN_LEFT + PRINTABLE_WIDTH - 14f - pill1W
            fillPaint.color = Color.argb(42, 255, 255, 255)
            canvas.drawRoundRect(RectF(pill1X, cursorY + 14f, pill1X + pill1W, cursorY + 30f), 8f, 8f, fillPaint)
            pillTextPaint.color = Color.WHITE
            canvas.drawText(pill1Text, pill1X + 9f, cursorY + 24.5f, pillTextPaint)

            val rolePillText = "${report.generatedByRole} REPORT"
            val pill2W = pillTextPaint.measureText(rolePillText) + 18f
            val pill2X = MARGIN_LEFT + PRINTABLE_WIDTH - 14f - pill2W
            fillPaint.color = COLOR_SAGE_BG
            canvas.drawRoundRect(RectF(pill2X, cursorY + 36f, pill2X + pill2W, cursorY + 52f), 8f, 8f, fillPaint)
            pillTextPaint.color = COLOR_FOREST
            canvas.drawText(rolePillText, pill2X + 9f, cursorY + 46.5f, pillTextPaint)

            cursorY += bannerHeight + 10f
        }

        private fun drawMetadataStrip() {
            val stripH = 26f
            val rect = RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + stripH)
            fillPaint.color = COLOR_SLATE_BG
            canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.8f
            canvas.drawRoundRect(rect, 6f, 6f, strokePaint)

            val items = listOf(
                "PERIOD" to report.periodLabel,
                "ROUTE SCOPE" to report.routeScopeLabel,
                "PREPARED BY" to "${report.generatedByName} (${report.generatedByRole})"
            )
            val colW = PRINTABLE_WIDTH / items.size
            items.forEachIndexed { idx, (label, value) ->
                val x = MARGIN_LEFT + idx * colW + 10f
                val labelP = Paint(kpiLabelPaint).apply { textSize = 6.5f }
                val valP = Paint(cellBoldPaint).apply { textSize = 7.8f }
                canvas.drawText(label, x, cursorY + 10f, labelP)
                canvas.drawText(ellipsize(value, valP, colW - 16f), x, cursorY + 20.5f, valP)
                if (idx > 0) {
                    strokePaint.color = COLOR_BORDER
                    canvas.drawLine(MARGIN_LEFT + idx * colW, cursorY + 5f, MARGIN_LEFT + idx * colW, cursorY + stripH - 5f, strokePaint)
                }
            }
            cursorY += stripH + 12f
        }

        private fun drawKpiSummaryCards() {
            val cardH = 54f
            val gap = 8f
            val cardW = (PRINTABLE_WIDTH - gap * 3f) / 4f

            data class KpiSpec(
                val label: String,
                val value: String,
                val note: String,
                val accentColor: Int,
                val valueColor: Int
            )

            val specs = listOf(
                KpiSpec(
                    label = "GROSS SALES",
                    value = inr.format(report.totalGrossSales),
                    note = "${report.totalOrdersCount} bills • ${report.totalShopsServed} shops",
                    accentColor = COLOR_FOREST,
                    valueColor = COLOR_SLATE_INK
                ),
                KpiSpec(
                    label = "CASH COLLECTED",
                    value = inr.format(report.totalCashCollected),
                    note = if (report.totalUpiOrNonCash > 0.0) {
                        "Incl. ${inr.format(report.totalUpiOrNonCash)} UPI/Non-Cash"
                    } else {
                        "Due: ${inr.format(report.totalBalanceDue)}"
                    },
                    accentColor = COLOR_EMERALD,
                    valueColor = COLOR_EMERALD
                ),
                KpiSpec(
                    label = "ROUTE EXPENSES",
                    value = inr.format(report.totalRouteExpenses),
                    note = "${report.expenses.size} logged expense${if (report.expenses.size == 1) "" else "s"}",
                    accentColor = COLOR_AMBER,
                    valueColor = if (report.totalRouteExpenses > 0.0) COLOR_AMBER else COLOR_SLATE_INK
                ),
                KpiSpec(
                    label = "NET CASH POSITION",
                    value = inr.format(report.netCashPosition),
                    note = "${formatCrates(report.totalCratesDistributed)} crates • ${report.totalVanTraysDispatched} trays",
                    accentColor = if (report.netCashPosition >= 0.0) COLOR_TEAL else COLOR_CRIMSON,
                    valueColor = if (report.netCashPosition >= 0.0) COLOR_FOREST else COLOR_CRIMSON
                )
            )

            specs.forEachIndexed { idx, kpi ->
                val x = MARGIN_LEFT + idx * (cardW + gap)
                val rect = RectF(x, cursorY, x + cardW, cursorY + cardH)
                fillPaint.color = Color.WHITE
                canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.9f
                canvas.drawRoundRect(rect, 8f, 8f, strokePaint)

                // Colored left vertical indicator bar
                fillPaint.color = kpi.accentColor
                canvas.drawRoundRect(RectF(x, cursorY, x + 3.5f, cursorY + cardH), 3f, 3f, fillPaint)

                canvas.drawText(kpi.label, x + 10f, cursorY + 14f, kpiLabelPaint)
                val valP = Paint(kpiValuePaint).apply { color = kpi.valueColor }
                canvas.drawText(ellipsize(kpi.value, valP, cardW - 14f), x + 10f, cursorY + 32f, valP)
                canvas.drawText(ellipsize(kpi.note, kpiNotePaint, cardW - 14f), x + 10f, cursorY + 45f, kpiNotePaint)
            }

            cursorY += cardH + 16f
        }

        private fun drawSectionHeader(number: String, title: String, subtitle: String) {
            ensureSpace(34f)
            // Number badge
            fillPaint.color = COLOR_SAGE_BG
            canvas.drawRoundRect(RectF(MARGIN_LEFT, cursorY - 2f, MARGIN_LEFT + 20f, cursorY + 15f), 4f, 4f, fillPaint)
            pillTextPaint.color = COLOR_FOREST
            canvas.drawText(number, MARGIN_LEFT + 6f, cursorY + 9.5f, pillTextPaint)

            canvas.drawText(title, MARGIN_LEFT + 26f, cursorY + 10f, sectionTitlePaint)
            canvas.drawText(subtitle, MARGIN_LEFT + 26f, cursorY + 21f, sectionSubPaint)
            cursorY += 28f
        }

        private fun drawCashClosingSection() {
            drawSectionHeader(
                number = "01",
                title = "Daily Cash Closing & Handover Reconciliation",
                subtitle = "${report.closingRows.size} cash closing ledger${if (report.closingRows.size == 1) "" else "s"} recorded for ${report.periodLabel}"
            )

            if (report.closingRows.isEmpty()) {
                drawEmptyNoticeCard(
                    "No sealed cash closing register entries recorded for this period yet. Live sales & collections are reflected in the summary KPIs above."
                )
                return
            }

            val weights = floatArrayOf(1.05f, 1.85f, 0.65f, 1.15f, 1.15f, 1.05f, 0.95f)
            val colWidths = computeColumnWidths(weights)
            val headers = listOf("Date", "Staff / Route", "Bills", "Expected (₹)", "Counted (₹)", "Variance", "Status")
            val rightAlign = booleanArrayOf(false, false, true, true, true, true, false)

            fun drawClosingHeader() {
                drawTableHeaderRow(headers, colWidths, rightAlign)
            }

            ensureSpace(44f)
            drawClosingHeader()

            val rowH = 22f
            report.closingRows.forEachIndexed { idx, row ->
                ensureSpace(rowH + 4f) { drawClosingHeader() }
                fillPaint.color = if (idx % 2 == 0) Color.WHITE else COLOR_SLATE_BG
                canvas.drawRect(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, fillPaint)

                var curX = MARGIN_LEFT
                val values = listOf(
                    row.dateStr,
                    "${row.staffName} (${row.routeName})",
                    "${row.orderCount}",
                    inrExact.format(row.expectedCash),
                    inrExact.format(row.countedCash),
                    formatSignedCurrency(row.variance)
                )

                for (col in 0 until 6) {
                    val w = colWidths[col]
                    val paint = when (col) {
                        4 -> Paint(cellBoldPaint).apply { color = COLOR_FOREST }
                        5 -> Paint(cellBoldPaint).apply {
                            color = when {
                                abs(row.variance) < 0.5 -> COLOR_EMERALD
                                row.variance > 0 -> COLOR_AMBER
                                else -> COLOR_CRIMSON
                            }
                        }
                        else -> cellPaint
                    }
                    val text = ellipsize(values[col], paint, w - 10f)
                    val tx = if (rightAlign[col]) curX + w - 5f - paint.measureText(text) else curX + 5f
                    canvas.drawText(text, tx, cursorY + 14f, paint)
                    curX += w
                }

                // Semantic Status Pill in last column
                val statusW = colWidths[6]
                val (pillBg, pillFg) = when (row.statusLabel) {
                    "VERIFIED" -> COLOR_EMERALD_BG to COLOR_EMERALD
                    "PENDING" -> COLOR_AMBER_BG to COLOR_AMBER
                    else -> COLOR_SLATE_BG to COLOR_SLATE_MUTED
                }
                val pillRect = RectF(curX + 4f, cursorY + 4f, curX + statusW - 4f, cursorY + rowH - 4f)
                fillPaint.color = pillBg
                canvas.drawRoundRect(pillRect, 5f, 5f, fillPaint)
                pillTextPaint.color = pillFg
                val stText = ellipsize(row.statusLabel, pillTextPaint, pillRect.width() - 6f)
                canvas.drawText(
                    stText,
                    pillRect.centerX() - pillTextPaint.measureText(stText) / 2f,
                    cursorY + 13.5f,
                    pillTextPaint
                )

                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.5f
                canvas.drawLine(MARGIN_LEFT, cursorY + rowH, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, strokePaint)
                cursorY += rowH
            }

            // Closing Totals Row
            ensureSpace(24f)
            val totalRowH = 22f
            fillPaint.color = COLOR_SAGE_BG
            canvas.drawRect(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + totalRowH, fillPaint)
            val totalValues = listOf(
                "TOTAL",
                "${report.closingRows.size} Register${if (report.closingRows.size == 1) "" else "s"}",
                "${report.closingRows.sumOf { it.orderCount }}",
                inrExact.format(report.totalClosingExpected),
                inrExact.format(report.totalClosingCounted),
                formatSignedCurrency(report.totalClosingVariance),
                if (abs(report.totalClosingVariance) < 0.5) "BALANCED" else "VARIANCE"
            )
            var curX = MARGIN_LEFT
            for (col in totalValues.indices) {
                val w = colWidths[col]
                val paint = Paint(cellBoldPaint).apply {
                    color = when (col) {
                        5 -> if (abs(report.totalClosingVariance) < 0.5) COLOR_EMERALD else COLOR_CRIMSON
                        else -> COLOR_FOREST_DARK
                    }
                }
                val txt = ellipsize(totalValues[col], paint, w - 10f)
                val tx = if (rightAlign[col]) curX + w - 5f - paint.measureText(txt) else curX + 5f
                canvas.drawText(txt, tx, cursorY + 14.5f, paint)
                curX += w
            }
            cursorY += totalRowH + 12f
        }

        private fun drawDenominationGrid() {
            val d = report.denominations
            ensureSpace(68f)

            val subHeaderPaint = Paint(cellBoldPaint).apply {
                color = COLOR_FOREST
                textSize = 8.5f
            }
            canvas.drawText(
                "Currency Denomination Breakdown  •  Counted Total: ${inr.format(d.totalAmount)}",
                MARGIN_LEFT,
                cursorY + 9f,
                subHeaderPaint
            )
            cursorY += 15f

            val tiles = listOf(
                Triple("₹500", "${d.count500}x", inr.format(d.count500 * 500L)),
                Triple("₹200", "${d.count200}x", inr.format(d.count200 * 200L)),
                Triple("₹100", "${d.count100}x", inr.format(d.count100 * 100L)),
                Triple("₹50", "${d.count50}x", inr.format(d.count50 * 50L)),
                Triple("₹20", "${d.count20}x", inr.format(d.count20 * 20L)),
                Triple("₹10", "${d.count10}x", inr.format(d.count10 * 10L)),
                Triple("Coins", "${d.countCoins}", inr.format(d.countCoins.toLong()))
            )
            val gap = 6f
            val tileW = (PRINTABLE_WIDTH - gap * (tiles.size - 1)) / tiles.size
            val tileH = 40f

            tiles.forEachIndexed { idx, (denom, qty, subtotal) ->
                val x = MARGIN_LEFT + idx * (tileW + gap)
                val rect = RectF(x, cursorY, x + tileW, cursorY + tileH)
                fillPaint.color = COLOR_SLATE_BG
                canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.7f
                canvas.drawRoundRect(rect, 6f, 6f, strokePaint)

                val denomP = Paint(kpiLabelPaint).apply { color = COLOR_FOREST; textSize = 7.5f }
                val qtyP = Paint(cellBoldPaint).apply { textSize = 8.5f }
                val subP = Paint(kpiNotePaint).apply { textSize = 7f }
                canvas.drawText(denom, x + 6f, cursorY + 12f, denomP)
                canvas.drawText(qty, x + 6f, cursorY + 24f, qtyP)
                canvas.drawText(ellipsize(subtotal, subP, tileW - 10f), x + 6f, cursorY + 34.5f, subP)
            }

            cursorY += tileH + 14f
        }

        private fun drawExpensesSection() {
            ensureSpace(58f)
            val subHeaderPaint = Paint(cellBoldPaint).apply {
                color = COLOR_AMBER
                textSize = 8.5f
            }
            canvas.drawText(
                "Logged Route & Agency Expenses (${report.expenses.size} items • Total ${inrExact.format(report.totalRouteExpenses)})",
                MARGIN_LEFT,
                cursorY + 9f,
                subHeaderPaint
            )
            cursorY += 14f

            val weights = floatArrayOf(1.0f, 2.3f, 1.15f, 0.75f, 1.3f, 1.1f)
            val colWidths = computeColumnWidths(weights)
            val headers = listOf("Date", "Expense Description", "Category", "Mode", "Staff", "Amount (₹)")
            val rightAlign = booleanArrayOf(false, false, false, false, false, true)

            drawTableHeaderRow(headers, colWidths, rightAlign, headerBgColor = COLOR_AMBER)

            val rowH = 19f
            report.expenses.forEachIndexed { idx, exp ->
                ensureSpace(rowH + 4f) {
                    drawTableHeaderRow(headers, colWidths, rightAlign, headerBgColor = COLOR_AMBER)
                }
                fillPaint.color = if (idx % 2 == 0) Color.WHITE else COLOR_SLATE_BG
                canvas.drawRect(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, fillPaint)

                val rowVals = listOf(
                    exp.dateStr,
                    exp.title,
                    exp.category,
                    exp.paymentMode,
                    exp.staffName.ifBlank { "Staff" },
                    "-${inrExact.format(exp.amount)}"
                )
                var curX = MARGIN_LEFT
                rowVals.forEachIndexed { col, v ->
                    val w = colWidths[col]
                    val paint = if (col == 5) Paint(cellBoldPaint).apply { color = COLOR_CRIMSON } else cellPaint
                    val txt = ellipsize(v, paint, w - 10f)
                    val tx = if (rightAlign[col]) curX + w - 5f - paint.measureText(txt) else curX + 5f
                    canvas.drawText(txt, tx, cursorY + 12.5f, paint)
                    curX += w
                }
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.5f
                canvas.drawLine(MARGIN_LEFT, cursorY + rowH, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, strokePaint)
                cursorY += rowH
            }
            cursorY += 12f
        }

        private fun drawRouteDistributionSection() {
            drawSectionHeader(
                number = "02",
                title = "Route Distribution & Van Dispatch Summary",
                subtitle = "${report.routeRows.size} active route${if (report.routeRows.size == 1) "" else "s"} • ${formatCrates(report.totalCratesDistributed)} crates delivered • ${report.totalVanTraysDispatched} trays loaded"
            )

            if (report.routeRows.isEmpty()) {
                drawEmptyNoticeCard(
                    "No route deliveries or van dispatches recorded for ${report.periodLabel}. Orders confirmed on delivery lines will appear here automatically."
                )
                return
            }

            val weights = floatArrayOf(1.9f, 1.35f, 0.55f, 0.55f, 0.85f, 0.7f, 1.1f, 1.1f, 0.95f)
            val colWidths = computeColumnWidths(weights)
            val headers = listOf("Route / Beat", "Staff", "Shops", "Bills", "Crates", "Trays", "Billed (₹)", "Collected", "Due (₹)")
            val rightAlign = booleanArrayOf(false, false, true, true, true, true, true, true, true)

            fun drawRouteHeader() {
                drawTableHeaderRow(headers, colWidths, rightAlign)
            }

            ensureSpace(44f)
            drawRouteHeader()

            val rowH = 21f
            report.routeRows.forEachIndexed { idx, row ->
                ensureSpace(rowH + 4f) { drawRouteHeader() }
                fillPaint.color = if (idx % 2 == 0) Color.WHITE else COLOR_SLATE_BG
                canvas.drawRect(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, fillPaint)

                val rowVals = listOf(
                    row.routeName,
                    row.staffNames,
                    "${row.shopsServed}",
                    "${row.orderCount}",
                    formatCrates(row.crateVolume),
                    "${row.dispatchedTrays}",
                    inr.format(row.billedAmount),
                    inr.format(row.cashCollected),
                    inr.format(row.balanceDue)
                )

                var curX = MARGIN_LEFT
                rowVals.forEachIndexed { col, v ->
                    val w = colWidths[col]
                    val paint = when (col) {
                        0 -> cellBoldPaint
                        7 -> Paint(cellBoldPaint).apply { color = COLOR_EMERALD }
                        8 -> if (row.balanceDue > 0.5) Paint(cellBoldPaint).apply { color = COLOR_CRIMSON } else cellPaint
                        else -> cellPaint
                    }
                    val txt = ellipsize(v, paint, w - 8f)
                    val tx = if (rightAlign[col]) curX + w - 4f - paint.measureText(txt) else curX + 4f
                    canvas.drawText(txt, tx, cursorY + 13.5f, paint)
                    curX += w
                }
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.5f
                canvas.drawLine(MARGIN_LEFT, cursorY + rowH, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, strokePaint)
                cursorY += rowH
            }

            // Route Distribution Grand Total Bar
            ensureSpace(24f)
            val totalRowH = 22f
            fillPaint.color = COLOR_SAGE_BG
            canvas.drawRect(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + totalRowH, fillPaint)

            val totals = listOf(
                "ALL ROUTES TOTAL",
                "${report.routeRows.size} Line${if (report.routeRows.size == 1) "" else "s"}",
                "${report.totalShopsServed}",
                "${report.totalOrdersCount}",
                formatCrates(report.totalCratesDistributed),
                "${report.totalVanTraysDispatched}",
                inr.format(report.totalGrossSales),
                inr.format(report.totalCashCollected),
                inr.format(report.totalBalanceDue)
            )
            var curX = MARGIN_LEFT
            totals.forEachIndexed { col, v ->
                val w = colWidths[col]
                val paint = Paint(cellBoldPaint).apply {
                    color = if (col == 8 && report.totalBalanceDue > 0.5) COLOR_CRIMSON else COLOR_FOREST_DARK
                }
                val txt = ellipsize(v, paint, w - 8f)
                val tx = if (rightAlign[col]) curX + w - 4f - paint.measureText(txt) else curX + 4f
                canvas.drawText(txt, tx, cursorY + 14.5f, paint)
                curX += w
            }
            cursorY += totalRowH + 14f
        }

        private fun drawRouteRevenueChart() {
            val chartRows = report.routeRows.take(6)
            val maxRevenue = max(chartRows.maxOfOrNull { it.billedAmount } ?: 1.0, 1.0)
            val boxHeight = 28f + chartRows.size * 22f
            ensureSpace(boxHeight + 10f)

            val boxRect = RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + boxHeight)
            fillPaint.color = COLOR_SLATE_BG
            canvas.drawRoundRect(boxRect, 8f, 8f, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.8f
            canvas.drawRoundRect(boxRect, 8f, 8f, strokePaint)

            val headerP = Paint(cellBoldPaint).apply { color = COLOR_FOREST; textSize = 8.5f }
            canvas.drawText("Route Sales Distribution Share", MARGIN_LEFT + 12f, cursorY + 15f, headerP)

            var barY = cursorY + 26f
            val labelWidth = 148f
            val valueWidth = 115f
            val barTrackX = MARGIN_LEFT + 12f + labelWidth
            val barTrackW = PRINTABLE_WIDTH - 24f - labelWidth - valueWidth

            chartRows.forEachIndexed { idx, row ->
                val fraction = (row.billedAmount / maxRevenue).toFloat().coerceIn(0.03f, 1f)
                val sharePct = if (report.totalGrossSales > 0.0) {
                    (row.billedAmount / report.totalGrossSales) * 100.0
                } else {
                    0.0
                }

                canvas.drawText(
                    ellipsize(row.routeName, cellBoldPaint, labelWidth - 8f),
                    MARGIN_LEFT + 12f,
                    barY + 10f,
                    cellBoldPaint
                )

                // Track background
                fillPaint.color = COLOR_BORDER
                canvas.drawRoundRect(RectF(barTrackX, barY + 2f, barTrackX + barTrackW, barY + 12f), 5f, 5f, fillPaint)

                // Active bar fill
                fillPaint.color = ROUTE_BAR_PALETTE[idx % ROUTE_BAR_PALETTE.size]
                val fillW = (barTrackW * fraction).coerceAtLeast(8f)
                canvas.drawRoundRect(RectF(barTrackX, barY + 2f, barTrackX + fillW, barY + 12f), 5f, 5f, fillPaint)

                // Right value label
                val valText = "${inr.format(row.billedAmount)} (${String.format(Locale.US, "%.0f%%", sharePct)})"
                canvas.drawText(
                    valText,
                    MARGIN_LEFT + PRINTABLE_WIDTH - 12f - cellBoldPaint.measureText(valText),
                    barY + 10f,
                    cellBoldPaint
                )

                barY += 22f
            }

            cursorY += boxHeight + 14f
        }

        private fun drawTopProductsSection() {
            drawSectionHeader(
                number = "03",
                title = "Top Distributed Arokya SKUs",
                subtitle = "Highest-volume products delivered across ${report.routeScopeLabel}"
            )

            val weights = floatArrayOf(2.8f, 1.1f, 1.0f, 0.85f, 1.25f, 0.85f)
            val colWidths = computeColumnWidths(weights)
            val headers = listOf("Product Name", "SKU", "Crates Eq.", "Units", "Revenue (₹)", "Share")
            val rightAlign = booleanArrayOf(false, false, true, true, true, true)

            ensureSpace(44f)
            drawTableHeaderRow(headers, colWidths, rightAlign, headerBgColor = COLOR_FOREST_DARK)

            val rowH = 19f
            report.topProducts.forEachIndexed { idx, prod ->
                ensureSpace(rowH + 4f) {
                    drawTableHeaderRow(headers, colWidths, rightAlign, headerBgColor = COLOR_FOREST_DARK)
                }
                fillPaint.color = if (idx % 2 == 0) Color.WHITE else COLOR_SLATE_BG
                canvas.drawRect(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, fillPaint)

                val vals = listOf(
                    prod.productName,
                    prod.sku,
                    formatCrates(prod.crateVolume),
                    "${prod.unitsSold}",
                    inr.format(prod.revenue),
                    String.format(Locale.US, "%.1f%%", prod.revenueSharePercent)
                )
                var curX = MARGIN_LEFT
                vals.forEachIndexed { col, v ->
                    val w = colWidths[col]
                    val paint = if (col == 4) Paint(cellBoldPaint).apply { color = COLOR_FOREST } else cellPaint
                    val txt = ellipsize(v, paint, w - 8f)
                    val tx = if (rightAlign[col]) curX + w - 4f - paint.measureText(txt) else curX + 4f
                    canvas.drawText(txt, tx, cursorY + 12.5f, paint)
                    curX += w
                }
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.5f
                canvas.drawLine(MARGIN_LEFT, cursorY + rowH, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + rowH, strokePaint)
                cursorY += rowH
            }
            cursorY += 14f
        }

        private fun drawAuditSignOffBlock() {
            val blockHeight = 72f
            ensureSpace(blockHeight + 8f)

            val rect = RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + blockHeight)
            fillPaint.color = COLOR_SLATE_BG
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.8f
            canvas.drawRoundRect(rect, 8f, 8f, strokePaint)

            val titleP = Paint(kpiLabelPaint).apply { color = COLOR_FOREST; textSize = 7.5f }
            canvas.drawText("OFFICIAL HANDOVER & AUDIT SIGN-OFF", MARGIN_LEFT + 12f, cursorY + 14f, titleP)

            val labels = listOf(
                "Delivery Staff / Van In-Charge",
                "Cashier / Route Supervisor",
                "VJ Agency Owner Approval"
            )
            val gap = 18f
            val sigW = (PRINTABLE_WIDTH - 24f - gap * 2f) / 3f
            val lineY = cursorY + 48f

            labels.forEachIndexed { idx, label ->
                val x = MARGIN_LEFT + 12f + idx * (sigW + gap)
                strokePaint.color = COLOR_SLATE_MUTED
                strokePaint.strokeWidth = 0.7f
                canvas.drawLine(x, lineY, x + sigW, lineY, strokePaint)
                canvas.drawText(label, x, lineY + 11f, kpiNotePaint)
            }

            cursorY += blockHeight + 8f
        }

        private fun drawEmptyNoticeCard(message: String) {
            ensureSpace(38f)
            val rect = RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + 30f)
            fillPaint.color = COLOR_SLATE_BG
            canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.75f
            canvas.drawRoundRect(rect, 6f, 6f, strokePaint)
            canvas.drawText(ellipsize(message, sectionSubPaint, PRINTABLE_WIDTH - 20f), MARGIN_LEFT + 10f, cursorY + 18f, sectionSubPaint)
            cursorY += 38f
        }

        private fun drawTableHeaderRow(
            headers: List<String>,
            colWidths: FloatArray,
            rightAlign: BooleanArray,
            headerBgColor: Int = COLOR_FOREST
        ) {
            val h = 21f
            fillPaint.color = headerBgColor
            canvas.drawRoundRect(
                RectF(MARGIN_LEFT, cursorY, MARGIN_LEFT + PRINTABLE_WIDTH, cursorY + h),
                4f, 4f, fillPaint
            )
            var curX = MARGIN_LEFT
            headers.forEachIndexed { idx, header ->
                val w = colWidths[idx]
                val txt = ellipsize(header, tableHeaderPaint, w - 8f)
                val tx = if (rightAlign[idx]) curX + w - 4f - tableHeaderPaint.measureText(txt) else curX + 4f
                canvas.drawText(txt, tx, cursorY + 13.5f, tableHeaderPaint)
                curX += w
            }
            cursorY += h
        }

        private fun computeColumnWidths(weights: FloatArray): FloatArray {
            val sum = weights.sum().coerceAtLeast(1f)
            return FloatArray(weights.size) { i -> (weights[i] / sum) * PRINTABLE_WIDTH }
        }

        private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
            if (maxWidth <= 6f || text.isEmpty()) return ""
            if (paint.measureText(text) <= maxWidth) return text
            val ellipsis = "…"
            val avail = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(0f)
            val count = paint.breakText(text, true, avail, null)
            return if (count <= 0) ellipsis else text.substring(0, count) + ellipsis
        }

        private fun formatCrates(value: Double): String {
            return if (abs(value - value.toLong()) < 0.05) {
                "${value.toLong()}"
            } else {
                String.format(Locale.US, "%.1f", value)
            }
        }

        private fun formatSignedCurrency(amount: Double): String {
            return when {
                abs(amount) < 0.01 -> "₹0.00"
                amount > 0 -> "+${inrExact.format(amount)}"
                else -> "-${inrExact.format(abs(amount))}"
            }
        }
    }
}
