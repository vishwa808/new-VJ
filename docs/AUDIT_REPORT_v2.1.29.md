# VJ Agency Android App — Comprehensive Audit Report (v2.1.29)

**Baseline Audited:** `vishwa808/new-VJ` `main` (`743c1b5`, `v2.1.28`)  
**Scope:** Read-only audit across Auth/Security, Live Sync Engine, Multi-Device Consistency, Room/Firestore/Spark Quota, Business Logic, and Architecture/Release Hygiene.  
**Firebase Environment:** Project `gen-lang-client-0123639539`, `(default)` Firestore (`asia-south1`), Spark ($0) Plan.

---

## Executive Scorecard

| Domain | P0 (Critical) | P1 (High) | P2 (Medium) | P3 (Low) | Overall Status |
| :--- | :---: | :---: | :---: | :---: | :--- |
| 1. Auth, Authorization & Security | 1 | 2 | 1 | 0 | **Needs Hardening** |
| 2. Live Sync Engine | 1 | 2 | 1 | 0 | **Needs Hardening** |
| 3. Multi-Device Consistency & Sessions | 0 | 2 | 2 | 0 | **Moderate Risk** |
| 4. Database (Room + Firestore + Spark Quota) | 0 | 1 | 2 | 1 | **Healthy / Bounded** |
| 5. Business Logic & Domain Accuracy | 0 | 1 | 2 | 1 | **Moderate Risk** |
| 6. Tech Stack, Architecture & Release Hygiene | 0 | 0 | 2 | 2 | **Good** |
| **Total** | **2** | **8** | **10** | **4** | **24 Findings** |

---

## 1. Auth, Authorization & Security

### [P0] Silent `authorized_emails` Sync Failures on Staff/Co-Admin Save
- **Location:** `app/src/main/java/com/example/ui/AgencyViewModel.kt:6071-6076`, `6112-6127`, `6727-6735`
- **Root Cause:** `registerNewEmployee`, `updateEmployeeEmail`, and `createStaffAccount` ignore the `Result` returned by `firestoreSyncManager.syncStaffProfileAndEmailToFirestore(...)` (or only append `" (saved locally)"` on failure) and emit `UiMessage.Success(...)`. If the Admin is offline, lacks `FirebaseAuth`, or hits `PERMISSION_DENIED`, the employee's `authorized_emails/<lowercase-email>` document is never written to Firestore, causing 10 `PERMISSION_DENIED` listener failures on the employee's phone.
- **Reproduction:** Admin links `vjagencywork@gmail.com` while FirebaseAuth is disconnected or offline -> UI shows `"Linked ..."` success -> Employee device fails all Firestore listeners with `PERMISSION_DENIED`.
- **Recommended Fix:** Inspect `cloudRes.isFailure` in all three ViewModel methods, emit `UiMessage.Error` + `onError` with the exact failure reason, and warn explicitly when `!isFirebaseCloudSyncAllowed()`. *(Addressed in Phase 2 Fix #1)*

### [P1] Co-Admin (`mlsrivijay65@gmail.com`) Scope Restrictions in `firestore.rules` & `users` Role Drift
- **Location:** `firestore.rules:45-93`, `app/src/main/java/com/example/ui/auth/FirebaseAuthRoleObserver.kt:156-160`
- **Root Cause:**
  1. `firestore.rules` allows Co-Admin (`isVerifiedEmailAgencyAdmin`) for operational reads/writes, but restricts `staff_directory`/`authorized_emails`/`users` writes for `ADMIN` role, `access_requests` `ADMIN` approval/delete, `agency_config/app_version_policy`, `admin_sessions` cross-admin management, and `activity_logs` reads exclusively to `isBootstrappedAdmin()` (`capvishwavs360d@gmail.com`).
  2. In `FirebaseAuthRoleResolver.mergeDirectoryRecords` (`FirebaseAuthRoleObserver.kt:156-160`), if both `authorized_emails/{email}` (`ADMIN`) and `users/{email}` exist, both must agree on `ADMIN`/`admin`, or `mergedRole` silently downgrades to `STAFF`.
- **Reproduction:** Co-Admin logs in with `mlsrivijay65@gmail.com` when an older `users/mlsrivijay65@gmail.com` doc has `role: "employee"` -> client resolves `STAFF` instead of `ADMIN`.
- **Recommended Fix:** Ensure `users/{email}` and `authorized_emails/{email}` stay aligned on save, and explicitly surface Co-Admin vs Primary Admin boundaries in Admin UI. *(Verified in Phase 2 Fix #4)*

### [P1] Email Verification & Case-Sensitivity Edge Cases
- **Location:** `firestore.rules:72-93`, `app/src/main/java/com/example/data/firestore/FirestoreSyncManager.kt:1980-2060`
- **Root Cause:** Firestore rules require `request.auth.token.email_verified == true` and lowercase document IDs (`authorized_emails/{emailLower}`). Any uppercase/untrimmed email in `staff_directory` or `users` breaks exact `requesterEmailLower()` lookups.
- **Recommended Fix:** Enforce `.trim().lowercase()` on every email input, Room persistence, and Firestore document ID.

### [P2] Hardcoded Bootstrap Admin Email & Device-Local PIN Reset on Reinstall
- **Location:** `app/src/main/java/com/example/ui/auth/FirebaseAuthRoleObserver.kt`, `app/src/main/java/com/example/util/DeviceSecurityManager.kt`
- **Root Cause:** Device-local custom PINs are stored in excluded `SharedPreferences` (`allowBackup="false"`), so fresh reinstalls reset custom PINs to defaults. This is intentional for security but should remain clearly communicated in Profile UI.

---

## 2. Live Sync Engine

### [P0] Misleading `Reconnecting` & Truncated `ERR(PERMISSION_DENIED)` Stream Labels When Halted
- **Location:** `app/src/main/java/com/example/data/service/LiveSyncState.kt:61-105`, `app/src/main/java/com/example/data/service/LiveSyncForegroundService.kt:424-435`, `app/src/main/java/com/example/ui/components/HeaderRedundancyStatusStrip.kt:588-670,825-909`
- **Root Cause:** When `CloudSyncTelemetryStore.isAutoRetryHalted()` is true (e.g., `PERMISSION_DENIED` or `RESOURCE_EXHAUSTED`), `LiveSyncForegroundService` sets `pingHealthy = false, reconnecting = false`, causing `LiveSyncStatusRegistry.resolveStatus(...)` to emit `LiveSyncHealthStatus.RECONNECTING`. `LiveSyncTelemetryState` lacks `autoRetryHaltCode`, so UI renders `"Reconnecting"` instead of `"PAUSED (PERMISSION_DENIED)"`. Additionally, `LiveSyncHeartbeatStatusCard` renders `"ERR(PERMISSION_DENIED)"` with `maxLines = 1, overflow = TextOverflow.Ellipsis`, truncating stream names mid-word.
- **Reproduction:** Employee connects `vjagencywork@gmail.com` before Admin authorizes `authorized_emails/vjagencywork@gmail.com` -> breaker halts retries, yet UI shows `"Reconnecting"` and `"products (ERR(PER...))"`.
- **Recommended Fix:** Propagate `autoRetryHaltCode` in `LiveSyncTelemetryState`, display `PAUSED ($haltCode)`, add an authorization hint naming the exact lowercase email in `SyncStatusModalSheet`, and abbreviate stream error tags (`PERM`, `QUOTA`, `NET`, `IDX`, `AUTH`). *(Addressed in Phase 2 Fix #3)*

### [P1] Outbox Retry Verification for `FAILED` `PERMISSION_DENIED` / `UNAVAILABLE` Items
- **Location:** `app/src/main/java/com/example/ui/AgencyViewModel.kt:3575-3582,6545-6575`, `app/src/main/java/com/example/data/local/Daos.kt:347-357`
- **Root Cause:** Previously failed outbox items (e.g., `ORDER_CONFIRMED/VJ-ORD-20261226-6463`, `VAN_INVENTORY_SYNC/USR-STAFF-01`) remain in `FAILED` status until `repository.retryFailedOutboxEvents()` resets them to `PENDING`. Both `Sync Now` (`triggerCloudSync`) and `Backup / Push Unsynced Now` (`backupPendingDataNow`) must guarantee `FAILED` items are reset and retried cleanly without marking synced unless server write succeeds. *(Verified & tested in Phase 2 Fix #2 & #5)*

### [P1] Employee Stale Scope Recovery After Admin Updates `route` / `staffId`
- **Location:** `app/src/main/java/com/example/ui/AgencyViewModel.kt`, `app/src/main/java/com/example/data/service/LiveSyncForegroundService.kt`
- **Root Cause:** If an Employee is already logged in when Admin updates `authorized_emails/{email}` (`route` or `staffId`), the Employee's active `LiveSyncScopeConfig` relies on a manual `Sync Now` / re-login unless the directory listener triggers scope rebind.

### [P2] Admin-Only Integrations (Sheets Webhook & Drive Backup) Isolation
- **Location:** `app/src/main/java/com/example/ui/AgencyViewModel.kt:6572-6574`, `app/src/main/java/com/example/ui/screens/StaffProfileScreen.kt`
- **Root Cause:** `syncOrdersWithGoogleSheetNowInternal` is properly gated by `_activeAdminSession.value != null` and Drive backup UI is hidden from `StaffProfileScreen`.

---

## 3. Multi-Device Consistency & Sessions

### [P1] Non-Atomic Stock / Counter Overwrites Across Concurrent Devices
- **Location:** `app/src/main/java/com/example/data/firestore/FirestoreSyncManager.kt`, `app/src/main/java/com/example/data/repository/AgencyRepository.kt`
- **Root Cause:** Product stock and van inventory updates serialize full snapshot values rather than server-side `FieldValue.increment(...)` deltas when replaying outbox events, creating a last-write-wins window if Admin and Employee adjust stock simultaneously offline.

### [P1] Stale `admin_sessions` `appVersion` Documents
- **Location:** `app/src/main/java/com/example/data/firestore/FirestoreSyncManager.kt:2372-2406`
- **Root Cause:** Each Admin login generates a new `UUID` `sessionId` (`AgencyViewModel.kt:3616`). Older `admin_sessions` documents created on `v2.1.24` remain `ACTIVE` in Firestore if the Admin did not explicitly tap Logout before updating/reinstalling the APK.
- **Recommended Fix:** Primary Admin can revoke stale sessions from **Active Admin Sessions** in `AdminProfileScreen`, or auto-supersede prior sessions sharing the same `deviceId` on login.

### [P2] Logout / Account Switch Guard When `pending > 0` or `failed > 0`
- **Location:** `app/src/main/java/com/example/ui/screens/StaffProfileScreen.kt`, `app/src/main/java/com/example/ui/screens/AdminProfileScreen.kt`
- **Root Cause:** Logout confirmation warns about pending unsynced records and preserves local Room rows across logout, which is safe, though `FAILED` items should be surfaced equally prominently alongside `PENDING` items.

### [P2] Admin Live Dashboard Date / Staff Filter Cutoff
- **Location:** `app/src/main/java/com/example/ui/screens/AdminDashboardScreen.kt:247-287`
- **Root Cause:** `todayStr` uses `SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())` with the device's local timezone; if a phone's clock is set to a non-IST timezone or skewed date, `"Today"` filtering diverges from other devices.

---

## 4. Database (Room + Firestore + Spark Quota)

### [P1] Unbounded Historical Collection Listeners on Spark Plan
- **Location:** `app/src/main/java/com/example/data/firestore/FirestoreSyncManager.kt`
- **Root Cause:** Core listeners (`products`, `orders`, `shops`, etc.) without a `limit()` or date window scale linearly in document reads on initial attach and reconnects as historical records grow.

### Estimated Daily Spark Quota Budget (1 Admin + 1 Co-Admin + 3 Employees)
| Scenario | Reads / Day | Writes / Day | Deletes / Day | Spark Limit (50K R / 20K W / 20K D) |
| :--- | :---: | :---: | :---: | :---: |
| Idle 24h (passive listeners, 0 periodic probes) | ~300–800 | ~0–10 | 0 | **< 2%** |
| Active Shift (150 orders, 100 payments, stock updates) | ~4,000–8,500 | ~1,500–3,000 | ~0–50 | **~17% Reads / ~15% Writes** |
| First-Login Restore (Last 30 Days across 5 devices) | ~5,000–12,000 | 0 | 0 | **~24% Reads** |
| Reconnect Flap (halted on `PERMISSION_DENIED`) | < 200 | 0 | 0 | **Protected by Breaker** |

### [P2] Room Migrations & Schema Safety
- **Location:** `app/src/main/java/com/example/data/local/AppDatabase.kt`
- **Finding:** Database version `17` defines explicit migrations `1_2` through `16_17` with **no** `fallbackToDestructiveMigration()`, protecting offline Room bills across APK upgrades.

### [P2] `SimpleDateFormat` Locale/Timezone Consistency
- **Location:** `AgencyViewModel.kt:3815,5157`, `AgencyRepository.kt:1807,2105,2339`, `AdminDashboardScreen.kt:247,251`
- **Root Cause:** Mixed `Locale.getDefault()` and `Locale.US` without explicit `Asia/Kolkata` (`IST`) `TimeZone` on date-key formatters.

### [P3] Missing Composite Index Risk on Combined Filter + `orderBy` Queries
- **Location:** `firestore.indexes.json`
- **Finding:** Composite indexes are declared in `firestore.indexes.json`; any future `whereEqualTo` + range/`orderBy` additions must be mirrored there.

---

## 5. Business Logic & Domain Accuracy

### [P1] `Double` Floating-Point Currency Arithmetic
- **Location:** `app/src/main/java/com/example/data/repository/AgencyRepository.kt`, `app/src/main/java/com/example/ui/AgencyViewModel.kt`
- **Root Cause:** Monetary totals, discounts, and cash closing balances use `Double` instead of integer paise (`Long`) or `BigDecimal`, risking `0.01` floating-point drift on multi-line invoices.

### [P2] Bill ID Collision Risk on Rapid Offline Order Creation
- **Location:** `app/src/main/java/com/example/data/repository/AgencyRepository.kt:2340`
- **Root Cause:** `DISP-${yyyyMMdd}-${System.currentTimeMillis() % 10000}` uses a 4-digit modulo suffix; two dispatches created at the same modulo millisecond window could collide.

### [P2] Negative Stock / Double Deduction Guard on Outbox Replay
- **Location:** `app/src/main/java/com/example/data/repository/AgencyRepository.kt`
- **Root Cause:** Idempotent order IDs prevent duplicate order docs, but repeated manual inventory syncs should remain idempotent by `(staffId, updatedAtLong)`.

### [P3] Input Validation on Route / Phone / Quantity Fields
- **Location:** `AgencyViewModel.kt`
- **Finding:** Email trimming/lowercasing is enforced in Firestore sync helpers; UI forms should consistently trim whitespace before local validation.

---

## 6. Tech Stack, Architecture, Stability & Release Hygiene

### [P2] Empty Catch Block in Audio Helper
- **Location:** `app/src/main/java/com/example/util/AppSoundEffectManager.kt:160`
- **Root Cause:** Swallows exception silently without `Log.w`; harmless for sync, but should log non-fatal audio errors.

### [P2] Low-RAM (3.6 GB Android 15) Compose Recomposition Hygiene
- **Location:** `app/src/main/java/com/example/data/service/LiveSyncState.kt:122-138`
- **Finding:** `distinctUiStatusFlow` already deduplicates noisy heartbeat counters/timestamps to prevent full-screen Compose recompositions.

### [P3] Android 14/15 Foreground Service Compliance
- **Location:** `app/src/main/AndroidManifest.xml:11-12,82`
- **Finding:** `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, and `android:foregroundServiceType="dataSync"` are properly declared.

### [P3] R8 / ProGuard Keep Rules
- **Location:** `app/proguard-rules.pro:1-53`
- **Finding:** Model classes (`com.example.data.model.**`), `@PropertyName`, and Firestore/Gson/Room annotations are preserved cleanly.
