---
name: spark-quota-index-guard
description: Pair limit() with orderBy(DESCENDING) or date filters, verify firestore.indexes.json, and avoid periodic Source.SERVER probes.
---
# Spark Quota & Index Guard

1. Pair every `.limit()` on growing collections with `orderBy(..., DESCENDING)` or a date filter so recent/today's records are never dropped.
2. Verify every `whereEqualTo` + `orderBy`/range combo against `firestore.indexes.json` before deploying.
3. No periodic `Source.SERVER` probes or unbounded listeners; use `SyncProbeRateLimiter`.
