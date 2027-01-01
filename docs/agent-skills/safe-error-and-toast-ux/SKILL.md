---
name: safe-error-and-toast-ux
description: Surface exact Firestore/auth errors visibly, deduplicate error prefixes, and never emit false success toasts.
---
# Safe Error & Toast UX

1. Never swallow exceptions silently; always surface failing `[collection/op]` + lowercase signed-in email in error diagnostics.
2. Never show "synchronized"/"success" toasts when errors or pending outbox items exist (`resolveSyncNowToastDecision`).
3. Deduplicate repeated error prefixes (`deduplicateFirestoreErrorPrefix`) and show `PAUSED (<CODE>)` when halted.
