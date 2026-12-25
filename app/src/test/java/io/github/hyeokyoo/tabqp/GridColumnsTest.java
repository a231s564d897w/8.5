package io.github.hyeokyoo.tabqp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class GridColumnsTest {
    @Test
    public void keepsEverySupportedPortraitWidth() {
        for (int columns = GridColumns.MIN; columns <= GridColumns.MAX; columns++) {
            assertEquals(columns, GridColumns.clamp(columns));
        }
    }

    @Test
    public void clampsValuesOutsideSupportedRange() {
        assertEquals(4, GridColumns.clamp(Integer.MIN_VALUE));
        assertEquals(4, GridColumns.clamp(3));
        assertEquals(8, GridColumns.clamp(9));
        assertEquals(8, GridColumns.clamp(Integer.MAX_VALUE));
    }

    @Test
    public void stockDefaultRemainsFour() {
        assertEquals(4, GridColumns.DEFAULT);
    }
}
