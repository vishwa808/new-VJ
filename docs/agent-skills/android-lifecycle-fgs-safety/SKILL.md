---
name: android-lifecycle-fgs-safety
description: Keep LiveSyncForegroundService, Android 13-15 FGS starts, and lifecycle/inactivity locks crash-free.
---
# Android Lifecycle & FGS Safety

1. **Cold-Start Auth & Scope Gate:** `LiveSyncForegroundService` must gate listener attachment with `canBindCloudListeners(hasVerifiedAuth, isScopeConfirmed, isAutoRetryHalted)` so cold-start `APP_START` / `BOOT_COMPLETED` never fires unfiltered Admin queries with a cached Employee token.
2. **Android 13–15 FGS Compliance:** Keep `FOREGROUND_SERVICE_DATA_SYNC` and `foregroundServiceType="dataSync"` in `AndroidManifest.xml`, and wrap `ContextCompat.startForegroundService` in `try/catch` with WorkManager fallback (`LiveSyncRestartWorker`).
3. **Account Switch & Inactivity Lock:** Exempt active intentional Google Sign-In picker flows (`isGooglePickerActive`) from PIN-only Admin background locks; never trigger `finish()`/`signOut()` loops from lifecycle observers.
