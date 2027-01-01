---
name: crash-observability
description: Use secret-redacted structured error breadcrumbs and require separate Gradle approval for Crashlytics.
---
# Crash Observability

1. Emit secret-redacted breadcrumbs (role scope, `[collection/op]`, app version, redacted tokens/PINs via `SyncDiagnosticsReportBuilder`).
2. Adding Firebase Crashlytics requires separate approval for `app/build.gradle.kts` / plugins before implementation.
