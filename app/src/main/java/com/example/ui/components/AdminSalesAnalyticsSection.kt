package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AdminSalesAnalyticsEngine
import com.example.util.AppSoundEffectManager
import com.example.util.CategorySalesBreakdown
import com.example.util.EmployeeSalesPerformance
import com.example.util.ProductSalesPerformance
import com.example.util.SalesAnalyticsPeriod
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun formatInr(amount: Double): String = "₹${String.format(Locale.US, "%,.2f", amount)}"

private fun formatTrays(trays: Double): String =
    if (trays % 1.0 == 0.0) String.format(Locale.US, "%.0f", trays) else String.format(Locale.US, "%.1f", trays)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSalesAnalyticsSection(
    orders: List<OrderEntity>,
    orderItems: List<OrderItemEntity>,
    products: List<ProductEntity>,
    users: List<UserEntity>,
    modifier: Modifier = Modifier
) {
    val initialCal = remember { Calendar.getInstance() }
    var selectedPeriodName by rememberSaveable { mutableStateOf(SalesAnalyticsPeriod.DAILY.name) }
    val selectedPeriod = remember(selectedPeriodName) {
        SalesAnalyticsPeriod.entries.firstOrNull { it.name == selectedPeriodName } ?: SalesAnalyticsPeriod.DAILY
    }
    var selectedDayEpochMs by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedYear by rememberSaveable { mutableIntStateOf(initialCal.get(Calendar.YEAR)) }
    var selectedMonthZeroBased by rememberSaveable { mutableIntStateOf(initialCal.get(Calendar.MONTH)) }
    var showDatePicker by remember { mutableStateOf(false) }
    var performanceTabIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = Products, 1 = Employees

    val snapshot = remember(
        orders,
        orderItems,
        products,
        users,
        selectedPeriod,
        selectedDayEpochMs,
        selectedYear,
        selectedMonthZeroBased
    ) {
        AdminSalesAnalyticsEngine.compute(
            orders = orders,
            orderItems = orderItems,
            products = products,
            users = users,
            period = selectedPeriod,
            selectedDayEpochMs = selectedDayEpochMs,
            selectedYear = selectedYear,
            selectedMonthZeroBased = selectedMonthZeroBased
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_sales_analytics_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Filter Header & Segmented Period Selector Card
        AppleCard(
            borderColor = ForestGreen.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    AppleIconBadge(icon = Icons.Outlined.Assessment, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Sales & Profit Analytics",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = snapshot.periodDisplayLabel,
                            fontSize = 11.5.sp,
                            color = SecondaryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                AppleStatusPill(
                    text = "${snapshot.totalBillsCount} Bills",
                    containerColor = SoftSage,
                    contentColor = ForestGreen
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Segmented Filter Bar: Daily | Weekly | Monthly | All Time
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WarmOffWhite, RoundedCornerShape(12.dp))
                    .padding(4.dp)
                    .testTag("sales_period_segmented_bar"),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SalesAnalyticsPeriod.entries.forEach { period ->
                    val isSelected = period == selectedPeriod
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            selectedPeriodName = period.name
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) ForestGreen else Color.Transparent,
                            contentColor = if (isSelected) PureWhite else PrimaryInk
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("sales_period_${period.name.lowercase()}")
                    ) {
                        Text(
                            text = period.label,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Period-Specific Date / Month Picker Controls
            when (selectedPeriod) {
                SalesAnalyticsPeriod.DAILY -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = selectedDayEpochMs
                                    add(Calendar.DAY_OF_YEAR, -1)
                                }
                                selectedDayEpochMs = cal.timeInMillis
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(WarmOffWhite, RoundedCornerShape(10.dp))
                                .testTag("sales_daily_prev_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous day", tint = PrimaryInk)
                        }

                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                showDatePicker = true
                            },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sales_daily_date_picker_btn")
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(selectedDayEpochMs)),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = selectedDayEpochMs
                                    add(Calendar.DAY_OF_YEAR, 1)
                                }
                                selectedDayEpochMs = cal.timeInMillis
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(WarmOffWhite, RoundedCornerShape(10.dp))
                                .testTag("sales_daily_next_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next day", tint = PrimaryInk)
                        }

                        if (AdminSalesAnalyticsEngine.startOfDayMillis(selectedDayEpochMs) !=
                            AdminSalesAnalyticsEngine.startOfDayMillis(System.currentTimeMillis())
                        ) {
                            TextButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedDayEpochMs = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sales_daily_today_reset_btn")
                            ) {
                                Text("Today", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                            }
                        }
                    }
                }

                SalesAnalyticsPeriod.MONTHLY -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    val monthTitle = remember(selectedYear, selectedMonthZeroBased) {
                        val cal = Calendar.getInstance().apply {
                            clear()
                            set(Calendar.YEAR, selectedYear)
                            set(Calendar.MONTH, selectedMonthZeroBased)
                            set(Calendar.DAY_OF_MONTH, 1)
                        }
                        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                if (selectedMonthZeroBased == 0) {
                                    selectedMonthZeroBased = 11
                                    selectedYear -= 1
                                } else {
                                    selectedMonthZeroBased -= 1
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(WarmOffWhite, RoundedCornerShape(10.dp))
                                .testTag("sales_monthly_prev_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous month", tint = PrimaryInk)
                        }

                        Surface(
                            color = WarmOffWhite,
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = monthTitle,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                if (selectedMonthZeroBased == 11) {
                                    selectedMonthZeroBased = 0
                                    selectedYear += 1
                                } else {
                                    selectedMonthZeroBased += 1
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(WarmOffWhite, RoundedCornerShape(10.dp))
                                .testTag("sales_monthly_next_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next month", tint = PrimaryInk)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    // Quick 6-month selector chips
                    val recentMonths = remember {
                        val fmt = SimpleDateFormat("MMM yy", Locale.getDefault())
                        (0 until 6).map { offset ->
                            val c = Calendar.getInstance().apply { add(Calendar.MONTH, -offset) }
                            Triple(c.get(Calendar.YEAR), c.get(Calendar.MONTH), fmt.format(c.time))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recentMonths.forEach { (yr, mo, label) ->
                            val active = yr == selectedYear && mo == selectedMonthZeroBased
                            FilterChip(
                                selected = active,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedYear = yr
                                    selectedMonthZeroBased = mo
                                },
                                label = { Text(label, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = PureWhite,
                                    containerColor = CardSurface,
                                    labelColor = PrimaryInk
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = active,
                                    borderColor = HairlineBorder,
                                    selectedBorderColor = ForestGreen
                                )
                            )
                        }
                    }
                }

                else -> Unit
            }
        }

        // 2. Summary KPI Cards (Revenue, Purchase Cost, Net Profit, Bills & Volume)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnalyticsKpiTile(
                title = "Total Revenue",
                value = formatInr(snapshot.totalRevenue),
                subtitle = "${snapshot.retailerBillsCount} Ret · ${snapshot.customerMrpBillsCount} Cust",
                accentColor = ForestGreen,
                icon = Icons.Outlined.Payments,
                modifier = Modifier
                    .weight(1f)
                    .testTag("analytics_kpi_revenue")
            )
            AnalyticsKpiTile(
                title = "Net Profit",
                value = formatInr(snapshot.netProfit),
                subtitle = "${String.format(Locale.US, "%.1f", snapshot.profitMarginPercent)}% margin",
                accentColor = if (snapshot.netProfit >= 0.0) ForestGreen else CrimsonError,
                icon = Icons.AutoMirrored.Outlined.TrendingUp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("analytics_kpi_net_profit")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnalyticsKpiTile(
                title = "Purchase Cost",
                value = formatInr(snapshot.totalPurchaseCost),
                subtitle = "Supplier cost basis",
                accentColor = AlertAmber,
                icon = Icons.Outlined.Inventory2,
                modifier = Modifier
                    .weight(1f)
                    .testTag("analytics_kpi_purchase_cost")
            )
            AnalyticsKpiTile(
                title = "Trays / Pieces",
                value = "${formatTrays(snapshot.totalTraysSold)} T",
                subtitle = "${snapshot.totalPiecesSold} pcs · ${snapshot.totalBillsCount} bills",
                accentColor = PrimaryInk,
                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                modifier = Modifier
                    .weight(1f)
                    .testTag("analytics_kpi_volume")
            )
        }

        // 3. Category-Wise Sales Breakdown (Milk, Curd, Buttermilk, Paneer)
        AppleCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("analytics_category_breakdown_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Category-Wise Sales Breakdown",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Revenue · Profit",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            snapshot.categoryBreakdown.forEachIndexed { idx, cat ->
                CategoryBreakdownRow(cat = cat)
                if (idx < snapshot.categoryBreakdown.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = HairlineBorder
                    )
                }
            }
        }

        // 4. Product-Wise & Employee-Wise Ranked Performance Card
        AppleCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("analytics_performance_table_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Performance Breakdown",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = PrimaryInk
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = performanceTabIndex == 0,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            performanceTabIndex = 0
                        },
                        label = { Text("Products (${snapshot.productPerformance.size})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForestGreen,
                            selectedLabelColor = PureWhite,
                            containerColor = WarmOffWhite,
                            labelColor = PrimaryInk
                        ),
                        modifier = Modifier.testTag("analytics_tab_products")
                    )
                    FilterChip(
                        selected = performanceTabIndex == 1,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            performanceTabIndex = 1
                        },
                        label = { Text("Employees (${snapshot.employeePerformance.size})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForestGreen,
                            selectedLabelColor = PureWhite,
                            containerColor = WarmOffWhite,
                            labelColor = PrimaryInk
                        ),
                        modifier = Modifier.testTag("analytics_tab_employees")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (performanceTabIndex == 0) {
                if (snapshot.productPerformance.isEmpty()) {
                    EmptyAnalyticsPlaceholder("No product sales recorded in ${snapshot.periodDisplayLabel}.")
                } else {
                    snapshot.productPerformance.forEachIndexed { index, item ->
                        ProductPerformanceRow(rank = index + 1, item = item)
                        if (index < snapshot.productPerformance.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = HairlineBorder
                            )
                        }
                    }
                }
            } else {
                if (snapshot.employeePerformance.isEmpty()) {
                    EmptyAnalyticsPlaceholder("No employee sales recorded in ${snapshot.periodDisplayLabel}.")
                } else {
                    snapshot.employeePerformance.forEachIndexed { index, emp ->
                        EmployeePerformanceRow(rank = index + 1, emp = emp)
                        if (index < snapshot.employeePerformance.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = HairlineBorder
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDayEpochMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { picked ->
                            selectedDayEpochMs = picked
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Apply", fontWeight = FontWeight.Bold, color = ForestGreen)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun AnalyticsKpiTile(
    title: String,
    value: String,
    subtitle: String,
    accentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    AppleCard(
        contentPadding = 12.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = SecondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = KpiNumberMediumStyle.copy(fontSize = 17.sp, color = accentColor),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            fontSize = 10.5.sp,
            color = SecondaryMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CategoryBreakdownRow(cat: CategorySalesBreakdown) {
    val barColor = when (cat.category) {
        "Milk" -> ForestGreen
        "Curd" -> AlertAmber
        "Buttermilk" -> MaterialTheme.colorScheme.tertiary
        "Paneer" -> MaterialTheme.colorScheme.secondary
        else -> ForestGreen
    }
    val animatedProgress by animateFloatAsState(
        targetValue = cat.revenueShare.coerceIn(0f, 1f),
        label = "cat_progress_${cat.category}"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_category_row_${cat.category.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(barColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = cat.category,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatTrays(cat.traysEquivalent)} T · ${cat.piecesSold} pcs",
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatInr(cat.revenue),
                    style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    color = PrimaryInk,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "Profit ${formatInr(cat.netProfit)}",
                    style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = if (cat.netProfit >= 0.0) ForestGreen else CrimsonError,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        LinearProgressIndicator(
            progress = { animatedProgress },
            color = barColor,
            trackColor = WarmOffWhite,
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
        )
    }
}

@Composable
private fun ProductPerformanceRow(rank: Int, item: ProductSalesPerformance) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_product_row_${item.productId}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Surface(
                color = SoftSage,
                shape = CircleShape,
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "$rank",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ForestGreen
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.productName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = PrimaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.category} · ${formatTrays(item.traysSold)} T (${item.piecesSold} pcs)",
                    fontSize = 11.sp,
                    color = SecondaryMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatInr(item.revenue),
                style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = PrimaryInk,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "+${formatInr(item.netProfit)}",
                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = if (item.netProfit >= 0.0) ForestGreen else CrimsonError,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun EmployeePerformanceRow(rank: Int, emp: EmployeeSalesPerformance) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_employee_row_${emp.staffId}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            AppleIconBadge(
                icon = Icons.Outlined.Groups,
                containerColor = if (emp.billsCount > 0) SoftSage else WarmOffWhite,
                iconTint = if (emp.billsCount > 0) ForestGreen else SecondaryMuted,
                badgeSize = 32.dp,
                iconSize = 16.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "#$rank · ${emp.employeeName}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = PrimaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${emp.billsCount} bills · ${formatTrays(emp.traysSold)} T (${emp.piecesSold} pcs)",
                    fontSize = 11.sp,
                    color = SecondaryMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatInr(emp.revenue),
                style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = PrimaryInk,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "Profit ${formatInr(emp.netProfit)}",
                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = if (emp.netProfit >= 0.0) ForestGreen else CrimsonError,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun EmptyAnalyticsPlaceholder(message: String) {
    Surface(
        color = WarmOffWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = SecondaryMuted,
            modifier = Modifier.padding(14.dp)
        )
    }
}
