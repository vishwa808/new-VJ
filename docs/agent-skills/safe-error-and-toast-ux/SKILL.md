---
name: safe-error-and-toast-ux
description: Surface exact Firestore/auth errors visibly, deduplicate error prefixes, and never emit false success toasts.
---
# Safe Error & Toast UX

1. **No Silent Failures:** Always inspect `Result.isFailure` on cloud writes (`syncStaffProfileAndEmailToFirestore`, `upsertAdminSession`, outbox replay) and surface `UiMessage.Error` / `onError` with the failing `[collection/operation]` and code.
2. **No False "Synchronized" Toasts:** Only emit `"All VJ local records are synchronized"` via `resolveSyncNowToastDecision` when `pendingOutboxCount == 0`, `failedCount == 0`, and no active `PERMISSION_DENIED` / `RESOURCE_EXHAUSTED` / `UNAVAILABLE` error exists.
3. **Deduplicate Prefixes & Expose Context:** Use `deduplicateFirestoreErrorPrefix(...)` so `"PERMISSION_DENIED: PERMISSION_DENIED: ..."` collapses to `"PERMISSION_DENIED: ..."`. When halted on `PERMISSION_DENIED`, show `PAUSED (PERMISSION_DENIED)` (never `Reconnecting`) and name the exact lowercase signed-in email needing authorization in `authorized_emails`.
4. **Compact Stream Labels:** Abbreviate listener errors (`PERM`, `QUOTA`, `NET`, `IDX`, `AUTH`) so `products`, `orders`, and `shops` fit cleanly without mid-word truncation.
