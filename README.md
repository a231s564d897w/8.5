# S10e Quick Settings Grid

A focused LSPosed / Vector module for the **Samsung Galaxy S10e (SM-G970F, Exynos)**. It expands the stock portrait Quick Settings grid from its default **4 columns** to a selectable **4, 5, 6, 7, or 8 columns**.

## Target device

The adaptation is developed for the project's Galaxy S10e running ApricityROM One UI 8.5 Beta v2.0 on Android 16. Its Samsung SystemUI DEX contracts were inspected directly. Compatibility with other S10e firmware, One UI builds, devices, and ROM ports is not established.

## What the module changes

- The portrait Quick Settings Compose grid renderer receives the selected column count.
- The edit-focus grid uses the same column count.
- Samsung's live GridStore bounds and portrait reorder path are synchronized to the selected width and current row count.
- Portrait tile resize constraints and span validation can extend horizontal spans beyond the stock four-column limit, up to the selected grid width.
- The default remains four columns. Missing or unreadable settings fall back to stock width.

**Samsung remains responsible for tile ordering, add/remove operations, edit transactions, persistence, and rejected-drop rollback.** The module does not create a separate tile store or replace Samsung's editor.

## Settings app

The module's phone settings screen uses a Material 3 theme with dynamic color where supported, light/dark appearance, a five-way 4–8 column selector, an animated grid preview, status and selection cards, and Material reset/restart actions. This reskin affects the **module settings app only**; it does not restyle Samsung SystemUI.

## Deliberately out of scope

This is not the original tablet adaptation. The module does not install hooks for dual shade, notification-card layout, two-column notifications, background blur, tablet picker/card widths, landscape grid editing, tile-box layout, or tablet UI scaling. Landscape Quick Settings is left to Samsung's stock implementation.

The Xposed scope is limited to `com.android.systemui`.

## Install

1. Download and install `app-release.apk` from the latest successful **Android Release APK** workflow run on [main](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml). The workflow artifact also contains the APK SHA-256 checksum.
2. In LSPosed or Vector, enable **S10e Quick Settings Grid** and ensure its scope contains **System UI** (`com.android.systemui`).
3. Open the app and select 4–8 columns.
4. Tap **Restart System UI** and confirm.

The restart button invokes root only after explicit confirmation. The hooks themselves do not request root.

## Signing note for CI builds

Every CI run creates a new temporary signing key, signs the APK, verifies the signature, then deletes the key from the runner. No private key is stored in Git or uploaded as an artifact. Because each run has a different signer, Android cannot install a later CI APK as an update over an earlier build. Uninstall the existing module app before installing an APK from another run; this also clears the app's local preferences, so select the desired width again and recheck its LSPosed / Vector scope.

## Build

Requirements: JDK 17, Android SDK platform 36, Build Tools 36.0.0, and network access for Gradle dependencies.

```bash
python3 scripts/check_scope.py
bash scripts/build-release.sh
```

The local script generates a temporary PKCS#12 signing key under the system temporary directory and deletes it when the build finishes. The CI workflow runs the same release build and uploads the APK and SHA-256 checksum for 14 days.

## Current validation

The December 14, 2026 Vector export shows the former portrait grid-size synchronization NPE no longer occurring in its newer SystemUI session. It records successful five-column GridStore synchronization and Samsung native drop/reorder activity. Resize gestures reached five-column target spans, but the export does not contain the module's “resize commit stored” diagnostic. Full resize persistence and all widths from 4 through 8 therefore remain to be verified on the S10e.

See [target-specific porting notes](PORTING_NOTES_8_5.md), [device test checklist](docs/TESTING.md), and [build instructions](docs/BUILDING.md).

## Privacy

The module has no network permission and does not collect or transmit notification content. Preferences remain on-device and are shared read-only with SystemUI through LSPosed / Vector's `xposedsharedprefs` mechanism. See [PRIVACY.md](PRIVACY.md).

## License

GPL-3.0. See [LICENSE](LICENSE). This is an independent project and is not affiliated with Samsung.
