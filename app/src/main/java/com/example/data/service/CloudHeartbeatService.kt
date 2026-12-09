package com.example.data.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Android background [Service] component that executes a periodic heartbeat loop verifying and
 * refreshing the connection status of Firebase Firestore, Google Sheets, and Google Drive.
 *
 * Publishes real-time telemetry into [CloudHeartbeatRegistry] for UI status indicators across the app.
 * Pairs with [CloudHeartbeatPeriodicWorker] (WorkManager) for Play-Policy-compliant background checks
 * when the app is backgrounded or Doze mode is active.
 */
class CloudHeartbeatService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): CloudHeartbeatService = this@CloudHeartbeatService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var periodicBeatJob: Job? = null
    private var immediateBeatJob: Job? = null
    private lateinit var prober: CloudHeartbeatProber

    override fun onCreate() {
        super.onCreate()
        prober = CloudHeartbeatProber(applicationContext)
        CloudHeartbeatRegistry.setServiceRunning(
            running = true,
            intervalSeconds = (HEARTBEAT_INTERVAL_MS / 1000L).toInt()
        )
        Log.i(TAG, "CloudHeartbeatService created (interval=${HEARTBEAT_INTERVAL_MS / 1000L}s)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_HEARTBEAT
        val reason = intent?.getStringExtra(EXTRA_REASON) ?: "SERVICE_HEARTBEAT"
        val forceTokenRefresh = intent?.getBooleanExtra(EXTRA_FORCE_TOKEN_REFRESH, false) ?: false

        when (action) {
            ACTION_STOP_HEARTBEAT -> {
                stopPeriodicLoop()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TRIGGER_HEARTBEAT -> {
                ensurePeriodicLoopRunning()
                triggerSingleBeat(reason = reason, forceTokenRefresh = forceTokenRefresh)
            }
            else -> {
                ensurePeriodicLoopRunning()
                triggerSingleBeat(reason = reason, forceTokenRefresh = forceTokenRefresh)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder {
        ensurePeriodicLoopRunning()
        return binder
    }

    fun triggerSingleBeat(
        reason: String = "ON_DEMAND",
        forceTokenRefresh: Boolean = false
    ) {
        if (immediateBeatJob?.isActive == true && !forceTokenRefresh) return
        immediateBeatJob = serviceScope.launch {
            try {
                prober.runHeartbeat(
                    triggerReason = reason,
                    forceTokenRefresh = forceTokenRefresh
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Immediate heartbeat ($reason) failed: ${e.message}")
            }
        }
    }

    private fun ensurePeriodicLoopRunning() {
        CloudHeartbeatRegistry.setServiceRunning(
            running = true,
            intervalSeconds = (HEARTBEAT_INTERVAL_MS / 1000L).toInt()
        )
        if (periodicBeatJob?.isActive == true) return
        periodicBeatJob = serviceScope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                try {
                    prober.runHeartbeat(
                        triggerReason = "PERIODIC_HEARTBEAT",
                        forceTokenRefresh = false
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Periodic heartbeat loop iteration failed: ${e.message}")
                }
            }
        }
    }

    private fun stopPeriodicLoop() {
        periodicBeatJob?.cancel()
        periodicBeatJob = null
        immediateBeatJob?.cancel()
        immediateBeatJob = null
        CloudHeartbeatRegistry.setServiceRunning(running = false)
    }

    override fun onDestroy() {
        stopPeriodicLoop()
        serviceScope.cancel()
        Log.i(TAG, "CloudHeartbeatService destroyed")
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CloudHeartbeatService"
        const val HEARTBEAT_INTERVAL_MS = 45_000L

        const val ACTION_START_HEARTBEAT = "com.example.action.START_CLOUD_HEARTBEAT"
        const val ACTION_TRIGGER_HEARTBEAT = "com.example.action.TRIGGER_CLOUD_HEARTBEAT"
        const val ACTION_STOP_HEARTBEAT = "com.example.action.STOP_CLOUD_HEARTBEAT"
        const val EXTRA_REASON = "extra_heartbeat_reason"
        const val EXTRA_FORCE_TOKEN_REFRESH = "extra_force_token_refresh"

        fun start(context: Context, reason: String = "APP_FOREGROUND") {
            val intent = Intent(context.applicationContext, CloudHeartbeatService::class.java).apply {
                action = ACTION_START_HEARTBEAT
                putExtra(EXTRA_REASON, reason)
            }
            runCatching {
                context.applicationContext.startService(intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start CloudHeartbeatService (background restriction): ${err.message}")
            }
        }

        fun triggerImmediateBeat(
            context: Context,
            reason: String = "MANUAL_REFRESH",
            forceTokenRefresh: Boolean = false
        ) {
            val intent = Intent(context.applicationContext, CloudHeartbeatService::class.java).apply {
                action = ACTION_TRIGGER_HEARTBEAT
                putExtra(EXTRA_REASON, reason)
                putExtra(EXTRA_FORCE_TOKEN_REFRESH, forceTokenRefresh)
            }
            runCatching {
                context.applicationContext.startService(intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to trigger CloudHeartbeatService: ${err.message}")
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, CloudHeartbeatService::class.java).apply {
                action = ACTION_STOP_HEARTBEAT
            }
            runCatching {
                context.applicationContext.stopService(intent)
            }
            CloudHeartbeatRegistry.setServiceRunning(running = false)
        }
    }
}

/**
 * Google Play-Policy compliant WorkManager periodic worker that runs the same multi-cloud
 * heartbeat verification when the app is backgrounded or after network restoration.
 */
class CloudHeartbeatPeriodicWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prober = CloudHeartbeatProber(applicationContext)
        prober.runHeartbeat(
            triggerReason = "WORKMANAGER_PERIODIC",
            forceTokenRefresh = false
        )
        return Result.success()
    }

    companion object {
        private const val TAG = "CloudHeartbeatWorker"
        const val UNIQUE_PERIODIC_WORK_NAME = "vj_cloud_heartbeat_periodic_worker"
        const val PERIODIC_INTERVAL_MINUTES = 15L

        fun buildPeriodicHeartbeatRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return PeriodicWorkRequestBuilder<CloudHeartbeatPeriodicWorker>(
                PERIODIC_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()
        }

        fun schedule(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        UNIQUE_PERIODIC_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        buildPeriodicHeartbeatRequest()
                    )
            }.onFailure { err ->
                Log.w(TAG, "Unable to schedule CloudHeartbeatPeriodicWorker: ${err.message}")
            }
        }
    }
}
