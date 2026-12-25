package io.github.hyeokyoo.tabqp;

/**
 * Span policy for Samsung's separately managed Multi-SIM preferred bar.
 *
 * The target One UI 8.5 build creates the dynamic bar with a native 4x1 default.
 * Expanding the selected grid from four to five columns must not silently expand
 * this bar to 5x1: doing so occupies the whole row and makes the next tile start
 * at column six (x=5), outside the selected grid.
 */
final class MultiSimSpanPolicy {
    static final int MIN_WIDTH = 3;
    static int defaultWidth(int targetColumns) {
        int columns = GridColumns.clamp(targetColumns);
        return Math.min(GridColumns.MIN, columns);
    }

    static int restoreSavedWidth(int savedColumns, int savedWidth, int targetColumns) {
        int columns = GridColumns.clamp(targetColumns);
        if (savedColumns < GridColumns.MIN || savedColumns > GridColumns.MAX
                || savedWidth < MIN_WIDTH || savedWidth > savedColumns) {
            return defaultWidth(columns);
        }

        return Math.max(MIN_WIDTH, Math.min(columns,
                Math.round(savedWidth * (columns / (float) savedColumns))));
    }

    private MultiSimSpanPolicy() {}
}
