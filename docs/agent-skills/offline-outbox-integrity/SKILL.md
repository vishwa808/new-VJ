---
name: offline-outbox-integrity
description: Preserve offline-first Room data, non-destructive migrations, and idempotent outbox retries.
---
# Offline & Outbox Integrity

1. **Room Is Offline Source of Truth:** Never wipe unsynced local Room bills, orders, or outbox events during logout, role switching, user switching, or cloud restore.
2. **Non-Destructive Migrations:** `AppDatabase` must maintain explicit `Migration(x, y)` paths and never enable `fallbackToDestructiveMigration()`.
3. **Idempotent Outbox Replay:** Keep stable `idempotencyKey`s and `updatedAtLong` checks on retries. Only mark an outbox event `SYNCED` after confirmed server commit; keep `FAILED` events retryable via `Sync Now` / `Backup / Push Unsynced Now` (`retryFailedOutboxEvents()`).
