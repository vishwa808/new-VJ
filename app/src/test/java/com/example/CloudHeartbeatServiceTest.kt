package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import com.example.data.service.CloudHeartbeatPeriodicWorker
import com.example.data.service.CloudHeartbeatProber
import com.example.data.service.CloudHeartbeatRegistry
import com.example.data.service.CloudHeartbeatService
import com.example.data.service.CloudHeartbeatSnapshot
import com.example.data.service.CloudServiceProbeResult
import com.example.data.service.CloudServiceProbeStatus
import com.example.ui.components.HeaderDriveStatus
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.HeaderRedundancyStatusStrip
import com.example.ui.components.HeaderRedundancyStatuses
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
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudHeartbeatServiceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CloudHeartbeatRegistry.resetForTest()
    }

    @After
    fun tearDown() {
        CloudHeartbeatRegistry.resetForTest()
    }

    @Test
    fun `prober verifies Firebase, Google Sheets, and Google Drive concurrently and updates registry`() = runBlocking {
        val prober = CloudHeartbeatProber(
            context = context,
            isNetworkAvailableProvider = { true },
            firebaseProbe = {
                CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.ONLINE,
                    latencyMs = 24L,
                    detail = "Firestore DB verified (24ms)",
                    checkedAtMs = 1_700_000_000_000L
                )
            },
            workspaceTokenProvider = { "mock-valid-oauth-token" },
            sheetsProbe = { token ->
                assertEquals("mock-valid-oauth-token", token)
                CloudServiceProbeResult(
                    serviceName = "Google Sheets",
                    status = CloudServiceProbeStatus.ONLINE,
                    latencyMs = 62L,
                    detail = "'VJ Agency Live Orders' reachable (62ms)",
                    checkedAtMs = 1_700_000_000_000L
                )
            },
            driveProbe = { token ->
                assertEquals("mock-valid-oauth-token", token)
                CloudServiceProbeResult(
                    serviceName = "Google Drive",
                    status = CloudServiceProbeStatus.ONLINE,
                    latencyMs = 58L,
                    detail = "Drive active (58ms)",
                    checkedAtMs = 1_700_000_000_000L
                )
            }
        )

        val snapshot = prober.runHeartbeat(triggerReason = "PERIODIC_HEARTBEAT")

        assertEquals(1L, snapshot.beatCount)
        assertEquals("PERIODIC_HEARTBEAT", snapshot.lastTriggerReason)
        assertTrue(snapshot.networkOnline)
        assertFalse(snapshot.isProbingNow)
        assertEquals(3, snapshot.healthyServiceCount)
        assertEquals(CloudServiceProbeStatus.ONLINE, snapshot.firebase.status)
        assertEquals(24L, snapshot.firebase.latencyMs)
        assertEquals(CloudServiceProbeStatus.ONLINE, snapshot.googleSheets.status)
        assertEquals(CloudServiceProbeStatus.ONLINE, snapshot.googleDrive.status)
        assertEquals(snapshot, CloudHeartbeatRegistry.snapshot.value)
    }

    @Test
    fun `prober reports honest OFFLINE state for all three cloud services when device has no internet`() = runBlocking {
        val prober = CloudHeartbeatProber(
            context = context,
            isNetworkAvailableProvider = { false }
        )

        val snapshot = prober.runHeartbeat(triggerReason = "NETWORK_DROP")

        assertEquals(1L, snapshot.beatCount)
        assertFalse(snapshot.networkOnline)
        assertEquals(0, snapshot.healthyServiceCount)
        assertEquals(CloudServiceProbeStatus.OFFLINE, snapshot.firebase.status)
        assertEquals(CloudServiceProbeStatus.OFFLINE, snapshot.googleSheets.status)
        assertEquals(CloudServiceProbeStatus.OFFLINE, snapshot.googleDrive.status)
    }

    @Test
    fun `prober isolates partial service degradation without breaking healthy services`() = runBlocking {
        val prober = CloudHeartbeatProber(
            context = context,
            isNetworkAvailableProvider = { true },
            firebaseProbe = {
                CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.ONLINE,
                    latencyMs = 19L,
                    detail = "Firestore live"
                )
            },
            workspaceTokenProvider = { "valid-token" },
            sheetsProbe = { throw IllegalStateException("Transient 503 from Sheets") },
            driveProbe = {
                CloudServiceProbeResult(
                    serviceName = "Google Drive",
                    status = CloudServiceProbeStatus.ONLINE,
                    latencyMs = 45L,
                    detail = "Drive OK"
                )
            }
        )

        val snapshot = prober.runHeartbeat(triggerReason = "PARTIAL_TEST")

        assertEquals(2, snapshot.healthyServiceCount)
        assertEquals(CloudServiceProbeStatus.ONLINE, snapshot.firebase.status)
        assertEquals(CloudServiceProbeStatus.OFFLINE, snapshot.googleSheets.status)
        assertEquals(CloudServiceProbeStatus.ONLINE, snapshot.googleDrive.status)
    }

    @Test
    fun `CloudHeartbeatService lifecycle toggles running status and supports binding`() {
        val controller = Robolectric.buildService(CloudHeartbeatService::class.java)
        val service = controller.create().get()

        assertTrue(CloudHeartbeatRegistry.snapshot.value.isServiceRunning)
        assertEquals(45, CloudHeartbeatRegistry.snapshot.value.intervalSeconds)

        val binder = service.onBind(Intent(context, CloudHeartbeatService::class.java))
        assertNotNull(binder)
        assertTrue(binder is CloudHeartbeatService.LocalBinder)

        val stopIntent = Intent(context, CloudHeartbeatService::class.java).apply {
            action = CloudHeartbeatService.ACTION_STOP_HEARTBEAT
        }
        service.onStartCommand(stopIntent, 0, 1)
        assertFalse(CloudHeartbeatRegistry.snapshot.value.isServiceRunning)

        controller.destroy()
        assertFalse(CloudHeartbeatRegistry.snapshot.value.isServiceRunning)
    }

    @Test
    fun `CloudHeartbeatPeriodicWorker requires connected network and at least 15 minute interval`() {
        val request = CloudHeartbeatPeriodicWorker.buildPeriodicHeartbeatRequest()
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
        assertTrue(request.workSpec.intervalDuration >= TimeUnit.MINUTES.toMillis(15))
    }

    @Test
    fun `HeaderRedundancyStatusStrip renders visible heartbeat indicator with live telemetry`() {
        val liveSnapshot = CloudHeartbeatSnapshot(
            isServiceRunning = true,
            isProbingNow = false,
            beatCount = 7L,
            intervalSeconds = 45,
            lastBeatAtMs = 1_700_000_000_000L,
            lastTriggerReason = "PERIODIC_HEARTBEAT",
            networkOnline = true,
            firebase = CloudServiceProbeResult("Firebase", CloudServiceProbeStatus.ONLINE, latencyMs = 21L),
            googleSheets = CloudServiceProbeResult("Google Sheets", CloudServiceProbeStatus.ONLINE, latencyMs = 55L),
            googleDrive = CloudServiceProbeResult("Google Drive", CloudServiceProbeStatus.ONLINE, latencyMs = 49L)
        )

        composeRule.setContent {
            HeaderRedundancyStatusStrip(
                statuses = HeaderRedundancyStatuses(
                    firestore = HeaderNodeStatus.ONLINE,
                    googleSheets = HeaderNodeStatus.ONLINE,
                    googleDrive = HeaderDriveStatus.DRIVE_OK
                ),
                heartbeatSnapshot = liveSnapshot
            )
        }

        composeRule.onNodeWithTag("header_heartbeat_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("BG LIVE").assertIsDisplayed()
        composeRule.onNodeWithText("Heartbeat #7 (45s) • FB 21ms • Sheets Online • Drive Online", substring = true)
            .assertIsDisplayed()
    }
}
