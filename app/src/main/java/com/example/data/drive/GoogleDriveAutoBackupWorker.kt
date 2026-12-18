package com.example.data.drive

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.sheets.GoogleSheetsOAuthHelper
import java.io.IOException
import java.util.concurrent.TimeUnit

class GoogleDriveAutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = GoogleDrivePreferences(applicationContext)
        if (!prefs.isAutoBackupEnabled()) {
            Log.d(TAG, "Auto-backup disabled by user preference; skipping")
            return Result.success()
        }

        val token = GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(applicationContext)
        if (token.isNullOrBlank()) {
            Log.i(TAG, "No cached/silent Drive OAuth token available; waiting for user consent")
            return Result.failure()
        }

        val database = AppDatabase.getDatabase(applicationContext)
        val repository = GoogleDriveBackupRepository(applicationContext, preferences = prefs)
        val backupRes = repository.performFullBackup(
            context = applicationContext,
            database = database,
            appVersionName = BuildConfig.VERSION_NAME,
            explicitAccessToken = token
        )

        return if (backupRes.isSuccess) {
            val state = backupRes.getOrThrow()
            Log.i(TAG, "Background Drive backup succeeded: ${state.lastFileName} (${state.recordCount} records)")
            Result.success()
        } else {
            val err = backupRes.exceptionOrNull()
            when {
                err is GoogleDriveApiException && err.statusCode == 401 -> {
                    Log.w(TAG, "Drive token expired/revoked (401) during auto-backup; reauthorization required")
                    Result.failure()
                }
                err is GoogleDriveApiException && err.statusCode == 403 -> {
                    Log.w(TAG, "Drive access denied (403${err.errorReason?.let { ", $it" } ?: ""}) during auto-backup")
                    Result.failure()
                }
                err is IOException || (err is GoogleDriveApiException && err.statusCode >= 500) -> {
                    Log.w(TAG, "Transient Drive auto-backup failure; scheduling retry: ${err.message}")
                    Result.retry()
                }
                else -> {
                    Log.w(TAG, "Drive auto-backup error: ${err?.message}")
                    Result.retry()
                }
            }
        }
    }

    companion object {
        private const val TAG = "DriveAutoBackupWorker"
        const val DEBOUNCED_WORK_NAME = "vj_drive_debounced_backup"
        const val PERIODIC_WORK_NAME = "vj_drive_periodic_backup"

        private val networkConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun scheduleDebouncedBackup(context: Context) {
            runCatching {
                val req = OneTimeWorkRequestBuilder<GoogleDriveAutoBackupWorker>()
                    .setInitialDelay(15L, TimeUnit.SECONDS)
                    .setConstraints(networkConstraints)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(DEBOUNCED_WORK_NAME, ExistingWorkPolicy.REPLACE, req)
            }.onFailure {
                Log.w(TAG, "Unable to enqueue debounced Drive backup: ${it.message}")
            }
        }

        fun schedulePeriodicBackup(context: Context) {
            runCatching {
                val req = PeriodicWorkRequestBuilder<GoogleDriveAutoBackupWorker>(6L, TimeUnit.HOURS)
                    .setConstraints(networkConstraints)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
            }.onFailure {
                Log.w(TAG, "Unable to schedule periodic Drive backup: ${it.message}")
            }
        }

        fun cancelPeriodicBackup(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(PERIODIC_WORK_NAME)
            }
        }
    }
}
