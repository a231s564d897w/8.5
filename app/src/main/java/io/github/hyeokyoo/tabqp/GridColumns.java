package io.github.hyeokyoo.tabqp;

import java.util.ArrayList;
import java.util.Collections;

/** Shared limits and geometry validation for the phone's portrait Quick Settings grid. */
final class GridColumns {
    static final int MIN = 4;
    static final int DEFAULT = 4;
    static final int MAX = 8;

    static int clamp(int columns) {
        return Math.max(MIN, Math.min(MAX, columns));
    }

    /**
     * Build an order-independent signature for a list of [x, y, width, height] rectangles.
     * Invalid geometry returns null so an invalid layout can never acknowledge a saved width.
     */
    static String geometrySignature(int[][] geometry, int columns) {
        if (geometry == null || columns < MIN || columns > MAX) return null;
        ArrayList<String> rectangles = new ArrayList<>(geometry.length);
        for (int[] rect : geometry) {
            if (rect == null || rect.length != 4) return null;
            int x = rect[0], y = rect[1], width = rect[2], height = rect[3];
            if (x < 0 || y < 0 || width < 1 || height < 1
                    || (long) x + width > columns) return null;
            rectangles.add(x + "," + y + "," + width + "," + height);
        }
        Collections.sort(rectangles);
        StringBuilder signature = new StringBuilder().append(rectangles.size()).append(':');
        for (String rectangle : rectangles) signature.append(rectangle).append(';');
        return signature.toString();
    }

    private GridColumns() {
    }
}
