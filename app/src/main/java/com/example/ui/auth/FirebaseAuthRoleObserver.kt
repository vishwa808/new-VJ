package com.example.ui.auth

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.OrderEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.ui.navigation.AppRoute

/**
 * Resolved Firebase Authentication role used by the root UI observer and Admin ViewModel
 * to distinguish between Admin consoles and Delivery Employee devices.
 */
enum class FirebaseAuthenticatedRole {
    UNAUTHENTICATED,
    RESOLVING,
    ADMIN,
    EMPLOYEE,
    EMPLOYEE_VERIFIED_AWAITING_PIN,
    UNREGISTERED_EMAIL,
    ROLE_UNASSIGNED
}

/**
 * Cloud-backed authorization entry from `/authorized_emails/{emailKey}` used to match a worker's
 * personal Google account to their Admin-assigned delivery profile.
 */
data class AuthorizedEmailRecord(
    val email: String,
    val staffId: String,
    val displayName: String,
    val role: UserRole,
    val route: String,
    val isActive: Boolean = true,
    val directoryMismatchMessage: String? = null
)

/**
 * Reactive UI state emitted by FirebaseAuth.AuthStateListener + RoleResolver.
 */
data class FirebaseAuthRoleState(
    val isAuthenticated: Boolean = false,
    val uid: String? = null,
    val email: String = "",
    val displayName: String = "",
    val isEmailVerified: Boolean = false,
    val role: FirebaseAuthenticatedRole = FirebaseAuthenticatedRole.UNAUTHENTICATED,
    val matchedUserId: String? = null,
    val matchedUserName: String? = null,
    val matchedRoute: String? = null,
    val resolutionSource: String = "UNAUTHENTICATED",
    val isDeactivated: Boolean = false,
    val directoryMismatchMessage: String? = null
)

/**
 * Reactive Admin live-order alert state fed directly from the Firestore 'orders' snapshot listener.
 */
data class AdminLiveOrderAlertState(
    val activeAlertOrder: OrderEntity? = null,
    val recentAlertedOrders: List<OrderEntity> = emptyList(),
    val unreadAlertCount: Int = 0,
    val isOrdersListenerActive: Boolean = false,
    val lastReceivedTimestampMs: Long? = null,
    val lastSnapshotError: String? = null
)

/**
 * Persists UID and email role bindings across app launches on this device so returning
 * Google-authenticated Admin or Employee users immediately land on their assigned console.
 */
class FirebaseAuthRoleStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveRoleBinding(
        uid: String,
        email: String,
        role: UserRole,
        userId: String? = null
    ) {
        if (uid.isBlank()) return
        val editor = prefs.edit()
        editor.putString(KEY_UID_PREFIX + uid, role.name)
        if (email.isNotBlank()) {
            editor.putString(KEY_EMAIL_PREFIX + email.trim().lowercase(), role.name)
        }
        if (!userId.isNullOrBlank()) {
            editor.putString(KEY_USER_ID_PREFIX + uid, userId)
        }
        editor.apply()
    }

    fun getSavedRole(uid: String?, email: String?): UserRole? {
        val rawByUid = if (!uid.isNullOrBlank()) prefs.getString(KEY_UID_PREFIX + uid, null) else null
        val rawByEmail = if (!email.isNullOrBlank()) {
            prefs.getString(KEY_EMAIL_PREFIX + email.trim().lowercase(), null)
        } else null
        val raw = rawByUid ?: rawByEmail ?: return null
        return when (raw.uppercase()) {
            UserRole.ADMIN.name -> UserRole.ADMIN
            UserRole.STAFF.name, "EMPLOYEE" -> UserRole.STAFF
            else -> null
        }
    }

    fun getSavedMatchedUserId(uid: String?): String? {
        if (uid.isNullOrBlank()) return null
        return prefs.getString(KEY_USER_ID_PREFIX + uid, null)
    }

    fun clearRoleForUid(uid: String?) {
        if (uid.isNullOrBlank()) return
        prefs.edit()
            .remove(KEY_UID_PREFIX + uid)
            .remove(KEY_USER_ID_PREFIX + uid)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "vj_firebase_role_prefs"
        private const val KEY_UID_PREFIX = "role_uid_"
        private const val KEY_EMAIL_PREFIX = "role_email_"
        private const val KEY_USER_ID_PREFIX = "user_id_uid_"
    }
}

/**
 * Pure, unit-testable resolver that determines Admin vs Employee identity from Firebase Auth claims,
 * Firestore Workspace Admin email configuration, Admin-registered worker Gmail directory entries,
 * and persisted device role bindings.
 */
object FirebaseAuthRoleResolver {

    private const val BOOTSTRAP_ADMIN_EMAIL = "capvishwavs360d@gmail.com"

    /**
     * Deterministically merges `/authorized_emails/{email}` and `/users/{email}` without allowing
     * either listener to clobber the other's metadata (`staffId`, `displayName`, `route`) and
     * strictly honoring deactivation (`isActive == false` or `active == false`) from either record.
     */
    fun mergeDirectoryRecords(
        authorizedEmailRecord: AuthorizedEmailRecord?,
        userProfileRecord: AuthorizedEmailRecord?
    ): AuthorizedEmailRecord? {
        if (authorizedEmailRecord == null && userProfileRecord == null) return null
        if (authorizedEmailRecord != null && userProfileRecord == null) {
            return authorizedEmailRecord.copy(email = authorizedEmailRecord.email.trim().lowercase())
        }
        if (authorizedEmailRecord == null && userProfileRecord != null) {
            return userProfileRecord.copy(email = userProfileRecord.email.trim().lowercase())
        }
        val authRec = authorizedEmailRecord
            ?: return userProfileRecord?.copy(email = userProfileRecord.email.trim().lowercase())
        val userRec = userProfileRecord
            ?: return authRec.copy(email = authRec.email.trim().lowercase())
        val mergedEmail = authRec.email.trim().lowercase().ifBlank { userRec.email.trim().lowercase() }
        val mergedActive = authRec.isActive && userRec.isActive
        val mergedRole = if (authRec.role == UserRole.ADMIN && userRec.role == UserRole.ADMIN) {
            UserRole.ADMIN
        } else {
            UserRole.STAFF
        }
        val mismatchMsg = if (authRec.role != userRec.role || authRec.isActive != userRec.isActive) {
            "Role/status mismatch for '$mergedEmail': authorized_emails=${authRec.role.name}(active=${authRec.isActive}) vs users=${userRec.role.name}(active=${userRec.isActive}). Ask Primary Admin to re-save this account."
        } else {
            null
        }
        if (mismatchMsg != null) {
            runCatching { android.util.Log.w("VJ_SYNC", mismatchMsg) }
        }
        return AuthorizedEmailRecord(
            email = mergedEmail,
            staffId = authRec.staffId.ifBlank { userRec.staffId },
            displayName = authRec.displayName.ifBlank { userRec.displayName },
            role = mergedRole,
            route = authRec.route.ifBlank { userRec.route },
            isActive = mergedActive,
            directoryMismatchMessage = mismatchMsg
        )
    }

    fun resolveRole(
        uid: String?,
        email: String?,
        displayName: String?,
        customClaims: Map<String, Any?> = emptyMap(),
        workspaceAdminEmail: String? = null,
        persistedRole: UserRole? = null,
        persistedUserId: String? = null,
        knownUsers: List<UserEntity> = emptyList(),
        authorizedEmailRecord: AuthorizedEmailRecord? = null,
        cloudDirectoryChecked: Boolean = false,
        isEmailVerified: Boolean = true
    ): FirebaseAuthRoleState {
        if (uid.isNullOrBlank()) {
            return FirebaseAuthRoleState(
                isAuthenticated = false,
                uid = null,
                email = "",
                displayName = "",
                isEmailVerified = false,
                role = FirebaseAuthenticatedRole.UNAUTHENTICATED,
                resolutionSource = "SIGNED_OUT"
            )
        }

        val normalizedEmail = email.orEmpty().trim()
        val cleanName = displayName.orEmpty().trim()

        if (!isEmailVerified) {
            return FirebaseAuthRoleState(
                isAuthenticated = true,
                uid = uid,
                email = normalizedEmail,
                displayName = cleanName,
                isEmailVerified = false,
                role = FirebaseAuthenticatedRole.ROLE_UNASSIGNED,
                matchedUserId = null,
                matchedUserName = cleanName.ifBlank { null },
                matchedRoute = null,
                resolutionSource = "EMAIL_NOT_VERIFIED",
                isDeactivated = false
            )
        }

        // 1. Authoritative Firebase Auth Custom Claims (`role` or `admin`)
        val claimRoleRaw = (customClaims["role"] as? String)?.trim()?.uppercase()
        val isAdminClaim = (customClaims["admin"] as? Boolean) == true || claimRoleRaw == "ADMIN"
        val isStaffClaim = claimRoleRaw == "STAFF" || claimRoleRaw == "EMPLOYEE"

        val isBootstrappedAdmin = normalizedEmail.isNotBlank() &&
            normalizedEmail.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)

        val isWorkspaceAdmin = !workspaceAdminEmail.isNullOrBlank() &&
            normalizedEmail.isNotBlank() &&
            normalizedEmail.equals(workspaceAdminEmail.trim(), ignoreCase = true)

        val isCloudRecordDeactivated = authorizedEmailRecord != null &&
            !authorizedEmailRecord.isActive &&
            normalizedEmail.isNotBlank() &&
            authorizedEmailRecord.email.equals(normalizedEmail, ignoreCase = true)
        val isLocalRecordDeactivated = normalizedEmail.isNotBlank() &&
            knownUsers.any {
                !it.isActive && it.email.isNotBlank() && it.email.equals(normalizedEmail, ignoreCase = true)
            }
        val isExplicitlyDeactivated = (isCloudRecordDeactivated || isLocalRecordDeactivated) && !isAdminClaim

        val validCloudAuthRecord = authorizedEmailRecord?.takeIf {
            it.isActive && normalizedEmail.isNotBlank() && it.email.equals(normalizedEmail, ignoreCase = true)
        }
        val matchedLocalByEmail = if (normalizedEmail.isNotBlank()) {
            knownUsers.firstOrNull {
                it.isActive && it.email.isNotBlank() && it.email.equals(normalizedEmail, ignoreCase = true)
            }
        } else null

        val resolvedPair: Pair<FirebaseAuthenticatedRole, String> = when {
            isExplicitlyDeactivated -> FirebaseAuthenticatedRole.UNREGISTERED_EMAIL to "ACCOUNT_DEACTIVATED_BY_ADMIN"
            isAdminClaim -> FirebaseAuthenticatedRole.ADMIN to "CUSTOM_CLAIMS"
            isStaffClaim -> FirebaseAuthenticatedRole.EMPLOYEE to "CUSTOM_CLAIMS"
            isBootstrappedAdmin -> FirebaseAuthenticatedRole.ADMIN to "BOOTSTRAP_ADMIN_EMAIL"
            validCloudAuthRecord?.role == UserRole.ADMIN ->
                FirebaseAuthenticatedRole.ADMIN to "AUTHORIZED_EMAIL_DIRECTORY"
            matchedLocalByEmail?.role == UserRole.ADMIN ->
                FirebaseAuthenticatedRole.ADMIN to "LOCAL_EMAIL_DIRECTORY"
            validCloudAuthRecord?.role == UserRole.STAFF -> {
                if (persistedRole == UserRole.STAFF && persistedUserId == validCloudAuthRecord.staffId) {
                    FirebaseAuthenticatedRole.EMPLOYEE to "AUTHORIZED_EMAIL_VERIFIED"
                } else {
                    FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN to "AUTHORIZED_EMAIL_DIRECTORY"
                }
            }
            matchedLocalByEmail?.role == UserRole.STAFF -> {
                if (persistedRole == UserRole.STAFF && persistedUserId == matchedLocalByEmail.id) {
                    FirebaseAuthenticatedRole.EMPLOYEE to "LOCAL_EMAIL_VERIFIED"
                } else {
                    FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN to "LOCAL_EMAIL_DIRECTORY"
                }
            }
            cloudDirectoryChecked && normalizedEmail.isNotBlank() ->
                FirebaseAuthenticatedRole.UNREGISTERED_EMAIL to "UNREGISTERED_CLOUD_GMAIL"
            isWorkspaceAdmin -> FirebaseAuthenticatedRole.ADMIN to "WORKSPACE_ADMIN_EMAIL"
            persistedRole == UserRole.ADMIN -> FirebaseAuthenticatedRole.ADMIN to "PERSISTED_ROLE_BINDING"
            persistedRole == UserRole.STAFF -> FirebaseAuthenticatedRole.EMPLOYEE to "PERSISTED_ROLE_BINDING"
            else -> FirebaseAuthenticatedRole.ROLE_UNASSIGNED to "AWAITING_ROLE_SELECTION"
        }

        val targetEntityRole = when (resolvedPair.first) {
            FirebaseAuthenticatedRole.ADMIN -> UserRole.ADMIN
            FirebaseAuthenticatedRole.EMPLOYEE,
            FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN -> UserRole.STAFF
            else -> null
        }

        val matchedUser = when {
            validCloudAuthRecord != null && targetEntityRole != null -> {
                knownUsers.firstOrNull { it.id == validCloudAuthRecord.staffId }
                    ?: matchedLocalByEmail
            }
            matchedLocalByEmail != null && targetEntityRole != null -> matchedLocalByEmail
            targetEntityRole != null -> {
                knownUsers.firstOrNull { it.id == persistedUserId && it.role == targetEntityRole }
                    ?: knownUsers.firstOrNull {
                        it.role == targetEntityRole &&
                            cleanName.isNotBlank() &&
                            it.name.contains(cleanName, ignoreCase = true)
                    }
                    ?: knownUsers.firstOrNull { it.role == targetEntityRole }
            }
            else -> null
        }

        val resolvedMatchedUserId = matchedUser?.id
            ?: validCloudAuthRecord?.staffId
            ?: if (resolvedPair.first == FirebaseAuthenticatedRole.UNREGISTERED_EMAIL) null else persistedUserId
        val resolvedMatchedUserName = matchedUser?.name
            ?: validCloudAuthRecord?.displayName?.ifBlank { null }
            ?: cleanName.ifBlank { null }
        val resolvedMatchedRoute = matchedUser?.route
            ?: validCloudAuthRecord?.route?.ifBlank { null }

        return FirebaseAuthRoleState(
            isAuthenticated = true,
            uid = uid,
            email = normalizedEmail,
            displayName = cleanName,
            isEmailVerified = true,
            role = resolvedPair.first,
            matchedUserId = resolvedMatchedUserId,
            matchedUserName = resolvedMatchedUserName,
            matchedRoute = resolvedMatchedRoute,
            resolutionSource = resolvedPair.second,
            isDeactivated = isExplicitlyDeactivated,
            directoryMismatchMessage = authorizedEmailRecord?.directoryMismatchMessage
        )
    }

    /**
     * Resolves the conditional destination route (`AdminDashboard` vs `StaffOrders`) based on
     * the Firebase Authentication state observer's resolved user role.
     */
    fun resolveConditionalRouteForRole(
        currentRoute: AppRoute,
        authRoleState: FirebaseAuthRoleState,
        activeAdminSession: UserEntity?,
        activeStaffSession: UserEntity?
    ): AppRoute? {
        if (!authRoleState.isAuthenticated) return null

        return when (authRoleState.role) {
            FirebaseAuthenticatedRole.ADMIN -> {
                val isOnLoginOrInitialEntry =
                    currentRoute == AppRoute.StaffLogin || currentRoute == AppRoute.AdminLogin
                if (activeAdminSession != null && isOnLoginOrInitialEntry) {
                    AppRoute.AdminDashboard
                } else null
            }
            FirebaseAuthenticatedRole.EMPLOYEE -> {
                val isOnLoginOrAdminOnly =
                    currentRoute == AppRoute.StaffLogin ||
                        currentRoute == AppRoute.AdminLogin ||
                        currentRoute.path.startsWith("/admin")
                if (activeStaffSession != null && isOnLoginOrAdminOnly) {
                    AppRoute.StaffOrders
                } else null
            }
            FirebaseAuthenticatedRole.UNAUTHENTICATED,
            FirebaseAuthenticatedRole.RESOLVING,
            FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN,
            FirebaseAuthenticatedRole.UNREGISTERED_EMAIL,
            FirebaseAuthenticatedRole.ROLE_UNASSIGNED -> null
        }
    }
}
