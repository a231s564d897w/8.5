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


if __name__ == "__main__":
    unittest.main(verbosity=2)
