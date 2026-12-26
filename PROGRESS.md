# Project Progress

## Latest Update — 2026-12-27 — Combined empty QuickTileBox and Multi-SIM early-gate correction

- **Trigger:** Vector archive `Vector-logs-release-20261227-060335.zip`, SystemUI PID 22323, 06:00:47–06:03:xx, built from `ab4d5967a358bd25cfb80641bc89b13d02a32aa2`.
- **Confirmed QuickTileBox issue:** AVAIL_SNAP showed no QuickTileBox in Available Tiles, while the empty QuickTileBox remained in the selected panel as a 4x1/5x1 outer item. Its child visibility predicate returning false did not release the parent grid span; updateItemHeightAndPadding continued running.
- **Confirmed Multi-SIM issue:** the captured edit state is `f$2`, `f$3` and `f$11` are AnimationState objects, but the earlier R8 skip branch reads Boolean `f$17` and skips ResizeHandle when true. The prior hook only targeted the later GridTileItem.isResizeEnabled() gate, which never ran. The prior current-span probe also read a model field rather than the live QSPanelItem wrapper.
- **Implementation:** empty QuickTileBox wrappers are filtered from portrait selected items on load, updateQsPanelItems, edit entry/exit, commitDataChanged completion, and save. Populated/unknown boxes are preserved. Empty placeholders are excluded from TILE_DROP identity diffs. TILE_BOX_MUTATION emits before/after QuickTileBox geometry and every selected tile ID plus x,y,w,h when its membership, position, size, or inner count changes. The adapter pins only positively identified empty boxes using Collection semantics consistent with the runtime count.
- **Multi-SIM:** the exact f\$17 State getter is hooked by receiver identity and its true return is scoped false only inside the portrait Multi-SIM edit lambda, allowing the native isResizeEnabled predicate and ResizeHandle branch to execute. No captured State is mutated. Multi-SIM max width is explicitly set to selected portrait columns; current span and position are read from its selected QSPanelItem wrapper.
- **Preserved:** nested outer/inner StateFlow observer and flattened readonly fallback, selected-column Available Tiles renderer, sentinel preservation, GridStore 5x5/5x10 behavior, pinned AOSP test-key release signing, SystemUI process scope. Landscape panel remains stock. No unrelated files are included.
- **Source commit:** `92b7990a566d269b677ad9bcd48dbd937fc508ff` on `qs-fixes-2-staging`; one combined implementation commit, not staged A/B/C builds.
- **CI history:** first host-only attempt `52018550162` exposed an outdated build-metadata assertion. Run `52018785165` passed the 47 host tests and Gradle build/unit-test step, then stopped in the workflow summary echo because `$17` was double-escaped under `set -u`. The workflow escaping was corrected; no APK from those earlier attempts was used.
- **Final CI success:** run `52018964581`, branch head `34cc0f0bdd4983618c3c35cc70b82c8551e95d95`, completed successfully. All **47 focused host tests passed**. `./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease` reported `BUILD SUCCESSFUL in 30s`. Fixed AOSP test-key signing, apksigner verification, manifest/Xposed/DEX checks, and artifact upload passed.
- **Signed artifact:** Actions artifact ID `17939652104`; archive `qs-grid-rework-test-34cc0f0bdd4983618c3c35cc70b82c8551e95d95.zip`, 71,814 bytes, SHA-256 `684174565841f91030a1dca15ed6794f601d7cb31cb9f72a51775ce35368d23f`. It contains a 156,303-byte `app-release.apk` with SHA-256 `45cc4098f9e91375228b9641e3d40d202cb5a647a118897e3f12802ce5122ccd`; `sha256sum -c app-release.apk.sha256` returned OK.
- **Signing/build metadata:** application ID `io.github.hyeokyoo.tabqp`, version `0.7.0-qs-test (21)`, min SDK 34, Xposed scope `com.android.systemui`; fixed AOSP development certificate SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`.
- **Device verification:** pending. CI proves host tests/build/package/signing only, not SystemUI runtime behavior. Next phone run must verify empty QuickTileBox is removed from selected layout after edit exit and does not widen; `TILE_BOX_MUTATION` shows full before/after item IDs and x,y,w,h; Multi-SIM logs `MULTISIM_PRE_RESIZE_GATE`, reaches `MULTISIM_PREDICATE` and `ResizeHandle`, reports max 5x1 plus actual `panelSpan`; landscape remains stock.

---

## Latest Update — 2026-12-27 — Correct nested QS flow and native Multi-SIM resize gate

- **Trigger:** Vector archive `Vector-logs-release-20261227-053914.zip`, SystemUI PID 4825, 05:37:45–05:39:09, source SHA `8b5c6d83e2f39e3eaf3d47023f1b00c498215c23`.
- **Confirmed regression:** direct-list `_qsPanelItems.getValue()` rejected its actual inner-flow payload at 05:37:47.878. That one false assumption disabled edit-time normalization, update/save snapshots, QuickTileBox wrapper lookup, and Multi-SIM committed-span capture.
- **DEX correction:** `PanelItemStoreImpl.<init>()` creates an inner `StateFlowImpl<List<QSPanelItem>>` and stores it inside an outer `StateFlowImpl` at `_qsPanelItems`. `updateQsPanelItems(List)` reads the outer value and writes to the inner flow. The public `qsPanelItems` is a flattened `ReadonlyStateFlow` whose `$$delegate_0` exposes the current List. The observer now attaches to the outer flow before payload validation, binds/rebinds the inner writer, tolerates null/non-list initial payloads, and uses the flattened public flow as a read fallback.
- **Multi-SIM DEX correction:** parent `QuickSettingGridTile-fBywRag` supplies lambda `f$2` from `EditModeViewModelImpl.editMode.collectAsStateWithLifecycle`. `f$3` is the Float animation State (runtime `AnimationState`); `f$11` is another State. The actual gate is `GridTileItem.isResizeEnabled()`: false skips `ResizeHandleKt.ResizeHandle-*`. The override is scoped to Multi-SIM inside the same portrait lambda invocation after the captured edit-mode State is true. No captured State is mutated.
- **QuickTileBox:** wrapper and overlap resolution now use the nested selected-list flow and flattened fallback. `AVAIL_SNAP` additionally reports `QuickTileBoxCount` and IDs, without altering coordinates or repacking sentinels.
- **Preserved:** SystemUIApplicationImpl latch, one QSGrid prefix, real SystemUI caller filtering, selected five-column Available Tiles renderer argument, untouched (-1,-1) sentinel positions, and already-correct 5x5/5x10 GridStore writes.
- **Final implementation commit:** `ab4d5967a358bd25cfb80641bc89b13d02a32aa2` on `qs-fixes-2-staging`; one combined source build, no split A/B/C APKs. It includes the nested-flow registration fix, tolerant list reader, real Multi-SIM predicate gate, and QuickTileBox Available Tiles identity probe. Host-test/workflow assertion corrections were amended into this same implementation commit.
- **CI verification:** run `52014759528` completed successfully. All 44 focused host tests passed; `./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease` completed with `BUILD SUCCESSFUL`; pinned AOSP test-certificate signing, `apksigner` verification, manifest/privacy/resource/DEX checks, SHA-256 generation, and artifact upload passed.
- **Signing:** certificate SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc` (the pinned fixed AOSP development test certificate).
- **APK:** SHA-256 `73a633ad97033461a0d8feee4cb67e293ee75ffa85abed6bfc582a78b9c40ae9`. Artifact `17937724463`, `qs-grid-rework-test-ab4d5967a358bd25cfb80641bc89b13d02a32aa2.zip` (68,699 bytes), contains the signed APK, checksum sidecar, and `BUILD-INFO.txt`. APK package is `io.github.hyeokyoo.tabqp`, version `0.7.0-qs-test (21)`, min SDK 34, Xposed scope `com.android.systemui`.
- **Device verification:** not yet performed. The new combined build is ready for one phone test; no on-device claim is made for nested-flow runtime behavior, Multi-SIM resizing, QuickTileBox position/visibility, or tile preservation.

---

# Project Progress

## Latest Update — 2026-12-27 — Combined Vector 0.7.0-qs-test(21) regression correction

- **Base:** `qs-fixes-2-staging` at `7680deac06bad235e4f84aa7ada923f2c1527d1c`, matching the logged BuildInfo SHA `a18d465f2f8cc7775224befbad100a1075ee405f`. The old `main` branch was not modified.
- **Vector evidence:** inspected `Vector-logs-release-20261227-045115.zip` and the supplied One UI 8.5 `SystemUI.apk`. The trace showed the empty QuickTileBox native predicate returning visible, Multi-SIM max width remaining 4, Available Tiles' snapshot reporting the original renderer width before its existing argument rewrite to 5, false TILE_DROP records for list growth, and no reliable inner-list StateFlow decrease observation.
- **Multi-SIM DEX correction:** `SpannableGridTileKt$$ExternalSyntheticLambda3` captures `f$2` as edit-mode MutableState, `f$3` as the Float animation State (runtime AnimationState), and `f$11` as the Boolean early-exit gate. The former source wrongly forced `f$3` through a Boolean getter. The combined correction targets only identity-matched `f$11`, leaves `f$3` untouched, and verifies that MultiSimPreferredBar inherits the concrete `GridTileItem.resizeConstraints(int)` default rather than declaring its own max-width override. The native Multi-SIM default span remains 4x1; BuildInfo reports that valid default instead of `MISSING`.
- **Available Tiles:** kept the working `TileContent` argument-3 override. The snapshot is now taken after argument replacement and reports original/effective renderer columns. Sentinel coordinates such as `(-1,-1)` are counted but excluded from bounds calculation and left unchanged.
- **QuickTileBox:** the portrait native empty-visibility predicate forces false whenever innerCount is zero, including edit-mode transitions. Its probe resolves the selected `QSPanelItem` wrapper and reports actual position and overlapping neighbors. An empty panel-item insertion is reported as hidden, not shown.
- **List replacement / save comparison:** DEX confirms `_qsPanelItems` is a single `StateFlowImpl<List<QSPanelItem>>`; `qsPanelItems` is the read-only wrapper. `mapNotNullQsPanelItems`, `mapQsPanelItems`, and `updateItem` all funnel through `updateQsPanelItems(List)` and its `_qsPanelItems.setValue(List)` write. `QuickSettingSceneViewModel.commitResizeTiles()` and `reorderTiles(...)` also reach that setter. `arrangeLandscapeTiles()` writes separate landscape-arrangement state, not the active `_qsPanelItems` list. The observer snapshots the direct List payload on every relevant StateFlow writer, and `readCurrentPanelItems()` performs exactly one `getValue()`. Every decrease is compared as a multiset of real tile identities (stable unique key/spec, or per-object identity hash as a last resort) and reports before/after IDs, positions, spans, and sizes. No `identity diff unresolved` placeholder remains. The save boundary compares persisted `type|spec` identities (including QuickTileBox) against the Samsung-filtered live list; growth alone does not trigger TILE_DROP.
- **Diagnostic cleanup:** Application latch resolves `ApplicationInfo.className` and uses the DEX-verified `com.android.systemui.application.impl.SystemUIApplicationImpl` fallback; caller traces skip VMStack, Xposed/Vector bridges, reflection, and short obfuscated hook trampolines; duplicate `QSGrid:` message prefix removed.
- **Scope:** all SystemUI hooks remain portrait-only; landscape remains stock. This is one combined source change set, not sequential A/B/C builds.
- **Final source/build commit:** `8b5c6d83e2f39e3eaf3d47023f1b00c498215c23` on `qs-fixes-2-staging`, directly parented to the base above. This commit contains the complete combined source changes and corrected shell-escaped Build-Info labels; no separate feature builds were produced.
- **CI verification:** run `52011635726` completed successfully. All 41 focused host tests passed; `./gradlew clean testReleaseUnitTest assembleRelease` completed with `BUILD SUCCESSFUL`; pinned AOSP test-certificate signing, `apksigner verify --verbose --print-certs`, manifest/privacy/resource/DEX checks, APK SHA-256 generation, and artifact upload all passed. Certificate SHA-256: `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`. Signed APK SHA-256: `5023dc3b582df11be3d568289302369b4ed972a21269a8c090a387a3e12aa4b0`.
- **Artifact:** workflow artifact `17935604563` (`qs-grid-rework-test-8b5c6d83e2f39e3eaf3d47023f1b00c498215c23.zip`, 67,628 bytes) contains the signed `app-release.apk`, checksum sidecar, and `BUILD-INFO.txt`. Build identity is `io.github.hyeokyoo.tabqp`, version `0.7.0-qs-test (21)`, min SDK 34, Xposed scope `com.android.systemui`.
- **Device verification:** not yet performed. The combined build is ready for one phone test; no claim is made that the runtime behaviors or performance have been proven on-device.

---

## Previous Update — 2026-12-26 — Combined portrait QS build verified and signed; subsequent Vector trace exposed probe regressions

- **Implementation commit:** `a18d465f2f8cc7775224befbad100a1075ee405f` on `qs-fixes-2-staging`. This is the single combined implementation plus a compile-visibility correction; no sequential Build A/B/C split was used. The failed first CI attempt caught package-helper visibility errors; the fix is included in the final tested commit.
- **User correction preserved:** Build A did not stop on-device tile disappearance. Its zero-`DROP` output was an observer blind spot, not a stability pass. This combined build expands observation to the backing list StateFlow and the mapper that can filter items before the public setter.
- **Tile removal paths:** DEX-verified targets are `PanelItemStoreImpl.updateQsPanelItems(List)`, `PanelItemStoreImpl.mapNotNullQsPanelItems(Function1)`, and the exact `PanelItemStoreImpl._qsPanelItems` StateFlow instance. Identity-scoped hooks observe `StateFlowImpl.setValue`, `tryEmit`, `compareAndSet`, and `updateState`; the mapper proxy records every null return with lambda identity and tile geometry. The update setter compares old and incoming lists unconditionally. The save boundary emits the same `TILE_DROP` format. Multi-SIM and transient QuickTileBox are excluded from persisted-list signature comparison.
- **Available Tiles:** DEX-verified source is `AvailableGridTilesKt.TileContent(..., List, SpannableGridState, int, ...)`; argument 3 is passed as the `SpannableGrid` column count. The hook supplies selectedColumns only for the active portrait/non-landscape panel and keeps the exact original item-list reference. One-shot `AVAIL_SNAP` samples eight coordinates while calculating maxX+W over the full list.
- **QuickTileBox:** Samsung's native `QuickTileBoxKt.QuickTileBox$lambda$0(State)` empty-visibility decision remains authoritative. Only populated outer wrappers expand. The layout engine prioritizes the wrapper and uses `GridLayout.nearestFree` collision placement to move intersecting neighbors; the inner tile collection and native renderer are unchanged. Empty wrappers keep native geometry. The update path avoids expansion during active drag and outside portrait/non-landscape.
- **Multi-SIM:** The actual DEX gate is `SpannableGridTileKt$$ExternalSyntheticLambda3.invoke(Object,Object)`. Its captured `f$2` MutableState and `f$3` read-only State gate the handle before `GridTileItem.isResizeEnabled()` / `ResizeHandleKt.ResizeHandle-*`. Only for a MultiSimPreferredBar in portrait edit mode, outside drag, does the hook temporarily set f$2 true and force the identity-matched f$3 getter false; f$2 is restored after composition. The unused generic predicate remains only as a protected fallback. Resize constraints retain a three-column minimum and widen only stock maxima of at least four columns.
- **Lifecycle and diagnostics:** `Prefs.portraitColumns()` waits until Application is available and latches once per SystemUI process; `SystemUIApplication.onCreate` triggers the latch and BuildInfo. GridStore syncing verifies that `GridStoreImpl.panelItemStore` belongs to the active panel store. Save-scope detection uses ThreadLocal state, not a stack walk in the containment hot path. One-shot diagnostics include BuildInfo, TILE_DROP, MAP_NULL, TILE_BOX, GRID_SIZE_WRITE, AVAIL_SNAP, RESIZE_MATRIX, MULTISIM_HOOK, MultiSim constraints, and BOUND_REJECT.
- **CI run 51918458903:** [completed successfully](https://github.com/a231s564d897w/8.5/actions/runs/51918458903) for commit `a18d465f2f8cc7775224befbad100a1075ee405f`. Focused host regression checks, `testReleaseUnitTest`, `assembleRelease`, pinned AOSP testkey signing, and artifact upload all passed.
- **Signed artifact:** GitHub artifact `qs-grid-rework-test-a18d465f2f8cc7775224befbad100a1075ee405f`, ID `17900791273`, ZIP service SHA-256 `0427acecf207c1f33e493cefbdb0c1fc69164df497de6d273c0ead9059b405b4`. Extracted APK size is 144,015 bytes and its SHA-256 is `fbef352edce7cae8c5dde0de0ccf19bd6b5908cf4df2a6cf50c1fd33679a0c8d`; it matches both `app-release.apk.sha256` and `BUILD-INFO.txt`. Build metadata records the pinned AOSP development certificate SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`. CI signing and upload passed; local `apksigner` was unavailable for a second independent signature check.
- **Device status:** no installation or runtime test has occurred. One combined phone test remains required: move an ordinary tile to x=4, save/exit edit/restart SystemUI; verify no TILE_DROP/MAP_NULL and all tiles remain; verify empty and populated QuickTileBox hide/show and collision behavior; verify Available Tiles fills selected columns without recomposition spam; verify Multi-SIM handle, bounds, and persisted span.
- **Repository:** implementation is on `qs-fixes-2-staging`; `main` remains at `3a2c1ddc1a0996a15153ffb61e315faf9c84dfb2` and was not modified. No merge was made to `main` or `rework`.
- **Status:** DEX audit / combined source / host regression checks / Android unit tests / release build / AOSP testkey signing / artifact / SHA-256 verification = PASSED. Device runtime = PENDING.

## Latest Update — 2026-12-26 — Build A passed and signed stability APK verified

- **Build A source commit:** `aa33eeab4143a41e893332228fdc71e8a1a188bf` on `qs-fixes-2-staging`.
- **SystemUI DEX chain:** `QuickSettingSceneViewModel$commitDataChanged$1.invokeSuspend` reads `qsPanelItems`, excludes only `QuickControlBar` and `MultiSIMPreferred`, then calls `SaveEventCoordinatorImpl.saveTiles`. It has no 4-column bounds/containment filter. `PanelItemStoreImpl.updateQsPanelItems(List)` only writes its supplied list to the StateFlow. `mapNotNullQsPanelItems(Function1)` filters null mapping outputs before calling that setter.
- **Build A diagnostics:** the setter hook snapshots the actual existing list and checks the StateFlow value after update. It logs count reductions and disappearances of QuickTileBox / x=4 / width>4 items, including id/spec/geometry and caller stack. The DEX-mapped commitDataChanged save boundary separately compares the live panel against the exact list passed to saveTiles, exempting only the two confirmed Samsung filters. The deleteItem hook logs its accepted target; the resulting async item removal is confirmed by the store-setter observer.
- **GridStore proof:** after a StateFlow write is changed from stock width 4 to selected width, readback now emits one explicit positive verification line. QuickTileBox portrait spans remain capped at stock four; automatic full-width widening is not enabled.
- **Feature isolation:** the Available Tiles row-major input repacker/helper/tests are removed from this build; the existing Available Tiles renderer scope is retained. Multi-SIM resize-limit/affordance changes are not part of Build A. Build B and Build C remain deferred.
- **CI run 20:** [completed successfully](https://github.com/a231s564d897w/8.5/actions/runs/51900975068) at `aa33eeab4143a41e893332228fdc71e8a1a188bf`. QS Lab host checks, `./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease`, signing, and artifact upload passed.
- **Artifact:** `qs-grid-rework-test-aa33eeab4143a41e893332228fdc71e8a1a188bf`; GitHub artifact ID `17893204817`; artifact SHA-256 `4a52c74d95b9ef9faf818d1572fde8b929efd974910b5df59c161195f9e0fedc`.
- **Signed APK:** SHA-256 `95d656bcc2b314c66f135ec90fbe6367980d4d635eae99c8dccc70f9e52d83ae`; size 119,437 bytes. The extracted APK hash matches its included checksum. The build metadata records the fixed AOSP development certificate SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`.
- **Device pass criterion:** one ordinary single-span tile placed at x=4 must drag/reorder, save, survive edit exit, and survive SystemUI restart without any DROP logs. No device installation or runtime test has occurred yet.
- **Repository:** `main` and `rework` remain untouched; no merge has occurred.
- **Status:** DEX AUDIT / BUILD A SOURCE / HOST TESTS / GRADLE TESTS / RELEASE BUILD / SIGNING / ARTIFACT = PASSED. DEVICE RUNTIME = PENDING.


## Latest Update — 2026-12-26 — Build A stability/eviction isolation prepared for CI

- **DEX call-chain result:** `QuickSettingSceneViewModel$commitDataChanged$1.invokeSuspend` reads the current `qsPanelItems`, filters only `QuickControlBar` and `MultiSIMPreferred`, then passes the remaining list to `SaveEventCoordinatorImpl.saveTiles`. It contains no four-column bounds validation. `PanelItemStoreImpl.updateQsPanelItems(List)` itself only writes the supplied list to its StateFlow.
- **Upstream store writers:** the DEX shows `mapNotNullQsPanelItems(Function1)` filtering null mapping results before calling `updateQsPanelItems`. Other setters are called by Add, `eliminateEmptyLines`, `commitResizeTiles`, `reorderTiles`, and QuickTileBox operations. `deleteItem(String)` launches an asynchronous coroutine that filters the requested ID, then calls `eliminateEmptyLines`; actual list changes are therefore logged at the store setter, while the delete hook logs the accepted request separately.
- **Build A source:** `PanelItemStoreImpl.updateQsPanelItems` now snapshots the old StateFlow list and verifies the applied list after the setter returns. It logs only a count decrease or disappearance of QuickTileBox / an item previously at x=4 / an item wider than four columns, including item class/id/spec/geometry and caller stack. The old cross-save candidate diff was removed.
- **Save boundary:** when the DEX-mapped `commitDataChanged.invokeSuspend` calls `saveTiles`, the current store list is compared against the passed save list after exempting only Samsung's two confirmed filtered classes. Unexpected missing entries are logged separately.
- **GridStore evidence:** a one-time diagnostic is added after StateFlow readback verifies a stock 4-column width write was rewritten to the selected width. The existing writer hook remains scoped to the active GridStore flow.
- **QuickTileBox:** portrait adapter behavior remains capped at the stock four-column span. No automatic widening was re-enabled.
- **Feature isolation:** Available Tiles input-list row-major rewriting and its helper/tests are removed from this pass; the existing renderer scope remains unchanged. Multi-SIM resize affordance work is not modified. Those tasks are deferred to Build B and Build C respectively.
- **Build gate:** QS Lab host checks and `./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease` are triggered by the staging push. APK/signing/artifact status is pending.
- **Status:** DEX CALL CHAIN AUDITED / BUILD A SOURCE PREPARED / CI NOT YET VERIFIED / DEVICE TEST PENDING. Build A pass criterion remains a regular tile at x=4 surviving drag, save, edit exit, and SystemUI restart with zero drop logs.


## Latest Update — 2026-12-26 — Isolation build passed and signed APK verified

- **Source commit:** `d4f3acf9d4c142d7639d8f34c09da3ae8c280d88` implements the reorder boxing guard, QuickTileBox four-column cap, detailed save-shrink item diagnostics, and Available Tiles row-major list repack.
- **Test-contract commits:** `557973f2006829b3b26d6e97b970b8290d2658e6` updates QS Lab host expectations; `43830db7737e9fcc77de42743351a32b5204e5ab` updates the two outdated JUnit QuickTileBox expectations. The second run cleared the complete test/build gate.
- **CI run 19:** [completed successfully](https://github.com/a231s564d897w/8.5/actions/runs/51865430395) on `qs-fixes-2-staging` at `43830db7737e9fcc77de42743351a32b5204e5ab`. Focused QS Lab checks, `./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease`, fixed-certificate signing, and artifact upload all passed.
- **Artifact:** `qs-grid-rework-test-43830db7737e9fcc77de42743351a32b5204e5ab`, GitHub artifact ID `17878349405`, digest `sha256:984bd23347e0c2d98107b72c9785fd41e54655904de5a08d3b9ee2bc149fddad`.
- **Signed APK:** SHA-256 `50ba97bd8bc6ac07b9c104c1288affee2a7708a6674449d939d6cdf493b7f161`; size 119,437 bytes. The independently computed APK checksum matches the artifact's `app-release.apk.sha256`; APK file type reports an Android package with an APK Signing Block. Build metadata reports the fixed AOSP development certificate SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`.
- **Behavior scope:** QuickTileBox portrait outer span remains at four until a collision-safe expansion policy exists; Available Tiles input QSPanelItems are repacked row-major before grid cell construction; save-shrink diagnostics include class/key/geometry/caller stack. Device behavior remains unverified.
- **Multi-SIM:** installed DEX maps MultiSimPreferredBar to a dedicated `MultiSIMPreferredBarKt.MultiSimPreferredBar` composable that bypasses the generic resize-enabled predicate and ResizeHandle branch. This build does not claim to fix that affordance.
- **Repository:** latest branch head is `43830db7737e9fcc77de42743351a32b5204e5ab` before this documentation-only checkpoint. `main` and `rework` remain untouched; no merge or device installation has occurred.
- **Status:** SOURCE / HOST TESTS / GRADLE UNIT TESTS / RELEASE BUILD / SIGNING / ARTIFACT UPLOAD = PASSED. PHONE RUNTIME = UNVERIFIED. MULTI-SIM RESIZE-HANDLE FIX = OPEN.


## Latest Update — 2026-12-26 — QS failure-isolation source pass prepared

- Reorder GridStore sync: IntSize.box-impl(long) is now resolved explicitly and required at install time for GridStore bounds and native reorder hooks. The size mutation helper fails with a descriptive initialization error rather than invoking a null Method. This addresses the identified null boxing-method failure path; device confirmation is required.
- QuickTileBox isolation: portrait GridTileDataAdapter and QSPanelItemAdapter no longer mark the outer QuickTileBox span as automatically full-width. Its span is capped at Samsung's stock four columns while GridLayout collision handling places displaced items into free cells instead of overwriting geometry.
- Save-shrink diagnostics: when saveTiles item count decreases, snapshots are compared by tile class and stable key. The log reports removed item class, id/spec, x, y, width, height, and caller stack; unresolved identity differences are explicitly identified.
- Available Tiles reflow: DEX confirms AvailableGridTilesKt.TileContent receives its QSPanelItem list before creating SpannableGrid cell data. A span-aware row-major first-fit repacker is added at that first-list input boundary. It preserves list order, span widths/heights, and total item count.
- Multi-SIM DEX correction: the previous note that the generic interface predicate is part of the Multi-SIM path was incorrect. SpannableGridTileKt.QuickSettingGridTile dispatches MultiSimPreferredBar to a dedicated MultiSIMPreferredBarKt.MultiSimPreferredBar composable; the generic GridTileItem.isResizeEnabled() and ResizeHandle calls are later in the generic path and were not observed firing for Multi-SIM. This pass maps the actual branch but does not claim the resize affordance is fixed.
- Regression coverage: row-major packing/spans and QuickTileBox width capping tests are added. The release workflow metadata is corrected to describe this isolation build and its still-open Multi-SIM affordance.
- Status: SOURCE BLOBS PREPARED / NOT YET COMMITTED / BUILD NOT STARTED / DEVICE RUNTIME UNVERIFIED / MULTI-SIM RESIZE-HANDLE FIX STILL OPEN.


> This file is the current, compact continuity checkpoint. Read it before starting work and verify its latest edit against GitHub branch history. **Always place the newest update immediately below the title, at the top of this file. Never make the user scroll to the bottom for current progress.** Keep older entries below as history.

## Latest Update — 2026-12-26 — DEX audit and selected-width fixes built into signed APK

- **Target APK:** inspected uploaded `SystemUI.apk` (113,024,672 bytes; SHA-256 `6349e620b3e0eacd35f85b24b07634317b35d37dacfd479ecfa70ba54e933758`). It contains `classes.dex` through `classes5.dex`, so static DEX analysis is available directly; no embedded ODEX/VDEX companion is needed.
- **CI run 16:** [completed successfully](https://github.com/a231s564d897w/8.5/actions/runs/51863252776). Focused QS Lab host checks, `testReleaseUnitTest`, `assembleRelease`, signing, and artifact upload all passed.
- **Artifact:** `qs-grid-rework-test-e096503fd4e83a5febaa1174c40a7441c90c95ee`; artifact digest `sha256:39f88ec7f878fecd0b2fbed83e54ae150354b6f46a47b87a7800c730c5e9bba1`. APK SHA-256 verified against the included checksum: `3e88ea6826295dfb7ed2806f7d54e590e8239b77ddcc1f5b70ca1884bf1b4e66`.
- **DEX width matrix:** the portrait load postprocessor and `LoadEventCoordinatorImpl.loadTilesAsScreenType` both had 4/8 width branches; the latter could discard tiles after postprocessing. `QuickSettingSceneViewModel.canPlaceTopLeft(Spannable)` also used 4/8 for empty-space placement. These three paths now receive selected-width handling in their respective scopes.
- **Other paths:** Add commit `QuickPanelViewModelImpl.commitAddTile-3UiIcl8` uses GridStore bounds; Remove is `QuickSettingSceneViewModel.deleteItem(String)`; reorder uses an explicit width argument (its literal 4 is an enum switch, not a width gate); drop/resize use active GridStore geometry. QuickTileBox's default outer span is normalized full-width, while its internal `QuickTileBoxGridKt` renderer remains untouched.
- **R8 mapping:** lambda classes present are `QuickSettingTileGridKt$$ExternalSyntheticLambda0,1,2,3,4,5,6,8,9,11,12,14`. Lambda4 captures the scene VM in `f$0`, a long in `f$1`, receives an `Integer` through `invoke(Object)`, and writes `GridStoreImpl._currentGridSize` via `StateFlowImpl.updateState(Object,Object)`. Only the GridStore initializer and lambda4 directly access that field in the inspected DEX.
- **Available Tiles:** `AvailableGridTilesViewModelImpl` has its own available-item state; `AvailableGridTilesKt.TileContent` owns the separate `SpannableGridState` and passes initial width 8 to the shared renderer. Hooks are scoped to main QuickSettingTileGrid and this TileContent path, with portrait and non-LANDSCAPE guards; QuickTileBox is separate.
- **Multi-SIM:** `GridTileItem.isResizeEnabled()` is a concrete interface default returning true for `MultiSimPreferredBar`; the editor composable calls it before rendering `ResizeHandle`. No separate type exclusion was found. The hook targets the interface default directly.
- **Diagnostics:** save-list item-count shrink is logged; the load filter logs every case where a tile fitting selected bounds would otherwise be rejected or where an in-bounds tile is adjusted.
- **Repository:** all source changes are committed directly to `qs-fixes-2-staging`. `main` remains untouched; staging is ahead of `rework` with no divergence. No merge or device installation has occurred.
- **Status:** TARGET DEX AUDIT / SOURCE IMPLEMENTATION / HOST TESTS / GRADLE TESTS / APK BUILD / SIGNING = PASSED. DEVICE RUNTIME BEHAVIOR = UNVERIFIED; next step is install and test this APK on the target phone.

## Latest Update — 2026-12-26 — DEX width audit integrated; staging APK build passed

- CI run **15** on commit `9e154ca34d0e585501d0eefba5540bf8c83960a0` completed successfully: focused QS Lab host regression checks, `testReleaseUnitTest`, `assembleRelease`, fixed-certificate signing, and artifact upload all passed.
- Uploaded artifact: `qs-grid-rework-test-9e154ca34d0e585501d0eefba5540bf8c83960a0` (artifact SHA-256 digest `ce986d251cf2da24b00534b768bfc9e675b2878f375b465e6aa8af487a78959c`). [Workflow run](https://github.com/a231s564d897w/8.5/actions/runs/51863014506). This is a CI-built APK artifact, not a device-tested result.
- **Target DEX width matrix:** `TileLoadPostprocessorKt.processPostLoad` and `LoadEventCoordinatorImpl.loadTilesAsScreenType` both contain PORTRAIT=4 / other-screen=8 paths; the latter's filtered list is now replaced by selected-width-validated panel geometry. `QuickSettingSceneViewModel.canPlaceTopLeft(Spannable)` also selects 4/8 before `TilePackingKt.buildPreciseEmptySpaces$default`; a ThreadLocal-scoped hook now supplies selected columns only during that Add-placement call.
- **Other operations:** `QuickPanelViewModelImpl.commitAddTile-3UiIcl8` uses GridStore bounds; `QuickSettingSceneViewModel.deleteItem(String)` is the actual Remove path; `ReorderViewModelImpl.reorderTiles` receives width as an argument (its literal 4 is a PushDirection enum switch, not a grid-width check); drop/resize use active GridStore geometry. The QuickTileBox constructor's default span of 4 is normalized to selected full width, while its separate internal `QuickTileBoxGridKt` renderer is not hooked.
- **R8 mapping:** this APK contains `QuickSettingTileGridKt$$ExternalSyntheticLambda0,1,2,3,4,5,6,8,9,11,12,14`. Lambda4 is the grid-size publisher: `f$0` is `QuickSettingSceneViewModel`, `f$1` is a long, and `invoke(Object)` receives an `Integer` width before writing `GridStoreImpl._currentGridSize` through `StateFlowImpl.updateState(Object,Object)`. The only direct field accessors found are the GridStore initialization and this lambda4 method.
- **Available Tiles:** its ViewModel has separate available-item state; `AvailableGridTilesKt.TileContent` creates/uses a separate `SpannableGridState` and calls the shared renderer with initial width 8. Renderer and focus hooks are now scoped to the main grid and this TileContent path, with portrait / non-LANDSCAPE guards. QuickTileBox uses a different renderer and remains excluded.
- **Multi-SIM:** `GridTileItem.isResizeEnabled()` is a concrete interface default that returns true for `MultiSimPreferredBar`; the editor lambda calls it before `ResizeHandle`. No separate type exclusion was found. The hook now targets this interface default directly.
- **Diagnostics:** each load logs when Samsung's 4-column filter rejects an item that fits selected width or normalization adjusts an in-bounds item; save-list item-count shrink logs are enabled.
- **Branch:** `qs-fixes-2-staging`, 41 commits ahead of `rework`, 0 behind. `main` is untouched. No merge or device test has occurred.
- **Status:** TARGET DEX AUDIT COMPLETE FOR THE MAPPED QS GRID PATHS / SOURCE FIXES COMMITTED TO STAGING / CI HOST TESTS + GRADLE TESTS + APK BUILD + SIGNING PASSED / PHONE RUNTIME UNVERIFIED.

## Latest Update — 2026-12-26 — StateFlow reflection fix built; Add placement width added

- CI run **14** on `qs-fixes-2-staging` passed the focused QS Lab checks, `testReleaseUnitTest`, `assembleRelease`, signing, and artifact upload. It includes the `IntSize.box-impl(long)` initialization required by the StateFlow writer correction.
- A second pass over the DEX constants found an additional Add-path width check in `QuickSettingSceneViewModel.canPlaceTopLeft-Bjo55l4(Spannable)`: it selects 4 columns for PORTRAIT / 8 otherwise before calling `TilePackingKt.buildPreciseEmptySpaces$default(int,List)`.
- Commit `9e154ca34d0e585501d0eefba5540bf8c83960a0` adds a ThreadLocal-scoped hook around `canPlaceTopLeft` and widens only that call's empty-space packing width. Other TilePacking callers remain untouched.
- CI run **15** was triggered for this Add-placement correction; its host checks, Gradle tests/build, signing, and artifact upload are pending.
- The Add audit is now: placement calculation uses selected width; `commitAddTile` receives selected GridStore bounds. Remove remains `QuickSettingSceneViewModel.deleteItem(String)`.
- No merge to `rework`, no change to `main`, and no phone runtime test has occurred.

## Latest Update — 2026-12-26 — First staging build passed; runtime reflection correction queued for rebuild

- CI run **13** on `qs-fixes-2-staging` completed successfully: focused QS Lab host checks, `testReleaseUnitTest`, `assembleRelease`, fixed-certificate signing, and artifact upload all passed.
- Run 13 artifact: `qs-grid-rework-test-bbfb7fcc21458a14e587e8d06999a5ea023a4c54`. This confirms build/test/signing only; it is not a phone runtime result.
- Follow-up review found the new StateFlow writer correction also needs the target Compose `IntSize.box-impl(long)` method initialized. That reflection initialization was added in commit `042ad8fa9f5150a072edd340572730736ceb4e1a`.
- LoadEventCoordinator diagnostics now emit on each load when the stock four-column filter rejects an item that fits the selected width or normalization adjusts an in-bounds tile. Save-list shrink logging remains active.
- A second CI run was triggered by the runtime initialization correction. Its build and artifact are pending; do not use run 13's APK for device testing.
- `main` remains untouched. No merge or device test has occurred.

## Latest Update — 2026-12-26 — Installed SystemUI DEX audit integrated; targeted fixes staged for build

- **Target APK inspected:** user-uploaded installed `SystemUI.apk` is 112 MB and contains `classes.dex` through `classes5.dex`. It contains no embedded `.odex` or `.vdex`; static DEX inspection is available without a separate companion file.
- **GridStore writer audit:** `GridStoreImpl._currentGridSize` is initialized by `GridStoreImpl`; the only other direct field accessor found is `QuickSettingTileGridKt$$ExternalSyntheticLambda4`. In this APK, lambda4's `invoke(Object)` bridge receives an `Integer` column count and calls `StateFlowImpl.updateState(Object,Object)`. The prior staging hook incorrectly treated the argument as `IntSize` and did not cover `updateState`.
- **Load/restore hardcoded width:** `TileLoadPostprocessorKt.processPostLoad` chooses 4 columns for PORTRAIT and 8 otherwise. The existing postprocessor hook bypasses the portrait repack when the saved-width marker is valid.
- **Additional tile-eviction root cause:** `LoadEventCoordinatorImpl.loadTilesAsScreenType` independently checks each `QSPanelItem` against 4 columns for PORTRAIT / 8 otherwise, partitions out-of-range entries, and writes only the accepted list to `PanelItemStoreImpl._portraitPanelItems`. This later filter can still discard tiles after the postprocessor bypass.
- **Add / Remove mapping:** Add is `QuickPanelViewModelImpl.commitAddTile-3UiIcl8(...)`. Remove is `QuickSettingSceneViewModel.deleteItem(String)`, which invokes `QuickPanelViewModelImpl.eliminateEmptyLines` and `PanelItemStoreImpl.updateQsPanelItems`; there is no `QuickPanelViewModelImpl.commitRemoveTile*` method in this target.
- **Reorder / drop mapping:** `ReorderViewModelImpl.reorderTiles(...)` accepts the grid width as an argument; it has no independent four-column width check in the mapped path. Drop/resize use `QuickSettingSceneViewModel.commitDrop*` / `commitResizeTiles` and the active GridStore bounds.
- **Available Tiles mapping:** `AvailableGridTilesViewModelImpl` has its own available-item state; `AvailableGridTilesKt.AvailableGridTiles` creates a separate `SpannableGridState`, and `TileContent` calls the shared `SpannableGrid` renderer with an initial width of 8. The shared renderer has two mapped callers: the main QuickSettingTileGrid and Available Tiles. QuickTileBox uses a separate `QuickTileBoxGridKt` renderer.
- **Multi-SIM UI mapping:** `MultiSimPreferredBar` inherits `GridTileItem` through `IdAssignedGridTileItem`. `GridTileItem.isResizeEnabled()` is a concrete interface default that returns an `instance-of MultiSimPreferredBar` result. `SpannableGridTileKt$$ExternalSyntheticLambda3` calls that predicate before rendering `ResizeHandle`; no separate Multi-SIM type exclusion was found in that handle path.
- **Relevant hardcoded-four audit:** width semantics are confirmed in the two load paths above; `PreferenceDataSourceImpl.loadGridTiles` also constructs a default-width QuickTileBox, which the adapter already treats as full-width. Add, Remove, reorder, drop, and GridStore bounds use native store geometry / explicit width parameters rather than another mapped literal-four gate. Available Tiles starts at 8 columns.
- **Source changes committed directly to GitHub staging:** lambda4 now handles its Integer input; StateFlow writer interception includes `updateState`; the portrait LoadEventCoordinator path captures the original loaded list and replaces the later four-column-filtered list with selected-width-validated geometry; Available Tiles has its own renderer scope and non-LANDSCAPE/portrait guard, while QuickTileBox remains on its separate renderer; Remove now hooks `deleteItem(String)`; save-list shrink and in-bounds rejection/adjustment diagnostics were added; Multi-SIM predicate hook targets the exact `GridTileItem` interface default.
- **Build gate:** the release workflow is being enabled for `qs-fixes-2-staging` so the next source batch runs the QS Lab and `./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease` immediately. No build result is claimed yet.
- **Branch:** `qs-fixes-2-staging`, currently 35 commits ahead of `rework`, 0 behind. `main` remains untouched; no merge or device test has occurred.
- **Status:** TARGET DEX MAPPED / SOURCE FIX BATCH COMMITTED TO STAGING / CI NOT YET RUN / APK NOT BUILT / DEVICE BEHAVIOR UNVERIFIED.

## Latest Update — 2026-12-26 — Runtime handoff implemented in staging; private DEX paths still required

- **Branch:** `qs-fixes-2-staging`; last source HEAD before this documentation commit: `3bb0cca1fe50507af5bbe772e2376360abd3e685`. The branch remains separate from `rework`; no merge or pull request has been created. `main` remains the preserved reference.
- **User-provided 5-column log handoff accepted as the device evidence.** It reproduces the unresolved failures: Multi-SIM has no visible/functioning resize control; tiles at columns 5+ can be evicted; Add/Available Tiles remains four-column; GridStore publisher lambda had zero corrections while stock-width resets were observed; active save lists changed size during the edit session.
- **Resize hook isolation:** the current refactor already wraps resize sub-hooks independently, so absence of `MultiSimPreferredBar.isResizeEnabled()` no longer aborts default-span and committed-span hooks. The missing visual affordance itself is still unresolved; no unsupported method/field has been invented.
- **Multi-SIM span policy tightened:** native default remains 4 columns when no valid committed sidecar exists; a saved custom span is accepted only at 3 columns or wider; invalid 1- or 2-column sidecars fail back to native 4. Resize constraints now widen stock maxima of 4 or more to the selected width, preserve smaller one-/two-column maxima, and enforce the three-column Multi-SIM minimum where the original maximum allows it. Sidecar format marker is v2, so prior invalid saved values are not trusted.
- **GridStore writer interception added:** the active `GridStoreImpl._currentGridSize` MutableStateFlow is captured and its concrete `setValue(Object)`, `tryEmit(Object)`, and `compareAndSet(Object,Object)` write methods are hooked. A stock-width `IntSize(4, rows)` write is rewritten to the selected width only when the receiver is the captured flow belonging to the active portrait `PanelItemStoreImpl`. Corrected caller class/method is logged once per caller. The generated Compose lambda remains an auxiliary path, not the assumed sole writer.
- **Stale-store protection:** GridStore/PanelItemStore ownership is checked when capturing stores, registering the flow, before Add/Remove bound sync, and before reorder/checkInBound writes. A stale/mismatched pair fails closed.
- **Durable-save matching:** live geometry signatures now omit only the dynamic `MultiSimPreferredBar` wrapper, which Samsung does not persist as `GridTileData`; persisted ordinary tile/QuickTileBox geometry remains checked.
- **Preference consistency:** `Prefs` now reads the portrait column setting once per SystemUI process. Settings changes require the module's explicit SystemUI restart path rather than hot-switching the width mid-edit/save.
- **Containment hot path:** replaced per-call stack walking in `GeometryKt.isContainedIn` with a scoped ThreadLocal transaction depth marked around GridStore bounds checks, reorder, Add/Remove, commitDrop, and commitResize calls.
- **Tests added/updated:** host and JUnit cases now cover Multi-SIM default width, proportional custom restore, and rejection of under-three-column saved spans. These tests have **not yet been run** in this session.
- **Not built / not merged / not device-tested:** no CI workflow was started from staging, no APK was built from these commits, and no new phone runtime verification has occurred. The release workflow currently triggers on `rework`, not `qs-fixes-2-staging`; do not claim this source is delivered to the device.
- **Still blocked on exact installed SystemUI DEX:** map the actual Multi-SIM resize-handle predicate/composable, `AvailableGridTilesViewModel` grid/state path, and native Remove transaction. The Vector archive contains the trace but not the APK. The exact required input is the installed `/system/system_ext/priv-app/SystemUI/SystemUI.apk`; do not ask for another Vector log.
- **Status:** SOURCE CHANGES STAGED / HOST TESTS NOT RUN / APK NOT BUILT / NOT MERGED / DEVICE BEHAVIOR UNVERIFIED / PRIVATE DEX MAPPING BLOCKED ON SYSTEMUI.APK.

## Latest Update — 2026-12-26 — Device retest reproduced failures; Multi-SIM packing correction staged

- **Tested APK confirmed:** the uploaded Vector capture shows the installed module package at version `0.7.0-qs-test`, versionCode `21`, matching the successful release workflow artifact from run `51853752878`. This is a device test of the current hook implementation, not a packaging-only log.
- **Device result:** resize still lacks Multi-SIM visual/functionality; tile actions in columns beyond four still disappear/inconsistently persist; the Available Tiles page still renders/uses only the stock four-column area.
- **Confirmed Multi-SIM packing bug:** the module's `readMultiSimSpanWidth()` returned the selected grid width when no committed custom-width sidecar existed. With five columns, the trace shows `MultiSIMPreferred=Grid(x:0,y:0,width:5,height:1)`, followed by `AirplaneMode=Grid(x:5,y:0,width:1,height:1)`. The second tile is placed at x=5, outside a five-column grid. Samsung's pre-hook persisted dynamic Multi-SIM model was 4 columns wide. This is a concrete module regression, not a guess.
- **Correction on staging:** added pure-Java `MultiSimSpanPolicy`; absent/invalid sidecar now preserves Samsung's native 4-column Multi-SIM width for selected grids 4–8. A previously committed custom width is still restored proportionally. Added QS Lab host tests and Android unit tests. The correction has not been built or device-tested.
- **Multi-SIM affordance remains unresolved:** the runtime hook registered an `isResizeEnabled` interface-default method, but the trace contains no invocation/enable log. The view logs `tileState=ADD`; standard resize constraints/validator installation therefore does not prove the Multi-SIM resize handle path is reached. Need map the exact Samsung model/composable/resize predicate.
- **Available page remains a distinct path:** `AvailableGridTilesViewModel.showAvailableTiles()/loadAllTiles()/dismissAvailableTiles()` are visible in the trace. The common `SpannableGrid` hook reports the available page and receives the selected width, but its actual available-item view/model still uses only the stock four-column area. The current code has no dedicated `AvailableGridTilesViewModel` geometry/state integration.
- **Remove path remains absent:** module log explicitly says `QuickPanelViewModelImpl.commitRemoveTile*` was not found; remove bounds are not hooked by that path. Find the actual remove entrypoint rather than assuming the Add method's signature.
- **Persistence clarification:** a later `PORT2`/two-`QuickTile` save occurs in a separate `PanelPreferenceDataSource` transition and is followed by a different panel snapshot. It is not sufficient evidence by itself that DataStore arbitrarily discarded the other tile types. Do not add a generic save blocker based on that line alone.
- **Current staging branch:** `qs-fixes-2-staging`; it contains only the Multi-SIM default-width correction/tests so far. No APK workflow run has been started from this branch. `rework` and `main` remain unchanged.
- **Exact next dependency:** map private `AvailableGridTilesViewModel`, Multi-SIM resize and native Remove method signatures from the exact installed SystemUI DEX before implementing those paths. The capture identifies the APK at `/system/system_ext/priv-app/SystemUI/SystemUI.apk`. Ask for that exact APK, not another test log.
- **Status:** MULTI-SIM DEFAULT PACKING FIX STAGED / AVAILABLE-PAGE MODEL UNMAPPED / MULTI-SIM RESIZE PREDICATE UNMAPPED / REMOVE ENTRYPOINT UNMAPPED / NO BUILD OR MERGE.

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
- **Reference branch:** `main`, preserved and unchanged.
- **Device-tested version:** `0.7.0-qs-test` / versionCode 21; the new Vector logs confirm the same build is installed and its reported behavior still fails.
- **Active integration branch:** `rework`, HEAD `0ac554774f70d941724d1a103cdb3af293f6ba93`.
- **Active fix branch:** `qs-fixes-2-staging`; a verified Multi-SIM width fallback correction and regression tests are staged.
- **Confirmed implementation defect:** default Multi-SIM width was set to the entire selected grid, causing TilePacking to put the next item at x=5 for a five-column grid.
- **Still unmapped:** AvailableGridTilesViewModel's own grid state/layout, the Multi-SIM resize affordance predicate and the native Remove entrypoint.
- **CI policy:** no build from staging; do not merge or trigger release until these private target paths are mapped and corrections are complete.
- **Status:** DEVICE FAILURE REPRODUCED / ONE ROOT CAUSE CORRECTION STAGED / REMAINING PRIVATE DEX MAPPING BLOCKED ON SYSTEMUI.APK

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

