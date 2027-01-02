package com.example.data.config

import android.content.Context
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppRemoteConfigSnapshot(
    val syncListenerLimit: Long = DEFAULT_SYNC_LISTENER_LIMIT,
    val minSupportedVersionCode: Long = DEFAULT_MIN_SUPPORTED_VERSION_CODE,
    val maintenanceBannerEnabled: Boolean = false,
    val maintenanceBannerText: String = "",
    val syncKillSwitchEnabled: Boolean = false,
    val whatsappBillFooterText: String = DEFAULT_WHATSAPP_BILL_FOOTER_TEXT,
    val isFromRemoteFetch: Boolean = false
) {
    companion object {
        const val KEY_SYNC_LISTENER_LIMIT = "sync_listener_limit"
        const val KEY_MIN_SUPPORTED_VERSION_CODE = "min_supported_version_code"
        const val KEY_MAINTENANCE_BANNER_ENABLED = "maintenance_banner_enabled"
        const val KEY_MAINTENANCE_BANNER_TEXT = "maintenance_banner_text"
        const val KEY_SYNC_KILL_SWITCH_ENABLED = "sync_kill_switch_enabled"
        const val KEY_WHATSAPP_BILL_FOOTER_TEXT = "whatsapp_bill_footer_text"

        const val DEFAULT_SYNC_LISTENER_LIMIT = 300L
        const val DEFAULT_STAFF_LISTENER_LIMIT = 200L
        const val MIN_SYNC_LISTENER_LIMIT = 50L
        const val MAX_SYNC_LISTENER_LIMIT = 500L
        const val DEFAULT_MIN_SUPPORTED_VERSION_CODE = 1L
        const val DEFAULT_WHATSAPP_BILL_FOOTER_TEXT = "🙏 *நன்றி! மீண்டும் வருக! (Thank You!)*"
    }
}

/**
 * Offline-safe Firebase Remote Config wrapper.
 *
 * Always initializes immediately with safe local defaults so zero network never blocks
 * login, offline billing, or `sync_outbox` persistence.
 */
object AppRemoteConfigManager {

    private val _snapshot = MutableStateFlow(AppRemoteConfigSnapshot())
    val snapshot: StateFlow<AppRemoteConfigSnapshot> = _snapshot.asStateFlow()

    fun clampSyncListenerLimit(rawLimit: Long): Long =
        rawLimit.coerceIn(
            AppRemoteConfigSnapshot.MIN_SYNC_LISTENER_LIMIT,
            AppRemoteConfigSnapshot.MAX_SYNC_LISTENER_LIMIT
        )

    fun fromRawValues(
        syncListenerLimit: Long,
        minSupportedVersionCode: Long,
        maintenanceBannerEnabled: Boolean,
        maintenanceBannerText: String?,
        syncKillSwitchEnabled: Boolean,
        whatsappBillFooterText: String?,
        isFromRemoteFetch: Boolean
    ): AppRemoteConfigSnapshot {
        val clampedLimit = clampSyncListenerLimit(syncListenerLimit)
        val safeMinVersion = minSupportedVersionCode.coerceAtLeast(1L)
        val cleanBanner = maintenanceBannerText?.trim().orEmpty().take(240)
        val cleanFooter = whatsappBillFooterText?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.take(200)
            ?: AppRemoteConfigSnapshot.DEFAULT_WHATSAPP_BILL_FOOTER_TEXT

        return AppRemoteConfigSnapshot(
            syncListenerLimit = clampedLimit,
            minSupportedVersionCode = safeMinVersion,
            maintenanceBannerEnabled = maintenanceBannerEnabled && cleanBanner.isNotEmpty(),
            maintenanceBannerText = cleanBanner,
            syncKillSwitchEnabled = syncKillSwitchEnabled,
            whatsappBillFooterText = cleanFooter,
            isFromRemoteFetch = isFromRemoteFetch
        )
    }

    fun isVersionSupported(
        currentVersionCode: Int,
        minSupportedVersionCode: Long = _snapshot.value.minSupportedVersionCode
    ): Boolean = currentVersionCode.toLong() >= minSupportedVersionCode.coerceAtLeast(1L)

    fun currentSnapshot(): AppRemoteConfigSnapshot = _snapshot.value

    fun effectiveSyncListenerLimit(isAdminScope: Boolean): Long {
        val adminLimit = clampSyncListenerLimit(_snapshot.value.syncListenerLimit)
        return if (isAdminScope) {
            adminLimit
        } else {
            minOf(adminLimit, AppRemoteConfigSnapshot.DEFAULT_STAFF_LISTENER_LIMIT)
                .coerceAtLeast(AppRemoteConfigSnapshot.MIN_SYNC_LISTENER_LIMIT)
        }
    }

    fun isSyncKillSwitchEnabled(): Boolean = _snapshot.value.syncKillSwitchEnabled

    fun shouldResumeSyncOnKillSwitchTransition(
        previousKillSwitchEnabled: Boolean,
        currentKillSwitchEnabled: Boolean
    ): Boolean = previousKillSwitchEnabled && !currentKillSwitchEnabled

    fun whatsappBillFooterText(): String = _snapshot.value.whatsappBillFooterText

    fun resetToDefaultsForTest() {
        _snapshot.value = AppRemoteConfigSnapshot()
    }

    fun overrideSnapshotForTest(testSnapshot: AppRemoteConfigSnapshot) {
        _snapshot.value = testSnapshot
    }

    fun initializeAndFetchAsync(
        context: Context,
        isDebug: Boolean = BuildConfig.DEBUG
    ) {
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (FirebaseApp.getApps(context).isEmpty()) return

            val remoteConfig = FirebaseRemoteConfig.getInstance()
            val minFetchIntervalSec = if (isDebug) 300L else 3600L
            val settings = remoteConfigSettings {
                minimumFetchIntervalInSeconds = minFetchIntervalSec
            }
            remoteConfig.setConfigSettingsAsync(settings)
            remoteConfig.setDefaultsAsync(R.xml.remote_config_defaults)

            // Publish cached/default values immediately, then refresh asynchronously.
            publishFromRemoteConfig(remoteConfig, isFromRemoteFetch = false)
            remoteConfig.fetchAndActivate().addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    publishFromRemoteConfig(remoteConfig, isFromRemoteFetch = true)
                }
            }
        }
    }

    private fun publishFromRemoteConfig(
        remoteConfig: FirebaseRemoteConfig,
        isFromRemoteFetch: Boolean
    ) {
        _snapshot.value = fromRawValues(
            syncListenerLimit = remoteConfig.getLong(AppRemoteConfigSnapshot.KEY_SYNC_LISTENER_LIMIT),
            minSupportedVersionCode = remoteConfig.getLong(AppRemoteConfigSnapshot.KEY_MIN_SUPPORTED_VERSION_CODE),
            maintenanceBannerEnabled = remoteConfig.getBoolean(AppRemoteConfigSnapshot.KEY_MAINTENANCE_BANNER_ENABLED),
            maintenanceBannerText = remoteConfig.getString(AppRemoteConfigSnapshot.KEY_MAINTENANCE_BANNER_TEXT),
            syncKillSwitchEnabled = remoteConfig.getBoolean(AppRemoteConfigSnapshot.KEY_SYNC_KILL_SWITCH_ENABLED),
            whatsappBillFooterText = remoteConfig.getString(AppRemoteConfigSnapshot.KEY_WHATSAPP_BILL_FOOTER_TEXT),
            isFromRemoteFetch = isFromRemoteFetch
        )
    }
}
