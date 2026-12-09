package com.example.data.sheets

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppsScriptWebhookPayload(
    val action: String,
    val branchId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val items: JSONArray = JSONArray(),
    val totalAmount: Double = 0.0,
    val staffName: String = "",
    val extras: Map<String, Any?> = emptyMap()
) {
    fun toJsonString(): String {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)
        return JSONObject().apply {
            put("action", action)
            put("branchId", branchId.ifBlank { "VJ-HQ" })
            put("timestamp", isoFormatter.format(Date(timestamp)))
            put("timestampMs", timestamp)
            put("items", items)
            put("totalAmount", totalAmount)
            put("staffName", staffName.ifBlank { "VJ Staff" })
            for ((key, value) in extras) {
                if (key !in RESERVED_KEYS && value != null) {
                    put(key, value)
                }
            }
        }.toString()
    }

    companion object {
        private val RESERVED_KEYS = setOf("action", "branchId", "timestamp", "timestampMs", "items", "totalAmount", "staffName")
    }
}

data class WebhookPostResult(
    val skipped: Boolean = false,
    val statusCode: Int = 200,
    val responseBody: String = "",
    val latencyMs: Long = 0L
)

interface WebhookTransport {
    suspend fun postJson(url: String, jsonBody: String): WebhookPostResult
}

class OkHttpWebhookTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) : WebhookTransport {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun postJson(url: String, jsonBody: String): WebhookPostResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val request = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", "application/json, text/plain, */*")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            WebhookPostResult(
                skipped = false,
                statusCode = response.code,
                responseBody = body,
                latencyMs = latency
            )
        }
    }
}

class AppsScriptWebhookException(val statusCode: Int, message: String) : IllegalStateException(message)

/**
 * Zero-OAuth HTTP POST JSON client for syncing Bills, Cash Collections, and Stock Updates
 * directly to a configurable Google Apps Script Web App URL (`sheetWebhookUrl`).
 *
 * When `sheetWebhookUrl` is blank, all sync calls complete silently with `skipped = true`
 * without triggering any OAuth consent UI or error popups.
 */
class AppsScriptWebhookClient(
    private val transport: WebhookTransport = OkHttpWebhookTransport()
) {
    private val tag = "AppsScriptWebhook"

    suspend fun postPayload(
        webhookUrl: String,
        payload: AppsScriptWebhookPayload
    ): Result<WebhookPostResult> = withContext(Dispatchers.IO) {
        val cleanUrl = webhookUrl.trim()
        if (cleanUrl.isBlank()) {
            return@withContext Result.success(WebhookPostResult(skipped = true, statusCode = 0))
        }
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid Sheet Webhook URL. Must start with https://")
            )
        }
        return@withContext try {
            val bodyJson = payload.toJsonString()
            val response = transport.postJson(cleanUrl, bodyJson)
            if (response.statusCode in 200..299 || response.statusCode == 302) {
                Result.success(response)
            } else {
                val snippet = response.responseBody.take(180)
                Log.w(tag, "Webhook returned HTTP ${response.statusCode}: $snippet")
                Result.failure(
                    AppsScriptWebhookException(
                        statusCode = response.statusCode,
                        message = "Apps Script webhook HTTP ${response.statusCode}${if (snippet.isNotBlank()) ": $snippet" else ""}"
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(tag, "Webhook POST failed: ${e.message}")
            Result.failure(e)
        }
    }
}
