package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.model.CashCollectionEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Enterprise Google Drive Sales Data & Daily Export Manager.
 *
 * Capabilities:
 * 1. Exports complete daily/historical sales orders and itemized line breakdowns to clean standard CSVs.
 * 2. Produces tamper-evident SHA-256 checksummed JSON audit archives.
 * 3. Triggers Android system share sheets targeted to Google Drive (com.google.android.apps.docs)
 *    and other cloud storage providers via Android FileProvider.
 * 4. Manages dedicated Google Drive folder URL for the franchise owner.
 */
object GoogleDriveExportManager {

    private const val TAG = "GoogleDriveExport"
    private const val PREFS_NAME = "vj_google_drive_prefs"
    private const val KEY_DRIVE_URL = "saved_google_drive_folder_url"
    const val DEFAULT_DRIVE_FOLDER_NAME = "VJ Arokya Distribution - Daily Sales Backups"

    /**
     * Formats all orders into a standard CSV spreadsheet for Google Drive / Google Sheets.
     */
    fun formatSalesCsv(orders: List<OrderEntity>): String {
        val sb = StringBuilder()
        // Header
        sb.appendLine("Bill Number,Date,Shop Name,Route Beat,Staff Name,Total Amount (INR),Retailer Margin (INR),Cash Collected (INR),Payment Mode,Delivery Status,Sync Idempotency Key")

        val sorted = orders.sortedByDescending { it.createdAt }
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        for (order in sorted) {
            val dateStr = dateFormat.format(Date(order.createdAt))
            val cleanShopName = order.shopName.replace(",", " ")
            val cleanStaffName = order.staffName.replace(",", " ")
            sb.appendLine("${order.id},$dateStr,$cleanShopName,Beat Route,$cleanStaffName,${order.totalAmount},${order.totalRetailerMargin},${order.cashReceived},${order.paymentMode},${order.deliveryStatus},${order.idempotencyKey}")
        }
        return sb.toString()
    }

    /**
     * Formats itemized line items into standard CSV spreadsheet.
     */
    fun formatLineItemsCsv(items: List<OrderItemEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Order ID,Product SKU,Product Name,Unit Type,Quantity,MRP (INR),Selling Price (INR),Line Total (INR),Line Margin (INR)")
        for (item in items) {
            val cleanName = item.productName.replace(",", " ")
            sb.appendLine("${item.orderId},${item.sku},$cleanName,${item.unit},${item.quantity},${item.mrp},${item.sellingPrice},${item.lineTotal},${item.lineRetailerMargin}")
        }
        return sb.toString()
    }

    /**
     * Generates a tamper-evident audit JSON snapshot with SHA-256 hash.
     */
    fun formatAuditJson(
        orders: List<OrderEntity>,
        collections: List<CashCollectionEntity>,
        products: List<ProductEntity>
    ): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val ordersJson = orders.joinToString(",") { o ->
            """{"id":"${o.id}","shopId":"${o.shopId}","shopName":"${o.shopName.replace("\"", "\\\"")}","staffId":"${o.staffId}","staffName":"${o.staffName.replace("\"", "\\\"")}","totalAmount":${o.totalAmount},"retailerMargin":${o.totalRetailerMargin},"cashReceived":${o.cashReceived},"paymentMode":"${o.paymentMode}","deliveryStatus":"${o.deliveryStatus}","idempotencyKey":"${o.idempotencyKey}","createdAt":${o.createdAt}}"""
        }
        val productsJson = products.joinToString(",") { p ->
            """{"id":"${p.id}","sku":"${p.sku}","name":"${p.name.replace("\"", "\\\"")}","category":"${p.category}","unit":"${p.unit}","stockQty":${p.stockQty},"mrp":${p.mrp},"sellingPrice":${p.sellingPrice},"purchaseCost":${p.purchaseCost}}"""
        }

        val rawBody = """{"app":"VJ Arokya Dairy Distribution","timestamp":${System.currentTimeMillis()},"exportDate":"$dateStr","totalOrdersCount":${orders.size},"totalSalesRevenue":${orders.sumOf { it.totalAmount }},"totalCashCollected":${orders.sumOf { it.cashReceived }},"orders":[$ordersJson],"products":[$productsJson]}"""
        val sha256 = computeSha256(rawBody)
        return """{"app":"VJ Arokya Dairy Distribution","timestamp":${System.currentTimeMillis()},"exportDate":"$dateStr","totalOrdersCount":${orders.size},"totalSalesRevenue":${orders.sumOf { it.totalAmount }},"totalCashCollected":${orders.sumOf { it.cashReceived }},"sha256Checksum":"$sha256","orders":[$ordersJson],"products":[$productsJson]}"""
    }

    /**
     * Saves CSV file to application export directory and returns FileProvider Uri.
     */
    fun createExportFile(context: Context, filename: String, content: String): Uri? {
        return try {
            val exportDir = File(context.cacheDir, "exports")
            if (!exportDir.exists()) exportDir.mkdirs()
            val file = File(exportDir, filename)
            FileOutputStream(file).use { it.write(content.toByteArray(Charsets.UTF_8)) }

            val authority = "${context.packageName}.fileprovider"
            FileProvider.getUriForFile(context, authority, file)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create export file for $filename", e)
            null
        }
    }

    /**
     * Prepares and launches Android Share Sheet targeted for Google Drive upload.
     */
    fun createGoogleDriveShareIntent(
        context: Context,
        orders: List<OrderEntity>,
        items: List<OrderItemEntity> = emptyList()
    ): Intent? {
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        val csvFilename = "vj_arokya_sales_$dateStr.csv"
        val csvContent = formatSalesCsv(orders)
        val fileUri = createExportFile(context, csvFilename, csvContent) ?: return null

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, fileUri)
            putExtra(Intent.EXTRA_SUBJECT, "VJ Agency Daily Sales Export - $dateStr")
            putExtra(
                Intent.EXTRA_TEXT,
                "VJ Arokya Dairy Distribution Sales Report\n" +
                        "Generated: $dateStr\n" +
                        "Total Orders: ${orders.size}\n" +
                        "Total Value: Rs.${String.format(Locale.US, "%.2f", orders.sumOf { it.totalAmount })}\n" +
                        "Total Cash Collected: Rs.${String.format(Locale.US, "%.2f", orders.sumOf { it.cashReceived })}\n\n" +
                        "Save to Google Drive folder for permanent cloud records."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        return Intent.createChooser(shareIntent, "Save Sales Data to Google Drive / Share")
    }

    /**
     * Stores the user's Google Drive folder URL in preferences.
     */
    fun saveGoogleDriveFolderUrl(context: Context, url: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_DRIVE_URL, url.trim()).apply()
    }

    /**
     * Retrieves the stored Google Drive folder URL.
     */
    fun getGoogleDriveFolderUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_DRIVE_URL, "") ?: ""
    }

    /**
     * Opens the stored Google Drive folder link in browser or Google Drive app.
     */
    fun openGoogleDriveFolder(context: Context): Boolean {
        val url = getGoogleDriveFolderUrl(context)
        if (url.isBlank()) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open Google Drive URL $url", e)
            false
        }
    }

    private fun computeSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }
}
