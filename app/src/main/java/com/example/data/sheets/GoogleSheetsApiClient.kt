package com.example.data.sheets

import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.stock.ProductStockFlowItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class SpreadsheetMetadata(
    val spreadsheetId: String,
    val title: String,
    val locale: String?,
    val timeZone: String?
)

data class SheetsHttpResponse(
    val statusCode: Int,
    val body: String
)

interface GoogleSheetsTransport {
    suspend fun execute(
        method: String,
        url: String,
        accessToken: String,
        jsonBody: String? = null
    ): SheetsHttpResponse
}

class OkHttpGoogleSheetsTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) : GoogleSheetsTransport {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun execute(
        method: String,
        url: String,
        accessToken: String,
        jsonBody: String?
    ): SheetsHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")

        when (method.uppercase(Locale.US)) {
            "GET" -> builder.get()
            "POST" -> builder.post((jsonBody ?: "{}").toRequestBody(jsonMediaType))
            "PUT" -> builder.put((jsonBody ?: "{}").toRequestBody(jsonMediaType))
            else -> builder.method(method, jsonBody?.toRequestBody(jsonMediaType))
        }

        client.newCall(builder.build()).execute().use { resp ->
            SheetsHttpResponse(
                statusCode = resp.code,
                body = resp.body?.string().orEmpty()
            )
        }
    }
}

class GoogleSheetsApiException(
    val statusCode: Int,
    override val message: String,
    val errorReason: String? = null
) : Exception(message)

class GoogleSheetsApiClient(
    private val transport: GoogleSheetsTransport = OkHttpGoogleSheetsTransport()
) {
    companion object {
        private const val BASE_URL = "https://sheets.googleapis.com/v4/spreadsheets"

        fun formatTimestamp(epochMs: Long): String {
            return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone(GoogleSheetsConfig.DEFAULT_TIMEZONE)
            }.format(Date(epochMs))
        }

        fun formatItemsSummary(items: List<OrderItemEntity>): String {
            if (items.isEmpty()) return "Arokya Order"
            return items.joinToString("; ") { item ->
                val variantPart = item.variantName?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                "${item.productName}$variantPart x${item.quantity} ${item.unit}"
            }
        }

        fun formatOrderRow(
            order: OrderEntity,
            items: List<OrderItemEntity>,
            route: String,
            updatedAtMs: Long = System.currentTimeMillis()
        ): List<Any> {
            return listOf(
                order.id,
                formatTimestamp(order.createdAt),
                order.shopId,
                order.shopName,
                order.staffId,
                order.staffName,
                route.ifBlank { "Assigned Beat" },
                formatItemsSummary(items),
                String.format(Locale.US, "%.2f", order.totalAmount),
                String.format(Locale.US, "%.2f", order.cashReceived),
                order.paymentMode,
                order.status,
                order.deliveryStatus,
                formatTimestamp(updatedAtMs)
            )
        }

        fun parseRowRangeNumber(updatedRange: String): Int {
            val match = Regex("![A-Z]+(\\d+)").find(updatedRange)
            return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
        }

        fun parseSheetOrderRows(jsonBody: String): List<SheetOrderRow> {
            val root = JSONObject(jsonBody)
            val values = root.optJSONArray("values") ?: return emptyList()
            val rows = mutableListOf<SheetOrderRow>()
            for (i in 0 until values.length()) {
                val arr = values.optJSONArray(i) ?: continue
                val orderId = arr.optString(0, "").trim()
                if (orderId.isEmpty() || orderId.equals("Order ID", ignoreCase = true)) continue
                rows.add(
                    SheetOrderRow(
                        rowNumber = i + 2,
                        orderId = orderId,
                        orderDateTime = arr.optString(1, ""),
                        shopId = arr.optString(2, ""),
                        shopName = arr.optString(3, ""),
                        staffId = arr.optString(4, ""),
                        staffName = arr.optString(5, ""),
                        route = arr.optString(6, ""),
                        itemsSummary = arr.optString(7, ""),
                        totalAmount = arr.optString(8, "0").replace(",", "").toDoubleOrNull() ?: 0.0,
                        cashCollected = arr.optString(9, "0").replace(",", "").toDoubleOrNull() ?: 0.0,
                        paymentMode = arr.optString(10, "CASH").ifBlank { "CASH" },
                        orderStatus = arr.optString(11, "CONFIRMED").ifBlank { "CONFIRMED" },
                        deliveryStatus = arr.optString(12, "DELIVERED").ifBlank { "DELIVERED" },
                        lastUpdated = arr.optString(13, "")
                    )
                )
            }
            return rows
        }

        private fun encodeRange(range: String): String {
            return URLEncoder.encode(range, "UTF-8").replace("+", "%20")
        }
    }

    suspend fun createAgencySpreadsheet(
        accessToken: String,
        title: String = GoogleSheetsConfig.DEFAULT_WORKBOOK_TITLE,
        connectedEmail: String = "",
        explicitSupportedLocale: String? = null
    ): Result<GoogleSheetsWorkbookConfig> = runCatching {
        val cleanLocale = explicitSupportedLocale?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("en_IN", ignoreCase = true) }
        val createPayload = JSONObject().apply {
            put("properties", JSONObject().apply {
                put("title", title)
                put("timeZone", GoogleSheetsConfig.DEFAULT_TIMEZONE)
                if (cleanLocale != null) {
                    put("locale", cleanLocale)
                }
            })
            put("sheets", JSONArray().apply {
                put(JSONObject().apply {
                    put("properties", JSONObject().apply {
                        put("title", GoogleSheetsConfig.ORDERS_TAB)
                        put("gridProperties", JSONObject().apply {
                            put("frozenRowCount", 1)
                        })
                    })
                })
                put(JSONObject().apply {
                    put("properties", JSONObject().apply {
                        put("title", GoogleSheetsConfig.ORDER_ITEMS_TAB)
                        put("gridProperties", JSONObject().apply {
                            put("frozenRowCount", 1)
                        })
                    })
                })
            })
        }.toString()

        val createResp = transport.execute("POST", BASE_URL, accessToken, createPayload)
        if (createResp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(createResp)
            throw GoogleSheetsApiException(createResp.statusCode, msg, reason)
        }
        val createdJson = JSONObject(createResp.body)
        val spreadsheetId = createdJson.getString("spreadsheetId")
        val spreadsheetUrl = createdJson.optString(
            "spreadsheetUrl",
            "https://docs.google.com/spreadsheets/d/$spreadsheetId"
        )
        val resolvedTitle = createdJson.optJSONObject("properties")?.optString("title", title) ?: title

        // Write header rows to Orders and Order_Items using batchUpdate
        val headersPayload = JSONObject().apply {
            put("valueInputOption", "RAW")
            put("data", JSONArray().apply {
                put(JSONObject().apply {
                    put("range", "${GoogleSheetsConfig.ORDERS_TAB}!A1:N1")
                    put("values", JSONArray().put(JSONArray(GoogleSheetsConfig.ORDERS_HEADERS)))
                })
                put(JSONObject().apply {
                    put("range", "${GoogleSheetsConfig.ORDER_ITEMS_TAB}!A1:G1")
                    put("values", JSONArray().put(JSONArray(GoogleSheetsConfig.ORDER_ITEMS_HEADERS)))
                })
            })
        }.toString()

        val headerResp = transport.execute(
            "POST",
            "$BASE_URL/$spreadsheetId/values:batchUpdate",
            accessToken,
            headersPayload
        )
        if (headerResp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(headerResp)
            throw GoogleSheetsApiException(headerResp.statusCode, msg, reason)
        }

        GoogleSheetsWorkbookConfig(
            spreadsheetId = spreadsheetId,
            spreadsheetTitle = resolvedTitle,
            spreadsheetUrl = spreadsheetUrl,
            connectedEmail = connectedEmail,
            syncedOrderCount = 0,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun findOrderRowNumber(
        accessToken: String,
        spreadsheetId: String,
        orderId: String
    ): Result<Int?> = runCatching {
        val range = encodeRange("${GoogleSheetsConfig.ORDERS_TAB}!A2:A")
        val resp = transport.execute("GET", "$BASE_URL/$spreadsheetId/values/$range", accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleSheetsApiException(resp.statusCode, msg, reason)
        }
        val root = JSONObject(resp.body)
        val values = root.optJSONArray("values") ?: return@runCatching null
        for (i in 0 until values.length()) {
            val row = values.optJSONArray(i) ?: continue
            val cellId = row.optString(0, "").trim()
            if (cellId == orderId) {
                return@runCatching i + 2
            }
        }
        null
    }

    suspend fun appendOrUpsertOrderToSheet(
        accessToken: String,
        spreadsheetId: String,
        order: OrderEntity,
        items: List<OrderItemEntity>,
        route: String
    ): Result<Int> = runCatching {
        val existingRow = findOrderRowNumber(accessToken, spreadsheetId, order.id).getOrThrow()
        val rowValues = JSONArray(formatOrderRow(order, items, route))

        if (existingRow != null && existingRow >= 2) {
            val range = encodeRange("${GoogleSheetsConfig.ORDERS_TAB}!A$existingRow:N$existingRow")
            val body = JSONObject().apply {
                put("range", "${GoogleSheetsConfig.ORDERS_TAB}!A$existingRow:N$existingRow")
                put("majorDimension", "ROWS")
                put("values", JSONArray().put(rowValues))
            }.toString()
            val putResp = transport.execute(
                "PUT",
                "$BASE_URL/$spreadsheetId/values/$range?valueInputOption=USER_ENTERED",
                accessToken,
                body
            )
            if (putResp.statusCode !in 200..299) {
                val (msg, reason) = extractErrorDetails(putResp)
                throw GoogleSheetsApiException(putResp.statusCode, msg, reason)
            }
            existingRow
        } else {
            val range = encodeRange("${GoogleSheetsConfig.ORDERS_TAB}!A:N")
            val appendBody = JSONObject().apply {
                put("majorDimension", "ROWS")
                put("values", JSONArray().put(rowValues))
            }.toString()
            val appendResp = transport.execute(
                "POST",
                "$BASE_URL/$spreadsheetId/values/$range:append?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS",
                accessToken,
                appendBody
            )
            if (appendResp.statusCode !in 200..299) {
                val (msg, reason) = extractErrorDetails(appendResp)
                throw GoogleSheetsApiException(appendResp.statusCode, msg, reason)
            }
            val updatedRange = JSONObject(appendResp.body)
                .optJSONObject("updates")
                ?.optString("updatedRange", "")
                .orEmpty()
            val rowNumber = parseRowRangeNumber(updatedRange).let { if (it >= 2) it else 2 }

            // Also append itemized rows to Order_Items tab
            if (items.isNotEmpty()) {
                val itemsRange = encodeRange("${GoogleSheetsConfig.ORDER_ITEMS_TAB}!A:G")
                val itemRows = JSONArray()
                items.forEach { itm ->
                    val productLabel = itm.variantName?.takeIf { v -> v.isNotBlank() }
                        ?.let { v -> "${itm.productName} ($v)" } ?: itm.productName
                    itemRows.put(
                        JSONArray(
                            listOf(
                                order.id,
                                itm.productId,
                                productLabel,
                                itm.sku,
                                itm.quantity,
                                itm.unit,
                                String.format(Locale.US, "%.2f", itm.lineTotal)
                            )
                        )
                    )
                }
                val itemsBody = JSONObject().apply {
                    put("majorDimension", "ROWS")
                    put("values", itemRows)
                }.toString()
                transport.execute(
                    "POST",
                    "$BASE_URL/$spreadsheetId/values/$itemsRange:append?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS",
                    accessToken,
                    itemsBody
                )
            }
            rowNumber
        }
    }

    suspend fun updateOrderStatusInSheet(
        accessToken: String,
        spreadsheetId: String,
        orderId: String,
        status: String,
        deliveryStatus: String,
        cashReceived: Double
    ): Result<Int> = runCatching {
        val rowNum = findOrderRowNumber(accessToken, spreadsheetId, orderId).getOrThrow()
            ?: throw IllegalStateException("Order $orderId not found in Google Sheet yet")
        val nowStr = formatTimestamp(System.currentTimeMillis())

        val payload = JSONObject().apply {
            put("valueInputOption", "USER_ENTERED")
            put("data", JSONArray().apply {
                put(JSONObject().apply {
                    put("range", "${GoogleSheetsConfig.ORDERS_TAB}!J$rowNum")
                    put("values", JSONArray().put(JSONArray().put(String.format(Locale.US, "%.2f", cashReceived))))
                })
                put(JSONObject().apply {
                    put("range", "${GoogleSheetsConfig.ORDERS_TAB}!L$rowNum:N$rowNum")
                    put(
                        "values",
                        JSONArray().put(
                            JSONArray().apply {
                                put(status)
                                put(deliveryStatus)
                                put(nowStr)
                            }
                        )
                    )
                })
            })
        }.toString()

        val resp = transport.execute(
            "POST",
            "$BASE_URL/$spreadsheetId/values:batchUpdate",
            accessToken,
            payload
        )
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleSheetsApiException(resp.statusCode, msg, reason)
        }
        rowNum
    }

    suspend fun fetchOrdersFromSheet(
        accessToken: String,
        spreadsheetId: String
    ): Result<List<SheetOrderRow>> = runCatching {
        val range = encodeRange("${GoogleSheetsConfig.ORDERS_TAB}!A2:N")
        val resp = transport.execute("GET", "$BASE_URL/$spreadsheetId/values/$range", accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleSheetsApiException(resp.statusCode, msg, reason)
        }
        parseSheetOrderRows(resp.body)
    }

    suspend fun ensureSummaryTabsExist(
        accessToken: String,
        spreadsheetId: String
    ): Result<Unit> = runCatching {
        val metaResp = transport.execute(
            "GET",
            "$BASE_URL/$spreadsheetId?fields=sheets.properties.title",
            accessToken
        )
        if (metaResp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(metaResp)
            throw GoogleSheetsApiException(metaResp.statusCode, msg, reason)
        }
        val existingTitles = mutableSetOf<String>()
        val sheetsArr = JSONObject(metaResp.body).optJSONArray("sheets")
        if (sheetsArr != null) {
            for (i in 0 until sheetsArr.length()) {
                val title = sheetsArr.optJSONObject(i)
                    ?.optJSONObject("properties")
                    ?.optString("title", "")
                    .orEmpty()
                if (title.isNotBlank()) existingTitles.add(title)
            }
        }

        val missingTabs = listOf(
            GoogleSheetsConfig.STOCK_SUMMARY_TAB,
            GoogleSheetsConfig.CASH_CLOSING_TAB
        ).filter { it !in existingTitles }

        if (missingTabs.isNotEmpty()) {
            val requests = JSONArray()
            missingTabs.forEach { tabTitle ->
                requests.put(
                    JSONObject().apply {
                        put("addSheet", JSONObject().apply {
                            put("properties", JSONObject().apply {
                                put("title", tabTitle)
                                put("gridProperties", JSONObject().apply {
                                    put("frozenRowCount", 1)
                                })
                            })
                        })
                    }
                )
            }
            val addBody = JSONObject().apply { put("requests", requests) }.toString()
            val addResp = transport.execute(
                "POST",
                "$BASE_URL/$spreadsheetId:batchUpdate",
                accessToken,
                addBody
            )
            if (addResp.statusCode !in 200..299) {
                val (msg, reason) = extractErrorDetails(addResp)
                throw GoogleSheetsApiException(addResp.statusCode, msg, reason)
            }
        }
    }

    suspend fun syncOperationalSummaryTabs(
        accessToken: String,
        spreadsheetId: String,
        stockFlows: List<ProductStockFlowItem>,
        closings: List<DailyClosingEntity>
    ): Result<Unit> = runCatching {
        ensureSummaryTabsExist(accessToken, spreadsheetId).getOrThrow()

        val dataRanges = JSONArray()
        if (stockFlows.isNotEmpty()) {
            val stockValues = JSONArray().apply {
                put(JSONArray(GoogleSheetsConfig.STOCK_SUMMARY_HEADERS))
                stockFlows.forEach { item ->
                    put(
                        JSONArray(
                            listOf(
                                item.productId,
                                item.sku,
                                item.name,
                                item.currentCrates,
                                item.currentUnits,
                                item.transitCrates,
                                item.inwardAddedCrates,
                                item.orderDeductedCrates,
                                if (item.isLowStock) "LOW STOCK" else "OK",
                                item.latestBatchNumber.orEmpty()
                            )
                        )
                    )
                }
            }
            dataRanges.put(
                JSONObject().apply {
                    put("range", "${GoogleSheetsConfig.STOCK_SUMMARY_TAB}!A1:J${stockFlows.size + 1}")
                    put("values", stockValues)
                }
            )
        }

        if (closings.isNotEmpty()) {
            val closingValues = JSONArray().apply {
                put(JSONArray(GoogleSheetsConfig.CASH_CLOSING_HEADERS))
                closings.sortedByDescending { it.closedAt }.forEach { closing ->
                    put(
                        JSONArray(
                            listOf(
                                closing.id,
                                closing.dateStr,
                                closing.staffId,
                                closing.staffName,
                                closing.totalOrders,
                                String.format(Locale.US, "%.2f", closing.totalExpectedCash),
                                String.format(Locale.US, "%.2f", closing.actualCountedCash),
                                String.format(Locale.US, "%.2f", closing.variance),
                                if (closing.isLocked) "LOCKED" else "OPEN"
                            )
                        )
                    )
                }
            }
            dataRanges.put(
                JSONObject().apply {
                    put("range", "${GoogleSheetsConfig.CASH_CLOSING_TAB}!A1:I${closings.size + 1}")
                    put("values", closingValues)
                }
            )
        }

        if (dataRanges.length() > 0) {
            val batchPayload = JSONObject().apply {
                put("valueInputOption", "USER_ENTERED")
                put("data", dataRanges)
            }.toString()
            val resp = transport.execute(
                "POST",
                "$BASE_URL/$spreadsheetId/values:batchUpdate",
                accessToken,
                batchPayload
            )
            if (resp.statusCode !in 200..299) {
                val (msg, reason) = extractErrorDetails(resp)
                throw GoogleSheetsApiException(resp.statusCode, msg, reason)
            }
        }
    }

    /**
     * Lightweight metadata-only ping verifying that the configured Google Sheet is reachable
     * with the current OAuth2 access token without downloading spreadsheet rows.
     */
    suspend fun fetchSpreadsheetProperties(
        accessToken: String,
        spreadsheetId: String
    ): Result<SpreadsheetMetadata> = runCatching {
        val metaUrl = "$BASE_URL/$spreadsheetId?fields=spreadsheetId,properties(title,locale,timeZone)"
        val resp = transport.execute("GET", metaUrl, accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleSheetsApiException(resp.statusCode, msg, reason)
        }
        val json = JSONObject(resp.body)
        val props = json.optJSONObject("properties")
        SpreadsheetMetadata(
            spreadsheetId = json.optString("spreadsheetId", spreadsheetId),
            title = props?.optString("title", "").orEmpty(),
            locale = props?.optString("locale", "")?.takeIf { it.isNotBlank() },
            timeZone = props?.optString("timeZone", "")?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun verifySpreadsheetReachable(
        accessToken: String,
        spreadsheetId: String
    ): Result<String> = runCatching {
        val pingUrl = "$BASE_URL/$spreadsheetId?fields=spreadsheetId,properties.title"
        val resp = transport.execute("GET", pingUrl, accessToken)
        if (resp.statusCode !in 200..299) {
            val (msg, reason) = extractErrorDetails(resp)
            throw GoogleSheetsApiException(resp.statusCode, msg, reason)
        }
        val json = JSONObject(resp.body)
        val title = json.optJSONObject("properties")?.optString("title", "").orEmpty()
        title.ifBlank { "Google Sheet Connected" }
    }

    private fun extractErrorDetails(resp: SheetsHttpResponse): Pair<String, String?> {
        return try {
            val json = JSONObject(resp.body)
            val errObj = json.optJSONObject("error")
            val rawMsg = errObj?.optString("message", "").orEmpty()
            val safeMsg = GoogleSheetsOAuthHelper.redactSensitiveText(rawMsg)
            val reason = errObj?.optJSONArray("errors")
                ?.optJSONObject(0)
                ?.optString("reason", "")
                ?.takeIf { it.isNotBlank() }
                ?: errObj?.optString("status", "")?.takeIf { it.isNotBlank() }
            val fieldViolation = errObj?.optJSONArray("details")?.let { detailsArr ->
                var found: String? = null
                for (i in 0 until detailsArr.length()) {
                    val violations = detailsArr.optJSONObject(i)?.optJSONArray("fieldViolations") ?: continue
                    val firstV = violations.optJSONObject(0) ?: continue
                    val field = firstV.optString("field", "").trim()
                    val desc = firstV.optString("description", "").trim()
                    if (field.isNotBlank() || desc.isNotBlank()) {
                        found = listOfNotNull(field.takeIf { it.isNotBlank() }, desc.takeIf { it.isNotBlank() }).joinToString(": ")
                        break
                    }
                }
                found?.let { GoogleSheetsOAuthHelper.redactSensitiveText(it) }
            }
            val combinedMsg = listOfNotNull(
                safeMsg.takeIf { it.isNotBlank() },
                fieldViolation?.takeIf { it.isNotBlank() && !safeMsg.contains(it, ignoreCase = true) }
            ).joinToString(" | ")
            val formatted = when {
                reason.equals("accessNotConfigured", ignoreCase = true) ->
                    "Sheets API (${resp.statusCode}, $reason): Google Sheets API is not enabled for this Google Cloud project."
                resp.statusCode == 401 ->
                    "Sheets API (401${reason?.let { ", $it" } ?: ""}): Authorization expired or revoked. Please reconnect Google Sheets."
                resp.statusCode == 403 && reason.equals("insufficientPermissions", ignoreCase = true) ->
                    "Sheets API (403, insufficientPermissions): Missing required spreadsheets permission."
                resp.statusCode == 403 ->
                    "Sheets API (403${reason?.let { ", $it" } ?: ""}): Access restricted. ${combinedMsg.ifBlank { "Verify Sheets API & account permissions." }}"
                combinedMsg.isNotBlank() && reason != null ->
                    "Sheets API (${resp.statusCode}, $reason): $combinedMsg"
                combinedMsg.isNotBlank() ->
                    "Sheets API (${resp.statusCode}): $combinedMsg"
                reason != null ->
                    "Sheets API HTTP ${resp.statusCode} ($reason)"
                else ->
                    "Sheets API HTTP ${resp.statusCode}"
            }
            formatted to reason
        } catch (_: Exception) {
            val safeBody = GoogleSheetsOAuthHelper.redactSensitiveText(resp.body.take(120))
            "Sheets API HTTP ${resp.statusCode}${if (safeBody.isNotBlank()) ": $safeBody" else ""}" to null
        }
    }

    private fun extractErrorMessage(resp: SheetsHttpResponse): String = extractErrorDetails(resp).first
}
