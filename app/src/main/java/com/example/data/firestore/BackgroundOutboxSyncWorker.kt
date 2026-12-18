package com.example.data.firestore

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker that replays queued offline Room outbox mutations
 * (morning delivery orders, cash collections, daily cash closings, restocks, and price edits)
 * to Firebase Firestore as soon as cellular/Wi-Fi connectivity returns—even if the driver's
 * phone is locked or the app is backgrounded during weak-signal morning deliveries.
 */
class BackgroundOutboxSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val firebaseReady = runCatching {
            com.google.firebase.FirebaseApp.getApps(applicationContext).isNotEmpty()
        }.getOrDefault(false)
        val hasVerifiedCloudAuth = firebaseReady && hasVerifiedSignedInUser(applicationContext)
        val webhookConfigured = runCatching {
            com.example.data.sheets.GoogleSheetsSyncRepository(applicationContext).getSheetWebhookUrl().isNotBlank()
        }.getOrDefault(false)
        if (!hasVerifiedCloudAuth && !webhookConfigured) {
            Log.i(TAG, "Background outbox sync deferred: verified Google Sign-In or Sheet webhook required")
            return Result.success()
        }

        val syncResult = OutboxReplayProcessor.flushPendingOutbox(applicationContext)
        Log.i(
            TAG,
            "Background outbox flush finished: ${syncResult.successCount} synced, ${syncResult.failedCount} pending retry"
        )
        val deterministicFailure = syncResult.message.contains("PERMISSION_DENIED", ignoreCase = true) ||
            isAppsScriptHtmlErrorMessage(syncResult.message) ||
            syncResult.message.contains("Sign-In required", ignoreCase = true)
        return if (syncResult.failedCount > 0 && !deterministicFailure && runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val TAG = "BgOutboxSyncWorker"
        const val UNIQUE_WORK_NAME = "vj_background_outbox_sync"
        const val PERIODIC_WORK_NAME = "vj_periodic_cloud_keepalive_sync"
        const val PERIODIC_INTERVAL_MINUTES = 15L
        const val MAX_RETRY_ATTEMPTS = 5

        fun buildConnectedSyncRequest(): androidx.work.OneTimeWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return OneTimeWorkRequestBuilder<BackgroundOutboxSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()
        }

        fun buildPeriodicConnectedSyncRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return PeriodicWorkRequestBuilder<BackgroundOutboxSyncWorker>(
                PERIODIC_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()
        }

        fun enqueueConnectedFlush(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        UNIQUE_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        buildConnectedSyncRequest()
                    )
            }.onFailure {
                Log.w(TAG, "Unable to enqueue background outbox sync: ${it.message}")
            }
        }

        fun schedulePeriodicConnectedSync(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        PERIODIC_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        buildPeriodicConnectedSyncRequest()
                    )
            }.onFailure {
                Log.w(TAG, "Unable to schedule periodic cloud keepalive sync: ${it.message}")
            }
        }
    }
}
