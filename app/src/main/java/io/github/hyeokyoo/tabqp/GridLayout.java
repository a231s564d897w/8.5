package io.github.hyeokyoo.tabqp;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure-Java portrait tile geometry normalization shared by hooks and host regression tests. */
final class GridLayout {
    private static final int MAX_GRID_ROWS = 4_096;
    private static final int MAX_SEARCH_ROWS = 4_096;

    static final class Tile {
        final Object payload;
        final Object identity;
        final int x;
        final int y;
        final int width;
        final int height;
        final boolean fullWidth;
        /** Positive value pins a dynamic tile's span to its separately persisted width. */
        final int fixedWidth;

        Tile(Object payload, Object identity, int x, int y, int width, int height,
             boolean fullWidth) {
            this(payload, identity, x, y, width, height, fullWidth, 0);
        }

        Tile(Object payload, Object identity, int x, int y, int width, int height,
             boolean fullWidth, int fixedWidth) {
            this.payload = payload;
            this.identity = identity;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.fullWidth = fullWidth;
            this.fixedWidth = fixedWidth;
        }

        Tile at(int nextX, int nextY, int nextWidth) {
            return new Tile(payload, identity, nextX, nextY, nextWidth, height,
                    fullWidth, fixedWidth);
        }
    }

    static List<Tile> normalize(List<Tile> source, int sourceColumns,
                                int targetColumns, boolean portrait) {
        requireColumns(sourceColumns);
        requireColumns(targetColumns);
        if (source == null) throw new IllegalArgumentException("source list is null");
        if (!portrait || source.isEmpty()) return new ArrayList<>(source);

        boolean needsNormalization = sourceColumns != targetColumns;
        if (!needsNormalization) {
            for (Tile tile : source) {
                if (tile == null) continue;
                if ((tile.fullWidth && tile.width != targetColumns)
                        || (tile.fixedWidth > 0
                        && tile.width != Math.min(targetColumns, tile.fixedWidth))) {
                    needsNormalization = true;
                    break;
                }
            }
        }
        if (!needsNormalization) {
            // Samsung's editor can feed us an already-expanded-width list with a
            // collision or an out-of-bounds rectangle. Equal source/target widths
            // must not bypass validation: that was the path that let x=5 and x=6
            // survive even when the selected grid was only five columns wide.
            try {
                validateNoOverlap(source, targetColumns);
            } catch (IllegalArgumentException invalidGeometry) {
                needsNormalization = true;
            }
        }
        if (!needsNormalization) return new ArrayList<>(source);

        Set<Object> identities = new HashSet<>();
        List<IndexedTile> ordered = new ArrayList<>(source.size());
        for (int index = 0; index < source.size(); index++) {
            Tile tile = source.get(index);
            validateTile(tile);
            if (!identities.add(tile.identity)) {
                throw new IllegalArgumentException("duplicate tile identity: " + tile.identity);
            }
            boolean alreadyExpanded = (long) tile.x + tile.width > sourceColumns;
            ordered.add(new IndexedTile(tile, index, alreadyExpanded));
        }

        ordered.sort(Comparator
                .comparingInt((IndexedTile value) -> value.alreadyExpanded ? 0 : 1)
                .thenComparingInt(value -> value.tile.y)
                .thenComparingInt(value -> value.tile.x)
                .thenComparingInt(value -> value.index));

        Occupancy occupancy = new Occupancy(targetColumns);
        Tile[] result = new Tile[source.size()];

        for (IndexedTile indexed : ordered) {
            Tile tile = indexed.tile;
            int width;
            if (tile.fullWidth) {
                width = targetColumns;
            } else if (tile.fixedWidth > 0) {
                width = Math.max(1, Math.min(targetColumns, tile.fixedWidth));
            } else if (indexed.alreadyExpanded) {
                width = Math.max(1, Math.min(targetColumns, tile.width));
            } else {
                width = Math.max(1, Math.min(targetColumns,
                        scalePositive(tile.width, sourceColumns, targetColumns)));
            }

            int preferredX = indexed.alreadyExpanded
                    ? tile.x : scalePositive(tile.x, sourceColumns, targetColumns);
            preferredX = Math.max(0, Math.min(targetColumns - width, preferredX));
            int preferredY = Math.max(0, tile.y);
            int[] position = occupancy.nearestFree(preferredX, preferredY, width, tile.height);
            occupancy.place(position[0], position[1], width, tile.height);
            result[indexed.index] = tile.at(position[0], position[1], width);
        }

        List<Tile> normalized = new ArrayList<>(result.length);
        for (Tile tile : result) {
            if (tile == null) throw new IllegalStateException("normalization lost a tile");
            normalized.add(tile);
        }
        return normalized;
    }

    /**
     * Packs the input sequence from the top-left in row-major order while preserving
     * each tile's span. Unlike normalize(), this intentionally ignores saved x/y so
     * a source list packed for four columns fills a wider Available Tiles grid.
     */
    static List<Tile> packRowMajor(List<Tile> source, int targetColumns) {
        requireColumns(targetColumns);
        if (source == null) throw new IllegalArgumentException("source list is null");
        if (source.isEmpty()) return new ArrayList<>();

        Set<Object> identities = new HashSet<>();
        Occupancy occupancy = new Occupancy(targetColumns);
        List<Tile> packed = new ArrayList<>(source.size());
        for (Tile tile : source) {
            validateTile(tile);
            if (!identities.add(tile.identity)) {
                throw new IllegalArgumentException("duplicate tile identity: " + tile.identity);
            }
            int width;
            if (tile.fullWidth) width = targetColumns;
            else if (tile.fixedWidth > 0) width = Math.max(1, Math.min(targetColumns, tile.fixedWidth));
            else width = Math.max(1, Math.min(targetColumns, tile.width));
            int[] position = occupancy.firstFree(width, tile.height);
            occupancy.place(position[0], position[1], width, tile.height);
            packed.add(tile.at(position[0], position[1], width));
        }
        return packed;
    }

    static void validateNoOverlap(List<Tile> tiles, int columns) {
        requireColumns(columns);
        Occupancy occupancy = new Occupancy(columns);
        for (Tile tile : tiles) {
            validateTile(tile);
            occupancy.place(tile.x, tile.y, tile.width, tile.height);
        }
    }

    private static void validateTile(Tile tile) {
        if (tile == null) throw new IllegalArgumentException("tile is null");
        if (tile.identity == null) throw new IllegalArgumentException("tile identity is null");
        if (tile.x < 0 || tile.y < 0 || tile.width < 1 || tile.height < 1
                || (long) tile.y + tile.height > MAX_GRID_ROWS) {
            throw new IllegalArgumentException("invalid tile geometry: " + tile.identity);
        }
    }

    private static int scalePositive(int value, int sourceColumns, int targetColumns) {
        long scaled = ((long) value * targetColumns + sourceColumns / 2L) / sourceColumns;
        return (int) Math.min(Integer.MAX_VALUE, scaled);
    }

    private static void requireColumns(int columns) {
        if (columns < GridColumns.MIN || columns > GridColumns.MAX) {
            throw new IllegalArgumentException("column count outside supported range: " + columns);
        }
    }

    private static final class IndexedTile {
        final Tile tile;
        final int index;
        final boolean alreadyExpanded;

        IndexedTile(Tile tile, int index, boolean alreadyExpanded) {
            this.tile = tile;
            this.index = index;
            this.alreadyExpanded = alreadyExpanded;
        }
    }

    private static final class Occupancy {
        final int columns;
        final List<boolean[]> rows = new ArrayList<>();

        Occupancy(int columns) { this.columns = columns; }

        boolean isFree(int x, int y, int width, int height) {
            if (x < 0 || y < 0 || width < 1 || height < 1
                    || (long) x + width > columns
                    || (long) y + height > MAX_GRID_ROWS) return false;
            int rowEnd = y + height;
            for (int row = y; row < rowEnd && row < rows.size(); row++) {
                for (int column = x; column < x + width; column++) {
                    if (rows.get(row)[column]) return false;
                }
            }
            return true;
        }

        void place(int x, int y, int width, int height) {
            if (!isFree(x, y, width, height)) {
                throw new IllegalArgumentException("overlap or out-of-bounds placement");
            }
            int rowEnd = y + height;
            while (rows.size() < rowEnd) rows.add(new boolean[columns]);
            for (int row = y; row < rowEnd; row++) {
                for (int column = x; column < x + width; column++) {
                    rows.get(row)[column] = true;
                }
            }
        }

        int[] firstFree(int width, int height) {
            if (width < 1 || width > columns || height < 1 || height > MAX_GRID_ROWS) {
                throw new IllegalArgumentException("tile span cannot fit grid");
            }
            int maxStartRow = MAX_GRID_ROWS - height;
            for (int row = 0; row <= maxStartRow; row++) {
                for (int column = 0; column + width <= columns; column++) {
                    if (isFree(column, row, width, height)) return new int[]{column, row};
                }
            }
            throw new IllegalStateException("no free tile position within grid safety limit");
        }

        int[] nearestFree(int preferredX, int preferredY, int width, int height) {
            if (width < 1 || width > columns || height < 1 || height > MAX_GRID_ROWS) {
                throw new IllegalArgumentException("tile span cannot fit grid");
            }
            int targetX = Math.max(0, Math.min(columns - width, preferredX));
            int targetY = Math.max(0, preferredY);
            int maxStartRow = MAX_GRID_ROWS - height;
            if (targetY > maxStartRow) {
                throw new IllegalArgumentException("tile y coordinate exceeds grid safety limit");
            }
            long finalRowExclusive = Math.min((long) maxStartRow + 1L,
                    (long) targetY + MAX_SEARCH_ROWS);
            for (int row = targetY; row < finalRowExclusive; row++) {
                for (int distance = 0; distance < columns; distance++) {
                    int right = targetX + distance;
                    if (right + width <= columns && isFree(right, row, width, height)) {
                        return new int[]{right, row};
                    }
                    int left = targetX - distance;
                    if (distance > 0 && left >= 0 && isFree(left, row, width, height)) {
                        return new int[]{left, row};
                    }
                }
            }
            throw new IllegalStateException("no free tile position within search limit");
        }
    }

    private GridLayout() {}
}
