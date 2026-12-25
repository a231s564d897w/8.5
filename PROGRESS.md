# Project Progress

> This file is the current, compact continuity checkpoint. Read it before starting work and verify its latest edit against GitHub branch history. **Always place the newest update immediately below the title, at the top of this file. Never make the user scroll to the bottom for current progress.** Keep older entries below as history.

## Latest Update — 2026-12-26 — Direct GitHub integration merged; final release build running

- **GitHub-only source workflow:** implementation changes were committed directly on `qs-fixes-staging`, reviewed there, then squash-merged via PR #1. No local source drafts were transferred into the repository. `main` remains untouched.
- **Current branch/commit:** `rework` HEAD `c0d5581a58080ecd705774496e5db546449e66fb`.
- **Implemented source:** MainHook now installs `PortraitQuickSettingsHooks` and `PortraitResizeHooks` in the main SystemUI process after the SafeMode gate. Hooks cover portrait renderer width, edit focus, Compose GridStore size publisher, bounds checks, native reorder, selected-panel geometry, pre-edit normalization, Add/Remove bounds, native drop containment, and Samsung DataStore-success tracking. Resize hooks cover tile constraints, drag validation, Multi-SIM resize affordance/interface defaults, and its separate dynamic span persistence.
- **Latest targeted Add-page correction:** native containment detection now includes `QuickPanelViewModelImpl.canDropOnPanel` and `GridStoreImpl.checkInBound`, in addition to mapped commit/drop/resize frames. Only the exact origin-anchored four-column container is widened when the proposed tile fits.
- **Dynamic tile preservation:** production `GridLayout` and `QSPanelItemAdapter` preserve the separately stored Multi-SIM span during panel normalization. Host and Android unit tests cover this case.
- **Workflow cleanup:** the old duplicate `QS Lab and Android Build` push workflow was retired/no-op'd; its active duplicate run was cancelled by its existing concurrency group. Its host tests had passed before cancellation. The intended release workflow includes all QS Lab checks, Android release unit tests, build, signature and manifest checks, and verifies both behavior-hook classes are in DEX.
- **Verification:** final release run `51853473661` for this exact HEAD has passed the host regression step. At this checkpoint Android `testReleaseUnitTest assembleRelease` is still in progress; signing and artifact upload have not started. The earlier candidate build on `fcc7cf8` compiled but was cancelled during signing when the final Add-page correction superseded it; no artifact from that candidate was published.
- **Available-page limitation:** the common `SpannableGridKt` renderer is widened and logs when the Add/available page calls it; mapped native Add pre-check/commit bounds and optional Remove paths are widened. A distinct available-page renderer/state store is not independently mapped. Issue 3 remains provisional until runtime logs confirm the page uses the shared renderer and Add/Remove succeed on-device.
- **Current bug status:** resize IMPLEMENTED / DEVICE TEST PENDING; columns 5–8 IMPLEMENTED / DEVICE TEST PENDING; available tiles/Add/Remove PARTIALLY INTEGRATED / DEVICE PATH CONFIRMATION PENDING. No issue is marked fixed.
- **Next action:** complete run `51853473661`; if it succeeds, verify and provide its APK + SHA-256. Then user tests the candidate on the target phone. Update this block with the final run/artifact result before closing this task.

## Latest Update — 2026-12-26

- **Branch:** `rework`
- **Current HEAD before this checkpoint:** `b8563a93924ea6e8bec93ab5ee0a05ad7928bc75`
- **LSPosed release APK workflow:** added at `.github/workflows/android-test-apk.yml`; the workflow runs the QS Lab, `clean testReleaseUnitTest assembleRelease`, signs the release APK with the pinned existing public AOSP development certificate, validates package/manifest/Xposed entry/scope/permissions, and uploads APK + portable SHA-256 + build information.
- **Final workflow run:** `51847424722` — **success** for commit `b8563a93924ea6e8bec93ab5ee0a05ad7928bc75`. Both host checks, release build/unit tests, signature inspection, package metadata checks, Xposed entry check, compiled `com.android.systemui` scope check, no-permission check, and artifact upload passed.
- **Installable APK:** application ID `io.github.hyeokyoo.tabqp`; version `0.6.0-rework` (version code 20); min SDK 34; Xposed entry `io.github.hyeokyoo.tabqp.MainHook`; scope `com.android.systemui`. Signed with the fixed public AOSP development test certificate (SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`).
- **Downloaded artifact verification:** artifact `17872825542` extracted successfully; portable checksum passed; APK ZIP integrity passed. APK SHA-256: `26618854078946fb9b277876c63a5055fb09755cdda2946c43ed484bc464b354`.
- **Important behavior boundary:** this is an installable packaging/LSPosed smoke-test build only. MainHook still does not install Quick Settings behavior hooks. It does not fix or test resize affordances/behavior, columns 5–8 tile visibility, or available-page Add/Remove. No phone installation/runtime test has been performed.
- **Next action:** user may install this APK to verify Android accepts it and LSPosed recognizes its entry/scope. Then implement a behavior-changing QS hook slice and issue a new device-test APK; do not treat this build as a functional grid fix.

## Current State

- **Updated:** 2026-12-26
- **Reference:** `main` preserved and unchanged.
- **Active branch:** `rework`, HEAD `c0d5581a58080ecd705774496e5db546449e66fb`.
- **Implementation:** real portrait grid/editor and resize hooks integrated; available-page shared renderer and Add/Remove bounds included, but distinct page path still requires device/runtime confirmation.
- **CI:** host regression step passed; final release run `51853473661` is currently in Android release unit tests / APK assembly. No artifact from the final source commit yet.
- **Expected APK:** `0.7.0-qs-test` / versionCode 21, only if final workflow succeeds.
- **Status:** GITHUB IMPLEMENTATION MERGED / HOST TESTS PASS / RELEASE BUILD IN PROGRESS / DEVICE TEST PENDING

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

1. **Source/dependency audit:** complete; retain only required QS module foundation and focused resources/docs.
2. **Host test harness:** complete as a preliminary regression aid; do not treat it as a device compatibility gate.
3. **Minimal module foundation:** complete and build-verified.
4. **First device-testable integration:** implement the smallest coherent SystemUI hook slice that changes real QS behavior, run focused checks, and produce an installable test APK promptly.
5. **Persistent failure fixes:** iterate only on resize affordance/behavior, columns 5–8 tile visibility/geometry, and available-page Add/Remove behavior. Preserve the native editor and persistence.
6. **Device feedback loop:** user installs and tests each meaningful APK; exact commit, APK hash, included fixes, known limitations, and test instructions accompany each build.
7. **Regression and release gate:** host tests/CI prevent obvious code regressions; only actual target-device results establish SystemUI/LSPosed compatibility.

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

The host-side QS Lab and Gradle CI are **preliminary checks**, not acceptance evidence for Samsung SystemUI behavior.

For each behavior-changing test build:
1. Run focused host tests and relevant static checks; keep them proportional to the changed hook.
2. Build an installable APK in CI or another verified build environment.
3. Make the APK available to the user with its exact source commit and SHA-256, and state exactly what behavior changed and what remains untested.
4. The user installs the APK and tests the affected persistent failure on the target device. Record actual observations, not assumed outcomes.
5. Fix reproduced failures and issue the next test APK. Do not wait for unrelated coverage before starting this loop.

Device acceptance remains required for: visible resize affordances and successful resize; tiles in columns 5–8 surviving render/edit/move/save/reload; available-tile page and native Add/Remove; identity and geometry persistence; unchanged landscape behavior.

A passing host model, unit test, Gradle build, or CI run must never be described as proof of device functionality. Report each stage separately: host test, static check, build, installable artifact, user device test.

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

### 2026-12-26 — Direct GitHub behavior-hook integration staged
- Created `qs-fixes-staging` from the clean rework branch; directly committed portrait grid/editor, resize, Multi-SIM sidecar, regression test, and release workflow changes on GitHub.
- Added tests for Multi-SIM dynamic span preservation in the production geometry/adapter paths.
- Updated release version to `0.7.0-qs-test` (21) and workflow checks for both behavior-hook classes.
- Verified staging branch has no Actions runs. No compile, APK build, or device test has been run yet.
- Remaining limitation: available-page-specific renderer/state path is not independently mapped; the shared SpannableGrid path will log if the page uses it, while Add/Remove bounds integration is in place.


#### Change Log

### 2026-12-26 — Release APK workflow and first installable rework artifact
- Added `.github/workflows/android-test-apk.yml` to run host regression checks, release unit tests, Android release assembly, pinned test signing, APK metadata/Xposed verification, and artifact upload.
- First run `51847037342` passed Gradle release build but failed during pinned-key validation. Corrected key retrieval and compiled resource scope verification.
- Second run `51847193462` passed and uploaded a signed APK. Improved the checksum output so the sidecar works after artifact extraction.
- Final run `51847424722` passed all stages and uploaded artifact `17872825542`.
- Downloaded final APK and independently verified the portable SHA-256 sidecar and APK ZIP integrity. APK SHA-256: `26618854078946fb9b277876c63a5055fb09755cdda2946c43ed484bc464b354`.
- This is a packaging/LSPosed smoke-test APK only. No Quick Settings hooks are installed and no phone behavior has been verified.
- Next action: user-side install/LSPosed recognition check; then continue with the first behavior-changing Quick Settings hook slice.

 User correction: prioritize early device-testable APKs
- User clarified that previous host-side tests/builds did not justify claiming the One UI 8.5 behavior was fixed or functional on-device.
- Reclassified host tests and CI as preliminary regression checks only; the user's actual device testing is the decisive verification.
- Changed milestone order: produce an installable test APK after the first coherent behavior-changing hook slice, rather than delaying delivery until the host lab covers every lifecycle path.
- Restricted active bug-fix scope to the three persistent failures: resize affordance/behavior, tiles beyond four columns, and available-tiles/Add/Remove behavior.
- Retain old `main` implementation for reference; do not treat its green CI or build output as proof of phone-side operation.
- Next action: implement a small real SystemUI hook slice, build it, and begin the user-device feedback cycle with exact APK/commit identification.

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

