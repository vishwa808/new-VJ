---
name: crash-observability
description: Design guidelines for secret-redacted crash/error breadcrumbs and Crashlytics approval gates.
---
# Crash Observability

1. **Secret-Redacted Breadcrumbs:** Always redact API keys, Bearer tokens, PINs, and raw secrets (via `SyncDiagnosticsReportBuilder` / `Log.e("VJ_SYNC", ...)`) while recording user role scope, collection/operation, app `versionName (versionCode)`, and error code.
2. **Crashlytics Gate:** Adding Firebase Crashlytics or new Gradle plugins requires explicit user approval to modify `app/build.gradle.kts` / `gradle/libs.versions.toml` before implementation.
