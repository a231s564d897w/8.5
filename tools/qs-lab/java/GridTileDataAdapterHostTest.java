package io.github.hyeokyoo.tabqp;

import com.android.systemui.samsung.quicksetting.domain.model.GridTileData;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class GridTileDataAdapterHostTest {
    public static void main(String[] args) throws Exception {
        preservesEveryTileAcrossFiveToEightColumns();
        preservesAlreadyExpandedSavedCoordinates();
        preservesValidFiveColumnCoordinatesWithoutRescaling();
        repairsInvalidFiveColumnCoordinatesWithoutDroppingTiles();
        resolvesCollisionsWithoutDroppingTiles();
        leavesLandscapeAndFourColumnDataUntouched();
        rejectsUnexpectedListMembers();
        System.out.println("GridTileDataAdapterHostTest: 7 test groups passed");
    }

    private static void preservesEveryTileAcrossFiveToEightColumns() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTileBox", "", 0, 0, 4, 1),
                tile("QuickTile", "AirplaneMode", 0, 1, 1, 1),
                tile("BrightBarWithTile", "UiModeNight", 3, 1, 1, 1),
                tile("QuickTile", "FifthColumn", 4, 2, 1, 1),
                tile("MultiSIMPreferred", "MultiSIMPreferred", 0, 3, 4, 1));
        GridTileDataAdapter adapter = adapter();

        for (int columns = 5; columns <= 8; columns++) {
            List<?> result = adapter.normalize(source, 4, columns, true,
                    MultiSimSpanPolicy.defaultWidth(columns));
            require(result.size() == source.size(), "normalization must not remove tiles");
            Set<String> identity = new HashSet<>();
            Set<Long> occupied = new HashSet<>();
            for (Object value : result) {
                GridTileData tile = (GridTileData) value;
                identity.add(tile.type + "|" + tile.spec);
                require(tile.spanX >= 0 && tile.spanY >= 0, "coordinates must be non-negative");
                require(tile.spanWidth >= 1 && tile.spanHeight >= 1, "tile spans must remain positive");
                require(tile.spanX + tile.spanWidth <= columns, "tile must fit within selected width");
                for (int x = tile.spanX; x < tile.spanX + tile.spanWidth; x++) {
                    for (int y = tile.spanY; y < tile.spanY + tile.spanHeight; y++) {
                        long cell = ((long) x << 32) | (y & 0xffffffffL);
                        require(occupied.add(cell), "normalized tile rectangles must not overlap");
                    }
                }
            }
            require(identity.size() == source.size(), "type/spec identities must be conserved");
            GridTileData box = find(result, "QuickTileBox");
            GridTileData multi = find(result, "MultiSIMPreferred");
            require(box.spanWidth == 4, "QuickTileBox outer span must remain capped at four columns");
            require(multi.spanWidth == 4, "Multi-SIM native default must stay four columns");
        }
    }

    private static void preservesAlreadyExpandedSavedCoordinates() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTile", "ordinary", 0, 0, 1, 1),
                tile("BrightBarWithTile", "saved-wide", 6, 2, 2, 1));
        List<?> result = adapter().normalize(source, 4, 8, true, 4);
        GridTileData wide = find(result, "BrightBarWithTile");
        require(wide.spanX == 6 && wide.spanWidth == 2,
                "valid already-expanded saved coordinates should be preserved");
    }

    private static void preservesValidFiveColumnCoordinatesWithoutRescaling() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTile", "wide", 0, 1, 5, 1),
                tile("QuickTile", "ordinary", 1, 2, 2, 1),
                tile("BrightBarWithTile", "bright", 4, 2, 1, 2));
        List<?> result = adapter().normalize(source, 5, 5, true, 4);
        require(result == source,
                "valid five-column saved geometry must remain byte-for-byte unchanged");
    }

    private static void repairsInvalidFiveColumnCoordinatesWithoutDroppingTiles() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTileBox", "", 0, 1, 5, 1),
                tile("QuickTile", "outside", 5, 2, 1, 1),
                tile("QuickTile", "colliding", 4, 2, 1, 1));
        List<?> result = adapter().normalize(source, 5, 5, true, 4);
        require(result.size() == source.size(),
                "same-width correction must conserve every item");
        Set<Long> occupied = new HashSet<>();
        for (Object value : result) {
            GridTileData tile = (GridTileData) value;
            require(tile.spanX + tile.spanWidth <= 5,
                    "same-width correction must move a tile back inside five columns");
            for (int x = tile.spanX; x < tile.spanX + tile.spanWidth; x++) {
                for (int y = tile.spanY; y < tile.spanY + tile.spanHeight; y++) {
                    long cell = ((long) x << 32) | (y & 0xffffffffL);
                    require(occupied.add(cell),
                            "same-width correction must repair overlapping cells");
                }
            }
        }
    }

    private static void resolvesCollisionsWithoutDroppingTiles() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTile", "a", 0, 0, 2, 1),
                tile("QuickTile", "b", 1, 0, 2, 1),
                tile("QuickTile", "c", 3, 0, 1, 1),
                tile("QuickTile", "d", 4, 0, 2, 1));
        List<?> result = adapter().normalize(source, 4, 5, true, 4);
        require(result.size() == source.size(), "collision repair must preserve every tile");
        Set<String> specs = new HashSet<>();
        for (Object value : result) {
            GridTileData tile = (GridTileData) value;
            specs.add(tile.spec);
        }
        require(specs.size() == source.size(), "collision repair must preserve every tile spec");
    }

    private static void leavesLandscapeAndFourColumnDataUntouched() throws Exception {
        List<GridTileData> source = Arrays.asList(tile("QuickTile", "wifi", 3, 2, 1, 1));
        require(adapter().normalize(source, 4, 8, false, 4) == source,
                "landscape input must not be modified");
        require(adapter().normalize(source, 4, 4, true, 4) == source,
                "stock four-column input must not be modified");
    }

    private static void rejectsUnexpectedListMembers() throws Exception {
        require(!adapter().supports(Arrays.asList(tile("QuickTile", "valid", 0, 0, 1, 1), "bad")),
                "unsupported list members must fail preflight");
    }

    private static GridTileData find(List<?> source, String type) {
        for (Object value : source) {
            GridTileData tile = (GridTileData) value;
            if (type.equals(tile.type)) return tile;
        }
        throw new AssertionError("missing tile type " + type);
    }

    private static GridTileData tile(String type, String spec, int x, int y, int width, int height) {
        return new GridTileData(type, spec, x, y, width, height);
    }

    private static GridTileDataAdapter adapter() throws Exception {
        return new GridTileDataAdapter(GridTileData.class);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
