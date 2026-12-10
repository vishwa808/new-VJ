package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.data.firestore.CashClosingSummaryUiState
import com.example.data.firestore.DailyCashClosingSummary
import com.example.data.firestore.DailyExpenseRecord
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ArokyaGreenAccent
import com.example.ui.theme.CardSurface
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.GoogleSignInHelper
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DailyCashClosingSummaryView(
    uiState: CashClosingSummaryUiState,
    onRefresh: () -> Unit,
    onAddExpense: (
        dateStr: String,
        title: String,
        category: String,
        amount: Double,
        paymentMode: String,
        notes: String
    ) -> Unit,
    onGoogleSignedIn: () -> Unit,
    onExportPdf: ((specificDateStr: String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")) }
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var isGoogleSignInLoading by remember { mutableStateOf(false) }
    var authErrorBanner by remember { mutableStateOf<String?>(null) }

    val summaries: List<DailyCashClosingSummary>
    val totalSales: Double
    val totalExpenses: Double
    val totalNetCash: Double
    val isFirestoreLive: Boolean
    val isGoogleSignedIn: Boolean
    val errorMessage: String?

    when (uiState) {
        is CashClosingSummaryUiState.Loading -> {
            summaries = emptyList()
            totalSales = 0.0
            totalExpenses = 0.0
            totalNetCash = 0.0
            isFirestoreLive = false
            isGoogleSignedIn = false
            errorMessage = null
        }
        is CashClosingSummaryUiState.Success -> {
            summaries = uiState.summaries
            totalSales = uiState.totalAggregateSales
            totalExpenses = uiState.totalAggregateExpenses
            totalNetCash = uiState.totalNetCash
            isFirestoreLive = uiState.isFirestoreLive
            isGoogleSignedIn = uiState.isGoogleSignedIn
            errorMessage = null
        }
        is CashClosingSummaryUiState.Error -> {
            summaries = uiState.fallbackSummaries
            totalSales = summaries.sumOf { it.totalSales }
            totalExpenses = summaries.sumOf { it.totalExpenses }
            totalNetCash = totalSales - totalExpenses
            isFirestoreLive = false
            isGoogleSignedIn = uiState.isGoogleSignedIn
            errorMessage = uiState.message
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("daily_closing_summary_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Aggregate Header Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ForestGreen),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("closing_summary_header_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Daily Cash Closing Summary",
                                fontWeight = FontWeight.SemiBold,
                                color = PureWhite,
                                fontSize = 17.sp
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isFirestoreLive) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                    contentDescription = if (isFirestoreLive) "Firestore Live" else "Local Cache",
                                    tint = if (isFirestoreLive) SoftSage else AlertAmberBg,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isFirestoreLive) {
                                        "Live Firestore Sales & Expenses"
                                    } else {
                                        "Local Cache + Ready for Cloud Sync"
                                    },
                                    fontSize = 11.5.sp,
                                    color = PureWhite.copy(alpha = 0.85f)
                                )
                            }
                        }

                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("closing_summary_refresh_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh Daily Closing Summary",
                                tint = PureWhite
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SummaryKpiTile(
                            label = "Total Sales",
                            value = currencyFormat.format(totalSales),
                            valueColor = PureWhite,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryKpiTile(
                            label = "Expenses",
                            value = currencyFormat.format(totalExpenses),
                            valueColor = AlertAmberBg,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryKpiTile(
                            label = "Net Cash",
                            value = currencyFormat.format(totalNetCash),
                            valueColor = LightSoftSage,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    ResponsiveTwoPaneRow(
                        spacing = 8.dp,
                        first = { mod ->
                            Button(
                                onClick = { showAddExpenseDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PureWhite,
                                    contentColor = ForestGreen
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = mod
                                    .heightIn(min = 48.dp)
                                    .testTag("add_expense_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = ForestGreen,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Log Expense",
                                    fontWeight = FontWeight.SemiBold,
                                    color = ForestGreen,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        second = { mod ->
                            if (onExportPdf != null) {
                                OutlinedButton(
                                    onClick = { onExportPdf(null) },
                                    border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = PureWhite.copy(alpha = 0.14f),
                                        contentColor = PureWhite
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = mod
                                        .heightIn(min = 48.dp)
                                        .testTag("closing_summary_export_pdf_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PictureAsPdf,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Export PDF",
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Spacer(modifier = mod)
                            }
                        }
                    )
                }
            }
        }

        // 2. Google Sign-In prompt if Firestore auth session isn't active yet
        // Live Firestore sync works directly without requiring a Google OAuth sign-in barrier.

        // 3. Error banner if Firestore query failed
        if (errorMessage != null) {
            item {
                Surface(
                    color = CrimsonErrorBg,
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("closing_summary_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = CrimsonError,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage,
                                fontSize = 12.sp,
                                color = CrimsonError
                            )
                        }
                        TextButton(
                            onClick = onRefresh,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Retry", fontWeight = FontWeight.SemiBold, color = CrimsonError)
                        }
                    }
                }
            }
        }

        // 4. Loading or Empty or Scrollable Cards
        if (uiState is CashClosingSummaryUiState.Loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ForestGreen)
                }
            }
        } else if (summaries.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardSurface),
                    border = BorderStroke(1.dp, HairlineBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("closing_summary_empty_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            badgeSize = 48.dp,
                            iconSize = 24.dp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No Daily Sales or Expenses Yet",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Confirmed Arokya orders and logged route expenses will automatically aggregate here by date.",
                            fontSize = 12.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = "Daily Ledger Cards (${summaries.size} Day${if (summaries.size == 1) "" else "s"})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = PrimaryInk
                )
            }

            items(summaries, key = { it.dateStr }) { summary ->
                DailyCashClosingSummaryCard(
                    summary = summary,
                    currencyFormat = currencyFormat,
                    onExportDayPdf = onExportPdf?.let { callback -> { callback(summary.dateStr) } }
                )
            }
        }
    }

    if (showAddExpenseDialog) {
        AddDailyExpenseDialog(
            defaultDateStr = todayStr,
            onConfirm = { dateStr, title, category, amount, paymentMode, notes ->
                onAddExpense(dateStr, title, category, amount, paymentMode, notes)
                showAddExpenseDialog = false
            },
            onDismiss = { showAddExpenseDialog = false }
        )
    }
}

@Composable
private fun SummaryKpiTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = PureWhite.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = PureWhite.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = TabularAmountStyle.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = valueColor
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DailyCashClosingSummaryCard(
    summary: DailyCashClosingSummary,
    currencyFormat: NumberFormat,
    onExportDayPdf: (() -> Unit)? = null
) {
    var expanded by remember(summary.dateStr) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("closing_summary_card_${summary.dateStr}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Top Row: Date + Closing Lock Status + Per-Day PDF Export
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
                        icon = Icons.Outlined.Payments,
                        badgeSize = 34.dp,
                        iconSize = 18.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = summary.dateStr,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleStatusPill(
                        text = if (summary.isClosed) "LOCKED" else "OPEN DAY",
                        containerColor = if (summary.isClosed) SoftSage else AlertAmberBg,
                        contentColor = if (summary.isClosed) ArokyaGreenAccent else AlertAmber,
                        icon = if (summary.isClosed) Icons.Outlined.Lock else null
                    )
                    if (onExportDayPdf != null) {
                        IconButton(
                            onClick = onExportDayPdf,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("export_day_pdf_btn_${summary.dateStr}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = "Export ${summary.dateStr} PDF Report",
                                tint = ArokyaGreenAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3-Column Metrics: Sales | Expenses | Net Cash
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricBox(
                    title = "Sales (${summary.orderCount})",
                    amountText = currencyFormat.format(summary.totalSales),
                    amountColor = ForestGreen,
                    bgColor = SoftSage,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    title = "Expenses (${summary.expenseCount})",
                    amountText = currencyFormat.format(summary.totalExpenses),
                    amountColor = CrimsonError,
                    bgColor = CrimsonErrorBg,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    title = "Net Cash",
                    amountText = currencyFormat.format(summary.netCashPosition),
                    amountColor = if (summary.netCashPosition >= 0) PrimaryInk else CrimsonError,
                    bgColor = WarmOffWhite,
                    modifier = Modifier.weight(1f)
                )
            }

            if (summary.isClosed && summary.closedActualCountedCash != null) {
                Spacer(modifier = Modifier.height(8.dp))
                val variance = summary.closingVariance ?: 0.0
                Text(
                    text = "Sealed by ${summary.closedByName ?: "Staff"} • Physical Count: ${currencyFormat.format(summary.closedActualCountedCash)} • Variance: ${currencyFormat.format(variance)}",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }

            if (summary.expenses.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = HairlineBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { expanded = !expanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${summary.expenses.size} Expense Item${if (summary.expenses.size == 1) "" else "s"}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse expenses" else "Expand expenses",
                        tint = ForestGreen
                    )
                }

                if (expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        summary.expenses.forEach { expense ->
                            ExpenseItemRow(expense = expense, currencyFormat = currencyFormat)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    title: String,
    amountText: String,
    amountColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = title,
                fontSize = 10.5.sp,
                color = SecondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = amountText,
                style = TabularAmountStyle.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExpenseItemRow(
    expense: DailyExpenseRecord,
    currencyFormat: NumberFormat
) {
    Surface(
        color = WarmOffWhite,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "${expense.category} • ${expense.paymentMode} • ${expense.staffName}",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )
            }
            Text(
                text = "-${currencyFormat.format(expense.amount)}",
                style = TabularAmountStyle.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = CrimsonError
                )
            )
        }
    }
}

@Composable
fun AddDailyExpenseDialog(
    defaultDateStr: String,
    onConfirm: (
        dateStr: String,
        title: String,
        category: String,
        amount: Double,
        paymentMode: String,
        notes: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val categories = listOf("Fuel", "Cold Chain", "Toll & Parking", "Loading Labour", "Maintenance", "Other")
    val modes = listOf("CASH", "UPI")

    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var selectedMode by remember { mutableStateOf("CASH") }
    var notes by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(icon = Icons.Outlined.AccountBalanceWallet)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Log Route / Agency Expense",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = PrimaryInk
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .testTag("add_expense_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Date: $defaultDateStr (Syncs to Firestore 'expenses')",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        errorText = null
                    },
                    label = { Text("Expense Description *") },
                    placeholder = { Text("e.g. Diesel Van 1 / Ice Block", color = SecondaryMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_title_input")
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        amountText = raw.filter { it.isDigit() || it == '.' }
                        errorText = null
                    },
                    label = { Text("Amount (₹) *") },
                    placeholder = { Text("e.g. 500", color = SecondaryMuted) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_amount_input")
                )

                Text("Category", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 11.5.sp, fontWeight = FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selectedCategory == cat,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selectedMode == mode,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let { err ->
                    Surface(
                        color = CrimsonErrorBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            fontSize = 11.5.sp,
                            color = CrimsonError,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("expense_validation_error")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull()
                    if (title.trim().length < 2) {
                        errorText = "Please enter an expense description (at least 2 characters)."
                        return@Button
                    }
                    if (amt == null || !amt.isFinite() || amt <= 0.0 || amt > 1_000_000.0) {
                        errorText = "Please enter a valid positive amount between ₹1 and ₹10,00,000."
                        return@Button
                    }
                    onConfirm(defaultDateStr, title.trim(), selectedCategory, amt, selectedMode, notes.trim())
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_expense_btn")
            ) {
                Text("Save Expense", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", color = PrimaryInk)
            }
        }
    )
}
