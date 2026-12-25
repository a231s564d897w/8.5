# One UI 8.5 Portrait Quick Settings Device Test Procedure

## Test target

One UI 8.5, Android 16, using the target SystemUI build.

The module scope is only `com.android.systemui`. It modifies the portrait Quick Settings grid and resize limits; Samsung retains ownership of the tile list, editing, persistence, and rollback.

## Obtain and install the APK

1. Open the [Android Release APK workflow](https://github.com/a231s564d897w/8.5/actions/workflows/android-release.yml) for the repository.
2. Select the latest successful `main` run for the commit being tested.
3. Download the artifact named `tab-quick-panel-aosp-testkey-<commit>`.
4. Verify the APK checksum included in the artifact.
5. Install the APK. All builds use the same pinned AOSP `testkey` certificate and update in place without uninstalling or clearing app data.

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

## Result recording

For each run, record the commit SHA, workflow run, APK SHA-256, selected width, operation, observed result, and relevant Vector/LSPosed excerpt. Redact personal identifiers before sharing.

Do not label the feature fixed until 4–8-column geometry, movement, add/remove, Quick Tile Box width, Multi-SIM resize affordance, resize persistence, editor reopen, and SystemUI restart all pass on-device.
