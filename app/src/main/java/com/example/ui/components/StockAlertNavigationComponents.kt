package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.stock.StockAlertItem
import com.example.data.stock.StockAlertSeverity
import com.example.data.stock.StockMonitoringState
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite

/**
 * TopAppBar action icon with a live BadgedBox counter triggered whenever any
 * Arokya product falls below the predefined low-stock threshold.
 */
@Composable
fun TopBarStockAlertAction(
    stockAlertState: StockMonitoringState,
    onClick: () -> Unit
) {
    val hasAlerts = stockAlertState.totalAlertCount > 0
    val hasCritical = stockAlertState.outOfStockCount > 0 || stockAlertState.criticalCount > 0

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .testTag("topbar_stock_alert_btn")
    ) {
        BadgedBox(
            badge = {
                if (hasAlerts) {
                    Badge(
                        containerColor = if (hasCritical) CrimsonError else AlertAmber,
                        modifier = Modifier.testTag("topbar_stock_alert_badge")
                    ) {
                        Text(
                            text = if (stockAlertState.totalAlertCount > 99) "99+" else "${stockAlertState.totalAlertCount}",
                            color = PureWhite,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        ) {
            Icon(
                imageVector = if (hasAlerts) Icons.Outlined.NotificationsActive else Icons.Outlined.Inventory2,
                contentDescription = if (hasAlerts) {
                    "${stockAlertState.totalAlertCount} Arokya products below ${stockAlertState.thresholdCrates} crate threshold"
                } else {
                    "Arokya Stock Monitor healthy"
                },
                tint = when {
                    hasCritical -> CrimsonErrorBg
                    hasAlerts -> AlertAmberBg
                    else -> PureWhite
                }
            )
        }
    }
}

/**
 * Real-time alert banner surfaced at the top of the workspace when a monitored
 * Arokya product falls below the stock threshold.
 */
@Composable
fun LiveStockAlertBanner(
    alertItem: StockAlertItem?,
    totalAlertCount: Int,
    onViewAlerts: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = alertItem != null && totalAlertCount > 0,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        if (alertItem != null) {
            val isCritical = alertItem.severity != StockAlertSeverity.LOW
            val bg = if (isCritical) CrimsonErrorBg else AlertAmberBg
            val accentCol = if (isCritical) CrimsonError else AlertAmber

            Surface(
                color = bg,
                border = BorderStroke(1.dp, accentCol.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onViewAlerts() }
                    .testTag("stock_alert_live_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = "Low Stock Alert",
                            tint = accentCol,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (alertItem.severity) {
                                    StockAlertSeverity.OUT_OF_STOCK -> "OUT OF STOCK: ${alertItem.name}"
                                    StockAlertSeverity.CRITICAL -> "CRITICAL LOW STOCK: ${alertItem.name}"
                                    StockAlertSeverity.LOW -> "LOW DAIRY STOCK: ${alertItem.name}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accentCol,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${alertItem.stockQty} crates left (threshold < ${alertItem.thresholdCrates}) • $totalAlertCount SKU alert${if (totalAlertCount == 1) "" else "s"}",
                                fontSize = 11.sp,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onViewAlerts,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("stock_alert_banner_view_btn")
                        ) {
                            Text("View", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accentCol)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("stock_alert_banner_dismiss_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss low stock banner",
                                tint = SecondaryMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive dialog displaying all Arokya products currently below threshold,
 * threshold configuration chips, and quick navigation to restock screens.
 */
@Composable
fun StockAlertDialog(
    stockAlertState: StockMonitoringState,
    isAdmin: Boolean,
    onUpdateThreshold: (Int) -> Unit,
    onNavigateToInventory: () -> Unit,
    onNavigateToInward: () -> Unit,
    onDismiss: () -> Unit
) {
    val thresholdOptions = listOf(5, 10, 15, 25)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dairy Stock Monitor",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = PrimaryInk
                    )
                    AppleStatusPill(
                        text = if (stockAlertState.totalAlertCount == 0) "HEALTHY" else "${stockAlertState.totalAlertCount} ALERTS",
                        containerColor = if (stockAlertState.totalAlertCount == 0) SoftSage else CrimsonErrorBg,
                        contentColor = if (stockAlertState.totalAlertCount == 0) ForestGreen else CrimsonError
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (stockAlertState.isRealtimeActive) {
                        "Live Firestore + Local Cache watcher • Alert when < ${stockAlertState.thresholdCrates} crates"
                    } else {
                        "Local Stock watcher • Alert when < ${stockAlertState.thresholdCrates} crates"
                    },
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stock_alert_dialog_content"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Alert Threshold (Crates)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    thresholdOptions.forEach { opt ->
                        val selected = stockAlertState.thresholdCrates == opt
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateThreshold(opt) },
                            label = {
                                Text(
                                    text = "< $opt",
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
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
                                selected = selected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("threshold_chip_$opt")
                        )
                    }
                }

                if (stockAlertState.lowStockItems.isEmpty()) {
                    Surface(
                        color = SoftSage,
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "All SKUs are stocked above ${stockAlertState.thresholdCrates} crates.",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = ForestGreen
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Real-time notifications will automatically badge the navigation bar if any delivery order lowers crate stock below threshold.",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .testTag("stock_alert_items_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(stockAlertState.lowStockItems, key = { it.productId }) { item ->
                            val badgeBg = when (item.severity) {
                                StockAlertSeverity.OUT_OF_STOCK -> CrimsonErrorBg
                                StockAlertSeverity.CRITICAL,
                                StockAlertSeverity.LOW -> AlertAmberBg
                            }
                            val badgeText = when (item.severity) {
                                StockAlertSeverity.OUT_OF_STOCK -> CrimsonError
                                StockAlertSeverity.CRITICAL,
                                StockAlertSeverity.LOW -> AlertAmber
                            }
                            val statusLabel = when (item.severity) {
                                StockAlertSeverity.OUT_OF_STOCK -> "OUT OF STOCK"
                                StockAlertSeverity.CRITICAL -> "CRITICAL"
                                StockAlertSeverity.LOW -> "LOW STOCK"
                            }

                            Surface(
                                color = WarmOffWhite,
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stock_alert_item_${item.productId}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                            color = PrimaryInk
                                        )
                                        Text(
                                            text = "${item.sku} • ${item.unit}",
                                            fontSize = 11.sp,
                                            color = SecondaryMuted
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        AppleStatusPill(
                                            text = statusLabel,
                                            containerColor = badgeBg,
                                            contentColor = badgeText
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "${item.stockQty} crates left",
                                            style = TabularAmountStyle,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isAdmin) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onNavigateToInward()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("stock_alert_inward_btn")
                    ) {
                        Text("Inward", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            onNavigateToInventory()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(12.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("stock_alert_inventory_btn")
                    ) {
                        Text("Restock Inventory", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("OK", fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            if (isAdmin) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = SecondaryMuted, fontWeight = FontWeight.Medium)
                }
            }
        }
    )
}
