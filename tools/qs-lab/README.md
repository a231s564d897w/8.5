# Internal Quick Settings Contract Lab

Host-side regression tooling for the target One UI 8.5 Quick Settings contracts. This is development tooling, not an Android application and not part of the APK.

## Evidence discipline

- The contract fixture contains DEX facts and selected runtime observations already established in project research.
- Regression fixtures use synthetic tile identities and coordinates. They are stress cases, not the user's live tile list.
- No physical screen dimensions or density values are guessed.
- Passing these tests proves only the host-side contract model and reflection helper; it does not prove Samsung SystemUI, Compose rendering, LSPosed, or device compatibility.

## Run

From this directory, execute:

    ./run-tests.sh

The runner uses Python 3's standard library and the JDK compiler/runtime. It checks the contract inventory, portrait layout normalization, collision reflow, resize constraints, add/remove, dynamic-position separation, and save/reload behavior. It also tests recursive Java reflection lookup for inherited interface default methods and superclass declarations.

The runner now compiles the production GridColumns.java directly and checks it through Java host assertions. The broader geometry/editor model is still a separate contract model; as production geometry logic is introduced, move those shared rules into pure-Java production classes and have this lab execute those exact classes. Do not allow a separate mock implementation to pass independently of production code.
