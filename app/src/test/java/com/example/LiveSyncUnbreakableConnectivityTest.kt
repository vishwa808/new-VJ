package com.example

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.service.BootCompletedReceiver
import com.example.data.service.LiveSyncForegroundService
import com.example.data.service.LiveSyncHealthStatus
import com.example.data.service.LiveSyncStatusRegistry
import com.example.data.service.LiveSyncTelemetryState
import com.example.data.service.NetworkMonitor
import com.example.ui.components.CompactTopBarSyncDot
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.HeaderRedundancyStatuses
import com.example.ui.components.KeepLiveSyncAlwaysActiveCard
import com.example.ui.components.LiveSyncHeartbeatStatusCard
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LiveSyncUnbreakableConnectivityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        LiveSyncStatusRegistry.resetForTest()
    }

    @After
    fun tearDown() {
        LiveSyncStatusRegistry.resetForTest()
    }

    @Test
    fun `resolveStatus maps LIVE_SYNCED, RECONNECTING, and OFFLINE_QUEUE accurately`() {
        assertEquals(
            LiveSyncHealthStatus.LIVE_SYNCED,
            LiveSyncStatusRegistry.resolveStatus(
                isNetworkOnline = true,
                pendingOutboxCount = 0,
                isPingHealthy = true,
                isReconnecting = false,
                hasActiveListeners = true
            )
        )

        assertEquals(
            LiveSyncHealthStatus.RECONNECTING,
            LiveSyncStatusRegistry.resolveStatus(
                isNetworkOnline = true,
                pendingOutboxCount = 0,
                isPingHealthy = false,
                isReconnecting = false,
                hasActiveListeners = true
            )
        )

        assertEquals(
            LiveSyncHealthStatus.RECONNECTING,
            LiveSyncStatusRegistry.resolveStatus(
                isNetworkOnline = true,
                pendingOutboxCount = 2,
                isPingHealthy = true,
                isReconnecting = true,
                hasActiveListeners = true
            )
        )

        val offlineQueueState = LiveSyncTelemetryState(
            status = LiveSyncStatusRegistry.resolveStatus(
                isNetworkOnline = false,
                pendingOutboxCount = 4,
                isPingHealthy = false,
                isReconnecting = false,
                hasActiveListeners = false
            ),
            pendingOutboxCount = 4
        )
        assertEquals(LiveSyncHealthStatus.OFFLINE_QUEUE, offlineQueueState.status)
        assertEquals("OFFLINE_QUEUE(4)", offlineQueueState.statusDisplayLabel)
    }

    @Test
    fun `NetworkMonitor triggers flush and listener rebind on Wi-Fi to Mobile Data handoff`() = runBlocking {
        val transitions = mutableListOf<String>()
        val monitor = NetworkMonitor(
            context = context,
            debounceMs = 25L,
            onNetworkReconnectOrSwitch = { transport ->
                transitions.add(transport)
            }
        )

        val wifiCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(wifiCaps).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        val cellularCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(cellularCaps).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        monitor.handleCapabilityChange(101L, wifiCaps, forceFlushAndRebind = true, reason = "onAvailable")
        delay(80L)
        assertTrue(monitor.isOnline.value)
        assertEquals("Wi-Fi", monitor.transportLabel.value)

        monitor.handleCapabilityChange(202L, cellularCaps, forceFlushAndRebind = false, reason = "onCapabilitiesChanged")
        delay(80L)
        assertEquals("Mobile Data", monitor.transportLabel.value)
        assertEquals(listOf("Wi-Fi", "Mobile Data"), transitions)

        monitor.stop()
    }

    @Test
    fun `LiveSyncForegroundService runs START_STICKY with silent notification and 15s heartbeat`() {
        assertEquals(15_000L, LiveSyncForegroundService.HEARTBEAT_INTERVAL_MS)
        assertEquals(4_000L, LiveSyncForegroundService.PING_TIMEOUT_MS)

        val controller = Robolectric.buildService(LiveSyncForegroundService::class.java)
        val service = controller.create().get()

        val stickyResult = service.onStartCommand(
            Intent(context, LiveSyncForegroundService::class.java).apply {
                action = LiveSyncForegroundService.ACTION_START_LIVE_SYNC
            },
            0,
            1
        )
        assertEquals(Service.START_STICKY, stickyResult)
        assertTrue(LiveSyncStatusRegistry.SyncStatusStateFlow.value.isForegroundServiceRunning)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        val notification = shadowNm.getNotification(LiveSyncForegroundService.NOTIFICATION_ID)
        assertNotNull(notification)
        assertEquals(
            LiveSyncForegroundService.NOTIFICATION_TITLE,
            notification.extras.getString("android.title")
        )

        val stopResult = service.onStartCommand(
            Intent(context, LiveSyncForegroundService::class.java).apply {
                action = LiveSyncForegroundService.ACTION_STOP_LIVE_SYNC
            },
            0,
            2
        )
        assertEquals(Service.START_NOT_STICKY, stopResult)
        controller.destroy()
        assertFalse(LiveSyncStatusRegistry.SyncStatusStateFlow.value.isForegroundServiceRunning)
    }

    @Test
    fun `BootCompletedReceiver handles ACTION_BOOT_COMPLETED safely without crashing`() {
        val receiver = BootCompletedReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertTrue(true)
    }

    @Test
    fun `KeepLiveSyncAlwaysActiveCard and CompactTopBarSyncDot render live status cleanly`() {
        val state = LiveSyncTelemetryState(
            status = LiveSyncHealthStatus.OFFLINE_QUEUE,
            pendingOutboxCount = 3,
            isForegroundServiceRunning = true,
            isNetworkOnline = false,
            networkTransport = "Offline",
            heartbeatCount = 4L
        )

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    CompactTopBarSyncDot(
                        statuses = HeaderRedundancyStatuses(firestore = HeaderNodeStatus.ONLINE),
                        pendingSyncCount = 3,
                        lowStockAlertCount = 0,
                        liveSyncState = state,
                        onClick = {}
                    )
                    LiveSyncHeartbeatStatusCard(liveSyncState = state)
                    KeepLiveSyncAlwaysActiveCard()
                }
            }
        }

        composeRule.onNodeWithTag("topbar_sync_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithTag("live_sync_telemetry_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Queue (3)").assertIsDisplayed()
        composeRule.onNodeWithTag("card_keep_live_sync_always_active").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("badge_battery_restricted").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_keep_live_sync_always_active").performScrollTo().assertIsDisplayed()
    }
}
