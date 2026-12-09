package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.ForestGreenLight
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SegmentedTrack
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.VjCyanAccent
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * High-fidelity graphical interface for Order Enquiry.
 * Provides interactive graphical charts (Revenue bar chart, Product demand distribution,
 * Margin ratio gauge), order search, and an interactive order inspection dossier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GraphicalOrderEnquiryView(
    orders: List<OrderEntity>,
    shops: List<ShopEntity>,
    products: List<ProductEntity>,
    viewModel: AgencyViewModel,
    onRequestReplacement: (OrderEntity) -> Unit,
    onNavigateToMapsTracker: () -> Unit
) {
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterChip by remember { mutableStateOf("All") } // All, Today, High Value (>₹2k), Highest Margin
    var selectedBarIndex by remember { mutableIntStateOf(-1) }
    var expandedOrderId by remember { mutableStateOf<String?>(null) }
    var inspectedOrderItems by remember { mutableStateOf<Map<String, List<OrderItemEntity>>>(emptyMap()) }
    var activeChartMode by remember { mutableIntStateOf(0) } // 0 = Revenue Trend, 1 = Category Distribution

    // Filtered orders calculation
    val filteredOrders = remember(orders, searchQuery, selectedFilterChip, selectedBarIndex) {
        val query = searchQuery.trim().lowercase(Locale.getDefault())
        val todayStr = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())

        orders.filter { order ->
            val matchesQuery = query.isEmpty() ||
                order.id.lowercase(Locale.getDefault()).contains(query) ||
                order.shopName.lowercase(Locale.getDefault()).contains(query) ||
                order.staffName.lowercase(Locale.getDefault()).contains(query)

            val matchesChip = when (selectedFilterChip) {
                "Today" -> order.id.contains(todayStr)
                "High Value (>₹2k)" -> order.totalAmount >= 2000.0
                "Highest Margin" -> order.totalRetailerMargin >= 100.0
                else -> true
            }

            matchesQuery && matchesChip
        }
    }

    // Load items when expanding an order
    LaunchedEffect(expandedOrderId) {
        expandedOrderId?.let { id ->
            if (!inspectedOrderItems.containsKey(id)) {
                val items = viewModel.getOrderItems(id)
                inspectedOrderItems = inspectedOrderItems + (id to items)
            }
        }
    }

    // High-level aggregates
    val totalRevenue = filteredOrders.sumOf { it.totalAmount }
    val totalRetailerMargin = filteredOrders.sumOf { it.totalRetailerMargin }
    val averageOrderValue = if (filteredOrders.isNotEmpty()) totalRevenue / filteredOrders.size else 0.0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // GRAPHICAL ENQUIRY SEARCH & HERO BANNER
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ForestGreen),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enquiry_hero_card")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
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
                                icon = Icons.Outlined.BarChart,
                                containerColor = ForestGreenDark,
                                iconTint = PureWhite,
                                badgeSize = 40.dp,
                                iconSize = 20.dp,
                                cornerRadius = 12.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Order Enquiry & Visual Analytics",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Search, track delivery lifecycle, and inspect bills",
                                    fontSize = 11.5.sp,
                                    color = PureWhite.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Surface(
                            color = ForestGreenDark,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.2f))
                        ) {
                            Text(
                                text = "${filteredOrders.size} / ${orders.size}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Instant Search Box
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search Order ID, Retailer, or Staff...",
                                color = SecondaryMuted,
                                fontSize = 12.5.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search",
                                tint = SecondaryMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear",
                                        tint = SecondaryMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { AppSoundEffectManager.playClick() }),
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enquiry_search_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Quick Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All", "Today", "High Value (>₹2k)", "Highest Margin").forEach { filter ->
                            val isSelected = selectedFilterChip == filter
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedFilterChip = filter
                                },
                                label = {
                                    Text(
                                        text = filter,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PureWhite,
                                    selectedLabelColor = ForestGreen,
                                    containerColor = ForestGreenDark,
                                    labelColor = PureWhite
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = PureWhite.copy(alpha = 0.25f),
                                    selectedBorderColor = PureWhite
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        }

        // GRAPHICAL VISUALIZATION CARD (CANVAS CHARTS)
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enquiry_chart_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activeChartMode == 0) "Order Revenue & Volume Graph" else "Dairy Category Distribution",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Interactive visual metrics for VJ Agency distribution",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Chart Switcher Tabs
                    Surface(
                        color = SegmentedTrack,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            IconButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    activeChartMode = 0
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BarChart,
                                    contentDescription = "Bar Chart",
                                    tint = if (activeChartMode == 0) ForestGreen else SecondaryMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    activeChartMode = 1
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PieChart,
                                    contentDescription = "Category Donut Chart",
                                    tint = if (activeChartMode == 1) ForestGreen else SecondaryMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (activeChartMode == 0) {
                    OrderRevenueBarChart(
                        orders = filteredOrders.take(8),
                        selectedIndex = selectedBarIndex,
                        onBarSelected = { idx ->
                            AppSoundEffectManager.playClick()
                            selectedBarIndex = if (selectedBarIndex == idx) -1 else idx
                        }
                    )
                } else {
                    ArokyaCategoryDonutChart(products = products)
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                // Summary KPI Badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Total Collections", fontSize = 10.5.sp, color = SecondaryMuted)
                        Text(
                            text = "₹${String.format(Locale.US, "%,.2f", totalRevenue)}",
                            style = TabularAmountStyle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = ForestGreen
                        )
                    }
                    Column {
                        Text("Retailer Margins", fontSize = 10.5.sp, color = SecondaryMuted)
                        Text(
                            text = "₹${String.format(Locale.US, "%,.2f", totalRetailerMargin)}",
                            style = TabularAmountStyle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = AlertAmber
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Avg Order Size", fontSize = 10.5.sp, color = SecondaryMuted)
                        Text(
                            text = "₹${String.format(Locale.US, "%,.2f", averageOrderValue)}",
                            style = TabularAmountStyle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                    }
                }
            }
        }

        // ENQUIRY RESULTS LIST HEADER
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Enquiry Results (${filteredOrders.size} Orders)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )

                if (searchQuery.isNotEmpty() || selectedFilterChip != "All") {
                    TextButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            searchQuery = ""
                            selectedFilterChip = "All"
                            selectedBarIndex = -1
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Clear filters",
                            fontSize = 12.sp,
                            color = ForestGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // EMPTY RESULTS STATE
        if (filteredOrders.isEmpty()) {
            item {
                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.Search,
                            containerColor = SoftSage,
                            iconTint = ForestGreen,
                            badgeSize = 48.dp,
                            iconSize = 24.dp,
                            cornerRadius = 14.dp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No orders found matching enquiry",
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            fontSize = 14.5.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Try adjusting your search query or filter chips.",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }
                }
            }
        }

        // ORDER ENQUIRY DOSSIER CARDS
        items(filteredOrders, key = { it.id }) { order ->
            val isExpanded = expandedOrderId == order.id
            val itemsForOrder = inspectedOrderItems[order.id] ?: emptyList()
            val associatedShop = shops.firstOrNull { it.id == order.shopId }

            AppleCard(
                borderColor = if (isExpanded) ForestGreen else HairlineBorder,
                contentPadding = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("order_enquiry_card_${order.id}")
            ) {
                // Top Bar: Order ID + Status Badge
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
                            icon = Icons.Outlined.LocalDrink,
                            containerColor = SoftSage,
                            iconTint = ForestGreen,
                            badgeSize = 36.dp,
                            iconSize = 18.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = order.id,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val orderDateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
                            Text(
                                text = orderDateFormatter.format(Date(order.createdAt)),
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    AppleStatusPill(
                        text = "LOCKED & DELIVERED",
                        containerColor = SoftSage,
                        contentColor = ForestGreen,
                        icon = Icons.Outlined.CheckCircle
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Retailer & Delivery Executive Info
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = order.shopName,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = PrimaryInk
                        )
                        associatedShop?.let { shp ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = SecondaryMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${shp.address} • Beat: ${shp.route}",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = ForestGreen,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Delivered by: ${order.staffName}",
                                fontSize = 11.sp,
                                color = ForestGreen,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "₹${String.format(Locale.US, "%,.2f", order.totalAmount)}",
                            style = TabularAmountStyle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp,
                            color = ForestGreen
                        )
                        Text(
                            text = "+₹${String.format(Locale.US, "%.2f", order.totalRetailerMargin)} margin",
                            style = TabularAmountStyle,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = AlertAmber
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // GRAPHICAL LIFECYCLE STEPPER
                GraphicalLifecycleStepper(
                    timestamp = order.createdAt,
                    cashCollected = order.totalAmount
                )

                // EXPANDABLE ITEM DETAILS
                AnimatedVisibility(visible = isExpanded) {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        HorizontalDivider(color = HairlineBorder)
                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Itemized Dairy Bill Breakdown",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = PrimaryInk
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        if (itemsForOrder.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ForestGreen
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Fetching invoice line items...", fontSize = 11.5.sp, color = SecondaryMuted)
                            }
                        } else {
                            itemsForOrder.forEach { itm ->
                                Surface(
                                    color = WarmOffWhite,
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${itm.quantity}x ${itm.productName}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PrimaryInk
                                            )
                                            Text(
                                                text = "Rate: ₹${itm.sellingPrice} | MRP: ₹${itm.mrp} (${itm.unit})",
                                                fontSize = 10.5.sp,
                                                color = SecondaryMuted
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "₹${String.format(Locale.US, "%.2f", itm.lineTotal)}",
                                                style = TabularAmountStyle,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = ForestGreen
                                            )
                                            Text(
                                                text = "+₹${String.format(Locale.US, "%.2f", itm.lineRetailerMargin)} margin",
                                                style = TabularAmountStyle,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AlertAmber
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // QUICK ENQUIRY ACTIONS
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Call Shop
                            associatedShop?.phone?.takeIf { it.isNotBlank() }?.let { phone ->
                                OutlinedButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                                        context.startActivity(intent)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Phone,
                                        contentDescription = null,
                                        tint = ForestGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Call Shop",
                                        fontSize = 11.sp,
                                        color = ForestGreen,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // Resend WhatsApp
                            Button(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    viewModel.resendOrderWhatsApp(order, context)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreen,
                                    contentColor = PureWhite
                                ),
                                shape = RoundedCornerShape(12.dp),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "WhatsApp",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            // Cold chain replacement
                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    onRequestReplacement(order)
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1.05f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "Cold Return",
                                    fontSize = 11.sp,
                                    color = AlertAmber,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Expand / Collapse Enquiry Dossier Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            AppSoundEffectManager.playClick()
                            expandedOrderId = if (isExpanded) null else order.id
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isExpanded) "Hide Bill Dossier" else "Enquire Order Details & Breakdown",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Custom Canvas Bar Chart for Order Revenue Trends.
 */
@Composable
fun OrderRevenueBarChart(
    orders: List<OrderEntity>,
    selectedIndex: Int,
    onBarSelected: (Int) -> Unit
) {
    if (orders.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("No order transactions available to plot", fontSize = 12.sp, color = SecondaryMuted)
        }
        return
    }

    val maxAmount = orders.maxOfOrNull { it.totalAmount }?.coerceAtLeast(500.0) ?: 500.0

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .pointerInput(orders) {
                    detectTapGestures { offset ->
                        val barWidthWithSpacing = size.width / orders.size
                        val clickedIndex = (offset.x / barWidthWithSpacing).toInt().coerceIn(0, orders.size - 1)
                        onBarSelected(clickedIndex)
                    }
                }
        ) {
            val canvasWidth = size.width
            val canvasHeight = size.height - 20.dp.toPx()
            val barCount = orders.size
            val barSpacing = 10.dp.toPx()
            val totalSpacing = barSpacing * (barCount + 1)
            val barWidth = ((canvasWidth - totalSpacing) / barCount).coerceAtLeast(16.dp.toPx())

            // Draw grid lines
            val gridSteps = 3
            for (i in 0..gridSteps) {
                val y = canvasHeight - (canvasHeight / gridSteps) * i
                drawLine(
                    color = HairlineBorder,
                    start = Offset(0f, y),
                    end = Offset(canvasWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Draw Bars
            orders.forEachIndexed { index, order ->
                val x = barSpacing + index * (barWidth + barSpacing)
                val barHeightRatio = (order.totalAmount / maxAmount).toFloat().coerceIn(0.05f, 1f)
                val barHeight = canvasHeight * barHeightRatio
                val y = canvasHeight - barHeight

                val isSelected = selectedIndex == index
                val barColors = if (isSelected) {
                    listOf(AlertAmber, AlertAmberBg)
                } else {
                    listOf(ForestGreen, ForestGreenLight)
                }

                drawRoundRect(
                    brush = Brush.verticalGradient(barColors),
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )

                // Draw indicator dot on top of bar
                drawCircle(
                    color = if (isSelected) AlertAmber else PureWhite,
                    radius = 2.5.dp.toPx(),
                    center = Offset(x + barWidth / 2f, y + 4.dp.toPx())
                )
            }
        }

        // Labels under bars
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            orders.forEachIndexed { idx, order ->
                val label = order.id.takeLast(4)
                Text(
                    text = "#$label",
                    fontSize = 9.5.sp,
                    fontWeight = if (selectedIndex == idx) FontWeight.Bold else FontWeight.Normal,
                    color = if (selectedIndex == idx) ForestGreen else SecondaryMuted
                )
            }
        }
    }
}

/**
 * Custom Canvas Donut Chart for Arokya Product Categories.
 */
@Composable
fun ArokyaCategoryDonutChart(products: List<ProductEntity>) {
    val categoriesWithStock = remember(products) {
        products.groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.stockQty } }
            .filter { it.value > 0 }
    }

    val totalCrates = categoriesWithStock.values.sum().coerceAtLeast(1)

    val categoryColors = listOf(
        ForestGreen,
        ForestGreenLight,
        AlertAmber,
        VjCyanAccent,
        ForestGreenDark,
        SecondaryMuted
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Donut Canvas
        Box(
            modifier = Modifier
                .size(110.dp)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                var startAngle = -90f
                val strokeWidth = 14.dp.toPx()

                categoriesWithStock.entries.forEachIndexed { index, entry ->
                    val sweepAngle = (entry.value.toFloat() / totalCrates) * 360f
                    val color = categoryColors[index % categoryColors.size]

                    drawArc(
                        color = color,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle - 2f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    startAngle += sweepAngle
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$totalCrates",
                    style = TabularAmountStyle,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Crates",
                    fontSize = 9.5.sp,
                    color = SecondaryMuted
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Donut Legend
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            categoriesWithStock.entries.forEachIndexed { index, entry ->
                val color = categoryColors[index % categoryColors.size]
                val percent = ((entry.value.toFloat() / totalCrates) * 100).toInt()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = color, modifier = Modifier.size(8.dp)) {}
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = entry.key.replace("Arokya ", ""),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = PrimaryInk
                        )
                    }
                    Text(
                        text = "${entry.value} crt ($percent%)",
                        style = TabularAmountStyle,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SecondaryMuted
                    )
                }
            }
        }
    }
}

/**
 * Visual Lifecycle Stepper showing the verified states of an authorized order.
 */
@Composable
fun GraphicalLifecycleStepper(
    timestamp: Long,
    cashCollected: Double
) {
    Surface(
        color = WarmOffWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepItem(icon = Icons.Outlined.Inventory2, label = "Logged", isDone = true)
            Text("›", fontSize = 12.sp, color = SecondaryMuted)
            StepItem(icon = Icons.Outlined.AcUnit, label = "Offloaded", isDone = true)
            Text("›", fontSize = 12.sp, color = SecondaryMuted)
            StepItem(icon = Icons.Outlined.Payments, label = "Paid", isDone = true)
            Text("›", fontSize = 12.sp, color = SecondaryMuted)
            StepItem(icon = Icons.Outlined.Lock, label = "Locked", isDone = true)
        }
    }
}

@Composable
private fun StepItem(icon: ImageVector, label: String, isDone: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isDone) ForestGreen else SecondaryMuted,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isDone) ForestGreen else SecondaryMuted
        )
    }
}
