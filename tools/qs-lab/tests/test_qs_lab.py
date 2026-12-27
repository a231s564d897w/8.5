from __future__ import annotations

import json
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from model import (  # noqa: E402
    ContractError,
    NativeEditorModel,
    Tile,
    assert_geometry,
    assert_geometry_sources_agree,
    normalize_layout,
    resize_affordance,
    resize_capability,
    resize_range,
    validate_resize,
)

CONTRACTS = json.loads((ROOT / "fixtures/oneui85_contracts.json").read_text())
SCENARIO = json.loads((ROOT / "fixtures/regression_scenarios.json").read_text())


def scenario_tiles():
    return [Tile.from_json(row) for row in SCENARIO["selected"]]


class ContractFixtureTests(unittest.TestCase):
    def test_renderer_arguments_are_explicit(self):
        renderer = CONTRACTS["contracts"]["renderer"]
        self.assertEqual(5, renderer["columnArgument"])
        self.assertEqual(6, renderer["rowArgument"])
        self.assertTrue(renderer["class"].endswith("ui.base.spannablegrid.SpannableGridKt"))
        focus = CONTRACTS["contracts"]["editFocus"]["class"]
        self.assertTrue(focus.endswith("ui.base.spannablegrid.GridCellFocusState"))

    def test_grid_store_and_scene_delegates_are_distinct(self):
        scene = CONTRACTS["contracts"]["sceneViewModel"]
        self.assertEqual("GridStoreImpl", scene["delegates"]["$$delegate_1"])
        self.assertEqual("PanelItemStoreImpl", scene["delegates"]["$$delegate_2"])
        self.assertEqual("_currentGridSize", CONTRACTS["contracts"]["gridStore"]["currentGridSize"])

    def test_data_store_and_dynamic_position_paths_are_not_conflated(self):
        persistence = CONTRACTS["contracts"]["persistence"]
        self.assertIn("GridTileData", persistence["persistedLayoutType"])
        self.assertIn("MULTISIM_PREFERRED_BAR",
                      CONTRACTS["observations"]["dynamicPositionStatusListContains"])
        self.assertNotEqual(
            persistence["persistedLayoutType"],
            CONTRACTS["contracts"]["multiSim"]["dynamicPositionStatusKey"],
        )

    def test_special_preprocessor_outputs_match_recorded_observations(self):
        outputs = CONTRACTS["observations"]["preprocessorOutputs"]
        self.assertEqual(4, outputs["QuickTileBox"]["spanWidth"])
        self.assertEqual(5, outputs["BrightBarWithTile"]["spanWidth"])
        self.assertEqual(5, outputs["MobileData"]["spanWidth"])
        self.assertEqual(4, outputs["MultiSIMPreferred"]["spanWidth"])

    def test_contract_fixture_does_not_guess_physical_screen_metrics(self):
        evidence = CONTRACTS["evidenceLabels"]
        self.assertIn("not included", evidence["screenDensityAndPixelMetrics"])
        self.assertNotIn("deviceModel", CONTRACTS["profile"])


class GeometryRegressionTests(unittest.TestCase):
    def test_all_supported_portrait_widths_preserve_every_tile(self):
        source = scenario_tiles()
        original_ids = [tile.tile_id for tile in source]
        for columns in range(4, 9):
            with self.subTest(columns=columns):
                result = normalize_layout(source, 4, columns)
                self.assertEqual(original_ids, [tile.tile_id for tile in result])
                assert_geometry(result, columns)

    def test_columns_five_through_eight_are_addressable(self):
        source = [
            Tile("left", "ordinary", 0, 0, 1, 1),
            Tile("middle", "ordinary", 1, 0, 1, 1),
            Tile("right-edge", "ordinary", 3, 0, 1, 1),
        ]
        for columns in range(5, 9):
            result = normalize_layout(source, 4, columns)
            self.assertEqual({"left", "middle", "right-edge"}, {tile.tile_id for tile in result})
            self.assertTrue(all(tile.x + tile.width <= columns for tile in result))

    def test_quick_tile_box_outer_item_fills_grid_but_keeps_inner_width(self):
        box = Tile("quick-tile-box", "quick-tile-box", 0, 2, 4, 1, inner_width=4)
        result = normalize_layout([box], 4, 8)
        self.assertEqual(8, result[0].width)
        self.assertEqual(4, result[0].inner_width)

    def test_collision_reflow_does_not_drop_or_overlap_items(self):
        source = [
            Tile("a", "ordinary", 0, 0, 2, 1),
            Tile("b", "ordinary", 1, 0, 2, 1),
            Tile("c", "ordinary", 3, 0, 1, 1),
            Tile("d", "ordinary", 0, 1, 4, 1),
        ]
        result = normalize_layout(source, 4, 5)
        self.assertEqual({"a", "b", "c", "d"}, {tile.tile_id for tile in result})
        assert_geometry(result, 5)

    def test_existing_expanded_coordinates_are_reserved_before_legacy_items(self):
        source = [
            Tile("legacy", "ordinary", 1, 0, 1, 1),
            Tile("expanded", "ordinary", 6, 0, 2, 1),
        ]
        result = normalize_layout(source, 4, 8)
        by_id = {tile.tile_id: tile for tile in result}
        self.assertEqual((6, 2), (by_id["expanded"].x, by_id["expanded"].width))
        assert_geometry(result, 8)

    def test_duplicate_ids_fail_closed(self):
        source = [Tile("same", "ordinary"), Tile("same", "ordinary", 1, 0)]
        with self.assertRaises(ContractError):
            normalize_layout(source, 4, 8)

    def test_invalid_source_width_is_not_guessed(self):
        with self.assertRaises(ContractError):
            normalize_layout(scenario_tiles(), 0, 8)

    def test_landscape_is_not_modified(self):
        source = scenario_tiles()
        result = normalize_layout(source, 4, 8, orientation="LANDSCAPE")
        self.assertEqual(source, result)


class ResizeRegressionTests(unittest.TestCase):
    def test_normal_resize_range_uses_selected_width_and_right_edge(self):
        self.assertEqual((1, 8), resize_range(8, 0, multi_sim=False))
        self.assertEqual((1, 2), resize_range(8, 6, multi_sim=False))

    def test_multi_sim_resize_range_keeps_three_column_minimum(self):
        self.assertEqual((3, 8), resize_range(8, 0, multi_sim=True))
        self.assertEqual((2, 2), resize_range(8, 6, multi_sim=True))

    def test_resize_validator_never_exceeds_remaining_grid_width(self):
        self.assertEqual(2, validate_resize(8, 6, 8, multi_sim=False))
        self.assertEqual(3, validate_resize(8, 0, 1, multi_sim=True))

    def test_multi_sim_resize_affordance_is_enabled_only_when_expanded(self):
        self.assertFalse(resize_affordance(False, 4, multi_sim=True))
        self.assertTrue(resize_affordance(False, 5, multi_sim=True))
        self.assertFalse(resize_affordance(False, 8, multi_sim=False))

    def test_resize_capability_matches_constraint_and_affordance(self):
        ordinary = resize_capability(True, 8, x=3, current_width=4)
        self.assertEqual((1, 5), (ordinary["minimum"], ordinary["maximum"]))
        self.assertTrue(ordinary["canExpand"])
        self.assertTrue(ordinary["affordanceEnabled"])
        multi_sim = resize_capability(False, 8, x=0, current_width=4, multi_sim=True)
        self.assertEqual((3, 8), (multi_sim["minimum"], multi_sim["maximum"]))
        self.assertTrue(multi_sim["affordanceEnabled"])


class NativeEditorLifecycleTests(unittest.TestCase):
    def setUp(self):
        self.state = NativeEditorModel(
            scenario_tiles(),
            [Tile.from_json(row) for row in SCENARIO["available"]],
            SCENARIO["dynamicPositions"],
            columns=8,
        )

    def test_add_and_remove_available_control_round_trip(self):
        initial_ids = {tile.tile_id for tile in self.state.selected + self.state.available}
        self.state.add("hotspot", 0, 4)
        self.assertIn("hotspot", {tile.tile_id for tile in self.state.selected})
        self.assertNotIn("hotspot", {tile.tile_id for tile in self.state.available})
        self.state.remove("hotspot")
        final_ids = {tile.tile_id for tile in self.state.selected + self.state.available}
        self.assertEqual(initial_ids, final_ids)
        self.assertEqual(2, len(self.state.available))

    def test_save_reload_preserves_selected_available_and_dynamic_state(self):
        self.state.add("hotspot", 0, 4)
        self.state.resize("multi-sim-preferred", requested_width=6, multi_sim=True)
        saved = self.state.save()
        restored = NativeEditorModel.reload(saved)
        self.assertEqual(saved, restored.save())

    def test_dynamic_position_state_is_separate_from_selected_list_mutations(self):
        before = dict(self.state.dynamic_positions)
        self.state.move("wifi", 6, 5)
        self.state.add("hotspot", 0, 4)
        self.assertEqual(before, self.state.dynamic_positions)

    def test_editor_never_loses_tile_identity_after_resize_and_move(self):
        initial_ids = {tile.tile_id for tile in self.state.selected + self.state.available}
        self.state.resize("bluetooth", requested_width=3)
        self.state.move("airplane", 7, 7)
        final_ids = {tile.tile_id for tile in self.state.selected + self.state.available}
        self.assertEqual(initial_ids, final_ids)
        assert_geometry(self.state.selected, 8)

    def test_renderer_focus_store_and_reorder_widths_must_agree(self):
        assert_geometry_sources_agree(renderer=8, edit_focus=8, grid_store=8, reorder=8)

    def test_four_column_store_under_eight_column_renderer_is_detected(self):
        with self.assertRaises(ContractError):
            assert_geometry_sources_agree(renderer=8, edit_focus=8, grid_store=4, reorder=8)



class RuntimeSourceProbeRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        repo_root = ROOT.parents[1]
        base = repo_root / "app/src/main/java/io/github/hyeokyoo/tabqp"
        cls.qs = (base / "PortraitQuickSettingsHooks.java").read_text()
        cls.resize = (base / "PortraitResizeHooks.java").read_text()
        cls.adapter = (base / "QSPanelItemAdapter.java").read_text()
        cls.main = (base / "MainHook.java").read_text()

    def test_panel_item_observer_tracks_outer_and_inner_stateflows_without_initial_list(self):
        self.assertIn("activePanelItemsOuterFlow", self.qs)
        self.assertIn("activePanelItemsListFlow", self.qs)
        self.assertIn("findPanelItemsListFlow", self.qs)
        self.assertIn("readListFromFlowValue", self.qs)
        self.assertIn("observer kept alive despite initial value read failure", self.qs)
        self.assertNotIn("activePanelItemsStateFlow", self.qs)

    def test_current_panel_reader_unwraps_private_nested_flow_and_readonly_fallback(self):
        reader = self.qs[self.qs.index("static List<?> readCurrentPanelItems"):
                          self.qs.index("private static boolean sameGeometry")]
        self.assertIn('getObjectField(panelStore, "_qsPanelItems")', reader)
        self.assertIn("readListFromFlowValue(outerValue)", reader)
        self.assertIn("getObjectField(readOnlyFlow,", reader)
        self.assertIn("readOnlyDelegate", reader)
        self.assertIn("PanelItemStoreImpl selected panel list is not ready", reader)

    def test_flow_writer_observes_outer_rebind_and_inner_list_mutations(self):
        self.assertIn('qsgrid_panel_outer_before', self.qs)
        self.assertIn('qsgrid_panel_list_before', self.qs)
        self.assertIn('activePanelItemsListFlow = nextInnerFlow;', self.qs)
        self.assertIn('logTileDropTransition("innerStateFlow/"', self.qs)

    def test_multi_sim_uses_exact_dex_branch_and_scoped_resize_predicate(self):
        for field in ("f$2", "f$3", "f$11", "f$12", "f$16",
                      "f$17", "f$18", "f$19", "f$25", "f$26"):
            self.assertIn(f'getObjectField(param.thisObject, "{field}")', self.resize)
        self.assertIn('readComposeBooleanField(param.thisObject, "f$5")', self.resize)
        self.assertIn('readComposeBooleanField(param.thisObject, "f$9")', self.resize)
        self.assertIn("MULTISIM_RESIZE_BRANCH:", self.resize)
        self.assertIn("f$17Value=", self.resize)
        self.assertIn("f$18Value=", self.resize)
        self.assertIn("f$25ViewPresent=", self.resize)
        self.assertIn("f$9=", self.resize)
        self.assertIn("f$5=", self.resize)
        self.assertIn("callsite=GridTileItem.isResizeEnabled@0x0508", self.resize)
        self.assertIn("skipIfFalse=0x050f", self.resize)
        self.assertIn("getEdgeOwnerDraw", self.resize)
        self.assertIn("getCornerOwnerDraw", self.resize)
        self.assertIn("ensureMultiSimEarlyGateHook(earlyGateState)", self.resize)
        self.assertIn("ACTIVE_MULTISIM_EARLY_GATE_STATE", self.resize)
        self.assertIn("MULTISIM_EARLY_GATE:", self.resize)
        self.assertIn("logMultiSimStateChange", self.resize)
        self.assertIn("qsgrid_multisim_previous_scope", self.resize)
        self.assertIn("restoreMultiSimScope(", self.resize)
        self.assertIn("parentCalled || nestedHandleCalled", self.resize)
        self.assertIn('Stock.QS + "ui.base.spannablegrid.SpannableGridTileKt" + "$" + "$ExternalSyntheticLambda3"', self.resize)
        self.assertIn('Stock.QS + "ui.base.spannablegrid.ResizeHandleKt" + "$" + "$ExternalSyntheticLambda4"', self.resize)
        self.assertIn("deoptimizeCaller(loader,", self.resize)
        self.assertIn("GridTileItem.isResizeEnabled()", self.resize)
        self.assertIn('"MULTISIM_PREDICATE: tile=" + tileType', self.resize)
        self.assertIn("nativeEnabled + \" effective=\" + effective", self.resize)
        self.assertIn("MULTISIM_RESIZE_HANDLE: method=", self.resize)
        self.assertIn("if (!PortraitQuickSettingsHooks.isPortrait()", self.resize)
        self.assertIn("!multiSimInScope && !PortraitQuickSettingsHooks.isPortraitPanelScreen()", self.resize)
        self.assertIn("param.setResult(Boolean.TRUE);", self.resize)
        self.assertIn("findPanelItemSpan", self.resize)
        self.assertIn("int maxWidth = multiSimTile ? columns", self.resize)
        self.assertNotIn('Util.log("MULTISIM_COMPOSE:', self.resize)
        self.assertNotIn('Util.log("MULTISIM_RESIZE_BRANCH:', self.resize)
        self.assertNotIn('Util.log("MULTISIM_EARLY_GATE:', self.resize)
        self.assertNotIn("ACTIVE_MULTISIM_PRE_HANDLE_GATE", self.resize)

    def test_load_event_coordinator_reads_resumed_screen_and_original_collection(self):
        load_hook = self.qs[
            self.qs.index("private static void hookLoadEventCoordinator"):
            self.qs.index("private static void replacePortraitLoadEventItems")
        ]
        self.assertIn('getObjectField(continuation, "L$1")', load_hook)
        self.assertIn('getObjectField(continuation, "result")', load_hook)
        self.assertIn("boolean resumed = screen == null;", load_hook)
        self.assertIn('screenSource=" + (resumed ? "continuation.L$1" : "args[1]")', load_hook)
        self.assertIn('LOAD_EVENT_ITEMS.set((List<?>) result)', load_hook)
        self.assertNotIn('!"PORTRAIT".equals(String.valueOf(param.args[1]))) return;', load_hook)

    def test_load_event_filter_replaces_stock_portrait_width_four_with_selected_width(self):
        restore = self.qs[
            self.qs.index("private static void replacePortraitLoadEventItems"):
            self.qs.index("private static String findGridSizeWriterCaller")
        ]
        self.assertIn("nativeGridWidth=\" + GridColumns.MIN", restore)
        self.assertIn("effectiveGridWidth=\" + selectedColumns", restore)
        self.assertIn("right <= selectedColumns", restore)
        self.assertIn("selectedWidthItems.add(item)", restore)
        self.assertIn("param.args[valueIndex] = selectedWidthItems;", restore)
        self.assertIn("nativeDroppedCount=", restore)
        self.assertIn("restoredCount=", restore)
        self.assertIn("restoredItems=", restore)
        self.assertIn("beyondSelectedItems=", restore)
        self.assertIn("LOAD_EVENT_FILTER_DECISION:", restore)
        self.assertNotIn("panelAdapter.normalize", restore)

    def test_quick_tile_box_visibility_logs_only_state_transitions(self):
        visibility = self.qs[
            self.qs.index("private static void hookQuickTileBoxVisibility"):
            self.qs.index("private static void hookCommitDataChangedScope")
        ]
        self.assertIn("QUICK_TILE_BOX_VISIBILITY_STATES", self.qs)
        self.assertIn("shouldLogQuickTileBoxVisibilityTransition", visibility)
        self.assertIn("String size = quickTileBoxSpan(wrapper);", visibility)
        self.assertIn('"|size=" + size', visibility)
        self.assertIn('" size=" + size', visibility)
        self.assertIn('if (shouldLogQuickTileBoxVisibilityTransition(boxIdentity, state))', visibility)
        self.assertLess(
            visibility.index("if (shouldLogQuickTileBoxVisibilityTransition(boxIdentity, state))"),
            visibility.index('Util.log("TILE_BOX: event=" + event')
        )

    def test_available_renderer_snapshot_reports_effective_columns_and_sentinels(self):
        self.assertIn("rendererColsEffective=", self.qs)
        self.assertIn("sentinelCount=", self.qs)
        self.assertIn("x < 0 || y < 0", self.qs)
        self.assertIn("param.args[3] = effectiveColumns;", self.qs)

    def test_available_snapshot_reports_quick_tile_box_identity(self):
        self.assertIn("QuickTileBoxCount=", self.qs)
        self.assertIn("QuickTileBoxIds=", self.qs)
        self.assertIn("isQuickTileBox(item)", self.qs)

    def test_available_tiles_applied_log_does_not_suppress_snapshot(self):
        self.assertIn('logOnce("available-applied-"', self.qs)
        self.assertIn('logOnce("available-snapshot-"', self.qs)

    def test_empty_quick_tile_box_is_retained_in_portrait_selected_layout(self):
        for token in (
            "logEmptyQuickTileBoxRetention",
            "TILE_BOX_RETAINED:",
            "selectedEntryRetained=true",
            "setEditMode(true)/normalized",
            "commitDataChanged/completed",
            "saveTiles/before",
        ):
            self.assertIn(token, self.qs)
        self.assertNotIn("filterEmptyQuickTileBoxes", self.qs)
        self.assertNotIn("cleanupEmptyQuickTileBox", self.qs)
        self.assertNotIn("TILE_BOX_CLEANUP", self.qs)

    def test_empty_quick_tile_box_is_fixed_at_native_four_column_footprint(self):
        self.assertIn("isQuickTileBoxKnownEmpty", self.adapter)
        self.assertIn("fixedWidth = portrait && quickTileBoxKnownEmpty", self.adapter)
        self.assertIn("x = 0;", self.adapter)
        self.assertIn("width = GridColumns.MIN;", self.adapter)
        self.assertIn("height = 1;", self.adapter)

    def test_panel_replacement_diagnostics_cover_uuid_and_count_changes(self):
        for token in (
            "PANEL_LIST_REPLACEMENT:",
            "quickTileBoxUuidChanged=",
            "multiSimUuidChanged=",
            "beforeItems=",
            "afterItems=",
            "callerStackFrames(6)",
            "hookPanelListLifecycleDiagnostics",
            "PANEL_TILE_POSTPROCESS:",
            "PANEL_DATA_SOURCE:",
            "PANEL_DEFAULT_LAYOUT_SOURCE:",
            "EDIT_LIFECYCLE:",
            "PANEL_STORE_REPLACED:",
        ):
            self.assertIn(token, self.qs)

    def test_quick_tile_box_geometry_mutations_include_full_list_ids_and_spans(self):
        self.assertIn("TILE_BOX_MUTATION: source=", self.qs)
        self.assertIn("beforeItems=", self.qs)
        self.assertIn("afterItems=", self.qs)
        self.assertIn("PANEL_LIST_REPLACEMENT:", self.qs)
        self.assertNotIn("saveTiles/filter-empty", self.qs)

    def test_empty_quick_tile_box_native_show_result_is_forced_false(self):
        self.assertIn("if (innerCount == 0)", self.qs)
        self.assertIn("param.setResult(Boolean.FALSE);", self.qs)
        self.assertIn("findQuickTileBoxPanelWrapper(model)", self.qs)

    def test_tile_drop_identity_diff_never_emits_unresolved_placeholder(self):
        self.assertNotIn("identity diff unresolved", self.qs)
        self.assertIn('return "obj@" + Integer.toHexString(System.identityHashCode(tile));', self.qs)
        self.assertNotIn("findRemovedSaveItems(", self.qs)

    def test_tile_drop_probe_only_reports_actual_list_decreases(self):
        self.assertIn("afterRealTiles.size() >= beforeRealTiles.size()) return;", self.qs)
        self.assertIn("withoutEmptyQuickTileBoxes", self.qs)
        self.assertIn("beforeItems=", self.qs)
        self.assertIn("afterItems=", self.qs)
        self.assertNotIn("boolean protectedChange", self.qs)

    def test_save_diff_compares_persisted_type_and_spec_including_quick_tile_box(self):
        self.assertIn("snapshotPersistedIdentityItems(expectedPersisted)", self.qs)
        self.assertIn('return type + "|" + spec;', self.qs)
        report = self.qs[self.qs.index("private static void reportCommitDataChangedSaveMismatch"):
                         self.qs.index("private static boolean isCommitDataChangedCall")]
        self.assertIn("if (!isFilteredByCommitDataChanged(item))", report)
        self.assertNotIn("isNonPersistedDynamicItem", report)

    def test_caller_probe_skips_stack_and_obfuscated_hook_trampolines(self):
        self.assertIn('className.equals("dalvik.system.VMStack")', self.qs)
        self.assertIn("(simpleName.length() <= 2 && methodName.length() <= 2)", self.qs)
        self.assertIn('className.startsWith("com.android.systemui.")', self.qs)
        caller = self.qs[self.qs.index("private static String findGridSizeWriterCaller"):
                          self.qs.index("private static boolean isGridStoreOwnedByPanel")]
        self.assertIn("return topCallerFrames(1);", caller)

    def test_log_once_does_not_duplicate_the_qsgrid_tag(self):
        self.assertIn("if (key != null && LOG_ONCE.add(key)) Util.log(message);", self.qs)
        self.assertNotIn('Util.log("QSGrid: " + message)', self.qs)

    def test_build_info_describes_actual_multi_sim_resize_gate(self):
        workflow = (ROOT.parents[1] / ".github/workflows/android-test-apk.yml").read_text()
        self.assertIn("f\\$12 MutableState<Boolean> is the early if-nez gate", workflow)
        self.assertIn("f\\$17 must be false", workflow)
        self.assertIn("f\\$18 false", workflow)
        self.assertIn("f\\$9=false", workflow)
        self.assertIn("f\\$5=false", workflow)
        self.assertIn("f\\$26 is the later", workflow)
        self.assertIn("LoadEventCoordinatorImpl#loadTilesAsScreenType DEX filter", workflow)
        self.assertIn("continuation holds ScreenType in L\\$1", workflow)
        self.assertIn("LOAD_EVENT_FILTER_DECISION", workflow)
        self.assertIn("MULTISIM_RESIZE_BRANCH:", self.resize)
        self.assertIn("emit only on state", workflow)
        self.assertIn("resizeConstraints caller is also deoptimized", workflow)
        self.assertIn("xml.etree.ElementTree", workflow)
        self.assertIn('local_name.startswith("uses-permission")', workflow)
        self.assertIn("Merged manifest permission elements:", workflow)
        self.assertNotIn("grep -Fq '<uses-permission'", workflow)
        self.assertNotIn("f$11 Boolean Compose gate", workflow)
        self.assertNotIn("f$3 AnimationState", workflow)

    def test_application_latch_uses_verified_one_ui_85_application_class(self):
        self.assertIn("com.android.systemui.application.impl.SystemUIApplicationImpl", self.main)
        self.assertIn("lpparam.appInfo.className", self.main)
        self.assertNotIn('findAndHookMethod("com.android.systemui.SystemUIApplication"', self.main)


if __name__ == "__main__":
    unittest.main(verbosity=2)
