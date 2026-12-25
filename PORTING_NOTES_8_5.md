# One UI 8.5 Portrait Quick Settings Adaptation

## Target

- OS / UI: One UI 8.5 (Android 16).
- Target process and Xposed scope: `com.android.systemui`.
- Compatibility is tied to the target Samsung SystemUI DEX contracts listed below.

## Goal and Current Status

- **Goal:** Expand the **portrait Quick Settings grid** from Samsung's stock 4 columns to a selectable width of 4–8 columns while keeping the renderer, edit-focus grid, `GridStore` bounds, reorder dimensions, and resize validation consistent.
- **Current status:** Visually, the portrait Quick Settings grid columns can be customized (4–8). End-to-end tile movement, resizing, and durable persistence across edit mode and SystemUI restarts remain **unverified** on-device.
- Samsung remains responsible for the native tile list, edit/commit path, add/remove behavior, persistence, and rejected-drop rollback.

## Verified Target SystemUI DEX Contracts

- `SpannableGridKt.SpannableGrid-I6XV8Ug(...)`: argument index 5 (zero-based) is the column count; index 6 is row count.
- `GridCellFocusState.<init>(int, int)`: first argument is the focus-grid width.
- `QuickSettingSceneViewModel.$$delegate_1`: type is `GridStoreImpl`.
- `QuickSettingSceneViewModel.$$delegate_2`: type is `PanelItemStoreImpl`.
- `GridStoreImpl._currentGridSize`: state flow used for live grid size; `panelItemStore` and `checkInBound(IntRect, String)` also exist.
- `QuickSettingTileGridKt$$ExternalSyntheticLambda4`: field `f$0` is `QuickSettingSceneViewModel` and `invoke(Object)` exists.
- `ReorderViewModelImpl.reorderTiles(ReorderReason, int, int, List, RectTile, IntRect, IntRect)`: static method, returns `Map`.
- `QuickPanelViewModelImpl`: `gridStore`, `panelItemStore`, `commitAddTile-3UiIcl8(...)`.
- `QuickSettingSceneViewModel.commitDrop-YkQ65w8(...)`, `commitDropOnItem(...)`, and `commitResizeTiles()`.
- `PanelItemStoreImpl._qsPanelItems`: outer `StateFlowImpl` whose value is the inner `MutableStateFlow<List<QSPanelItem>>` for the selected panel; `updateQsPanelItems(List)` writes to that inner flow.
- `SaveEventCoordinatorImpl.saveTiles(ScreenType, List<QSPanelItem>, ContinuationImpl)` and `PreferenceDataSourceImpl$syncWithDataStore$3.emit(Pair, Continuation)`: DataStore save path for portrait `GridTileData`.
- `SpanSizeConstraints`: packed `min` / `max` longs and `(long, long, DefaultConstructorMarker)` constructor.
- `GridTileItem.resizeConstraints(int)` and `validateTileSpanSize-2NWLvuI(int, long, long, long)` (overridden by `BarWithTile`, `MediaPlayer`, and `MultiSimPreferredBar`).
- `MultiSimPreferredBar.defaultSpanSize` and `getDefaultSpanSize-YbymL2g()`.

## Source Layout

- `MainHook`: loads only into the main `com.android.systemui` process and installs `PortraitGrid` and `PortraitResizeLimits` together.
- `PortraitGrid`: renderer, edit focus, live `GridStore` geometry, reorder, layout normalization, special panel spans, and DataStore save tracking.
- `PortraitResizeLimits`: portrait horizontal resize constraints, span validator, and Multi-SIM span handling.
- `GridColumns`: shared 4–8 column bounds, default, and geometry signature validation.
- `Prefs`: read-only `xposedsharedprefs` bridge (`tabqp_prefs`, key `portrait_columns`).
- `SettingsActivity` / `GridPreviewView`: Material 3 module settings UI with 4–8 column selector, animated grid preview, reset, and explicit SystemUI restart.
- `SafeMode`: skips hooks after a suspected SystemUI crash loop.
- `Stock` / `Util`: target class constants and Xposed logging helpers.

## Out of Scope

Dual shade, notification-card layout, two-column notifications, background blur, tablet picker/card widths, landscape grid editing, tile-box internal layout, and tablet UI scaling are not included. Landscape Quick Settings remains stock.
