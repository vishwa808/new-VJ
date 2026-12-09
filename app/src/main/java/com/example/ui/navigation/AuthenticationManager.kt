package com.example.ui.navigation

import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import kotlinx.coroutines.flow.StateFlow

// AuthenticationManager: Intercepts access to /admin and /staff routes,
// redirecting unauthenticated users to their respective login screens.
interface AuthenticationManager {
    val currentAdminUser: UserEntity?
    val currentStaffUser: UserEntity?

    fun isAdminAuthenticated(): Boolean
    fun isStaffAuthenticated(): Boolean
    fun isAuthorized(route: AppRoute): Boolean
    fun interceptRoute(targetRoute: AppRoute): RouteAccessResult
    fun getRedirectTarget(targetRoute: AppRoute): AppRoute?
}

// Default implementation of AuthenticationManager
class DefaultAuthenticationManager(
    private val getAdminSession: () -> UserEntity?,
    private val getStaffSession: () -> UserEntity?
) : AuthenticationManager {

    constructor(
        adminSessionFlow: StateFlow<UserEntity?>,
        staffSessionFlow: StateFlow<UserEntity?>
    ) : this(
        getAdminSession = { adminSessionFlow.value },
        getStaffSession = { staffSessionFlow.value }
    )

    override val currentAdminUser: UserEntity?
        get() = getAdminSession()

    override val currentStaffUser: UserEntity?
        get() = getStaffSession()

    override fun isAdminAuthenticated(): Boolean {
        val user = getAdminSession()
        return user != null && user.role == UserRole.ADMIN
    }

    override fun isStaffAuthenticated(): Boolean {
        val user = getStaffSession()
        return user != null && user.role == UserRole.STAFF
    }

    override fun isAuthorized(route: AppRoute): Boolean {
        if (!route.isProtected) return true
        if (route.path.startsWith("/admin")) {
            return isAdminAuthenticated()
        }
        if (route.path.startsWith("/staff")) {
            return isStaffAuthenticated()
        }
        return true
    }

    // Intercepts navigation to a target route:
    // Unauthorized access to /admin routes redirects to AdminLogin (/login/admin).
    // Unauthorized access to /staff routes redirects to StaffLogin (/login/user).
    override fun interceptRoute(targetRoute: AppRoute): RouteAccessResult {
        if (!targetRoute.isProtected) {
            return RouteAccessResult.Allowed(targetRoute)
        }

        // Intercept /admin routes
        if (targetRoute.path.startsWith("/admin")) {
            if (isAdminAuthenticated()) {
                return RouteAccessResult.Allowed(targetRoute)
            }
            return RouteAccessResult.Redirect(
                redirectTo = AppRoute.AdminLogin,
                reason = "Access to '${targetRoute.path}' requires active Admin authorization. Redirecting to Admin Login."
            )
        }

        // Intercept /staff routes
        if (targetRoute.path.startsWith("/staff")) {
            if (isStaffAuthenticated()) {
                return RouteAccessResult.Allowed(targetRoute)
            }
            return RouteAccessResult.Redirect(
                redirectTo = AppRoute.StaffLogin,
                reason = "Access to '${targetRoute.path}' requires an active Staff session. Redirecting to User Login."
            )
        }

        return RouteAccessResult.Allowed(targetRoute)
    }

    override fun getRedirectTarget(targetRoute: AppRoute): AppRoute? {
        val result = interceptRoute(targetRoute)
        return if (result is RouteAccessResult.Redirect) result.redirectTo else null
    }
}

// Pseudo-constructor factory functions
fun AuthenticationManager(
    getAdminSession: () -> UserEntity?,
    getStaffSession: () -> UserEntity?
): AuthenticationManager = DefaultAuthenticationManager(getAdminSession, getStaffSession)

fun AuthenticationManager(
    adminSessionFlow: StateFlow<UserEntity?>,
    staffSessionFlow: StateFlow<UserEntity?>
): AuthenticationManager = DefaultAuthenticationManager(adminSessionFlow, staffSessionFlow)
