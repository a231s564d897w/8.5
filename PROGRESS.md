# Project Progress

> This file is the current, compact continuity checkpoint. Read it before starting work and verify its latest edit against GitHub branch history. **Always place the newest update immediately below the title, at the top of this file. Never make the user scroll to the bottom for current progress.** Keep older entries below as history.

## Latest Update — 2026-12-26

- **Branch:** `rework`
- **Current branch HEAD before this checkpoint:** `57023e55d34f6f3e2340d47f98d893ee409d80f6`
- **Latest functional implementation commit:** `fa13ee98efe5fb8105628a251b35bcc869afb8b6`
- **Latest documentation commit before this checkpoint:** `57023e55d34f6f3e2340d47f98d893ee409d80f6`
- **Phase:** 1 — Source/dependency audit complete; Phase 2 — QS Lab/CI complete; Phase 3 — Minimal module foundation build-verified; Phase 4 — Shared geometry engine and selected-panel adapter build-verified; SystemUI hook integration not yet implemented.
- **Verified source state:** The branch contains only the focused Java foundation (GridColumns, GridLayout, MainHook, Prefs, QSPanelItemAdapter, SafeMode, SettingsActivity, Stock, Util); the upstream tablet feature classes are absent. MainHook still filters the main SystemUI process, checks SafeMode, and logs the selected width; it does not install QS hooks.
- **Completed:** Production GridLayout and QSPanelItemAdapter are shared with host/JUnit tests. The adapter reads mapped selected-panel spans and uses the Kotlin mangled `copy-…$default` bridge to rebuild changed wrappers while preserving non-geometry values and QuickTileBox's inner model. QuickTileBox outer-span correction also runs when source and target coordinate widths match.
- **Tests:** GitHub Actions run `51842762148` passed both host and Gradle jobs for functional commit `fa13ee9`, including `clean testDebugUnitTest assembleDebug`. The later docs-only commit `57023e5` contains no functional source changes. No local checkout is mounted in this session, so no new local test execution is claimed.
- **Verification boundary:** No SystemUI hook is installed. Renderer, edit-focus, GridStore dimensions, reorder/drop bounds, selected-panel adapter integration, resize affordances/validation, available-tiles page, DataStore save/reload, and LSPosed/device behavior remain unverified. Synthetic fixtures do not establish target APK reflection or runtime behavior.
- **Next action:** Implement the coordinated first hook layer only after resolving the runtime coordinate-width source and native edit-state gating. Preflight renderer, focus, GridStore publisher/store, reorder, and selected-panel contracts before registering hooks; keep the available-tiles page and durable save acknowledgement as separate required paths.

## Current State

- **Updated:** 2026-12-26
- **Branch:** `rework`
- **HEAD before this checkpoint:** `57023e55d34f6f3e2340d47f98d893ee409d80f6`
- **Baseline:** upstream `main` snapshot, commit `9c83b6de5915dcdeb66926e93a4a56e4b05b62d0`
- **Implementation state:** focused minimal foundation and host-tested geometry/adapter exist; no SystemUI hook installation yet.
- **Status:** SOURCE AUDIT COMPLETE / TABLET FEATURE SOURCE REMOVED / HOST REGRESSION TESTS PASS / ANDROID CI PASS FOR `fa13ee9` / SYSTEMUI INTEGRATION PENDING

## Goal

Produce a small, reliable LSPosed/Vector module focused on the portrait Quick Settings grid for the target One UI 8.5 SystemUI build.

Required behavior:
- Selectable portrait grid width from 4 through 8 columns.
- Correct tile geometry and visible resize affordances, with resize validation matching the selected width.
- Tiles in columns 5–8 remain present through rendering, editing, saving, and reloading.
- Samsung's native edit flow, including the available-tiles page and add/remove operations, continues to work.
- Tile identities, positions, and spans remain consistent after leaving/re-entering edit mode and restarting SystemUI.
- Leave unrelated landscape behavior unchanged.

## Scope Control

Keep only code, resources, dependencies, settings, and documentation needed for this goal or for essential safety and compatibility.

Explicitly exclude unrelated tablet features: dual shade, notification-card modifications, two-column notifications, blur features, tablet/landscape grid adaptation, UI scaling, and their preview/settings UI.

Do not redesign the settings application. Keep only a minimal, low-maintenance control for the selected portrait column count and any essential status/restart action. Spend implementation effort on SystemUI behavior, not app appearance.

Do not replace Samsung's native tile store, editor, add/remove logic, persistence, or rollback with competing implementations. Hook only the verified paths necessary to extend portrait geometry and resize behavior.

## Implementation Plan

1. **Source/dependency audit:** classify every source file, resource, dependency, and document as KEEP, REMOVE, or REWRITE. Trace references before deleting shared helpers. Treat the old One UI 8.5 implementation as research/reference only; do not transplant it wholesale.
2. **Headless test harness:** establish executable host-side tests and target-specific fixtures before writing new hooks. Test shared production logic, not a separate mock copy.
3. **Minimal module foundation:** trim the entry point, preference reader, settings screen, resources, and diagnostics. Keep only one 4–8 portrait-column setting plus essential status/restart handling. No visual redesign or preview.
4. **One UI 8.5 QS implementation:** independently map and implement renderer width, edit-focus geometry, state-store bounds, movement/resize validation, visible resize affordances, and correct commit behavior.
5. **Native editor integrity:** verify the available-tiles page, add/remove flow, special items, and save/reload lifecycle. Preserve Samsung's own editor, persistence, and rollback.
6. **Regression and release gate:** run host simulations, Java tests, static contract/privacy checks, and Gradle CI before pushing functional changes. Actual SystemUI/LSPosed testing remains the final compatibility gate.

## Initial Source Audit

The clean upstream snapshot is a tablet-focused project, not an already suitable One UI 8.5 foundation. Its entry point installs dual-shade, notification, blur, two-column notification, tablet landscape, scaling, and tablet grid features. These are outside the target scope.

Large removal/rewrite candidates identified from the source tree:
- Tablet features: `DualShade`, `DualShadePreviewView`, `NotiCard`, `PanelBlur`, `TwoColumn`, `Picker`, `UiScale`, `GridHeightFix`, `DefaultLandscape`, `LandscapeArranger`, `LandscapeGrid`, `LandscapeLayout`, and the tablet-specific `GridStore` helper.
- Settings UI: replace the preview-heavy, multi-switch `SettingsActivity` with a minimal native settings screen.
- Documentation media: the existing tablet screenshots and preview images total approximately 11.36 MiB; remove them when their corresponding tablet documentation is removed.
- Review `Diag`, `FieldRef`, `ResRef`, `SafeMode`, `Prefs`, `Stock`, and `Util` individually. Retain helpers only when the focused implementation or essential safety needs them.
- Keep the license and required Android/Gradle/Xposed packaging foundation. Remove optional localization/docs only if they are not required.

These are audit candidates, not deletion claims. Check all references and build/test dependencies before removal. In particular, do not confuse the upstream Java `GridStore` helper with Samsung's internal SystemUI `GridStoreImpl` contract.

## Test and Release Gate

Before pushing a functional change:
1. Run local host-side tests for the production logic that can be compiled without Android.
2. Run a lightweight QS state/geometry simulation using target-specific fixtures and known failure cases.
3. Check tile identity conservation, columns 5–8, resize affordance/constraints, available-tile add/remove, save/reload, and special-item handling where applicable.
4. Run static checks for hook names, signatures, field types, scope, permissions, and privacy constraints.
5. Run the Android Gradle build/unit tests through an available local or GitHub Actions environment.
6. Report each result separately. A host simulation or successful build is not a device test.
7. Keep actual SystemUI/LSPosed runtime verification as the final compatibility gate.

Tests must exercise production logic where possible; avoid a disconnected mock implementation that can pass while module code fails. Use explicit test doubles only for Samsung framework/SystemUI behavior that cannot run on the host.

## Privacy and Documentation

- Public documentation must not identify the owner's phone model, personal account, network, or other personal details.
- Generalize compatibility wording to the relevant One UI/SystemUI target. Preserve necessary exact DEX contracts without publishing personal diagnostics.
- Keep device-specific continuity and raw Vector logs outside public documentation and releases.
- No analytics, telemetry, advertising, tracking, remote crash reporting, or network access unless a future requirement explicitly justifies it.
- Do not collect, persist, or transmit notification content.
- Keep permissions and stored preferences to the minimum necessary; explain any exception before adding it.

## Progress Update Rule

After each meaningful task, **replace the Latest Update block at the top of this file first**, then update the historical Change Log below. Never require the user to scroll to the bottom to find current status. The top block must include:
- UTC update date;
- branch and current/last inspected HEAD;
- status and phase;
- completed work;
- tests actually run and their results;
- remaining work and the exact next action.

Before relying on this file, compare its latest edit commit with the current branch HEAD. If newer commits exist, inspect them and update this checkpoint before continuing. Never mark proposed, simulated, built, or statically checked work as device-tested.

## Change Log

### 2026-12-26 — Resume audit and current branch verification
- Rechecked the live `rework` branch and corrected the prior conversation checkpoint: the branch had already advanced through the QS Lab, shared geometry engine, selected-panel adapter, and green Android CI.
- Confirmed the tablet-only Java feature cluster is absent from the current branch tree; no additional cleanup deletion is required from that original cluster.
- Confirmed `MainHook` remains a minimal process/safe-mode gate and does not yet install SystemUI hooks.
- Confirmed CI run `51842762148` passed for functional commit `fa13ee9`; current HEAD `57023e5` is a later documentation checkpoint.
- Next action: resolve source-coordinate tracking and edit-state gating before wiring renderer, focus, store, reorder, and adapter hooks.


### 2026-12-26 — Initial baseline and scope
- Confirmed `rework` was created from the upstream `main` snapshot at `9c83b6de5915dcdeb66926e93a4a56e4b05b62d0`.
- Preserved the existing One UI 8.5 implementation on its separate branch as historical reference; it is not copied wholesale into this clean start.
- Recorded the target behavior, exclusions, privacy rules, test gate, and incremental update requirement.
- Tests: repository ancestry and source tree inspected; no implementation/build/device tests run.
- Next action: inspect the focused source dependencies and begin the headless test harness before removing or rewriting production code.

### 2026-12-26 — Upstream source scope audit
- Confirmed the clean source is the upstream tablet project and its `MainHook` installs multiple unrelated tablet features.
- Identified the tablet hook classes, preview-heavy settings screen, and documentation images as cleanup candidates.
- Confirmed the documentation images alone occupy approximately 11.36 MiB in the upstream tree.
- Tests: source tree and key entry/settings/manifest/build files inspected; no code deleted, no Gradle build, and no device test.
- Next action: build a dependency/reference map, then implement the host-side QS contract and geometry tests before writing new One UI 8.5 hooks.


### 2026-12-26 — Dependency audit and first QS Lab execution
- Reviewed upstream Java class references and imports. Confirmed the dual-shade, notification-card, blur, two-column, picker, landscape, scaling, and tablet GridStore helpers form the unrelated tablet feature cluster.
- Added `tools/qs-lab/SOURCE_AUDIT.md` to the `rework` branch with KEEP/REWRITE/REMOVE candidates and cautions around Samsung's `GridStoreImpl`, native editing, DataStore, QuickTileBox, and Multi-SIM.
- Built a local host-side contract model from the target DEX matrix and the December 14 Vector observations. Synthetic IDs/coordinates are clearly labeled; no private log text or physical screen dimensions are included.
- Test results: 24 Python model/contract tests passed; 3 Java recursive reflection lookup assertions passed; Python `compileall` passed.
- Limitations: the test model is not yet wired to production hooks; no Gradle build, CI run, LSPosed runtime, or device test.
- Next action: integrate the QS Lab tests and CI gate into `rework`, then begin removing the upstream tablet-only source cluster.



### 2026-12-26 — QS Lab integrated into clean branch
- Added `tools/qs-lab/model.py`, DEX and runtime fixture JSON, synthetic regression scenarios, Python tests, Java recursive MethodResolver and host tests, README, and executable runner.
- Verified current `rework` HEAD is `5dbf1384baa1d5d803bdb3f5301e626698bd565c`; fetched the committed files back from GitHub.
- Tests before commit: 24 Python tests passed and 3 Java reflection assertions passed. No Android Gradle, CI, LSPosed, or device test.
- Next action: add branch CI for the lab and Android build, then prepare the minimum One UI 8.5 module foundation.


### 2026-12-26 — QS Lab and branch CI integration
- Added and verified the internal QS Lab files on `rework`; local execution passed 24 Python tests and 3 Java assertions.
- Added `.github/workflows/qs-lab.yml`: the QS Lab runs first; Android unit tests and debug APK build run only if the host regression job passes. Path filters avoid rerunning builds for progress-only documentation updates.
- GitHub run `51840127272` host job passed. Its first Android job was cancelled during SDK setup by a concurrent workflow update; an explicit retry was accepted and is pending. Do not label Android build passed until the retry completes.
- No production source has been deleted or modified; no device tests performed.
- Next action: verify the Android retry and then begin the minimal module foundation / targeted cleanup.



### 2026-12-26 — Baseline CI verified
- GitHub Actions run `51840342947` passed both jobs: QS Lab host tests and the upstream Android debug scaffold build/unit-test task.
- Android SDK setup was corrected to use setup-android v4 and install only platform-tools plus Android API 36 / Build Tools 36.0.0.
- The workflow's path filters mean changes to PROGRESS.md alone do not start builds.
- The Android pass verifies the untouched upstream scaffold only; no focused Quick Settings hook or device behavior has been implemented/tested.
- Next action: begin the minimal app/entry-point foundation and remove the upstream tablet feature cluster in dependency-safe batches.



### 2026-12-26 — Minimal module foundation and upstream cleanup
- Replaced the tablet entry point and app settings with a minimal foundation: single portrait column setting (4–8), read-only XSharedPreferences bridge, main SystemUI process gate, crash-loop guard, and explicit-confirmation SystemUI restart.
- Removed the isolated tablet-only Java feature cluster, tablet screenshots, Korean translation files, promo metadata, old preview/icon resources, and Material dependency. Kept the license, wrapper, build scaffold, Xposed metadata, SafeMode, and privacy boundary.
- Added production `GridColumns.java` and JUnit/host tests. The QS Lab now compiles the production Java width clamp directly.
- Updated public documentation without a device model or personal diagnostics.
- Local lab: 29 Python tests and 9 Java assertions passed in the isolated workspace. GitHub Actions run `51840971179` host job passed on branch sources; Android Gradle job pending at checkpoint time.
- No core QS hooks have been implemented or device-tested.
- Next action: complete Gradle build validation, then implement/test renderer, edit-focus, and GridStore geometry as shared production logic.



### 2026-12-26 — Reduced foundation passes CI
- GitHub Actions run `51840971179` passed both QS Lab/privacy checks and Android Gradle `clean testDebugUnitTest assembleDebug`.
- The app is now a minimal native settings surface with one portrait width preference; the Material dependency and tablet visuals/features are removed.
- Host-side tests compile the real production GridColumns class. The broader grid/editor model remains a contract simulator pending shared production geometry.
- MainHook currently gates only the main SystemUI process and logs the configured preference; no portrait rendering, focus, GridStore, resize, available-tile, or persistence hook has been added yet.
- Next action: implement pure-Java production geometry and test it directly through the lab.



### 2026-12-26 — Shared production geometry engine
- Added `GridLayout.java` to production source and reused that exact class in the host QS Lab runner and Android JUnit tests.
- Engine preserves list order and identities, prioritizes already-expanded positions, scales legacy portrait coordinates using bounded integer arithmetic, resolves collisions without overlap, and treats QuickTileBox as an outer full-width item without mutating its inner payload.
- Added bounded vertical coordinate/search limits to avoid extreme input causing unbounded row allocation or overflow.
- Local tests: 29 Python tests, 3 MethodResolver assertions, 6 GridColumns assertions, and 8 GridLayout host test groups passed.
- GitHub Actions run `51841755197` passed host and Android Gradle jobs for an identical tree. Current branch commit `530edce8bccac7daa03782635679982d4f314319` points to the same source tree SHA `b9829c8d44dcb67d438b14b1d816f63c78ee6c9c`.
- No Samsung hook adapter or device integration has been implemented yet.
- Next action: add a narrowly scoped adapter for QSPanelItem extraction/copy, then connect rendering, edit-focus, and GridStore geometry using verified DEX contracts.



### 2026-12-26 — QSPanelItem adapter and CI verified
- Added production `QSPanelItemAdapter.java`, which reads the mapped QSPanelItem fields (`spanWidth`, `spanHeight`, `spanOffset`, `gridTileItem`), identifies the QuickTileBox wrapper by its mapped class name, calls shared GridLayout normalization, and rebuilds only changed wrappers via the Kotlin mangled `copy-…$default` bridge.
- Added a guard for the case where the coordinate width already equals the selected width but the QuickTileBox outer span remains stock width.
- Added test-only QSPanelItem and QuickTileBox stand-ins; host and Android JUnit tests cover data copying, preservation of non-geometry fields and wrapped model identity, collision handling, identity retention, and mangled method lookup.
- Local tests: 29 Python tests; Java host test groups passed (MethodResolver 3 assertions, GridColumns 6 assertions, GridLayout 9 groups, QSPanelItemAdapter 7 groups); `compileall` passed.
- GitHub Actions run `51842762148` passed both QS Lab and Gradle jobs. Android task: `clean testDebugUnitTest assembleDebug`.
- The adapter has not yet been wired into MainHook/SystemUI. No device test. Available-tiles page and persisted data-path integration remain separate pending work.
- Next action: implement thin, independently-failing Samsung hooks for the verified renderer, edit focus, GridStore publisher/bounds, and selected panel update. Preserve the native store/editor and do not claim add-controls is fixed until its own page is mapped and tested.



### 2026-12-26 — QSPanelItem adapter passes CI
- Committed `QSPanelItemAdapter.java` with the same-width QuickTileBox correction in shared `GridLayout.java`, synthetic wrapper and QuickTileBox test fixtures, host tests, Android JUnit tests, and updated runner/docs.
- Adapter extracts the mapped selected QSPanelItem span members and wraps them for pure-Java normalization; changed wrappers are rebuilt with the Kotlin mangled `copy-…$default` method. Non-geometry fields and original QuickTileBox model object remain preserved.
- Local tests: 29 Python tests; Java suites passed (3 MethodResolver assertions, 6 GridColumns assertions, 9 GridLayout groups, 7 adapter groups); compileall passed.
- GitHub Actions run `51842762148` passed host and Gradle jobs, including `clean testDebugUnitTest assembleDebug`.
- Test boundary: synthetic reflection fixtures only. The adapter is not wired into MainHook. Available page and actual Samsung runtime remain unverified.
- Next action: implement narrow portrait SystemUI hook installation using verified renderer, focus, PanelItemStore, GridStore, and reorder contracts; retain save-marker acknowledgment.

