# Internal Quick Settings Contract Lab

Host-side regression tooling for the target One UI 8.5 Quick Settings contracts. This is development tooling, not an Android application and not part of the APK.

## Evidence discipline

- `fixtures/oneui85_contracts.json` contains mapped DEX facts and selected runtime observations established in the private project research.
- Regression fixtures use synthetic tile identities and coordinates. They are stress cases, not a claimed live tile list.
- No physical screen dimensions or density values are guessed.
- Passing these tests proves only host-side model/adapter behavior; it does not prove Samsung SystemUI, Compose rendering, LSPosed, or device compatibility.

## Run

    ./run-tests.sh

The runner compiles the exact production `GridColumns.java`, `GridLayout.java`, and `QSPanelItemAdapter.java` sources. Test-only stand-ins model the mapped QSPanelItem field/copy bridge and QuickTileBox class name. Java tests exercise those production classes; Python tests cover the broader Samsung state/collection contract model.

Coverage includes:
- Portrait widths 4–8, right-edge retention, collision reflow, and no-overlap validation.
- Existing expanded entries and QuickTileBox outer-span correction, including when source and target coordinate widths already match.
- QSPanelItem `spanWidth`, `spanHeight`, `spanOffset`, `gridTileItem` extraction and Kotlin `copy-…$default` bridge handling.
- Preservation of non-geometry wrapper fields and inner QuickTileBox model identity.
- Available/selected collection transitions, dynamic-position separation, and save/reload contract scenarios.
- Multi-SIM resize-interface lookup strategy via recursive Java reflection tests.

The fake QSPanelItem and QuickTileBox are test-only. They do not prove the exact target APK resolves the same reflected members at runtime. The available-tiles page renderer/coordinate path is still separate from the selected panel adapter and remains to be mapped.
