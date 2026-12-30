package com.example.data.firestore

import com.example.data.model.SyncOutboxEntity
import com.example.data.service.CloudTelemetrySnapshot
import com.example.data.service.LiveSyncTelemetryState

data class SyncDiagnosticsReportInput(
    val versionName: String,
    val versionCode: Int,
    val generatedAtMs: Long,
    val isNetworkOnline: Boolean,
    val networkTransport: String,
    val activeEmail: String,
    val roleLabel: String,
    val isEmailVerified: Boolean,
    val scopedStaffId: String,
    val scopedRoute: String,
    val scopeSource: String,
    val cloudSyncHealth: CloudSyncHealthSnapshot,
    val liveSyncState: LiveSyncTelemetryState,
    val telemetrySnapshot: CloudTelemetrySnapshot,
    val outboxEvents: List<SyncOutboxEntity>,
    val autoRetryHaltCode: String?,
    val lastSyncNowResult: String?,
    val probeRateLimitNote: String
)

object SyncDiagnosticsReportBuilder {

    private val secretPatterns = listOf(
        Regex("""AIza[0-9A-Za-z\-_]{20,}"""),
        Regex("""ya29\.[0-9A-Za-z\-_]+"""),
        Regex("""(?i)Bearer\s+[A-Za-z0-9\-_.~+/=]+"""),
        Regex("""(?i)\b(token|secret|password|pin|api[_-]?key)\s*[:=]\s*\S+""")
    )

    fun redactSecrets(raw: String): String {
        var sanitized = raw
        secretPatterns.forEach { regex ->
            sanitized = sanitized.replace(regex, "[REDACTED]")
        }
        return sanitized
    }

    fun buildPlainTextReport(input: SyncDiagnosticsReportInput): String {
        val sb = StringBuilder()
        sb.appendLine("=== VJ Agency Sync Diagnostics Report ===")
        sb.appendLine("App Version: ${input.versionName} (${input.versionCode})")
        sb.appendLine("Generated At (epochMs): ${input.generatedAtMs}")
        sb.appendLine("Network: ${if (input.isNetworkOnline) "ONLINE" else "OFFLINE"} (${input.networkTransport})")
        sb.appendLine("User: ${input.activeEmail.ifBlank { "not-signed-in" }} | Role: ${input.roleLabel} | emailVerified=${input.isEmailVerified}")
        sb.appendLine("Scope: staffId=${input.scopedStaffId.ifBlank { "none" }} | route=${input.scopedRoute.ifBlank { "none" }} | source=${input.scopeSource}")
        sb.appendLine("Health: ${input.cloudSyncHealth.diagnosticState.name} (${input.cloudSyncHealth.level.name})")
        sb.appendLine("Error Code: ${input.cloudSyncHealth.errorCode ?: input.liveSyncState.lastErrorCode ?: "NONE"}")
        sb.appendLine("Auto-Retry Breaker: ${input.autoRetryHaltCode?.let { "HALTED ($it)" } ?: "NORMAL"}")
        sb.appendLine("Probe Rate Limit: ${input.probeRateLimitNote}")
        sb.appendLine("Last Sync Now: ${input.lastSyncNowResult?.ifBlank { "none" } ?: "none"}")

        val snapAgeSec = if (input.telemetrySnapshot.lastServerReadAtMs > 0L) {
            ((input.generatedAtMs - input.telemetrySnapshot.lastServerReadAtMs).coerceAtLeast(0L)) / 1000L
        } else {
            -1L
        }
        val ageStr = if (snapAgeSec >= 0L) "${snapAgeSec}s ago" else "never"

        sb.appendLine()
        sb.appendLine("--- Listeners (lastServerSnapshot=$ageStr) ---")
        fun streamStatus(active: Boolean, err: String?): String = when {
            !err.isNullOrBlank() -> "ERR($err)"
            active && input.liveSyncState.hasServerConfirmedSnapshot -> "LIVE"
            active -> "SYNCING"
            else -> "OFF"
        }
        sb.appendLine("products: ${streamStatus(input.liveSyncState.productsListenerActive, input.liveSyncState.productsListenerError)}")
        sb.appendLine("orders: ${streamStatus(input.liveSyncState.ordersListenerActive, input.liveSyncState.ordersListenerError)}")
        sb.appendLine("shops: ${streamStatus(input.liveSyncState.retailersListenerActive, input.liveSyncState.retailersListenerError)}")
        sb.appendLine("totalActiveListeners: ${input.cloudSyncHealth.activeListenerCount}")
        val lastListenerMsg = input.liveSyncState.lastError ?: input.telemetrySnapshot.lastListenerError ?: "none"
        sb.appendLine("lastListenerMessage: $lastListenerMsg")

        val pendingCount = input.outboxEvents.count { it.firestoreStatus == "PENDING" || it.firestoreStatus == "RETRY" }
        val failedList = input.outboxEvents.filter { it.firestoreStatus == "FAILED" || it.status == "FAILED" }
        sb.appendLine()
        sb.appendLine("--- Outbox (pending=$pendingCount, failed=${failedList.size}) ---")
        failedList.take(5).forEach { ev ->
            val err = ev.lastError?.take(140) ?: "unknown error"
            sb.appendLine("- [${ev.eventType}/${ev.entityId}]: $err")
        }

        return redactSecrets(sb.toString().trimEnd())
    }
}
