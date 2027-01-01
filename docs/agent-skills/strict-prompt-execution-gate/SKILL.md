---
name: strict-prompt-execution-gate
description: Meta-skill that enforces deep end-to-end tracing, full prompt coverage, evidence-backed reporting, AND strict usage-credit / tool-budget efficiency on every task. Load BEFORE any other skill or code edit.
---
# Strict Prompt Execution Gate

## 1. Prompt-to-Checklist Decomposition
- Break every prompt into numbered requirements `R1..Rn` (including constraints, read-only requests, negative rules, and report items) before editing any file.
- Never silently drop a requirement. If a requirement cannot be completed safely or lacks runtime data, mark it `BLOCKED` or `DEFERRED` with the exact reason.

## 2. End-to-End Trace Before Claiming Root Cause
- Read full surrounding functions and callers (60–150 line bounded reads; never stop at a 5-line `rg` snippet or the first plausible bug).
- Trace the full path: UI → ViewModel → Repository → Room/Outbox → Firestore → `firestore.rules` / `firestore.indexes.json`.
- Investigate distinct symptoms separately (e.g., "app closes" crash/FGS/lifecycle vs "logs out" auth/navigation).
- Verify `allow get`, `allow list`, and `resource != null` in `firestore.rules` before adding `.get().await()` or queries.
- Check R8, `!!`, `.first {}`, and coroutine exception hazards on the exact execution path.

## 3. Depth & Anti-Shortcut Rules
- Check null/missing/legacy fields (e.g., `updatedAtLong == 0L`), clock skew, offline retries, `PERMISSION_DENIED`, minimal docs, and role switches.
- Recompute exact counts directly from command output (never fabricate numbers or line citations).
- Cite `file:line` proof for every "fixed" or "safe" claim.
- Stay strictly within scope and guardrails.

## 4. Mandatory Self-Audit Before Final Reply
- Return a compact table: `| ID | Requirement | Status (DONE/PARTIAL/BLOCKED/DEFERRED) | Proof (file:line / command output / exact reason) |`.
- Do not claim done if any `R#` is `PARTIAL` or `NOT STARTED`.
- Include `git diff --name-only origin/main...HEAD`, exact test count/failures, R8 build result, and any unapplied rule/index diffs.

## 5. Usage-Credit & Token Efficiency Gate
- Use targeted `rg -n` followed by bounded 60–150 line reads (no full-file dumps of large files, no re-reading unchanged slices).
- Batch related searches and single-pass file edits.
- Load ONLY task-relevant domain `SKILL.md` files.
- Run a single final full Gradle/R8 build (`./gradlew testDebugUnitTest compileReleaseKotlin minifyReleaseWithR8 --no-daemon --no-configuration-cache`); use `--tests` only when debugging a failure.
- One push per verified update (no WIP pushes or duplicate PRs).
- Trim verbose logs (`tail -n 40` / `grep -n -C 5`) and avoid polling loops.
- Keep reports concise (zero echoed files) and cap speculative retries at 2 attempts without new evidence.
