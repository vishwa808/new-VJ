---
name: firestore-rules-contract
description: Verify every Firestore read, write, batch, and delete against firestore.rules before editing client code.
---
# Firestore Rules Contract

1. **Trace Every Operation:** Before changing any Firestore `.get()`, `.set()`, `.update()`, `.delete()`, or `WriteBatch`, list:
   - `collection` and `docId` (always `.trim().lowercase()` for `authorized_emails` and `users` email IDs)
   - Every map key and Kotlin runtime type (`String` vs `Number`, `Boolean` vs `String`, `FieldValue.serverTimestamp()` vs `Long`)
   - Exact `isValid*` allowlists (`hasAll(...)` / `hasOnly(...)`) in `firestore.rules`
   - `ownerUid == request.auth.uid` and `isBootstrappedAdmin()` (`capvishwavs360d@gmail.com`) vs `isAgencyAdmin()` vs `isActiveAuthorizedEmployee()`
2. **Delete-on-Missing-Doc Trap:** Rules like `resource.data.role == 'admin'` throw a Null evaluation error (`PERMISSION_DENIED`) if `batch.delete(...)` targets a non-existent document. Always check `.get().await().exists()` before adding `batch.delete(...)` for legacy or old email docs.
3. **No Rule Weakening:** Never modify `firestore.rules` without explicit user approval, and never add unallowlisted client fields (e.g. `designation`, `emergencyContact`, `addressNote` stay in local `SharedPreferences`).
