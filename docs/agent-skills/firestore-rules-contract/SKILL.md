---
name: firestore-rules-contract
description: Verify every Firestore get, list, write, and delete against firestore.rules before editing client code.
---
# Firestore Rules Contract

1. Trace `collection`, `docId` (trimmed lowercase for email IDs), every map key, Kotlin runtime type, `updatedAt` (`FieldValue.serverTimestamp()`), `ownerUid`, `hasOnly(...)`, `resource != null`, and `isBootstrappedAdmin()` vs `isAgencyAdmin()` vs `isActiveAuthorizedEmployee()` against `firestore.rules`.
2. Never add unallowlisted fields (keep `designation`, `emergencyContact`, `addressNote` local) or weaken security rules.
3. Guard `batch.delete(...)` / `.get().await()` against `PERMISSION_DENIED` when target docs do not exist (`resource == null` rules).
