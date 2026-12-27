# Android build and CI

## Initial toolchain

Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Java 17, Gradle 8.9, compile/target SDK 35 and min SDK 26. Use `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` locally with Android SDK installed.

The initial repository does not bundle Gradle Wrapper binaries. CI pins Gradle 8.9 through `gradle/actions/setup-gradle`. Adding a fully verified wrapper (including `gradle-wrapper.jar` and distribution SHA verification) is a follow-up before broad outside contributions.

## GitHub Actions

`.github/workflows/android-ci.yml` runs on pushes to main, pull requests and manual dispatch. The first job runs unit/model tests, lint and assembles debug and release. The emulator job then executes instrumentation tests on Android API 34 against the Test variant.

Uploaded artifacts: Debug APK, JVM/model test report, instrumentation report. Debug APKs from `main` and pull requests share one key and growing version codes, so they update each other in place. Builds from forks are signed with a throwaway key.

To publish a release, run the workflow on `main` with **release** enabled. After all tests it creates a GitHub release with the signed APK. See [ADR 0004](adr/0004-build-variants-and-signing.md) for variants and keys.

On a developer machine, `gradle :app:assembleLocal` builds the Local variant. Install it with `adb install -r app/build/outputs/apk/local/app-local.apk`.

## Test tiers

1. PR gate: deterministic JVM unit and model behavior with fake clock/provider.
2. Emulator gate: Android share activity / URI grants, lifecycle and screen behavior.
3. Opt-in Nextcloud integration: synthetic folder fixture on a disposable cloud instance, no production originals.
4. Physical Samsung acceptance: share from Gallery, verify metadata availability and fallback behavior.

Never conflate successful compile with an executed emulator test. Report job status and precise commit SHA.

## Configured local preview updates

For the existing `at.cip.galleryshare.debug.pr14` installation only, follow [ADR 0002](adr/0002-local-preview.md). Use a trusted checkout, Java 17 on PATH, Gradle 8.9 (`GRADLE` may point to the executable), `ANDROID_HOME`, SDK build tools 35, `aapt2`, Python 3 and the local ADB workflow. With the verified localhost serial:

```sh
python -B -m unittest discover -s tools
python tools/update_preview.py --serial "$SERIAL"
```

Only the first enrollment of the configured code-1 preview uses `--initialize`. Keep `~/.local/share/gallery-share/preview` private and backed up securely, including the debug key and version counter. Never upload this state to CI. Failed builds may skip codes. Do not reset the counter. This path requires the existing encrypted preferences file and checks that the saved connection is readable after installation. The read-only instrumentation test replaces the running app process. Save edits before updating.

This preview remains only until its data is taken over by Release. `connectedDeviceTestAndroidTest` targets only the separate Test variant.
