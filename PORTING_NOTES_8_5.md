# S10e One UI 8.5 portrait Quick Settings adaptation

## Target

- Device: Samsung Galaxy S10e, SM-G970F, Exynos 9820 (`beyond0lte`).
- ROM: ApricityROM One UI 8.5 Beta v2.0 port.
- OS: Android 16.
- Target process and Xposed scope: `com.android.systemui`.
- Compatibility is tied to the supplied target SystemUI build. Spoofed donor-device product properties are not used as the compatibility gate.

## Only supported objective

Expand the **portrait Quick Settings grid** from Samsung's stock four columns to a selectable width of 4–8 columns. Keep the renderer, edit-focus grid, GridStore bounds, reorder dimensions, and resize validation consistent.

Samsung remains the owner of the native tile list, edit/commit path, add/remove behavior, persistence, and rejected-drop rollback.

## Verified target DEX contracts

The supplied SystemUI DEX contains these required members:

- `SpannableGridKt.SpannableGrid-I6XV8Ug(...)`: argument index 5 (zero-based) is the column count; index 6 is row count.
- `GridCellFocusState.<init>(int, int)`: first argument is the focus-grid width.
- `QuickSettingSceneViewModel.$$delegate_1`: type is `GridStoreImpl`.
- `QuickSettingSceneViewModel.$$delegate_2`: type is `PanelItemStoreImpl`.
- `GridStoreImpl._currentGridSize`: state flow used for live grid size; `panelItemStore` and `checkInBound(IntRect, String)` also exist.
- `QuickSettingTileGridKt$$ExternalSyntheticLambda4`: field `f$0` is `QuickSettingSceneViewModel` and `invoke(Object)` exists.
- `ReorderViewModelImpl.reorderTiles(ReorderReason, int, int, List, RectTile, IntRect, IntRect)`: static method (DEX access flags `0x9`), returns `Map`.
- `QuickPanelViewModelImpl`: `gridStore`, `panelItemStore`, `commitAddTile-3UiIcl8(...)`.
- `QuickSettingSceneViewModel.commitDrop-YkQ65w8(...)`, `commitDropOnItem(...)`, and `commitResizeTiles()`.
- `SpanSizeConstraints`: packed `min` / `max` longs and the `(long, long, DefaultConstructorMarker)` constructor.
- `GridTileItem.resizeConstraints(int)` and `validateTileSpanSize-2NWLvuI(int, long, long, long)`; BarWithTile and MediaPlayer override them.
- `MultiSimPreferredBar.defaultSpanSize` and `getDefaultSpanSize-YbymL2g()`.

These establish that the hook names and signatures correspond to the supplied DEX. They do not guarantee every UI interaction commits and persists correctly.

## Corrected portrait-grid defects

1. The GridStore delegate field is `$$delegate_1` (two dollar signs), not `$delegate_1`.
2. `ReorderViewModelImpl.reorderTiles` is static. Its `thisObject` is null; the GridStore must be captured from the scene view model / Compose publisher instead.
3. Width and height are synchronized together. The selected columns and live row count are written to `_currentGridSize` and read back. On failure, the source reorder arguments are left unchanged.
4. The current reorder row count is used rather than a stale cached value.
5. Null and failed state accesses are guarded and logged.
6. A separate rollback hook was removed; Samsung's native rollback remains authoritative.

## December 14, 2026 Vector runtime evidence

The uploaded export contains an older SystemUI session and a newer session.

### Older session

The older session recorded 96 portrait grid-size synchronization NPE messages while using the earlier hook path.

### Newer session (PID 31551)

- The former portrait grid-size synchronization NPE did not recur in this session.
- The selected five-column width reached `SpannableGrid` and `GridCellFocusState`.
- `GridStoreImpl` bounds synchronized from 4x9 to 5x9; live geometry synchronization reported five columns and nine rows.
- Samsung `commitDrop` / `commitDropOnItem` activity was observed for native tile moves, including Multi-SIM.
- Portrait resize gestures reported target spans reaching five columns.
- No `portrait resize commit stored` message was present in this capture. Resize commit/persistence is therefore still unverified.
- The older inherited hooks also emitted:
  - `Picker`: `NoSuchMethodError` for `SecQSPanelResourceLargePicker#getNotificationSidePadding(Context)`.
  - `PanelBlur`: `NoSuchMethodError` for `SecQSNewBlurView#getSemBlurInfoBuilder()`.
  - `TwoColumn`: the same missing `getNotificationSidePadding(Context)` member.
- No TabQP `NoSuchFieldError`, `ClassNotFoundException`, `VerifyError`, `LinkageError`, or `FATAL EXCEPTION` was found in the reviewed newer session.

Those missing-method hooks were tablet/dual-shade/notification features outside the requested S10e grid function. They were removed from `MainHook`, and their Java source files have been deleted. A new release build is required to confirm they are absent from the new APK.

Unrelated Samsung/Android log messages are not attributed to this module unless their tag or stack trace points into TabQP.

## Focused source layout

The intended Java source set is limited to:

- `MainHook`: load only into the main SystemUI process and install the two portrait-grid hooks.
- `PortraitGrid`: renderer, edit focus, live GridStore geometry, reorder, layout normalization, and resize-commit diagnostics.
- `PortraitResizeLimits`: portrait horizontal resize constraints, span validator, and Multi-SIM span handling.
- `GridColumns`: shared 4–8 bounds and default.
- `Prefs`: read-only `xposedsharedprefs` bridge.
- `SettingsActivity`: AppCompat-based Material 3 settings UI with dynamic color, light/dark theme, 4–8 selector, animated grid preview, reset, and explicit SystemUI restart. This is the module app UI, not a SystemUI reskin.
- `SafeMode`: skip hooks after a suspected SystemUI restart loop.
- `Stock` / `Util`: minimal target class constants and diagnostics.

No tablet picker, dual-shade, notification-layout, blur, landscape-editing, tile-box, or tablet-scaling Java classes should remain in the source set or be installed by `MainHook`.

## Validation still required on the S10e

1. Test 4, 5, 6, 7, and 8 portrait columns independently.
2. Move tiles across rows and into the rightmost columns; test tile add/remove.
3. Resize standard tiles, BarWithTile controls, MediaPlayer, and Multi-SIM where present.
4. Verify the resize commit path actually stores the final span.
5. Exit and reopen the editor; reopen Quick Settings; restart SystemUI and verify geometry persists.
6. Exercise an invalid drop and confirm Samsung's own rollback restores the prior layout.
7. Confirm landscape remains stock and is not modified by this module.
8. Export a new Vector log; check that the old grid NPE and removed missing-method errors are absent.

Do not describe resize or persistence as fixed until the on-device checks pass.


## Repository authority and continuity

- Canonical repository: `a231s564d897w/8.5`.
- Canonical branch: `main`. The checked source baseline before the settings reskin was commit `ca709bd5acff9fcd107fa54d1cdba262d9120c33`.
- This file, `PORTING_NOTES_8_5.md`, is the repository's **single technical continuity record**. The live `main` tree contains no duplicate `Tab_Quick_Panel_Fork_Context*.md` files. Do not recreate duplicate dated context files in the repository.
- `README.md` / `README.ko.md` are user-facing summaries. `docs/BUILDING.md` and `docs/TESTING.md` are task procedures, not competing technical histories.
- Treat the current GitHub `main` tree and its commit history as the implementation source of truth. Do not import stale code or requirements from other repositories, old ZIPs, local working snapshots, or assistant-generated history files. Uploaded material may be used only for a specifically requested change (such as the settings UI reskin), and that change must be merged into the current `main` implementation rather than replacing it.

## Material 3 settings UI update

- The supplied `8.5-main.zip` contributes only the settings-app presentation: `AppCompatActivity`, Material 3 components, dynamic color, DayNight theme, inset-aware scrolling, the 4–8-column Material toggle group, animated grid preview, selected-width summary, Material dialogs, and snackbars.
- The UI uses the existing preference key and keeps the existing settings behavior: read the selected width, save it, reset to stock four columns, and request SystemUI restart only after confirmation.
- `GridPreviewView` is visual-only and does not hook or modify SystemUI.
- The Material screen is isolated to the module's settings app. The SystemUI hook entry point and portrait-grid implementation from `main` are retained.
- The app's AndroidX flag is enabled and the app version is advanced to `0.5.0-s10e` / versionCode `17`.
- CI creates an ephemeral signing key per run. A new CI APK cannot update-install over a differently signed existing copy; uninstall the existing module app before installing a later run's APK. This clears its app preferences, so reselect the width and check the module scope after installation.

## Current test boundary

The UI reskin is a source change until the `main` Release workflow completes and produces an APK. A green CI build verifies compilation, unit tests, configured release checks, signature, manifest, and required DEX classes. It does **not** verify the settings screen on the S10e or prove portrait grid, drag/drop, resize, or persistence behavior. Device verification remains pending until the APK is installed and the procedure in `docs/TESTING.md` is completed.


## December 14, 2026 — Material settings Release build and test handoff

### Canonical GitHub state

- Repository: `a231s564d897w/8.5`.
- Branch: `main`.
- Code commit used for the built test APK: `ed02fa5acbe36a54d89a54ec2aa0473b8bf297b4`.
- Commit message: `fix: use exported Material theme color in grid preview`.
- The recursive `main` tree contains exactly one technical continuity/porting record: this file, `PORTING_NOTES_8_5.md`. No `Tab_Quick_Panel_Fork_Context*.md` files or other duplicate continuity records were present to delete. README files are user-facing documentation; `docs/BUILDING.md` and `docs/TESTING.md` are procedures, not competing histories.
- Use this repository's live `main` tree and commit history as the sole code authority. Do not revive the old `oqptwx-eng/out` repository reference or superseded local snapshots.

### Successful CI build

- Workflow: **Android Release APK**, run **#71**.
- Run URL: https://github.com/a231s564d897w/8.5/actions/runs/49187688254
- Result: **success**.
- Commit tested: `ed02fa5acbe36a54d89a54ec2aa0473b8bf297b4`.
- Version: `0.5.0-s10e`, versionCode `17`.
- Application ID: `io.github.hyeokyoo.tabqp`; minimum SDK: `34`.
- Passed: S10e scope check; JDK 17 and Android SDK 36 setup; `clean testReleaseUnitTest assembleRelease`; APK signature verification against the one-run temporary signing key; manifest/Xposed metadata checks; entry-point check; required DEX class checks including `GridPreviewView`; artifact upload.
- Artifact ID: `16707211726`; artifact name: `tab-quick-panel-release-ed02fa5acbe36a54d89a54ec2aa0473b8bf297b4`; CI artifact ZIP digest: `c03b7702f05c72f95a4ac88b82d5d0513a8da278397379ef4cf5a8a63879a259`.
- Extracted APK SHA-256: `2831a61d8a7ba87d34e12e90cf25b2a25e75f5eeddd7660863b7dc9426a347d6`. The retrieved APK was checked against the checksum file from the CI artifact and matched.
- The artifact expires 2026-12-28. A fresh CI signing key is generated for every run. To install a later run's APK, uninstall the existing `io.github.hyeokyoo.tabqp` package first; its local preferences are cleared. Re-enable the module/scope and select the column width again.

### CI failures corrected during this integration

- Run #69 stopped at `scripts/check_scope.py`: it still allowed only the old Java source set and required version `0.4.0-s10e`. The new visual-only `GridPreviewView.java` and `0.5.0-s10e` version were added to the guard; AndroidX, Material dependency, and layout checks were added.
- Run #70 passed the scope guard and reached Java compilation, then failed because Material 1.13.0 does not export `com.google.android.material.R.attr.colorPrimary`. `GridPreviewView` now requests the exported `colorSecondaryContainer` role.
- Run #71 passed the complete configured build and artifact verification sequence.

### Device verification boundary

The successful CI run proves that this Release APK compiled, passed unit tests and configured structural/signature checks, and was uploaded. It does **not** prove that the settings app was visually exercised on the S10e or that Samsung's Quick Settings grid, resize gestures, commit/persistence, or layout recovery work on-device.

The first downloaded test APK from run #71 had checksum `2831a61d8a7ba87d34e12e90cf25b2a25e75f5eeddd7660863b7dc9426a347d6`. The latest handed-off APK is from run #72; its checksum and artifact identity are recorded below. Follow `docs/TESTING.md` for the install procedure and device checks. Do not mark resize persistence or full 4–8-column behavior complete until Vector/LSPosed logs and actual S10e interaction results confirm them.


### Additional build from the updated Main head (run #72)

After this record was consolidated, the docs-only Main commit `49c58d00174ec0858af83688ae4e08590dd0db4c` was also built successfully:

- Workflow run: https://github.com/a231s564d897w/8.5/actions/runs/49188064405
- Run: **#72**, result **success**.
- Artifact ID: `16706916742`; artifact name: `tab-quick-panel-release-49c58d00174ec0858af83688ae4e08590dd0db4c`.
- Artifact ZIP digest: `8751a60846d81aa16b84e99552981cb2bbbded50de7da2200bd79bc752d11a1b`.
- APK SHA-256: `9ec61d582f16dc367b2039b58a6c8ada4fc2815bf7e3a59bb978b41f4ddf5095`.
- This is the APK handed to the user for testing. It was extracted from the run #72 artifact and its SHA-256 was compared locally with the embedded CI checksum.
- The only source difference between code commit `ed02fa5...` and docs-only commit `49c58d0...` was the continuity record update. Both successful runs tested the same application source and passed the full workflow.


## December 14, 2026 — nested QS panel state-flow persistence fix

### Root cause confirmed from the supplied SystemUI DEX

The previous portrait normalization and resize diagnostics incorrectly assumed that one call to
`PanelItemStoreImpl._qsPanelItems.getValue()` returned the selected `List<QSPanelItem>`.
The target DEX establishes a nested state structure:

- `PanelItemStoreImpl._qsPanelItems` is an outer `StateFlowImpl`.
- Its value is the inner `MutableStateFlow<List<QSPanelItem>>` for the selected panel.
- `PanelItemStoreImpl.updateQsPanelItems(List)` reads that outer value and writes the list to
  the inner flow.
- The public `qsPanelItems` property is a derived/flattened flow used by Samsung's edit and
  resize commit paths. `EditModeViewModelImpl.updatePreviousPanelItemsWhenEdit()` obtains its
  edit snapshot from that flattened list. `QuickSettingSceneViewModel.commitResizeTiles()`
  reads that list, applies the resize result, then calls the native
  `PanelItemStoreImpl.updateQsPanelItems(List)` method.

The old module code read only the outer flow, treated the returned inner flow as a List, and
therefore threw `QS panel state is not a list`. That prevented pre-edit normalization and
post-update verification, so the sidecar coordinate marker was not advanced.

### Implementation committed

- Commit: `645fbc5c3d9dc38f7748f70e0737f37517ee24b9`.
- Source: `app/src/main/java/io/github/hyeokyoo/tabqp/PortraitGrid.java`.
- Added `readCurrentPanelItems(Object)`, which reads the outer flow, then the selected inner
  flow, and validates that its value is a List.
- Replaced the incorrect one-level state reads in:
  1. pre-edit portrait layout normalization;
  2. post-`updateQsPanelItems` layout verification and marker advancement;
  3. resize-commit geometry diagnostics.
- Samsung's native `updateQsPanelItems(List)` remains the writer. The module does not replace
  Samsung's edit, snapshot, drag/drop, resize, or commit implementation.

### Release verification

- Workflow: **Android Release APK**, run **#74**.
- URL: https://github.com/a231s564d897w/8.5/actions/runs/49191259298
- Result: **success** for S10e scope guard, JDK/SDK setup, `clean testReleaseUnitTest assembleRelease`,
  APK signature and certificate verification, manifest/Xposed checks, required DEX checks,
  and artifact upload.
- Artifact ID: `16708258707`; ZIP digest:
  `225c9e2531dcfc5d8837300507bba4acd4faa443527d202f784caf27dddd6ead`.
- APK SHA-256 (verified against the artifact's embedded checksum):
  `4cb56de5a5317a6c3028c32321d35083d82f5b306fb642e91627cc8aa4289c6b`.
- Version remains `0.5.0-s10e`, versionCode `17`, application ID
  `io.github.hyeokyoo.tabqp`.
- CI uses a fresh ephemeral signing key for each run. This APK cannot update-install over an APK
  signed by a different run; uninstall the existing module app first, then reinstall, re-enable
  the SystemUI scope, and reselect the preferred width. Uninstalling clears module app preferences.

### Verification boundary / current state

- **Implemented:** corrected nested state-flow reads in all three affected paths.
- **Build-verified:** Release workflow #74 succeeded and its downloaded APK checksum matched.
- **Not device-verified:** persistence after editing, resizing, leaving/reopening edit mode, reopening
  Quick Settings, and restarting SystemUI still require an S10e runtime test.
- Keep the issue **PENDING DEVICE VERIFICATION**; do not mark end-to-end QS persistence complete
  until the normalized layout and resize spans survive those native commit/reopen checks and the
  Vector/LSPosed log no longer reports the old `QS panel state is not a list` failure.
