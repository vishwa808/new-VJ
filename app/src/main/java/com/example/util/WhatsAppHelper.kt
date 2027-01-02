package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.data.repository.CartItem
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class WhatsAppLaunchResult {
    data object Success : WhatsAppLaunchResult()
    data class Failure(val reason: String) : WhatsAppLaunchResult()
}

/**
 * WhatsApp Share & Direct Customer Invoicing Service for VJ AGENCY.
 *
 * Official VJ AGENCY Business WhatsApp: +91 79047 46001
 *
 * Capabilities:
 * 1. Generates structured, bilingual (English & Tamil) bill summaries for current orders & confirmed invoices.
 * 2. Formats itemized breakdowns with quantities, unit rates, MRP, line totals, and retailer margins.
 * 3. Triggers direct WhatsApp click-to-chat intent for the customer's phone number.
 * 4. Enables dispatch/routing through the official VJ AGENCY business WhatsApp (+91 79047 46001).
 * 5. Provides seamless fallback to standard WhatsApp share / chooser if direct package fails.
 */
object WhatsAppHelper {

    /**
     * Official VJ AGENCY Business WhatsApp Number (Raw international format: 917904746001).
     * Used for official correspondence, customer service, and dispatch across all devices.
     */
    const val BUSINESS_WHATSAPP_NUMBER: String = "917904746001"
    const val BUSINESS_WHATSAPP_DISPLAY: String = "+91 79047 46001"

    /**
     * Sanitizes and formats an Indian mobile number into standard international format without '+' (e.g. 917904746001)
     * Returns null if the number does not contain a valid 10-digit mobile number.
     */
    fun formatIndianMobileNumber(raw: String): String? {
        val digitsOnly = raw.replace(Regex("[^0-9]"), "")
        return when {
            digitsOnly.length == 10 -> "91$digitsOnly"
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> "91" + digitsOnly.substring(1)
            digitsOnly.length == 12 && digitsOnly.startsWith("91") -> digitsOnly
            digitsOnly.length > 10 && digitsOnly.startsWith("91") -> digitsOnly.take(12)
            else -> null
        }
    }

    /**
     * Generates a structured, professional text summary for a confirmed order invoice.
     * Incorporates VJ AGENCY branding, official business WhatsApp contact, itemized rates,
     * retailer margin calculation, and delivery details.
     */
    fun generateStructuredOrderSummary(
        order: OrderEntity,
        items: List<OrderItemEntity>,
        shop: ShopEntity? = null,
        businessWhatsApp: String = BUSINESS_WHATSAPP_DISPLAY
    ): String {
        val sdf = SimpleDateFormat("dd-MM-yyyy, hh:mm a", Locale.getDefault())
        val dateFormatted = sdf.format(Date(order.createdAt))

        val customerOwner = shop?.ownerName ?: "Authorized Retailer"
        val customerPhone = shop?.phone ?: "Registered Shop"

        val sb = StringBuilder()
        sb.appendLine("════════════════════════════════")
        sb.appendLine("🥛 *VJ AGENCY — AROKYA DAIRY*")
        sb.appendLine("🏢 HAPL Authorized Dairy Distributor")
        sb.appendLine("📲 *Business WhatsApp: $businessWhatsApp*")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("🧾 *BILL NO:* #${order.id.takeLast(10)}")
        sb.appendLine("📅 *DATE & TIME:* $dateFormatted")
        sb.appendLine("🏪 *RETAILER:* ${order.shopName}")
        sb.appendLine("👤 *CUSTOMER / OWNER:* $customerOwner ($customerPhone)")
        sb.appendLine("🚚 *DELIVERY EXECUTIVE:* ${order.staffName}")
        sb.appendLine("💵 *PAYMENT MODE:* CASH ONLY (100% Paid on Delivery)")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("📦 *ITEMS DELIVERED / விநியோகம்:*\n")

        var totalQty = 0
        items.forEachIndexed { index, itm ->
            totalQty += itm.quantity
            val marginPerUnit = (itm.mrp - itm.sellingPrice).coerceAtLeast(0.0)
            val marginPercent = if (itm.mrp > 0) (marginPerUnit / itm.mrp) * 100 else 0.0
            val lineMargin = marginPerUnit * itm.quantity

            val variantSuffix = if (!itm.variantName.isNullOrBlank()) " (${itm.variantName})" else ""
            sb.appendLine("${index + 1}. *${itm.productName}$variantSuffix*")
            sb.appendLine("   • Unit: ${itm.unit} | SKU: ${itm.sku}")
            sb.appendLine("   • Qty: *${itm.quantity}* | Rate: ₹${String.format(Locale.US, "%.2f", itm.sellingPrice)} (MRP: ₹${String.format(Locale.US, "%.2f", itm.mrp)})")
            sb.appendLine("   • Subtotal: *₹${String.format(Locale.US, "%,.2f", itm.lineTotal)}*")
            sb.appendLine("   • 💰 *Your Retailer Margin:* ₹${String.format(Locale.US, "%,.2f", lineMargin)} (${String.format(Locale.US, "%.1f", marginPercent)}%)\n")
        }

        sb.appendLine("════════════════════════════════")
        sb.appendLine("📦 *TOTAL PACKS / CRATES:* $totalQty Units")
        sb.appendLine("💰 *TOTAL BILL AMOUNT:* *₹${String.format(Locale.US, "%,.2f", order.totalAmount)}*")
        sb.appendLine("💵 *CASH RECEIVED:* ₹${String.format(Locale.US, "%,.2f", order.cashReceived)}")
        val balance = (order.totalAmount - order.cashReceived).coerceAtLeast(0.0)
        sb.appendLine("⚖️ *OUTSTANDING BALANCE:* ₹${String.format(Locale.US, "%,.2f", balance)}")
        sb.appendLine("🎉 *TOTAL RETAILER PROFIT:* ₹${String.format(Locale.US, "%,.2f", order.totalRetailerMargin)}")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("📲 *VJ AGENCY HELPLINE / WHATSAPP:*")
        sb.appendLine("   *$businessWhatsApp*")
        sb.appendLine("   (Send your next day order before 8:00 PM)")
        sb.appendLine("💳 *UPI ID:* vjagency@upi")
        sb.appendLine("❄️ *Keep Milk & Dairy Products Below 4°C*")
        sb.appendLine(com.example.data.config.AppRemoteConfigManager.whatsappBillFooterText())
        sb.appendLine("════════════════════════════════")

        return sb.toString()
    }

    /**
     * Generates a structured summary for the CURRENT live cart before final submission.
     * Allows staff to preview or share the tentative order quote with the customer on WhatsApp.
     */
    fun generateCartStructuredSummary(
        shop: ShopEntity?,
        staffName: String,
        cartItems: List<CartItem>,
        businessWhatsApp: String = BUSINESS_WHATSAPP_DISPLAY
    ): String {
        val sdf = SimpleDateFormat("dd-MM-yyyy, hh:mm a", Locale.getDefault())
        val dateFormatted = sdf.format(Date())

        val customerName = shop?.name ?: "Valued Retailer"
        val ownerName = shop?.ownerName ?: "Store Owner"
        val phone = shop?.phone ?: "N/A"

        val sb = StringBuilder()
        sb.appendLine("════════════════════════════════")
        sb.appendLine("🥛 *VJ AGENCY — ORDER BILL ESTIMATE*")
        sb.appendLine("🏢 HAPL Authorized Arokya Distributor")
        sb.appendLine("📲 *Business WhatsApp: $businessWhatsApp*")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("📅 *DATE & TIME:* $dateFormatted")
        sb.appendLine("🏪 *RETAILER:* $customerName")
        sb.appendLine("👤 *CUSTOMER / OWNER:* $ownerName ($phone)")
        sb.appendLine("🚚 *DELIVERY EXECUTIVE:* $staffName")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("🛒 *CURRENT ORDER ITEMS:*\n")

        var grandTotal = 0.0
        var totalMargin = 0.0
        var totalQty = 0

        cartItems.forEachIndexed { index, itm ->
            grandTotal += itm.lineTotal
            totalMargin += itm.lineRetailerMargin
            totalQty += itm.quantity

            val marginPerUnit = (itm.effectiveMrp - itm.effectiveUnitPrice).coerceAtLeast(0.0)
            val marginPercent = if (itm.effectiveMrp > 0) (marginPerUnit / itm.effectiveMrp) * 100 else 0.0
            val variantSuffix = if (itm.variant != null) " (${itm.variant.variantName})" else ""

            sb.appendLine("${index + 1}. *${itm.product.name}$variantSuffix*")
            sb.appendLine("   • Unit Type: *${itm.unitType}* (Qty: ${itm.quantity}) | SKU: ${itm.effectiveSku}")
            sb.appendLine("   • Rate: ₹${String.format(Locale.US, "%.2f", itm.effectiveUnitPrice)} | MRP: ₹${String.format(Locale.US, "%.2f", itm.effectiveMrp)}")
            sb.appendLine("   • Amount: *₹${String.format(Locale.US, "%,.2f", itm.lineTotal)}*")
            sb.appendLine("   • 💰 Retailer Margin: ₹${String.format(Locale.US, "%,.2f", itm.lineRetailerMargin)} (${String.format(Locale.US, "%.1f", marginPercent)}%)\n")
        }

        sb.appendLine("════════════════════════════════")
        sb.appendLine("📦 *TOTAL UNITS / CRATES:* $totalQty")
        sb.appendLine("💰 *ESTIMATED TOTAL AMOUNT:* *₹${String.format(Locale.US, "%,.2f", grandTotal)}*")
        sb.appendLine("🎉 *ESTIMATED RETAILER MARGIN:* ₹${String.format(Locale.US, "%,.2f", totalMargin)}")
        sb.appendLine("💵 *PAYMENT TERMS:* Immediate Cash on Delivery")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("📲 *VJ AGENCY OFFICIAL WHATSAPP:*")
        sb.appendLine("   *$businessWhatsApp*")
        sb.appendLine("💳 *UPI ID:* vjagency@upi")
        sb.appendLine("🙏 *நன்றி! (Thank You for Choosing VJ Agency)*")
        sb.appendLine("════════════════════════════════")

        return sb.toString()
    }

    /**
     * Triggers the WhatsApp intent targeting the customer's phone number directly.
     * If the customer's phone number is invalid, falls back to the generic WhatsApp chooser.
     */
    fun shareOrderToCustomer(
        context: Context,
        customerPhone: String?,
        message: String
    ): WhatsAppLaunchResult {
        val cleanPhone = customerPhone?.let { formatIndianMobileNumber(it) }
        if (cleanPhone != null) {
            return openRetailerChat(context, cleanPhone, message)
        }
        // Fallback: If customer phone is absent or invalid, trigger generic WhatsApp share
        return shareViaWhatsAppIntent(context, message)
    }

    /**
     * Opens WhatsApp specifically for the registered retailer's mobile number with prefilled message.
     * Guarantees the message is sent directly to the selected retailer rather than a generic share target.
     */
    fun openRetailerChat(context: Context, rawPhone: String, message: String): WhatsAppLaunchResult {
        val formattedPhone = formatIndianMobileNumber(rawPhone)
            ?: return WhatsAppLaunchResult.Failure("Invalid mobile number format for customer: '$rawPhone'. Must be a valid 10-digit mobile number.")

        return try {
            val encodedMessage = URLEncoder.encode(message, "UTF-8")
            val url = "https://api.whatsapp.com/send?phone=$formattedPhone&text=$encodedMessage"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            try {
                context.startActivity(intent)
                WhatsAppLaunchResult.Success
            } catch (e: Exception) {
                // If standard WhatsApp package not installed or fails, try WhatsApp Business or generic browser handler
                val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                WhatsAppLaunchResult.Success
            }
        } catch (e: Exception) {
            WhatsAppLaunchResult.Failure("Could not open WhatsApp: ${e.localizedMessage ?: "Application unavailable"}")
        }
    }

    /**
     * Sends the structured bill summary to the VJ AGENCY Official Business WhatsApp (+91 79047 46001).
     * Allows drivers/staff to report confirmed orders back to HQ dispatch instantly.
     */
    fun shareToBusinessWhatsApp(context: Context, message: String): WhatsAppLaunchResult {
        return openRetailerChat(context, BUSINESS_WHATSAPP_NUMBER, message)
    }

    /**
     * Triggers a standard Android ACTION_SEND intent targeting WhatsApp or general share sheet.
     */
    fun shareViaWhatsAppIntent(context: Context, message: String): WhatsAppLaunchResult {
        return try {
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, message)
                type = "text/plain"
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            try {
                context.startActivity(sendIntent)
                WhatsAppLaunchResult.Success
            } catch (_: Exception) {
                // If direct WhatsApp package intent fails, open Android System Chooser
                val chooserIntent = Intent.createChooser(
                    Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, message)
                        type = "text/plain"
                    },
                    "Share Order Bill via..."
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooserIntent)
                WhatsAppLaunchResult.Success
            }
        } catch (e: Exception) {
            WhatsAppLaunchResult.Failure("Could not launch share sheet: ${e.localizedMessage}")
        }
    }

    /**
     * Generates a bilingual English/Tamil Daily Cash Handover Slip for end-of-day cash
     * reconciliation sent directly to VJ AGENCY Business WhatsApp (+91 79047 46001).
     */
    fun generateDailyClosingHandoverSummary(
        closing: com.example.data.model.DailyClosingEntity,
        routeName: String = "",
        businessWhatsApp: String = BUSINESS_WHATSAPP_DISPLAY
    ): String {
        val sdf = SimpleDateFormat("dd-MM-yyyy, hh:mm a", Locale.getDefault())
        val closedTime = sdf.format(Date(closing.closedAt))
        val varianceLabel = when {
            closing.variance < -0.5 -> "SHORTAGE ₹${String.format(Locale.US, "%,.2f", kotlin.math.abs(closing.variance))}"
            closing.variance > 0.5 -> "SURPLUS +₹${String.format(Locale.US, "%,.2f", closing.variance)}"
            else -> "EXACT MATCH (₹0.00)"
        }
        val statusLabel = if (closing.handoverStatus == "VERIFIED_LOCKED") {
            "VERIFIED & LOCKED (${closing.verifiedByAdminName.ifBlank { "Admin" }})"
        } else {
            "PENDING ADMIN SIGN-OFF"
        }

        val sb = StringBuilder()
        sb.appendLine("════════════════════════════════")
        sb.appendLine("💵 *VJ AGENCY — DAILY CASH HANDOVER*")
        sb.appendLine("📋 தினசரி பணம் ஒப்படைப்பு அறிக்கை")
        sb.appendLine("════════════════════════════════")
        sb.appendLine("📅 *DATE:* ${closing.dateStr} ($closedTime)")
        sb.appendLine("🚚 *STAFF:* ${closing.staffName} (${closing.staffId})")
        if (routeName.isNotBlank()) {
            sb.appendLine("🗺️ *ROUTE:* $routeName")
        }
        sb.appendLine("🔐 *STATUS:* $statusLabel")
        sb.appendLine("────────────────────────────────")
        sb.appendLine("🧾 *Total Bills:* ${closing.totalOrders}")
        sb.appendLine("💰 *Expected Cash:* ₹${String.format(Locale.US, "%,.2f", closing.totalExpectedCash)}")
        sb.appendLine("💵 *Counted Cash:* ₹${String.format(Locale.US, "%,.2f", closing.actualCountedCash)}")
        sb.appendLine("⚖️ *Variance:* *$varianceLabel*")
        sb.appendLine("────────────────────────────────")
        sb.appendLine("🧮 *DENOMINATION BREAKDOWN:*")
        sb.appendLine("   • ₹500 × ${closing.count500} = ₹${closing.count500 * 500}")
        sb.appendLine("   • ₹200 × ${closing.count200} = ₹${closing.count200 * 200}")
        sb.appendLine("   • ₹100 × ${closing.count100} = ₹${closing.count100 * 100}")
        sb.appendLine("   • ₹50  × ${closing.count50} = ₹${closing.count50 * 50}")
        sb.appendLine("   • ₹20  × ${closing.count20} = ₹${closing.count20 * 20}")
        sb.appendLine("   • ₹10  × ${closing.count10} = ₹${closing.count10 * 10}")
        sb.appendLine("   • Coins = ₹${closing.countCoins}")
        if (closing.notes.isNotBlank()) {
            sb.appendLine("────────────────────────────────")
            sb.appendLine("📝 *NOTES / REASON:* ${closing.notes}")
        }
        sb.appendLine("════════════════════════════════")
        sb.appendLine("📲 HQ WhatsApp: $businessWhatsApp")
        return sb.toString()
    }
}
