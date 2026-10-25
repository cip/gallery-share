# Installing CI APK updates without losing configuration

The Android update mechanism requires the **same application ID, same signing certificate and a non-decreasing versionCode**. Gallery Share's CI debug APK uses `at.cip.galleryshare.debug`. A CI APK can update a previous CI APK signed with the **same persisted keystore** without deleting Android app data, including encrypted Nextcloud configuration.

## One-time repository secret setup

Generate a **dedicated CI debug keystore**, and keep the original file in secure backup outside the repository:

```sh
keytool -genkeypair -storetype PKCS12 -keystore gallery-share-ci-debug.p12 \
  -alias gallery-share-ci -keyalg RSA -keysize 3072 -validity 10000 \
  -storepass 'CHOOSE_A_STRONG_PASSWORD' -keypass 'CHOOSE_A_STRONG_PASSWORD' \
  -dname 'CN=Gallery Share CI Debug, O=Development'
base64 -w0 gallery-share-ci-debug.p12
```

On macOS, use `base64 < gallery-share-ci-debug.p12 | tr -d '\n'`.

Set these four **GitHub Actions repository secrets** (Settings → Secrets and variables → Actions):

- `CI_DEBUG_KEYSTORE_BASE64`: full base64 keystore content
- `CI_DEBUG_KEYSTORE_PASSWORD`: keystore password
- `CI_DEBUG_KEY_PASSWORD`: key password
- `CI_DEBUG_KEY_ALIAS`: `gallery-share-ci`

Never commit a signing keystore, passwords, or base64-encoded private key. The CI build fails deliberately if secrets are missing, rather than publishing an APK with a disposable signature.

## Update workflow

1. Download the latest debug APK artifact from the green main-branch Android CI run.
2. Install it *over* the earlier Gallery Share CI debug APK; do not uninstall and do not clear storage.
3. Confirm that configured Nextcloud details remain available, and the displayed version/build number advances.
4. Install a second CI build over the first and check persistence again on a Samsung device.

The CI `versionCode` is `100000 + github.run_number` and is passed to Gradle; `versionName` and the app settings screen expose the build version. Never reset GitHub Actions run-number history or rotate the signing key without planning an upgrade migration.

**One-time migration caveat:** APKs installed from previous CI runs may have been signed with GitHub's ephemeral debug keys. Android will reject a differently signed update. In that case one uninstall/reconfiguration is unavoidable, unless the original signing keystore is recoverable. The newly established persistent key prevents this from recurring. Local Android Studio debug APKs and eventual Play Store release APKs may use other signing keys/application IDs and are *not* interchangeable with CI debug installations.

Release/Play Store signing is a separate security milestone and must not reuse the CI debug key. Do not claim successful on-device upgrades until two successive signed APKs have been installed over each other and persistent settings verified.
