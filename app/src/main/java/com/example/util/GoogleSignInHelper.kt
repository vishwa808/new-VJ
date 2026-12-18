package com.example.util

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID
import com.example.data.firestore.isPlaceholderGoogleServices
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.UnknownHostException

object GoogleSignInHelper {
    private const val TAG = "GoogleSignInHelper"
    private const val OFFLINE_PLACEHOLDER_CLIENT_ID = "123456789012-offline.apps.googleusercontent.com"

    private fun isFirebaseAvailable(context: Context): Boolean {
        return runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            FirebaseApp.getApps(context).isNotEmpty()
        }.getOrDefault(false)
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is android.content.ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    /**
     * Resolves the OAuth Web Client ID generated from google-services.json (`default_web_client_id`)
     * or BuildConfig without ever hardcoding a client ID in source code.
     */
    internal fun resolveWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId != 0) {
            val fromRes = runCatching { context.getString(resId).trim() }.getOrNull().orEmpty()
            if (isValidClientId(fromRes)) return fromRes
        }
        val fromSheetsConfig = BuildConfig.GOOGLE_SHEETS_CLIENT_ID.trim()
        if (isValidClientId(fromSheetsConfig)) return fromSheetsConfig
        val fromDriveConfig = BuildConfig.GOOGLE_DRIVE_CLIENT_ID.trim()
        if (isValidClientId(fromDriveConfig)) return fromDriveConfig
        return null
    }

    fun getGoogleSignInAvailabilityReason(context: Context): String? {
        if (!isFirebaseAvailable(context)) {
            return "FirebaseApp is not initialized on this device."
        }
        if (isPlaceholderGoogleServices(context)) {
            return "Placeholder google-services.json detected ($PLACEHOLDER_FIREBASE_PROJECT_ID)."
        }
        if (resolveWebClientId(context) == null) {
            return "Missing default_web_client_id OAuth Web Client configuration from google-services.json."
        }
        val playServicesStatus = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        if (playServicesStatus != ConnectionResult.SUCCESS) {
            return "Google Play Services unavailable on this device (code $playServicesStatus)."
        }
        return null
    }

    fun isGoogleSignInConfiguredAndAvailable(context: Context): Boolean {
        return getGoogleSignInAvailabilityReason(context) == null
    }

    private fun isValidClientId(value: String): Boolean {
        return value.isNotBlank() &&
            !value.equals("UNSET", ignoreCase = true) &&
            !value.equals(OFFLINE_PLACEHOLDER_CLIENT_ID, ignoreCase = true)
    }

    fun attemptAutoSignIn(
        context: Context,
        credentialManager: CredentialManager,
        onAuthSuccess: () -> Unit,
        onUnauthenticated: () -> Unit,
        scope: CoroutineScope
    ) {
        if (!isFirebaseAvailable(context) || isPlaceholderGoogleServices(context)) {
            onUnauthenticated()
            return
        }
        val existingUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val webClientId = resolveWebClientId(context)
        val activity = context.findActivity()

        scope.launch {
            if (existingUser != null) {
                try {
                    existingUser.getIdToken(false).await()
                    onAuthSuccess()
                    return@launch
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: FirebaseAuthInvalidUserException) {
                    Log.w(TAG, "Cached Firebase session expired/revoked (${e.errorCode}); signing out.")
                    runCatching { Firebase.auth.signOut() }
                } catch (_: Exception) {
                    // Offline or transient token check; retain cached Firebase user session for offline checks
                    onAuthSuccess()
                    return@launch
                }
            }

            if (webClientId == null || activity == null) {
                onUnauthenticated()
                return@launch
            }
            try {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setServerClientId(webClientId)
                    .setFilterByAuthorizedAccounts(true)
                    .setAutoSelectEnabled(true)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val result = credentialManager.getCredential(
                    context = activity,
                    request = request
                )
                val credential = result.credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val tokenCred = GoogleIdTokenCredential.createFrom(credential.data)
                    val firebaseCred = GoogleAuthProvider.getCredential(tokenCred.idToken, null)
                    Firebase.auth.signInWithCredential(firebaseCred).await()
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: NoCredentialException) {
                onUnauthenticated()
            } catch (_: GetCredentialCancellationException) {
                onUnauthenticated()
            } catch (e: Exception) {
                Log.d(TAG, "Silent Google auto sign-in skipped: ${e.message}")
                onUnauthenticated()
            }
        }
    }

    fun onGoogleSignInClicked(
        context: Context,
        credentialManager: CredentialManager,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        scope: CoroutineScope,
        onAuthCancelled: () -> Unit = {}
    ) {
        if (!isFirebaseAvailable(context)) {
            onAuthError("Firebase is not initialized on this device. Local offline mode remains active.")
            return
        }
        if (isPlaceholderGoogleServices(context)) {
            onAuthError(
                "Placeholder google-services.json detected ($PLACEHOLDER_FIREBASE_PROJECT_ID). Add your real Firebase google-services.json to enable Google Sign-In."
            )
            return
        }
        val webClientId = resolveWebClientId(context)
        if (webClientId == null) {
            onAuthError(
                "Google Sign-In is not configured (missing default_web_client_id from google-services.json). Local offline mode remains active."
            )
            return
        }
        val availabilityReason = getGoogleSignInAvailabilityReason(context)
        if (availabilityReason != null) {
            onAuthError("$availabilityReason Local offline mode remains active.")
            return
        }
        val activity = context.findActivity()
        if (activity == null) {
            onAuthError("Unable to open Google Sign-In from the current screen context.")
            return
        }

        scope.launch {
            val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            if (currentUser != null) {
                val reloadValid = try {
                    currentUser.reload().await()
                    true
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: FirebaseAuthInvalidUserException) {
                    Log.w(TAG, "Expired/disabled Firebase user cleared: ${e.errorCode}")
                    runCatching { Firebase.auth.signOut() }
                    false
                } catch (_: Exception) {
                    true
                }
                if (reloadValid) {
                    onAuthSuccess()
                    return@launch
                }
            }
            try {
                val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val result = credentialManager.getCredential(
                    context = activity,
                    request = request
                )
                val credential = result.credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val tokenCred = GoogleIdTokenCredential.createFrom(credential.data)
                    val firebaseCred = GoogleAuthProvider.getCredential(tokenCred.idToken, null)
                    Firebase.auth.signInWithCredential(firebaseCred).await()
                    onAuthSuccess()
                } else {
                    onAuthError("Unexpected credential type returned by Google Sign-In.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: GetCredentialCancellationException) {
                onAuthCancelled()
                onAuthError("Google sign-in cancelled. Offline local mode remains active.")
            } catch (_: NoCredentialException) {
                onAuthError("No Google account available on this device. Add a Google account in Android Settings or continue offline.")
            } catch (_: GetCredentialProviderConfigurationException) {
                onAuthError("Google Play Services sign-in provider is unavailable on this device. Local offline mode remains active.")
            } catch (_: GetCredentialUnsupportedException) {
                onAuthError("Credential Manager is not supported on this device. Local offline mode remains active.")
            } catch (e: GetCredentialException) {
                Log.w(TAG, "Google Sign-In credential error: ${e.message}", e)
                onAuthError(classifySignInError(e))
            } catch (e: Exception) {
                Log.w(TAG, "Google Sign-In failed: ${e.message}", e)
                onAuthError(classifySignInError(e))
            }
        }
    }

    internal fun classifySignInError(error: Throwable): String {
        val combined = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()

        if (generateSequence(error) { it.cause }.any { it is UnknownHostException || it is IOException } ||
            combined.contains("network") ||
            combined.contains("unable to resolve host") ||
            combined.contains("no internet") ||
            combined.contains("timeout")
        ) {
            return "No network connection. Connect to the internet for Google sign-in, or continue working offline."
        }

        if (combined.contains("blocked") ||
            combined.contains("access_denied") ||
            combined.contains("test user") ||
            combined.contains("developer_error") ||
            combined.contains("12500") ||
            combined.contains("reauth failed") ||
            combined.contains("[28444]") ||
            combined.contains("sha-1") ||
            combined.contains("10:")
        ) {
            return "App blocked or account not approved as a test user. Add this Gmail under OAuth Consent Screen Test Users and register the APK SHA-1/SHA-256 in Firebase Console."
        }

        if (combined.contains("cancel")) {
            return "Google sign-in cancelled. Offline local mode remains active."
        }

        val detail = error.localizedMessage?.take(140).orEmpty()
        return if (detail.isNotBlank()) {
            "Google sign-in failed: $detail"
        } else {
            "Google sign-in failed. You can continue using VJ Agency offline."
        }
    }

    fun signOut(
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onSignOutComplete: () -> Unit = {}
    ) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    try {
                        FirebaseApp.getInstance()
                        Firebase.auth.signOut()
                    } catch (_: Exception) {
                        // Firebase not initialized or unavailable offline; proceed cleanly
                    }
                    onSignOutComplete()
                }
            }
        }
    }
}
