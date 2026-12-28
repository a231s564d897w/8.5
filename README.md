# One UI 8.5 Quick Settings Grid

Focused Xposed/LSPosed module for One UI 8.5 (Android 16) SystemUI. It expands the portrait Quick Settings grid from 4 columns to a selectable 4–8 columns while keeping Samsung's native tile store, editor, add/remove, and persistence.

## What it does

- Portrait QS grid renderer and edit-focus grid use the selected column count (4–8).
- Samsung `GridStore` bounds and portrait reorder path are synchronized to the selected width/current row count.
- Portrait tile resize constraints/validation are extended up to the selected width.
- Default/fallback is 4 columns (stock behavior).

Samsung remains responsible for tile ordering, add/remove, edit transactions, persistence, and rollback. This module does not replace Samsung's editor/store.

## Scope

- Target: One UI 8.5 (Android 16) `com.android.systemui` (DEX-verified contracts).
- Xposed scope: `com.android.systemui` only.
- Portrait-only; landscape remains stock.
- Out of scope: dual shade, notification layout/blur, tablet picker/card widths, landscape grid editing, tile-box internal layout, tablet UI scaling.

## Install

1. Install the APK from the latest successful **Build Test APK (qs-fixes-2-staging)** workflow run on [`qs-fixes-2-staging`](https://github.com/a231s564d897w/8.5/actions/workflows/android-test-apk.yml).
2. Enable the module in LSPosed/Vector with scope **System UI** (`com.android.systemui`).
3. Open the app, select 4–8 columns, then tap **Restart System UI** (explicit confirmation; root is only used for that restart action).

CI builds are signed with the checked-in AOSP development test key (`ci/signing/`) for install/upgrade testing.

## Build

Requirements: JDK 17, Android SDK platform 36, Build Tools 36.0.0.

```bash
bash ./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease
```

See [docs/BUILDING.md](docs/BUILDING.md) and [docs/TESTING.md](docs/TESTING.md).

## Status

Portrait grid customization is implemented in source. End-to-end device behavior (resize, movement across columns, add/remove, persistence across editor exit/SystemUI restart) must be verified on-device per build; CI/host tests are not device proof. See [PROGRESS.md](PROGRESS.md).

## Privacy

No network permission. No notification content collection/transmission. Preferences stay on-device and are shared read-only with SystemUI via LSPosed/Vector `xposedsharedprefs`. See [PRIVACY.md](PRIVACY.md).

## License

GPL-3.0. See [LICENSE](LICENSE). Independent project, not affiliated with Samsung.

Based on [Tab Quick Panel](https://github.com/hyeok-yoo/oneui-tab-quickpanel) v0.2.1 (Copyright © 2026 Hyeok Yoo). Modified for One UI 8.5 since 2026-12-14.
