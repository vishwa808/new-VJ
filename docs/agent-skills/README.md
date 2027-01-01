# VJ Agency Engineering Agent Skills & Roadmap

Project-specific engineering guardrails and playbooks for `vishwa808/new-VJ` (Kotlin, Jetpack Compose, Room, KSP2, Firebase Auth/Firestore Spark Plan, R8).

## Core Engineering & Stability Skills (1–10)
1. [firestore-rules-contract](firestore-rules-contract/SKILL.md) — Exact field, type, `hasOnly`, and `isBootstrappedAdmin()` verification before any Firestore read/write.
2. [safe-error-and-toast-ux](safe-error-and-toast-ux/SKILL.md) — No silent catches, no false "synchronized" toasts, deduplicated error prefixes, and actionable collection/email diagnostics.
3. [auth-role-switch-guard](auth-role-switch-guard/SKILL.md) — Multi-role isolation (`USR-ADMIN-01`, Co-Admin `USR-ADMIN-02`, Staff `USR-STAFF-01`), lowercase email normalization, minimal doc defaults, and Co-Admin session safety.
4. [crash-proof-kotlin-r8](crash-proof-kotlin-r8/SKILL.md) — Null-safe Kotlin, guarded coroutines/transactions, and R8/ProGuard keep verification.
5. [offline-outbox-integrity](offline-outbox-integrity/SKILL.md) — Offline-first Room truth, non-destructive migrations, and idempotent outbox replay.
6. [spark-quota-index-guard](spark-quota-index-guard/SKILL.md) — `.limit()` + `orderBy(..., DESCENDING)` pairing, `firestore.indexes.json` alignment, and Spark quota protection.
7. [android-lifecycle-fgs-safety](android-lifecycle-fgs-safety/SKILL.md) — `canBindCloudListeners` cold-start guard, Android 13–15 FGS safety, and lifecycle/account-switch hygiene.
8. [compose-ui-vj-design-system](compose-ui-vj-design-system/SKILL.md) — Dark emerald/slate hierarchy, compact diagnostic rows (`Refresh` + `Copy Info`), and tablet/phone responsiveness.
9. [exact-money-and-stock-math](exact-money-and-stock-math/SKILL.md) — `CurrencyMath` (`BigDecimal` `HALF_UP` / paise `Long`) and transactional stock/van inventory updates.
10. [git-build-regression-gate](git-build-regression-gate/SKILL.md) — Clean branch workflow, targeted unit tests, `./gradlew testDebugUnitTest compileReleaseKotlin minifyReleaseWithR8`, and secret/protected-file checks.

## Future-Ready & Product-Quality Skills (11–14)
11. [crash-observability](crash-observability/SKILL.md) — Secret-redacted error breadcrumbs and Crashlytics approval gates.
12. [local-first-analytics](local-first-analytics/SKILL.md) — Zero-Spark-spike Room-backed trends, credit-risk, and van load suggestions.
13. [hardware-print-and-scan](hardware-print-and-scan/SKILL.md) — 58mm/80mm Bluetooth thermal printing and camera QR/barcode scanning contracts.
14. [tamil-rush-hour-ux](tamil-rush-hour-ux/SKILL.md) — One-handed morning delivery ergonomics, bilingual Tamil/English readiness, and sunlight contrast.

## Roadmap
- [ROADMAP_v3.md](ROADMAP_v3.md) — Post-stability v3.0 feature catalog (documentation only).
