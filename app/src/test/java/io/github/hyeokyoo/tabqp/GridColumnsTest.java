package io.github.hyeokyoo.tabqp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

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
    public void stockDefaultIsFour() {
        assertEquals(4, GridColumns.DEFAULT);
    }
}
