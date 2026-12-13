package io.github.hyeokyoo.tabqp;

/** Shared limits for the phone's portrait Quick Settings grid. */
final class GridColumns {
    static final int MIN = 4;
    static final int DEFAULT = 4;
    static final int MAX = 8;

    static int clamp(int columns) {
        return Math.max(MIN, Math.min(MAX, columns));
    }

    private GridColumns() {
    }
}
