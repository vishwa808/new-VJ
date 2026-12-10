package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ArokyaGreenAccent
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import com.example.util.CashAndRoutePdfOptions
import com.example.util.CashAndRouteReportScope
import com.example.util.CashClosingAndRoutePdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.Locale

private enum class PdfExportAction {
    SHARE,
    VIEW,
    SAVE_DOWNLOADS
}

/**
 * Interactive PDF Export Preview & Action Dialog for Daily Cash Closing & Route Distribution
 * Summaries generated natively with Android [android.graphics.pdf.PdfDocument].
 */
@Composable
fun CashAndRoutePdfExportDialog(
    viewModel: AgencyViewModel,
    initialScope: CashAndRouteReportScope = CashAndRouteReportScope.TODAY,
    specificDateStr: String? = null,
    initialRouteFilter: String = "All Lines",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val orderItems by viewModel.orderItems.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val closings by viewModel.closings.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val cashCollections by viewModel.cashCollections.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val cashClosingSummaryState by viewModel.cashClosingSummaryState.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val activeStaffSession by viewModel.activeStaffSession.collectAsStateWithLifecycle()

    val effectiveUser = activeAdminSession ?: activeStaffSession ?: currentUser
    val isAdmin = effectiveUser.role == UserRole.ADMIN

    val routeOptions = remember(shops, dispatches, allUsers) {
        val dynamicLines = (
            shops.map { it.route.substringBefore(":").trim() } +
                dispatches.map { it.route.substringBefore(":").trim() } +
                allUsers.filter { it.role == UserRole.STAFF }.map { it.route.substringBefore(":").trim() }
            )
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        listOf("All Lines") + if (dynamicLines.isNotEmpty()) dynamicLines else listOf("Line 1", "Line 2", "Line 3", "Line 4")
    }

    var selectedScope by remember(initialScope) { mutableStateOf(initialScope) }
    var selectedRoute by remember(initialRouteFilter, isAdmin, effectiveUser.route) {
        mutableStateOf(
            if (isAdmin) initialRouteFilter.ifBlank { "All Lines" }
            else effectiveUser.route.ifBlank { "My Route" }
        )
    }
    var includeDenominations by remember { mutableStateOf(true) }
    var includeRouteChart by remember { mutableStateOf(true) }
    var includeTopProducts by remember { mutableStateOf(true) }
    var includeSignOffBlock by remember { mutableStateOf(true) }

    var activeAction by remember { mutableStateOf<PdfExportAction?>(null) }
    var savedBannerPath by remember { mutableStateOf<String?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }

    val reportData = remember(
        orders,
        orderItems,
        shops,
        products,
        closings,
        dispatches,
        cashCollections,
        allUsers,
        cashClosingSummaryState,
        effectiveUser,
        selectedScope,
        specificDateStr,
        selectedRoute
    ) {
        CashClosingAndRoutePdfExporter.buildReportData(
            orders = orders,
            orderItems = orderItems,
            shops = shops,
            products = products,
            closings = closings,
            dispatches = dispatches,
            cashCollections = cashCollections,
            allUsers = allUsers,
            cashClosingSummaryState = cashClosingSummaryState,
            currentUser = effectiveUser,
            scope = selectedScope,
            specificDateStr = specificDateStr,
            selectedRouteFilter = selectedRoute
        )
    }

    val inr = remember {
        NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            maximumFractionDigits = 0
        }
    }

    fun executeExport(action: PdfExportAction) {
        if (activeAction != null) return
        AppSoundEffectManager.playClick()
        activeAction = action
        errorBanner = null
        savedBannerPath = null

        val pdfOptions = CashAndRoutePdfOptions(
            includeDenominations = includeDenominations,
            includeRouteChart = includeRouteChart,
            includeTopProducts = includeTopProducts,
            includeSignOffBlock = includeSignOffBlock
        )

        scope.launch {
            try {
                val pdfFile: File = withContext(Dispatchers.IO) {
                    CashClosingAndRoutePdfExporter.exportToPdf(context, reportData, pdfOptions)
                }

                when (action) {
                    PdfExportAction.SHARE -> {
                        val shareIntent = CashClosingAndRoutePdfExporter.createSharePdfIntent(context, pdfFile, reportData)
                        activeAction = null
                        context.startActivity(shareIntent)
                        onDismiss()
                    }
                    PdfExportAction.VIEW -> {
                        val viewIntent = CashClosingAndRoutePdfExporter.createViewPdfIntent(context, pdfFile)
                        activeAction = null
                        runCatching {
                            context.startActivity(viewIntent)
                        }.onFailure {
                            Toast.makeText(
                                context,
                                "No PDF viewer installed — opening Share menu instead.",
                                Toast.LENGTH_SHORT
                            ).show()
                            val shareIntent = CashClosingAndRoutePdfExporter.createSharePdfIntent(context, pdfFile, reportData)
                            context.startActivity(shareIntent)
                        }
                    }
                    PdfExportAction.SAVE_DOWNLOADS -> {
                        val savedLocation = withContext(Dispatchers.IO) {
                            CashClosingAndRoutePdfExporter.saveCopyToDownloads(context, pdfFile)
                        }
                        activeAction = null
                        if (savedLocation != null) {
                            savedBannerPath = savedLocation
                            Toast.makeText(
                                context,
                                "Saved PDF to $savedLocation",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            errorBanner = "Could not save copy to Downloads. Use Share PDF to save anywhere."
                        }
                    }
                }
            } catch (e: Exception) {
                activeAction = null
                errorBanner = "PDF export failed: ${e.message ?: "Unexpected error"}"
            }
        }
    }

    Dialog(
        onDismissRequest = { if (activeAction == null) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, HairlineBorder),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 520.dp)
                .padding(vertical = 16.dp)
                .imePadding()
                .testTag("cash_route_pdf_export_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.PictureAsPdf,
                            containerColor = SoftSage,
                            iconTint = ArokyaGreenAccent,
                            badgeSize = 42.dp,
                            iconSize = 22.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cash Closing & Route PDF",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "A4 Vector Report • Android PdfDocument",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = activeAction == null,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_cash_route_pdf_dialog_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close PDF Export Dialog",
                            tint = SecondaryMuted
                        )
                    }
                }

                // Period Selector (unless locked to a single date from a ledger card)
                if (specificDateStr.isNullOrBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "REPORT PERIOD",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = ArokyaGreenAccent
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CashAndRouteReportScope.entries.forEach { scopeOpt ->
                                val isSel = selectedScope == scopeOpt
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedScope = scopeOpt },
                                    label = {
                                        Text(
                                            text = scopeOpt.label,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ForestGreen,
                                        selectedLabelColor = PureWhite,
                                        containerColor = WarmOffWhite,
                                        labelColor = PrimaryInk
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSel,
                                        borderColor = HairlineBorder,
                                        selectedBorderColor = ForestGreen
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("pdf_scope_${scopeOpt.name.lowercase(Locale.US)}")
                                )
                            }
                        }
                    }
                }

                // Route Scope Filter (Admin can select any line; Staff is locked to their own route)
                if (isAdmin) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "ROUTE FILTER",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = ArokyaGreenAccent
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            routeOptions.forEach { routeOpt ->
                                val isSel = selectedRoute.equals(routeOpt, ignoreCase = true)
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedRoute = routeOpt },
                                    label = {
                                        Text(
                                            text = routeOpt,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SoftSage,
                                        selectedLabelColor = ArokyaGreenAccent,
                                        containerColor = WarmOffWhite,
                                        labelColor = PrimaryInk
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSel,
                                        borderColor = HairlineBorder,
                                        selectedBorderColor = ArokyaGreenAccent
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }

                // Miniature Styled Document Preview Card
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_live_preview_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Mini Forest Green PDF Header Strip
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ForestGreen)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "VJ AGENCY • OFFICIAL PDF PREVIEW",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                        color = LightSoftSage,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${reportData.periodLabel}  •  ${reportData.routeScopeLabel}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Live Preview Metrics Grid (2x2)
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ResponsiveTwoPaneRow(
                                spacing = 8.dp,
                                first = { mod ->
                                    PreviewKpiPill(
                                        label = "Gross Sales (${reportData.totalOrdersCount} bills)",
                                        value = inr.format(reportData.totalGrossSales),
                                        accent = PrimaryInk,
                                        modifier = mod
                                    )
                                },
                                second = { mod ->
                                    PreviewKpiPill(
                                        label = "Net Cash Position",
                                        value = inr.format(reportData.netCashPosition),
                                        accent = if (reportData.netCashPosition >= 0.0) ArokyaGreenAccent else CrimsonError,
                                        modifier = mod
                                    )
                                }
                            )
                            ResponsiveTwoPaneRow(
                                spacing = 8.dp,
                                first = { mod ->
                                    PreviewKpiPill(
                                        label = "Cash Closings / Expenses",
                                        value = "${reportData.closingRows.size} sealed • ${inr.format(reportData.totalRouteExpenses)} exp",
                                        accent = AlertAmber,
                                        modifier = mod
                                    )
                                },
                                second = { mod ->
                                    PreviewKpiPill(
                                        label = "Routes & Fleet Volume",
                                        value = "${reportData.routeRows.size} route${if (reportData.routeRows.size == 1) "" else "s"} • ${reportData.totalShopsServed} shops",
                                        accent = ArokyaGreenAccent,
                                        modifier = mod
                                    )
                                }
                            )
                        }
                    }
                }

                // Compact Section Toggles
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        PdfSectionToggleRow(
                            title = "Currency Denomination Grid",
                            subtitle = "₹500, ₹200, ₹100, ₹50, ₹20, ₹10 & coins",
                            checked = includeDenominations,
                            onCheckedChange = { includeDenominations = it }
                        )
                        HorizontalDivider(color = HairlineBorder)
                        PdfSectionToggleRow(
                            title = "Route Distribution Bar Chart",
                            subtitle = "Visual sales share comparison per route",
                            checked = includeRouteChart,
                            onCheckedChange = { includeRouteChart = it }
                        )
                        HorizontalDivider(color = HairlineBorder)
                        PdfSectionToggleRow(
                            title = "Top Products & Audit Sign-Off",
                            subtitle = "Top Arokya SKUs + staff/owner signature lines",
                            checked = includeTopProducts && includeSignOffBlock,
                            onCheckedChange = {
                                includeTopProducts = it
                                includeSignOffBlock = it
                            }
                        )
                    }
                }

                // Success / Error Feedback Banners
                savedBannerPath?.let { path ->
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ArokyaGreenAccent.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_saved_confirmation_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = ArokyaGreenAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Saved cleanly to $path",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ArokyaGreenAccent
                            )
                        }
                    }
                }

                errorBanner?.let { err ->
                    Surface(
                        color = CrimsonErrorBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = CrimsonError,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Primary Action: Generate & Share PDF
                Button(
                    onClick = { executeExport(PdfExportAction.SHARE) },
                    enabled = activeAction == null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("btn_generate_and_share_cash_route_pdf")
                ) {
                    if (activeAction == PdfExportAction.SHARE) {
                        CircularProgressIndicator(
                            color = PureWhite,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generating Vector PDF...", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Export & Share PDF Report",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Secondary Actions: Open PDF & Save to Downloads
                ResponsiveTwoPaneRow(
                    spacing = 8.dp,
                    first = { mod ->
                        OutlinedButton(
                            onClick = { executeExport(PdfExportAction.VIEW) },
                            enabled = activeAction == null,
                            border = BorderStroke(1.dp, HairlineBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CardSurface,
                                contentColor = ArokyaGreenAccent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = mod
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_cash_route_pdf")
                        ) {
                            if (activeAction == PdfExportAction.VIEW) {
                                CircularProgressIndicator(
                                    color = ArokyaGreenAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Open PDF",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    second = { mod ->
                        OutlinedButton(
                            onClick = { executeExport(PdfExportAction.SAVE_DOWNLOADS) },
                            enabled = activeAction == null,
                            border = BorderStroke(1.dp, HairlineBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CardSurface,
                                contentColor = PrimaryInk
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = mod
                                .heightIn(min = 48.dp)
                                .testTag("btn_save_cash_route_pdf_downloads")
                        ) {
                            if (activeAction == PdfExportAction.SAVE_DOWNLOADS) {
                                CircularProgressIndicator(
                                    color = ArokyaGreenAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = ArokyaGreenAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Save Downloads",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun PreviewKpiPill(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CardSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 10.sp,
                color = SecondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = TabularAmountStyle.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PdfSectionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = SecondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PureWhite,
                checkedTrackColor = ForestGreen
            )
        )
    }
}
