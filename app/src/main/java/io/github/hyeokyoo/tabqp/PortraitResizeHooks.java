package io.github.hyeokyoo.tabqp;

import android.app.AndroidAppHelper;
import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Extends Samsung's portrait resize constraints and validator to the selected grid width.
 * Tile-specific minimums and heights are retained; Multi-SIM's default span is tracked
 * separately because Samsung injects it dynamically instead of persisting it as GridTileData.
 */
final class PortraitResizeHooks {
    private static final String ITEMS = Stock.QS + "domain.model.items.";
    private static final String CONSTRAINTS = Stock.QS + "domain.model.SpanSizeConstraints";
    private static final String GRID_TILE_ITEM = ITEMS + "GridTileItem";
    private static final String MULTI_SIM = ITEMS + "MultiSimPreferredBar";
    private static final String MEDIA_PLAYER = ITEMS + "MediaPlayer";
    private static final String VALIDATOR = "validateTileSpanSize-2NWLvuI";
    private static final String MULTI_SIM_MARKER = "tabqp_multisim_span_width_v2";
    private static final int MULTI_SIM_MIN_WIDTH = MultiSimSpanPolicy.MIN_WIDTH;

    private static volatile Constructor<?> constraintsConstructor;
    private static volatile Method intSizeBox;
    private static volatile boolean constraintsLogged;
    private static volatile boolean validatorLogged;
    private static volatile boolean multiSimAffordanceLogged;

    private static final String[] TILE_TYPES = {
            GRID_TILE_ITEM,
            ITEMS + "Bar",
            ITEMS + "BarWithTile",
            ITEMS + "LegacyMediaPlayer",
            MEDIA_PLAYER,
            MULTI_SIM,
            ITEMS + "QuickTile",
            ITEMS + "QuickTileDrawer"
    };

    static void install(ClassLoader loader) {
        resolveValueTypes(loader);
        attempt("resize affordance constraints", () -> hookConstraints(loader));
        attempt("resize drag validator", () -> hookValidators(loader));
        attempt("Multi-SIM resize affordance", () -> hookMultiSimResizeEnabled(loader));
        attempt("Multi-SIM default span", () -> hookMultiSimDefaultSpan(loader));
        attempt("Multi-SIM committed span", () -> hookMultiSimCommit(loader));
    }

    private interface Step {
        void run() throws Throwable;
    }

    private static void attempt(String label, Step step) {
        try {
            step.run();
        } catch (Throwable t) {
            Util.log(label + " hook unavailable: " + t);
        }
    }

    private static void resolveValueTypes(ClassLoader loader) {
        try {
            Class<?> constraints = XposedHelpers.findClass(CONSTRAINTS, loader);
            Class<?> marker = XposedHelpers.findClass(
                    "kotlin.jvm.internal.DefaultConstructorMarker", loader);
            constraintsConstructor = constraints.getDeclaredConstructor(long.class, long.class, marker);
            constraintsConstructor.setAccessible(true);

            Class<?> intSize = XposedHelpers.findClass("androidx.compose.ui.unit.IntSize", loader);
            intSizeBox = intSize.getDeclaredMethod("box-impl", long.class);
            intSizeBox.setAccessible(true);
        } catch (Throwable t) {
            Util.log("resize value-type resolution failed; constraint and drag hooks will skip: " + t);
        }
    }

    private static void hookConstraints(ClassLoader loader) throws Throwable {
        Constructor<?> constructor = constraintsConstructor;
        if (constructor == null) throw new IllegalStateException("SpanSizeConstraints constructor unresolved");

        Set<Method> hooked = new HashSet<>();
        int count = 0;

        for (String className : TILE_TYPES) {
            Class<?> tileType = XposedHelpers.findClassIfExists(className, loader);
            if (tileType == null) continue;

            for (Method method : hierarchyMethods(tileType)) {
                Class<?>[] p = method.getParameterTypes();
                if (!"resizeConstraints".equals(method.getName())
                        || p.length != 1 || p[0] != int.class
                        || Modifier.isAbstract(method.getModifiers())
                        || method.getReturnType() != constructor.getDeclaringClass()
                        || !hooked.add(method)) {
                    continue;
                }

                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (PortraitQuickSettingsHooks.isPortrait()) {
                            param.args[0] = Prefs.portraitColumns();
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!PortraitQuickSettingsHooks.isPortrait() || param.getResult() == null) return;
                        try {
                            int columns = Prefs.portraitColumns();
                            long min = XposedHelpers.getLongField(param.getResult(), "min");
                            long max = XposedHelpers.getLongField(param.getResult(), "max");

                            int minWidth = Math.max(1, (int) (min >> 32));
                            int minHeight = Math.max(1, (int) min);
                            int maxHeight = Math.max(1, (int) max);
                            int originalMaxWidth = Math.max(1, (int) (max >> 32));
                            // Only replace Samsung's stock four-column ceiling when the
                            // model was actually capped at four or wider. Smaller tile-specific
                            // maxima (for example one- and two-column bars) remain untouched.
                            int maxWidth = originalMaxWidth >= GridColumns.MIN
                                    ? Math.min(columns, originalMaxWidth == GridColumns.MIN
                                            ? columns : originalMaxWidth)
                                    : Math.min(originalMaxWidth, columns);

                            if (isMultiSim(param.thisObject) && originalMaxWidth >= MULTI_SIM_MIN_WIDTH) {
                                minWidth = Math.min(MULTI_SIM_MIN_WIDTH, maxWidth);
                            } else {
                                minWidth = Math.min(minWidth, maxWidth);
                            }
                            maxWidth = Math.max(minWidth, maxWidth);

                            Object adjusted = constructor.newInstance(
                                    pack(minWidth, minHeight), pack(maxWidth, maxHeight), null);
                            param.setResult(adjusted);

                            if (!constraintsLogged) {
                                constraintsLogged = true;
                                Util.log("portrait resize affordance constraints now expose up to "
                                        + columns + " columns while retaining tile minimums/heights");
                            }
                        } catch (Throwable t) {
                            Util.log("resize constraint result adjustment skipped: " + t);
                        }
                    }
                });
                count++;
            }
        }

        if (count == 0) throw new NoSuchMethodException("GridTileItem.resizeConstraints(int)");
        Util.log("portrait resize constraint hooks installed: " + count);
    }

    private static void hookValidators(ClassLoader loader) throws Throwable {
        Method box = intSizeBox;
        if (box == null) throw new IllegalStateException("IntSize.box-impl(long) unresolved");

        Set<Method> hooked = new HashSet<>();
        int count = 0;

        for (String className : TILE_TYPES) {
            Class<?> tileType = XposedHelpers.findClassIfExists(className, loader);
            if (tileType == null) continue;

            for (Method method : hierarchyMethods(tileType)) {
                Class<?>[] p = method.getParameterTypes();
                if (!method.getName().startsWith(VALIDATOR)
                        || p.length != 4
                        || Modifier.isAbstract(method.getModifiers())
                        || p[0] != int.class || p[1] != long.class
                        || p[2] != long.class || p[3] != long.class
                        || !"androidx.compose.ui.unit.IntSize".equals(method.getReturnType().getName())
                        || !hooked.add(method)) {
                    continue;
                }

                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (PortraitQuickSettingsHooks.isPortrait()) {
                            param.args[0] = Prefs.portraitColumns();
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!PortraitQuickSettingsHooks.isPortrait() || param.getResult() == null) return;
                        try {
                            int columns = Prefs.portraitColumns();
                            long requested = (Long) param.args[1];
                            long offset = (Long) param.args[2];

                            int requestedWidth = (int) (requested >> 32);
                            int x = (int) (offset >> 32);
                            int available = Math.max(1, columns - Math.max(0, x));
                            int minimum = isMultiSim(param.thisObject)
                                    ? Math.min(MULTI_SIM_MIN_WIDTH, available) : 1;
                            int desiredWidth = Math.max(minimum, Math.min(requestedWidth, available));

                            long current = XposedHelpers.getLongField(param.getResult(), "packedValue");
                            int currentWidth = (int) (current >> 32);
                            int height = (int) current;
                            if (height <= 0) return;

                            if (desiredWidth != currentWidth) {
                                Object corrected = box.invoke(null, pack(desiredWidth, height));
                                param.setResult(corrected);

                                if (param.thisObject != null
                                        && MEDIA_PLAYER.equals(param.thisObject.getClass().getName())) {
                                    Object flow = XposedHelpers.getObjectField(
                                            param.thisObject, "_currentResizeSize");
                                    XposedHelpers.callMethod(flow, "setValue", corrected);
                                }
                            }

                            if (!validatorLogged) {
                                validatorLogged = true;
                                Util.log("portrait resize validator now accepts widths through "
                                        + columns + " and clamps to the remaining row space");
                            }
                        } catch (Throwable t) {
                            Util.log("resize drag validator correction skipped: " + t);
                        }
                    }
                });
                count++;
            }
        }

        if (count == 0) throw new NoSuchMethodException("GridTileItem.validateTileSpanSize-2NWLvuI");
        Util.log("portrait resize drag validator hooks installed: " + count);
    }

    private static void hookMultiSimResizeEnabled(ClassLoader loader) throws Throwable {
        Class<?> multiSim = XposedHelpers.findClass(MULTI_SIM, loader);
        Set<Method> hooked = new HashSet<>();
        int count = 0;

        for (Method method : hierarchyMethods(multiSim)) {
            if (!"isResizeEnabled".equals(method.getName())
                    || method.getParameterTypes().length != 0
                    || method.getReturnType() != boolean.class) {
                continue;
            }

            if (!Modifier.isAbstract(method.getModifiers())) {
                if (!hooked.add(method)) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (PortraitQuickSettingsHooks.isPortrait()
                                && Prefs.portraitColumns() > GridColumns.MIN
                                && multiSim.isInstance(param.thisObject)) {
                            enableMultiSimResize(param);
                        }
                    }
                });
                count++;
                continue;
            }

            if (!method.getDeclaringClass().isInterface()) continue;
            Class<?> defaults = XposedHelpers.findClassIfExists(
                    method.getDeclaringClass().getName() + "$DefaultImpls", loader);
            if (defaults == null) continue;

            for (Method helper : defaults.getDeclaredMethods()) {
                Class<?>[] p = helper.getParameterTypes();
                if (!"isResizeEnabled".equals(helper.getName())
                        || !Modifier.isStatic(helper.getModifiers())
                        || helper.getReturnType() != boolean.class
                        || p.length != 1
                        || !p[0].isAssignableFrom(multiSim)
                        || !hooked.add(helper)) {
                    continue;
                }

                XposedBridge.hookMethod(helper, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object receiver = param.args.length == 0 ? null : param.args[0];
                        if (PortraitQuickSettingsHooks.isPortrait()
                                && Prefs.portraitColumns() > GridColumns.MIN
                                && multiSim.isInstance(receiver)) {
                            enableMultiSimResize(param);
                        }
                    }
                });
                count++;
            }
        }

        if (count == 0) {
            Util.log("Multi-SIM isResizeEnabled class/interface implementation not found; "
                    + "constraints and validators remain independently installed");
            return;
        }

        Util.log("Multi-SIM resize affordance hooks installed across class/interface defaults: " + count);
    }

    private static void enableMultiSimResize(XC_MethodHook.MethodHookParam param) {
        param.setResult(true);
        if (!multiSimAffordanceLogged) {
            multiSimAffordanceLogged = true;
            Util.log("Multi-SIM native resize-enabled path now exposes the resize affordance");
        }
    }

    private static void hookMultiSimDefaultSpan(ClassLoader loader) throws Throwable {
        Class<?> multiSim = XposedHelpers.findClass(MULTI_SIM, loader);
        int getterCount = 0;

        for (Method method : multiSim.getDeclaredMethods()) {
            if (!method.getName().startsWith("getDefaultSpanSize-")
                    || method.getParameterTypes().length != 0
                    || method.getReturnType() != long.class) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!PortraitQuickSettingsHooks.isPortrait()
                            || !(param.getResult() instanceof Long)) {
                        return;
                    }

                    long current = (Long) param.getResult();
                    int height = (int) current;
                    int width = readMultiSimSpanWidth(Prefs.portraitColumns());
                    if (height > 0 && width > 0) {
                        param.setResult(pack(width, height));
                    }
                }
            });
            getterCount++;
        }

        int constructorCount = 0;
        for (Constructor<?> constructor : multiSim.getDeclaredConstructors()) {
            XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!PortraitQuickSettingsHooks.isPortrait()) return;
                    try {
                        long current = XposedHelpers.getLongField(param.thisObject, "defaultSpanSize");
                        int height = Math.max(1, (int) current);
                        int width = readMultiSimSpanWidth(Prefs.portraitColumns());
                        XposedHelpers.setLongField(param.thisObject, "defaultSpanSize", pack(width, height));
                    } catch (Throwable t) {
                        Util.log("Multi-SIM constructor default span update skipped: " + t);
                    }
                }
            });
            constructorCount++;
        }

        if (getterCount == 0 && constructorCount == 0) {
            throw new NoSuchMethodException("MultiSimPreferredBar default span getter/constructor");
        }
        Util.log("Multi-SIM saved default span hooks installed (getters="
                + getterCount + ", constructors=" + constructorCount + ")");
    }

    private static void hookMultiSimCommit(ClassLoader loader) throws Throwable {
        Class<?> scene = XposedHelpers.findClass(Stock.QS + "ui.panel.QuickSettingSceneViewModel", loader);
        int count = 0;

        for (Method method : scene.getDeclaredMethods()) {
            if (!"commitResizeTiles".equals(method.getName())
                    || method.getParameterTypes().length != 0) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object store = XposedHelpers.getObjectField(param.thisObject, "$$delegate_2");
                        int oldWidth = findMultiSimWidth(
                                PortraitQuickSettingsHooks.readCurrentPanelItems(store));
                        param.setObjectExtra("tabqp_multisim_old_width", oldWidth);
                    } catch (Throwable ignored) {
                        param.setObjectExtra("tabqp_multisim_old_width", -1);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.getThrowable() != null || !PortraitQuickSettingsHooks.isPortrait()) return;
                    try {
                        Object store = XposedHelpers.getObjectField(param.thisObject, "$$delegate_2");
                        int newWidth = findMultiSimWidth(
                                PortraitQuickSettingsHooks.readCurrentPanelItems(store));
                        Object oldValue = param.getObjectExtra("tabqp_multisim_old_width");
                        int oldWidth = oldValue instanceof Integer ? (Integer) oldValue : -1;

                        if (newWidth > 0 && newWidth != oldWidth) {
                            writeMultiSimSpanWidth(Prefs.portraitColumns(), newWidth);
                            Util.log("Multi-SIM resized span recorded after native resize commit: "
                                    + newWidth + " columns");
                        }
                    } catch (Throwable t) {
                        Util.log("Multi-SIM committed span capture skipped: " + t);
                    }
                }
            });
            count++;
        }

        if (count == 0) {
            Util.log("QuickSettingSceneViewModel.commitResizeTiles() not found; "
                    + "native Multi-SIM default span remains active");
        } else {
            Util.log("Multi-SIM native resize-commit tracking installed: " + count);
        }
    }

    private static int findMultiSimWidth(List<?> items) {
        if (items == null) return -1;
        for (Object item : items) {
            try {
                Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
                if (tile != null && MULTI_SIM.equals(tile.getClass().getName())) {
                    return XposedHelpers.getIntField(item, "spanWidth");
                }
            } catch (Throwable ignored) {
                // A non-Multi-SIM item does not satisfy this lookup.
            }
        }
        return -1;
    }

    static int readMultiSimSpanWidth(int columns) {
        columns = GridColumns.clamp(columns);
        // Keep Samsung's native 4x1 default unless a committed custom span exists.
        // Using the selected grid width here made Multi-SIM fill all five columns;
        // TilePacking then placed the following tile at x=5, outside a 5-column grid.
        int fallback = MultiSimSpanPolicy.defaultWidth(columns);

        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return fallback;

            File file = new File(app.getFilesDir(), MULTI_SIM_MARKER);
            if (!file.isFile() || file.length() > 24) return fallback;

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                if (line == null) return fallback;
                String[] parts = line.trim().split(":", -1);
                if (parts.length != 2) return fallback;

                int savedColumns = Integer.parseInt(parts[0]);
                int savedWidth = Integer.parseInt(parts[1]);
                return MultiSimSpanPolicy.restoreSavedWidth(
                        savedColumns, savedWidth, columns);
            }
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean writeMultiSimSpanWidth(int columns, int width) {
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null || columns < GridColumns.MIN || columns > GridColumns.MAX
                    || width < MULTI_SIM_MIN_WIDTH || width > columns) {
                return false;
            }

            File file = new File(app.getFilesDir(), MULTI_SIM_MARKER);
            File temp = new File(app.getFilesDir(), MULTI_SIM_MARKER + ".tmp");
            try (FileOutputStream stream = new FileOutputStream(temp, false)) {
                stream.write((columns + ":" + width).getBytes(StandardCharsets.UTF_8));
                stream.getFD().sync();
            }

            if (!temp.renameTo(file)) {
                temp.delete();
                return false;
            }
            return true;
        } catch (Throwable t) {
            Util.log("Multi-SIM span marker write skipped: " + t);
            return false;
        }
    }

    private static List<Method> hierarchyMethods(Class<?> root) {
        ArrayList<Method> methods = new ArrayList<>();
        Set<Class<?>> visited = new HashSet<>();
        ArrayDeque<Class<?>> pending = new ArrayDeque<>();
        pending.add(root);

        while (!pending.isEmpty()) {
            Class<?> current = pending.removeFirst();
            if (current == null || current == Object.class || !visited.add(current)) continue;

            for (Method method : current.getDeclaredMethods()) {
                if (!methods.contains(method)) methods.add(method);
            }

            Class<?> parent = current.getSuperclass();
            if (parent != null && parent != Object.class) pending.addLast(parent);
            for (Class<?> iface : current.getInterfaces()) pending.addLast(iface);
        }

        return methods;
    }

    private static boolean isMultiSim(Object item) {
        return item != null && MULTI_SIM.equals(item.getClass().getName());
    }

    private static long pack(int width, int height) {
        return ((long) width << 32) | (height & 0xffffffffL);
    }

    private PortraitResizeHooks() {}
}
