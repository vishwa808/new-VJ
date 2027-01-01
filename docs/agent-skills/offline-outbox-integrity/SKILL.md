---
name: offline-outbox-integrity
description: Preserve Room offline source of truth, pending outbox rows, and idempotent server-confirmed retries.
---
# Offline & Outbox Integrity

1. Room is the offline-first source of truth; never destructively migrate Room or wipe pending outbox rows across upgrades or account switches.
2. Use idempotency keys / `updatedAtLong` guards on retries and mark outbox items synced only after confirmed server write.
