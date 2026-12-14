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


## December 14, 2026 — durable portrait layout save tracking

### What the previous implementation failed to distinguish

The fix at `645fbc5` corrected the nested StateFlow read, but the following implementation still
advanced the module's column-width sidecar after verifying only Samsung's in-memory selected
`List<QSPanelItem>`. That is not durable persistence. Samsung's `updateQsPanelItems(List)`
updates the selected inner StateFlow; durable storage occurs later through
`SaveEventCoordinatorImpl.saveTiles`, conversion to `GridTileData`, and the
`PreferenceDataSourceImpl` Preferences DataStore collector.

### Implemented source changes

- Main implementation: `app/src/main/java/io/github/hyeokyoo/tabqp/PortraitGrid.java`.
- Persistence hook installation is required by `PortraitGrid.install()`; failure aborts the
  combined grid feature before resize-limit hooks are installed.
- `SaveEventCoordinatorImpl.saveTiles(ScreenType, List<QSPanelItem>, ContinuationImpl)` captures
  the portrait runtime geometry submitted to Samsung's save coordinator.
- `PreferenceDataSourceImpl$syncWithDataStore$3.emit(Pair, Continuation)` observes the matching
  portrait `List<GridTileData>`. Its continuation is wrapped so a suspended DataStore edit is
  acknowledged only after successful coroutine completion; a non-suspending completion is
  handled on method return.
- Runtime `QSPanelItem` geometry (`spanOffset`, `spanWidth`, `spanHeight`) is matched against
  the persisted `GridTileData` geometry (`spanX`, `spanY`, `spanWidth`, `spanHeight`). The
  order-independent signature preserves duplicate rectangles and rejects invalid horizontal
  bounds. A mismatch, failed edit, or missing confirmation does not advance the marker.
- Pending acknowledgements are bounded to 16 entries with a 120-second expiry. The marker is
  committed only after matching persisted geometry is acknowledged by the DataStore edit.
- `runtimeLayoutColumns` is separate from the durable sidecar. Normalization may update the
  runtime coordinate frame, but logs explicitly state that the durable marker is still waiting.
- The sidecar is now `tabqp_portrait_layout_columns_v3`. It deliberately ignores v2, because
  earlier builds could write v2 after an in-memory update without waiting for Samsung's DataStore
  operation. The first v3 run therefore assumes the stock four-column baseline; existing
  coordinates already extending beyond that baseline are preserved by the normalizer's
  expanded-coordinate handling.
- `GridColumns.geometrySignature` is a pure helper covered by unit tests for order independence,
  invalid/out-of-bounds geometry, geometry changes, and empty layouts.
- `MainHook` installs `PortraitGrid` and `PortraitResizeLimits` in one guarded operation. If
  the required grid/persistence contract cannot be installed, resize limits are not left active
  by themselves.
- The Release scope checker now guards the DataStore hook, v3 marker, atomic installation, and
  the geometry regression tests so these core persistence requirements cannot silently disappear.

### Samsung native save boundary confirmed in the supplied SystemUI DEX

`QuickSettingSceneViewModel.commitDataChanged` invokes `SaveEventCoordinatorImpl.saveTiles`
for the grid-data subset, then performs Samsung's separate dynamic-tile position handling.
The DataStore flow emits a `Pair<ScreenType, List<GridTileData>>` for the per-screen list; its
collector calls `PreferencesKt.edit`. The module matches that saved geometry and waits for the
edit coroutine to finish successfully. Dynamic entries handled outside `saveTiles` are not
mistaken for `GridTileData` records in the geometry signature.

### Release verification

- Version: `0.5.1-s10e`, versionCode `18`, application ID
  `io.github.hyeokyoo.tabqp`.
- Source commit built: `4ffe6f42ce882b204c723fe2c72cb540c40019da`.
- Android Release APK workflow run **#84**:
  https://github.com/a231s564d897w/8.5/actions/runs/49200234579
- Result: **success**. The S10e scope guard, `clean testReleaseUnitTest assembleRelease`, APK
  signature/certificate validation, manifest/Xposed checks, required DEX checks, and artifact
  upload all completed.
- Artifact ID: `16712401154`.
- Artifact ZIP digest:
  `036661e1773852d74639b80f27aa41a7569693db4171424328a62042880e71ae`.
- APK SHA-256, checked against the checksum embedded in the downloaded artifact:
  `2236cfb9631a32fb259b9005a6b1154782de11a19e8e4337524c3ff2d794485a`.
- Artifact name:
  `tab-quick-panel-release-4ffe6f42ce882b204c723fe2c72cb540c40019da`.
- CI generates a new ephemeral signing certificate on every run. Uninstall the previous
  `io.github.hyeokyoo.tabqp` package before installing this APK; reinstalling also clears the
  module app's preferences, so re-enable its SystemUI scope and reselect the desired width.

### Device verification boundary

- **Implemented:** nested selected-state read; separation of runtime and durable column markers;
  matching of runtime and persisted geometry; acknowledgement only after successful DataStore edit;
  marker version rollover; guarded hook installation; geometry regression tests and CI scope guards.
- **Build-verified:** Release run #84 succeeded and the downloaded APK checksum matched its
  embedded checksum.
- **Not device-verified:** no S10e runtime test has yet demonstrated that the queue and confirmation
  messages occur for an actual edit, or that tile moves and resized spans survive editor exit,
  reopen, Quick Settings reopen, and SystemUI restart.
- Expected diagnostics:
  - `portrait layout save queued for DataStore: ...`
  - `portrait durable layout save confirmed by DataStore: ...`
- An in-memory normalization or queued-save message alone is not durable-save proof. Keep this
  task **PENDING DEVICE VERIFICATION** until the saved layout survives the complete device test
  procedure in `docs/TESTING.md`.


## December 14, 2026 — correction after the latest Vector regression report

### Latest device evidence

The Vector export `Vector-logs-release-20261214-121950.zip` shows the module and SystemUI scope enabled. It records the renderer/edit-focus width set to five columns, but Samsung's QuickSettingTileGrid publisher repeatedly supplied a four-column IntSize; the module then widened GridStore from 4 to 5 after that write. The repeated 4→5 messages show that the previous implementation was fighting the native publisher rather than changing the value before Samsung stored it.

The same capture recorded `MultiSimPreferredBar=5` in resize-commit diagnostics and a constructor default span of 5x1. It did **not** record an invocation of the Multi-SIM resize-affordance hook. Installing a hook and changing a model span therefore did not prove that Samsung displayed a resize handle or exposed a usable range.

The previous "durable layout save confirmed by DataStore" message was also overstated. It was driven by `PreferenceDataSourceImpl$syncWithDataStore$3.emit`, a collector that receives DataStore emissions; it was not attached to the matching `saveGridTiles` call itself. A collector emission could match stale or reloaded geometry and was not a valid write-completion boundary.

### Source corrections in this revision

- `PortraitGrid` now hooks the actual `PreferenceDataSourceImpl.saveGridTiles(..., Continuation)` writer, matches its GridTileData geometry against the runtime snapshot queued by `SaveEventCoordinatorImpl.saveTiles`, and advances the sidecar only after that save method returns successfully or its coroutine resumes successfully.
- The collector-based acknowledgement hook was removed. Its old log wording is removed so it cannot be mistaken for proof.
- The QuickSettingTileGrid callback is now corrected in `beforeHookedMethod`: the selected width is written into the IntSize argument **before** Samsung's GridStore publisher runs. The after-hook remains only for live-store capture/verification.
- `PortraitResizeLimits` now includes Multi-SIM in concrete resize-constraint and span-validator discovery. Its `isResizeEnabled` hook scans the concrete class and its superclass declarations instead of relying on a single base declaration. Runtime logs distinguish hook installation from an actual Multi-SIM affordance call and its constraint/validator execution.
- Version advanced to `0.5.2-s10e`, versionCode 19.
- The build workflow and local build script no longer generate signing keys. CI uses an existing keystore supplied through the four `TABQP_KEYSTORE_*` GitHub secrets; when absent, it runs unit/Release assembly checks and uploads an explicitly unsigned artifact. The local signed-build script requires an existing key path and credentials.
- Older CI artifacts used a different generated signing certificate on every run; their private keys were deleted. One signer migration from the currently installed older artifact is unavoidable. After a release signed with the persistent existing key is installed, subsequent APKs signed with that same key can update in place without repeated uninstall/reinstall cycles.

### Verification boundary

- The source changes are committed as one revision after the scope guard and build checks are updated.
- CI can verify source scope, unit tests, Release assembly, and APK structure. An unsigned artifact is **not installable** and is not a device test.
- No S10e runtime verification has yet been performed for the new before-publisher correction, the actual `saveGridTiles` completion hook, Multi-SIM resize affordance, or persisted 5–8-column geometry.
- Keep portrait grid persistence and Multi-SIM resizing **OPEN / PENDING DEVICE VERIFICATION**. Do not claim fixed from logs showing only a 5-column renderer, an in-memory span, or a successful build.

## December 14, 2026 — source correction from Vector export 12:19:19

This section supersedes the earlier December 14 note above where it described the DataStore collector acknowledgement as invalid and proposed hooking PreferenceDataSourceImpl.saveGridTiles directly. Inspection of the full Vector log shows that the existing collector hook completes immediately after Samsung's PreferenceDataSource: --- saveInDataStore PORTRAIT write. The SystemUI DEX shows the collector body invokes PreferencesKt.edit; its resumed continuation is the correct success boundary for the actual DataStore edit. The collector hook remains. The regular-grid write in this capture is confirmed, but a later process restart/reload was not captured, so full reload persistence remains unverified.

### What the Vector log actually proves

From Vector-logs-release-20261214-121950.zip:

- At 12:19:41.650, Samsung's PreferenceDataSource preprocessor produced a portrait output containing QuickTileBox(spanWidth=4), MediaPlayer(spanWidth=5), BrightBarWithTile(spanWidth=5), VolumeBarWithTile(spanWidth=5), and MultiSIMPreferred(spanWidth=4).
- The load input identifies MULTISIM_PREFERRED_BAR in dynamicPositionStatusList. The dynamic Multi-SIM item is not part of the ordinary gridTiles_PORTRAIT save list.
- At 12:19:42.067, Samsung logged saveInDataStore PORTRAIT with the three regular saved items (Media Player, Brightness, Volume) all at spanWidth=5. The module's collector-completion log followed at 12:19:42.074. The ordinary grid-data write happened; that list did not include the Quick Tile Box or dynamic Multi-SIM item.
- Repeated GridStore bounds synchronized 4xN -> 5xN messages show the module was widening GridStore only after Samsung's GridStore size publisher had already published four columns.
- Multi-SIM constructor/default-span hooks and resize diagnostics ran, but the preprocessor later rebuilt MultiSIMPreferred at four columns. The constructor default alone did not survive that dynamic-tile rebuild.

### Defects addressed in source revision 0.5.2-s10e

- The QuickSettingTileGrid size lambda is now hooked before Samsung's write. When its IntSize input carries four columns while the module setting is 5–8, the argument is replaced before the publisher stores it. The after-hook remains for GridStore capture.
- The old Quick Tile Box scaling condition checked item.source.getClass(), but item.source is a QSPanelItem wrapper, not the underlying QuickTileBox. It could never match. The scaler now checks QSPanelItem.gridTileItem.
- The ordinary updateQsPanelItems and pre-edit normalization paths now reapply special panel spans even when the runtime coordinate-width marker already matches: Quick Tile Box is kept at the selected outer panel width; Multi-SIM uses its saved dynamic width.
- Multi-SIM is stored separately in the SystemUI files directory as tabqp_multisim_span_width_v1 because Samsung reconstructs it through its dynamic-tile path rather than the ordinary gridTiles_PORTRAIT list. The span sidecar stores the selected grid width and the user's Multi-SIM span; the width scales proportionally if the selected grid width changes.
- The Multi-SIM span record is updated only when commitResizeTiles() changes that item's span. The same stored value is used by the Multi-SIM default-span getter and constructor, and is reapplied when Samsung republishes the panel list.
- PortraitResizeLimits includes Multi-SIM in its constraint/validator hook discovery and hooks isResizeEnabled() declarations across the concrete class/superclass hierarchy. Its resize range lowers a locked native minimum to three columns (the Multi-SIM bar presents voice/SMS/data actions) and its validator now accepts both width increases and decreases for Multi-SIM. Other tile validation is unchanged. Runtime diagnostics distinguish hook installation from actual method invocation.
- The previous nested selected-StateFlow reader and the real DataStore PreferencesKt.edit completion acknowledgement are retained. The collector acknowledgement was not removed or replaced with a speculative saveGridTiles return hook.

### Signing/update continuity

- Version: 0.5.2-s10e, versionCode 19.
- The workflow and local build script no longer generate signing keys or per-run signing identities.
- CI signs only when the already-existing keystore is supplied through TABQP_KEYSTORE_BASE64, TABQP_KEYSTORE_PASSWORD, TABQP_KEY_ALIAS, and TABQP_KEY_PASSWORD. Otherwise it runs tests/Release assembly and uploads an explicitly unsigned, not-installable APK.
- The former run-specific signing private keys were discarded by the old workflow. Migrating from an APK signed by one of those old certificates to an existing persistent signer requires one final uninstall/reinstall. After installing the persistent-signer build, later same-certificate APKs can update in place and keep app data, preferences, module enablement, and scope configuration. No per-build uninstall or re-toggle is expected.
- No new signing key was generated in this revision.

### Verification boundary

- Source changes and the no-key-generation workflow are prepared for a single main-branch commit.
- The GitHub Release workflow must still run against the resulting commit. If no persistent keystore secret is configured, its APK artifact is unsigned and cannot be installed.
- The before-publisher width correction, Quick Tile Box selected width, Multi-SIM resize handle, dynamic-span sidecar round trip, and 5–8-column layout after SystemUI restart have not yet been device-tested.
- Keep the grid and Multi-SIM feature OPEN / PENDING DEVICE VERIFICATION. A saved three-item GridTileData list, a QSPanelItem.spanWidth diagnostic, or a successful build does not prove the entire panel has reloaded the complete expected geometry.


## Release verification — December 14, 2026 (run #85)

- Source commit: `0cb77deb3e3908a038d68a5c487546b57bf36bc7`.
- Workflow: https://github.com/a231s564d897w/8.5/actions/runs/49214264940
- Result: **success**.
- The S10e scope guard passed.
- `clean testReleaseUnitTest assembleRelease` passed; Java compilation and the JUnit task completed successfully.
- Release APK inspection passed: application ID, version `0.5.2-s10e` / versionCode 19, min SDK, non-debuggable flag, Xposed metadata/entry point, and required DEX classes.
- APK SHA-256 (verified against the downloaded artifact's checksum file): `59ad36ecd9f85e85c0a1840d05fac75532c2b442bb427372385c96b89a2c0fd2`.
- Artifact: `tab-quick-panel-unsigned-0cb77deb3e3908a038d68a5c487546b57bf36bc7`, ID `16717054676`, ZIP digest `1bd168417db1a085ffaf9b665e921faeaaf3def92de974c84b153d1485370f4b`.
- No `TABQP_KEYSTORE_*` signing secrets were configured. The workflow generated no key and uploaded `app-release-unsigned.apk`. **This artifact is not installable.**
- No S10e device test was performed. The before-publisher GridStore correction, Quick Tile Box outer span, Multi-SIM resize affordance/range, dynamic span sidecar, and persistence after SystemUI restart remain **PENDING DEVICE VERIFICATION**.
- Signing policy is now stable: supply an already-existing PKCS#12 signing identity through GitHub Actions secrets. After a one-time migration from the old discarded per-run signer, subsequent same-certificate APKs can update in place without reinstalling or re-enabling the module. No replacement key was generated.


## December 14, 2026 — signing workaround after INSTALL_PARSE_FAILED_NO_CERTIFICATES

### Cause

Run #85 produced `app-release-unsigned.apk` because no persistent keystore secrets were configured. Android rejected it with `INSTALL_PARSE_FAILED_NO_CERTIFICATES`; the artifact had no APK signing certificate. This was expected from the unsigned workflow path and was not a SystemUI/LSPosed runtime failure.

### Fixed-signing workaround

To avoid requiring the user to create/configure/store a signing keystore, CI and local builds now use the same generic AOSP development `testkey` on every run:

- Source: `https://android.googlesource.com/platform/build/+/refs/heads/main/target/product/security/testkey.pk8?format=TEXT`
- Certificate: `https://android.googlesource.com/platform/build/+/refs/heads/main/target/product/security/testkey.x509.pem?format=TEXT`
- PKCS#8 private-key Git blob ID: `586c1bd5cf96f9358f36b37ea98fef93f4d0a8e3`
- X.509 certificate Git blob ID: `e242d83e2bf72169ab0abd5280d4d455caef71eb`
- Certificate SHA-256: `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`

The workflow downloads both files, decodes the Gitiles base64 responses, verifies the exact Git blob IDs with `git hash-object`, signs the APK using `apksigner --key ... --cert ...`, and verifies the output APK fingerprint before upload. Local `scripts/build-release.sh` uses the exact same pinned inputs and checks. This provides a fixed signing identity without generating or storing a new key in this repository or requiring GitHub secrets.

### Security qualification

AOSP explicitly documents these generic test keys as publicly known development keys and says they must not be treated as production release keys. Anyone with the public test-key pair can produce an APK bearing the same signer. This workaround is selected only for this user's personal development module to avoid per-run signing churn; do not reuse this identity for a production/public application. The blob ID and certificate fingerprint checks prevent silent key rotation.

### Update behavior

Android package replacement requires the same signing certificate as the installed app. Previous CI runs generated different temporary signing identities and discarded the private keys. One uninstall/reinstall to migrate from that old signer to the fixed AOSP testkey may therefore be unavoidable. After the first successful install of the fixed-signer build, subsequent workflow runs will sign with the same certificate and should update in place, preserving app data, settings, and LSPosed/Vector enablement. No further routine uninstall/reinstall is intended.

### Current build status

- Build version remains `0.5.2-s10e`, versionCode 19; run #85's unsigned artifact was never installable.
- This signing workflow/script change is source-prepared and must pass the next Release run.
- Do not provide an unsigned APK. The workflow must fail if key download, Git blob validation, APK signing, or certificate fingerprint verification fails.
- Grid behavior remains OPEN / PENDING DEVICE VERIFICATION; signing fixes installation only and does not establish that the 5–8-column or Multi-SIM behavior now works on-device.


### Offline signing refinement — December 14, 2026

Run #87 entered the combined build/sign step but did not expose updated job logs or advance to artifact upload during the observed period. To eliminate the Gitiles fetch as a possible runner/network dependency, the exact official AOSP test-key files are now checked into `ci/signing/`. They are the same public AOSP development pair already verified locally against Gitiles:

- `aosp-testkey.pk8`: `586c1bd5cf96f9358f36b37ea98fef93f4d0a8e3`
- `aosp-testkey.x509.pem`: `e242d83e2bf72169ab0abd5280d4d455caef71eb`
- Certificate SHA-256 remains `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`.

CI and local builds now read the same checked-in files, verify both Git object IDs with `git hash-object`, and sign with `apksigner`. No network fetch, keystore, secret, or per-run key generation is required. The key's public/test-only security limitation is unchanged.


### Final verification — fixed offline AOSP signer (December 14, 2026, run #88)

- Signing source commit: `0b82a955601b8ee4c5e692745ff721cca435cf80`.
- Workflow run #88: https://github.com/a231s564d897w/8.5/actions/runs/49216202372
- Result: **success**. The scope guard, JDK/SDK setup, `clean testReleaseUnitTest assembleRelease`, fixed-key signing, APK certificate fingerprint verification, manifest/Xposed/DEX inspections, checksum generation, and artifact upload all passed.
- The offline signer reads `ci/signing/aosp-testkey.pk8` and `ci/signing/aosp-testkey.x509.pem` from the repository. Their Git blob IDs were checked in the CI step against AOSP's official source IDs. No Gitiles fetch is used in the final workflow.
- Certificate SHA-256 verified by `apksigner`: `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`.
- Artifact ID: `16718229229`.
- Artifact name: `tab-quick-panel-aosp-testkey-0b82a955601b8ee4c5e692745ff721cca435cf80`.
- Artifact ZIP digest: `1f3da0d38fa9d9a87c605103046c4c19e1e3d414fa1015c2562e99b622763f4f`.
- Downloaded APK SHA-256, independently matched to the embedded checksum: `c76149a9756d46abf6103f9e660bbae036af8c187c1c891ede41f42437d84125`.
- APK output: `app-release.apk`; archive includes `META-INF/TESTKEY.RSA`. The workflow also ran `apksigner verify --verbose --print-certs` and compared the result against the pinned certificate fingerprint.
- The same checked-in key pair is used by the local build script and future CI builds. The signer is fixed, no per-run signing certificate is created, and no GitHub secrets are needed.
- Security qualification remains: this is the public Android generic development test key, not a production key. It is deliberately chosen only for this personal development module to allow effortless same-certificate updates.
- Migration from a previously installed APK signed by one of the old per-run private keys may require one final uninstall/reinstall because those old private keys were discarded. Once the run #88 APK is installed, future same-signer builds should update in place without uninstalling, clearing preferences, obtaining SU again, or re-toggling LSPosed/Vector.
- Grid and Multi-SIM behavior is still **PENDING DEVICE VERIFICATION**. Run #88 proves signing/build integrity and installability, not the runtime 5–8-column layout or Multi-SIM resize behavior.
