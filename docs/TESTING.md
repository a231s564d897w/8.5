# Quick Settings Regression Testing

The host-side QS Lab is mandatory before functional changes are pushed.

    tools/qs-lab/run-tests.sh

The lab checks the mapped SystemUI contracts, portrait geometry for widths 4–8, edge-column tile retention, resize constraints, Multi-SIM affordance rules, QuickTileBox outer/inner separation, available-tile add/remove, selected/available identity integrity, dynamic-position state separation, and save/reload behavior.

These are host-side contract-model tests. They do not emulate Samsung Compose rendering, LSPosed, or the full SystemUI runtime.

## Device acceptance matrix

For each portrait width (4, 5, 6, 7, 8), verify:

1. The rendered panel uses the selected width.
2. The edit-focus grid and all native geometry sources use the same width.
3. Tiles can be moved into the rightmost columns without disappearing.
4. Resize affordances are visible where resizing is supported.
5. Resize gestures and validation accept the selected width and respect the right boundary.
6. Available tiles can be added and removed without duplication or loss.
7. QuickTileBox and Multi-SIM preserve their separate native state paths.
8. Leaving and reopening the editor preserves tile identities, positions, and spans.
9. Closing/reopening Quick Settings and restarting System UI preserve the saved layout.
10. Landscape behavior remains unchanged.

A successful host test or Gradle build is not a device test. Record the commit SHA, selected width, operation, observed result, and relevant redacted diagnostics for actual-device testing.
