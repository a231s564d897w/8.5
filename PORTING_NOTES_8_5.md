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
- `SettingsActivity`: phone settings for selecting grid width, reset, and explicit SystemUI restart.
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
