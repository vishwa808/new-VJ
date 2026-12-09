package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SegmentedTrack
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import com.example.util.OwnerAlertCategory
import com.example.util.OwnerAlertSeverity
import com.example.util.OwnerProfitRiskSnapshot
import com.example.util.OwnerRiskAlert
import com.example.util.RoutePerformanceCardData
import java.util.Locale

/**
 * Owner Profit & Risk Alert Center card displaying actionable margin protection,
 * cash handover verification, backup staleness, and 3-day silent-shop churn alerts.
 */
@Composable
fun OwnerProfitRiskAlertCenterCard(
    snapshot: OwnerProfitRiskSnapshot,
    onFixPrice: () -> Unit,
    onVerifyCashHandover: (closingId: String) -> Unit,
    onSyncAndBackup: () -> Unit,
    onWhatsAppSilentShop: (shopName: String, phone: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasCritical = snapshot.criticalCount > 0

    AppleCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("owner_profit_risk_card"),
        contentPadding = 16.dp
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
                AppleIconBadge(
                    icon = if (snapshot.alerts.isEmpty()) Icons.Outlined.CheckCircle else Icons.Outlined.NotificationsActive,
                    containerColor = when {
                        hasCritical -> CrimsonErrorBg
                        snapshot.alerts.isEmpty() -> SoftSage
                        else -> AlertAmberBg
                    },
                    iconTint = when {
                        hasCritical -> CrimsonError
                        snapshot.alerts.isEmpty() -> ForestGreen
                        else -> AlertAmber
                    }
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Actionable Alerts",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Margins · Cash Handovers · Silent Shops · Backup",
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (snapshot.alerts.isEmpty()) {
                AppleStatusPill(
                    text = "All clear",
                    containerColor = SoftSage,
                    contentColor = ForestGreen
                )
            } else {
                AppleStatusPill(
                    text = "${snapshot.alerts.size} need attention",
                    containerColor = if (hasCritical) CrimsonErrorBg else AlertAmberBg,
                    contentColor = if (hasCritical) CrimsonError else AlertAmber
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (snapshot.alerts.isEmpty()) {
            Surface(
                color = SoftSage,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "All margins are above 5%, handovers are verified, active shops are ordering, and cloud backup is fresh.",
                        fontSize = 12.sp,
                        color = ForestGreen,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.alerts.take(6).forEach { alert ->
                    OwnerRiskAlertRow(
                        alert = alert,
                        onActionClick = {
                            AppSoundEffectManager.playClick()
                            when (alert.category) {
                                OwnerAlertCategory.MARGIN_PROTECTION -> onFixPrice()
                                OwnerAlertCategory.CASH_HANDOVER -> onVerifyCashHandover(alert.targetEntityId)
                                OwnerAlertCategory.BACKUP_FRESHNESS -> onSyncAndBackup()
                                OwnerAlertCategory.SILENT_SHOP -> onWhatsAppSilentShop(
                                    alert.detail.substringBefore(" ("),
                                    alert.targetPhone
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OwnerRiskAlertRow(
    alert: OwnerRiskAlert,
    onActionClick: () -> Unit
) {
    val isCritical = alert.severity == OwnerAlertSeverity.CRITICAL
    val badgeBg = if (isCritical) CrimsonErrorBg else AlertAmberBg
    val accentColor = if (isCritical) CrimsonError else AlertAmber

    val categoryIcon = when (alert.category) {
        OwnerAlertCategory.MARGIN_PROTECTION -> Icons.Outlined.Inventory2
        OwnerAlertCategory.CASH_HANDOVER -> Icons.Outlined.VerifiedUser
        OwnerAlertCategory.BACKUP_FRESHNESS -> Icons.Outlined.CloudSync
        OwnerAlertCategory.SILENT_SHOP -> Icons.Outlined.Storefront
    }

    Surface(
        color = WarmOffWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_alert_${alert.id}")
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
                AppleIconBadge(
                    icon = categoryIcon,
                    containerColor = badgeBg,
                    iconTint = accentColor,
                    badgeSize = 34.dp,
                    iconSize = 17.dp,
                    cornerRadius = 9.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = alert.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = alert.detail,
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onActionClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isCritical) CrimsonError else ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(10.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("owner_alert_action_${alert.id}")
            ) {
                Text(
                    text = alert.actionLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * 4-Line Performance Scorecard Card comparing Lines 1–4 with clean #1D5B37 progress bars
 * and tabular rupee totals.
 */
@Composable
fun FourLinePerformanceScorecardCard(
    scorecards: List<RoutePerformanceCardData>,
    onInspectLineDailySales: (routeKey: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxRevenue = (scorecards.maxOfOrNull { it.weeklyRevenue } ?: 1.0).coerceAtLeast(1.0)

    AppleCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("four_line_scorecard_card"),
        contentPadding = 16.dp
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
                AppleIconBadge(icon = Icons.Outlined.BarChart)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "4-Line Performance (7 Days)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Tap any delivery line to inspect daily chart",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onInspectLineDailySales("All Lines")
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_scorecard_all_lines")
            ) {
                Text("All 4", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = HairlineBorder)
        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            scorecards.forEach { row ->
                val revenueProgress = (row.weeklyRevenue / maxRevenue).toFloat().coerceIn(0.06f, 1f)
                Surface(
                    color = WarmOffWhite,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clickable {
                            AppSoundEffectManager.playClick()
                            onInspectLineDailySales(row.routeKey)
                        }
                        .testTag("scorecard_row_${row.routeKey.replace(" ", "_").lowercase()}")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${row.routeKey} · ${row.staffName}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${row.weeklyOrders} bills · ${String.format(Locale.US, "%.1f", row.weeklyCrateVolume)} crates · ${row.cashCollectionPercent.toInt()}% cash",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (row.silentShopCount > 0) {
                                    AppleStatusPill(
                                        text = "${row.silentShopCount} silent",
                                        icon = Icons.Outlined.WarningAmber
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = "₹${String.format(Locale.US, "%,.0f", row.weeklyRevenue)}",
                                    style = TabularAmountStyle,
                                    color = ForestGreen
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = "Inspect ${row.routeKey} sales chart",
                                    tint = ForestGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LinearProgressIndicator(
                            progress = { revenueProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = ForestGreen,
                            trackColor = SegmentedTrack,
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}
