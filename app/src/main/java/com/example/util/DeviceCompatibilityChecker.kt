package com.example.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.webkit.WebView
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/**
 * Container-width screen classification aligned with Material 3 Window Size Classes.
 * Uses BoxWithConstraints available width so split-screen, foldables, and tablets
 * adapt cleanly without hardcoded screen dimensions.
 */
enum class WindowLayoutClass(val label: String) {
    COMPACT("Compact Phone"),
    MEDIUM("Medium Tablet"),
    EXPANDED("Expanded Tablet")
}

/**
 * Immutable layout guidance provided via [LocalAdaptiveLayoutSpec] so every screen
 * adapts seamlessly between narrow phones (320dp–599dp) and tablets (>= 600dp).
 */
@Immutable
data class AdaptiveLayoutSpec(
    val layoutClass: WindowLayoutClass,
    val useNavigationRail: Boolean,
    val gridColumns: Int,
    val contentMaxWidth: Dp,
    val horizontalPadding: Dp
) {
    val isTablet: Boolean get() = useNavigationRail

    companion object {
        val Compact = AdaptiveLayoutSpec(
            layoutClass = WindowLayoutClass.COMPACT,
            useNavigationRail = false,
            gridColumns = 1,
            contentMaxWidth = Dp.Unspecified,
            horizontalPadding = 12.dp
        )

        fun fromWidth(maxWidth: Dp): AdaptiveLayoutSpec = when {
            maxWidth >= 840.dp -> AdaptiveLayoutSpec(
                layoutClass = WindowLayoutClass.EXPANDED,
                useNavigationRail = true,
                gridColumns = 3,
                contentMaxWidth = 1120.dp,
                horizontalPadding = 24.dp
            )
            maxWidth >= 600.dp -> AdaptiveLayoutSpec(
                layoutClass = WindowLayoutClass.MEDIUM,
                useNavigationRail = true,
                gridColumns = 2,
                contentMaxWidth = 960.dp,
                horizontalPadding = 20.dp
            )
            else -> Compact
        }
    }
}

val LocalAdaptiveLayoutSpec = compositionLocalOf { AdaptiveLayoutSpec.Compact }

enum class PlayServicesHealth(val label: String) {
    READY("Ready"),
    UPDATE_REQUIRED("Update Needed"),
    UNAVAILABLE("Unavailable"),
    UNKNOWN("Checking")
}

@Immutable
data class DeviceCompatibilityInfo(
    val androidRelease: String,
    val apiLevel: Int,
    val minSupportedApi: Int = 24,
    val deviceModel: String,
    val layoutClassLabel: String,
    val playServicesHealth: PlayServicesHealth,
    val playServicesMessage: String,
    val webViewAvailable: Boolean,
    val webViewVersion: String,
    val memoryTierLabel: String,
    val isLowRamDevice: Boolean,
    val appVersionLabel: String
) {
    val isOsSupported: Boolean get() = apiLevel >= minSupportedApi

    fun toDiagnosticReport(): String = buildString {
        appendLine("VJ Agency Device Compatibility Report")
        appendLine("App Version: $appVersionLabel")
        appendLine("Device: $deviceModel")
        appendLine("Android OS: Android $androidRelease (API $apiLevel) | Min Required: Android 7.0 (API $minSupportedApi)")
        appendLine("Active Layout: $layoutClassLabel")
        appendLine("Google Play Services: ${playServicesHealth.label} — $playServicesMessage")
        appendLine("Android System WebView: ${if (webViewAvailable) "Available ($webViewVersion)" else "Unavailable / Disabled"}")
        appendLine("Memory Profile: $memoryTierLabel${if (isLowRamDevice) " (Low-RAM Mode)" else ""}")
        append("Older Tablet Note: Devices below Android 7.0 (e.g. Android 4.4.4 KitKat) cannot install native Compose/Firebase builds. If seeing 'package conflicts' on Android 7.0+, uninstall older test builds first.")
    }
}

object DeviceCompatibilityChecker {

    private val knownWebViewPackages = listOf(
        "com.google.android.webview",
        "com.android.webview",
        "com.android.chrome"
    )

    fun checkPlayServices(context: Context): Pair<PlayServicesHealth, String> {
        return runCatching {
            val availability = GoogleApiAvailability.getInstance()
            when (val status = availability.isGooglePlayServicesAvailable(context)) {
                ConnectionResult.SUCCESS ->
                    PlayServicesHealth.READY to "Google Play Services is up to date."
                ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED,
                ConnectionResult.SERVICE_UPDATING ->
                    PlayServicesHealth.UPDATE_REQUIRED to "Update Google Play Services from the Play Store to enable Google Sign-In."
                ConnectionResult.SERVICE_DISABLED ->
                    PlayServicesHealth.UNAVAILABLE to "Google Play Services is disabled in device Settings."
                ConnectionResult.SERVICE_MISSING ->
                    PlayServicesHealth.UNAVAILABLE to "Google Play Services is not installed on this device."
                else ->
                    PlayServicesHealth.UNAVAILABLE to "Play Services status: ${availability.getErrorString(status)} (code $status)."
            }
        }.getOrElse {
            PlayServicesHealth.UNKNOWN to "Unable to verify Google Play Services on this device."
        }
    }

    fun inspectWebView(context: Context): Pair<Boolean, String> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pkg = WebView.getCurrentWebViewPackage()
                if (pkg != null) {
                    return@runCatching true to (pkg.versionName?.takeIf { it.isNotBlank() } ?: pkg.packageName)
                }
            }
            val pm = context.packageManager
            for (pkgName in knownWebViewPackages) {
                val info = runCatching {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkgName, 0)
                }.getOrNull()
                if (info != null && info.applicationInfo?.enabled != false) {
                    return@runCatching true to (info.versionName?.takeIf { it.isNotBlank() } ?: pkgName)
                }
            }
            false to "Not Installed"
        }.getOrElse {
            false to "Unavailable"
        }
    }

    fun isWebViewAvailable(context: Context): Boolean = inspectWebView(context).first

    fun inspect(
        context: Context,
        layoutClass: WindowLayoutClass = WindowLayoutClass.COMPACT
    ): DeviceCompatibilityInfo {
        val (gmsHealth, gmsMessage) = checkPlayServices(context)
        val (webViewOk, webViewVer) = inspectWebView(context)

        val activityManager = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        val isLowRam = runCatching { activityManager?.isLowRamDevice == true }.getOrDefault(false)
        val memTier = runCatching {
            val memInfo = ActivityManager.MemoryInfo()
            activityManager?.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt()
            when {
                totalMb <= 0 -> if (isLowRam) "Low RAM Device" else "Standard Memory"
                totalMb < 2048 -> "${totalMb} MB (Compact RAM)"
                else -> String.format(java.util.Locale.US, "%.1f GB RAM", totalMb / 1024.0)
            }
        }.getOrDefault(if (isLowRam) "Low RAM Device" else "Standard Memory")

        val model = listOfNotNull(
            Build.MANUFACTURER?.takeIf { it.isNotBlank() },
            Build.MODEL?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "Android Device" }

        return DeviceCompatibilityInfo(
            androidRelease = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "Unknown",
            apiLevel = Build.VERSION.SDK_INT,
            minSupportedApi = 24,
            deviceModel = model,
            layoutClassLabel = layoutClass.label,
            playServicesHealth = gmsHealth,
            playServicesMessage = gmsMessage,
            webViewAvailable = webViewOk,
            webViewVersion = webViewVer,
            memoryTierLabel = memTier,
            isLowRamDevice = isLowRam,
            appVersionLabel = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        )
    }
}
