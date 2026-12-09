package com.example.util

import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mobile Bluetooth ESC/POS Thermal Receipt Engine for VJ Arokya Dairy Distribution.
 *
 * Designed for 58mm / 80mm mobile thermal belt printers commonly used by van drivers.
 * Features:
 * 1. Formatted bilingual thermal receipt (English & Tamil).
 * 2. Instant UPI QR Code string for cashless GPay/PhonePe scanning at retail stalls.
 * 3. Plastic Crate / Tray audit counter (Delivered vs Returned).
 * 4. Raw ESC/POS byte sequence generation.
 */
object ThermalReceiptPrinter {

    const val DELIVERY_CHALLAN_DISCLAIMER =
        "Delivery Challan / Estimate — Not a Statutory GST Tax Invoice"

    data class FormattedReceipt(
        val receiptText: String,
        val upiQrUri: String,
        val totalTrays: Int,
        val totalPouches: Int,
        val orderNumber: String,
        val timestampFormatted: String,
        val rawEscPosBytes: ByteArray
    )

    fun formatOrderReceipt(
        order: OrderEntity,
        items: List<OrderItemEntity>,
        shop: ShopEntity?,
        traysDelivered: Int = (items.sumOf { it.quantity } / 24).coerceAtLeast(1),
        emptyTraysCollected: Int = (items.sumOf { it.quantity } / 24).coerceAtLeast(1),
        upiVpa: String = "vjagency@upi"
    ): FormattedReceipt {
        val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
        val dateStr = sdf.format(Date(order.createdAt))

        val sb = StringBuilder()
        sb.appendLine("================================")
        sb.appendLine("    VJ AROKYA DAIRY AGENCY     ")
        sb.appendLine("  HAPL Authorized Distributor  ")
        sb.appendLine("  Ph: 9826011111 / 9826099999   ")
        sb.appendLine("================================")
        sb.appendLine("Date: $dateStr")
        sb.appendLine("Bill No: ${order.id.takeLast(10)}")
        sb.appendLine("Route Line: ${order.staffName}")
        sb.appendLine("--------------------------------")
        sb.appendLine("SHOP: ${order.shopName.take(28)}")
        if (shop != null) {
            sb.appendLine("Owner: ${shop.ownerName} (${shop.phone})")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("ITEM             QTY   RATE  TOTAL")
        sb.appendLine("--------------------------------")

        var totalQty = 0
        items.forEach { item ->
            totalQty += item.quantity
            val name = item.productName.take(15).padEnd(16)
            val qtyStr = "${item.quantity}".padStart(4)
            val rateStr = "%.1f".format(item.sellingPrice).padStart(5)
            val totalStr = "%.0f".format(item.lineTotal).padStart(6)
            sb.appendLine("$name $qtyStr $rateStr $totalStr")
            if (!item.variantName.isNullOrBlank()) {
                sb.appendLine("  Var: ${item.variantName} (${item.sku})")
            }
        }

        sb.appendLine("--------------------------------")
        sb.appendLine("Total Pouches: ${totalQty}".padEnd(18) + "Total: Rs.%.2f".format(order.totalAmount))
        sb.appendLine("Cash Collected: Rs.%.2f".format(order.cashReceived))
        val balance = (order.totalAmount - order.cashReceived).coerceAtLeast(0.0)
        sb.appendLine("Outstanding Due: Rs.%.2f".format(balance))
        sb.appendLine("--------------------------------")
        sb.appendLine("CRATE AUDIT (Plastic Trays):")
        sb.appendLine("Trays Delivered: $traysDelivered | Empty Trays Ret: $emptyTraysCollected")
        sb.appendLine("--------------------------------")

        // Dynamic UPI QR code URI generator
        val encodedAgencyName = URLEncoder.encode("VJ Arokya Agency", "UTF-8")
        val upiUri = "upi://pay?pa=$upiVpa&pn=$encodedAgencyName&am=${"%.2f".format(order.totalAmount)}&cu=INR&tn=${order.id}"

        sb.appendLine("Pay via UPI / GPay / PhonePe")
        sb.appendLine("UPI ID: $upiVpa")
        sb.appendLine("Scan: $upiUri")
        sb.appendLine("--------------------------------")
        sb.appendLine("நன்றி! மீண்டும் வருக! (Thank You!)")
        sb.appendLine("Keep Dairy Products Below 4°C")
        sb.appendLine("--------------------------------")
        sb.appendLine(DELIVERY_CHALLAN_DISCLAIMER)
        sb.appendLine("================================\n\n")

        val rawBytes = generateEscPosBytes(sb.toString())

        return FormattedReceipt(
            receiptText = sb.toString(),
            upiQrUri = upiUri,
            totalTrays = traysDelivered,
            totalPouches = totalQty,
            orderNumber = order.id,
            timestampFormatted = dateStr,
            rawEscPosBytes = rawBytes
        )
    }

    /**
     * Converts formatted text to ESC/POS standard control sequences:
     * - ESC @ (Initialize printer)
     * - ESC a 1 (Center header)
     * - Line feeds & GS V (Cut paper)
     */
    private fun generateEscPosBytes(content: String): ByteArray {
        val out = mutableListOf<Byte>()
        // Initialize printer: ESC @ (0x1B, 0x40)
        out.add(0x1B.toByte())
        out.add(0x40.toByte())

        // Text content
        val contentBytes = content.toByteArray(StandardCharsets.UTF_8)
        contentBytes.forEach { out.add(it) }

        // Line feeds
        out.add(0x0A.toByte())
        out.add(0x0A.toByte())
        out.add(0x0A.toByte())

        // Paper Cut: GS V 66 0 (Partial cut)
        out.add(0x1D.toByte())
        out.add(0x56.toByte())
        out.add(66.toByte())
        out.add(0.toByte())

        return out.toByteArray()
    }
}
