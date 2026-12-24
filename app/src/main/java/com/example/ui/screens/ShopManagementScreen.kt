package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.components.AddShopDialog
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenLight
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated Retailer Details, Past Order Summary, and Graphical Interface Screen.
 */
@Composable
fun ShopManagementScreen(
    viewModel: AgencyViewModel,
    onShopSelectedForOrder: (() -> Unit)? = null,
    onNavigateToRetailerEnquiry: () -> Unit = {}
) {
    val context = LocalContext.current
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdmin by viewModel.activeAdminSession.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedBeatFilter by remember { mutableStateOf("All Beats") }
    var showRegisterDialog by remember { mutableStateOf(false) }
    var selectedShopForHistory by remember { mutableStateOf<ShopEntity?>(null) }
    var shopToEdit by remember { mutableStateOf<ShopEntity?>(null) }
    var shopToDelete by remember { mutableStateOf<ShopEntity?>(null) }
    var showGraphicalCharts by remember { mutableStateOf(true) }

    val availableRoutes = remember(shops, currentUser) {
        if (currentUser.role == UserRole.STAFF && activeAdmin == null) {
            listOf(currentUser.route)
        } else {
            listOf("All Beats") + shops.map { it.route }.distinct()
        }
    }

    val filteredShops = remember(shops, searchQuery, selectedBeatFilter, currentUser, activeAdmin) {
        val query = searchQuery.trim().lowercase(Locale.getDefault())
        shops.filter { shop ->
            val isNotArchived = !shop.status.equals("ARCHIVED", ignoreCase = true)
            val matchesStaffRoute = if (currentUser.role == UserRole.STAFF && activeAdmin == null) {
                shop.route.trim().equals(currentUser.route.trim(), ignoreCase = true) ||
                        (currentUser.route.contains("Line 1") && shop.route.contains("Line 1")) ||
                        (currentUser.route.contains("Line 2") && shop.route.contains("Line 2")) ||
                        (currentUser.route.contains("Line 3") && shop.route.contains("Line 3")) ||
                        (currentUser.route.contains("Line 4") && shop.route.contains("Line 4"))
            } else {
                true
            }
            val matchesQuery = query.isEmpty() ||
                    shop.name.lowercase(Locale.getDefault()).contains(query) ||
                    shop.phone.contains(query) ||
                    shop.ownerName.lowercase(Locale.getDefault()).contains(query) ||
                    shop.address.lowercase(Locale.getDefault()).contains(query)

            val matchesBeat = selectedBeatFilter == "All Beats" || shop.route.equals(selectedBeatFilter, ignoreCase = true)

            isNotArchived && matchesStaffRoute && matchesQuery && matchesBeat
        }
    }

    val isRouteLockedStaff = currentUser.role == UserRole.STAFF && activeAdmin == null
    val scopedShops = remember(shops, filteredShops, isRouteLockedStaff) {
        if (isRouteLockedStaff) filteredShops else shops
    }
    val scopedShopIds = remember(scopedShops) { scopedShops.map { it.id }.toSet() }
    val scopedOrders = remember(orders, scopedShopIds, isRouteLockedStaff) {
        if (isRouteLockedStaff) orders.filter { it.shopId in scopedShopIds } else orders
    }
    val totalRetailerMarginPaid = scopedOrders.sumOf { it.totalRetailerMargin }
    val totalRetailerPurchases = scopedOrders.sumOf { it.totalAmount }

    Scaffold(
        containerColor = WarmOffWhite,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    showRegisterDialog = true
                },
                containerColor = ForestGreen,
                contentColor = PureWhite,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp),
                modifier = Modifier.testTag("register_shop_fab")
            ) {
                Row(modifier = Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add New Shop")
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Shop", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    ) { padding ->
        val shopColumns = if (com.example.util.LocalAdaptiveLayoutSpec.current.isTablet) 2 else 1
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(WarmOffWhite)
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // HEADER BANNER & AGGREGATES
            item {
                AppleCard(
                    modifier = Modifier.fillMaxWidth().testTag("retailer_header_card")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppleIconBadge(icon = Icons.Outlined.Store)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Retailer Directory",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Past order analytics, margins & profiles",
                                fontSize = 12.sp,
                                color = SecondaryMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                onNavigateToRetailerEnquiry()
                            },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("open_retailer_enquiry_charts_btn")
                        ) {
                            Icon(Icons.Outlined.BarChart, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Charts", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                showRegisterDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("top_add_new_shop_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New Shop", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Active Retailers", fontSize = 11.sp, color = SecondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${scopedShops.size} Shops", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Total Purchases", fontSize = 11.sp, color = SecondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("₹${String.format(Locale.US, "%,.0f", totalRetailerPurchases)}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Margin Delivered", fontSize = 11.sp, color = SecondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("₹${String.format(Locale.US, "%,.0f", totalRetailerMarginPaid)}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AlertAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // GRAPHICAL INTERFACE: RETAILER ORDER SUMMARY & PERFORMANCE BAR CHART
            item {
                AppleCard(
                    modifier = Modifier.fillMaxWidth().testTag("retailer_graphical_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.BarChart, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Order Summary & Volume",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = PrimaryInk
                            )
                        }
                        Text(
                            text = if (showGraphicalCharts) "Hide" else "Show",
                            fontSize = 12.sp,
                            color = ForestGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { showGraphicalCharts = !showGraphicalCharts }
                        )
                    }

                    if (showGraphicalCharts) {
                        Spacer(modifier = Modifier.height(12.dp))
                        RetailerOrderVolumeBarChart(shops = scopedShops, orders = scopedOrders)
                    }
                }
            }

            // SEARCH & BEAT FILTER ROW
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search retailer name, owner, phone, or address...", fontSize = 13.sp, color = SecondaryMuted) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = SecondaryMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        colors = AgencyInputDefaults.inputColors(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shop_search_input")
                    )

                    // Beat Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableRoutes.forEach { route ->
                            val isSelected = selectedBeatFilter == route
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedBeatFilter = route
                                },
                                label = { Text(route, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                shape = RoundedCornerShape(999.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = HairlineBorder,
                                    selectedBorderColor = ForestGreen
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = PureWhite,
                                    containerColor = CardSurface,
                                    labelColor = PrimaryInk
                                )
                            )
                        }
                    }
                }
            }

            // RETAILER DETAILS & PAST ORDER SUMMARY LIST (2 columns on tablets, 1 on phones)
            items(
                items = filteredShops.chunked(shopColumns),
                key = { row -> row.joinToString("_") { it.id } }
            ) { rowShops ->
                com.example.ui.components.AdaptiveChunkedRow(
                    items = rowShops,
                    columns = shopColumns,
                    horizontalSpacing = 12.dp
                ) { shop ->
                    val shopOrders = orders.filter { it.shopId == shop.id }
                    val totalSpent = shopOrders.sumOf { it.totalAmount }
                    val totalMarginEarned = shopOrders.sumOf { it.totalRetailerMargin }

                    AppleCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("retailer_card_${shop.id}")
                    ) {
                        // Shop Name & Beat Tag
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                AppleIconBadge(
                                    icon = Icons.Outlined.Store,
                                    badgeSize = 36.dp,
                                    iconSize = 18.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = shop.name,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = PrimaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Owner: ${shop.ownerName}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SecondaryMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppleStatusPill(
                                    text = shop.route,
                                    containerColor = AlertAmberBg,
                                    contentColor = AlertAmber
                                )

                                if (activeAdmin != null || currentUser.role == UserRole.ADMIN) {
                                    IconButton(
                                        onClick = {
                                            AppSoundEffectManager.playClick()
                                            shopToEdit = shop
                                        },
                                        modifier = Modifier.size(48.dp).testTag("edit_shop_${shop.id}")
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit Retailer Details", tint = ForestGreen, modifier = Modifier.size(18.dp))
                                    }

                                    IconButton(
                                        onClick = {
                                            AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                                            shopToDelete = shop
                                        },
                                        modifier = Modifier.size(48.dp).testTag("delete_shop_${shop.id}")
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete Retailer", tint = CrimsonError, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Phone & Address with Click-to-Dial
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Place, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = shop.address,
                                    fontSize = 12.sp,
                                    color = SecondaryMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (shop.phone.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${shop.phone}"))
                                        context.startActivity(intent)
                                    },
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Phone, contentDescription = "Call", tint = ForestGreen, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(shop.phone, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = HairlineBorder)
                        Spacer(modifier = Modifier.height(10.dp))

                        // PAST ORDER SUMMARY BOX (Graphical Metrics)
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
                                Column {
                                    Text("Past Orders", fontSize = 10.5.sp, color = SecondaryMuted)
                                    Text(
                                        text = "${shopOrders.size} Orders",
                                        style = TabularAmountStyle,
                                        fontSize = 13.sp,
                                        color = PrimaryInk
                                    )
                                }
                                Column {
                                    Text("Total Purchased", fontSize = 10.5.sp, color = SecondaryMuted)
                                    Text(
                                        text = "₹${String.format(Locale.US, "%,.2f", totalSpent)}",
                                        style = TabularAmountStyle,
                                        fontSize = 13.sp,
                                        color = ForestGreen
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Retailer Margin", fontSize = 10.5.sp, color = SecondaryMuted)
                                    Text(
                                        text = "₹${String.format(Locale.US, "%,.2f", totalMarginEarned)}",
                                        style = TabularAmountStyle,
                                        fontSize = 13.sp,
                                        color = AlertAmber
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Status & Past Orders Inspection Button (NO New Order button!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Lock, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Credit: ₹0.00 (Cash Only)",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedShopForHistory = shop
                                },
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("view_past_orders_${shop.id}")
                            ) {
                                Icon(Icons.Outlined.Receipt, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Past Orders (${shopOrders.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (activeAdmin != null || currentUser.role == UserRole.ADMIN) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        shopToEdit = shop
                                    },
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("card_edit_shop_${shop.id}")
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Edit Retailer", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                OutlinedButton(
                                    onClick = {
                                        AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                                        shopToDelete = shop
                                    },
                                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.35f)),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("card_delete_shop_${shop.id}")
                                ) {
                                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Delete Shop", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // RETAILER PAST ORDER HISTORY INSPECTION MODAL
    selectedShopForHistory?.let { shop ->
        val shopOrders = orders.filter { it.shopId == shop.id }
        AlertDialog(
            onDismissRequest = { selectedShopForHistory = null },
            containerColor = CardSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Store, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(shop.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = PrimaryInk)
                        Text("Past Order History & Bill Invoices", fontSize = 12.sp, color = SecondaryMuted)
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (shopOrders.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AppleIconBadge(icon = Icons.Outlined.Receipt, badgeSize = 44.dp, iconSize = 22.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("No past orders recorded yet", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryInk)
                                Text("Orders for this retailer will appear here.", fontSize = 11.sp, color = SecondaryMuted)
                            }
                        }
                    } else {
                        items(shopOrders, key = { it.id }) { ord ->
                            val orderDateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
                            Surface(
                                color = WarmOffWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(ord.id, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = PrimaryInk)
                                        Text(
                                            "₹${String.format(Locale.US, "%,.2f", ord.totalAmount)}",
                                            style = TabularAmountStyle,
                                            fontSize = 13.sp,
                                            color = ForestGreen
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            orderDateFormatter.format(Date(ord.createdAt)),
                                            fontSize = 11.sp,
                                            color = SecondaryMuted
                                        )
                                        Text(
                                            "+₹${String.format(Locale.US, "%.2f", ord.totalRetailerMargin)} margin",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AlertAmber
                                        )
                                    }
                                    Text("Delivered by: ${ord.staffName}", fontSize = 10.5.sp, color = SecondaryMuted)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { selectedShopForHistory = null },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = PureWhite, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    // Register Shop Dialog with Instant Activation, Duplicate Prevention & Gemini AI
    AddShopDialog(
        isOpen = showRegisterDialog,
        initialRoute = currentUser.route,
        availableRoutes = shops.map { it.route }.distinct(),
        existingShops = shops,
        onDismiss = { showRegisterDialog = false },
        onShopRegistered = { name, owner, phone, address, route ->
            viewModel.registerNewShop(name, owner, phone, address, route)
            showRegisterDialog = false
        }
    )

    // Admin Edit Retailer Details Dialog
    shopToEdit?.let { shop ->
        var editName by remember(shop) { mutableStateOf(shop.name) }
        var editOwner by remember(shop) { mutableStateOf(shop.ownerName) }
        var editPhone by remember(shop) { mutableStateOf(shop.phone) }
        var editAddress by remember(shop) { mutableStateOf(shop.address) }
        var editRoute by remember(shop) { mutableStateOf(shop.route) }

        AlertDialog(
            onDismissRequest = { shopToEdit = null },
            containerColor = CardSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Edit, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Modify Retailer Details", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Shop Name *") },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_shop_name_input")
                    )
                    OutlinedTextField(
                        value = editOwner,
                        onValueChange = { editOwner = it },
                        label = { Text("Proprietor / Owner Name *") },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_shop_owner_input")
                    )
                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text("Phone Number *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_shop_phone_input")
                    )
                    OutlinedTextField(
                        value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text("Shop Address") },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_shop_address_input")
                    )
                    OutlinedTextField(
                        value = editRoute,
                        onValueChange = { editRoute = it },
                        label = { Text("Assigned Delivery Route Beat") },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_shop_route_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.updateShopDetails(
                            shopId = shop.id,
                            name = editName,
                            ownerName = editOwner,
                            phone = editPhone,
                            address = editAddress,
                            route = editRoute,
                            onSuccess = { shopToEdit = null }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_edit_shop_btn")
                ) {
                    Text("Save Changes", color = PureWhite, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { shopToEdit = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    // Admin Delete Retailer Confirmation Dialog
    shopToDelete?.let { shop ->
        AlertDialog(
            onDismissRequest = { shopToDelete = null },
            containerColor = CardSurface,
            icon = {
                Icon(Icons.Outlined.Warning, contentDescription = null, tint = CrimsonError, modifier = Modifier.size(32.dp))
            },
            title = {
                Text(
                    text = "Delete Retailer Shop?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = CrimsonError
                )
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete this retailer:",
                        fontSize = 13.sp,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(text = shop.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
                            Text(text = "Owner: ${shop.ownerName} • Phone: ${shop.phone}", fontSize = 11.5.sp, color = SecondaryMuted)
                            Text(text = "Route: ${shop.route}", fontSize = 11.5.sp, color = ForestGreen, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "This shop will be archived and hidden from new-order pickers. Past order bills and ledgers remain intact, and you can restore it anytime.",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.setShopArchived(shop, archived = true)
                        shopToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_delete_shop_btn")
                ) {
                    Text("Archive Retailer", color = PureWhite, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { shopToDelete = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }
}

/**
 * Custom Canvas Bar Chart for Retailer Volume in ShopManagementScreen.
 */
@Composable
private fun RetailerOrderVolumeBarChart(
    shops: List<ShopEntity>,
    orders: List<OrderEntity>
) {
    val shopSpending = remember(shops, orders) {
        shops.map { shop ->
            val total = orders.filter { it.shopId == shop.id }.sumOf { it.totalAmount }
            shop.name.take(8) to total
        }.sortedByDescending { it.second }.take(6)
    }

    val maxSpent = shopSpending.maxOfOrNull { it.second }?.coerceAtLeast(1000.0) ?: 1000.0

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            val canvasWidth = size.width
            val canvasHeight = size.height - 18.dp.toPx()
            val barCount = shopSpending.size.coerceAtLeast(1)
            val barSpacing = 12.dp.toPx()
            val totalSpacing = barSpacing * (barCount + 1)
            val barWidth = ((canvasWidth - totalSpacing) / barCount).coerceAtLeast(16.dp.toPx())

            shopSpending.forEachIndexed { index, pair ->
                val x = barSpacing + index * (barWidth + barSpacing)
                val ratio = (pair.second / maxSpent).toFloat().coerceIn(0.08f, 1f)
                val barHeight = canvasHeight * ratio
                val y = canvasHeight - barHeight

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(ForestGreenLight, ForestGreen)),
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            shopSpending.forEach { pair ->
                Text(
                    text = pair.first,
                    fontSize = 10.sp,
                    color = SecondaryMuted,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
