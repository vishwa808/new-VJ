package com.example.util

import com.example.BuildConfig
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Secret-redacted Firebase Crashlytics observability helper.
 *
 * Strictly strips emails, Indian mobile numbers, PINs, passwords, tokens, and API keys
 * before setting custom keys, breadcrumbs, or recording non-fatal exceptions.
 */
object CrashReporter {

    private const val MAX_KEY_LEN = 120
    private const val MAX_MSG_LEN = 320

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val PHONE_REGEX = Regex("(?<!\\d)(?:\\+?91[\\s-]?)?[6-9]\\d{9}(?!\\d)")
    private val SECRET_KV_REGEX = Regex(
        "(?i)\\b(pin|password|passcode|token|secret|authorization|api_?key|key)\\b\\s*[:=]\\s*[^\\s,;]+"
    )

    fun redactPii(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(EMAIL_REGEX, "[REDACTED_EMAIL]")
            .replace(PHONE_REGEX, "[REDACTED_PHONE]")
            .replace(SECRET_KV_REGEX) { match -> "${match.groupValues[1]}=[REDACTED]" }
            .trim()
    }

    fun setRoleContext(
        role: String,
        appVersion: String = BuildConfig.VERSION_NAME
    ) {
        val safeRole = redactPii(role).ifBlank { "UNKNOWN" }.take(MAX_KEY_LEN)
        val safeVersion = redactPii(appVersion).ifBlank { "unknown" }.take(MAX_KEY_LEN)
        runCatching {
            FirebaseCrashlytics.getInstance().apply {
                setCustomKey("role", safeRole)
                setCustomKey("app_version", safeVersion)
            }
        }
    }

    fun logBreadcrumb(tag: String, message: String) {
        val safeTag = redactPii(tag).ifBlank { "VJ" }.take(40)
        val safeMsg = redactPii(message).take(MAX_MSG_LEN)
        if (safeMsg.isBlank()) return
        runCatching {
            FirebaseCrashlytics.getInstance().log("[$safeTag] $safeMsg")
        }
    }

    fun recordNonFatal(
        throwable: Throwable?,
        role: String,
        collection: String,
        operation: String,
        errorCode: String,
        appVersion: String = BuildConfig.VERSION_NAME
    ) {
        val safeRole = redactPii(role).ifBlank { "UNKNOWN" }.take(MAX_KEY_LEN)
        val safeCollection = redactPii(collection).ifBlank { "unknown" }.take(MAX_KEY_LEN)
        val safeOperation = redactPii(operation).ifBlank { "unknown" }.take(MAX_KEY_LEN)
        val safeCode = redactPii(errorCode).ifBlank { "UNKNOWN" }.take(MAX_KEY_LEN)
        val safeVersion = redactPii(appVersion).ifBlank { "unknown" }.take(MAX_KEY_LEN)
        val safeDetail = redactPii(throwable?.message).take(MAX_MSG_LEN)

        val breadcrumb = "[$safeCode] role=$safeRole op=$safeOperation col=$safeCollection v=$safeVersion" +
            if (safeDetail.isNotEmpty()) " msg=$safeDetail" else ""

        runCatching {
            val crashlytics = FirebaseCrashlytics.getInstance()
            crashlytics.setCustomKey("role", safeRole)
            crashlytics.setCustomKey("collection", safeCollection)
            crashlytics.setCustomKey("operation", safeOperation)
            crashlytics.setCustomKey("error_code", safeCode)
            crashlytics.setCustomKey("app_version", safeVersion)
            crashlytics.log(breadcrumb)

            val safeException = RedactedNonFatalException(
                "[$safeCode] $safeCollection/$safeOperation: ${safeDetail.ifBlank { throwable?.javaClass?.simpleName ?: "UnexpectedError" }}",
                throwable?.let { sanitizeCause(it) }
            )
            crashlytics.recordException(safeException)
        }
    }

    private fun sanitizeCause(cause: Throwable): Throwable? {
        val redacted = redactPii(cause.message).take(MAX_MSG_LEN)
        return if (redacted == (cause.message ?: "").trim()) {
            cause
        } else {
            RuntimeException("${cause.javaClass.simpleName}: $redacted")
        }
    }

    private class RedactedNonFatalException(
        message: String,
        cause: Throwable?
    ) : RuntimeException(message, cause)
}
