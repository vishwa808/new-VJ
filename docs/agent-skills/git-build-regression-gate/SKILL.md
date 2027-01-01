---
name: git-build-regression-gate
description: Sync from main or update open PR, add happy+failure tests, run single Gradle/R8 gate, and verify clean diff.
---
# Git & Build Regression Gate

1. Sync from `main` (or update open PR in place); add happy + failure unit tests.
2. Run single final `./gradlew testDebugUnitTest compileReleaseKotlin minifyReleaseWithR8 --no-daemon --no-configuration-cache` (`org.gradle.parallel=false`, never `ksp.useKSP2=false`).
3. Delete temp `app/google-services.json`; verify `git diff --name-only origin/main...HEAD` excludes protected files/`firestore.rules`/secrets.
