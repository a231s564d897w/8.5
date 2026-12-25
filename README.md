# Quick Settings Grid

A focused LSPosed / Vector module for the portrait Quick Settings grid on compatible Samsung One UI 8.5 SystemUI builds.

## Scope

The target behavior is a selectable portrait grid width of 4–8 columns, with Samsung's native tile editor, resizing, available-tile page, add/remove behavior, movement, and persistence continuing to work.

The module is limited to the main System UI process, com.android.systemui. Landscape behavior and unrelated notification, blur, tablet, and shade features are outside scope.

## Current development state

The clean branch is being rebuilt from a minimal upstream base. The settings screen currently stores the selected column count; the focused SystemUI geometry, resize, native-editor, and persistence hooks are still under development. Do not treat the current development build as a working release.

See PROGRESS.md for the current phase and test results.

## Settings

The settings application intentionally contains only a portrait column selector and an explicitly confirmed System UI restart action. It does not implement a replacement tile editor or duplicate Samsung's tile store.

## Build

Requirements: JDK 17, Android SDK platform 36, Build Tools 36.0.0, and network access for Gradle dependencies.

    ./gradlew --no-daemon testDebugUnitTest assembleDebug

See docs/BUILDING.md for the build procedure and docs/TESTING.md for the regression matrix.

## Privacy

The module is designed to work offline. It does not require network permissions, collect notification content, or include analytics or telemetry. See PRIVACY.md.

## License

GPL-3.0. See LICENSE. This is an independent project and is not affiliated with Samsung.
