package com.example.data.sheets

import android.content.Context
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.stock.ProductStockFlowItem

class GoogleSheetsSyncRepository(
    context: Context,
    private val apiClient: GoogleSheetsApiClient = GoogleSheetsApiClient(),
    private val preferences: GoogleSheetsPreferences = GoogleSheetsPreferences(context)
) {
    fun getSavedWorkbook(): GoogleSheetsWorkbookConfig? = preferences.getWorkbookConfig()

    fun saveSharedWorkbook(config: GoogleSheetsWorkbookConfig) {
        preferences.saveWorkbookConfig(config)
    }

    fun getSyncedOrderIds(): Set<String> = preferences.getSyncedOrderIds()

    suspend fun ensureWorkbookConfigured(
        accessToken: String,
        connectedEmail: String = "",
        existingConfig: GoogleSheetsWorkbookConfig? = preferences.getWorkbookConfig()
    ): Result<GoogleSheetsWorkbookConfig> {
        if (existingConfig != null && existingConfig.spreadsheetId.isNotBlank()) {
            val updated = existingConfig.copy(
                connectedEmail = existingConfig.connectedEmail.ifBlank { connectedEmail }
            )
            preferences.saveWorkbookConfig(updated)
            return Result.success(updated)
        }
        val created = apiClient.createAgencySpreadsheet(
            accessToken = accessToken,
            title = GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE,
            connectedEmail = connectedEmail
        )
        created.onSuccess { preferences.saveWorkbookConfig(it) }
        return created
    }

    suspend fun pushOrderToSheet(
        context: Context,
        order: OrderEntity,
        items: List<OrderItemEntity>,
        route: String,
        explicitAccessToken: String? = null
    ): Result<Int> {
        val workbook = preferences.getWorkbookConfig()
            ?: return Result.failure(IllegalStateException("Google Sheet workbook not connected yet"))
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentAccessToken(context)
            ?: return Result.failure(IllegalStateException("Google Sheets OAuth session required"))

        val result = apiClient.appendOrUpsertOrderToSheet(
            accessToken = token,
            spreadsheetId = workbook.spreadsheetId,
            order = order,
            items = items,
            route = route
        )
        if (result.isSuccess) {
            preferences.markOrderSynced(order.id)
            val updatedCount = maxOf(workbook.syncedOrderCount, preferences.getSyncedOrderIds().size)
            preferences.saveWorkbookConfig(
                workbook.copy(
                    syncedOrderCount = updatedCount,
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            handleAuthFailureIf401(result.exceptionOrNull())
        }
        return result
    }

    suspend fun updateOrderStatusInSheet(
        context: Context,
        orderId: String,
        status: String,
        deliveryStatus: String,
        cashReceived: Double,
        fallbackOrder: OrderEntity? = null,
        fallbackItems: List<OrderItemEntity> = emptyList(),
        fallbackRoute: String = "Assigned Beat",
        explicitAccessToken: String? = null
    ): Result<Int> {
        val workbook = preferences.getWorkbookConfig()
            ?: return Result.failure(IllegalStateException("Google Sheet workbook not connected yet"))
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentAccessToken(context)
            ?: return Result.failure(IllegalStateException("Google Sheets OAuth session required"))

        val updateRes = apiClient.updateOrderStatusInSheet(
            accessToken = token,
            spreadsheetId = workbook.spreadsheetId,
            orderId = orderId,
            status = status,
            deliveryStatus = deliveryStatus,
            cashReceived = cashReceived
        )
        if (updateRes.isSuccess) {
            preferences.markOrderSynced(orderId)
            return updateRes
        }

        // If the order row wasn't created in the Sheet yet and we have full fallback entity, upsert it cleanly
        val err = updateRes.exceptionOrNull()
        handleAuthFailureIf401(err)
        if (err is IllegalStateException && fallbackOrder != null) {
            val upsertRes = apiClient.appendOrUpsertOrderToSheet(
                accessToken = token,
                spreadsheetId = workbook.spreadsheetId,
                order = fallbackOrder.copy(
                    status = status,
                    deliveryStatus = deliveryStatus,
                    cashReceived = cashReceived
                ),
                items = fallbackItems,
                route = fallbackRoute
            )
            if (upsertRes.isSuccess) {
                preferences.markOrderSynced(orderId)
            }
            return upsertRes
        }
        return updateRes
    }

    suspend fun syncAllOrdersWithSheet(
        context: Context,
        localOrders: List<OrderEntity>,
        itemsProvider: suspend (String) -> List<OrderItemEntity>,
        routeResolver: suspend (String) -> String,
        connectedEmail: String = "",
        explicitAccessToken: String? = null,
        stockFlows: List<ProductStockFlowItem> = emptyList(),
        closings: List<DailyClosingEntity> = emptyList()
    ): Result<GoogleSheetsSyncSummary> {
        val start = System.currentTimeMillis()
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentAccessToken(context)
            ?: return Result.failure(IllegalStateException("Google Sheets authorization needed"))

        val wbRes = ensureWorkbookConfigured(token, connectedEmail)
        if (wbRes.isFailure) {
            val err = wbRes.exceptionOrNull() ?: IllegalStateException("Google Sheets workbook setup failed")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }
        var workbook = wbRes.getOrThrow()

        var existingSheetRes = apiClient.fetchOrdersFromSheet(token, workbook.spreadsheetId)
        val firstErr = existingSheetRes.exceptionOrNull()
        if (firstErr is GoogleSheetsApiException && firstErr.statusCode == 404) {
            val recreatedRes = apiClient.createAgencySpreadsheet(
                accessToken = token,
                title = GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE,
                connectedEmail = connectedEmail
            )
            if (recreatedRes.isFailure) {
                val err = recreatedRes.exceptionOrNull() ?: IllegalStateException("Failed to recreate Google Sheet")
                handleAuthFailureIf401(err)
                return Result.failure(err)
            }
            workbook = recreatedRes.getOrThrow()
            preferences.saveWorkbookConfig(workbook)
            existingSheetRes = apiClient.fetchOrdersFromSheet(token, workbook.spreadsheetId)
        }
        if (existingSheetRes.isFailure) {
            val err = existingSheetRes.exceptionOrNull() ?: IllegalStateException("Failed to read orders from Google Sheet")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }

        val existingRows = existingSheetRes.getOrThrow()
        val existingByOrderId = existingRows.associateBy { it.orderId }
        var pushedCount = 0

        // Push any local orders missing from the Google Sheet
        for (ord in localOrders.sortedBy { it.createdAt }) {
            if (ord.id !in existingByOrderId) {
                val ordItems = itemsProvider(ord.id)
                val route = routeResolver(ord.shopId)
                val pushRes = apiClient.appendOrUpsertOrderToSheet(
                    accessToken = token,
                    spreadsheetId = workbook.spreadsheetId,
                    order = ord,
                    items = ordItems,
                    route = route
                )
                if (pushRes.isSuccess) {
                    pushedCount++
                    preferences.markOrderSynced(ord.id)
                }
            } else {
                preferences.markOrderSynced(ord.id)
            }
        }

        // Re-fetch unified orders if we pushed new rows
        val finalRows = if (pushedCount > 0) {
            apiClient.fetchOrdersFromSheet(token, workbook.spreadsheetId).getOrDefault(existingRows)
        } else {
            existingRows
        }

        preferences.markOrdersSynced(finalRows.map { it.orderId })
        if (stockFlows.isNotEmpty() || closings.isNotEmpty()) {
            // Best-effort sync of operational summary tabs (non-fatal if restricted or mock endpoint)
            apiClient.syncOperationalSummaryTabs(
                accessToken = token,
                spreadsheetId = workbook.spreadsheetId,
                stockFlows = stockFlows,
                closings = closings
            )
        }
        workbook = workbook.copy(
            syncedOrderCount = finalRows.size.coerceAtLeast(preferences.getSyncedOrderIds().size),
            updatedAt = System.currentTimeMillis()
        )
        preferences.saveWorkbookConfig(workbook)

        val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
        return Result.success(
            GoogleSheetsSyncSummary(
                workbook = workbook,
                pushedCount = pushedCount,
                pulledRows = finalRows,
                totalSheetOrders = finalRows.size,
                latencyMs = latency
            )
        )
    }

    /**
     * Dedicated sync for Daily Cash Closing reconciliation reports saved in local Room
     * to the Google Sheets `Cash_Closing` tab.
     */
    suspend fun syncDailyClosingsToSheet(
        context: Context,
        closings: List<DailyClosingEntity>,
        connectedEmail: String = "",
        explicitAccessToken: String? = null
    ): Result<DailyClosingSheetsSyncResult> {
        val start = System.currentTimeMillis()
        if (closings.isEmpty()) {
            return Result.failure(IllegalArgumentException("No daily cash closing reports found to sync"))
        }
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentAccessToken(context)
            ?: return Result.failure(IllegalStateException("Google Sheets authorization needed"))

        val wbRes = ensureWorkbookConfigured(token, connectedEmail)
        if (wbRes.isFailure) {
            val err = wbRes.exceptionOrNull() ?: IllegalStateException("Google Sheets workbook setup failed")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }
        var workbook = wbRes.getOrThrow()

        var syncRes = apiClient.syncOperationalSummaryTabs(
            accessToken = token,
            spreadsheetId = workbook.spreadsheetId,
            stockFlows = emptyList(),
            closings = closings
        )
        val firstErr = syncRes.exceptionOrNull()
        if (firstErr is GoogleSheetsApiException && firstErr.statusCode == 404) {
            val recreatedRes = apiClient.createAgencySpreadsheet(
                accessToken = token,
                title = GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE,
                connectedEmail = connectedEmail
            )
            if (recreatedRes.isFailure) {
                val err = recreatedRes.exceptionOrNull() ?: IllegalStateException("Failed to recreate Google Sheet")
                handleAuthFailureIf401(err)
                return Result.failure(err)
            }
            workbook = recreatedRes.getOrThrow()
            preferences.saveWorkbookConfig(workbook)
            syncRes = apiClient.syncOperationalSummaryTabs(
                accessToken = token,
                spreadsheetId = workbook.spreadsheetId,
                stockFlows = emptyList(),
                closings = closings
            )
        }
        if (syncRes.isFailure) {
            val err = syncRes.exceptionOrNull() ?: IllegalStateException("Failed to sync daily closings to Google Sheet")
            handleAuthFailureIf401(err)
            return Result.failure(err)
        }

        val now = System.currentTimeMillis()
        workbook = workbook.copy(updatedAt = now)
        preferences.saveWorkbookConfig(workbook)
        val latency = (now - start).coerceAtLeast(15L)
        return Result.success(
            DailyClosingSheetsSyncResult(
                spreadsheetId = workbook.spreadsheetId,
                spreadsheetTitle = workbook.spreadsheetTitle,
                spreadsheetUrl = workbook.spreadsheetUrl,
                syncedClosingCount = closings.size,
                syncedAt = now,
                latencyMs = latency
            )
        )
    }

    /**
     * Fetches existing order rows from the connected Google Sheets `Orders` tab.
     * Used on Admin devices to merge live Google Sheets records with Firestore Completed Order History.
     */
    suspend fun fetchOrdersFromConnectedSheet(
        context: Context,
        explicitAccessToken: String? = null
    ): Result<List<SheetOrderRow>> {
        val workbook = preferences.getWorkbookConfig()
            ?: return Result.failure(IllegalStateException("Google Sheet workbook not connected yet"))
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentAccessToken(context)
            ?: return Result.failure(IllegalStateException("Google Sheets OAuth session required"))

        val res = apiClient.fetchOrdersFromSheet(token, workbook.spreadsheetId)
        if (res.isFailure) {
            handleAuthFailureIf401(res.exceptionOrNull())
        }
        return res
    }

    private fun handleAuthFailureIf401(error: Throwable?) {
        if (error is GoogleSheetsApiException && (error.statusCode == 401 || error.statusCode == 403)) {
            GoogleSheetsOAuthHelper.clearCachedToken()
        }
    }
}

data class DailyClosingSheetsSyncResult(
    val spreadsheetId: String,
    val spreadsheetTitle: String,
    val spreadsheetUrl: String,
    val syncedClosingCount: Int,
    val syncedAt: Long,
    val latencyMs: Long
)
