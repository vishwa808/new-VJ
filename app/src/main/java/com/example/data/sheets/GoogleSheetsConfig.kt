package com.example.data.sheets

import android.content.Context
import org.json.JSONArray

object GoogleSheetsConfig {
    const val SHEETS_SCOPE = "https://www.googleapis.com/auth/spreadsheets"
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    val SHEETS_ONLY_SCOPES = listOf(SHEETS_SCOPE)
    val ALL_WORKSPACE_SCOPES = SHEETS_ONLY_SCOPES

    const val DEFAULT_WORKBOOK_TITLE = "VJ Agency Live Orders"
    const val DEFAULT_TIMEZONE = "Asia/Kolkata"
    const val UNSET_VALUE = "UNSET"
    const val CONFIG_DOC_ID = "google_sheets"
    const val ORDERS_TAB = "Orders"
    const val ORDER_ITEMS_TAB = "Order_Items"
    const val STOCK_SUMMARY_TAB = "Stock_Summary"
    const val CASH_CLOSING_TAB = "Cash_Closing"

    val ORDERS_HEADERS = listOf(
        "Order ID",
        "Order Date/Time",
        "Shop ID",
        "Shop Name",
        "Staff ID",
        "Staff Name",
        "Route",
        "Items Summary",
        "Total (INR)",
        "Cash Collected (INR)",
        "Payment Mode",
        "Order Status",
        "Delivery Status",
        "Last Updated"
    )

    val ORDER_ITEMS_HEADERS = listOf(
        "Order ID",
        "Product ID",
        "Product Name",
        "SKU",
        "Quantity",
        "Unit",
        "Line Total (INR)"
    )

    val STOCK_SUMMARY_HEADERS = listOf(
        "Product ID",
        "SKU",
        "Product Name",
        "Current Crates",
        "Total Units",
        "Van Transit Crates",
        "Inward Added Crates",
        "Order Deducted Crates",
        "Status",
        "Latest Batch"
    )

    val CASH_CLOSING_HEADERS = listOf(
        "Closing ID",
        "Date",
        "Staff ID",
        "Staff Name",
        "Total Orders",
        "Expected Cash (INR)",
        "Counted Cash (INR)",
        "Variance (INR)",
        "Locked"
    )
}

data class GoogleSheetsWorkbookConfig(
    val spreadsheetId: String,
    val spreadsheetTitle: String = GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE,
    val spreadsheetUrl: String = "https://docs.google.com/spreadsheets/d/$spreadsheetId",
    val connectedEmail: String = "",
    val syncedOrderCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val sheetWebhookUrl: String = ""
)

sealed class GoogleSheetsConnectionState {
    data object NeedsSetup : GoogleSheetsConnectionState()
    data object Connecting : GoogleSheetsConnectionState()
    data class Connected(
        val workbook: GoogleSheetsWorkbookConfig,
        val lastSyncAt: Long = System.currentTimeMillis(),
        val latencyMs: Long = 0L
    ) : GoogleSheetsConnectionState()
    data class Syncing(val workbook: GoogleSheetsWorkbookConfig) : GoogleSheetsConnectionState()
    data class Error(
        val message: String,
        val workbook: GoogleSheetsWorkbookConfig? = null,
        val timestamp: Long = System.currentTimeMillis()
    ) : GoogleSheetsConnectionState()
}

data class SheetOrderRow(
    val rowNumber: Int,
    val orderId: String,
    val orderDateTime: String,
    val shopId: String,
    val shopName: String,
    val staffId: String,
    val staffName: String,
    val route: String,
    val itemsSummary: String,
    val totalAmount: Double,
    val cashCollected: Double,
    val paymentMode: String,
    val orderStatus: String,
    val deliveryStatus: String,
    val lastUpdated: String
)

data class GoogleSheetsSyncSummary(
    val workbook: GoogleSheetsWorkbookConfig,
    val pushedCount: Int,
    val pulledRows: List<SheetOrderRow>,
    val totalSheetOrders: Int,
    val latencyMs: Long,
    val failedCount: Int = 0,
    val lastError: String? = null
)

class GoogleSheetsPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSheetWebhookUrl(): String {
        if (prefs.contains(KEY_SHEET_WEBHOOK_URL)) {
            val saved = prefs.getString(KEY_SHEET_WEBHOOK_URL, "")?.trim().orEmpty()
            return if (saved.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) "" else saved
        }
        val buildConfigUrl = com.example.BuildConfig.SHEET_WEBHOOK_URL.trim()
        if (!buildConfigUrl.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true) &&
            (buildConfigUrl.startsWith("http://", ignoreCase = true) ||
                buildConfigUrl.startsWith("https://", ignoreCase = true))
        ) {
            return buildConfigUrl
        }
        return ""
    }

    fun isWebhookConfigured(): Boolean = getSheetWebhookUrl().isNotBlank()

    fun saveSheetWebhookUrl(url: String) {
        val trimmed = url.trim()
        val clean = if (trimmed.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) "" else trimmed
        prefs.edit().putString(KEY_SHEET_WEBHOOK_URL, clean).apply()
    }

    fun getWorkbookConfig(): GoogleSheetsWorkbookConfig? {
        val id = prefs.getString(KEY_SPREADSHEET_ID, null)?.trim().orEmpty()
        val webhookUrl = getSheetWebhookUrl()
        if (id.isEmpty() && webhookUrl.isEmpty()) return null
        val effectiveId = id.ifEmpty { WEBHOOK_VIRTUAL_SPREADSHEET_ID }
        val title = prefs.getString(KEY_SPREADSHEET_TITLE, null)?.takeIf { it.isNotBlank() }
            ?: if (id.isEmpty()) "Apps Script Webhook Sheet" else GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE
        val url = prefs.getString(KEY_SPREADSHEET_URL, null)?.takeIf { it.isNotBlank() }
            ?: if (id.isEmpty()) webhookUrl else "https://docs.google.com/spreadsheets/d/$id"
        val email = prefs.getString(KEY_CONNECTED_EMAIL, "") ?: ""
        val syncedCount = prefs.getInt(KEY_SYNCED_COUNT, 0)
        val updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L)
        return GoogleSheetsWorkbookConfig(
            spreadsheetId = effectiveId,
            spreadsheetTitle = title,
            spreadsheetUrl = url,
            connectedEmail = email,
            syncedOrderCount = syncedCount,
            updatedAt = updatedAt,
            sheetWebhookUrl = webhookUrl
        )
    }

    fun saveWorkbookConfig(config: GoogleSheetsWorkbookConfig) {
        val cleanWebhook = config.sheetWebhookUrl.trim()
        prefs.edit().apply {
            putString(KEY_SPREADSHEET_ID, config.spreadsheetId)
            putString(KEY_SPREADSHEET_TITLE, config.spreadsheetTitle)
            putString(KEY_SPREADSHEET_URL, config.spreadsheetUrl)
            putString(KEY_CONNECTED_EMAIL, config.connectedEmail)
            putInt(KEY_SYNCED_COUNT, config.syncedOrderCount)
            putLong(KEY_UPDATED_AT, config.updatedAt)
            if (cleanWebhook.isNotBlank()) {
                putString(KEY_SHEET_WEBHOOK_URL, cleanWebhook)
            }
        }.apply()
    }

    fun getSyncedOrderIds(): Set<String> {
        val raw = prefs.getString(KEY_SYNCED_ORDER_IDS, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i, "")
                    if (value.isNotBlank()) add(value)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun markOrderSynced(orderId: String) {
        if (orderId.isBlank()) return
        val current = getSyncedOrderIds().toMutableSet()
        if (current.add(orderId)) {
            val arr = JSONArray()
            current.forEach { arr.put(it) }
            prefs.edit().putString(KEY_SYNCED_ORDER_IDS, arr.toString()).apply()
        }
    }

    fun markOrdersSynced(orderIds: Collection<String>) {
        if (orderIds.isEmpty()) return
        val current = getSyncedOrderIds().toMutableSet()
        var changed = false
        orderIds.forEach { id ->
            if (id.isNotBlank() && current.add(id)) changed = true
        }
        if (changed) {
            val arr = JSONArray()
            current.forEach { arr.put(it) }
            prefs.edit().putString(KEY_SYNCED_ORDER_IDS, arr.toString()).apply()
        }
    }

    fun getSheetsRetryCount(eventId: String): Int {
        if (eventId.isBlank()) return 0
        val json = runCatching {
            org.json.JSONObject(prefs.getString(KEY_SHEETS_RETRY_COUNTS, "{}").orEmpty().ifBlank { "{}" })
        }.getOrNull() ?: return 0
        return json.optInt(eventId, 0).coerceAtLeast(0)
    }

    fun incrementSheetsRetryCount(eventId: String): Int {
        if (eventId.isBlank()) return 0
        val json = runCatching {
            org.json.JSONObject(prefs.getString(KEY_SHEETS_RETRY_COUNTS, "{}").orEmpty().ifBlank { "{}" })
        }.getOrNull() ?: org.json.JSONObject()
        val next = json.optInt(eventId, 0).coerceAtLeast(0) + 1
        json.put(eventId, next)
        prefs.edit().putString(KEY_SHEETS_RETRY_COUNTS, json.toString()).apply()
        return next
    }

    fun saveSheetsLastError(eventId: String, error: String) {
        if (eventId.isBlank()) return
        val json = runCatching {
            org.json.JSONObject(prefs.getString(KEY_SHEETS_LAST_ERRORS, "{}").orEmpty().ifBlank { "{}" })
        }.getOrNull() ?: org.json.JSONObject()
        json.put(eventId, GoogleSheetsOAuthHelper.redactSensitiveText(error).take(300))
        prefs.edit().putString(KEY_SHEETS_LAST_ERRORS, json.toString()).apply()
    }

    fun getSheetsLastError(eventId: String): String? {
        if (eventId.isBlank()) return null
        val json = runCatching {
            org.json.JSONObject(prefs.getString(KEY_SHEETS_LAST_ERRORS, "{}").orEmpty().ifBlank { "{}" })
        }.getOrNull() ?: return null
        return json.optString(eventId, "").takeIf { it.isNotBlank() }
    }

    fun clearSheetsRetryState(eventId: String) {
        if (eventId.isBlank()) return
        val counts = runCatching {
            org.json.JSONObject(prefs.getString(KEY_SHEETS_RETRY_COUNTS, "{}").orEmpty().ifBlank { "{}" })
        }.getOrNull() ?: org.json.JSONObject()
        val errors = runCatching {
            org.json.JSONObject(prefs.getString(KEY_SHEETS_LAST_ERRORS, "{}").orEmpty().ifBlank { "{}" })
        }.getOrNull() ?: org.json.JSONObject()
        counts.remove(eventId)
        errors.remove(eventId)
        prefs.edit()
            .putString(KEY_SHEETS_RETRY_COUNTS, counts.toString())
            .putString(KEY_SHEETS_LAST_ERRORS, errors.toString())
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val WEBHOOK_VIRTUAL_SPREADSHEET_ID = "apps-script-webhook"
        private const val PREFS_NAME = "vj_google_sheets_prefs"
        private const val KEY_SPREADSHEET_ID = "spreadsheet_id"
        private const val KEY_SPREADSHEET_TITLE = "spreadsheet_title"
        private const val KEY_SPREADSHEET_URL = "spreadsheet_url"
        private const val KEY_CONNECTED_EMAIL = "connected_email"
        private const val KEY_SYNCED_COUNT = "synced_count"
        private const val KEY_UPDATED_AT = "updated_at"
        private const val KEY_SYNCED_ORDER_IDS = "synced_order_ids"
        private const val KEY_SHEET_WEBHOOK_URL = "sheet_webhook_url"
        private const val KEY_SHEETS_RETRY_COUNTS = "sheets_outbox_retry_counts"
        private const val KEY_SHEETS_LAST_ERRORS = "sheets_outbox_last_errors"
    }
}
