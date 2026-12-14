package io.github.hyeokyoo.tabqp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

public final class GridColumnsTest {
    @Test
    public void preservesEverySupportedColumnCount() {
        for (int columns = 4; columns <= 8; columns++) {
            assertEquals(columns, GridColumns.clamp(columns));
        }
    }

    @Test
    public void clampsBelowStockWidthToFour() {
        assertEquals(4, GridColumns.clamp(Integer.MIN_VALUE));
        assertEquals(4, GridColumns.clamp(0));
        assertEquals(4, GridColumns.clamp(3));
    }

    @Test
    public void clampsAboveMaximumToEight() {
        assertEquals(8, GridColumns.clamp(9));
        assertEquals(8, GridColumns.clamp(Integer.MAX_VALUE));
    }

    @Test
    public void geometrySignatureDoesNotDependOnItemIterationOrder() {
        int[][] first = {
                {0, 0, 2, 1},
                {2, 0, 2, 2},
                {0, 1, 1, 1}
        };
        int[][] reordered = {
                {0, 1, 1, 1},
                {2, 0, 2, 2},
                {0, 0, 2, 1}
        };

        assertEquals(GridColumns.geometrySignature(first, 4),
                GridColumns.geometrySignature(reordered, 4));
    }

    @Test
    public void geometrySignatureRejectsOutOfBoundsOrInvalidSpans() {
        assertNull(GridColumns.geometrySignature(new int[][]{{3, 0, 2, 1}}, 4));
        assertNull(GridColumns.geometrySignature(new int[][]{{-1, 0, 1, 1}}, 4));
        assertNull(GridColumns.geometrySignature(new int[][]{{0, 0, 0, 1}}, 4));
        assertNull(GridColumns.geometrySignature(new int[][]{{0, 0, 1, 1}}, 9));
    }

    @Test
    public void geometrySignatureChangesWhenCoordinatesOrSpansChange() {
        String original = GridColumns.geometrySignature(new int[][]{{0, 0, 2, 1}}, 4);
        String moved = GridColumns.geometrySignature(new int[][]{{1, 0, 2, 1}}, 4);
        String resized = GridColumns.geometrySignature(new int[][]{{0, 0, 3, 1}}, 4);

        assertNotEquals(original, moved);
        assertNotEquals(original, resized);
    }

    @Test
    public void emptyLayoutHasAStableSignature() {
        assertEquals("0:", GridColumns.geometrySignature(new int[0][4], 4));
    }

    @Test
    public void stockDefaultIsFour() {
        assertEquals(4, GridColumns.DEFAULT);
    }
}
