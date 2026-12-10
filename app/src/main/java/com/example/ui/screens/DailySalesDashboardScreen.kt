package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.CashAndRoutePdfExportDialog
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.ForestGreenLight
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SegmentedTrack
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import com.example.util.CashAndRouteReportScope
import com.example.util.DailyRouteSalesCalculator
import com.example.util.DailyRouteSalesPoint
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

private enum class SalesChartStyle { BAR, AREA }
private enum class SalesMetricMode { VOLUME_CRATES, REVENUE_INR }

/**
 * Daily Sales Dashboard visualizing the last 7 days of distribution volume and sales
 * for the currently logged-in delivery route (or Admin-selected route filter).
 *
 * Built natively with Jetpack Compose Canvas (animated Cartesian grid, gradient bars/area trend,
 * interactive day selection tooltip) for smooth offline Android performance.
 */
@Composable
fun DailySalesDashboardScreen(
    viewModel: AgencyViewModel,
    initialAdminRoute: String = "All Lines",
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val orderItems by viewModel.orderItems.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val activeStaffSession by viewModel.activeStaffSession.collectAsStateWithLifecycle()

    val effectiveUser = activeAdminSession ?: activeStaffSession ?: currentUser
    val isAdminView = effectiveUser.role == UserRole.ADMIN

    val adminRouteOptions = remember(shops) {
        val dynamicLines = shops.map { it.route.substringBefore(":").trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        listOf("All Lines") + if (dynamicLines.isNotEmpty()) dynamicLines else listOf("Line 1", "Line 2", "Line 3", "Line 4")
    }

    var selectedAdminRoute by remember(initialAdminRoute) {
        mutableStateOf(initialAdminRoute.ifBlank { "All Lines" })
    }
    var chartStyle by remember { mutableStateOf(SalesChartStyle.BAR) }
    var metricMode by remember { mutableStateOf(SalesMetricMode.VOLUME_CRATES) }
    var selectedDayIndex by remember { mutableIntStateOf(6) } // Default to Today (index 6)
    var showRoutePdfExportDialog by remember { mutableStateOf(false) }

    val summary = remember(orders, orderItems, shops, effectiveUser, selectedAdminRoute) {
        DailyRouteSalesCalculator.computeLast7Days(
            orders = orders,
            orderItems = orderItems,
            shops = shops,
            currentUser = effectiveUser,
            adminSelectedRoute = if (isAdminView) selectedAdminRoute else null
        )
    }

    val safeSelectedIndex = selectedDayIndex.coerceIn(0, (summary.days.size - 1).coerceAtLeast(0))
    val selectedDay = summary.days.getOrNull(safeSelectedIndex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .testTag("daily_sales_dashboard_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header Card with Logged-In Route Scope
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        onBack()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("daily_sales_back_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back",
                                        tint = PureWhite
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Column {
                                    Text(
                                        text = "Daily Sales Dashboard",
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite
                                    )
                                    Text(
                                        text = "Last 7 Days Distribution Volume",
                                        fontSize = 12.sp,
                                        color = PureWhite.copy(alpha = 0.8f)
                                    )
                                }
                            }

                            AppleStatusPill(
                                text = "7D LIVE",
                                containerColor = PureWhite.copy(alpha = 0.16f),
                                contentColor = PureWhite,
                                icon = Icons.Outlined.CalendarMonth
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                showRoutePdfExportDialog = true
                            },
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.42f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = PureWhite.copy(alpha = 0.14f),
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("daily_sales_export_pdf_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = null,
                                tint = PureWhite,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Export Route & Cash Closing PDF",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Active Logged-In Route Scope Pill
                        Surface(
                            color = PureWhite.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_sales_route_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (summary.isRouteLocked) Icons.Outlined.Lock else Icons.Outlined.LocalShipping,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = if (summary.isRouteLocked) "Logged-In Route (Locked)" else "Active View Scope",
                                            fontSize = 10.5.sp,
                                            color = PureWhite.copy(alpha = 0.75f)
                                        )
                                        Text(
                                            text = summary.routeLabel,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PureWhite,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = effectiveUser.name,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PureWhite.copy(alpha = 0.88f)
                                )
                            }
                        }

                        // Admin Route Selector Chips
                        if (isAdminView) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                adminRouteOptions.forEach { routeOption ->
                                    val isSelected = selectedAdminRoute == routeOption
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            AppSoundEffectManager.playClick()
                                            selectedAdminRoute = routeOption
                                        },
                                        label = {
                                            Text(
                                                text = routeOption,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = PureWhite.copy(alpha = 0.14f),
                                            labelColor = PureWhite,
                                            selectedContainerColor = PureWhite,
                                            selectedLabelColor = ForestGreen
                                        ),
                                        border = null,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("admin_sales_route_chip_$routeOption")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. 7-Day KPI Summary Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SalesKpiTile(
                        label = "7-Day Volume",
                        value = "${formatCrates(summary.total7DayCrateVolume)} Crt",
                        subValue = "${summary.total7DayUnits} units",
                        accent = ForestGreen,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kpi_7d_volume")
                    )
                    SalesKpiTile(
                        label = "7-Day Sales",
                        value = "₹${formatCompactInr(summary.total7DayRevenue)}",
                        subValue = "${summary.total7DayOrders} bills",
                        accent = ForestGreen,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kpi_7d_revenue")
                    )
                    SalesKpiTile(
                        label = "Daily Avg",
                        value = "${formatCrates(summary.averageDailyCrateVolume)} Crt",
                        subValue = summary.peakDay?.let { "Peak: ${it.shortDayLabel}" } ?: "No peak yet",
                        accent = AlertAmber,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kpi_7d_average")
                    )
                }
            }

            // 3. Interactive 7-Day Distribution Volume Chart Card
            item {
                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_sales_chart_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (metricMode == SalesMetricMode.VOLUME_CRATES) {
                                    "7-Day Distribution Volume"
                                } else {
                                    "7-Day Sales Revenue (₹)"
                                },
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Tap any day to inspect route breakdown",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                        }

                        if (summary.total7DayOrders > 0) {
                            val positive = summary.todayVsAveragePercent >= 0.0
                            AppleStatusPill(
                                text = "${if (positive) "+" else ""}${summary.todayVsAveragePercent.toInt()}% vs avg",
                                containerColor = if (positive) SoftSage else CrimsonErrorBg,
                                contentColor = if (positive) ForestGreen else CrimsonError,
                                icon = if (positive) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Metric & Chart Style Filter Chips (48dp touch targets)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val volSelected = metricMode == SalesMetricMode.VOLUME_CRATES
                        FilterChip(
                            selected = volSelected,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                metricMode = SalesMetricMode.VOLUME_CRATES
                            },
                            label = { Text("Volume (Crt)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = volSelected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("metric_volume_chip")
                        )
                        val revSelected = metricMode == SalesMetricMode.REVENUE_INR
                        FilterChip(
                            selected = revSelected,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                metricMode = SalesMetricMode.REVENUE_INR
                            },
                            label = { Text("Revenue (₹)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = revSelected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("metric_revenue_chip")
                        )

                        // Compact Bar vs Area Toggle Icons (48dp touch target)
                        Surface(
                            color = SegmentedTrack,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder)
                        ) {
                            Row {
                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        chartStyle = SalesChartStyle.BAR
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(
                                            if (chartStyle == SalesChartStyle.BAR) SoftSage
                                            else Color.Transparent
                                        )
                                        .testTag("chart_style_bar_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BarChart,
                                        contentDescription = "Bar Chart View",
                                        tint = if (chartStyle == SalesChartStyle.BAR) ForestGreen else SecondaryMuted
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        chartStyle = SalesChartStyle.AREA
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(
                                            if (chartStyle == SalesChartStyle.AREA) SoftSage
                                            else Color.Transparent
                                        )
                                        .testTag("chart_style_area_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ShowChart,
                                        contentDescription = "Area Trend View",
                                        tint = if (chartStyle == SalesChartStyle.AREA) ForestGreen else SecondaryMuted
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    selectedDay?.let { day ->
                        AnimatedContent(targetState = day, label = "selectedDayTooltip") { activeDay ->
                            SelectedDayTooltipCard(
                                day = activeDay,
                                metricMode = metricMode
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    if (summary.total7DayOrders == 0) {
                        Surface(
                            color = WarmOffWhite,
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_sales_empty_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AppleIconBadge(
                                    icon = Icons.Outlined.BarChart,
                                    badgeSize = 44.dp,
                                    iconSize = 22.dp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "No deliveries recorded in the last 7 days",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Once orders are confirmed on ${summary.routeLabel}, daily crate volumes and cash sales will appear here automatically.",
                                    fontSize = 12.sp,
                                    color = SecondaryMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        SevenDayCartesianChart(
                            days = summary.days,
                            selectedIndex = safeSelectedIndex,
                            chartStyle = chartStyle,
                            metricMode = metricMode,
                            onSelectDay = { idx ->
                                AppSoundEffectManager.playClick()
                                selectedDayIndex = idx
                            }
                        )
                    }
                }
            }

            // 4. Day-by-Day Breakdown Section Header
            item {
                Text(
                    text = "Day-by-Day Route Breakdown",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // 5. Synchronized 7-Day Breakdown List (ordered Today -> 6 days ago)
            val reversedDays = summary.days.asReversed()
            itemsIndexed(reversedDays, key = { _, item -> item.dateKey }) { revIdx, day ->
                val originalIndex = summary.days.size - 1 - revIdx
                val isSelected = originalIndex == safeSelectedIndex
                DailySalesBreakdownRow(
                    day = day,
                    isSelected = isSelected,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedDayIndex = originalIndex
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showRoutePdfExportDialog) {
        CashAndRoutePdfExportDialog(
            viewModel = viewModel,
            initialScope = CashAndRouteReportScope.LAST_7_DAYS,
            initialRouteFilter = if (isAdminView) selectedAdminRoute else effectiveUser.route,
            onDismiss = { showRoutePdfExportDialog = false }
        )
    }
}

@Composable
private fun SalesKpiTile(
    label: String,
    value: String,
    subValue: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    AppleCard(
        modifier = modifier,
        contentPadding = 12.dp
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = SecondaryMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = KpiNumberMediumStyle.copy(fontSize = 16.sp),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subValue,
            fontSize = 10.5.sp,
            color = SecondaryMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SelectedDayTooltipCard(
    day: DailyRouteSalesPoint,
    metricMode: SalesMetricMode
) {
    Surface(
        color = ForestGreen,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_sales_selected_tooltip")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${day.shortDayLabel} • ${day.dateBadge}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PureWhite
                )
                Surface(
                    color = PureWhite.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${day.orderCount} Orders • ${day.shopsServedCount} Shops",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = if (metricMode == SalesMetricMode.VOLUME_CRATES) {
                            "${formatCrates(day.crateEquivalentVolume)} Crates (${day.totalUnits} units)"
                        } else {
                            "₹${String.format(Locale.getDefault(), "%,.0f", day.totalRevenue)}"
                        },
                        style = TabularAmountStyle.copy(fontSize = 17.sp),
                        color = LightSoftSage
                    )
                    Text(
                        text = if (metricMode == SalesMetricMode.VOLUME_CRATES) {
                            "Sales: ₹${String.format(Locale.getDefault(), "%,.0f", day.totalRevenue)} • Cash: ₹${String.format(Locale.getDefault(), "%,.0f", day.cashCollected)}"
                        } else {
                            "Volume: ${formatCrates(day.crateEquivalentVolume)} Crates (${day.totalUnits} units)"
                        },
                        fontSize = 11.sp,
                        color = PureWhite.copy(alpha = 0.85f)
                    )
                }

                day.topProductName?.let { topSku ->
                    Text(
                        text = "Top: ${topSku.removePrefix("Arokya ").removePrefix("Hatsun ")}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = PureWhite.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SevenDayCartesianChart(
    days: List<DailyRouteSalesPoint>,
    selectedIndex: Int,
    chartStyle: SalesChartStyle,
    metricMode: SalesMetricMode,
    onSelectDay: (Int) -> Unit
) {
    val values = remember(days, metricMode) {
        days.map { day ->
            if (metricMode == SalesMetricMode.VOLUME_CRATES) {
                day.crateEquivalentVolume.toFloat()
            } else {
                day.totalRevenue.toFloat()
            }
        }
    }

    val rawMax = values.maxOrNull() ?: 1f
    val niceMax = remember(rawMax) {
        if (rawMax <= 0f) 10f
        else {
            val step = when {
                rawMax <= 10f -> 2f
                rawMax <= 50f -> 10f
                rawMax <= 200f -> 50f
                rawMax <= 1000f -> 200f
                rawMax <= 5000f -> 1000f
                else -> 5000f
            }
            max(step, ceil(rawMax / step) * step)
        }
    }

    val progress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "sevenDayChartReveal"
    )

    val primaryColor = if (metricMode == SalesMetricMode.VOLUME_CRATES) ForestGreenLight else ForestGreen
    val highlightColor = if (metricMode == SalesMetricMode.VOLUME_CRATES) ForestGreen else ForestGreenDark
    val yTicks = listOf(niceMax, niceMax * 0.66f, niceMax * 0.33f, 0f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Y-Axis Scale Labels
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .height(180.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                yTicks.forEach { tick ->
                    Text(
                        text = if (metricMode == SalesMetricMode.VOLUME_CRATES) {
                            "${tick.toInt()}"
                        } else {
                            formatShortAxisInr(tick.toDouble())
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = SecondaryMuted,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Dynamic Responsive Canvas Plot Area
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(180.dp)
                    .pointerInput(days.size) {
                        detectTapGestures { offset ->
                            if (days.isNotEmpty() && size.width > 0) {
                                val slotWidth = size.width.toFloat() / days.size
                                val tappedIdx = (offset.x / slotWidth).toInt().coerceIn(0, days.size - 1)
                                onSelectDay(tappedIdx)
                            }
                        }
                    }
                    .semantics {
                        contentDescription = "7-day daily distribution chart with ${days.size} days"
                    }
                    .testTag("daily_sales_canvas_chart")
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f || values.isEmpty()) return@Canvas

                val topPad = 10.dp.toPx()
                val bottomPad = 6.dp.toPx()
                val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)
                val baselineY = topPad + plotH

                // Dashed horizontal CartesianGrid lines
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                for (i in 0..3) {
                    val y = topPad + (plotH * i / 3f)
                    drawLine(
                        color = HairlineBorder,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (i == 3) null else dashEffect
                    )
                }

                val slotW = w / values.size
                val coords = values.mapIndexed { idx, value ->
                    val ratio = (value / niceMax).coerceIn(0f, 1f) * progress
                    val cx = slotW * idx + slotW / 2f
                    val cy = baselineY - (plotH * ratio)
                    Offset(cx, cy)
                }

                // Active day subtle column highlight band
                if (selectedIndex in values.indices) {
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.08f),
                        topLeft = Offset(slotW * selectedIndex + 2.dp.toPx(), topPad),
                        size = Size((slotW - 4.dp.toPx()).coerceAtLeast(4f), plotH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                }

                if (chartStyle == SalesChartStyle.BAR) {
                    val barW = (slotW * 0.56f).coerceIn(10.dp.toPx(), 34.dp.toPx())
                    coords.forEachIndexed { idx, pt ->
                        val isSel = idx == selectedIndex
                        val barHeight = (baselineY - pt.y).coerceAtLeast(if (values[idx] > 0f) 4.dp.toPx() else 2.dp.toPx())
                        val topY = baselineY - barHeight
                        val brush = Brush.verticalGradient(
                            colors = if (isSel) {
                                listOf(highlightColor, primaryColor)
                            } else {
                                listOf(primaryColor.copy(alpha = 0.85f), primaryColor.copy(alpha = 0.45f))
                            },
                            startY = topY,
                            endY = baselineY
                        )
                        drawRoundRect(
                            brush = brush,
                            topLeft = Offset(pt.x - barW / 2f, topY),
                            size = Size(barW, barHeight),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                    }
                } else {
                    if (coords.size >= 2) {
                        val areaPath = Path().apply {
                            moveTo(coords.first().x, baselineY)
                            lineTo(coords.first().x, coords.first().y)
                            for (i in 0 until coords.size - 1) {
                                val curr = coords[i]
                                val next = coords[i + 1]
                                val midX = (curr.x + next.x) / 2f
                                cubicTo(midX, curr.y, midX, next.y, next.x, next.y)
                            }
                            lineTo(coords.last().x, baselineY)
                            close()
                        }
                        drawPath(
                            path = areaPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.34f),
                                    primaryColor.copy(alpha = 0.02f)
                                ),
                                startY = topPad,
                                endY = baselineY
                            )
                        )

                        val strokePath = Path().apply {
                            moveTo(coords.first().x, coords.first().y)
                            for (i in 0 until coords.size - 1) {
                                val curr = coords[i]
                                val next = coords[i + 1]
                                val midX = (curr.x + next.x) / 2f
                                cubicTo(midX, curr.y, midX, next.y, next.x, next.y)
                            }
                        }
                        drawPath(
                            path = strokePath,
                            color = primaryColor,
                            style = Stroke(
                                width = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    coords.forEachIndexed { idx, pt ->
                        val isSel = idx == selectedIndex
                        drawCircle(
                            color = PureWhite,
                            radius = if (isSel) 7.dp.toPx() else 4.5.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = if (isSel) highlightColor else primaryColor,
                            radius = if (isSel) 4.8.dp.toPx() else 3.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Interactive X-Axis Day Labels (48dp touch targets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            days.forEachIndexed { idx, day ->
                val isSelected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) SoftSage else Color.Transparent)
                        .clickable { onSelectDay(idx) }
                        .testTag("chart_day_label_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = day.shortDayLabel,
                            fontSize = 10.5.sp,
                            fontWeight = if (isSelected || day.isToday) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) ForestGreen else PrimaryInk,
                            maxLines = 1
                        )
                        Text(
                            text = day.dateBadge.substringBefore(" "),
                            fontSize = 9.5.sp,
                            color = SecondaryMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailySalesBreakdownRow(
    day: DailyRouteSalesPoint,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    AppleCard(
        containerColor = if (isSelected) SoftSage.copy(alpha = 0.55f) else PureWhite,
        borderColor = if (isSelected) ForestGreen else HairlineBorder,
        contentPadding = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("daily_sales_row_${day.dateKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (day.isToday) ForestGreen
                            else if (day.orderCount > 0) SoftSage
                            else WarmOffWhite
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = day.shortDayLabel.take(3),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (day.isToday) PureWhite else if (day.orderCount > 0) ForestGreen else SecondaryMuted
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = day.dateBadge,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        if (day.isToday) {
                            Spacer(modifier = Modifier.width(6.dp))
                            AppleStatusPill(
                                text = "TODAY",
                                containerColor = SoftSage,
                                contentColor = ForestGreen
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                            contentDescription = null,
                            tint = SecondaryMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${day.orderCount} bills",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Outlined.Storefront,
                            contentDescription = null,
                            tint = SecondaryMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${day.shopsServedCount} shops",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${formatCrates(day.crateEquivalentVolume)} Crates",
                    style = TabularAmountStyle.copy(fontSize = 14.sp),
                    color = if (day.crateEquivalentVolume > 0.0) ForestGreen else SecondaryMuted
                )
                Text(
                    text = "₹${String.format(Locale.getDefault(), "%,.0f", day.totalRevenue)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (day.totalRevenue > 0.0) PrimaryInk else SecondaryMuted
                )
            }
        }
    }
}

private fun formatCrates(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(Locale.getDefault(), "%.1f", value)
    }
}

private fun formatCompactInr(amount: Double): String {
    return when {
        amount >= 100_000.0 -> String.format(Locale.getDefault(), "%.1fL", amount / 100_000.0)
        amount >= 10_000.0 -> String.format(Locale.getDefault(), "%.1fK", amount / 1_000.0)
        else -> String.format(Locale.getDefault(), "%,.0f", amount)
    }
}

private fun formatShortAxisInr(amount: Double): String {
    return when {
        amount >= 100_000.0 -> "${String.format(Locale.getDefault(), "%.0f", amount / 100_000.0)}L"
        amount >= 1_000.0 -> "${String.format(Locale.getDefault(), "%.0f", amount / 1_000.0)}k"
        else -> "${amount.toInt()}"
    }
}
