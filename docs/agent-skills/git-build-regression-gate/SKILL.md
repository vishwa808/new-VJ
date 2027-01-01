---
name: git-build-regression-gate
description: Follow the clean branch, unit test, KSP2-safe Gradle verification, secret hygiene, and PR gate.
---
# Git & Build Regression Gate

1. **Clean Branch:** Always start from `git checkout main && git pull origin main` on a new feature branch. Never push directly to `main`.
2. **Unit Tests:** Add targeted unit tests covering both happy paths and failure paths for every bug fix or behavior change.
3. **Gradle & KSP2 Gate:** Keep `org.gradle.parallel=false` in `gradle.properties` (never set `ksp.useKSP2=false`). Run:
   `./gradlew testDebugUnitTest compileReleaseKotlin minifyReleaseWithR8 --no-daemon --no-configuration-cache`
4. **Secret & Protected-File Gate:** Delete temporary `app/google-services.json` after verification. Confirm `git diff --name-only origin/main...HEAD` excludes `firestore.rules`, `app/build.gradle.kts`, `settings.gradle.kts`, `keep.xml`, `.github/workflows/`, and keystores.
