package com.example

import com.example.data.config.AppRemoteConfigManager
import com.example.data.config.AppRemoteConfigSnapshot
import com.example.util.CrashReporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudConfigAndCrashRedactionTest {

    @After
    fun tearDown() {
        AppRemoteConfigManager.resetToDefaultsForTest()
    }

    @Test
    fun `CrashReporter redactPii strips emails, Indian phone numbers, and PINs or tokens`() {
        val raw = "Failed for capvishwavs360d@gmail.com phone=7708259562 +91 7708701466 pin=1234 token: abcdef12345"
        val sanitized = CrashReporter.redactPii(raw)

        assertFalse(sanitized.contains("capvishwavs360d@gmail.com"))
        assertFalse(sanitized.contains("7708259562"))
        assertFalse(sanitized.contains("7708701466"))
        assertFalse(sanitized.contains("1234"))
        assertFalse(sanitized.contains("abcdef12345"))
        assertTrue(sanitized.contains("[REDACTED_EMAIL]"))
        assertTrue(sanitized.contains("[REDACTED_PHONE]"))
        assertTrue(sanitized.contains("pin=[REDACTED]"))
        assertTrue(sanitized.contains("token=[REDACTED]"))
    }

    @Test
    fun `AppRemoteConfigManager clamps sync_listener_limit to safe 50 to 500 range`() {
        assertEquals(50L, AppRemoteConfigManager.clampSyncListenerLimit(0L))
        assertEquals(50L, AppRemoteConfigManager.clampSyncListenerLimit(-10L))
        assertEquals(250L, AppRemoteConfigManager.clampSyncListenerLimit(250L))
        assertEquals(500L, AppRemoteConfigManager.clampSyncListenerLimit(5000L))
    }

    @Test
    fun `AppRemoteConfigManager offline defaults match safe baseline and never enable kill switch`() {
        AppRemoteConfigManager.resetToDefaultsForTest()
        val defaults = AppRemoteConfigManager.currentSnapshot()

        assertEquals(300L, defaults.syncListenerLimit)
        assertEquals(1L, defaults.minSupportedVersionCode)
        assertFalse(defaults.maintenanceBannerEnabled)
        assertFalse(defaults.syncKillSwitchEnabled)
        assertTrue(defaults.whatsappBillFooterText.isNotBlank())
        assertEquals(300L, AppRemoteConfigManager.effectiveSyncListenerLimit(isAdminScope = true))
        assertEquals(200L, AppRemoteConfigManager.effectiveSyncListenerLimit(isAdminScope = false))
    }

    @Test
    fun `AppRemoteConfigManager kill switch and maintenance banner sanitize blanks and toggle cleanly`() {
        val snapshot = AppRemoteConfigManager.fromRawValues(
            syncListenerLimit = 1000L,
            minSupportedVersionCode = 34L,
            maintenanceBannerEnabled = true,
            maintenanceBannerText = "   ",
            syncKillSwitchEnabled = true,
            whatsappBillFooterText = "   ",
            isFromRemoteFetch = true
        )
        AppRemoteConfigManager.overrideSnapshotForTest(snapshot)

        assertEquals(500L, AppRemoteConfigManager.effectiveSyncListenerLimit(isAdminScope = true))
        assertEquals(200L, AppRemoteConfigManager.effectiveSyncListenerLimit(isAdminScope = false))
        assertTrue(AppRemoteConfigManager.isSyncKillSwitchEnabled())
        // Blank banner text suppresses banner display even when flag is true
        assertFalse(AppRemoteConfigManager.currentSnapshot().maintenanceBannerEnabled)
        // Blank footer falls back to default VJ Agency footer
        assertEquals(
            AppRemoteConfigSnapshot.DEFAULT_WHATSAPP_BILL_FOOTER_TEXT,
            AppRemoteConfigManager.whatsappBillFooterText()
        )
        assertFalse(AppRemoteConfigManager.isVersionSupported(currentVersionCode = 33))
        assertTrue(AppRemoteConfigManager.isVersionSupported(currentVersionCode = 34))
    }

    @Test
    fun `shouldResumeSyncOnKillSwitchTransition triggers only on true to false edge`() {
        assertTrue(
            AppRemoteConfigManager.shouldResumeSyncOnKillSwitchTransition(
                previousKillSwitchEnabled = true,
                currentKillSwitchEnabled = false
            )
        )
        assertFalse(
            AppRemoteConfigManager.shouldResumeSyncOnKillSwitchTransition(
                previousKillSwitchEnabled = false,
                currentKillSwitchEnabled = false
            )
        )
        assertFalse(
            AppRemoteConfigManager.shouldResumeSyncOnKillSwitchTransition(
                previousKillSwitchEnabled = false,
                currentKillSwitchEnabled = true
            )
        )
        assertFalse(
            AppRemoteConfigManager.shouldResumeSyncOnKillSwitchTransition(
                previousKillSwitchEnabled = true,
                currentKillSwitchEnabled = true
            )
        )
    }
}
