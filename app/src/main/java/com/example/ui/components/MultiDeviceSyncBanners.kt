package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.data.model.OrderEntity
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import java.util.Locale

/**
 * Non-blocking Cloud Sync activation prompt shown whenever Firebase Authentication is not yet active.
 * Lets either Employee or Admin devices activate Firestore real-time sync in one tap.
 */
@Composable
fun CloudLiveSyncPromptBanner(
    isCloudSignedIn: Boolean,
    isSigningIn: Boolean,
    isAdminSession: Boolean,
    onActivateGoogleSignIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    // VJ Admin operates in zero-restriction mode via Firebase + Apps Script Webhook;
    // never display the legacy yellow Google Sign-In prompt banner on Admin screens.
    if (isAdminSession) return

    AnimatedVisibility(
        visible = !isCloudSignedIn,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        Surface(
            color = AlertAmberBg,
            border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.45f)),
            modifier = modifier
                .fillMaxWidth()
                .testTag("cloud_sync_prompt_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    AppleIconBadge(
                        icon = Icons.Outlined.CloudSync,
                        containerColor = PureWhite,
                        iconTint = AlertAmber,
                        badgeSize = 36.dp,
                        iconSize = 18.dp,
                        cornerRadius = 10.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Activate Live Multi-Device Sync",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isAdminSession) {
                                "Sign in with Google to receive employee orders live across devices"
                            } else {
                                "Sign in with Google so bills sync live to Admin devices"
                            },
                            fontSize = 11.sp,
                            color = SecondaryMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = onActivateGoogleSignIn,
                    enabled = !isSigningIn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(10.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_activate_cloud_sync")
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(
                            color = PureWhite,
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Signing in...", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("Sign in", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * High-priority Admin alert banner surfaced across Admin screens when a remote field employee
 * submits a new order on another Android device.
 */
@Composable
fun LiveInboundEmployeeOrderBanner(
    order: OrderEntity?,
    onViewOrder: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    unreadCount: Int = 1
) {
    AnimatedVisibility(
        visible = order != null,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        if (order != null) {
            Surface(
                color = SoftSage,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = modifier
                    .fillMaxWidth()
                    .clickable { onViewOrder() }
                    .testTag("admin_inbound_order_alert_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.NotificationsActive,
                            containerColor = PureWhite,
                            iconTint = ForestGreen,
                            badgeSize = 36.dp,
                            iconSize = 18.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val badgeSuffix = if (unreadCount > 1) " (+${unreadCount - 1} more)" else ""
                            Text(
                                text = "LIVE ORDER • ${order.staffName.ifBlank { order.staffId }}$badgeSuffix",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${order.shopName} • ₹${String.format(Locale.US, "%,.0f", order.totalAmount)} • #${order.id.takeLast(6)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onViewOrder,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_view_inbound_order")
                        ) {
                            Text(
                                text = "View Order",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_dismiss_inbound_order")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss incoming order alert",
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
