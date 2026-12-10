package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.example.ui.theme.AgencyInputDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleIconBadge
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenLight
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Dedicated Retailer Enquiry screen that lists retailers and displays their
 * historical order summary using interactive graphical charts (inspired by Recharts and D3 design principles).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetailerEnquiryScreen(
    viewModel: AgencyViewModel,
    modifier: Modifier = Modifier,
    onRequestReplacementForOrder: (OrderEntity) -> Unit = {}
) {
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val shortDateFormat = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }

    var selectedShopId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedBeatFilter by remember { mutableStateOf("All") }
    var selectedChartIndex by remember { mutableIntStateOf(0) } // 0 = Revenue Bar, 1 = Revenue Line Trend, 2 = Retailer Margin
    var selectedOrderForDetails by remember { mutableStateOf<OrderEntity?>(null) }
    var orderDetailsItems by remember { mutableStateOf<List<OrderItemEntity>>(emptyList()) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val distinctBeats = remember(shops) {
        listOf("All") + shops.map { it.route }.distinct()
    }

    val filteredShops = remember(shops, searchQuery, selectedBeatFilter) {
        shops.filter { shop ->
            val matchesBeat = selectedBeatFilter == "All" || shop.route.equals(selectedBeatFilter, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() ||
                shop.name.contains(searchQuery, ignoreCase = true) ||
                shop.ownerName.contains(searchQuery, ignoreCase = true) ||
                shop.phone.contains(searchQuery, ignoreCase = true) ||
                shop.address.contains(searchQuery, ignoreCase = true) ||
                shop.route.contains(searchQuery, ignoreCase = true)
            matchesBeat && matchesSearch
        }
    }

    val activeShop = remember(selectedShopId, shops) {
        shops.find { it.id == selectedShopId }
    }

    val relevantOrders = remember(selectedShopId, orders) {
        if (selectedShopId != null) {
            orders.filter { it.shopId == selectedShopId }.sortedBy { it.createdAt }
        } else {
            orders.sortedBy { it.createdAt }
        }
    }

    val totalRevenue = remember(relevantOrders) { relevantOrders.sumOf { it.totalAmount } }
    val totalMargin = remember(relevantOrders) { relevantOrders.sumOf { it.totalRetailerMargin } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(com.example.ui.theme.WarmOffWhite)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Banner with Metrics
        item {
            com.example.ui.components.AppleCard(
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
                        com.example.ui.components.AppleIconBadge(
                            icon = Icons.Outlined.Store
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Retailer Enquiry & Analytics",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                color = com.example.ui.theme.PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Arokya & Hatsun performance • Spot cash",
                                fontSize = 12.sp,
                                color = com.example.ui.theme.SecondaryMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    com.example.ui.components.AppleStatusPill(
                        text = "ANALYTICS",
                        containerColor = com.example.ui.theme.SoftSage,
                        contentColor = com.example.ui.theme.ForestGreen,
                        icon = Icons.Outlined.BarChart
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 4 Key KPI Metric Boxes
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricCard(
                        label = "Retailers",
                        value = "${filteredShops.size}",
                        color = com.example.ui.theme.ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "Past Orders",
                        value = "${relevantOrders.size}",
                        color = com.example.ui.theme.PrimaryInk,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "Revenue",
                        value = "₹${String.format(Locale.US, "%.0f", totalRevenue)}",
                        color = com.example.ui.theme.ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "Margin",
                        value = "₹${String.format(Locale.US, "%.0f", totalMargin)}",
                        color = com.example.ui.theme.AlertAmber,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Active Retailer Focus Badge (if filtered to single retailer)
        if (activeShop != null) {
            item {
                com.example.ui.components.AppleCard(
                    containerColor = com.example.ui.theme.SoftSage,
                    borderColor = com.example.ui.theme.ForestGreen,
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
                            com.example.ui.components.AppleIconBadge(
                                icon = Icons.Outlined.ShowChart,
                                containerColor = com.example.ui.theme.PureWhite,
                                iconTint = com.example.ui.theme.ForestGreen,
                                badgeSize = 36.dp,
                                iconSize = 18.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeShop.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = com.example.ui.theme.PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Prop: ${activeShop.ownerName} • ${activeShop.phone} • ${activeShop.route}",
                                    fontSize = 11.5.sp,
                                    color = com.example.ui.theme.SecondaryMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedShopId = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Show All", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = com.example.ui.theme.PureWhite)
                        }
                    }
                }
            }
        }

        // Graphical Order Summary Charts Card
        item {
            com.example.ui.components.AppleCard(
                modifier = Modifier.fillMaxWidth().testTag("retailer_enquiry_chart_card")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (activeShop != null) "Order History: ${activeShop.name}" else "Retailer Historical Order Summary",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = com.example.ui.theme.PrimaryInk
                    )
                    Text(
                        text = "Interactive chart — tap bars to inspect order totals",
                        fontSize = 11.5.sp,
                        color = com.example.ui.theme.SecondaryMuted
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Chart Selector Tabs
                    PrimaryTabRow(
                        selectedTabIndex = selectedChartIndex,
                        containerColor = com.example.ui.theme.WarmOffWhite,
                        contentColor = com.example.ui.theme.ForestGreen,
                        indicator = {
                            androidx.compose.material3.TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(selectedChartIndex, matchContentSize = false),
                                color = com.example.ui.theme.ForestGreen
                            )
                        },
                        divider = { HorizontalDivider(color = com.example.ui.theme.HairlineBorder) },
                        modifier = Modifier
                    ) {
                        Tab(
                            selected = selectedChartIndex == 0,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedChartIndex = 0
                            },
                            selectedContentColor = com.example.ui.theme.ForestGreen,
                            unselectedContentColor = com.example.ui.theme.SecondaryMuted,
                            text = { Text("Bar Chart", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                        )
                        Tab(
                            selected = selectedChartIndex == 1,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedChartIndex = 1
                            },
                            selectedContentColor = com.example.ui.theme.ForestGreen,
                            unselectedContentColor = com.example.ui.theme.SecondaryMuted,
                            text = { Text("Trend Line", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                        )
                        Tab(
                            selected = selectedChartIndex == 2,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedChartIndex = 2
                            },
                            selectedContentColor = com.example.ui.theme.ForestGreen,
                            unselectedContentColor = com.example.ui.theme.SecondaryMuted,
                            text = { Text("Margin Profit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (relevantOrders.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No historical orders found for selected criteria", fontSize = 12.5.sp, color = com.example.ui.theme.SecondaryMuted)
                        }
                    } else {
                        when (selectedChartIndex) {
                            0 -> RechartsStyleBarChart(orders = relevantOrders)
                            1 -> RechartsStyleAreaTrendChart(orders = relevantOrders)
                            2 -> RechartsStyleMarginBarChart(orders = relevantOrders)
                        }
                    }
                }
            }
        }

        // Retailer Directory Filter Bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("enquiry_search_retailer_field"),
                    placeholder = { Text("Search retailer name, owner, phone, beat...", fontSize = 13.sp, color = com.example.ui.theme.SecondaryMuted) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = com.example.ui.theme.SecondaryMuted, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Clear, contentDescription = "Clear", tint = com.example.ui.theme.SecondaryMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    singleLine = true
                )

                // Beat filter chips
                if (distinctBeats.size > 2) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        distinctBeats.forEach { beat ->
                            val isSelected = selectedBeatFilter == beat
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedBeatFilter = beat
                                },
                                label = { Text(if (beat == "All") "All Beats" else beat, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                shape = RoundedCornerShape(999.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = com.example.ui.theme.HairlineBorder,
                                    selectedBorderColor = com.example.ui.theme.ForestGreen
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = com.example.ui.theme.ForestGreen,
                                    selectedLabelColor = com.example.ui.theme.PureWhite,
                                    containerColor = com.example.ui.theme.PureWhite,
                                    labelColor = com.example.ui.theme.PrimaryInk
                                )
                            )
                        }
                    }
                }
            }
        }

        // Section Title
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Retailers Directory (${filteredShops.size})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = com.example.ui.theme.PrimaryInk
                )
                Text(
                    text = "Tap a retailer to inspect",
                    fontSize = 11.5.sp,
                    color = com.example.ui.theme.SecondaryMuted
                )
            }
        }

        // Retailer List Items
        items(filteredShops, key = { it.id }) { shop ->
            val shopOrders = orders.filter { it.shopId == shop.id }
            val shopRevenue = shopOrders.sumOf { it.totalAmount }
            val shopMargin = shopOrders.sumOf { it.totalRetailerMargin }
            val isFocused = selectedShopId == shop.id

            com.example.ui.components.AppleCard(
                containerColor = if (isFocused) com.example.ui.theme.SoftSage else com.example.ui.theme.PureWhite,
                borderColor = if (isFocused) com.example.ui.theme.ForestGreen else com.example.ui.theme.HairlineBorder,
                onClick = {
                    AppSoundEffectManager.playClick()
                    selectedShopId = if (isFocused) null else shop.id
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enquiry_shop_card_${shop.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = shop.name,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = com.example.ui.theme.PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Prop: ${shop.ownerName} • ${shop.phone}",
                            fontSize = 12.sp,
                            color = com.example.ui.theme.SecondaryMuted
                        )
                        Text(
                            text = "Beat: ${shop.route}",
                            fontSize = 11.sp,
                            color = com.example.ui.theme.SecondaryMuted
                        )
                    }

                    com.example.ui.components.AppleStatusPill(
                        text = "${shopOrders.size} Orders",
                        containerColor = if (shopOrders.isNotEmpty()) com.example.ui.theme.SoftSage else com.example.ui.theme.WarmOffWhite,
                        contentColor = if (shopOrders.isNotEmpty()) com.example.ui.theme.ForestGreen else com.example.ui.theme.SecondaryMuted
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = com.example.ui.theme.HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Billed: ₹${String.format(Locale.US, "%,.2f", shopRevenue)}",
                            style = com.example.ui.theme.TabularAmountStyle,
                            fontSize = 14.sp,
                            color = com.example.ui.theme.PrimaryInk
                        )
                        Text(
                            text = "Margin: ₹${String.format(Locale.US, "%,.2f", shopMargin)}",
                            fontSize = 11.5.sp,
                            color = com.example.ui.theme.AlertAmber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            selectedShopId = if (isFocused) null else shop.id
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFocused) com.example.ui.theme.ForestGreenDark else com.example.ui.theme.ForestGreen
                        ),
                        shape = RoundedCornerShape(10.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = if (isFocused) Icons.Outlined.CheckCircle else Icons.Outlined.BarChart,
                            contentDescription = null,
                            tint = com.example.ui.theme.PureWhite,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isFocused) "Viewing" else "Graph Summary",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = com.example.ui.theme.PureWhite
                        )
                    }
                }
            }
        }
    }

    // Bill Dialog
    selectedOrderForDetails?.let { order ->
        InvoiceDetailsDialog(
            order = order,
            items = orderDetailsItems,
            onDismiss = { selectedOrderForDetails = null },
            onSendWhatsApp = {
                viewModel.resendOrderWhatsApp(order, context)
                selectedOrderForDetails = null
            },
            onSendBusinessWhatsApp = {
                viewModel.resendOrderWhatsApp(order, context, sendToBusinessHq = true)
                selectedOrderForDetails = null
            }
        )
    }
}

@Composable
private fun MetricCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = WarmOffWhite,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, fontSize = 10.sp, color = SecondaryMuted, fontWeight = FontWeight.Medium, maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, style = TabularAmountStyle, fontSize = 13.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Interactive Bar Chart (Calm Dairy palette)
 */
@Composable
private fun RechartsStyleBarChart(orders: List<OrderEntity>) {
    var touchedIndex by remember { mutableStateOf<Int?>(null) }
    val maxAmount = remember(orders) { max(orders.maxOfOrNull { it.totalAmount } ?: 1.0, 100.0) }
    val displayOrders = remember(orders) { orders.takeLast(10) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(WarmOffWhite, RoundedCornerShape(12.dp))
                .padding(10.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(displayOrders) {
                        detectTapGestures { offset ->
                            val slotWidth = size.width / displayOrders.size
                            val tappedIdx = (offset.x / slotWidth).toInt().coerceIn(0, displayOrders.size - 1)
                            touchedIndex = tappedIdx
                            AppSoundEffectManager.playClick()
                        }
                    }
            ) {
                val canvasWidth = size.width
                val canvasHeight = size.height - 24.dp.toPx()
                val bottomY = canvasHeight
                val barCount = displayOrders.size
                val slotWidth = canvasWidth / barCount
                val barWidth = (slotWidth * 0.6f).coerceAtLeast(10f)

                for (i in 1..3) {
                    val y = bottomY * (i / 4f)
                    drawLine(
                        color = HairlineBorder,
                        start = Offset(0f, y),
                        end = Offset(canvasWidth, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                drawLine(
                    color = SecondaryMuted.copy(alpha = 0.45f),
                    start = Offset(0f, bottomY),
                    end = Offset(canvasWidth, bottomY),
                    strokeWidth = 1.5.dp.toPx()
                )

                displayOrders.forEachIndexed { index, order ->
                    val fraction = (order.totalAmount / maxAmount).toFloat().coerceIn(0.05f, 1f)
                    val barHeight = canvasHeight * fraction
                    val x = index * slotWidth + (slotWidth - barWidth) / 2f
                    val y = bottomY - barHeight

                    val isSelected = touchedIndex == index
                    val brush = if (isSelected) {
                        Brush.verticalGradient(listOf(AlertAmber, AlertAmber.copy(alpha = 0.8f)))
                    } else {
                        Brush.verticalGradient(listOf(ForestGreenLight, ForestGreen))
                    }

                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        }

        touchedIndex?.let { idx ->
            if (idx in displayOrders.indices) {
                val order = displayOrders[idx]
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val chartShortDateFormat = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
                        Text(
                            text = "${order.shopName} • ${chartShortDateFormat.format(Date(order.createdAt))}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Text(
                            text = "₹${String.format(Locale.US, "%.0f", order.totalAmount)} | Margin ₹${String.format(Locale.US, "%.0f", order.totalRetailerMargin)}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Area & Line Trend Chart (Calm Dairy palette)
 */
@Composable
private fun RechartsStyleAreaTrendChart(orders: List<OrderEntity>) {
    val displayOrders = remember(orders) { orders.takeLast(12) }
    val maxAmount = remember(displayOrders) { max(displayOrders.maxOfOrNull { it.totalAmount } ?: 1.0, 100.0) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(WarmOffWhite, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height - 20.dp.toPx()
            val bottomY = canvasHeight

            for (i in 1..3) {
                val y = bottomY * (i / 4f)
                drawLine(
                    color = HairlineBorder,
                    start = Offset(0f, y),
                    end = Offset(canvasWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (displayOrders.size < 2) {
                drawLine(
                    color = ForestGreen,
                    start = Offset(0f, bottomY / 2f),
                    end = Offset(canvasWidth, bottomY / 2f),
                    strokeWidth = 3.dp.toPx()
                )
                return@Canvas
            }

            val stepX = canvasWidth / (displayOrders.size - 1)
            val points = displayOrders.mapIndexed { index, order ->
                val fraction = (order.totalAmount / maxAmount).toFloat().coerceIn(0.05f, 1f)
                val y = bottomY - (canvasHeight * fraction)
                val x = index * stepX
                Offset(x, y)
            }

            val fillPath = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, bottomY)
                lineTo(points.first().x, bottomY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    listOf(ForestGreen.copy(alpha = 0.28f), Color.Transparent)
                )
            )

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.forEach { lineTo(it.x, it.y) }
            }

            drawPath(
                path = linePath,
                color = ForestGreen,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            points.forEach { pt ->
                drawCircle(color = PureWhite, radius = 5.dp.toPx(), center = pt)
                drawCircle(color = ForestGreen, radius = 3.dp.toPx(), center = pt)
            }
        }
    }
}

/**
 * Retailer Margin Profit Bar Chart (Calm Dairy palette)
 */
@Composable
private fun RechartsStyleMarginBarChart(orders: List<OrderEntity>) {
    val displayOrders = remember(orders) { orders.takeLast(10) }
    val maxMargin = remember(displayOrders) { max(displayOrders.maxOfOrNull { it.totalRetailerMargin } ?: 1.0, 50.0) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(WarmOffWhite, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height - 20.dp.toPx()
            val bottomY = canvasHeight
            val barCount = displayOrders.size
            val slotWidth = canvasWidth / barCount
            val barWidth = (slotWidth * 0.55f).coerceAtLeast(10f)

            for (i in 1..3) {
                val y = bottomY * (i / 4f)
                drawLine(
                    color = HairlineBorder,
                    start = Offset(0f, y),
                    end = Offset(canvasWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            drawLine(
                color = SecondaryMuted.copy(alpha = 0.45f),
                start = Offset(0f, bottomY),
                end = Offset(canvasWidth, bottomY),
                strokeWidth = 1.5.dp.toPx()
            )

            displayOrders.forEachIndexed { index, order ->
                val fraction = (order.totalRetailerMargin / maxMargin).toFloat().coerceIn(0.05f, 1f)
                val barHeight = canvasHeight * fraction
                val x = index * slotWidth + (slotWidth - barWidth) / 2f
                val y = bottomY - barHeight

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(AlertAmber.copy(alpha = 0.85f), AlertAmber)),
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }
    }
}

/**
 * Invoice Details Dialog
 */
@Composable
private fun InvoiceDetailsDialog(
    order: OrderEntity,
    items: List<OrderItemEntity>,
    onDismiss: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onSendBusinessWhatsApp: () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(icon = Icons.Outlined.Receipt, badgeSize = 36.dp, iconSize = 18.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("VJ Agency Authorized Invoice", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = PrimaryInk)
                    Text(order.id, fontSize = 11.5.sp, color = SecondaryMuted)
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                val invoiceDateFormatter = remember { SimpleDateFormat("dd-MM-yyyy, hh:mm a", Locale.getDefault()) }
                Text("Retailer: ${order.shopName}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryInk)
                Text("Date: ${invoiceDateFormatter.format(Date(order.createdAt))}", fontSize = 11.5.sp, color = SecondaryMuted)
                Text("Payment: CASH ONLY (Delivered)", fontSize = 11.5.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = HairlineBorder)

                items.forEach { itm ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${itm.quantity}x ${itm.productName}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = PrimaryInk)
                            Text("Rate: ₹${itm.sellingPrice} | MRP: ₹${itm.mrp}", fontSize = 10.5.sp, color = SecondaryMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("₹${itm.lineTotal}", style = TabularAmountStyle, fontSize = 12.sp, color = PrimaryInk)
                            Text("+₹${itm.lineRetailerMargin} margin", fontSize = 10.5.sp, color = AlertAmber, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = HairlineBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total Amount Paid", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = PrimaryInk)
                    Text("₹${order.totalAmount}", style = TabularAmountStyle, fontSize = 15.sp, color = ForestGreen)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Business WhatsApp: +91 79047 46001",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSendBusinessWhatsApp,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                    border = BorderStroke(1.dp, ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("HQ", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onSendWhatsApp,
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close", color = PrimaryInk)
            }
        }
    )
}
