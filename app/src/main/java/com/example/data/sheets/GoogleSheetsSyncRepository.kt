package com.example.data.sheets

import android.content.Context
import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.repository.AgencyRepository
import com.example.data.stock.ProductStockFlowItem
import org.json.JSONArray
import org.json.JSONObject

class GoogleSheetsSyncRepository(
    context: Context,
    private val apiClient: GoogleSheetsApiClient = GoogleSheetsApiClient(),
    private val preferences: GoogleSheetsPreferences = GoogleSheetsPreferences(context),
    private val webhookClient: AppsScriptWebhookClient = AppsScriptWebhookClient()
) {
    fun getSavedWorkbook(): GoogleSheetsWorkbookConfig? = preferences.getWorkbookConfig()

    fun getSheetWebhookUrl(): String = preferences.getSheetWebhookUrl()

    fun saveSheetWebhookUrl(url: String): GoogleSheetsWorkbookConfig? {
        val trimmed = url.trim()
        val clean = if (trimmed.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) "" else trimmed
        preferences.saveSheetWebhookUrl(clean)
        if (clean.isBlank()) {
            return preferences.getWorkbookConfig()
        }
        val existing = preferences.getWorkbookConfig()
        val updated = (existing ?: GoogleSheetsWorkbookConfig(
            spreadsheetId = GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID,
            spreadsheetTitle = "Apps Script Webhook Sheet",
            spreadsheetUrl = clean
        )).copy(
            sheetWebhookUrl = clean,
            updatedAt = System.currentTimeMillis()
        )
        preferences.saveWorkbookConfig(updated)
        return updated
    }

    fun saveSharedWorkbook(config: GoogleSheetsWorkbookConfig) {
        preferences.saveWorkbookConfig(config)
    }

    fun getSyncedOrderIds(): Set<String> = preferences.getSyncedOrderIds()

    suspend fun postOutboxEventToWebhook(
        event: SyncOutboxEntity,
        repository: AgencyRepository,
        overrideUrl: String? = null
    ): Result<WebhookPostResult> {
        val webhookUrl = (overrideUrl ?: getSheetWebhookUrl()).trim()
        if (webhookUrl.isBlank() || webhookUrl.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) {
            return Result.success(WebhookPostResult(skipped = true, statusCode = 0))
        }
        val json = runCatching { JSONObject(event.payloadJson) }.getOrNull() ?: JSONObject()
        val payload = when (event.eventType) {
            "ORDER_CONFIRMED", "ORDER_CREATED" -> {
                val orderId = json.optString("orderId").ifBlank { event.entityId }
                val order = repository.getOrderById(orderId)
                val orderItems = if (order != null) repository.getOrderItems(orderId) else emptyList()
                val route = json.optString("route")
                    .ifBlank { order?.let { repository.getShopById(it.shopId)?.route }.orEmpty() }
                    .ifBlank { json.optString("branchId") }
                    .ifBlank { "VJ-HQ" }
                val itemsJson = if (orderItems.isNotEmpty()) {
                    JSONArray().apply {
                        orderItems.forEach { itm ->
                            val qtyPcs = if (itm.qtyPieces > 0) itm.qtyPieces else itm.quantity
                            val unitSell = if (qtyPcs > 0) itm.lineTotal / qtyPcs.toDouble() else itm.sellingPrice
                            put(
                                JSONObject().apply {
                                    put("productId", itm.productId)
                                    put("productName", itm.productName)
                                    put("category", itm.category)
                                    put("sku", itm.sku)
                                    put("unit", itm.unit)
                                    put("quantity", itm.quantity)
                                    put("qtyPieces", qtyPcs)
                                    put("sellingPrice", itm.sellingPrice)
                                    put("unitSellingPrice", unitSell)
                                    put("unitPurchaseCost", itm.unitPurchaseCost)
                                    put("lineTotal", itm.lineTotal)
                                    put("netProfit", itm.netProfit)
                                    if (!itm.variantName.isNullOrBlank()) put("variantName", itm.variantName)
                                }
                            )
                        }
                    }
                } else {
                    json.optJSONArray("items") ?: JSONArray()
                }
                val staffUser = order?.staffName ?: json.optString("employeeUsername", json.optString("staffName", "Staff"))
                val custType = order?.customerType ?: json.optString("customerType", "Retailer")
                val totalCost = order?.totalPurchaseCost ?: json.optDouble("totalPurchaseCost", 0.0)
                val orderNetProfit = order?.netProfit ?: json.optDouble("netProfit", 0.0)
                AppsScriptWebhookPayload(
                    action = "ORDER_CONFIRMED",
                    branchId = route,
                    timestamp = order?.createdAt ?: json.optLong("timestamp", System.currentTimeMillis()),
                    items = itemsJson,
                    totalAmount = order?.totalAmount ?: json.optDouble("totalAmount", 0.0),
                    staffName = staffUser,
                    extras = mapOf(
                        "orderId" to orderId,
                        "shopId" to (order?.shopId ?: json.optString("shopId")),
                        "shopName" to (order?.shopName ?: json.optString("shopName")),
                        "staffId" to (order?.staffId ?: json.optString("staffId")),
                        "employeeUsername" to staffUser,
                        "customerType" to custType,
                        "totalPurchaseCost" to totalCost,
                        "netProfit" to orderNetProfit,
                        "paymentMode" to (order?.paymentMode ?: json.optString("paymentMode", "CASH")),
                        "cashReceived" to (order?.cashReceived ?: json.optDouble("cashReceived", 0.0)),
                        "status" to (order?.status ?: "CONFIRMED")
                    )
                )
            }

            "CASH_COLLECTION", "CASH_COLLECTION_CREATED" -> {
                val collectionId = event.entityId.ifBlank { json.optString("collectionId") }
                val collection = repository.getCashCollectionById(collectionId)
                val itemsJson = JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("collectionId", collectionId)
                            put("receiptNumber", collection?.receiptNumber ?: json.optString("receiptNumber"))
                            put("shopId", collection?.shopId ?: json.optString("shopId"))
                            put("shopName", collection?.shopName ?: json.optString("shopName"))
                            put("paymentMode", collection?.paymentMode ?: "CASH")
                            put("amount", collection?.amountCollected ?: json.optDouble("amount", 0.0))
                        }
                    )
                }
                AppsScriptWebhookPayload(
                    action = "CASH_COLLECTION",
                    branchId = collection?.route?.ifBlank { "VJ-HQ" }
                        ?: json.optString("branchId").ifBlank { "VJ-HQ" },
                    timestamp = collection?.timestamp ?: json.optLong("timestamp", System.currentTimeMillis()),
                    items = itemsJson,
                    totalAmount = collection?.amountCollected ?: json.optDouble("totalAmount", json.optDouble("amount", 0.0)),
                    staffName = collection?.staffName ?: json.optString("staffName", "Staff"),
                    extras = mapOf(
                        "collectionId" to collectionId,
                        "receiptNumber" to (collection?.receiptNumber ?: json.optString("receiptNumber")),
                        "shopId" to (collection?.shopId ?: json.optString("shopId")),
                        "shopName" to (collection?.shopName ?: json.optString("shopName")),
                        "staffId" to (collection?.staffId ?: json.optString("staffId"))
                    )
                )
            }

            "RESTOCK_INVENTORY",
            "STOCK_OVERWRITE",
            "PRODUCT_CREATED",
            "PRODUCT_UPDATED",
            "PRICE_UPDATED",
            "STOCK_CONVERSION",
            "VARIANT_SAVED",
            "VARIANT_STOCK_ADJUSTED",
            "VARIANT_DELETED" -> {
                val prodId = json.optString("productId").ifBlank { event.entityId }
                val prod = repository.getProductById(prodId)
                val itemsJson = json.optJSONArray("items")?.takeIf { it.length() > 0 } ?: JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("productId", prodId)
                            put("productName", prod?.name ?: json.optString("name", prodId))
                            put("sku", prod?.sku ?: json.optString("sku"))
                            put("stockQty", prod?.stockQty ?: json.optInt("stockQty", json.optInt("newStock", 0)))
                            put("deltaQty", json.optInt("deltaQty", 0))
                            put("sellingPrice", prod?.sellingPrice ?: json.optDouble("sellingPrice", json.optDouble("newPrice", 0.0)))
                            put("mrp", prod?.mrp ?: json.optDouble("mrp", 0.0))
                        }
                    )
                }
                val totalVal = json.optDouble("totalAmount", Double.NaN).takeIf { !it.isNaN() }
                    ?: ((prod?.stockQty ?: 0) * (prod?.sellingPrice ?: 0.0))
                AppsScriptWebhookPayload(
                    action = event.eventType,
                    branchId = json.optString("branchId").ifBlank { "VJ-HQ" },
                    timestamp = json.optLong("timestamp", json.optLong("updatedAt", System.currentTimeMillis())),
                    items = itemsJson,
                    totalAmount = totalVal,
                    staffName = json.optString("staffName").ifBlank { "Admin" },
                    extras = mapOf(
                        "productId" to prodId,
                        "productName" to (prod?.name ?: json.optString("name")),
                        "stockQty" to (prod?.stockQty ?: json.optInt("stockQty", 0))
                    )
                )
            }

            "AROKYA_PURCHASE_RECEIVED" -> {
                val purchaseId = json.optString("purchaseId").ifBlank { event.entityId }
                val invoice = repository.getPurchaseById(purchaseId)
                val rawItems = repository.getPurchaseItems(purchaseId)
                val itemsJson = if (rawItems.isNotEmpty()) {
                    JSONArray().apply {
                        rawItems.forEach { itm ->
                            put(
                                JSONObject().apply {
                                    put("productId", itm.productId)
                                    put("productName", itm.productName)
                                    put("quantityReceived", itm.quantityReceived)
                                    put("unitPurchaseCost", itm.unitPurchaseCost)
                                    put("lineTotalCost", itm.lineTotalCost)
                                    put("batchNumber", itm.batchNumber)
                                }
                            )
                        }
                    }
                } else {
                    json.optJSONArray("items") ?: JSONArray()
                }
                AppsScriptWebhookPayload(
                    action = "AROKYA_PURCHASE_RECEIVED",
                    branchId = json.optString("branchId").ifBlank { "VJ-HQ" },
                    timestamp = invoice?.createdAt ?: json.optLong("timestamp", System.currentTimeMillis()),
                    items = itemsJson,
                    totalAmount = invoice?.totalPurchaseCost ?: json.optDouble("totalAmount", 0.0),
                    staffName = invoice?.receivedByAdminName ?: json.optString("staffName", "Admin"),
                    extras = mapOf(
                        "purchaseId" to purchaseId,
                        "invoiceNumber" to (invoice?.invoiceNumber ?: "")
                    )
                )
            }

            "DAILY_CLOSING_LOCKED", "DAILY_CLOSING_VERIFIED" -> {
                val closing = repository.getClosingById(event.entityId)
                val itemsJson = JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("closingId", event.entityId)
                            put("dateStr", closing?.dateStr ?: "")
                            put("totalOrders", closing?.totalOrders ?: 0)
                            put("expectedCash", closing?.totalExpectedCash ?: 0.0)
                            put("countedCash", closing?.actualCountedCash ?: 0.0)
                            put("variance", closing?.variance ?: 0.0)
                        }
                    )
                }
                AppsScriptWebhookPayload(
                    action = event.eventType,
                    branchId = json.optString("branchId").ifBlank { "VJ-HQ" },
                    timestamp = closing?.closedAt ?: json.optLong("timestamp", System.currentTimeMillis()),
                    items = itemsJson,
                    totalAmount = closing?.actualCountedCash ?: json.optDouble("totalAmount", 0.0),
                    staffName = closing?.staffName ?: json.optString("staffName", "Staff"),
                    extras = mapOf("closingId" to event.entityId, "dateStr" to (closing?.dateStr ?: ""))
                )
            }

            else -> return Result.success(WebhookPostResult(skipped = true, statusCode = 0))
        }

        val res = webhookClient.postPayload(webhookUrl, payload)
        if (res.isSuccess && (event.eventType == "ORDER_CONFIRMED" || event.eventType == "ORDER_CREATED")) {
            val orderId = json.optString("orderId").ifBlank { event.entityId }
            if (orderId.isNotBlank()) {
                preferences.markOrderSynced(orderId)
            }
        }
        return res
    }

    suspend fun postOrderToWebhook(
        order: OrderEntity,
        items: List<OrderItemEntity>,
        route: String,
        overrideUrl: String? = null
    ): Result<WebhookPostResult> {
        val webhookUrl = (overrideUrl ?: getSheetWebhookUrl()).trim()
        if (webhookUrl.isBlank() || webhookUrl.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) {
            return Result.success(WebhookPostResult(skipped = true, statusCode = 0))
        }
        val itemsJson = JSONArray().apply {
            items.forEach { itm ->
                val qtyPcs = if (itm.qtyPieces > 0) itm.qtyPieces else itm.quantity
                val unitSell = if (qtyPcs > 0) itm.lineTotal / qtyPcs.toDouble() else itm.sellingPrice
                put(
                    JSONObject().apply {
                        put("productId", itm.productId)
                        put("productName", itm.productName)
                        put("category", itm.category)
                        put("sku", itm.sku)
                        put("unit", itm.unit)
                        put("quantity", itm.quantity)
                        put("qtyPieces", qtyPcs)
                        put("sellingPrice", itm.sellingPrice)
                        put("unitSellingPrice", unitSell)
                        put("unitPurchaseCost", itm.unitPurchaseCost)
                        put("lineTotal", itm.lineTotal)
                        put("netProfit", itm.netProfit)
                    }
                )
            }
        }
        val payload = AppsScriptWebhookPayload(
            action = "ORDER_CONFIRMED",
            branchId = route.ifBlank { "VJ-HQ" },
            timestamp = order.createdAt,
            items = itemsJson,
            totalAmount = order.totalAmount,
            staffName = order.staffName,
            extras = mapOf(
                "orderId" to order.id,
                "shopId" to order.shopId,
                "shopName" to order.shopName,
                "staffId" to order.staffId,
                "employeeUsername" to order.staffName,
                "customerType" to order.customerType,
                "totalPurchaseCost" to order.totalPurchaseCost,
                "netProfit" to order.netProfit,
                "paymentMode" to order.paymentMode,
                "cashReceived" to order.cashReceived,
                "status" to order.status
            )
        )
        return webhookClient.postPayload(webhookUrl, payload).onSuccess { result ->
            if (!result.skipped) {
                preferences.markOrderSynced(order.id)
            }
        }
    }

    suspend fun testWebhookConnection(overrideUrl: String? = null): Result<WebhookPostResult> {
        val webhookUrl = (overrideUrl ?: getSheetWebhookUrl()).trim()
        if (webhookUrl.isBlank() || webhookUrl.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) {
            return Result.success(WebhookPostResult(skipped = true, statusCode = 0))
        }
        val pingPayload = AppsScriptWebhookPayload(
            action = "PING_TEST",
            branchId = "VJ-HQ",
            timestamp = System.currentTimeMillis(),
            items = JSONArray(),
            totalAmount = 0.0,
            staffName = "Admin",
            extras = mapOf("source" to "VJ_AGENCY_APP")
        )
        return webhookClient.postPayload(webhookUrl, pingPayload)
    }

    suspend fun ensureWorkbookConfigured(
        accessToken: String,
        connectedEmail: String = "",
        existingConfig: GoogleSheetsWorkbookConfig? = preferences.getWorkbookConfig()
    ): Result<GoogleSheetsWorkbookConfig> {
        if (existingConfig != null &&
            existingConfig.spreadsheetId.isNotBlank() &&
            existingConfig.spreadsheetId != GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID
        ) {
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
            .onFailure { handleAuthFailureIf401(it) }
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
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentSheetsToken(context)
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
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentSheetsToken(context)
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
            } else {
                handleAuthFailureIf401(upsertRes.exceptionOrNull())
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
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentSheetsToken(context)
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
        var failedCount = 0
        var lastPushError: Throwable? = null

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
                } else {
                    failedCount++
                    val err = pushRes.exceptionOrNull()
                    if (err != null) {
                        lastPushError = err
                        handleAuthFailureIf401(err)
                    }
                }
            } else {
                preferences.markOrderSynced(ord.id)
            }
        }

        // If every missing order failed to write, surface the real API error instead of reporting success
        if (pushedCount == 0 && failedCount > 0 && lastPushError != null) {
            return Result.failure(lastPushError)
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
        val confirmedTotal = maxOf(finalRows.size, existingRows.size + pushedCount)
        workbook = workbook.copy(
            syncedOrderCount = confirmedTotal,
            updatedAt = System.currentTimeMillis()
        )
        preferences.saveWorkbookConfig(workbook)

        val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
        return Result.success(
            GoogleSheetsSyncSummary(
                workbook = workbook,
                pushedCount = pushedCount,
                pulledRows = finalRows,
                totalSheetOrders = confirmedTotal,
                latencyMs = latency,
                failedCount = failedCount,
                lastError = lastPushError?.localizedMessage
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
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentSheetsToken(context)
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
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentSheetsToken(context)
            ?: return Result.failure(IllegalStateException("Google Sheets OAuth session required"))

        val res = apiClient.fetchOrdersFromSheet(token, workbook.spreadsheetId)
        if (res.isFailure) {
            handleAuthFailureIf401(res.exceptionOrNull())
        }
        return res
    }

    private fun handleAuthFailureIf401(error: Throwable?) {
        // Only clear the Sheets token on 401 (expired/revoked token).
        // Never clear on 403, which may indicate a disabled API, insufficient scope, or permission restriction.
        if (error is GoogleSheetsApiException && error.statusCode == 401) {
            GoogleSheetsOAuthHelper.clearSheetsCachedToken()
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
