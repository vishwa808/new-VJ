package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.CashAndRoutePdfExportDialog
import com.example.ui.components.ReportExportDialog
import com.example.ui.components.ResponsiveThreeItemStrip
import com.example.ui.components.ResponsiveTwoPaneRow
import com.example.ui.components.ThemeModeAppearanceCard
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.LightCrimsonError
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.ThemePreferenceManager
import com.example.ui.theme.WarmOffWhite
import com.example.ui.theme.agencyColors
import com.example.util.CashAndRouteReportScope
import com.example.util.ReportGeneratorEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StaffProfileScreen(
    viewModel: AgencyViewModel,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val currentThemeMode by ThemePreferenceManager.themeMode.collectAsStateWithLifecycle()

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val todayStr = remember(dateFormatter) { dateFormatter.format(Date()) }
    val myTodayOrders = remember(orders, currentUser.id, todayStr, dateFormatter) {
        orders.filter {
            it.staffId == currentUser.id &&
                dateFormatter.format(Date(it.createdAt)) == todayStr
        }
    }
    val myTodayCash = remember(myTodayOrders) { myTodayOrders.sumOf { it.totalAmount } }
    var showUniversalExportDialog by remember { mutableStateOf(false) }
    var activeUniversalReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }
    var showCashRoutePdfDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Executive Header Card
        item {
            AppleCard(
                containerColor = MaterialTheme.agencyColors.topBarContainer,
                borderColor = MaterialTheme.agencyColors.topBarContainer,
                contentPadding = 20.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = PureWhite.copy(alpha = 0.16f),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.AccountCircle,
                                contentDescription = "Staff Profile Avatar",
                                tint = PureWhite,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = currentUser.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    AppleStatusPill(
                        text = "DELIVERY EXECUTIVE • ${currentUser.role.name}",
                        containerColor = PureWhite.copy(alpha = 0.16f),
                        contentColor = PureWhite
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Route, contentDescription = null, tint = PureWhite.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currentUser.route,
                            fontSize = 13.sp,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        // Appearance / Theme Mode Switcher
        item {
            ThemeModeAppearanceCard(
                selectedMode = currentThemeMode,
                onModeSelected = { mode -> ThemePreferenceManager.setThemeMode(context, mode) }
            )
        }

        // Today's Performance Summary
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Today's Delivery Activity",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                ResponsiveTwoPaneRow(
                    spacing = 12.dp,
                    first = { mod ->
                        Column(modifier = mod) {
                            Text(
                                text = "Bills Completed",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${myTodayOrders.size} Orders",
                                style = KpiNumberMediumStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    second = { mod ->
                        Column(modifier = mod) {
                            Text(
                                text = "Cash Collected",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%,.2f", myTodayCash)}",
                                style = KpiNumberMediumStyle,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        }

        // Route Reports & Official Downloads Card
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth().testTag("staff_reports_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.Description)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "My Route Reports & Downloads",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Export official PDF or Excel summaries",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = { showCashRoutePdfDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_staff_export_cash_route_pdf")
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Daily Cash Closing & Route PDF",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                ResponsiveThreeItemStrip(
                    spacing = 8.dp,
                    first = { mod ->
                        Button(
                            onClick = {
                                activeUniversalReportPayload = ReportGeneratorEngine.buildOrdersReportPayload(orders, currentUser)
                                showUniversalExportDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = mod.heightIn(min = 48.dp).testTag("btn_staff_export_orders")
                        ) {
                            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sales", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    second = { mod ->
                        Button(
                            onClick = {
                                val collections = viewModel.cashCollections.value
                                activeUniversalReportPayload = ReportGeneratorEngine.buildCollectionsReportPayload(collections, currentUser)
                                showUniversalExportDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = mod.heightIn(min = 48.dp).testTag("btn_staff_export_collections")
                        ) {
                            Icon(Icons.Outlined.Payments, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cash", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    third = { mod ->
                        OutlinedButton(
                            onClick = {
                                val products = viewModel.products.value
                                activeUniversalReportPayload = ReportGeneratorEngine.buildProductCatalogReportPayload(products, currentUser)
                                showUniversalExportDialog = true
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = mod.heightIn(min = 48.dp).testTag("btn_staff_export_prices")
                        ) {
                            Icon(Icons.Outlined.Sell, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rates", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                )
            }
        }

        // Security Status Notice
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Shield, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Security & Authorization Status",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = HairlineBorder)

                Text(
                    text = "• Authorized for beat routes and retailer deliveries.\n• Cash collections must be closed daily under Cash Closing.\n• Agency purchase costs and profit reports are restricted to Owner/Admin.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = SecondaryMuted
                )
            }
        }

        // App Version & In-App OTA Update Check
        item {
            val isCheckingUpdate by viewModel.isCheckingOtaUpdate.collectAsStateWithLifecycle()
            AppleCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.SystemUpdate, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Updates",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Installed: v${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE})",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.checkForAppUpdate(force = true) },
                    enabled = !isCheckingUpdate,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("staff_settings_check_updates_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isCheckingUpdate) "Checking for Updates..." else "Check for Updates",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Log out button
        item {
            ApplePrimaryButton(
                text = "Log Out of Staff Session",
                onClick = {
                    viewModel.logout()
                    onLogout()
                },
                containerColor = LightCrimsonError,
                leadingIcon = Icons.AutoMirrored.Outlined.ExitToApp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("staff_logout_btn")
            )
        }
    }

    val universalPayload = activeUniversalReportPayload
    if (showUniversalExportDialog && universalPayload != null) {
        ReportExportDialog(
            payload = universalPayload,
            currentUser = currentUser,
            onDismiss = {
                showUniversalExportDialog = false
                activeUniversalReportPayload = null
            }
        )
    }

    if (showCashRoutePdfDialog) {
        CashAndRoutePdfExportDialog(
            viewModel = viewModel,
            initialScope = CashAndRouteReportScope.TODAY,
            initialRouteFilter = currentUser.route,
            onDismiss = { showCashRoutePdfDialog = false }
        )
    }
}
