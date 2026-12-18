---
name: kotlin-unit-tests
description: Run the Fleet Commander Android pure-Kotlin unit tests on a plain JVM when the Android SDK/Gradle build is unavailable (offline or cloud sessions), with an honest list of what was NOT run. Use before reporting test results for android-native changes.
argument-hint: "[TestClassName ...]"
---

# Kotlin unit tests without the Android SDK

Use this when you changed Kotlin under `android-native/` and cannot run `gradle :app:testDebugUnitTest`
(no Android SDK, no network). It is a **partial** check: CI (`android-native-build.yml`) stays authoritative.

## Run

```bash
python3 "${CLAUDE_SKILL_DIR}/run_jvm_tests.py"                  # all runnable tests
python3 "${CLAUDE_SKILL_DIR}/run_jvm_tests.py" RideDecisionSnapshotTest   # specific classes
```

Compare against the base: run once on a clean checkout of `main` (`--repo /path/to/main-copy`)
and once on your branch; report both counts (e.g. `OK (254 tests)` -> `OK (256 tests)`).

## How to read the result

- Exit `0` and `RESULT: PASS` = every runnable test passed.
- Exit `2` = a compile error that is **not** explained by an excluded Android file. Fix it; never `--lenient` it away.
- Exit `1` = a test failed, no test ran, or tooling is missing.
- `NOT RUN (...)` lists the Android-dependent test classes that were skipped. Copy this list into the
  delivery report (item 7/8) and mark execution **PARTIAL**, not FIXED_AND_TESTED, for anything they cover.

## Rules

- Never claim a Compose screen was built or tested from this run: UI files import `androidx.*` and are excluded.
- Prove new tests can fail: break the logic temporarily and confirm the new test fails, then restore.
- Needs Java and a Gradle distribution (jars are read from its `lib/`); set `GRADLE_LIB` if it is not auto-found.
