# S10e portrait Quick Settings device test procedure

## Test target

Samsung Galaxy S10e SM-G970F Exynos, ApricityROM One UI 8.5 Beta v2.0, Android 16, with the target SystemUI build used for the DEX inspection.

This module is scoped only to `com.android.systemui`. It changes the portrait Quick Settings grid and resize limits; Samsung still owns editing, tile ordering, persistence, and rollback.

## Obtain and install the test APK

1. Open the [Android Release APK workflow](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml) for this repository.
2. Select the latest successful run whose branch is `main` and whose commit is the one being tested.
3. Download its `tab-quick-panel-release-<commit>` artifact. Extract `app-release.apk` and `app-release.apk.sha256`; verify the APK checksum before installation.
4. If a previous build of this module is installed, uninstall `io.github.hyeokyoo.tabqp` before installing this run's APK. CI deliberately generates a new temporary signing certificate for each run, so a later APK cannot update-install over a differently signed build. Uninstalling clears this app's preferences.
5. Install `app-release.apk`, then enable **S10e Quick Settings Grid** in LSPosed or Vector and confirm its scope contains only `com.android.systemui`.
6. Open the module settings and confirm shared preferences are available. Reselect the desired width after a fresh install.
7. Start at the default four columns and note the existing tile arrangement.

## Check the Material settings screen

This checks the module app's visual controls; it does not prove any SystemUI hook works.

- Open the app in light and dark system appearance. Confirm the Material 3 theme and available dynamic colors render correctly.
- Confirm the status card reports whether LSPosed / Vector shared preferences are available.
- Confirm the animated preview and selected-width summary match the 4, 5, 6, 7, or 8 button selected.
- Change widths and confirm the preference is saved and the preview updates.
- Use **Reset to stock 4 columns** and confirm both the selected state and preview return to four.
- Tap **Restart System UI**, then cancel the confirmation dialog once to verify cancellation does not restart it. Only confirm an actual restart when ready to begin the grid tests.
- Check that content remains clear of the status/navigation bars and display cutout.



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

## Durable DataStore save confirmation

This module now distinguishes runtime normalization from a durable Samsung layout save. A log
showing that the in-memory panel list changed is **not** proof that the saved layout changed.

For a real edit, move at least one tile (and resize a supported item in a separate test), then
leave Samsung edit mode so `QuickSettingSceneViewModel.commitDataChanged` runs.

Check for this sequence:

1. `portrait layout save queued for DataStore: N item(s), C columns`
2. `portrait durable layout save confirmed by DataStore: C columns`

The first message records the runtime geometry snapshot passed into Samsung's save coordinator.
The second is emitted only after the matching persisted `GridTileData` geometry reaches
Samsung's DataStore collector and its Preferences edit completes successfully. The durable
column marker is written only at that second boundary.

The following messages are not durable-save confirmation:

- `portrait layout normalized in memory before edit snapshot`
- `portrait runtime layout normalized to ... durable marker waits for DataStore`
- `portrait layout save queued for DataStore`

If a save is queued but no confirmation appears, treat persistence as unverified. Check for
`portrait DataStore completion hook skipped`, `portrait persisted geometry comparison skipped`,
or `portrait layout signature extraction failed`. Do not infer success from a successful tile
drag, resize preview, or editor exit alone.

After confirmation, re-enter edit mode, close and reopen Quick Settings, and restart SystemUI.
The arrangement and committed spans must remain identical.

The durable marker now uses `tabqp_portrait_layout_columns_v3`. The prior v2 marker is
deliberately not trusted because older builds could advance it after an in-memory update without
waiting for Samsung's DataStore commit. The new marker starts from the stock four-column
coordinate baseline and advances only after matching saved geometry is acknowledged.

## Result recording

For each test run, record:

- Git commit SHA and CI run ID.
- APK SHA-256 checksum.
- Selected width.
- Operation tested (move, add/remove, resize, rollback, reopen, reboot).
- Expected result and observed result.
- Relevant Vector / LSPosed log excerpt.

Redact personal identifiers before sharing logs. Do not label the feature fully fixed until the grid, resize, and persistence tests pass on the S10e.
