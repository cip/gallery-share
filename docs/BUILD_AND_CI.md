# Android build and CI

## Initial toolchain

Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Java 17, Gradle 8.9, compile/target SDK 35 and min SDK 26. Use `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` locally with Android SDK installed.

The initial repository does not bundle Gradle Wrapper binaries. CI pins Gradle 8.9 through `gradle/actions/setup-gradle`. Adding a fully verified wrapper (including `gradle-wrapper.jar` and distribution SHA verification) is a follow-up before broad outside contributions.

## GitHub Actions

`.github/workflows/android-ci.yml` runs on pushes to main, pull requests and manual dispatch. The first job runs unit/model tests, lint and assembles a debug APK. The emulator job executes instrumentation tests on Android API 35 via android-emulator-runner, after the JVM job.

Uploaded artifacts: APK, JVM/model test report, instrumentation report. An artifact can be installed manually but is **debug and not stable-signed** across builds; it is not an in-place update promise. Stable CI signing and monotonically increasing versionCode across reruns (as used by Roadtrip Tunes) are planned before installable continuous test builds.

## Test tiers

1. PR gate: deterministic JVM unit and model behavior with fake clock/provider.
2. Emulator gate: Android share activity / URI grants, lifecycle and screen behavior.
3. Opt-in Nextcloud integration: synthetic folder fixture on a disposable cloud instance, no production originals.
4. Physical Samsung acceptance: share from Gallery, verify metadata availability and fallback behavior.

Never conflate successful compile with an executed emulator test. Report job status and precise commit SHA.

## Implementation note

This is an **Android shell and domain model only**. No live Nextcloud transport, upload, COPY, DELETE, authentication or public-link creation has been implemented. Do not treat model tests as proof of real-provider behavior.
