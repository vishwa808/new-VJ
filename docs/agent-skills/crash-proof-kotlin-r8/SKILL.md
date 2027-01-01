---
name: crash-proof-kotlin-r8
description: Ban !!, unchecked first{}, and unguarded coroutines; verify R8 keep rules for auth, sync, and Room/JSON models.
---
# Crash-Proof Kotlin & R8

1. Ban `!!`, unchecked `.first {}`, unguarded `viewModelScope.launch`, and uncaught Firestore/`runTransaction` callbacks (rethrow `CancellationException`).
2. Verify R8/ProGuard keep coverage (`com.example.data.model.**`, `@PropertyName`) for all auth, sync, Room, and JSON models.
