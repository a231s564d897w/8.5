package io.github.hyeokyoo.tabqp;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public final class GridLayoutTest {
    @Test
    public void normalizesFourColumnLayoutAcrossAllSupportedWidths() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("wifi", 0, 0, 2, 1),
                tile("bluetooth", 2, 0, 2, 1),
                tile("airplane", 0, 1, 1, 1));

        for (int columns = 4; columns <= 8; columns++) {
            List<GridLayout.Tile> result = GridLayout.normalize(source, 4, columns, true);
            assertEquals(source.size(), result.size());
            assertEquals("wifi", result.get(0).identity);
            assertEquals("bluetooth", result.get(1).identity);
            GridLayout.validateNoOverlap(result, columns);
        }
    }

    @Test
    public void preservesAlreadyExpandedCoordinatesAndPayload() {
        Object payload = new Object();
        GridLayout.Tile expanded = new GridLayout.Tile(payload, "sim", 6, 0, 2, 1, false);
        GridLayout.Tile legacy = tile("wifi", 1, 0, 1, 1);
        List<GridLayout.Tile> result = GridLayout.normalize(Arrays.asList(legacy, expanded), 4, 8, true);
        GridLayout.Tile actual = result.get(1);
        assertEquals(6, actual.x);
        assertEquals(2, actual.width);
        assertSame(payload, actual.payload);
    }

    @Test
    public void expandsOnlyQuickTileBoxOuterSpan() {
        Object innerTiles = new Object();
        GridLayout.Tile box = new GridLayout.Tile(innerTiles, "tilebox", 0, 0, 4, 1, true);
        GridLayout.Tile result = GridLayout.normalize(Arrays.asList(box), 4, 8, true).get(0);
        assertEquals(8, result.width);
        assertSame(innerTiles, result.payload);
    }

    @Test
    public void fixesQuickTileBoxOuterSpanEvenWhenSourceWidthAlreadyMatches() {
        GridLayout.Tile box = new GridLayout.Tile(new Object(), "tilebox", 0, 2, 4, 1, true);
        GridLayout.Tile result = GridLayout.normalize(Arrays.asList(box), 8, 8, true).get(0);
        assertEquals(8, result.width);
    }

    @Test
    public void preservesSeparatelyPersistedDynamicTileWidth() {
        GridLayout.Tile dynamic = new GridLayout.Tile(
                "multi-sim", "multi-sim", 0, 0, 4, 1, false, 3);
        GridLayout.Tile result = GridLayout.normalize(
                Arrays.asList(dynamic), 4, 6, true).get(0);
        assertEquals(3, result.width);

        GridLayout.Tile fixedGrid = new GridLayout.Tile(
                "multi-sim", "multi-sim", 0, 0, 4, 1, false, 3);
        GridLayout.Tile sameWidthResult = GridLayout.normalize(
                Arrays.asList(fixedGrid), 6, 6, true).get(0);
        assertEquals(3, sameWidthResult.width);
    }

    @Test
    public void collisionReflowPreservesEveryIdentityAndProducesValidGeometry() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("a", 0, 0, 2, 1), tile("b", 1, 0, 2, 1), tile("c", 3, 0, 1, 1));
        List<GridLayout.Tile> result = GridLayout.normalize(source, 4, 5, true);
        assertEquals(source.size(), result.size());
        for (int i = 0; i < source.size(); i++) assertEquals(source.get(i).identity, result.get(i).identity);
        GridLayout.validateNoOverlap(result, 5);
    }

    @Test
    public void availableTilesPackRowMajorAndRespectEachTileSpan() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("wide-a", 3, 4, 2, 1),
                tile("single", 0, 0, 1, 1),
                tile("wide-b", 2, 3, 2, 1),
                tile("last", 0, 8, 1, 1));

        List<GridLayout.Tile> result = GridLayout.packRowMajor(source, 5);
        assertEquals(4, result.size());
        assertEquals(0, result.get(0).x);
        assertEquals(0, result.get(0).y);
        assertEquals(2, result.get(0).width);
        assertEquals(2, result.get(1).x);
        assertEquals(0, result.get(1).y);
        assertEquals(3, result.get(2).x);
        assertEquals(0, result.get(2).y);
        assertEquals(0, result.get(3).x);
        assertEquals(1, result.get(3).y);
        GridLayout.validateNoOverlap(result, 5);
    }

    @Test
    public void rowMajorPackingMovesSpansDownInsteadOfOverlapping() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("wide", 0, 0, 4, 2),
                tile("next", 0, 0, 2, 1));
        List<GridLayout.Tile> result = GridLayout.packRowMajor(source, 5);
        assertEquals(0, result.get(0).x);
        assertEquals(0, result.get(0).y);
        assertEquals(0, result.get(1).x);
        assertEquals(2, result.get(1).y);
        GridLayout.validateNoOverlap(result, 5);
    }

    @Test
    public void landscapeIsReturnedWithoutGeometryMutation() {
        GridLayout.Tile tile = tile("wifi", 2, 0, 2, 1);
        List<GridLayout.Tile> result = GridLayout.normalize(Arrays.asList(tile), 4, 8, false);
        assertEquals(2, result.get(0).x);
        assertEquals(2, result.get(0).width);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsDuplicateIdentity() {
        GridLayout.normalize(Arrays.asList(tile("same", 0, 0, 1, 1),
                tile("same", 1, 0, 1, 1)), 4, 8, true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnsafeVerticalCoordinate() {
        GridLayout.normalize(Arrays.asList(tile("bad", 0, Integer.MAX_VALUE - 1, 1, 4)), 4, 8, true);
    }

    @Test
    public void clampsExtremeHorizontalCoordinateSafely() {
        GridLayout.Tile result = GridLayout.normalize(
                Arrays.asList(tile("edge", Integer.MAX_VALUE, 0, 1, 1)), 4, 8, true).get(0);
        assertEquals(7, result.x);
        assertTrue(result.x + result.width <= 8);
    }

    private static GridLayout.Tile tile(String id, int x, int y, int width, int height) {
        return new GridLayout.Tile(id, id, x, y, width, height, false);
    }
}
