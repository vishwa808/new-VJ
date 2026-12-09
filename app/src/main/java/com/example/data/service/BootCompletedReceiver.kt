package com.example.data.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.firestore.BackgroundOutboxSyncWorker

/**
 * Layer 4: Boot Auto-Start Receiver.
 *
 * Automatically starts [LiveSyncForegroundService] and arms WorkManager cloud sync jobs
 * whenever the Android device finishes booting or the app package is updated.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context?.applicationContext ?: return
        val action = intent?.action ?: return

        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == ACTION_LOCKED_BOOT_COMPLETED ||
            action == ACTION_QUICKBOOT_POWERON ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            Log.i(TAG, "System broadcast received ($action) — reviving 24/7 LiveSyncForegroundService")
            LiveSyncForegroundService.start(ctx, reason = "BOOT_$action")
            CloudHeartbeatPeriodicWorker.schedule(ctx)
            BackgroundOutboxSyncWorker.schedulePeriodicConnectedSync(ctx)
            BackgroundOutboxSyncWorker.enqueueConnectedFlush(ctx)
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
        private const val ACTION_LOCKED_BOOT_COMPLETED = "android.intent.action.LOCKED_BOOT_COMPLETED"
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
