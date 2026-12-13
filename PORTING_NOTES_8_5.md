# One UI 8.5 adaptation notes

## Base and target

- Source baseline: `hyeok-yoo/oneui-tab-quickpanel` `main`, v0.2.1, commit `9c83b6de5915dcdeb66926e93a4a56e4b05b62d0`.
- Target inspected: the supplied Samsung SystemUI APK running One UI 8.5 / Android 16.
- Product-model properties may be spoofed by a port; hook compatibility is therefore based on the inspected SystemUI DEX contracts, not a `ro.product.*` device identity.
- These notes do not establish compatibility with other One UI 8.5 firmware or ports.

## Verified target DEX contracts

The supplied `SystemUI.apk` DEX contains the following classes and members used by the portrait adaptation:

- `SpannableGridKt.SpannableGrid-I6XV8Ug(...)`: argument index 5 (zero-based) is the column count; index 6 is the row count.
- `GridCellFocusState.<init>(int, int)`: first argument is the focus-grid width.
- `QuickSettingSceneViewModel.$$delegate_1`: field type is `GridStoreImpl`.
- `QuickSettingSceneViewModel.$$delegate_2`: field type is `PanelItemStoreImpl`.
- `GridStoreImpl._currentGridSize`: `StateFlowImpl`; `GridStoreImpl.panelItemStore` is also present.
- `GridStoreImpl.checkInBound(IntRect, String)` exists.
- `QuickSettingTileGridKt$$ExternalSyntheticLambda4` has field `f$0: QuickSettingSceneViewModel` and `invoke(Object)`.
- `ReorderViewModelImpl.reorderTiles(ReorderReason, int, int, List, RectTile, IntRect, IntRect)` is **static** (DEX access flags `0x9`) and returns `Map`.
- `QuickPanelViewModelImpl` has `gridStore`, `panelItemStore`, and `commitAddTile-3UiIcl8(...)`.
- `QuickSettingSceneViewModel.commitDrop-YkQ65w8(...)`, `commitDropOnItem(...)`, and `commitResizeTiles()` exist.
- `PanelItemStoreImpl` has `_qsPanelItems`, `_portraitPanelItems`, `_landscapePanelItems`, `_currentScreenType`, `_arrangementForLandscapeFailed`, and `_portraitArrangementPanelItems`; it has `updateQsPanelItems(List)` and `arrangeLandscapeTiles()`.
- `SpanSizeConstraints` has `min` and `max` packed-long fields and a `(long, long, DefaultConstructorMarker)` constructor.
- `GridTileItem` exposes `resizeConstraints(int)` and `validateTileSpanSize-2NWLvuI(int, long, long, long)`; `BarWithTile` and `MediaPlayer` override these. `MediaPlayer` has `_currentResizeSize`.
- `MultiSimPreferredBar` has `defaultSpanSize` and `getDefaultSpanSize-YbymL2g()`.

These checks validate names, field types, method signatures, and access flags in the supplied APK. They do not prove correct behavior at runtime.

## Previous implementation defects and corrections

1. **Incorrect GridStore delegate name.** The earlier portrait-grid publisher hook looked up `"$delegate_1"` (one dollar). The inspected APK exposes `"$$delegate_1"` (two dollars), with type `GridStoreImpl`. The corrected source uses the exact DEX field name and validates the captured object type.
2. **Invalid receiver for the reorder method.** The earlier source attempted to read `gridStore` from `param.thisObject` inside the reorder hook. The inspected `ReorderViewModelImpl.reorderTiles` is static, so `thisObject` is null. The corrected source verifies the static method and exact signature, and obtains the live store from `QuickSettingSceneViewModel` / the Compose publisher instead.
3. **Grid width and height must move together.** Renderer width alone does not update Samsung's edit focus or `GridStoreImpl`'s authoritative bounds. The corrected reorder hook synchronizes selected width and the current live row count in `_currentGridSize`, then reads the flow back to verify the write.
4. **Stale row count.** The corrected path uses the current row count supplied to the static reorder method and resets the cached row count at portrait edit-session boundaries.
5. **Unsafe null handling.** Current size flow/value reads are checked before dereference. Failed capture or state writes leave Samsung's original reorder arguments unchanged and emit a bounded diagnostic.
6. **Competing rollback.** The old extra drop-rollback hook used a second panel snapshot and could race Samsung's own rejection/rollback path. It is not installed; Samsung remains authoritative for rollback.
7. **One UI 8.5 landscape cache mismatch.** The supplied APK lacks `lastArrangeSourcePortrait` and `lastArrangeResult`. The adaptation does not write those fields; it updates the arrangement StateFlows present in the target build.

## Runtime evidence from the supplied Vector export

The Vector log records that Tab Quick Panel was scoped to `com.android.systemui` and that portrait grid hooks installed. A selected width of five reached both `SpannableGrid` and `GridCellFocusState`. The log also recorded a `GridStoreImpl` size update and Samsung's reorder path being invoked. During tile-reordering attempts, the log contained repeated `NullPointerException` messages from the old grid-size synchronization hook and Samsung `rollbackReorderTiles` messages.

The exported log does not contain a Java stack trace for the exception, and the installed Tab Quick Panel APK itself was not supplied. Therefore the running binary cannot be matched byte-for-byte to the uploaded `out-main.zip`, and the precise null object responsible for each historical exception is **not proven**. The wrong delegate name and static receiver assumption are independently confirmed defects in the earlier source, not a definitive attribution for every logged exception.

## Portrait layout behavior

- Preference key: `portrait_columns`; default: `4`; supported values: `4..8`.
- The renderer hook changes only the Compose columns argument; stock four-column behavior remains when the default is selected.
- `GridCellFocusState` receives the selected width so edit cursor movement uses the same grid.
- `GridStoreImpl._currentGridSize` is synchronized to selected columns and live reorder rows. A failed sync does not rewrite reorder arguments.
- Stored item geometry is normalized from the sidecar-recorded source width to the selected width. The marker advances only after the live list matches the transformed geometry.
- Resize constraints and validators expand horizontal width while retaining vertical size; the validator also prevents spans from exceeding the remaining columns on the row.
- Multi-SIM resize affordance and default width follow the selected portrait width. Multi-SIM tile presence and ordering remain Samsung-controlled.
- Portrait edit changes remain Samsung's own list/edit pipeline; the module does not invent an alternate tile store.

## Landscape behavior

The upstream v0.2.1 landscape tile-box editor fix is retained, including the `QuickTileBoxSceneMainKt` and `QuickTileBoxItemKt` caller/deoptimization additions. Landscape remains a separate eight-column layout.

## Validation status

- **Static DEX inspection:** completed for the signatures and fields listed above.
- **Source review:** corrected the delegate mismatch and static-method receiver assumption; uses live row count and StateFlow readback; includes resize validators and Multi-SIM span handling; avoids writing absent One UI 8.5 landscape cache fields.
- **Build:** not completed. The wrapper requires Gradle 8.14.3, but `services.gradle.org` DNS/network access was unavailable, and the Android SDK / dependencies are not cached in the container.
- **Static Java syntax parsing:** passed for the local adaptation source (syntax parse only, not type checking).
- **XML parsing:** passed for the local resource files.
- **Installation/device runtime:** not performed.
- **Functional proof:** pending. Verify portrait widths 4 through 8; drag/reorder into columns 5–8; add/remove tiles; resize wide controls including Multi-SIM and media; save/exit/reopen; restart System UI and confirm persistence; switch portrait/landscape and ensure landscape storage remains independent; test Samsung's native rollback on an invalid drop.

Do not describe the source as a tested fix until those device-side checks pass.
