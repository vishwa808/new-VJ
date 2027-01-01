---
name: android-lifecycle-fgs-safety
description: Gate LiveSyncForegroundService behind canBindCloudListeners and keep Android 13-15 FGS starts and role switches crash-free.
---
# Android Lifecycle & FGS Safety

1. Gate `LiveSyncForegroundService` listeners behind `canBindCloudListeners(hasVerifiedAuth, isScopeConfirmed, isAutoRetryHalted)`.
2. Wrap Android 13–15 `startForegroundService` in `try/catch` with `LiveSyncRestartWorker` fallback; guard battery exemptions, process death, and role switches against `finish()`/`signOut()` loops.
