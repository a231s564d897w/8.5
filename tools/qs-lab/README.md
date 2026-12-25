# Internal Quick Settings Contract Lab

Host-side regression tooling for the target One UI 8.5 Quick Settings contracts. This is development tooling, not an Android application and not part of the APK.

## Evidence discipline

- The contract fixture contains DEX facts and selected runtime observations already established in project research.
- Regression fixtures use synthetic tile identities and coordinates. They are stress cases, not the user's live tile list.
- No physical screen dimensions or density values are guessed.
- Passing these tests proves only the host-side contract/model behavior; it does not prove Samsung SystemUI, Compose rendering, LSPosed, or device compatibility.

## Run

From this directory, execute:

    ./run-tests.sh

The runner compiles the actual production `GridColumns.java` and `GridLayout.java` sources, then runs host-side Java tests and Python contract/state tests. It checks portrait geometry across widths 4–8, retained edge items, expanded-coordinate priority, collision reflow, QuickTileBox outer/inner separation, safe geometry bounds, add/remove, dynamic-position separation, and save/reload behavior.

The Java source used by production and the host runner is the same file. The Python editor/lifecycle model remains a separate contract model for Samsung collections and save/reload behavior that cannot run on the host.

As SystemUI hook adapters are added, pass the actual QS item payload and a verified identity token through `GridLayout.Tile`. Do not invent an identity field or conflate the selected QSPanelItem list, available tile collection, persisted GridTileData, or dynamic-position state.
