package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.stock.ProductStockFlowItem
import com.example.data.stock.StockDisplayUnit
import com.example.data.stock.StockFlowSnapshot
import com.example.data.stock.StockMovementEvent
import com.example.data.stock.StockMovementType
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenLight
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.VjCyanAccent
import com.example.ui.theme.WarmOffWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Executive Dashboard component visualizing real-time crate and individual unit
 * stock levels driven by retailer order deductions and supplier inward additions.
 */
@Composable
fun RealTimeStockVisualizerCard(
    snapshot: StockFlowSnapshot,
    categories: List<String>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    onManageCategories: () -> Unit,
    onNavigateToInward: () -> Unit,
    onNavigateToInventory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var displayUnit by remember { mutableStateOf(StockDisplayUnit.CRATES) }
    var selectedProductId by remember { mutableStateOf<String?>(null) }
    var showRecentMovements by remember { mutableStateOf(true) }

    val filteredProducts = remember(snapshot.productFlows, selectedCategory) {
        val list = if (selectedCategory.equals("All", ignoreCase = true)) {
            snapshot.productFlows
        } else {
            snapshot.productFlows.filter { it.matchesCategory(selectedCategory) }
        }
        list.sortedWith(
            compareByDescending<ProductStockFlowItem> { it.inwardAddedCrates + it.orderDeductedCrates }
                .thenBy { it.currentCrates }
                .thenBy { it.name }
        )
    }

    val chartProducts = remember(filteredProducts) {
        filteredProducts.take(6)
    }

    val selectedProduct = remember(filteredProducts, selectedProductId) {
        filteredProducts.firstOrNull { it.productId == selectedProductId } ?: filteredProducts.firstOrNull()
    }

    val filteredMovements = remember(snapshot.recentMovements, filteredProducts, selectedCategory) {
        if (selectedCategory.equals("All", ignoreCase = true)) {
            snapshot.recentMovements
        } else {
            val allowedIds = filteredProducts.map { it.productId }.toSet()
            snapshot.recentMovements.filter { it.productId in allowedIds }
        }
    }

    AppleCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stock_flow_visualizer_card")
    ) {
        // 1. Header Row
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
                    icon = Icons.Outlined.Inventory2,
                    containerColor = SoftSage,
                    iconTint = ForestGreen,
                    badgeSize = 38.dp,
                    iconSize = 20.dp,
                    cornerRadius = 10.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Current Dairy Stock Status",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Real-Time Crate & Unit Flow (Orders vs. Inward)",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                color = SoftSage,
                shape = RoundedCornerShape(999.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (snapshot.isRealtimeActive) ForestGreen else ForestGreenLight)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (snapshot.isRealtimeActive) "LIVE 4°C" else "4°C Cold Chain",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Unit Mode Switcher (Crates vs Individual Units)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = displayUnit == StockDisplayUnit.CRATES,
                onClick = { displayUnit = StockDisplayUnit.CRATES },
                label = {
                    Text(
                        text = "Crates / Trays",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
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
                    selected = displayUnit == StockDisplayUnit.CRATES,
                    borderColor = HairlineBorder,
                    selectedBorderColor = ForestGreen
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("stock_viz_mode_crates")
            )
            FilterChip(
                selected = displayUnit == StockDisplayUnit.UNITS,
                onClick = { displayUnit = StockDisplayUnit.UNITS },
                label = {
                    Text(
                        text = "Individual Units",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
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
                    selected = displayUnit == StockDisplayUnit.UNITS,
                    borderColor = HairlineBorder,
                    selectedBorderColor = ForestGreen
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("stock_viz_mode_units")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. 2x2 Real-Time Crate & Unit Flow KPI Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StockFlowKpiTile(
                title = "Warehouse Cold Store",
                primaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "${snapshot.totalWarehouseCrates} Crates"
                } else {
                    "${formatCount(snapshot.totalWarehouseUnits)} Units"
                },
                secondaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "${formatCount(snapshot.totalWarehouseUnits)} Pouches/Packs"
                } else {
                    "${snapshot.totalWarehouseCrates} Crates On-Hand"
                },
                accentColor = ForestGreen,
                bgColor = WarmOffWhite,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stock_viz_kpi_warehouse")
            )
            StockFlowKpiTile(
                title = "Stock In Transit",
                primaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "${snapshot.totalTransitCrates} Trays"
                } else {
                    "${formatCount(snapshot.totalTransitLooseUnits)} Pcs"
                },
                secondaryValue = "${snapshot.totalTransitCrates}T / ${snapshot.totalTransitLooseUnits}P On Vans",
                accentColor = VjCyanAccent,
                bgColor = WarmOffWhite,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stock_viz_kpi_transit")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StockFlowKpiTile(
                title = "Supplier Inward (+)",
                primaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "+${snapshot.totalInwardAddedCrates} Crates"
                } else {
                    "+${formatCount(snapshot.totalInwardAddedUnits)} Units"
                },
                secondaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "+${formatCount(snapshot.totalInwardAddedUnits)} Units Received"
                } else {
                    "+${snapshot.totalInwardAddedCrates} Crates Received"
                },
                accentColor = ForestGreen,
                bgColor = SoftSage,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stock_viz_kpi_inward")
            )
            StockFlowKpiTile(
                title = "Order Deductions (−)",
                primaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "−${snapshot.totalOrderDeductedCrates} Crates"
                } else {
                    "−${formatCount(snapshot.totalOrderDeductedUnits)} Units"
                },
                secondaryValue = if (displayUnit == StockDisplayUnit.CRATES) {
                    "−${formatCount(snapshot.totalOrderDeductedUnits)} Units Ordered"
                } else {
                    "−${snapshot.totalOrderDeductedCrates} Crates Ordered"
                },
                accentColor = AlertAmber,
                bgColor = AlertAmberBg,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stock_viz_kpi_orders")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Net Flow & Low Stock Alert Strip
        Surface(
            color = WarmOffWhite,
            border = BorderStroke(1.dp, HairlineBorder),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("stock_viz_kpi_net")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val netSign = if (snapshot.netFlowCrates >= 0) "+" else ""
                val netUnitSign = if (snapshot.netFlowUnits >= 0) "+" else ""
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (snapshot.netFlowCrates >= 0) {
                            Icons.AutoMirrored.Outlined.TrendingUp
                        } else {
                            Icons.AutoMirrored.Outlined.TrendingDown
                        },
                        contentDescription = "Net stock flow",
                        tint = if (snapshot.netFlowCrates >= 0) ForestGreen else CrimsonError,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (displayUnit == StockDisplayUnit.CRATES) {
                            "Net Flow: $netSign${snapshot.netFlowCrates} Crates ($netUnitSign${formatCount(snapshot.netFlowUnits)} Units)"
                        } else {
                            "Net Flow: $netUnitSign${formatCount(snapshot.netFlowUnits)} Units ($netSign${snapshot.netFlowCrates} Crates)"
                        },
                        style = TabularAmountStyle,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                AppleStatusPill(
                    text = if (snapshot.lowStockCount > 0) "${snapshot.lowStockCount} Low SKU" else "All Healthy",
                    containerColor = if (snapshot.lowStockCount > 0) CrimsonErrorBg else SoftSage,
                    contentColor = if (snapshot.lowStockCount > 0) CrimsonError else ForestGreen
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 4. Category Filter Chips + Manage Categories
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { cat ->
                    val selected = selectedCategory == cat
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(cat.removePrefix("Arokya "), fontSize = 11.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForestGreen,
                            selectedLabelColor = PureWhite,
                            containerColor = WarmOffWhite,
                            labelColor = PrimaryInk
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = HairlineBorder,
                            selectedBorderColor = ForestGreen
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onManageCategories,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("admin_dashboard_manage_categories_btn")
            ) {
                Text("Manage", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 5. Real-Time Canvas Bar Visualizer
        if (chartProducts.isEmpty()) {
            Surface(
                color = WarmOffWhite,
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Inventory2,
                        contentDescription = null,
                        tint = SecondaryMuted,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "No products match '$selectedCategory'",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SecondaryMuted
                    )
                }
            }
        } else {
            // Legend Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendItem(color = ForestGreen, label = "On-Hand")
                ChartLegendItem(color = ForestGreenLight, label = "+ Inward")
                ChartLegendItem(color = AlertAmber, label = "− Ordered")
                ChartLegendItem(color = CrimsonError, label = "Alert (<${snapshot.thresholdCrates}C)")
            }

            Spacer(modifier = Modifier.height(8.dp))

            StockFlowCanvasChart(
                items = chartProducts,
                displayUnit = displayUnit,
                thresholdCrates = snapshot.thresholdCrates,
                selectedProductId = selectedProduct?.productId
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Interactive SKU Breakdown Rows (Sync with Chart)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chartProducts.forEach { item ->
                    val isSelected = selectedProduct?.productId == item.productId
                    val currentText = if (displayUnit == StockDisplayUnit.CRATES) {
                        "${item.currentCrates} Crates"
                    } else {
                        "${formatCount(item.currentUnits)} Units"
                    }
                    val flowSubtext = if (displayUnit == StockDisplayUnit.CRATES) {
                        "+${item.inwardAddedCrates} In • −${item.orderDeductedCrates} Ord • ${item.unitsPerCrate}/Crate"
                    } else {
                        "+${formatCount(item.inwardAddedUnits)} In • −${formatCount(item.orderDeductedUnits)} Ord • ${item.currentCrates}C"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) SoftSage else PureWhite)
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) ForestGreen else HairlineBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { selectedProductId = item.productId }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("stock_viz_sku_row_${item.productId}"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = flowSubtext,
                                fontSize = 10.5.sp,
                                color = SecondaryMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = currentText,
                                style = TabularAmountStyle,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (item.isLowStock) CrimsonError else ForestGreen
                            )
                            if (item.transitCrates > 0 || item.transitLooseUnits > 0) {
                                Text(
                                    text = "Van: ${item.transitCrates}T/${item.transitLooseUnits}P",
                                    fontSize = 10.sp,
                                    color = VjCyanAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // 6. Selected SKU Waterfall Equation Card
            selectedProduct?.let { prod ->
                Spacer(modifier = Modifier.height(10.dp))
                SelectedSkuFlowDetailCard(
                    item = prod,
                    displayUnit = displayUnit
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 7. Recent Order Deductions & Supplier Inward Additions Feed
        Surface(
            color = WarmOffWhite,
            border = BorderStroke(1.dp, HairlineBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showRecentMovements = !showRecentMovements }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("stock_viz_movements_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.SwapVert,
                            contentDescription = "Stock movement ledger",
                            tint = ForestGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Live Additions & Deductions Ledger (${filteredMovements.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                    }
                    Icon(
                        imageVector = if (showRecentMovements) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showRecentMovements) "Collapse ledger" else "Expand ledger",
                        tint = SecondaryMuted
                    )
                }

                AnimatedVisibility(
                    visible = showRecentMovements,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .testTag("stock_viz_movements_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (filteredMovements.isEmpty()) {
                            Text(
                                text = "No order deductions or supplier inward receipts recorded yet. Movements update live here as staff submit orders or Admin logs inward batches.",
                                fontSize = 11.sp,
                                color = SecondaryMuted,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                        } else {
                            filteredMovements.take(5).forEach { event ->
                                StockMovementLedgerRow(event = event, displayUnit = displayUnit)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 8. Quick Navigation Footer Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onNavigateToInward,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("stock_viz_inward_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.AddBox,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = ForestGreen
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Record Inward", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            }

            Button(
                onClick = onNavigateToInventory,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("stock_viz_inventory_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocalShipping,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Full Inventory", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StockFlowKpiTile(
    title: String,
    primaryValue: String,
    secondaryValue: String,
    accentColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bgColor,
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.semantics(mergeDescendants = true) {}
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = SecondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = primaryValue,
                style = TabularAmountStyle,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = secondaryValue,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = SecondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChartLegendItem(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = PrimaryInk
        )
    }
}

/**
 * Compose Canvas grouped horizontal bar chart showing On-Hand stock, +Inward, and -Orders
 * per Arokya SKU, sized dynamically from DrawScope.size with animated bar transitions.
 */
@Composable
private fun StockFlowCanvasChart(
    items: List<ProductStockFlowItem>,
    displayUnit: StockDisplayUnit,
    thresholdCrates: Int,
    selectedProductId: String?
) {
    val maxScale = remember(items, displayUnit, thresholdCrates) {
        val peakValue = items.maxOfOrNull { item ->
            if (displayUnit == StockDisplayUnit.CRATES) {
                max(item.currentCrates, max(item.inwardAddedCrates, max(item.orderDeductedCrates, thresholdCrates)))
            } else {
                max(
                    item.currentUnits,
                    max(item.inwardAddedUnits, max(item.orderDeductedUnits, thresholdCrates * item.unitsPerCrate))
                )
            }
        } ?: 1
        max(peakValue, 1).toFloat()
    }

    val animatedProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "stockChartSpring"
    )

    val rowHeight = 28.dp
    val totalChartHeight = (rowHeight * items.size) + 8.dp

    Surface(
        color = WarmOffWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left SKU short labels aligned with each row
            Column(
                modifier = Modifier.width(86.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items.forEach { item ->
                    val isSelected = item.productId == selectedProductId
                    Box(
                        modifier = Modifier.height(24.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = item.name.removePrefix("Arokya ").removePrefix("Hatsun "),
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) ForestGreen else PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Dynamic Canvas Drawing Area
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(totalChartHeight - 8.dp)
                    .semantics {
                        contentDescription = "Real-time crate and unit stock flow bar chart for ${items.size} Arokya products"
                    }
                    .testTag("stock_viz_canvas_chart")
            ) {
                val canvasW = size.width
                val canvasH = size.height
                if (canvasW <= 0f || canvasH <= 0f || items.isEmpty()) return@Canvas

                // Subtle vertical grid lines (25%, 50%, 75%)
                val gridColor = HairlineBorder
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    val gx = canvasW * frac
                    drawLine(
                        color = gridColor,
                        start = Offset(gx, 0f),
                        end = Offset(gx, canvasH),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val slotH = canvasH / items.size
                items.forEachIndexed { index, item ->
                    val topY = index * slotH
                    val trackH = (slotH * 0.76f).coerceAtLeast(10f)
                    val trackY = topY + (slotH - trackH) / 2f

                    val onHandVal = if (displayUnit == StockDisplayUnit.CRATES) item.currentCrates else item.currentUnits
                    val inwardVal = if (displayUnit == StockDisplayUnit.CRATES) item.inwardAddedCrates else item.inwardAddedUnits
                    val orderVal = if (displayUnit == StockDisplayUnit.CRATES) item.orderDeductedCrates else item.orderDeductedUnits
                    val thresholdVal = if (displayUnit == StockDisplayUnit.CRATES) {
                        thresholdCrates
                    } else {
                        thresholdCrates * item.unitsPerCrate
                    }

                    // 1. Background capacity track
                    drawRoundRect(
                        color = if (item.productId == selectedProductId) SoftSage else HairlineBorder,
                        topLeft = Offset(0f, trackY),
                        size = Size(canvasW, trackH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )

                    // 2. Primary On-Hand Stock bar (top half of slot)
                    val mainBarH = (trackH * 0.50f).coerceAtLeast(4f)
                    val onHandW = ((onHandVal / maxScale) * canvasW * animatedProgress).coerceIn(0f, canvasW)
                    if (onHandW > 0f) {
                        drawRoundRect(
                            color = if (item.isLowStock) CrimsonError else ForestGreen,
                            topLeft = Offset(0f, trackY),
                            size = Size(onHandW, mainBarH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }

                    // 3. Secondary Split Bars: +Inward and -Order Deductions
                    val flowBarY = trackY + mainBarH + 2.dp.toPx().coerceAtMost(trackH * 0.14f)
                    val flowBarH = (trackH - (flowBarY - trackY)).coerceAtLeast(3f)
                    val halfFlowH = (flowBarH * 0.48f).coerceAtLeast(2f)

                    val inwardW = ((inwardVal / maxScale) * canvasW * animatedProgress).coerceIn(0f, canvasW)
                    if (inwardW > 0f) {
                        drawRoundRect(
                            color = ForestGreenLight,
                            topLeft = Offset(0f, flowBarY),
                            size = Size(inwardW, halfFlowH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }

                    val orderW = ((orderVal / maxScale) * canvasW * animatedProgress).coerceIn(0f, canvasW)
                    if (orderW > 0f) {
                        drawRoundRect(
                            color = AlertAmber,
                            topLeft = Offset(0f, flowBarY + halfFlowH + 1.dp.toPx()),
                            size = Size(orderW, halfFlowH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }

                    // 4. Low-stock threshold dashed marker per SKU row
                    val threshX = ((thresholdVal / maxScale) * canvasW).coerceIn(2f, canvasW - 2f)
                    drawLine(
                        color = CrimsonError.copy(alpha = 0.75f),
                        start = Offset(threshX, trackY - 1.dp.toPx()),
                        end = Offset(threshX, trackY + trackH + 1.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedSkuFlowDetailCard(
    item: ProductStockFlowItem,
    displayUnit: StockDisplayUnit
) {
    Surface(
        color = WarmOffWhite,
        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("stock_viz_selected_detail")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "${item.sku} • ${item.unitLabel} (${item.unitsPerCrate} units/crate)",
                        fontSize = 10.5.sp,
                        color = SecondaryMuted
                    )
                }
                item.latestBatchNumber?.let { batch ->
                    AppleStatusPill(
                        text = "Batch $batch",
                        containerColor = SoftSage,
                        contentColor = ForestGreen
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = HairlineBorder, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EquationStep(
                    label = "Opening Est.",
                    crateText = "${item.impliedOpeningCrates}C",
                    unitText = "${formatCount(item.impliedOpeningUnits)}U",
                    color = PrimaryInk,
                    highlightUnit = displayUnit
                )
                EquationStep(
                    label = "+ Inward",
                    crateText = "+${item.inwardAddedCrates}C",
                    unitText = "+${formatCount(item.inwardAddedUnits)}U",
                    color = ForestGreen,
                    highlightUnit = displayUnit
                )
                EquationStep(
                    label = "− Orders",
                    crateText = "−${item.orderDeductedCrates}C",
                    unitText = "−${formatCount(item.orderDeductedUnits)}U",
                    color = AlertAmber,
                    highlightUnit = displayUnit
                )
                EquationStep(
                    label = "= Live Stock",
                    crateText = "${item.currentCrates}C",
                    unitText = "${formatCount(item.currentUnits)}U",
                    color = if (item.isLowStock) CrimsonError else ForestGreen,
                    highlightUnit = displayUnit
                )
            }
        }
    }
}

@Composable
private fun EquationStep(
    label: String,
    crateText: String,
    unitText: String,
    color: Color,
    highlightUnit: StockDisplayUnit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, fontSize = 10.sp, color = SecondaryMuted, fontWeight = FontWeight.Medium)
        Text(
            text = if (highlightUnit == StockDisplayUnit.CRATES) crateText else unitText,
            style = TabularAmountStyle,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = if (highlightUnit == StockDisplayUnit.CRATES) unitText else crateText,
            fontSize = 10.sp,
            color = SecondaryMuted,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun StockMovementLedgerRow(
    event: StockMovementEvent,
    displayUnit: StockDisplayUnit
) {
    val isInward = event.type == StockMovementType.INWARD_ADDITION
    val badgeColor = if (isInward) ForestGreen else AlertAmber
    val badgeBg = if (isInward) SoftSage else AlertAmberBg
    val timeLabel = remember(event.timestamp) {
        if (event.timestamp > 0L) {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(event.timestamp))
        } else {
            "Live"
        }
    }

    val deltaPrimary = if (displayUnit == StockDisplayUnit.CRATES) {
        val sign = if (event.cratesDelta > 0) "+" else ""
        "$sign${event.cratesDelta} Crates"
    } else {
        val sign = if (event.unitsDelta > 0) "+" else ""
        "$sign${formatCount(event.unitsDelta)} Units"
    }
    val deltaSecondary = if (displayUnit == StockDisplayUnit.CRATES) {
        val sign = if (event.unitsDelta > 0) "+" else ""
        "$sign${formatCount(event.unitsDelta)} Units"
    } else {
        val sign = if (event.cratesDelta > 0) "+" else ""
        "$sign${event.cratesDelta} Crates"
    }

    Surface(
        color = CardSurface,
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stock_viz_movement_${event.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(badgeColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = event.productName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = event.referenceLabel,
                        fontSize = 10.5.sp,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${event.actorLabel} • $timeLabel",
                        fontSize = 10.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                AppleStatusPill(
                    text = deltaPrimary,
                    containerColor = badgeBg,
                    contentColor = badgeColor
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = deltaSecondary,
                    fontSize = 10.sp,
                    color = SecondaryMuted,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

private fun formatCount(value: Int): String {
    return String.format(Locale.US, "%,d", value)
}
