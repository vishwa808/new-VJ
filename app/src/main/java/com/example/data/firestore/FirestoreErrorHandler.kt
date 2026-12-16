package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.sheets.AppsScriptHtmlResponseException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

const val PLACEHOLDER_FIREBASE_PROJECT_ID = "vj-agency-offline"
private const val PLACEHOLDER_FIREBASE_API_KEY = "AIzaSyOfflineBuildPlaceholderKey"

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

enum class SyncDiagnosticKind {
    HEALTHY,
    PLACEHOLDER_GOOGLE_SERVICES,
    GOOGLE_SIGN_IN_REQUIRED,
    FIRESTORE_PERMISSION_DENIED,
    APPS_SCRIPT_HTML_RESPONSE
}

data class SyncDiagnosticBanner(
    val kind: SyncDiagnosticKind,
    val title: String,
    val detail: String
)

fun isPlaceholderGoogleServices(context: Context): Boolean {
    return runCatching {
        val apps = FirebaseApp.getApps(context.applicationContext)
        val options = apps.firstOrNull()?.options ?: return@runCatching false
        val projectId = options.projectId?.trim().orEmpty()
        val apiKey = options.apiKey.trim()
        projectId.equals(PLACEHOLDER_FIREBASE_PROJECT_ID, ignoreCase = true) ||
            apiKey == PLACEHOLDER_FIREBASE_API_KEY
    }.getOrDefault(false)
}

fun isFirebaseCloudUserSignedIn(context: Context): Boolean {
    return runCatching {
        val apps = FirebaseApp.getApps(context.applicationContext)
        if (apps.isEmpty()) return@runCatching false
        if (isPlaceholderGoogleServices(context)) return@runCatching false
        Firebase.auth.currentUser != null
    }.getOrDefault(false)
}

fun isPermissionDeniedError(error: Throwable?): Boolean {
    if (error == null) return false
    return generateSequence(error) { it.cause }.any { cause ->
        (cause as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            cause.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true
    }
}

fun isAppsScriptHtmlErrorMessage(message: String?): Boolean {
    if (message.isNullOrBlank()) return false
    val lower = message.lowercase()
    return lower.contains("returned html") ||
        lower.contains("<!doctype") ||
        lower.contains("<html") ||
        lower.contains("who has access")
}

fun buildSyncDiagnosticBanners(
    isPlaceholderConfig: Boolean,
    isFirebaseSignedIn: Boolean,
    lastFirestoreError: String?,
    lastWebhookError: String?
): List<SyncDiagnosticBanner> {
    val banners = mutableListOf<SyncDiagnosticBanner>()
    if (isPlaceholderConfig) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.PLACEHOLDER_GOOGLE_SERVICES,
            title = "Placeholder google-services detected",
            detail = "This build uses the offline placeholder Firebase config (project_id: $PLACEHOLDER_FIREBASE_PROJECT_ID). Cloud Firestore sync and Google Sign-In are disabled; local Room storage remains active."
        )
    } else if (!isFirebaseSignedIn) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.GOOGLE_SIGN_IN_REQUIRED,
            title = "Cloud sync paused: Google sign-in required",
            detail = "Sign in with an authorized Google account to sync with Cloud Firestore. All billing, catalog, and shop records continue working offline in Room."
        )
    }

    if (!lastFirestoreError.isNullOrBlank() &&
        lastFirestoreError.contains("PERMISSION_DENIED", ignoreCase = true)
    ) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.FIRESTORE_PERMISSION_DENIED,
            title = "Firestore PERMISSION_DENIED",
            detail = "Cloud Firestore rejected this request. Confirm your Google account is registered in Admin Staff Management / firestore.rules and that rules are deployed."
        )
    }

    if (isAppsScriptHtmlErrorMessage(lastWebhookError)) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.APPS_SCRIPT_HTML_RESPONSE,
            title = "Apps Script returned HTML instead of JSON",
            detail = AppsScriptHtmlResponseException.HTML_RESPONSE_ERROR_MESSAGE
        )
    }
    return banners
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
