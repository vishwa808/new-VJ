package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.WarmOffWhite
import com.example.util.ThermalReceiptPrinter

/**
 * Compact in-app Privacy, Data Safety & Legal Notice modal.
 * Covers foreground-only GPS usage, route-isolated cloud data handling,
 * local backup protection, and Delivery Challan / Estimate receipt disclaimer.
 */
@Composable
fun LegalPrivacyNoticeDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("legal_privacy_notice_dialog"),
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        icon = {
            AppleIconBadge(
                icon = Icons.Outlined.GppGood,
                badgeSize = 44.dp,
                iconSize = 24.dp
            )
        },
        title = {
            Text(
                text = "Privacy, Data Safety & Legal Notice",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = PrimaryInk
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NoticeSectionCard(
                    icon = Icons.Outlined.LocationOn,
                    iconTint = ForestGreen,
                    title = "Foreground-Only GPS Location",
                    body = "VJ Agency requests location access only while you are actively using the retailer map pin picker or live delivery route view. Location is never collected in the background when the app is closed."
                )

                NoticeSectionCard(
                    icon = Icons.Outlined.Security,
                    iconTint = ForestGreen,
                    title = "Route-Scoped Cloud & Device Data Safety",
                    body = "Delivery employee accounts are isolated by assigned beat route and staff ID in Cloud Firestore. Only authorized Administrators can monitor cross-route history, procurement invoices, and product catalog settings. Unencrypted Android cloud backups are disabled."
                )

                NoticeSectionCard(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    iconTint = AlertAmber,
                    title = "Billing & Thermal Receipt Disclaimer",
                    body = "${ThermalReceiptPrinter.DELIVERY_CHALLAN_DISCLAIMER}. Receipts generated via Bluetooth ESC/POS or WhatsApp serve as daily delivery dispatch challans and cash collection acknowledgements."
                )

                Text(
                    text = "VJ Agency — Authorized Arokya Dairy Distribution Operations",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SecondaryMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_close_legal_privacy_dialog")
            ) {
                Text("Understood", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun NoticeSectionCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    body: String
) {
    Surface(
        color = WarmOffWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryInk
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = body,
                fontSize = 11.sp,
                color = PrimaryInk,
                lineHeight = 15.sp
            )
        }
    }
}
