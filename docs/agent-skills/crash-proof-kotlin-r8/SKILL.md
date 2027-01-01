---
name: crash-proof-kotlin-r8
description: Prevent nullability/coroutine crashes and keep R8/ProGuard rules aligned with auth, sync, and Room models.
---
# Crash-Proof Kotlin & R8

1. **No Unsafe Unwraps:** Avoid `!!`, unchecked `.first {}`, and unguarded `runTransaction` or snapshot callbacks. Always rethrow `CancellationException` in `catch (e: Exception)` blocks inside `suspend` functions.
2. **Non-Fatal Optional Cloud Calls:** Optional telemetry/session calls (e.g., `upsertAdminSession`, `sync_probes`) must use `Result` / `runCatching` and log/surface warnings rather than crashing `viewModelScope` or forcing logout.
3. **R8 Release Parity:** Never modify `app/build.gradle.kts` (`isShrinkResources = false`) or `keep.xml`. Ensure any new Firestore POJO or `@Serializable` model lives under kept packages (`com.example.data.model.**`) or uses explicit `@PropertyName` / manual `DocumentSnapshot` parsing. Verify with `compileReleaseKotlin minifyReleaseWithR8`.
