package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.navigation.AppRoute
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import com.example.util.DeviceCompatibilityChecker
import com.example.util.LocalAdaptiveLayoutSpec
import com.example.util.PlayServicesHealth

/**
 * Material 3 NavigationRail shown automatically on Medium and Expanded tablets (>= 600dp width).
 * Mirrors every Admin and Staff destination and live badge while keeping touch targets >= 48dp.
 */
@Composable
fun AgencyTabletNavigationRail(
    isInAdminMode: Boolean,
    currentRoute: AppRoute,
    unreadAdminOrderAlertCount: Int,
    lowStockAlertCount: Int,
    cartItemCount: Int,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .testTag("tablet_navigation_rail")
    ) {
        NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            windowInsets = WindowInsets.navigationBars,
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            val railItemColors = NavigationRailItemDefaults.colors(
                indicatorColor = Color.Transparent,
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isInAdminMode) {
                val isHome = currentRoute == AppRoute.AdminDashboard
                NavigationRailItem(
                    selected = isHome,
                    onClick = { onNavigate(AppRoute.AdminDashboard) },
                    icon = {
                        Icon(
                            Icons.Outlined.Home,
                            contentDescription = "Home",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Home",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isHome) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("admin_nav_dashboard")
                )

                val isLive = currentRoute == AppRoute.AdminFleetMonitor || currentRoute == AppRoute.AdminLiveOrders
                NavigationRailItem(
                    selected = isLive,
                    onClick = { onNavigate(AppRoute.AdminFleetMonitor) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (unreadAdminOrderAlertCount > 0) {
                                    Badge(containerColor = ForestGreen) {
                                        Text("$unreadAdminOrderAlertCount", color = PureWhite, fontSize = 9.sp)
                                    }
                                }
                            }
                        ) {
                            Icon(
                                Icons.Outlined.ShowChart,
                                contentDescription = "Live",
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = "Live",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isLive) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("admin_nav_live_monitor")
                )

                val isStaff = currentRoute == AppRoute.AdminStaffManagement
                NavigationRailItem(
                    selected = isStaff,
                    onClick = { onNavigate(AppRoute.AdminStaffManagement) },
                    icon = {
                        Icon(
                            Icons.Outlined.Group,
                            contentDescription = "Staff",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Staff",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isStaff) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("admin_nav_staff")
                )

                val isInward = currentRoute == AppRoute.AdminInwardHub || currentRoute == AppRoute.AdminInwardPurchase
                NavigationRailItem(
                    selected = isInward,
                    onClick = { onNavigate(AppRoute.AdminInwardHub) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (lowStockAlertCount > 0) {
                                    Badge(
                                        containerColor = AlertAmber,
                                        modifier = Modifier.testTag("admin_nav_low_stock_badge")
                                    ) {
                                        Text("$lowStockAlertCount", color = PureWhite, fontSize = 9.sp)
                                    }
                                }
                            }
                        ) {
                            Icon(
                                Icons.Outlined.Inventory2,
                                contentDescription = "Inward",
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = "Inward",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isInward) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("admin_nav_hub")
                )

                val isRoute = currentRoute == AppRoute.AdminVanDispatch
                NavigationRailItem(
                    selected = isRoute,
                    onClick = { onNavigate(AppRoute.AdminVanDispatch) },
                    icon = {
                        Icon(
                            Icons.Outlined.Route,
                            contentDescription = "Route",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Route",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isRoute) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("admin_nav_route")
                )
            } else {
                val isOrders = currentRoute == AppRoute.StaffOrders
                NavigationRailItem(
                    selected = isOrders,
                    onClick = { onNavigate(AppRoute.StaffOrders) },
                    icon = {
                        if (cartItemCount > 0) {
                            BadgedBox(badge = {
                                Badge(containerColor = ForestGreen) {
                                    Text("$cartItemCount", color = PureWhite, fontSize = 9.sp)
                                }
                            }) {
                                Icon(
                                    Icons.Outlined.ShoppingBasket,
                                    contentDescription = "Orders",
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        } else {
                            Icon(
                                Icons.Outlined.ShoppingBasket,
                                contentDescription = "Orders",
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = "Orders",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isOrders) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_orders")
                )

                val isRetailers = currentRoute == AppRoute.StaffRetailers || currentRoute == AppRoute.StaffRetailerEnquiry
                NavigationRailItem(
                    selected = isRetailers,
                    onClick = { onNavigate(AppRoute.StaffRetailers) },
                    icon = {
                        Icon(
                            Icons.Outlined.Storefront,
                            contentDescription = "Retailers",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Retailers",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isRetailers) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_retailers")
                )

                val isCash = currentRoute == AppRoute.StaffCashCollection
                NavigationRailItem(
                    selected = isCash,
                    onClick = { onNavigate(AppRoute.StaffCashCollection) },
                    icon = {
                        Icon(
                            Icons.Outlined.AccountBalanceWallet,
                            contentDescription = "Cash",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Cash",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isCash) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_cash_collection")
                )

                val isMap = currentRoute == AppRoute.StaffMapsTracker
                NavigationRailItem(
                    selected = isMap,
                    onClick = { onNavigate(AppRoute.StaffMapsTracker) },
                    icon = {
                        Icon(
                            Icons.Outlined.Map,
                            contentDescription = "Map",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Map",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isMap) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_maps_tracker")
                )

                val isClosing = currentRoute == AppRoute.StaffClosing
                NavigationRailItem(
                    selected = isClosing,
                    onClick = { onNavigate(AppRoute.StaffClosing) },
                    icon = {
                        Icon(
                            Icons.Outlined.AssignmentTurnedIn,
                            contentDescription = "Closing",
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Closing",
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isClosing) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_closing")
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        VerticalDivider(thickness = 1.dp, color = HairlineBorder)
    }
}

/**
 * Renders a chunk of 1..[columns] items as an evenly distributed horizontal row on tablets
 * (or directly stacked when [columns] == 1 on compact phones), keeping trailing rows aligned.
 */
@Composable
fun <T> AdaptiveChunkedRow(
    items: List<T>,
    columns: Int,
    horizontalSpacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
    itemContent: @Composable (T) -> Unit
) {
    if (columns <= 1 || items.size <= 1) {
        Column(modifier = modifier.fillMaxWidth()) {
            items.forEach { item ->
                itemContent(item)
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalAlignment = Alignment.Top
        ) {
            items.forEach { item ->
                Box(modifier = Modifier.weight(1f)) {
                    itemContent(item)
                }
            }
            repeat((columns - items.size).coerceAtLeast(0)) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * In-app Device Compatibility & Health diagnostics card displayed inside the Sync & Cloud Status
 * sheet so admins and staff can verify tablet readiness, Play Services, WebView, and install tips.
 */
@Composable
fun DeviceCompatibilityHealthCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adaptiveSpec = LocalAdaptiveLayoutSpec.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var copiedNotice by remember { mutableStateOf(false) }
    var showInstallGuide by remember { mutableStateOf(false) }

    val info = remember(context, adaptiveSpec.layoutClass, refreshTick) {
        DeviceCompatibilityChecker.inspect(context, adaptiveSpec.layoutClass)
    }

    val gmsBg = when (info.playServicesHealth) {
        PlayServicesHealth.READY -> SoftSage
        PlayServicesHealth.UPDATE_REQUIRED -> AlertAmberBg
        PlayServicesHealth.UNAVAILABLE -> CrimsonErrorBg
        PlayServicesHealth.UNKNOWN -> MaterialTheme.colorScheme.surfaceVariant
    }
    val gmsInk = when (info.playServicesHealth) {
        PlayServicesHealth.READY -> MaterialTheme.colorScheme.primary
        PlayServicesHealth.UPDATE_REQUIRED -> AlertAmber
        PlayServicesHealth.UNAVAILABLE -> CrimsonError
        PlayServicesHealth.UNKNOWN -> SecondaryMuted
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("device_compatibility_health_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(
                        imageVector = Icons.Outlined.Devices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Device Compatibility",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = info.layoutClassLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CompatibilityKeyValueRow(
                    label = "Android OS",
                    value = "Android ${info.androidRelease} (API ${info.apiLevel}) • ${info.appVersionLabel}"
                )
                CompatibilityKeyValueRow(
                    label = "Play Services",
                    value = info.playServicesHealth.label,
                    badgeBg = gmsBg,
                    badgeInk = gmsInk
                )
                CompatibilityKeyValueRow(
                    label = "Map WebView",
                    value = if (info.webViewAvailable) "Ready (${info.webViewVersion})" else "Native Fallback Active",
                    badgeBg = if (info.webViewAvailable) SoftSage else AlertAmberBg,
                    badgeInk = if (info.webViewAvailable) MaterialTheme.colorScheme.primary else AlertAmber
                )
                CompatibilityKeyValueRow(
                    label = "Memory",
                    value = info.memoryTierLabel
                )
            }

            if (info.playServicesHealth != PlayServicesHealth.READY) {
                Text(
                    text = info.playServicesMessage,
                    fontSize = 11.sp,
                    color = AlertAmber,
                    fontWeight = FontWeight.Medium
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            TextButton(
                onClick = { showInstallGuide = !showInstallGuide },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_compat_install_guide")
            ) {
                Text(
                    text = "Older Tablet & Install Troubleshooting",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (showInstallGuide) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (showInstallGuide) "Collapse guide" else "Expand guide",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            AnimatedVisibility(visible = showInstallGuide) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "• Minimum OS: Android 7.0 (API 24) or newer is required for Jetpack Compose, Firebase Cloud Sync, and Google Sign-In. Legacy Android 4.4.4 (KitKat) tablets such as Galaxy Tab 3 V cannot install modern APKs.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 15.sp
                    )
                    Text(
                        text = "• 'Package conflicts' error: Uninstall any older debug or test build of VJ Agency first, then install the fresh APK cleanly.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 15.sp
                    )
                    Text(
                        text = "• Wi-Fi-only tablets: GPS and SIM hardware are optional; route maps automatically fall back to safe native coordinates if Android System WebView is unavailable.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 15.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        copiedNotice = false
                        refreshTick++
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_compat_refresh")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Refresh",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        runCatching {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("VJ Agency Diagnostics", info.toDiagnosticReport()))
                            copiedNotice = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_compat_copy")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (copiedNotice) "Copied" else "Copy Info",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CompatibilityKeyValueRow(
    label: String,
    value: String,
    badgeBg: Color? = null,
    badgeInk: Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = SecondaryMuted,
            maxLines = 1,
            softWrap = false
        )
        Spacer(modifier = Modifier.width(8.dp))
        if (badgeBg != null && badgeInk != null) {
            Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = value,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        } else {
            Text(
                text = value,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = PrimaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
