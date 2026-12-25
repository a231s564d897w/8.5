package io.github.hyeokyoo.tabqp;

import com.android.systemui.samsung.quicksetting.domain.model.GridTileData;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public final class GridTileDataAdapterTest {
    @Test
    public void preservesEveryTileAndFitsColumnsFiveThroughEight() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTileBox", "", 0, 0, 4, 1),
                tile("QuickTile", "AirplaneMode", 0, 1, 1, 1),
                tile("BrightBarWithTile", "UiModeNight", 3, 1, 1, 1),
                tile("QuickTile", "FifthColumn", 4, 2, 1, 1),
                tile("MultiSIMPreferred", "MultiSIMPreferred", 0, 3, 4, 1));

        for (int columns = 5; columns <= 8; columns++) {
            List<?> result = adapter().normalize(source, 4, columns, true,
                    MultiSimSpanPolicy.defaultWidth(columns));
            assertEquals(source.size(), result.size());
            Set<String> identities = new HashSet<>();
            Set<Long> occupied = new HashSet<>();
            for (Object value : result) {
                GridTileData tile = (GridTileData) value;
                identities.add(tile.type + "|" + tile.spec);
                assertTrue(tile.spanX >= 0 && tile.spanY >= 0);
                assertTrue(tile.spanX + tile.spanWidth <= columns);
                for (int x = tile.spanX; x < tile.spanX + tile.spanWidth; x++) {
                    for (int y = tile.spanY; y < tile.spanY + tile.spanHeight; y++) {
                        assertTrue("overlapping cells", occupied.add(
                                ((long) x << 32) | (y & 0xffffffffL)));
                    }
                }
            }
            assertEquals(source.size(), identities.size());
            assertEquals(4, find(result, "QuickTileBox").spanWidth);
            assertEquals(4, find(result, "MultiSIMPreferred").spanWidth);
        }
    }

    @Test
    public void preservesValidAlreadyExpandedCoordinates() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTile", "ordinary", 0, 0, 1, 1),
                tile("BrightBarWithTile", "saved-wide", 6, 2, 2, 1));
        GridTileData wide = find(adapter().normalize(source, 4, 8, true, 4), "BrightBarWithTile");
        assertEquals(6, wide.spanX);
        assertEquals(2, wide.spanWidth);
    }

    @Test
    public void preservesValidFiveColumnCoordinatesWithoutRescaling() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTile", "wide", 0, 1, 5, 1),
                tile("QuickTile", "ordinary", 1, 2, 2, 1),
                tile("BrightBarWithTile", "bright", 4, 2, 1, 2));
        assertSame(source, adapter().normalize(source, 5, 5, true, 4));
    }

    @Test
    public void clampsQuickTileBoxToStockFourColumnsAtSelectedWidthFive() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTileBox", "", 0, 1, 5, 1),
                tile("QuickTile", "neighbor", 4, 1, 1, 1));
        List<?> result = adapter().normalize(source, 5, 5, true, 4);
        assertEquals(source.size(), result.size());
        GridTileData box = find(result, "QuickTileBox");
        GridTileData neighbor = find(result, "QuickTile");
        assertEquals(4, box.spanWidth);
        assertEquals(4, neighbor.spanX);
        Set<Long> occupied = new HashSet<>();
        for (Object value : result) {
            GridTileData tile = (GridTileData) value;
            for (int x = tile.spanX; x < tile.spanX + tile.spanWidth; x++) {
                for (int y = tile.spanY; y < tile.spanY + tile.spanHeight; y++) {
                    assertTrue("overlapping cells", occupied.add(
                            ((long) x << 32) | (y & 0xffffffffL)));
                }
            }
        }
    }

    @Test
    public void repairsInvalidFiveColumnCoordinatesWithoutDroppingTiles() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTileBox", "", 0, 1, 5, 1),
                tile("QuickTile", "outside", 5, 2, 1, 1),
                tile("QuickTile", "colliding", 4, 2, 1, 1));
        List<?> result = adapter().normalize(source, 5, 5, true, 4);
        assertEquals(source.size(), result.size());
        Set<Long> occupied = new HashSet<>();
        for (Object value : result) {
            GridTileData tile = (GridTileData) value;
            assertTrue(tile.spanX + tile.spanWidth <= 5);
            for (int x = tile.spanX; x < tile.spanX + tile.spanWidth; x++) {
                for (int y = tile.spanY; y < tile.spanY + tile.spanHeight; y++) {
                    assertTrue("overlapping cells", occupied.add(
                            ((long) x << 32) | (y & 0xffffffffL)));
                }
            }
        }
    }

    @Test
    public void collisionRepairDoesNotDropEntries() throws Exception {
        List<GridTileData> source = Arrays.asList(
                tile("QuickTile", "a", 0, 0, 2, 1),
                tile("QuickTile", "b", 1, 0, 2, 1),
                tile("QuickTile", "c", 3, 0, 1, 1),
                tile("QuickTile", "d", 4, 0, 2, 1));
        List<?> result = adapter().normalize(source, 4, 5, true, 4);
        assertEquals(source.size(), result.size());
        Set<String> specs = new HashSet<>();
        for (Object value : result) specs.add(((GridTileData) value).spec);
        assertEquals(source.size(), specs.size());
    }

    @Test
    public void landscapeAndFourColumnInputAreReturnedUnchanged() throws Exception {
        List<GridTileData> source = Arrays.asList(tile("QuickTile", "wifi", 3, 2, 1, 1));
        assertSame(source, adapter().normalize(source, 4, 8, false, 4));
        assertSame(source, adapter().normalize(source, 4, 4, true, 4));
    }

    @Test
    public void preflightRejectsUnknownListMembers() throws Exception {
        assertFalse(adapter().supports(Arrays.asList(tile("QuickTile", "ok", 0, 0, 1, 1), "bad")));
    }

    private static GridTileDataAdapter adapter() throws Exception {
        return new GridTileDataAdapter(GridTileData.class);
    }

    private static GridTileData tile(String type, String spec, int x, int y,
                                     int width, int height) {
        return new GridTileData(type, spec, x, y, width, height);
    }

    private static GridTileData find(List<?> items, String type) {
        for (Object value : items) {
            GridTileData item = (GridTileData) value;
            if (type.equals(item.type)) return item;
        }
        throw new AssertionError("missing tile " + type);
    }
}
