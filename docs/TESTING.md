# S10e portrait Quick Settings device test procedure

## Test target

Samsung Galaxy S10e SM-G970F Exynos, ApricityROM One UI 8.5 Beta v2.0, Android 16, using the supplied SystemUI build.

The module scope is only `com.android.systemui`. It modifies the portrait Quick Settings grid and resize limits; Samsung retains ownership of the tile list, editing, persistence, and rollback.

## Obtain and install the APK

1. Open the [Android Release APK workflow](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml) for the repository.
2. Select the latest successful `main` run for the commit being tested.
3. Inspect the workflow summary and artifact name.
4. **Do not install an artifact labelled unsigned.** It is build-verified only and cannot be installed.
5. For a signed artifact, verify its embedded SHA-256 file before installation.
6. The prior CI builds used deleted per-run signing keys. Migrating from the currently installed old signer to an existing persistent signer requires one final uninstall/reinstall; this is unavoidable because the old private key no longer exists.
7. After that migration, use only APKs signed with the same persistent key. They update in place; do not uninstall, clear app data, re-grant permissions, or retoggle the LSPosed/Vector module for every build.

## Check the Material settings screen

This checks the module app's controls; it does not establish SystemUI hook behavior.

- Confirm the shared-preferences status is available.
- Confirm the preview and selected-width summary match 4, 5, 6, 7, or 8 columns.
- Change the width and verify the preference and preview update.
- Use **Reset to stock 4 columns** and verify it returns to four.
- Confirm the SystemUI restart prompt can be cancelled.

## Test each grid width

Test **4, 5, 6, 7, and 8 columns separately**. For each setting:

1. Select the width in module settings.
2. Restart SystemUI.
3. Open Quick Settings and verify the rendered portrait grid width.
4. Enter Samsung's native edit mode.
5. Move tiles across rows and into the rightmost columns.
6. Add and remove an available tile.
7. Exit edit mode, reopen the editor, and verify the same arrangement.
8. Close and reopen Quick Settings.
9. Restart SystemUI and verify the same positions and spans remain.

At four columns, stock behavior must remain unchanged. At widths 5–8, no item may silently revert to a four-column width, be rejected solely by four-column bounds, overlap another item, or disappear.

## Quick Tile Box and Multi-SIM resize tests

Test the outer Quick Tile Box separately from its internal button grid:

- Confirm the outer box spans the selected portrait width.
- Confirm its internal tile/button grid keeps its own native settings.
- Resize Multi-SIM Preferred Bar in edit mode.
- Confirm the visible resize affordance appears, the width range is usable, and the chosen width survives leaving/re-entering edit mode and a SystemUI restart.
- Confirm other tile widths are not changed as a side effect.

A runtime `QSPanelItem.spanWidth` log alone is not proof of a visible resize handle or persisted dynamic-tile width.

## Native rollback test

Attempt a placement Samsung rejects. Confirm Samsung restores the original layout and the panel remains editable. The module must not add a competing rollback implementation.

## Landscape check

Landscape is out of scope. Confirm portrait hooks do not run in landscape and the stock landscape panel remains unchanged.

## What the December 14, 2026 Vector export established

The file `Vector-logs-release-20261214-121950.zip` shows these distinct facts:

- The module loaded in the main `com.android.systemui` process, with the module enabled and SystemUI scoped.
- The expanded grid/edit-focus models were set to five columns.
- Samsung's GridStore publisher continued supplying four columns. The old module widened GridStore after that publication, producing repeated `4xN -> 5xN` messages. The source change now corrects the IntSize argument before Samsung's publisher runs.
- Samsung's `PreferenceDataSource` preprocessor still emitted the outer `QuickTileBox` with `spanWidth=4`.
- The dynamic tile status listed `MULTISIM_PREFERRED_BAR`; its preprocessed `MultiSIMPreferred` item also remained `spanWidth=4`.
- The ordinary saved portrait list did write five-column data. At 12:19:42, Samsung logged `saveInDataStore PORTRAIT` with Media Player, Brightness, and Volume items all at `spanWidth=5`. The DataStore collector completion followed immediately. This is evidence of that ordinary DataStore write, **not** evidence that the separate Quick Tile Box and Multi-SIM widths were saved there.
- The ordinary `gridTiles_PORTRAIT` value did not contain the Quick Tile Box or the dynamic Multi-SIM item. They are produced through separate preprocessing/dynamic-tile paths.
- The old scaler's Quick Tile Box special case compared the wrapper `QSPanelItem` class to `QuickTileBox`, so it never matched the wrapped item. This is corrected by checking the item's `gridTileItem`.
- Multi-SIM appeared in resize diagnostics at width five, but Samsung rebuilt it at width four afterward. The old constructor-span override therefore did not persist a user-selected dynamic span.

## Implemented source corrections in 0.5.2-s10e

- Correct the selected column count in the QuickSettingTileGrid IntSize argument before Samsung publishes it to GridStore.
- Identify Quick Tile Box through its wrapped `gridTileItem`, and enforce selected outer width on normal list updates and before the edit snapshot.
- Give Multi-SIM a small SystemUI-side span record because Samsung rebuilds it as a dynamic tile outside `gridTiles_PORTRAIT`.
- Restore that Multi-SIM span on list updates and use it for the model's default span. Save it only when a resize commit actually changes the Multi-SIM width.
- Expose a 3-column minimum through Multi-SIM's SpanSizeConstraints when its stock minimum is otherwise locked at the selected maximum; allow its validator to apply both shrink and expand results. Other tile types retain their existing minimum/validator behavior.
- Cover the concrete Multi-SIM class and its superclass declarations for `isResizeEnabled`, plus its resize constraint and validation paths.

These are source changes, not yet S10e runtime proof. The next test must verify that the pre-publisher correction stops the repeated four-column source, that Quick Tile Box remains full-width, and that Multi-SIM visibly exposes and retains a chosen width.

## Result recording

For each run, record the commit SHA, CI run, APK SHA-256, selected width, operation, observed result, and relevant Vector/LSPosed excerpt. Redact personal identifiers before sharing.

Do not label the feature fixed until 4–8-column geometry, movement, add/remove, Quick Tile Box width, Multi-SIM resize affordance, resize persistence, editor reopen, and SystemUI restart all pass on the S10e.
