package com.example.data.sheets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.drive.GoogleDriveConfig
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

enum class WorkspaceOAuthService(val displayName: String) {
    SHEETS("Google Sheets"),
    DRIVE("Google Drive")
}

sealed class SheetsAuthResult {
    data class Authorized(val accessToken: String) : SheetsAuthResult()
    data class NeedsConsent(val pendingIntent: PendingIntent) : SheetsAuthResult()
    data class Error(
        val message: String,
        val apiErrorCode: Int? = null
    ) : SheetsAuthResult()
}

private data class OAuthTokenEntry(
    val token: String,
    val expiresAtMs: Long,
    val grantedScopes: Set<String>
)

object GoogleSheetsOAuthHelper {
    private const val TAG = "GoogleSheetsOAuthHelper"
    const val TOKEN_TTL_MS = 50L * 60L * 1000L // 50 minutes (access tokens last ~60m)
    const val PROACTIVE_REFRESH_MARGIN_MS = 8L * 60L * 1000L // Renew proactively ~8 min before expiry

    @Volatile
    private var sheetsCache: OAuthTokenEntry? = null

    @Volatile
    private var driveCache: OAuthTokenEntry? = null

    fun getConfiguredSheetsScopes(): List<String> = GoogleSheetsConfig.SHEETS_ONLY_SCOPES

    fun getConfiguredWorkspaceScopes(): List<String> = GoogleSheetsConfig.SHEETS_ONLY_SCOPES

    fun getConfiguredDriveScopes(): List<String> = GoogleDriveConfig.ALL_DRIVE_SCOPES

    fun hasFullDriveScope(
        grantedScopes: Collection<String> = driveCache?.grantedScopes.orEmpty()
    ): Boolean = grantedScopes.contains(GoogleDriveConfig.DRIVE_FULL_SCOPE)

    fun hasDriveFileScope(
        grantedScopes: Collection<String> = driveCache?.grantedScopes.orEmpty()
    ): Boolean = grantedScopes.contains(GoogleDriveConfig.DRIVE_FILE_SCOPE)

    fun buildSheetsAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(GoogleSheetsConfig.SHEETS_ONLY_SCOPES.map { Scope(it) })
            .build()
    }

    /**
     * Backward-compatible alias for Sheets-only authorization. Does not request Drive scopes.
     */
    fun buildAuthorizationRequest(): AuthorizationRequest = buildSheetsAuthorizationRequest()

    fun buildDriveAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(GoogleDriveConfig.ALL_DRIVE_SCOPES.map { Scope(it) })
            .build()
    }

    private fun getEntry(service: WorkspaceOAuthService): OAuthTokenEntry? = when (service) {
        WorkspaceOAuthService.SHEETS -> sheetsCache
        WorkspaceOAuthService.DRIVE -> driveCache
    }

    private fun setEntry(service: WorkspaceOAuthService, entry: OAuthTokenEntry?) {
        when (service) {
            WorkspaceOAuthService.SHEETS -> sheetsCache = entry
            WorkspaceOAuthService.DRIVE -> driveCache = entry
        }
    }

    fun getTokenExpiresAtMs(service: WorkspaceOAuthService = WorkspaceOAuthService.SHEETS): Long =
        getEntry(service)?.expiresAtMs ?: 0L

    fun isTokenExpiringSoon(
        service: WorkspaceOAuthService = WorkspaceOAuthService.SHEETS,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val entry = getEntry(service) ?: return true
        if (entry.token.isBlank() || entry.expiresAtMs <= 0L) return true
        return nowMs >= (entry.expiresAtMs - PROACTIVE_REFRESH_MARGIN_MS)
    }

    // Backward-compatible overload defaulting to Sheets
    fun isTokenExpiringSoon(nowMs: Long): Boolean =
        isTokenExpiringSoon(WorkspaceOAuthService.SHEETS, nowMs)

    fun isDriveTokenExpiringSoon(nowMs: Long = System.currentTimeMillis()): Boolean =
        isTokenExpiringSoon(WorkspaceOAuthService.DRIVE, nowMs)

    fun getCachedTokenOrNull(
        service: WorkspaceOAuthService = WorkspaceOAuthService.SHEETS,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        val entry = getEntry(service) ?: return null
        return if (entry.token.isNotBlank() && nowMs < entry.expiresAtMs) entry.token else null
    }

    // Backward-compatible overload defaulting to Sheets
    fun getCachedTokenOrNull(nowMs: Long): String? =
        getCachedTokenOrNull(WorkspaceOAuthService.SHEETS, nowMs)

    fun getCachedSheetsTokenOrNull(nowMs: Long = System.currentTimeMillis()): String? =
        getCachedTokenOrNull(WorkspaceOAuthService.SHEETS, nowMs)

    fun getCachedDriveTokenOrNull(nowMs: Long = System.currentTimeMillis()): String? =
        getCachedTokenOrNull(WorkspaceOAuthService.DRIVE, nowMs)

    fun cacheServiceToken(
        service: WorkspaceOAuthService,
        token: String,
        grantedScopes: Collection<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (token.isNotBlank()) {
            val previousScopes = getEntry(service)?.grantedScopes.orEmpty()
            setEntry(
                service,
                OAuthTokenEntry(
                    token = token,
                    expiresAtMs = nowMs + TOKEN_TTL_MS,
                    grantedScopes = if (grantedScopes.isNotEmpty()) grantedScopes.toSet() else previousScopes
                )
            )
        }
    }

    fun cacheSheetsToken(
        token: String,
        grantedScopes: Collection<String> = GoogleSheetsConfig.SHEETS_ONLY_SCOPES,
        nowMs: Long = System.currentTimeMillis()
    ) = cacheServiceToken(WorkspaceOAuthService.SHEETS, token, grantedScopes, nowMs)

    fun cacheDriveToken(
        token: String,
        grantedScopes: Collection<String> = GoogleDriveConfig.ALL_DRIVE_SCOPES,
        nowMs: Long = System.currentTimeMillis()
    ) = cacheServiceToken(WorkspaceOAuthService.DRIVE, token, grantedScopes, nowMs)

    /**
     * Backward-compatible token caching scoped strictly to Google Sheets.
     */
    fun cacheToken(
        token: String,
        grantedScopes: Collection<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ) = cacheServiceToken(WorkspaceOAuthService.SHEETS, token, grantedScopes, nowMs)

    fun clearSheetsCachedToken() {
        sheetsCache = null
    }

    fun clearDriveCachedToken() {
        driveCache = null
    }

    /**
     * Clears only the Google Sheets token cache. Does NOT affect the Google Drive cache.
     */
    fun clearCachedToken() {
        clearSheetsCachedToken()
    }

    fun clearAllCachedTokensForTest() {
        sheetsCache = null
        driveCache = null
    }

    suspend fun requestWorkspaceAccessToken(context: Context): SheetsAuthResult =
        requestSheetsAccessToken(context)

    suspend fun requestDriveAccessToken(context: Context): SheetsAuthResult =
        requestAuthorizationForService(
            context = context,
            service = WorkspaceOAuthService.DRIVE,
            request = buildDriveAuthorizationRequest()
        )

    suspend fun requestSheetsAccessToken(context: Context): SheetsAuthResult =
        requestAuthorizationForService(
            context = context,
            service = WorkspaceOAuthService.SHEETS,
            request = buildSheetsAuthorizationRequest()
        )

    private suspend fun requestAuthorizationForService(
        context: Context,
        service: WorkspaceOAuthService,
        request: AuthorizationRequest
    ): SheetsAuthResult {
        getCachedTokenOrNull(service)?.let { return SheetsAuthResult.Authorized(it) }
        if (com.example.data.firestore.isPlaceholderGoogleServices(context)) {
            return SheetsAuthResult.Error(
                "Placeholder google-services.json detected (${com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID}). Replace google-services.json to enable ${service.displayName} OAuth."
            )
        }
        return try {
            val authResult: AuthorizationResult = Identity.getAuthorizationClient(context)
                .authorize(request)
                .await()
            if (authResult.hasResolution()) {
                val pendingIntent = authResult.pendingIntent
                if (pendingIntent != null) {
                    SheetsAuthResult.NeedsConsent(pendingIntent)
                } else {
                    SheetsAuthResult.Error("${service.displayName} consent resolution was unavailable.")
                }
            } else {
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    cacheServiceToken(service, token, authResult.grantedScopes.orEmpty())
                    SheetsAuthResult.Authorized(token)
                } else {
                    SheetsAuthResult.Error("${service.displayName} authorization did not return an access token.")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: ApiException) {
            val safeDetail = redactSensitiveText(e.localizedMessage.orEmpty())
            Log.w(TAG, "${service.displayName} OAuth ApiException (${e.statusCode}): $safeDetail")
            SheetsAuthResult.Error(
                message = formatApiExceptionMessage(service, e.statusCode, safeDetail),
                apiErrorCode = e.statusCode
            )
        } catch (e: Exception) {
            val safeDetail = redactSensitiveText(e.message.orEmpty())
            Log.w(TAG, "${service.displayName} OAuth error: $safeDetail")
            val msg = when {
                e is SocketTimeoutException || e is InterruptedIOException ->
                    "${service.displayName} authorization timed out. Check your internet connection and retry."
                safeDetail.contains("network", ignoreCase = true) ||
                    safeDetail.contains("unable to resolve host", ignoreCase = true) ->
                    "No network connection. Connect to the internet to authorize ${service.displayName}."
                safeDetail.contains("blocked", ignoreCase = true) ||
                    safeDetail.contains("access_denied", ignoreCase = true) ||
                    safeDetail.contains("test user", ignoreCase = true) ->
                    "${service.displayName} access blocked or account not added as an OAuth test user in Google Cloud Console."
                safeDetail.contains("cancel", ignoreCase = true) ->
                    "${service.displayName} authorization cancelled."
                else -> safeDetail.ifBlank { "${service.displayName} authorization failed" }
            }
            SheetsAuthResult.Error(msg)
        }
    }

    suspend fun tryGetCachedOrSilentServiceToken(
        context: Context,
        service: WorkspaceOAuthService,
        forceRefresh: Boolean = false
    ): String? {
        val currentValidToken = getCachedTokenOrNull(service)
        if (!forceRefresh && currentValidToken != null && !isTokenExpiringSoon(service)) {
            return currentValidToken
        }
        val previousEntry = getEntry(service)
        if (forceRefresh || isTokenExpiringSoon(service)) {
            setEntry(service, null)
        }
        val res = when (service) {
            WorkspaceOAuthService.SHEETS -> requestSheetsAccessToken(context)
            WorkspaceOAuthService.DRIVE -> requestDriveAccessToken(context)
        }
        return when (res) {
            is SheetsAuthResult.Authorized -> res.accessToken
            else -> {
                if (previousEntry != null &&
                    previousEntry.token.isNotBlank() &&
                    System.currentTimeMillis() < previousEntry.expiresAtMs
                ) {
                    setEntry(service, previousEntry)
                    previousEntry.token
                } else {
                    null
                }
            }
        }
    }

    suspend fun tryGetCachedOrSilentSheetsToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? = tryGetCachedOrSilentServiceToken(context, WorkspaceOAuthService.SHEETS, forceRefresh)

    suspend fun tryGetCachedOrSilentDriveToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? = tryGetCachedOrSilentServiceToken(context, WorkspaceOAuthService.DRIVE, forceRefresh)

    suspend fun tryGetCachedOrSilentAccessToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? = tryGetCachedOrSilentSheetsToken(context, forceRefresh = forceRefresh)

    suspend fun tryGetCachedOrSilentWorkspaceToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? = tryGetCachedOrSilentDriveToken(context, forceRefresh = forceRefresh)

    fun extractTokenFromActivityResultForService(
        context: Context,
        service: WorkspaceOAuthService,
        data: Intent?
    ): SheetsAuthResult {
        return try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                cacheServiceToken(service, token, authResult.grantedScopes.orEmpty())
                SheetsAuthResult.Authorized(token)
            } else {
                SheetsAuthResult.Error("${service.displayName} consent did not return an access token.")
            }
        } catch (e: ApiException) {
            val safeDetail = redactSensitiveText(e.localizedMessage.orEmpty())
            Log.w(TAG, "${service.displayName} consent ApiException (${e.statusCode}): $safeDetail")
            SheetsAuthResult.Error(
                message = formatApiExceptionMessage(service, e.statusCode, safeDetail),
                apiErrorCode = e.statusCode
            )
        } catch (e: Exception) {
            val safeDetail = redactSensitiveText(e.message.orEmpty())
            Log.w(TAG, "${service.displayName} extractTokenFromActivityResult failed: $safeDetail")
            SheetsAuthResult.Error(
                safeDetail.ifBlank { "Failed to read ${service.displayName} authorization result" }
            )
        }
    }

    fun extractSheetsTokenFromActivityResult(context: Context, data: Intent?): SheetsAuthResult =
        extractTokenFromActivityResultForService(context, WorkspaceOAuthService.SHEETS, data)

    fun extractDriveTokenFromActivityResult(context: Context, data: Intent?): SheetsAuthResult =
        extractTokenFromActivityResultForService(context, WorkspaceOAuthService.DRIVE, data)

    fun extractTokenFromActivityResult(context: Context, data: Intent?): SheetsAuthResult =
        extractSheetsTokenFromActivityResult(context, data)

    internal fun formatApiExceptionMessage(
        service: WorkspaceOAuthService,
        statusCode: Int,
        detail: String
    ): String {
        val clean = redactSensitiveText(detail).take(140)
        return when (statusCode) {
            7 -> "No network connection (code 7). Connect to the internet to authorize ${service.displayName}."
            10 -> "OAuth developer configuration error (code 10) for ${service.displayName}: verify package name and SHA-1 fingerprint in Google Cloud Console."
            12500 -> "${service.displayName} sign-in blocked (code 12500): verify OAuth consent screen, scopes, and test users in Google Cloud Console."
            12501, 16 -> "${service.displayName} authorization cancelled (code $statusCode)."
            12502 -> "${service.displayName} authorization is already in progress (code 12502)."
            else -> "${service.displayName} authorization error (code $statusCode)${if (clean.isNotBlank()) ": $clean" else ""}"
        }
    }

    internal fun redactSensitiveText(raw: String): String {
        return raw
            .replace(Regex("""ya29\.[A-Za-z0-9._\-]+"""), "<REDACTED_TOKEN>")
            .replace(Regex("""(?i)Bearer\s+[A-Za-z0-9._\-]+"""), "Bearer <REDACTED>")
            .replace(Regex("""(?i)(access_token|id_token|token|client_secret)=([^&\s]+)"""), "$1=<REDACTED>")
    }
}
