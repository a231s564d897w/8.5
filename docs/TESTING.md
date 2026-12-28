# Testing

Host regression (required before functional pushes):
```bash
tools/qs-lab/run-tests.sh
```
This covers mapped contracts, portrait geometry (4–8), edge columns, resize constraints, Multi-SIM/QuickTileBox rules, add/remove identity, and save/reload model behavior. It does **not** emulate Samsung Compose runtime, LSPosed, or real SystemUI.

## Device acceptance (per build/width 4–8)
- Rendered panel/edit-focus/grid-store/reorder use selected width.
- Tiles move into rightmost columns without disappearing.
- Resize affordance/gesture works where supported; respects bounds.
- Add/remove works without duplication/loss.
- QuickTileBox and Multi-SIM keep native state paths.
- Layout persists across editor exit, QS close/reopen, and SystemUI restart.
- Landscape remains unchanged.

A passing host test/Gradle build/CI artifact is **not** a device fix. Record commit SHA, width, operation, observed result, and redacted diagnostics.
