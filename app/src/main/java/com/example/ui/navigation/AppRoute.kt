package com.example.ui.navigation

import com.example.data.model.UserEntity
import com.example.data.model.UserRole

// Route definitions and security protection specifications for VJ Agency.
// Protects /admin routes behind Admin authorization.
// Protects /staff routes behind Staff authentication.
sealed class AppRoute(
    val path: String,
    val title: String,
    val isProtected: Boolean,
    val requiredRole: UserRole?
) {
    // Public Auth routes
    object AdminLogin : AppRoute(
        path = "/login/admin",
        title = "Admin Login",
        isProtected = false,
        requiredRole = null
    )

    object StaffLogin : AppRoute(
        path = "/login/user",
        title = "Staff User Login",
        isProtected = false,
        requiredRole = null
    )

    // Protected /staff/* routes
    object StaffOrders : AppRoute(
        path = "/staff/orders",
        title = "Orders & Delivery",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffRetailers : AppRoute(
        path = "/staff/retailers",
        title = "Retailers Directory",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffRetailerEnquiry : AppRoute(
        path = "/staff/retailer-enquiry",
        title = "Retailer Enquiry & Charts",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffCatalog : AppRoute(
        path = "/staff/catalog",
        title = "Arokya Catalog",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffCashCollection : AppRoute(
        path = "/staff/cash-collection",
        title = "Cash Collection",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffClosing : AppRoute(
        path = "/staff/daily-closing",
        title = "Daily Cash Closing",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffProfile : AppRoute(
        path = "/staff/profile",
        title = "Delivery Route Profile",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    object StaffMapsTracker : AppRoute(
        path = "/staff/maps-tracker",
        title = "OpenStreetMap & Travel Tracker",
        isProtected = true,
        requiredRole = UserRole.STAFF
    )

    // Protected /admin routes
    object AdminDashboard : AppRoute(
        path = "/admin/dashboard",
        title = "Admin Executive Dashboard",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminInwardHub : AppRoute(
        path = "/admin/inward-hub",
        title = "Admin Inward & Management Hub",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminInwardPurchase : AppRoute(
        path = "/admin/inward-purchase",
        title = "Arokya Inward Purchases & Inventory",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminVanDispatch : AppRoute(
        path = "/admin/van-dispatch",
        title = "Morning Van Stock Dispatch",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminFleetMonitor : AppRoute(
        path = "/admin/fleet-monitor",
        title = "Live Fleet & Cash Flow Monitor",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminInventory : AppRoute(
        path = "/admin/inventory",
        title = "Inventory & Pricing Control",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminStaffManagement : AppRoute(
        path = "/admin/staff-management",
        title = "Delivery Staff & Credentials",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminLiveOrders : AppRoute(
        path = "/admin/live-orders",
        title = "Live Orders Monitor",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminCashClosingSummary : AppRoute(
        path = "/admin/cash-closing-summary",
        title = "Daily Cash Closing Summary",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    object AdminProfile : AppRoute(
        path = "/admin/profile",
        title = "Admin Profile & Cloud Sync",
        isProtected = true,
        requiredRole = UserRole.ADMIN
    )

    // Common Diagnostics & Live Sync Health Monitor
    object SyncHealth : AppRoute(
        path = "/common/sync-health",
        title = "Multi-Device Live Sync Health",
        isProtected = false,
        requiredRole = null
    )

    // 7-Day Route Daily Sales & Distribution Volume Dashboard (route-scoped for Staff, filterable for Admin)
    object DailySalesDashboard : AppRoute(
        path = "/common/daily-sales",
        title = "Daily Sales Dashboard",
        isProtected = false,
        requiredRole = null
    )

    // Room-backed Customer Orders Register (List & Create Orders)
    object CustomerOrders : AppRoute(
        path = "/common/customer-orders",
        title = "Customer Orders Register",
        isProtected = false,
        requiredRole = null
    )

    // Role-Scoped Completed Order History (Firestore + Sheets for Admin; Self-only Firestore for Employee)
    object CompletedOrderHistory : AppRoute(
        path = "/common/completed-orders",
        title = "Completed Order History",
        isProtected = false,
        requiredRole = null
    )

    companion object {
        fun fromPath(rawPath: String): AppRoute {
            val path = rawPath.trim()
            return when {
                path == "/common/sync-health" || path == "/sync-health" || path == "/sync" -> SyncHealth
                path == "/common/daily-sales" || path == "/staff/daily-sales" || path == "/daily-sales" -> DailySalesDashboard
                path == "/common/customer-orders" || path == "/customer-orders" || path == "/orders/register" -> CustomerOrders
                path == "/common/completed-orders" || path == "/completed-orders" || path == "/orders/history" -> CompletedOrderHistory
                path == "/login/admin" -> AdminLogin
                path == "/login/user" || path == "/login/staff" -> StaffLogin
                path == "/admin/profile" -> AdminProfile
                path == "/admin/cash-closing-summary" || path == "/admin/closing-summary" -> AdminCashClosingSummary
                path == "/admin/live-orders" || path == "/admin/live" -> AdminLiveOrders
                path == "/admin/inventory" || path == "/admin/stock" -> AdminInventory
                path == "/admin/staff-management" || path == "/admin/staff" || path == "/admin/employees" -> AdminStaffManagement
                path == "/admin/van-dispatch" || path == "/admin/dispatch" -> AdminVanDispatch
                path == "/admin/fleet-monitor" || path == "/admin/fleet" -> AdminFleetMonitor
                path == "/admin/inward-purchase" || path == "/admin/purchases" -> AdminInwardPurchase
                path == "/admin/inward-hub" || path == "/admin/hub" || path == "/admin/inward" -> AdminInwardHub
                path.startsWith("/admin") -> AdminDashboard
                path == "/staff/retailer-enquiry" || path == "/staff/enquiry" -> StaffRetailerEnquiry
                path == "/staff/retailers" || path == "/staff/shops" -> StaffRetailers
                path == "/staff/catalog" || path == "/staff/products" -> StaffCatalog
                path == "/staff/cash-collection" || path == "/staff/collection" || path == "/staff/cash" -> StaffCashCollection
                path == "/staff/closing" || path == "/staff/daily-closing" -> StaffClosing
                path == "/staff/profile" || path == "/staff/route" -> StaffProfile
                path == "/staff/maps-tracker" || path == "/staff/maps" -> StaffMapsTracker
                path.startsWith("/staff") -> StaffOrders
                else -> StaffOrders
            }
        }

        // Route protection validator:
        // Evaluates whether a user session has permission to access the target route path
        // by delegating to AuthenticationManager.
        fun evaluateRouteAccess(
            targetRoute: AppRoute,
            activeAdminSession: UserEntity?,
            activeStaffSession: UserEntity?
        ): RouteAccessResult {
            val authManager = AuthenticationManager(
                getAdminSession = { activeAdminSession },
                getStaffSession = { activeStaffSession }
            )
            return authManager.interceptRoute(targetRoute)
        }
    }
}

sealed class RouteAccessResult {
    data class Allowed(val route: AppRoute) : RouteAccessResult()
    data class Redirect(val redirectTo: AppRoute, val reason: String) : RouteAccessResult()
}
