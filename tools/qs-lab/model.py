"""Host-side One UI 8.5 QS contract model; not an Android/SystemUI emulator."""
from __future__ import annotations

from copy import deepcopy
from dataclasses import dataclass
from typing import Iterable

MIN_COLUMNS = 4
DEFAULT_COLUMNS = 4
MAX_COLUMNS = 8
MULTI_SIM_MIN_WIDTH = 3


@dataclass(frozen=True)
class Tile:
    tile_id: str
    kind: str
    x: int = 0
    y: int = 0
    width: int = 1
    height: int = 1
    inner_width: int | None = None

    @classmethod
    def from_json(cls, value: dict) -> "Tile":
        return cls(
            tile_id=str(value["id"]),
            kind=str(value.get("kind", "ordinary")),
            x=int(value.get("x", 0)),
            y=int(value.get("y", 0)),
            width=int(value.get("width", 1)),
            height=int(value.get("height", 1)),
            inner_width=(None if value.get("innerWidth") is None
                         else int(value["innerWidth"])),
        )

    def to_json(self) -> dict:
        result = {
            "id": self.tile_id,
            "kind": self.kind,
            "x": self.x,
            "y": self.y,
            "width": self.width,
            "height": self.height,
        }
        if self.inner_width is not None:
            result["innerWidth"] = self.inner_width
        return result


class ContractError(ValueError):
    pass


def _require_columns(columns: int) -> None:
    if not MIN_COLUMNS <= columns <= MAX_COLUMNS:
        raise ContractError(f"column count must be {MIN_COLUMNS}..{MAX_COLUMNS}, got {columns}")


def _round_positive(value: float) -> int:
    # Match Java Math.round for non-negative grid coordinates/spans.
    return int(value + 0.5)


class Occupancy:
    def __init__(self, columns: int):
        _require_columns(columns)
        self.columns = columns
        self.rows: list[list[bool]] = []

    def is_free(self, x: int, y: int, width: int, height: int) -> bool:
        if x < 0 or y < 0 or width < 1 or height < 1 or x + width > self.columns:
            return False
        for row in range(y, min(y + height, len(self.rows))):
            for column in range(x, x + width):
                if self.rows[row][column]:
                    return False
        return True

    def place(self, x: int, y: int, width: int, height: int) -> None:
        if not self.is_free(x, y, width, height):
            raise ContractError(f"overlap or out-of-bounds placement: {(x, y, width, height)}")
        while len(self.rows) < y + height:
            self.rows.append([False] * self.columns)
        for row in range(y, y + height):
            for column in range(x, x + width):
                self.rows[row][column] = True

    def nearest_free(self, preferred_x: int, preferred_y: int, width: int, height: int) -> tuple[int, int]:
        if width < 1 or width > self.columns or height < 1:
            raise ContractError("invalid tile span")
        target_x = max(0, min(self.columns - width, preferred_x))
        target_y = max(0, preferred_y)
        # An unbounded vertical grid always has a free row. The limit catches model bugs.
        for row in range(target_y, target_y + 100_000):
            for distance in range(self.columns):
                right = target_x + distance
                if right + width <= self.columns and self.is_free(right, row, width, height):
                    return right, row
                left = target_x - distance
                if distance and left >= 0 and self.is_free(left, row, width, height):
                    return left, row
        raise ContractError("no free placement found within safety search limit")


def normalize_layout(tiles: Iterable[Tile], source_columns: int, target_columns: int,
                     orientation: str = "PORTRAIT") -> list[Tile]:
    """Contract model for coordinate normalization; not wired into production hooks.

    Preserve entries already extending beyond the source coordinate width, scale legacy
    positions/spans, reserve already-expanded entries first, and keep the QuickTileBox
    outer item full-width. Validate these rules before promoting them to production.
    """
    _require_columns(source_columns)
    _require_columns(target_columns)
    source = list(tiles)
    if orientation != "PORTRAIT" or source_columns == target_columns or not source:
        return source.copy()

    identifiers = [tile.tile_id for tile in source]
    if len(identifiers) != len(set(identifiers)):
        raise ContractError("duplicate tile identity in source layout")

    for tile in source:
        if tile.x < 0 or tile.y < 0 or tile.width < 1 or tile.height < 1:
            raise ContractError(f"invalid source geometry for {tile.tile_id}")

    ratio = target_columns / float(source_columns)
    indexed = []
    for index, tile in enumerate(source):
        already_expanded = tile.x < 0 or tile.x + tile.width > source_columns
        indexed.append((0 if already_expanded else 1, tile.y, tile.x, index, tile, already_expanded))
    indexed.sort(key=lambda row: row[:4])

    occupancy = Occupancy(target_columns)
    result: list[Tile | None] = [None] * len(source)
    for _, _, _, index, tile, already_expanded in indexed:
        if tile.kind == "quick-tile-box":
            width = target_columns
        elif already_expanded:
            width = max(1, min(target_columns, tile.width))
        else:
            width = max(1, min(target_columns, _round_positive(tile.width * ratio)))

        x = tile.x if already_expanded else _round_positive(tile.x * ratio)
        x = max(0, min(target_columns - width, x))
        y = max(0, tile.y)
        new_x, new_y = occupancy.nearest_free(x, y, width, tile.height)
        occupancy.place(new_x, new_y, width, tile.height)
        result[index] = Tile(tile.tile_id, tile.kind, new_x, new_y, width, tile.height, tile.inner_width)

    normalized = [tile for tile in result if tile is not None]
    if len(normalized) != len(source):
        raise ContractError("normalization changed item count")
    return normalized


def resize_range(columns: int, x: int, multi_sim: bool = False) -> tuple[int, int]:
    _require_columns(columns)
    if x < 0 or x >= columns:
        raise ContractError(f"tile x coordinate outside grid: {x}")
    available = columns - x
    minimum = min(MULTI_SIM_MIN_WIDTH, available) if multi_sim else 1
    return minimum, available


def validate_resize(columns: int, x: int, requested_width: int, multi_sim: bool = False) -> int:
    minimum, maximum = resize_range(columns, x, multi_sim)
    if requested_width < 1:
        raise ContractError("requested resize width must be positive")
    return max(minimum, min(maximum, requested_width))


def resize_capability(original_enabled: bool, columns: int, x: int,
                      current_width: int, multi_sim: bool = False) -> dict:
    minimum, maximum = resize_range(columns, x, multi_sim)
    can_expand = maximum > current_width
    affordance = (True if multi_sim and columns > DEFAULT_COLUMNS
                  else original_enabled and can_expand)
    return {"minimum": minimum, "maximum": maximum,
            "canExpand": can_expand, "affordanceEnabled": affordance}


def resize_affordance(original_enabled: bool, columns: int, multi_sim: bool = False) -> bool:
    _require_columns(columns)
    if multi_sim and columns > DEFAULT_COLUMNS:
        return True
    return original_enabled


def assert_geometry(layout: Iterable[Tile], columns: int) -> None:
    _require_columns(columns)
    occupancy = Occupancy(columns)
    ids: set[str] = set()
    for tile in layout:
        if tile.tile_id in ids:
            raise ContractError(f"duplicate tile identity: {tile.tile_id}")
        ids.add(tile.tile_id)
        if tile.x < 0 or tile.y < 0 or tile.width < 1 or tile.height < 1:
            raise ContractError(f"invalid geometry for {tile.tile_id}")
        occupancy.place(tile.x, tile.y, tile.width, tile.height)


class NativeEditorModel:
    """Small state machine standing in for Samsung's native editor/store contracts."""

    def __init__(self, selected: list[Tile], available: list[Tile], dynamic_positions: dict,
                 columns: int, orientation: str = "PORTRAIT"):
        _require_columns(columns)
        self.selected = list(selected)
        self.available = list(available)
        self.dynamic_positions = deepcopy(dynamic_positions)
        self.columns = columns
        self.orientation = orientation
        self._assert_identity_partition()
        if orientation == "PORTRAIT":
            assert_geometry(self.selected, columns)

    def _assert_identity_partition(self) -> None:
        selected_ids = [tile.tile_id for tile in self.selected]
        available_ids = [tile.tile_id for tile in self.available]
        all_ids = selected_ids + available_ids
        if len(all_ids) != len(set(all_ids)):
            raise ContractError("a tile is duplicated or appears in selected and available lists")

    def add(self, tile_id: str, x: int, y: int) -> None:
        matches = [tile for tile in self.available if tile.tile_id == tile_id]
        if len(matches) != 1:
            raise ContractError(f"tile is not uniquely available: {tile_id}")
        tile = matches[0]
        width = min(tile.width, self.columns)
        occupancy = Occupancy(self.columns)
        for current in self.selected:
            occupancy.place(current.x, current.y, current.width, current.height)
        new_x, new_y = occupancy.nearest_free(x, y, width, tile.height)
        self.available.remove(tile)
        self.selected.append(Tile(tile.tile_id, tile.kind, new_x, new_y, width, tile.height, tile.inner_width))
        self._assert_identity_partition()

    def remove(self, tile_id: str) -> None:
        matches = [tile for tile in self.selected if tile.tile_id == tile_id]
        if len(matches) != 1:
            raise ContractError(f"tile is not uniquely selected: {tile_id}")
        tile = matches[0]
        self.selected.remove(tile)
        self.available.append(Tile(tile.tile_id, tile.kind))
        self._assert_identity_partition()

    def move(self, tile_id: str, x: int, y: int) -> None:
        tile = next((item for item in self.selected if item.tile_id == tile_id), None)
        if tile is None:
            raise ContractError(f"tile is not selected: {tile_id}")
        remaining = [item for item in self.selected if item.tile_id != tile_id]
        occupancy = Occupancy(self.columns)
        for item in remaining:
            occupancy.place(item.x, item.y, item.width, item.height)
        new_x, new_y = occupancy.nearest_free(x, y, tile.width, tile.height)
        self.selected = [Tile(item.tile_id, item.kind, new_x, new_y, item.width, item.height,
                              item.inner_width) if item.tile_id == tile_id else item
                         for item in self.selected]
        assert_geometry(self.selected, self.columns)

    def resize(self, tile_id: str, requested_width: int, multi_sim: bool = False) -> int:
        tile = next((item for item in self.selected if item.tile_id == tile_id), None)
        if tile is None:
            raise ContractError(f"tile is not selected: {tile_id}")
        width = validate_resize(self.columns, tile.x, requested_width, multi_sim)
        remaining = [item for item in self.selected if item.tile_id != tile_id]
        occupancy = Occupancy(self.columns)
        for item in remaining:
            occupancy.place(item.x, item.y, item.width, item.height)
        new_x, new_y = occupancy.nearest_free(tile.x, tile.y, width, tile.height)
        self.selected = [Tile(item.tile_id, item.kind, new_x, new_y, width, item.height,
                              item.inner_width) if item.tile_id == tile_id else item
                         for item in self.selected]
        assert_geometry(self.selected, self.columns)
        return width

    def save(self) -> dict:
        return {
            "columns": self.columns,
            "orientation": self.orientation,
            "selected": [tile.to_json() for tile in self.selected],
            "available": [tile.to_json() for tile in self.available],
            "dynamicPositions": deepcopy(self.dynamic_positions),
        }

    @classmethod
    def reload(cls, saved: dict) -> "NativeEditorModel":
        return cls(
            [Tile.from_json(row) for row in saved["selected"]],
            [Tile.from_json(row) for row in saved["available"]],
            saved["dynamicPositions"],
            int(saved["columns"]),
            str(saved["orientation"]),
        )


def assert_geometry_sources_agree(renderer: int, edit_focus: int, grid_store: int,
                                  reorder: int) -> None:
    widths = {"renderer": renderer, "edit_focus": edit_focus,
              "grid_store": grid_store, "reorder": reorder}
    for width in widths.values():
        _require_columns(width)
    if len(set(widths.values())) != 1:
        raise ContractError(f"QS geometry sources disagree: {widths}")
