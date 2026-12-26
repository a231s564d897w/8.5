# One UI 8.5 Quick Settings Grid

A focused LSPosed / Vector module for **One UI 8.5 (Android 16)**. It expands the stock portrait Quick Settings grid from its default **4 columns** to a selectable **4, 5, 6, 7, or 8 columns**.

## Target

Developed against One UI 8.5 (Android 16) SystemUI DEX contracts (`com.android.systemui`). Compatibility with other One UI versions, firmware builds, or devices is not established.

## What the module changes

- The portrait Quick Settings Compose grid renderer receives the selected column count.
- The edit-focus grid uses the same column count.
- Samsung's live `GridStore` bounds and portrait reorder path are synchronized to the selected width and current row count.
- Portrait tile resize constraints and span validation can extend horizontal spans beyond the stock four-column limit, up to the selected grid width.
- The default remains four columns. Missing or unreadable settings fall back to stock width.

**Samsung remains responsible for tile ordering, add/remove operations, edit transactions, persistence, and rejected-drop rollback.** The module does not create a separate tile store or replace Samsung's editor.

## Settings app

The module's settings screen uses a Material 3 theme with dynamic color where supported, light/dark appearance, a five-way 4–8 column selector, an animated grid preview, status and selection cards, and Material reset/restart actions. This reskin affects the **module settings app only**; it does not restyle Samsung SystemUI.

## Deliberately out of scope

This is not the original tablet adaptation. The module does not install hooks for dual shade, notification-card layout, two-column notifications, background blur, tablet picker/card widths, landscape grid editing, tile-box internal layout, or tablet UI scaling. Landscape Quick Settings is left to Samsung's stock implementation.

The Xposed scope is limited to `com.android.systemui`.

## Install

1. Download and install `app-release.apk` from the latest successful **Android Release APK** workflow run on [main](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml). The workflow artifact also contains the APK SHA-256 checksum.
2. In LSPosed or Vector, enable **One UI 8.5 Quick Settings Grid** and ensure its scope contains **System UI** (`com.android.systemui`).
3. Open the app and select 4–8 columns.
4. Tap **Restart System UI** and confirm.

The restart button invokes root only after explicit confirmation. The hooks themselves do not request root.

## Signing note for CI builds

CI and local release builds sign with the checked-in generic AOSP development `testkey` (`ci/signing/`) and verify its pinned Git blob IDs and certificate SHA-256 fingerprint. Because every build uses the same signing certificate, newer builds can update in place without uninstalling or losing module preferences. Note that the AOSP `testkey` is a publicly known development key, not a private production key.

## Build

Requirements: JDK 17, Android SDK platform 36, Build Tools 36.0.0, and network access for Gradle dependencies.

```bash
python3 scripts/check_scope.py
bash scripts/build-release.sh
```

See [docs/BUILDING.md](docs/BUILDING.md) for signing and verification details.

## Current status

Visually, the portrait Quick Settings grid columns can be customized from 4 to 8. End-to-end runtime functionality—including tile movement across columns, tile resizing, and durable layout persistence across editor exit and SystemUI restarts—remains **unverified** on-device.

See [technical porting notes](PORTING_NOTES_8_5.md), [device test checklist](docs/TESTING.md), and [build instructions](docs/BUILDING.md).

## Privacy

The module has no network permission and does not collect or transmit notification content. Preferences remain on-device and are shared read-only with SystemUI through LSPosed / Vector's `xposedsharedprefs` mechanism. See [PRIVACY.md](PRIVACY.md).

## License

GPL-3.0. See [LICENSE](LICENSE). This is an independent project and is not affiliated with Samsung.

Based on [Tab Quick Panel](https://github.com/hyeok-yoo/oneui-tab-quickpanel) v0.2.1, Copyright © 2026 Hyeok Yoo. Modified for One UI 8.5 since 2026-12-14.
