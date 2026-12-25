package io.github.hyeokyoo.tabqp;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Converts the mapped QSPanelItem wrapper to/from GridLayout. Reflection is resolved once;
 * Samsung's native store and editor remain the owners of tile state.
 */
final class QSPanelItemAdapter {
    private static final String QUICK_TILE_BOX_CLASS =
            Stock.QS + "domain.model.items.QuickTileBox";
    private static final String MULTI_SIM_CLASS =
            Stock.QS + "domain.model.items.MultiSimPreferredBar";

    private final Class<?> itemClass;
    private final Field spanWidth;
    private final Field spanHeight;
    private final Field spanOffset;
    private final Field gridTileItem;
    private final Method copyDefault;
    private final int copySpanIndex;
    private final int copyMaskIndex;

    QSPanelItemAdapter(Class<?> itemClass) throws ReflectiveOperationException {
        if (itemClass == null) throw new IllegalArgumentException("QSPanelItem class is null");
        this.itemClass = itemClass;
        spanWidth = findField(itemClass, "spanWidth", int.class);
        spanHeight = findField(itemClass, "spanHeight", int.class);
        spanOffset = findField(itemClass, "spanOffset", long.class);
        gridTileItem = findField(itemClass, "gridTileItem", null);

        CopySignature signature = resolveCopyDefault(itemClass);
        copyDefault = signature.method;
        copySpanIndex = signature.spanIndex;
        copyMaskIndex = signature.maskIndex;
    }

    /** Returns the original list if geometry is unchanged; otherwise rebuilds only changed items. */
    List<?> normalize(List<?> source, int sourceColumns, int targetColumns, boolean portrait)
            throws ReflectiveOperationException {
        return normalize(source, sourceColumns, targetColumns, portrait, 0);
    }

    /**
     * Dynamic Multi-SIM width is stored separately from ordinary GridTileData. A positive
     * multiSimWidth pins that wrapper to the already-scaled sidecar width while the other
     * items continue to use the shared grid normalizer.
     */
    List<?> normalize(List<?> source, int sourceColumns, int targetColumns,
                      boolean portrait, int multiSimWidth)
            throws ReflectiveOperationException {
        if (source == null || source.isEmpty()) return source;

        List<GridLayout.Tile> input = new ArrayList<>(source.size());
        for (Object item : source) {
            if (item == null || !itemClass.isInstance(item)) {
                throw new IllegalArgumentException("panel list contains a non-QSPanelItem value");
            }
            int width = spanWidth.getInt(item);
            int height = spanHeight.getInt(item);
            long offset = spanOffset.getLong(item);
            int x = (int) (offset >> 32);
            int y = (int) offset;
            Object wrappedTile = gridTileItem.get(item);
            boolean quickTileBox = wrappedTile != null
                    && QUICK_TILE_BOX_CLASS.equals(wrappedTile.getClass().getName());
            boolean fullWidth = quickTileBox && !portrait;
            int fixedWidth = portrait && quickTileBox
                    ? Math.min(GridColumns.MIN, Math.max(1, width))
                    : portrait && multiSimWidth > 0 && wrappedTile != null
                    && MULTI_SIM_CLASS.equals(wrappedTile.getClass().getName())
                    ? multiSimWidth : 0;
            input.add(new GridLayout.Tile(item, new IdentityToken(item), x, y,
                    width, height, fullWidth, fixedWidth));
        }

        List<GridLayout.Tile> normalized = GridLayout.normalize(
                input, sourceColumns, targetColumns, portrait);
        boolean changed = false;
        for (int i = 0; i < normalized.size(); i++) {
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
            Object original = before.payload;
            if (before.x == after.x && before.y == after.y
                    && before.width == after.width && before.height == after.height) {
                result.add(original);
            } else {
                result.add(copyWithGeometry(original, after.x, after.y, after.width, after.height));
            }
        }
        return result;
    }

    /** Returns true when every element is a QSPanelItem accepted by this adapter. */
    boolean supports(List<?> source) {
        if (source == null) return true;
        for (Object item : source) {
            if (item == null || !itemClass.isInstance(item)) return false;
        }
        return true;
    }

    /**
     * Available Tiles receives a QSPanelItem list already packed for Samsung's stock
     * four-column grid. Rebuild its coordinates in source-list order so the wider
     * SpannableGrid receives cells across every selected column, preserving each span.
     */
    List<?> repackAvailableItems(List<?> source, int targetColumns, int multiSimWidth)
            throws ReflectiveOperationException {
        if (source == null || source.isEmpty()) return source;
        if (targetColumns < GridColumns.MIN || targetColumns > GridColumns.MAX) {
            throw new IllegalArgumentException("Available Tiles column count outside supported range");
        }
        if (!supports(source)) {
            throw new IllegalArgumentException("Available Tiles list contains a non-QSPanelItem value");
        }

        List<GridLayout.Tile> input = new ArrayList<>(source.size());
        for (Object item : source) {
            int width = spanWidth.getInt(item);
            int height = spanHeight.getInt(item);
            Object wrappedTile = gridTileItem.get(item);
            boolean quickTileBox = wrappedTile != null
                    && QUICK_TILE_BOX_CLASS.equals(wrappedTile.getClass().getName());
            int fixedWidth = quickTileBox
                    ? Math.min(GridColumns.MIN, Math.max(1, width))
                    : multiSimWidth > 0 && wrappedTile != null
                    && MULTI_SIM_CLASS.equals(wrappedTile.getClass().getName())
                    ? multiSimWidth : 0;
            input.add(new GridLayout.Tile(item, new IdentityToken(item),
                    0, 0, width, height, false, fixedWidth));
        }

        List<GridLayout.Tile> packed = GridLayout.packRowMajor(input, targetColumns);
        boolean changed = false;
        for (int i = 0; i < packed.size(); i++) {
            GridLayout.Tile before = input.get(i);
            GridLayout.Tile after = packed.get(i);
            if (before.x != after.x || before.y != after.y || before.width != after.width) {
                changed = true;
                break;
            }
        }
        if (!changed) return source;

        List<Object> result = new ArrayList<>(packed.size());
        for (int i = 0; i < packed.size(); i++) {
            GridLayout.Tile before = input.get(i);
            GridLayout.Tile after = packed.get(i);
            if (before.x == after.x && before.y == after.y && before.width == after.width
                    && before.height == after.height) {
                result.add(before.payload);
            } else {
                result.add(copyWithGeometry(before.payload, after.x, after.y,
                        after.width, after.height));
            }
        }
        if (result.size() != source.size()) {
            throw new IllegalStateException("Available Tiles row-major repack changed item count");
        }
        return result;
    }

    private Object copyWithGeometry(Object item, int x, int y, int width, int height)
            throws ReflectiveOperationException {
        Class<?>[] types = copyDefault.getParameterTypes();
        Object[] args = new Object[types.length];
        args[0] = item;
        for (int i = 1; i < types.length; i++) args[i] = defaultValue(types[i]);

        args[copySpanIndex] = width;
        args[copySpanIndex + 1] = height;
        args[copySpanIndex + 2] = pack(x, y);
        int changedBits = (1 << (copySpanIndex - 1))
                | (1 << copySpanIndex) | (1 << (copySpanIndex + 1));
        args[copyMaskIndex] = ~changedBits;

        try {
            Object copied = copyDefault.invoke(null, args);
            if (copied == null || !itemClass.isInstance(copied)) {
                throw new IllegalStateException("QSPanelItem copy default returned an unexpected value");
            }
            return copied;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof ReflectiveOperationException) {
                throw (ReflectiveOperationException) cause;
            }
            throw new IllegalStateException("QSPanelItem copy default failed", cause);
        }
    }

    static boolean isCopyDefaultName(String name) {
        return "copy$default".equals(name)
                || (name != null && name.startsWith("copy-") && name.endsWith("$default"));
    }

    private static CopySignature resolveCopyDefault(Class<?> type) throws NoSuchMethodException {
        Method match = null;
        int spanIndex = -1;
        int maskIndex = -1;
        for (Method method : type.getDeclaredMethods()) {
            if (!isCopyDefaultName(method.getName()) || !Modifier.isStatic(method.getModifiers())
                    || method.getReturnType() != type) continue;
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length < 5 || parameters[0] != type) continue;

            int candidateSpan = -1;
            for (int i = 1; i + 2 < parameters.length; i++) {
                if (parameters[i] == int.class && parameters[i + 1] == int.class
                        && parameters[i + 2] == long.class) {
                    candidateSpan = i;
                    break;
                }
            }
            if (candidateSpan < 1) continue;

            int candidateMask = -1;
            for (int i = parameters.length - 1; i > candidateSpan + 2; i--) {
                if (parameters[i] == int.class) {
                    candidateMask = i;
                    break;
                }
            }
            if (candidateMask <= candidateSpan + 2 || candidateSpan + 1 >= 32) continue;
            if (match != null) {
                throw new NoSuchMethodException("ambiguous QSPanelItem copy default signatures");
            }
            match = method;
            spanIndex = candidateSpan;
            maskIndex = candidateMask;
        }
        if (match == null) throw new NoSuchMethodException("QSPanelItem copy default bridge not found");
        match.setAccessible(true);
        return new CopySignature(match, spanIndex, maskIndex);
    }

    private static Field findField(Class<?> type, String name, Class<?> requiredType)
            throws NoSuchFieldException {
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                if (requiredType != null && field.getType() != requiredType) {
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

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == char.class) return '\0';
        throw new IllegalArgumentException("unsupported primitive type " + type);
    }

    private static long pack(int x, int y) {
        return ((long) x << 32) | (y & 0xffffffffL);
    }

    private static final class IdentityToken {
        private final Object item;
        IdentityToken(Object item) { this.item = item; }
        @Override public boolean equals(Object other) {
            return other instanceof IdentityToken && ((IdentityToken) other).item == item;
        }
        @Override public int hashCode() { return System.identityHashCode(item); }
    }

    private static final class CopySignature {
        final Method method;
        final int spanIndex;
        final int maskIndex;
        CopySignature(Method method, int spanIndex, int maskIndex) {
            this.method = method;
            this.spanIndex = spanIndex;
            this.maskIndex = maskIndex;
        }
    }
}
