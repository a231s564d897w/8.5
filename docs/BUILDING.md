# Build the One UI 8.5 Quick Settings Grid release APK

## Requirements

- JDK 17.
- Android SDK platform 36.
- Android Build Tools 36.0.0 (or set `ANDROID_BUILD_TOOLS` to another compatible version).
- Python 3 for the project-scope check.
- `git` for checking the pinned signing identity.

## Build and sign locally

From the repository root:

```bash
python3 scripts/check_scope.py
bash scripts/build-release.sh
```

The script builds the Release variant, uses the same checked-in generic AOSP development `testkey` on every run, verifies both files against pinned AOSP Git blob IDs, signs the APK using Android `apksigner`, verifies the resulting certificate fingerprint, and writes:

`app/build/outputs/apk/release/app-release.apk`

No keystore, password, GitHub secret, or per-build key generation is required.

## Fixed signing identity and security trade-off

The module uses the generic Android Open Source Project `testkey` from:

`platform/build/target/product/security/testkey.pk8`

`platform/build/target/product/security/testkey.x509.pem`

The public development private-key file and certificate are checked in under `ci/signing/`; their Git blob IDs are pinned in the workflow and local script. The certificate SHA-256 fingerprint is:

`A4:0D:A8:0A:59:D1:70:CA:A9:50:CF:15:C1:8C:45:4D:47:A3:9B:26:98:9D:8B:64:0E:CD:74:5B:A7:1B:F5:DC`

This is a publicly known Android **development/test key**, not a private production release key. Anyone who obtains the public AOSP test-key pair can sign an APK with the same certificate. Use it only for this personal development module; do not use this identity for a production or publicly distributed app. The pinned hashes make builds fail if AOSP changes the key files unexpectedly.

Android requires an installed package update to be signed with the same signing identity as the installed package. Earlier CI releases used a different generated key per run, and those private keys were discarded. Moving from one of those older installs to this fixed AOSP identity requires one final uninstall/reinstall. After that migration, every later build uses the identical certificate and can update in place without uninstalling, clearing app data, or re-enabling LSPosed/Vector.

## CI build

The **Android Release APK** workflow runs on pushes to `main` and manual dispatch. It uses the same pinned AOSP test-key pair, verifies the key/certificate blob IDs and APK certificate fingerprint, and uploads the signed APK with its SHA-256 checksum. No GitHub Actions secrets are needed.
