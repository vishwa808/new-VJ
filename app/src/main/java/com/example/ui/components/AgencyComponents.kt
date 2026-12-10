package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.ui.theme.AdminBadgeBg
import com.example.ui.theme.AdminBadgeText
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.StaffBadgeBg
import com.example.ui.theme.StaffBadgeText
import com.example.ui.theme.WarmOffWhite

enum class NavSection(val label: String) {
    ORDERS("Orders"),
    SHOPS("Retailers"),
    PRODUCTS("Arokya Products"),
    DAILY_CLOSING("Cash Closing"),
    ADMIN_HUB("Admin & Inward")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgencyTopBar(
    currentUser: UserEntity,
    allUsers: List<UserEntity>,
    pendingSyncCount: Int,
    onSwitchUser: (UserEntity) -> Unit,
    onSyncClick: () -> Unit
) {
    var showUserMenu by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(
                            text = "VJ",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = ForestGreen,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "Arokya Distribution",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite
                    )
                }
                Text(
                    text = "Arokya Dairy Milk & Cold Chain Management",
                    style = MaterialTheme.typography.labelSmall,
                    color = PureWhite.copy(alpha = 0.85f),
                    fontSize = 10.sp
                )
            }
        },
        actions = {
            IconButton(
                onClick = onSyncClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("sync_action_btn")
            ) {
                BadgedBox(
                    badge = {
                        if (pendingSyncCount > 0) {
                            Badge(containerColor = AlertAmber) {
                                Text("$pendingSyncCount", color = PureWhite)
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = "Sync Status",
                        tint = PureWhite
                    )
                }
            }

            if (currentUser.role == UserRole.ADMIN) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = AdminBadgeBg,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { showUserMenu = true }
                            .padding(end = 8.dp)
                            .testTag("admin_role_switcher_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = AdminBadgeText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "ADMIN: ${currentUser.name.take(10)}",
                                color = AdminBadgeText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Outlined.SwapHoriz,
                                contentDescription = "Switch Admin Console",
                                tint = AdminBadgeText,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showUserMenu,
                        onDismissRequest = { showUserMenu = false },
                        containerColor = CardSurface
                    ) {
                        Text(
                            text = "Admin Consoles:",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = SecondaryMuted,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        allUsers.filter { it.role == UserRole.ADMIN }.forEach { user ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = user.name,
                                            fontWeight = if (user.id == currentUser.id) FontWeight.Bold else FontWeight.Normal,
                                            color = PrimaryInk
                                        )
                                        Text(
                                            text = "Console: ${user.route}",
                                            fontSize = 11.sp,
                                            color = SecondaryMuted
                                        )
                                    }
                                },
                                onClick = {
                                    onSwitchUser(user)
                                    showUserMenu = false
                                }
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = StaffBadgeBg,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("staff_identity_badge")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = StaffBadgeText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "STAFF: ${currentUser.name.take(12)}",
                            color = StaffBadgeText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = ForestGreen,
            titleContentColor = PureWhite
        )
    )
}

@Composable
fun AgencyBottomBar(
    selectedSection: NavSection,
    onSelectSection: (NavSection) -> Unit,
    cartItemCount: Int
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
        NavigationBar(
            containerColor = CardSurface,
            tonalElevation = 0.dp
        ) {
            NavSection.values().forEach { section ->
                val isSelected = selectedSection == section
                val icon = when (section) {
                    NavSection.ORDERS -> Icons.Outlined.ReceiptLong
                    NavSection.SHOPS -> Icons.Outlined.Storefront
                    NavSection.PRODUCTS -> Icons.Outlined.Inventory2
                    NavSection.DAILY_CLOSING -> Icons.Outlined.AccountBalanceWallet
                    NavSection.ADMIN_HUB -> Icons.Outlined.Shield
                }
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onSelectSection(section) },
                    icon = {
                        if (section == NavSection.ORDERS && cartItemCount > 0) {
                            BadgedBox(badge = {
                                Badge(containerColor = ForestGreen) {
                                    Text("$cartItemCount", color = PureWhite)
                                }
                            }) {
                                Icon(imageVector = icon, contentDescription = section.label)
                            }
                        } else {
                            Icon(imageVector = icon, contentDescription = section.label)
                        }
                    },
                    label = {
                        Text(
                            text = section.label,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = SoftSage,
                        selectedIconColor = ForestGreen,
                        selectedTextColor = ForestGreen,
                        unselectedIconColor = SecondaryMuted,
                        unselectedTextColor = SecondaryMuted
                    ),
                    modifier = Modifier.testTag("nav_btn_${section.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
fun WhatsAppShareDialog(
    order: OrderEntity,
    items: List<OrderItemEntity>,
    formattedMessage: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(icon = Icons.Outlined.Share)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "VJ Arokya WhatsApp Bill",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Bilingual Invoice • Product-wise Retailer Margin",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryMuted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SoftSage),
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Total Cash Collected:",
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                            Text(
                                text = "₹${order.totalAmount}",
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen,
                                fontSize = 16.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Retailer Arokya Margin / Profit:",
                                fontWeight = FontWeight.Medium,
                                color = AlertAmber,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "₹${order.totalRetailerMargin}",
                                fontWeight = FontWeight.SemiBold,
                                color = AlertAmber,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Bilingual WhatsApp Bill Preview:",
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryMuted,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WarmOffWhite,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = formattedMessage,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = PrimaryInk,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, formattedMessage)
                        setPackage("com.whatsapp")
                    }
                    try {
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        val shareIntent = Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, formattedMessage)
                            },
                            "Share VJ Arokya Bill with Retailer via WhatsApp"
                        )
                        context.startActivity(shareIntent)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("send_whatsapp_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = PureWhite
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share on WhatsApp", color = PureWhite, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("VJ-Bill-${order.id}", formattedMessage)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(context, "VJ Bill copied to clipboard!", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("copy_bill_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = ForestGreen,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy Text", color = ForestGreen, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
