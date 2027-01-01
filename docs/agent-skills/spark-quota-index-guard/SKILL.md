---
name: spark-quota-index-guard
description: Protect Firebase Spark daily read/write quotas and keep limit() + orderBy() queries aligned with firestore.indexes.json.
---
# Spark Quota & Index Guard

1. **Pair `.limit()` With `orderBy(..., DESCENDING)`:** Never leave a `.limit(200)` / `.limit(300)` query unordered on a growing historical collection without checking `firestore.indexes.json` — unordered `.limit()` can drop today's/recent records once total docs exceed the cap.
2. **Composite Index Check:** Before adding `whereEqualTo(...) + orderBy(...)`, verify the exact field pair exists in `firestore.indexes.json`. Never deploy a query that triggers `FAILED_PRECONDITION` on Employee devices.
3. **Zero Periodic Polling:** Never use `Source.SERVER` on 15s/45s heartbeat ticks or periodic `sync_probes` writes; derive live status passively from `addSnapshotListener` metadata and rate-limit active probes via `SyncProbeRateLimiter`.
