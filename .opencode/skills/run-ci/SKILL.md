---
name: run-ci
description: Build and verify Gallery Share Android APKs and model/emulator tests in CI.
---
# Run CI

1. Confirm repo, target branch, PR and HEAD SHA before triggering or reporting tests.
2. CI: `.github/workflows/android-ci.yml`; local commands (Gradle 8.9): `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
3. The unit job executes deterministic model-based tests; emulator job **runs** instrumentation tests on API 34 (not merely compiles them).
4. Report build **branch, commit SHA, Android version, versionCode/versionName, jobs executed, skipped checks, and APK artifact**.
5. Never describe green compilation as a passing emulator test; require a completed workflow conclusion.
6. The artifact is the Debug variant. Releases are published only by a manual run on `main`, see docs/adr/0004-build-variants-and-signing.md. Never print or commit signing keys.
7. Keep CI tests fast. Use seeded/virtual time rather than multi-minute real delays.
8. If CI fails, inspect job logs and reproduce/fix before claiming success. Never merge autonomously.
