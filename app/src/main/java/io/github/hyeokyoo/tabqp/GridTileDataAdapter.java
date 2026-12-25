package io.github.hyeokyoo.tabqp;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Reflows Samsung's persisted GridTileData before it enters the portrait panel model.
 * This is intentionally separate from QSPanelItemAdapter: TileLoadPostprocessor runs
 * before Samsung builds QSPanelItem wrappers and is the place where One UI 8.5 otherwise
 * forces portrait tile coordinates back into its stock four-column layout.
 */
final class GridTileDataAdapter {
    private static final String QUICK_TILE_BOX = "QuickTileBox";

    private final Class<?> dataClass;
    private final Field type;
    private final Field spec;
    private final Field spanX;
    private final Field spanY;
    private final Field spanWidth;
    private final Field spanHeight;
    private final Constructor<?> constructor;

    GridTileDataAdapter(Class<?> dataClass) throws ReflectiveOperationException {
        if (dataClass == null) throw new IllegalArgumentException("GridTileData class is null");
        this.dataClass = dataClass;
        type = findField(dataClass, "type", String.class);
        spec = findField(dataClass, "spec", String.class);
        spanX = findField(dataClass, "spanX", int.class);
        spanY = findField(dataClass, "spanY", int.class);
        spanWidth = findField(dataClass, "spanWidth", int.class);
        spanHeight = findField(dataClass, "spanHeight", int.class);
        constructor = dataClass.getDeclaredConstructor(
                String.class, String.class, int.class, int.class, int.class, int.class);
        constructor.setAccessible(true);
    }

    boolean supports(List<?> items) {
        if (items == null) return true;
        for (Object item : items) {
            if (item == null || !dataClass.isInstance(item)) return false;
        }
        return true;
    }

    /**
     * Preserve valid saved coordinates, move only out-of-range/colliding tiles, and keep
     * every input item. QuickTileBox stays at Samsung's stock four-column outer span until
     * a dedicated collision-safe expansion policy is implemented. Multi-SIM keeps its
     * separate, independently persisted width rather than inheriting the grid width.
     */
    List<?> normalize(List<?> source, int sourceColumns, int targetColumns,
                      boolean portrait, int multiSimWidth)
            throws ReflectiveOperationException {
        if (source == null || source.isEmpty() || !portrait) return source;
        if (!supports(source)) {
            throw new IllegalArgumentException("postprocessor list contains a non-GridTileData value");
        }

        List<GridLayout.Tile> input = new ArrayList<>(source.size());
        for (Object item : source) {
            String tileType = (String) type.get(item);
            String tileSpec = (String) spec.get(item);
            int x = spanX.getInt(item);
            int y = spanY.getInt(item);
            int width = spanWidth.getInt(item);
            int height = spanHeight.getInt(item);

            boolean quickTileBox = QUICK_TILE_BOX.equals(tileType);
            int fixedWidth = quickTileBox
                    ? Math.min(GridColumns.MIN, Math.max(1, width))
                    : isMultiSim(tileType) ? multiSimWidth : 0;
            input.add(new GridLayout.Tile(item, new IdentityToken(item),
                    x, y, width, height, false, fixedWidth));
        }

        List<GridLayout.Tile> normalized = GridLayout.normalize(
                input, sourceColumns, targetColumns, true);
        boolean changed = false;
        for (int i = 0; i < input.size(); i++) {
            GridLayout.Tile before = input.get(i);
            GridLayout.Tile after = normalized.get(i);
            if (before.x != after.x || before.y != after.y
                    || before.width != after.width || before.height != after.height) {
                changed = true;
                break;
            }
        }
        if (!changed) return source;

        List<Object> result = new ArrayList<>(normalized.size());
        for (int i = 0; i < normalized.size(); i++) {
            GridLayout.Tile before = input.get(i);
            GridLayout.Tile after = normalized.get(i);
            if (before.x == after.x && before.y == after.y
                    && before.width == after.width && before.height == after.height) {
                result.add(before.payload);
                continue;
            }
            Object original = before.payload;
            result.add(constructor.newInstance(
                    type.get(original), spec.get(original),
                    after.x, after.y, after.width, after.height));
        }
        if (result.size() != source.size()) {
            throw new IllegalStateException("GridTileData reflow changed item count");
        }
        return result;
    }

    private static boolean isMultiSim(String tileType) {
        if (tileType == null) return false;
        String normalized = tileType.replace("_", "").replace("-", "")
                .toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("multisimpreferred");
    }

    private static Field findField(Class<?> type, String name, Class<?> requiredType)
            throws NoSuchFieldException {
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                if (field.getType() != requiredType) {
                    throw new NoSuchFieldException(name + " has unexpected type " + field.getType());
                }
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                if (e.getMessage() != null && e.getMessage().startsWith(name + " has unexpected type")) {
                    throw e;
                }
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static final class IdentityToken {
        private final Object item;
        IdentityToken(Object item) { this.item = item; }
        @Override public boolean equals(Object other) {
            return other instanceof IdentityToken && ((IdentityToken) other).item == item;
        }
        @Override public int hashCode() { return System.identityHashCode(item); }
    }
}
