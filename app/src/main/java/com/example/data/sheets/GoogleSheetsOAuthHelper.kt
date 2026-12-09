package com.example.data.sheets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.drive.GoogleDriveConfig
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

sealed class SheetsAuthResult {
    data class Authorized(val accessToken: String) : SheetsAuthResult()
    data class NeedsConsent(val pendingIntent: PendingIntent) : SheetsAuthResult()
    data class Error(val message: String) : SheetsAuthResult()
}

object GoogleSheetsOAuthHelper {
    private const val TAG = "GoogleSheetsOAuthHelper"
    const val TOKEN_TTL_MS = 50L * 60L * 1000L // 50 minutes (access tokens last ~60m)
    const val PROACTIVE_REFRESH_MARGIN_MS = 8L * 60L * 1000L // Renew proactively ~8 min before expiry

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var tokenExpiresAtMs: Long = 0L

    @Volatile
    private var lastGrantedScopes: Set<String> = emptySet()

    fun getConfiguredWorkspaceScopes(): List<String> = GoogleSheetsConfig.ALL_WORKSPACE_SCOPES

    fun getConfiguredDriveScopes(): List<String> = GoogleDriveConfig.ALL_DRIVE_SCOPES

    fun hasFullDriveScope(grantedScopes: Collection<String> = lastGrantedScopes): Boolean =
        grantedScopes.contains(GoogleDriveConfig.DRIVE_FULL_SCOPE)

    fun buildAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(GoogleSheetsConfig.ALL_WORKSPACE_SCOPES.map { Scope(it) })
            .build()
    }

    fun buildDriveAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(GoogleDriveConfig.ALL_DRIVE_SCOPES.map { Scope(it) })
            .build()
    }

    fun getTokenExpiresAtMs(): Long = tokenExpiresAtMs

    /**
     * Returns true when there is no cached token or the cached token is within
     * [PROACTIVE_REFRESH_MARGIN_MS] of expiring so background/heartbeat watchdogs can
     * silently renew Google Sheets & Drive tokens before any API call hits 401.
     */
    fun isTokenExpiringSoon(nowMs: Long = System.currentTimeMillis()): Boolean {
        val token = cachedToken
        if (token.isNullOrBlank() || tokenExpiresAtMs <= 0L) return true
        return nowMs >= (tokenExpiresAtMs - PROACTIVE_REFRESH_MARGIN_MS)
    }

    fun getCachedTokenOrNull(nowMs: Long = System.currentTimeMillis()): String? {
        val token = cachedToken
        return if (!token.isNullOrBlank() && nowMs < tokenExpiresAtMs) {
            token
        } else {
            null
        }
    }

    fun cacheToken(
        token: String,
        grantedScopes: Collection<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (token.isNotBlank()) {
            cachedToken = token
            tokenExpiresAtMs = nowMs + TOKEN_TTL_MS
            if (grantedScopes.isNotEmpty()) {
                lastGrantedScopes = grantedScopes.toSet()
            }
        }
    }

    fun clearCachedToken() {
        cachedToken = null
        tokenExpiresAtMs = 0L
        lastGrantedScopes = emptySet()
    }

    /**
     * Requests a unified Google Sheets + Google Drive OAuth2 access token using Play Services Identity.
     */
    suspend fun requestWorkspaceAccessToken(context: Context): SheetsAuthResult =
        requestSheetsAccessToken(context)

    /**
     * Requests a dedicated Google Drive OAuth2 access token with full file management scopes.
     */
    suspend fun requestDriveAccessToken(context: Context): SheetsAuthResult =
        requestAuthorizationForRequest(context, buildDriveAuthorizationRequest())

    /**
     * Requests a Google Sheets + Drive OAuth2 access token using Play Services Identity AuthorizationClient.
     * Returns [SheetsAuthResult.NeedsConsent] if the user has not yet granted workspace access,
     * or [SheetsAuthResult.Authorized] when silent authorization succeeds.
     */
    suspend fun requestSheetsAccessToken(context: Context): SheetsAuthResult =
        requestAuthorizationForRequest(context, buildAuthorizationRequest())

    private suspend fun requestAuthorizationForRequest(
        context: Context,
        request: AuthorizationRequest
    ): SheetsAuthResult {
        getCachedTokenOrNull()?.let { return SheetsAuthResult.Authorized(it) }
        return try {
            val result: AuthorizationResult = Identity.getAuthorizationClient(context)
                .authorize(request)
                .await()
            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                if (pendingIntent != null) {
                    SheetsAuthResult.NeedsConsent(pendingIntent)
                } else {
                    SheetsAuthResult.Error("Google Workspace permission dialog unavailable.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    val granted = result.grantedScopes.orEmpty()
                    cacheToken(token, granted)
                    SheetsAuthResult.Authorized(token)
                } else {
                    SheetsAuthResult.Error("Google authorization did not return a Workspace access token.")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "requestAuthorizationForRequest failed: ${e.message}")
            SheetsAuthResult.Error(e.localizedMessage ?: "Google Workspace authorization failed")
        }
    }

    /**
     * Attempts silent token acquisition (succeeds without UI once the user has granted consent).
     * When [forceRefresh] is true or the token is within [PROACTIVE_REFRESH_MARGIN_MS] of expiry,
     * proactively requests a fresh silent token (falling back to the still-valid cached token if
     * Play Services is temporarily offline).
     */
    suspend fun tryGetCachedOrSilentAccessToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? {
        val currentValidToken = getCachedTokenOrNull()
        if (!forceRefresh && currentValidToken != null && !isTokenExpiringSoon()) {
            return currentValidToken
        }
        val previousToken = currentValidToken
        val previousExpiry = tokenExpiresAtMs
        val previousScopes = lastGrantedScopes
        if (forceRefresh || isTokenExpiringSoon()) {
            cachedToken = null
            tokenExpiresAtMs = 0L
        }
        return when (val res = requestSheetsAccessToken(context)) {
            is SheetsAuthResult.Authorized -> res.accessToken
            else -> {
                // Restore previous non-expired token if proactive silent refresh failed transiently
                if (!previousToken.isNullOrBlank() && System.currentTimeMillis() < previousExpiry) {
                    cachedToken = previousToken
                    tokenExpiresAtMs = previousExpiry
                    lastGrantedScopes = previousScopes
                    previousToken
                } else {
                    null
                }
            }
        }
    }

    suspend fun tryGetCachedOrSilentWorkspaceToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? = tryGetCachedOrSilentAccessToken(context, forceRefresh = forceRefresh)

    /**
     * Extracts the OAuth2 access token from the ActivityResult Intent returned after the user
     * completes the Google Sheets & Drive consent screen.
     */
    fun extractTokenFromActivityResult(context: Context, data: Intent?): SheetsAuthResult {
        return try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                val granted = authResult.grantedScopes.orEmpty()
                cacheToken(token, granted)
                SheetsAuthResult.Authorized(token)
            } else {
                SheetsAuthResult.Error("Google Workspace consent did not return an access token.")
            }
        } catch (e: Exception) {
            Log.w(TAG, "extractTokenFromActivityResult failed: ${e.message}")
            SheetsAuthResult.Error(e.localizedMessage ?: "Failed to read Google Workspace authorization result")
        }
    }
}
