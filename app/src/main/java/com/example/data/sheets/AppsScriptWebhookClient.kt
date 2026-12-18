package com.example.data.sheets

import android.util.Log
import com.example.BuildConfig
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
import java.util.concurrent.atomic.AtomicBoolean

data class AppsScriptWebhookPayload(
    val action: String,
    val branchId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val items: JSONArray = JSONArray(),
    val totalAmount: Double = 0.0,
    val staffName: String = "",
    val extras: Map<String, Any?> = emptyMap(),
    val token: String = ""
) {
    fun toJsonString(): String {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)
        val cleanToken = token.trim()
        return JSONObject().apply {
            put("action", action)
            put("branchId", branchId.ifBlank { "VJ-HQ" })
            put("timestamp", isoFormatter.format(Date(timestamp)))
            put("timestampMs", timestamp)
            put("items", items)
            put("totalAmount", totalAmount)
            put("staffName", staffName.ifBlank { "VJ Staff" })
            if (cleanToken.isNotBlank() && !cleanToken.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) {
                put("token", cleanToken)
            }
            for ((key, value) in extras) {
                if (key !in RESERVED_KEYS && value != null) {
                    put(key, value)
                }
            }
        }.toString()
    }

    companion object {
        private val RESERVED_KEYS = setOf(
            "action",
            "branchId",
            "timestamp",
            "timestampMs",
            "items",
            "totalAmount",
            "staffName",
            "token"
        )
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
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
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

        val call = client.newCall(request)
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWith(Result.failure(e))
                    }
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    try {
                        response.use { res ->
                            val body = res.body?.string().orEmpty()
                            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                            val result = WebhookPostResult(
                                skipped = false,
                                statusCode = res.code,
                                responseBody = body,
                                latencyMs = latency
                            )
                            if (continuation.isActive) {
                                continuation.resumeWith(Result.success(result))
                            }
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) {
                            continuation.resumeWith(Result.failure(e))
                        }
                    }
                }
            })
        }
    }
}

class AppsScriptWebhookException(val statusCode: Int, message: String) : IllegalStateException(message)

class AppsScriptHtmlResponseException(
    val statusCode: Int,
    message: String = HTML_RESPONSE_ERROR_MESSAGE
) : IllegalStateException(message) {
    companion object {
        const val HTML_RESPONSE_ERROR_MESSAGE =
            "Apps Script webhook returned HTML instead of JSON. Check the Web App deployment URL and set 'Who has access' to 'Anyone'."
    }
}

/**
 * HTTP POST JSON client for syncing Bills, Cash Collections, and Stock Updates
 * directly to a configurable Google Apps Script Web App URL (`sheetWebhookUrl`).
 *
 * When `sheetWebhookUrl` is blank or `"UNSET"`, all sync calls complete cleanly with `skipped = true`
 * and log a single warning without crashing.
 */
class AppsScriptWebhookClient(
    private val transport: WebhookTransport = OkHttpWebhookTransport(),
    private val defaultTokenProvider: () -> String = { BuildConfig.SHEET_WEBHOOK_TOKEN }
) {
    private val tag = "AppsScriptWebhook"

    suspend fun postPayload(
        webhookUrl: String,
        payload: AppsScriptWebhookPayload
    ): Result<WebhookPostResult> = withContext(Dispatchers.IO) {
        val cleanUrl = webhookUrl.trim()
        if (cleanUrl.isBlank() || cleanUrl.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) {
            if (warnedUnsetWebhook.compareAndSet(false, true)) {
                Log.w(tag, "SHEET_WEBHOOK_URL is UNSET — Google Sheets webhook sync is disabled.")
            }
            return@withContext Result.success(WebhookPostResult(skipped = true, statusCode = 0))
        }
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid Sheet Webhook URL. Must start with https://")
            )
        }
        return@withContext try {
            val effectiveToken = payload.token.trim()
                .ifBlank { defaultTokenProvider().trim() }
                .takeIf { it.isNotBlank() && !it.equals(GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true) }
                .orEmpty()
            val payloadWithToken = if (effectiveToken.isNotBlank() && payload.token != effectiveToken) {
                payload.copy(token = effectiveToken)
            } else {
                payload
            }
            val bodyJson = payloadWithToken.toJsonString()
            val response = transport.postJson(cleanUrl, bodyJson)
            if (isHtmlResponse(response.responseBody)) {
                Log.w(tag, "Webhook returned HTML (HTTP ${response.statusCode}) instead of JSON")
                return@withContext Result.failure(
                    AppsScriptHtmlResponseException(statusCode = response.statusCode)
                )
            }
            if (response.statusCode == 401 || response.statusCode == 403) {
                Log.w(tag, "Webhook rejected authorization (HTTP ${response.statusCode})")
                return@withContext Result.failure(
                    AppsScriptWebhookException(
                        statusCode = response.statusCode,
                        message = "Apps Script webhook token/access rejected (HTTP ${response.statusCode}). Verify SHEET_WEBHOOK_TOKEN and deployment access."
                    )
                )
            }
            if (response.statusCode in 200..299 || response.statusCode == 302) {
                val trimmedBody = response.responseBody.trim()
                if (trimmedBody.isEmpty()) {
                    return@withContext Result.failure(
                        AppsScriptWebhookException(
                            statusCode = response.statusCode,
                            message = "Apps Script webhook returned empty response (HTTP ${response.statusCode}). Expected JSON with {\"ok\": true}."
                        )
                    )
                }
                val parsedJson = runCatching { JSONObject(trimmedBody) }.getOrNull()
                    ?: return@withContext Result.failure(
                        AppsScriptWebhookException(
                            statusCode = response.statusCode,
                            message = "Apps Script webhook returned invalid JSON (HTTP ${response.statusCode}). Expected JSON with {\"ok\": true}."
                        )
                    )

                val hasOk = parsedJson.has("ok")
                val okValue = hasOk && parsedJson.optBoolean("ok", false)
                val statusValue = parsedJson.optString("status", "").trim()
                val isExplicitSuccess = okValue ||
                    statusValue.equals("success", ignoreCase = true) ||
                    statusValue.equals("ok", ignoreCase = true)

                if (!isExplicitSuccess) {
                    val serverError = parsedJson.optString("error")
                        .ifBlank { parsedJson.optString("message") }
                    val safeServerError = GoogleSheetsOAuthHelper.redactSensitiveText(serverError)
                    val isTokenError = safeServerError.contains("token", ignoreCase = true) ||
                        safeServerError.contains("unauthoriz", ignoreCase = true) ||
                        safeServerError.contains("forbidden", ignoreCase = true) ||
                        safeServerError.contains("secret", ignoreCase = true)
                    val finalMessage = when {
                        isTokenError -> "Apps Script webhook token rejected (HTTP ${response.statusCode}): ${safeServerError.ifBlank { "Invalid token" }}"
                        safeServerError.isNotBlank() -> safeServerError
                        else -> "Apps Script webhook response missing explicit success indicator ({\"ok\": true} or {\"status\": \"ok\"})."
                    }
                    return@withContext Result.failure(
                        AppsScriptWebhookException(statusCode = response.statusCode, message = finalMessage)
                    )
                }
                Result.success(response)
            } else {
                val snippet = GoogleSheetsOAuthHelper.redactSensitiveText(response.responseBody.take(180))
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
        } catch (e: java.net.SocketTimeoutException) {
            Log.w(tag, "Webhook POST timed out")
            Result.failure(java.net.SocketTimeoutException("Apps Script webhook request timed out."))
        } catch (e: java.io.InterruptedIOException) {
            Log.w(tag, "Webhook POST timed out (interrupted I/O)")
            Result.failure(java.io.InterruptedIOException("Apps Script webhook request timed out."))
        } catch (e: Exception) {
            val safeMsg = GoogleSheetsOAuthHelper.redactSensitiveText(e.message.orEmpty())
            Log.w(tag, "Webhook POST failed: $safeMsg")
            Result.failure(if (safeMsg != e.message) IllegalStateException(safeMsg, e) else e)
        }
    }

    companion object {
        private val warnedUnsetWebhook = AtomicBoolean(false)

        fun isHtmlResponse(body: String): Boolean {
            val trimmed = body.trimStart()
            if (trimmed.isEmpty()) return false
            val lower = trimmed.lowercase(Locale.US)
            return lower.startsWith("<!doctype html") ||
                lower.startsWith("<html") ||
                lower.startsWith("<head") ||
                lower.startsWith("<body") ||
                lower.startsWith("<title") ||
                lower.contains("accounts.google.com/servicelogin") ||
                (lower.startsWith("<") && (lower.contains("<html") || lower.contains("</html>")))
        }
    }
}
