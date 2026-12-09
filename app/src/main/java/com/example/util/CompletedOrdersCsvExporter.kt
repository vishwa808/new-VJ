package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.ui.CompletedOrderHistoryRecord
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportedCsvFile(
    val file: File,
    val contentUri: Uri,
    val fileName: String,
    val rowCount: Int,
    val totalSales: Double,
    val totalCashCollected: Double,
    val totalBalanceDue: Double
)

/**
 * RFC-4180 compliant CSV exporter and Android FileProvider share helper for the
 * filtered Completed Order History list (WhatsApp, Email, and generic share sheet).
 * Uses app-private cacheDir/exports/ via FileProvider so ZERO storage permissions are needed.
 */
object CompletedOrdersCsvExporter {

    private const val TAG = "CompletedOrdersCsv"
    private const val EXPORT_SUBDIR = "exports"
    private const val UTF8_BOM = "\uFEFF"

    private val CSV_HEADERS = listOf(
        "Order ID",
        "Date & Time",
        "Shop Name",
        "Employee",
        "Staff ID",
        "Route",
        "Items Summary",
        "Total Amount (INR)",
        "Cash Collected (INR)",
        "Balance Due (INR)",
        "Payment Mode",
        "Order Status",
        "Delivery Status",
        "Data Source"
    )

    /**
     * Escapes a single CSV field per RFC 4180 and neutralizes spreadsheet formula injection
     * characters (=, +, -, @) when leading untrusted user-entered text.
     */
    fun escapeCsvField(raw: String): String {
        val sanitized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            val isNumeric = raw.toDoubleOrNull() != null
            if (isNumeric) raw else "'$raw"
        } else {
            raw
        }
        val needsQuotes = sanitized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) {
            "\"${sanitized.replace("\"", "\"\"")}\""
        } else {
            sanitized
        }
    }

    /**
     * Serializes the currently filtered Completed Order History records into RFC-4180 CSV text
     * with a clean summary footer row.
     */
    fun buildCompletedOrdersCsv(
        records: List<CompletedOrderHistoryRecord>,
        isAdminScope: Boolean,
        filterSummary: String,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()

        // Header row
        sb.append(CSV_HEADERS.joinToString(",") { escapeCsvField(it) })
        sb.append("\r\n")

        var totalSales = 0.0
        var totalCash = 0.0
        var totalDue = 0.0

        for (rec in records) {
            val due = (rec.totalAmount - rec.cashReceived).coerceAtLeast(0.0)
            totalSales += rec.totalAmount
            totalCash += rec.cashReceived
            totalDue += due

            val formattedDate = if (rec.createdAt > 0L) {
                dateTimeFormat.format(Date(rec.createdAt))
            } else {
                "Recorded in Sheet"
            }

            val row = listOf(
                rec.orderId,
                formattedDate,
                rec.shopName,
                rec.staffName.ifBlank { rec.staffId },
                rec.staffId,
                rec.route,
                rec.itemsSummary,
                formatAmount(rec.totalAmount),
                formatAmount(rec.cashReceived),
                formatAmount(due),
                rec.paymentMode,
                rec.status,
                rec.deliveryStatus,
                rec.source.label
            )
            sb.append(row.joinToString(",") { escapeCsvField(it) })
            sb.append("\r\n")
        }

        // Summary footer row
        val scopeLabel = if (isAdminScope) "Admin Scope" else "Staff Scope"
        val cleanFilter = filterSummary.ifBlank { "All Filtered Orders" }
        val summaryRow = listOf(
            "TOTAL (${records.size} orders)",
            dateTimeFormat.format(Date(exportedAtMillis)),
            "$scopeLabel | $cleanFilter",
            "",
            "",
            "",
            "",
            formatAmount(totalSales),
            formatAmount(totalCash),
            formatAmount(totalDue),
            "",
            "",
            "",
            "VJ Agency Export"
        )
        sb.append(summaryRow.joinToString(",") { escapeCsvField(it) })
        sb.append("\r\n")

        return sb.toString()
    }

    /**
     * Generates a clean human-readable message to accompany the CSV file in WhatsApp or Email.
     */
    fun buildShareSummaryText(
        records: List<CompletedOrderHistoryRecord>,
        isAdminScope: Boolean,
        filterSummary: String
    ): String {
        val inrFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            maximumFractionDigits = 0
        }
        val totalSales = records.sumOf { it.totalAmount }
        val totalCash = records.sumOf { it.cashReceived }
        val totalDue = records.sumOf { (it.totalAmount - it.cashReceived).coerceAtLeast(0.0) }
        val scopeText = if (isAdminScope) "Admin (All Employees)" else "Employee Self-History"
        return buildString {
            appendLine("VJ Agency — Completed Order History (CSV Export)")
            appendLine("Scope: $scopeText")
            if (filterSummary.isNotBlank()) {
                appendLine("Filters: $filterSummary")
            }
            appendLine("Completed Orders: ${records.size}")
            appendLine("Total Sales: ${inrFormat.format(totalSales)}")
            appendLine("Cash Collected: ${inrFormat.format(totalCash)}")
            if (totalDue > 0.5) {
                appendLine("Balance Due: ${inrFormat.format(totalDue)}")
            }
            append("Attached CSV file is ready to open in Excel or Google Sheets.")
        }
    }

    /**
     * Writes the filtered completed orders list to a UTF-8 (with BOM) CSV file under
     * `cacheDir/exports/` and returns a FileProvider content URI ready for sharing.
     */
    fun exportFilteredCompletedOrdersToCsvFile(
        context: Context,
        records: List<CompletedOrderHistoryRecord>,
        isAdminScope: Boolean,
        filterSummary: String,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): Result<ExportedCsvFile> {
        if (records.isEmpty()) {
            return Result.failure(IllegalArgumentException("No completed orders available to export."))
        }
        return runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(exportedAtMillis))
            val scopePrefix = if (isAdminScope) "Admin" else "Staff"
            val fileName = "VJ_Completed_Orders_${scopePrefix}_$stamp.csv"

            val appContext = context.applicationContext
            val exportDir = File(appContext.cacheDir, EXPORT_SUBDIR).apply {
                if (!exists()) mkdirs()
            }
            val csvFile = File(exportDir, fileName)
            val csvBody = buildCompletedOrdersCsv(
                records = records,
                isAdminScope = isAdminScope,
                filterSummary = filterSummary,
                exportedAtMillis = exportedAtMillis
            )
            csvFile.writeText(UTF8_BOM + csvBody, Charsets.UTF_8)

            val authority = "${appContext.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(appContext, authority, csvFile)

            val totalSales = records.sumOf { it.totalAmount }
            val totalCash = records.sumOf { it.cashReceived }
            val totalDue = records.sumOf { (it.totalAmount - it.cashReceived).coerceAtLeast(0.0) }

            ExportedCsvFile(
                file = csvFile,
                contentUri = uri,
                fileName = fileName,
                rowCount = records.size,
                totalSales = totalSales,
                totalCashCollected = totalCash,
                totalBalanceDue = totalDue
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed exporting completed orders CSV: ${err.message}", err)
        }
    }

    /**
     * Shares the exported CSV directly to WhatsApp (or WhatsApp Business), gracefully falling back
     * to the Android system share sheet if WhatsApp is not installed on the device.
     * Returns true if launched directly in WhatsApp, false if fallback chooser was used.
     */
    fun shareCsvViaWhatsApp(
        context: Context,
        exported: ExportedCsvFile,
        summaryText: String
    ): Boolean {
        val whatsAppPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
        val targetPkg = whatsAppPackages.firstOrNull { pkg -> isPackageInstalled(context, pkg) }

        val sendIntent = buildCsvSendIntent(
            uri = exported.contentUri,
            subject = "VJ Agency Completed Orders (${exported.rowCount})",
            bodyText = summaryText
        )

        return if (targetPkg != null) {
            sendIntent.setPackage(targetPkg)
            runCatching {
                context.startActivity(sendIntent)
                true
            }.getOrElse {
                shareCsvViaOtherApps(context, exported, "Share Completed Orders CSV", summaryText)
                false
            }
        } else {
            shareCsvViaOtherApps(context, exported, "Share Completed Orders CSV", summaryText)
            false
        }
    }

    /**
     * Shares the exported CSV via Email clients (or Android share chooser with subject & attachment).
     */
    fun shareCsvViaEmail(
        context: Context,
        exported: ExportedCsvFile,
        subject: String,
        bodyText: String
    ): Boolean {
        val emailIntent = buildCsvSendIntent(
            uri = exported.contentUri,
            subject = subject,
            bodyText = bodyText
        ).apply {
            type = "text/csv"
        }
        val chooser = Intent.createChooser(emailIntent, "Email Completed Orders CSV").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed launching email share intent: ${err.message}")
        }.isSuccess
    }

    /**
     * Shares the exported CSV via Android's standard share sheet (WhatsApp, Gmail, Drive, Telegram, etc.).
     */
    fun shareCsvViaOtherApps(
        context: Context,
        exported: ExportedCsvFile,
        chooserTitle: String,
        summaryText: String
    ): Boolean {
        val sendIntent = buildCsvSendIntent(
            uri = exported.contentUri,
            subject = "VJ Agency Completed Orders (${exported.rowCount})",
            bodyText = summaryText
        )
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed launching share chooser: ${err.message}")
        }.isSuccess
    }

    private fun buildCsvSendIntent(
        uri: Uri,
        subject: String,
        bodyText: String
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, bodyText)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun formatAmount(amount: Double): String {
        return String.format(Locale.US, "%.2f", amount)
    }
}
