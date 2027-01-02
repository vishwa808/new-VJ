package com.example

import com.example.data.config.AppRemoteConfigManager
import com.example.data.config.AppRemoteConfigSnapshot
import com.example.data.firestore.FirestoreQueryBounds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ListenerConsolidationAndLimitsTest {

    @After
    fun tearDown() {
        AppRemoteConfigManager.resetToDefaultsForTest()
    }

    @Test
    fun `resolveCoreListenerOwner enforces single owner and respects kill switch`() {
        assertEquals(
            FirestoreQueryBounds.CoreListenerOwner.FOREGROUND_SERVICE,
            FirestoreQueryBounds.resolveCoreListenerOwner(
                isForegroundServiceRunning = true,
                isKillSwitchEnabled = false
            )
        )
        assertEquals(
            FirestoreQueryBounds.CoreListenerOwner.REPOSITORY_FALLBACK,
            FirestoreQueryBounds.resolveCoreListenerOwner(
                isForegroundServiceRunning = false,
                isKillSwitchEnabled = false
            )
        )
        assertEquals(
            FirestoreQueryBounds.CoreListenerOwner.NONE,
            FirestoreQueryBounds.resolveCoreListenerOwner(
                isForegroundServiceRunning = true,
                isKillSwitchEnabled = true
            )
        )
        assertEquals(
            FirestoreQueryBounds.CoreListenerOwner.NONE,
            FirestoreQueryBounds.resolveCoreListenerOwner(
                isForegroundServiceRunning = false,
                isKillSwitchEnabled = true
            )
        )
    }

    @Test
    fun `historyLimitForScope respects Remote Config clamp for Admin and Staff`() {
        AppRemoteConfigManager.overrideSnapshotForTest(
            AppRemoteConfigSnapshot(syncListenerLimit = 450L)
        )
        assertEquals(450L, FirestoreQueryBounds.historyLimitForScope(isAdminScope = true))
        assertEquals(200L, FirestoreQueryBounds.historyLimitForScope(isAdminScope = false))
    }
}
