# Build the S10e Quick Settings Grid release APK

## Requirements

- JDK 17.
- Android SDK platform 36.
- Android Build Tools 36.0.0 (or set `ANDROID_BUILD_TOOLS` to another installed compatible version).
- Network access the first time Gradle downloads its wrapper and Android dependencies.
- Python 3 for the project-scope check.

## Recommended local build

From the repository root:

```bash
python3 scripts/check_scope.py
bash scripts/build-release.sh
```

The script creates a random PKCS#12 signing key in a private temporary directory, uses it only for `assembleRelease`, verifies the resulting APK signature and checks that its certificate SHA-256 matches the generated temporary key, prints the APK SHA-256 checksum, and deletes the temporary key on exit. The APK remains at:

`app/build/outputs/apk/release/app-release.apk`

The key is not retained, cached, committed, or copied next to the APK.

Set `ANDROID_HOME` or `ANDROID_SDK_ROOT` to the SDK directory if your environment does not already define one.

## CI build

The `Android Release APK` workflow runs on pushes to `main` and can be manually started from the GitHub Actions tab. It:

1. Checks that the source set and hook entry point are S10e-grid-only.
2. Uses JDK 17 and Android SDK 36.
3. Runs `clean testReleaseUnitTest assembleRelease`.
4. Creates a new temporary PKCS#12 signing key for that run.
5. Verifies the APK signature and checks the application ID, minimum SDK, non-debuggable release manifest, Xposed metadata, Xposed entry point, and required DEX classes.
6. Uploads the release APK and SHA-256 checksum as a 14-day artifact.

No signing key or password is saved as a repository secret or artifact.

## Signing identity and installing

A new certificate is generated for every build. Android does not allow a different certificate to update the installed package. Before installing an APK from another workflow run, uninstall the existing `io.github.hyeokyoo.tabqp` app. This clears its local preferences. After installation, re-enable the module and `com.android.systemui` scope in LSPosed / Vector and reselect the column width.

A debug APK and release APK use the same application ID and cannot normally be installed side-by-side. They can replace one another only when their signing certificates match. This project intentionally does not keep a stable private key.

## Variants

Only the **release** variant is used for the supported test deliverable. Release minification is disabled so reflective Xposed hook class names are not obfuscated.
