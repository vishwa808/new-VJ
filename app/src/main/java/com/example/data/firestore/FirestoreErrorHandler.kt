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
    GOOGLE_SIGN_IN_UNAVAILABLE,
    GOOGLE_SIGN_IN_REQUIRED,
    EMAIL_VERIFICATION_REQUIRED,
    CLOUD_ROLE_UNAUTHORIZED,
    FIRESTORE_PERMISSION_DENIED,
    APPS_SCRIPT_HTML_RESPONSE
}

data class SyncDiagnosticBanner(
    val kind: SyncDiagnosticKind,
    val title: String,
    val detail: String
)

enum class CloudSyncHealthLevel(val headline: String) {
    PLACEHOLDER_CONFIG("Offline placeholder config — Cloud sync disabled"),
    NOT_CONFIGURED("Firebase not configured"),
    GOOGLE_SIGN_IN_UNAVAILABLE("Firebase configured — Google Sign-In unavailable"),
    SIGN_IN_REQUIRED("Firebase configured — Sign-in required"),
    ACCESS_DENIED("Authentication successful — Access denied"),
    OFFLINE_QUEUE_WAITING("Offline — Changes waiting to sync"),
    DEGRADED("Firestore degraded — Reconnecting"),
    LIVE_HEALTHY("Firestore Live — Synchronization healthy")
}

enum class CloudDiagnosticState(val label: String) {
    NOT_CONFIGURED("NOT_CONFIGURED"),
    SIGN_IN_REQUIRED("SIGN_IN_REQUIRED"),
    EMAIL_NOT_VERIFIED("EMAIL_NOT_VERIFIED"),
    NOT_AUTHORIZED("NOT_AUTHORIZED"),
    CONNECTING("CONNECTING"),
    CACHE_ONLY("CACHE_ONLY"),
    DEGRADED("DEGRADED"),
    LIVE("LIVE"),
    OFFLINE("OFFLINE")
}

enum class FinanceSyncStatus(val label: String) {
    LIVE("LIVE"),
    QUEUED("QUEUED"),
    FAILED("FAILED")
}

data class FinanceSyncSummary(
    val status: FinanceSyncStatus = FinanceSyncStatus.QUEUED,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val detail: String = "Awaiting server-confirmed finance snapshot"
)

enum class OptionalIntegrationStatus(val label: String) {
    CONFIGURED_CONNECTED("CONNECTED"),
    CONFIGURED_ERROR("ERROR"),
    OPTIONAL_STANDBY("OPTIONAL STANDBY")
}

data class CloudSyncHealthSnapshot(
    val level: CloudSyncHealthLevel,
    val headline: String,
    val detail: String,
    val firebaseConfigured: Boolean,
    val isPlaceholderConfig: Boolean,
    val projectId: String,
    val isGoogleSignedIn: Boolean,
    val signedInEmail: String,
    val isEmailVerified: Boolean,
    val isRoleAuthorized: Boolean,
    val roleLabel: String,
    val isNetworkOnline: Boolean,
    val activeListenerCount: Int,
    val hasServerConfirmedSnapshot: Boolean,
    val isCacheOnlySnapshot: Boolean,
    val lastServerReadAtMs: Long,
    val lastServerWriteAtMs: Long,
    val firestorePendingCount: Int,
    val firestoreFailedCount: Int,
    val sheetsPendingCount: Int,
    val sheetsFailedCount: Int,
    val lastFailureReason: String?,
    val isGenuineCloudSyncHealthy: Boolean,
    val isGoogleSignInAvailable: Boolean = true,
    val diagnosticState: CloudDiagnosticState = CloudDiagnosticState.DEGRADED,
    val errorCode: String? = null,
    val recommendedAction: String = "",
    val financeSyncStatus: FinanceSyncStatus = FinanceSyncStatus.QUEUED,
    val financePendingCount: Int = 0,
    val financeFailedCount: Int = 0,
    val financeDetail: String = "Awaiting server-confirmed finance snapshot",
    val driveIntegrationStatus: OptionalIntegrationStatus = OptionalIntegrationStatus.OPTIONAL_STANDBY,
    val driveDetail: String = "Optional — Backup not linked",
    val sheetsIntegrationStatus: OptionalIntegrationStatus = OptionalIntegrationStatus.OPTIONAL_STANDBY,
    val sheetsDetail: String = "Optional — Webhook/Workbook not configured"
)

internal fun ensureFirebaseAppsInitialized(context: Context): List<FirebaseApp> {
    return runCatching {
        val appContext = context.applicationContext
        val apps = FirebaseApp.getApps(appContext)
        if (apps.isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
        FirebaseApp.getApps(appContext)
    }.getOrDefault(emptyList())
}

fun resolveConfiguredFirebaseProjectId(context: Context): String {
    return runCatching {
        val apps = ensureFirebaseAppsInitialized(context)
        apps.firstOrNull()?.options?.projectId?.trim().orEmpty()
    }.getOrDefault("")
}

fun isPlaceholderGoogleServices(context: Context): Boolean {
    return runCatching {
        val apps = ensureFirebaseAppsInitialized(context)
        val options = apps.firstOrNull()?.options ?: return@runCatching false
        val projectId = options.projectId?.trim().orEmpty()
        val apiKey = options.apiKey.trim()
        projectId.equals(PLACEHOLDER_FIREBASE_PROJECT_ID, ignoreCase = true) ||
            apiKey == PLACEHOLDER_FIREBASE_API_KEY
    }.getOrDefault(false)
}

fun isFirebaseCloudUserSignedIn(context: Context): Boolean {
    return runCatching {
        val apps = ensureFirebaseAppsInitialized(context)
        if (apps.isEmpty()) return@runCatching false
        if (isPlaceholderGoogleServices(context)) return@runCatching false
        Firebase.auth.currentUser != null
    }.getOrDefault(false)
}

fun hasVerifiedSignedInUser(context: Context): Boolean {
    return runCatching {
        val apps = ensureFirebaseAppsInitialized(context)
        if (apps.isEmpty()) return@runCatching false
        if (isPlaceholderGoogleServices(context)) return@runCatching false
        val user = Firebase.auth.currentUser ?: return@runCatching false
        user.isEmailVerified
    }.getOrDefault(false)
}

fun isPermissionDeniedError(error: Throwable?): Boolean {
    if (error == null) return false
    return generateSequence(error) { it.cause }.any { cause ->
        (cause as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            cause.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true
    }
}

fun extractFirestoreErrorCode(error: Throwable?): String? {
    if (error == null) return null
    val fsEx = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    if (fsEx != null) return fsEx.code.name
    val combined = generateSequence(error) { it.cause }
        .mapNotNull { it.message }
        .joinToString(" | ")
    return extractErrorCodeFromMessage(combined)
}

fun extractErrorCodeFromMessage(message: String?): String? {
    if (message.isNullOrBlank()) return null
    val knownCodes = listOf(
        "PERMISSION_DENIED",
        "UNAUTHENTICATED",
        "UNAVAILABLE",
        "DEADLINE_EXCEEDED",
        "FAILED_PRECONDITION",
        "INVALID_ARGUMENT",
        "NOT_FOUND",
        "RESOURCE_EXHAUSTED",
        "UNKNOWN_EVENT_TYPE",
        "EMAIL_NOT_VERIFIED",
        "NOT_AUTHORIZED"
    )
    return knownCodes.firstOrNull { message.contains(it, ignoreCase = true) }
}

fun isAppsScriptHtmlErrorMessage(message: String?): Boolean {
    if (message.isNullOrBlank()) return false
    val lower = message.lowercase()
    return lower.contains("returned html") ||
        lower.contains("<!doctype") ||
        lower.contains("<html") ||
        lower.contains("who has access")
}

fun computeFinanceSyncSummary(
    financePendingCount: Int,
    financeFailedCount: Int,
    financeError: String?,
    isNetworkOnline: Boolean,
    isCloudAuthorized: Boolean,
    isCashClosingLive: Boolean
): FinanceSyncSummary {
    val cleanFinanceErr = financeError?.trim()?.takeIf { it.isNotEmpty() }
    return when {
        financeFailedCount > 0 || cleanFinanceErr != null -> FinanceSyncSummary(
            status = FinanceSyncStatus.FAILED,
            pendingCount = financePendingCount,
            failedCount = financeFailedCount,
            detail = buildString {
                if (financeFailedCount > 0) append("$financeFailedCount failed finance record(s)")
                if (cleanFinanceErr != null) {
                    if (isNotEmpty()) append(" • ")
                    append(cleanFinanceErr)
                }
            }
        )
        financePendingCount > 0 -> FinanceSyncSummary(
            status = FinanceSyncStatus.QUEUED,
            pendingCount = financePendingCount,
            failedCount = 0,
            detail = if (isNetworkOnline) {
                "$financePendingCount financial update(s) queued for cloud sync"
            } else {
                "Offline — $financePendingCount financial update(s) queued in Room"
            }
        )
        !isCloudAuthorized -> FinanceSyncSummary(
            status = FinanceSyncStatus.QUEUED,
            pendingCount = 0,
            failedCount = 0,
            detail = "Local ledger active • Verified Google login required for cloud sync"
        )
        !isNetworkOnline -> FinanceSyncSummary(
            status = FinanceSyncStatus.QUEUED,
            pendingCount = 0,
            failedCount = 0,
            detail = "Device offline — financial changes queue automatically"
        )
        isCashClosingLive -> FinanceSyncSummary(
            status = FinanceSyncStatus.LIVE,
            pendingCount = 0,
            failedCount = 0,
            detail = "Server-confirmed orders, payments, expenses & daily closings live"
        )
        else -> FinanceSyncSummary(
            status = FinanceSyncStatus.QUEUED,
            pendingCount = 0,
            failedCount = 0,
            detail = "Awaiting server-confirmed finance snapshot"
        )
    }
}

fun recommendedActionForDiagnostic(
    state: CloudDiagnosticState,
    errorCode: String?,
    firestoreFailedCount: Int
): String = when (state) {
    CloudDiagnosticState.NOT_CONFIGURED ->
        "Ensure app/google-services.json matches project gen-lang-client-0123639539."
    CloudDiagnosticState.SIGN_IN_REQUIRED ->
        "Sign in with your authorized Google account (e.g., Admin or active Staff)."
    CloudDiagnosticState.EMAIL_NOT_VERIFIED ->
        "Verify your Google account email, then tap Refresh authorization status."
    CloudDiagnosticState.NOT_AUTHORIZED ->
        "Verify /users/{email} (active=true) & /authorized_emails/{email} (isActive=true), then tap Refresh authorization."
    CloudDiagnosticState.OFFLINE ->
        "Restore internet access; queued local changes will flush automatically."
    CloudDiagnosticState.CONNECTING ->
        "Wait for initial Firestore snapshot or tap Recheck connection."
    CloudDiagnosticState.CACHE_ONLY ->
        "Only local Firestore cache responded so far. Tap Recheck connection to run a server probe."
    CloudDiagnosticState.DEGRADED -> when {
        firestoreFailedCount > 0 ->
            "Inspect failed outbox events and tap Retry failed events after fixing rules/payload."
        errorCode.equals("PERMISSION_DENIED", ignoreCase = true) ->
            "Deploy firestore.rules for gen-lang-client-0123639539 and tap Refresh authorization status."
        else ->
            "Tap Recheck connection to verify Firestore server read & write health."
    }
    CloudDiagnosticState.LIVE ->
        "Cross-device real-time synchronization is healthy."
}

fun deduplicateFirestoreErrorPrefix(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    // Collapse repeated "<CODE>: <CODE>: ..." (e.g., "PERMISSION_DENIED: PERMISSION_DENIED: ...")
    return trimmed.replace(Regex("^([A-Z_]{3,32}):\\s+\\1:\\s*"), "$1: ")
}

fun computeCloudSyncHealthSnapshot(
    firebaseConfigured: Boolean,
    isPlaceholderConfig: Boolean,
    projectId: String = "",
    isGoogleSignedIn: Boolean,
    signedInEmail: String = "",
    isEmailVerified: Boolean,
    isRoleAuthorized: Boolean,
    roleLabel: String = "UNASSIGNED",
    isNetworkOnline: Boolean,
    activeListenerCount: Int,
    hasServerConfirmedSnapshot: Boolean,
    isCacheOnlySnapshot: Boolean = !hasServerConfirmedSnapshot,
    lastServerReadAtMs: Long = 0L,
    lastServerWriteAtMs: Long = 0L,
    firestorePendingCount: Int = 0,
    firestoreFailedCount: Int = 0,
    sheetsPendingCount: Int = 0,
    sheetsFailedCount: Int = 0,
    lastFailureReason: String? = null,
    isGoogleSignInAvailable: Boolean = true,
    googleSignInUnavailableReason: String? = null,
    lastErrorCode: String? = null,
    isInitialSyncConnecting: Boolean = false,
    financePendingCount: Int = 0,
    financeFailedCount: Int = 0,
    financeError: String? = null,
    financeIsLive: Boolean = hasServerConfirmedSnapshot && !isCacheOnlySnapshot,
    driveIntegrationStatus: OptionalIntegrationStatus = OptionalIntegrationStatus.OPTIONAL_STANDBY,
    driveDetail: String = "Optional — Backup not linked",
    sheetsIntegrationStatus: OptionalIntegrationStatus = OptionalIntegrationStatus.OPTIONAL_STANDBY,
    sheetsDetail: String = "Optional — Webhook/Workbook not configured"
): CloudSyncHealthSnapshot {
    val cleanError = deduplicateFirestoreErrorPrefix(lastFailureReason).takeIf { it.isNotEmpty() }
    val resolvedErrorCode = lastErrorCode?.trim()?.takeIf { it.isNotEmpty() }
        ?: extractErrorCodeFromMessage(cleanError)
    val level: CloudSyncHealthLevel
    val diagnosticState: CloudDiagnosticState
    val headline: String
    val detail: String

    when {
        isPlaceholderConfig -> {
            level = CloudSyncHealthLevel.PLACEHOLDER_CONFIG
            diagnosticState = CloudDiagnosticState.NOT_CONFIGURED
            headline = level.headline
            detail = "Build contains placeholder google-services.json ($PLACEHOLDER_FIREBASE_PROJECT_ID). Replace app/google-services.json with real Firebase project credentials."
        }
        !firebaseConfigured -> {
            level = CloudSyncHealthLevel.NOT_CONFIGURED
            diagnosticState = CloudDiagnosticState.NOT_CONFIGURED
            headline = level.headline
            detail = "FirebaseApp is not initialized. Local Room storage only; cross-device sync is disabled."
        }
        !isGoogleSignedIn && !isGoogleSignInAvailable -> {
            level = CloudSyncHealthLevel.GOOGLE_SIGN_IN_UNAVAILABLE
            diagnosticState = CloudDiagnosticState.SIGN_IN_REQUIRED
            headline = level.headline
            detail = googleSignInUnavailableReason?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In is unavailable on this device (missing default_web_client_id or Google Play Services). Local Room storage remains active."
        }
        !isGoogleSignedIn -> {
            level = CloudSyncHealthLevel.SIGN_IN_REQUIRED
            diagnosticState = CloudDiagnosticState.SIGN_IN_REQUIRED
            headline = level.headline
            detail = "Local PIN login does not authorize Cloud Firestore. Sign in with an authorized Google account for cross-device sync."
        }
        !isEmailVerified -> {
            level = CloudSyncHealthLevel.ACCESS_DENIED
            diagnosticState = CloudDiagnosticState.EMAIL_NOT_VERIFIED
            headline = "Signed in — Email verification required"
            detail = "Google account '${signedInEmail.ifBlank { "Signed-in user" }}' does not have a verified email. Cloud Firestore access blocked."
        }
        !isRoleAuthorized -> {
            level = CloudSyncHealthLevel.ACCESS_DENIED
            diagnosticState = CloudDiagnosticState.NOT_AUTHORIZED
            headline = level.headline
            detail = cleanError ?: "Account '${signedInEmail.ifBlank { "Signed-in user" }}' is not registered as active Admin or Staff in Firestore."
        }
        !isNetworkOnline -> {
            level = CloudSyncHealthLevel.OFFLINE_QUEUE_WAITING
            diagnosticState = CloudDiagnosticState.OFFLINE
            headline = level.headline
            val queueNote = if (firestorePendingCount > 0) " • $firestorePendingCount Firestore record(s) queued" else ""
            detail = "Device offline; changes saved in Room outbox$queueNote."
        }
        cleanError != null || firestoreFailedCount > 0 -> {
            level = CloudSyncHealthLevel.DEGRADED
            diagnosticState = CloudDiagnosticState.DEGRADED
            headline = if (resolvedErrorCode != null) {
                "Firestore degraded ($resolvedErrorCode)"
            } else {
                level.headline
            }
            detail = cleanError ?: "$firestoreFailedCount outbox record(s) failed sync and require inspection/retry."
        }
        activeListenerCount <= 0 && isInitialSyncConnecting -> {
            level = CloudSyncHealthLevel.DEGRADED
            diagnosticState = CloudDiagnosticState.CONNECTING
            headline = "Connecting to Cloud Firestore..."
            detail = "Verifying authorization and binding real-time Firestore listeners."
        }
        activeListenerCount <= 0 -> {
            level = CloudSyncHealthLevel.DEGRADED
            diagnosticState = CloudDiagnosticState.DEGRADED
            headline = level.headline
            detail = "Cloud listeners not bound yet. Waiting for real-time subscriptions."
        }
        !hasServerConfirmedSnapshot || isCacheOnlySnapshot -> {
            level = CloudSyncHealthLevel.DEGRADED
            diagnosticState = if (isInitialSyncConnecting && !isCacheOnlySnapshot) {
                CloudDiagnosticState.CONNECTING
            } else {
                CloudDiagnosticState.CACHE_ONLY
            }
            headline = if (diagnosticState == CloudDiagnosticState.CONNECTING) {
                "Connecting to Cloud Firestore..."
            } else {
                "Local cache only — Awaiting server confirmation"
            }
            detail = if (diagnosticState == CloudDiagnosticState.CONNECTING) {
                "Listeners active ($activeListenerCount stream(s)); awaiting first server confirmation."
            } else {
                "Awaiting server-confirmed Firestore snapshot (local cache only so far)."
            }
        }
        else -> {
            level = CloudSyncHealthLevel.LIVE_HEALTHY
            diagnosticState = CloudDiagnosticState.LIVE
            headline = level.headline
            detail = "Server-confirmed Cloud Firestore sync active ($activeListenerCount stream(s), ${signedInEmail.ifBlank { roleLabel }})."
        }
    }

    val isCloudAuthorized = firebaseConfigured && !isPlaceholderConfig && isGoogleSignedIn && isEmailVerified && isRoleAuthorized
    val financeSummary = computeFinanceSyncSummary(
        financePendingCount = financePendingCount,
        financeFailedCount = financeFailedCount,
        financeError = financeError,
        isNetworkOnline = isNetworkOnline,
        isCloudAuthorized = isCloudAuthorized,
        isCashClosingLive = financeIsLive
    )

    return CloudSyncHealthSnapshot(
        level = level,
        headline = headline,
        detail = detail,
        firebaseConfigured = firebaseConfigured,
        isPlaceholderConfig = isPlaceholderConfig,
        projectId = projectId,
        isGoogleSignedIn = isGoogleSignedIn,
        signedInEmail = signedInEmail,
        isEmailVerified = isEmailVerified,
        isRoleAuthorized = isRoleAuthorized,
        roleLabel = roleLabel,
        isNetworkOnline = isNetworkOnline,
        activeListenerCount = activeListenerCount,
        hasServerConfirmedSnapshot = hasServerConfirmedSnapshot,
        isCacheOnlySnapshot = isCacheOnlySnapshot,
        lastServerReadAtMs = lastServerReadAtMs,
        lastServerWriteAtMs = lastServerWriteAtMs,
        firestorePendingCount = firestorePendingCount,
        firestoreFailedCount = firestoreFailedCount,
        sheetsPendingCount = sheetsPendingCount,
        sheetsFailedCount = sheetsFailedCount,
        lastFailureReason = cleanError,
        isGenuineCloudSyncHealthy = level == CloudSyncHealthLevel.LIVE_HEALTHY,
        isGoogleSignInAvailable = isGoogleSignInAvailable,
        diagnosticState = diagnosticState,
        errorCode = resolvedErrorCode,
        recommendedAction = recommendedActionForDiagnostic(diagnosticState, resolvedErrorCode, firestoreFailedCount),
        financeSyncStatus = financeSummary.status,
        financePendingCount = financeSummary.pendingCount,
        financeFailedCount = financeSummary.failedCount,
        financeDetail = financeSummary.detail,
        driveIntegrationStatus = driveIntegrationStatus,
        driveDetail = driveDetail,
        sheetsIntegrationStatus = sheetsIntegrationStatus,
        sheetsDetail = sheetsDetail
    )
}

fun buildSyncDiagnosticBanners(
    isPlaceholderConfig: Boolean,
    isFirebaseSignedIn: Boolean,
    lastFirestoreError: String?,
    lastWebhookError: String?,
    isEmailVerified: Boolean = true,
    isRoleAuthorized: Boolean = true,
    isGoogleSignInAvailable: Boolean = true,
    googleSignInUnavailableReason: String? = null
): List<SyncDiagnosticBanner> {
    val banners = mutableListOf<SyncDiagnosticBanner>()
    if (isPlaceholderConfig) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.PLACEHOLDER_GOOGLE_SERVICES,
            title = "Placeholder google-services detected",
            detail = "This build uses the offline placeholder Firebase config (project_id: $PLACEHOLDER_FIREBASE_PROJECT_ID). Cloud Firestore sync and Google Sign-In are disabled; local Room storage remains active."
        )
    } else if (!isFirebaseSignedIn && !isGoogleSignInAvailable) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.GOOGLE_SIGN_IN_UNAVAILABLE,
            title = "Firebase configured — Google Sign-In unavailable",
            detail = googleSignInUnavailableReason?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In is unavailable on this device (Play Services missing or OAuth client misconfigured). Local Room storage remains active."
        )
    } else if (!isFirebaseSignedIn) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.GOOGLE_SIGN_IN_REQUIRED,
            title = "Cloud sync paused: Google sign-in required",
            detail = "Sign in with an authorized Google account to sync with Cloud Firestore. All billing, catalog, and shop records continue working offline in Room."
        )
    } else if (!isEmailVerified) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.EMAIL_VERIFICATION_REQUIRED,
            title = "Verified email required for Cloud sync",
            detail = "Your Firebase session does not have a verified email address. Cloud Firestore requires email_verified = true."
        )
    } else if (!isRoleAuthorized) {
        banners += SyncDiagnosticBanner(
            kind = SyncDiagnosticKind.CLOUD_ROLE_UNAUTHORIZED,
            title = "Authentication successful — Access denied",
            detail = "Your Gmail account is not listed as active Admin or Staff in Firestore. Ask Admin to link your Gmail in Staff Management."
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
    val fsCode = (rootError as? FirebaseFirestoreException)?.code?.name ?: "UNKNOWN"
    val collectionName = path?.trim()?.trimStart('/')?.substringBefore('/')?.ifBlank { "unknown" } ?: "unknown"
    com.example.util.CrashReporter.recordNonFatal(
        throwable = rootError,
        role = if (currentUser != null) "AUTHENTICATED" else "UNAUTHENTICATED",
        collection = collectionName,
        operation = operationType.value,
        errorCode = fsCode
    )
    Log.e("VJ_SYNC", "Firestore Error [$fsCode] op=${operationType.value} path=$path: ${rootError.message}")
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

data class DashboardSyncUiState(
    val isSettling: Boolean,
    val showSyncPausedBanner: Boolean,
    val pillLabel: String,
    val isPillLive: Boolean
)

fun evaluateDashboardSyncUiState(
    cloudSyncHealth: CloudSyncHealthSnapshot,
    isCloudEmailVerifiedForSync: Boolean,
    isFirestoreConnected: Boolean
): DashboardSyncUiState {
    if (!cloudSyncHealth.firebaseConfigured ||
        cloudSyncHealth.isPlaceholderConfig ||
        !cloudSyncHealth.isGoogleSignInAvailable
    ) {
        return DashboardSyncUiState(
            isSettling = false,
            showSyncPausedBanner = false,
            pillLabel = "Local Only",
            isPillLive = false
        )
    }

    val isSettling = cloudSyncHealth.isGoogleSignedIn &&
        (cloudSyncHealth.roleLabel == "RESOLVING" ||
            cloudSyncHealth.diagnosticState == CloudDiagnosticState.CONNECTING)

    if (isSettling) {
        return DashboardSyncUiState(
            isSettling = true,
            showSyncPausedBanner = false,
            pillLabel = "Reconnecting",
            isPillLive = false
        )
    }

    val isAuthorized = cloudSyncHealth.isGoogleSignedIn &&
        cloudSyncHealth.isEmailVerified &&
        cloudSyncHealth.isRoleAuthorized

    if (!isAuthorized) {
        return DashboardSyncUiState(
            isSettling = false,
            showSyncPausedBanner = true,
            pillLabel = "Sync Paused",
            isPillLive = false
        )
    }

    val isLive = isCloudEmailVerifiedForSync &&
        isFirestoreConnected &&
        cloudSyncHealth.isGenuineCloudSyncHealthy

    val pillLabel = when {
        isLive -> "Synced"
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.OFFLINE -> "Offline"
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.DEGRADED -> "Sync Issue"
        else -> "Reconnecting"
    }

    return DashboardSyncUiState(
        isSettling = false,
        showSyncPausedBanner = false,
        pillLabel = pillLabel,
        isPillLive = isLive
    )
}

enum class SyncNowToastKind { SUCCESS, ERROR, INFO }

data class SyncNowToastDecision(
    val kind: SyncNowToastKind,
    val message: String
)

fun resolveSyncNowToastDecision(
    resultMessage: String,
    resultFailedCount: Int,
    pendingOutboxCount: Int,
    cloudSyncHealth: CloudSyncHealthSnapshot,
    isFirebaseReady: Boolean,
    hasWebhook: Boolean
): SyncNowToastDecision {
    val activeErrCode = cloudSyncHealth.errorCode?.takeIf { it.isNotBlank() }
    val activeFailure = cloudSyncHealth.lastFailureReason?.takeIf { it.isNotBlank() }
    val hasHealthError = activeErrCode != null ||
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.DEGRADED ||
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.OFFLINE ||
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.NOT_AUTHORIZED ||
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.SIGN_IN_REQUIRED ||
        cloudSyncHealth.diagnosticState == CloudDiagnosticState.EMAIL_NOT_VERIFIED

    if (resultMessage.contains("PERMISSION_DENIED", ignoreCase = true) ||
        resultMessage.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
        isAppsScriptHtmlErrorMessage(resultMessage)
    ) {
        return SyncNowToastDecision(SyncNowToastKind.ERROR, resultMessage)
    }

    if (pendingOutboxCount > 0 || resultFailedCount > 0) {
        val codePrefix = activeErrCode?.let { "$it: " }.orEmpty()
        val detail = activeFailure ?: resultMessage
        val msg = "$codePrefix$pendingOutboxCount record(s) still queued — ${detail.take(120)}"
        val kind = if (activeErrCode == "PERMISSION_DENIED" || activeErrCode == "RESOURCE_EXHAUSTED") {
            SyncNowToastKind.ERROR
        } else {
            SyncNowToastKind.INFO
        }
        return SyncNowToastDecision(kind, msg)
    }

    if (hasHealthError) {
        val codePrefix = activeErrCode?.let { "$it: " }.orEmpty()
        val detail = activeFailure ?: cloudSyncHealth.detail
        val msg = if (codePrefix.isNotBlank()) "$codePrefix${detail.take(120)}" else detail.take(140)
        val kind = if (activeErrCode != null || cloudSyncHealth.diagnosticState == CloudDiagnosticState.DEGRADED) {
            SyncNowToastKind.ERROR
        } else {
            SyncNowToastKind.INFO
        }
        return SyncNowToastDecision(kind, msg)
    }

    return if (isFirebaseReady || hasWebhook) {
        SyncNowToastDecision(SyncNowToastKind.SUCCESS, resultMessage)
    } else {
        SyncNowToastDecision(SyncNowToastKind.INFO, resultMessage)
    }
}


