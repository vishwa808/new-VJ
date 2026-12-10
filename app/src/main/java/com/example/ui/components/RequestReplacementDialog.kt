package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestReplacementDialog(
    order: OrderEntity,
    viewModel: AgencyViewModel,
    onDismiss: () -> Unit
) {
    var orderItems by remember { mutableStateOf<List<OrderItemEntity>>(emptyList()) }
    var selectedItem by remember { mutableStateOf<OrderItemEntity?>(null) }
    var quantityStr by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("Damaged packaging during transit") }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(order.id) {
        orderItems = viewModel.getOrderItems(order.id)
        if (orderItems.isNotEmpty()) {
            selectedItem = orderItems.first()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(
                    icon = Icons.Outlined.Autorenew,
                    containerColor = AlertAmberBg,
                    iconTint = AlertAmber,
                    badgeSize = 36.dp,
                    iconSize = 20.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Request Replacement",
                    fontWeight = FontWeight.Bold,
                    color = PrimaryInk,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column {
                Text(
                    text = "Bill: ${order.id} • Shop: ${order.shopName}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = PrimaryInk
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Rule: Replacement against an already-paid original bill must NOT generate additional sales revenue or cash collection. Requires Admin Approval.",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (orderItems.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = menuExpanded,
                        onExpandedChange = { menuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedItem?.let { "${it.productName} (Delivered: ${it.quantity})" } ?: "Select product...",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Select Delivered Item") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuExpanded) },
                            shape = RoundedCornerShape(12.dp),
                            colors = AgencyInputDefaults.inputColors(),
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            orderItems.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text("${item.productName} (Qty: ${item.quantity})") },
                                    onClick = {
                                        selectedItem = item
                                        menuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = quantityStr,
                    onValueChange = { quantityStr = it },
                    label = { Text("Quantity to Replace *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth().testTag("replacement_qty_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason for Return / Replacement *") },
                    placeholder = { Text("e.g. Seal broken, transport leak, defective", color = SecondaryMuted) },
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth().testTag("replacement_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val item = selectedItem
                    val qty = quantityStr.toIntOrNull() ?: 1
                    if (item != null && qty > 0) {
                        viewModel.requestReplacement(
                            orderId = order.id,
                            shopId = order.shopId,
                            shopName = order.shopName,
                            productId = item.productId,
                            productName = item.productName,
                            quantity = qty,
                            reason = reason
                        )
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("submit_replacement_btn")
            ) {
                Text("Submit for Admin Approval", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryInk),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
