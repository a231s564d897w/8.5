package io.github.hyeokyoo.tabqp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class MultiSimSpanPolicyTest {
    @Test
    public void widerGridDoesNotExpandNativeMultiSimDefaultToFullWidth() {
        for (int columns = 4; columns <= 8; columns++) {
            assertEquals(4, MultiSimSpanPolicy.defaultWidth(columns));
        }
    }

    @Test
    public void restoresCustomSpanProportionallyWithoutAllowingWidthsBelowThree() {
        assertEquals(4, MultiSimSpanPolicy.restoreSavedWidth(4, 3, 5));
        assertEquals(6, MultiSimSpanPolicy.restoreSavedWidth(5, 5, 6));
    }

    @Test
    public void rejectsSavedWidthsBelowNativeResizeMinimum() {
        assertEquals(4, MultiSimSpanPolicy.restoreSavedWidth(5, 1, 8));
        assertEquals(4, MultiSimSpanPolicy.restoreSavedWidth(5, 2, 8));
    }

    @Test
    public void invalidSavedSpanFallsBackToNativeDefault() {
        assertEquals(4, MultiSimSpanPolicy.restoreSavedWidth(99, 99, 5));
        assertEquals(4, MultiSimSpanPolicy.restoreSavedWidth(5, 0, 8));
    }
}
