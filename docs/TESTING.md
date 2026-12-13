# S10e portrait Quick Settings device test procedure

## Test target

Samsung Galaxy S10e SM-G970F Exynos, ApricityROM One UI 8.5 Beta v2.0, Android 16, with the target SystemUI build used for the DEX inspection.

This module is scoped only to `com.android.systemui`. It changes the portrait Quick Settings grid and resize limits; Samsung still owns editing, tile ordering, persistence, and rollback.

## Before installing

1. Build/install the latest **release** artifact from the **main** workflow.
2. Enable S10e Quick Settings Grid in LSPosed or Vector and confirm only `com.android.systemui` is in scope.
3. Open the module settings and confirm shared preferences are available.
4. Start at the default four columns and note the existing tile arrangement.

CI signing keys are intentionally ephemeral. Every workflow run has a different signer, so remove the installed app before installing the next run's APK. This deletes the module preferences; enable the module/scope again and reselect the desired width.

## Test each grid width

Test **4, 5, 6, 7, and 8 columns separately**. For each setting:

1. Select the width in the module app and confirm the saved-width message.
2. Restart System UI from the module app.
3. Open Quick Settings and confirm the rendered portrait grid has the selected number of columns.
4. Enter Samsung's native edit mode.
5. Move tiles horizontally, vertically, across rows, and into the rightmost available column.
6. Add an available tile and remove a tile; confirm Samsung's native controls still work.
7. Exit edit mode, reopen it, and confirm the new arrangement remains.
8. Close and reopen Quick Settings.
9. Restart System UI and verify the arrangement and selected width remain.

At 4 columns, stock behavior should remain unchanged. At widths 5–8, tile geometry must remain inside the selected bounds without overlap or tiles disappearing.

## Resize tests

For each width where supported, test:

- Ordinary one-cell tiles.
- BarWithTile controls such as brightness / volume-related controls where the build exposes resize handles.
- Media Player.
- Multi-SIM, if present.

Observe the resize affordance, drag to the maximum supported width, release the handle, exit edit mode, re-enter edit mode, and confirm the final span persisted. Then close/reopen Quick Settings and restart System UI to verify it remains stored.

A resize target rectangle changing during a drag is not proof that Samsung committed the final span. The commit and persistence path must also be observed.

## Native rollback test

Attempt a drop that Samsung rejects (for example, a placement that violates the stock layout rules). Confirm Samsung restores the original layout and that the grid remains editable afterward. This module deliberately does not install a competing rollback hook.

## Landscape check

Landscape is out of scope. Confirm the module does not install portrait-grid hooks while SystemUI is in landscape, and that Samsung's stock landscape panel is not modified by this module.

## Vector / LSPosed diagnostics

Export a fresh module log after the functional tests. Verify:

- The module loads in the main `com.android.systemui` process.
- Both `PortraitGrid` and `PortraitResizeLimits` hooks install.
- No new `portrait reorder grid-size sync skipped: NullPointerException` messages appear.
- No TabQP-caused `NoSuchMethodError`, `NoSuchFieldError`, `ClassNotFoundException`, `VerifyError`, or `LinkageError` appears.
- No TabQP-caused `FATAL EXCEPTION` or unexpected SystemUI restart loop appears.
- Samsung's native reorder and resize commit messages correspond to the actions tested.
- The removed `Picker`, `PanelBlur`, and `TwoColumn` hook errors are absent because those classes are no longer part of the focused module.

Do not count unrelated Samsung service warnings as module failures unless the error is associated with a TabQP hook stack trace or the affected call path. An intentional SystemUI restart is not itself a crash.

## Current baseline from the December 14, 2026 export

The newer PID 31551 session no longer showed the old portrait grid-size synchronization NPE. Five-column GridStore synchronization and Samsung native tile drop/reorder activity appeared. Resize gestures reached five-column target spans, but no `portrait resize commit stored` diagnostic appeared. Therefore full resize commit/persistence and widths 6–8 remain unverified.

## Result recording

For each test run, record:

- Git commit SHA and CI run ID.
- APK SHA-256 checksum.
- Selected width.
- Operation tested (move, add/remove, resize, rollback, reopen, reboot).
- Expected result and observed result.
- Relevant Vector / LSPosed log excerpt.

Redact personal identifiers before sharing logs. Do not label the feature fully fixed until the grid, resize, and persistence tests pass on the S10e.
