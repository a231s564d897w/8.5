package io.github.hyeokyoo.tabqp;

import android.app.AndroidAppHelper;
import android.content.res.Configuration;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Lifts One UI 8.5's per-tile four-column resize clamp for portrait Quick Settings.
 *
 * Samsung applies the same limit in two distinct places: resizeConstraints() controls the
 * editor affordance, while validateTileSpanSize() clamps the result again after each drag.
 * Both are hooked. The corrected span is bounded by the selected panel width and remaining
 * space to the tile's right. The expandable Tile Box keeps its independent native rules.
 */
final class PortraitResizeLimits {
    private static final String ITEMS = Stock.QS + "domain.model.items.";
    private static final String CONSTRAINTS = Stock.QS + "domain.model.SpanSizeConstraints";
    private static final String GRID_TILE_ITEM = ITEMS + "GridTileItem";
    private static final String MULTI_SIM = ITEMS + "MultiSimPreferredBar";
    private static final String MEDIA_PLAYER = ITEMS + "MediaPlayer";
    private static final String VALIDATOR = "validateTileSpanSize-2NWLvuI";
    private static final int MULTI_SIM_MIN_COLUMNS = 3;

    private static volatile Constructor<?> constraintsCopy;
    private static volatile Method intSizeBox;
    private static volatile boolean constraintsLogged;
    private static volatile boolean validatorLogged;
    private static volatile boolean multiSimAffordanceCallLogged;
    private static volatile boolean multiSimConstraintsLogged;
    private static volatile boolean multiSimValidatorLogged;
    private static volatile boolean multiSimGetterLogged;
    private static volatile boolean multiSimConstructorLogged;

    private static final String[] VALIDATOR_CLASSES = {
            GRID_TILE_ITEM, ITEMS + "Bar", ITEMS + "BarWithTile",
            ITEMS + "LegacyMediaPlayer", MEDIA_PLAYER, MULTI_SIM, ITEMS + "QuickTile",
            ITEMS + "QuickTileDrawer"
    };

    private static final String[] CONSTRAINT_CLASSES = {
            GRID_TILE_ITEM, ITEMS + "Bar", ITEMS + "BarWithTile",
            ITEMS + "LegacyMediaPlayer", MEDIA_PLAYER, MULTI_SIM,
            ITEMS + "QuickTile", ITEMS + "QuickTileDrawer"
    };

    static void install(ClassLoader cl) throws Exception {
        Class<?> constraints = XposedHelpers.findClass(CONSTRAINTS, cl);
        Class<?> marker = XposedHelpers.findClass("kotlin.jvm.internal.DefaultConstructorMarker", cl);
        constraintsCopy = constraints.getDeclaredConstructor(long.class, long.class, marker);
        constraintsCopy.setAccessible(true);

        Class<?> intSize = XposedHelpers.findClass("androidx.compose.ui.unit.IntSize", cl);
        intSizeBox = intSize.getDeclaredMethod("box-impl", long.class);
        intSizeBox.setAccessible(true);

        hookResizeConstraints(cl);
        hookValidators(cl);
        hookMultiSimResizeEnabled(cl);
        hookMultiSimDefaultSpan(cl);
        hookMultiSimConstructorSpan(cl);
        Util.log("portrait resize hardening installed (constraints + validators + Multi-SIM span)");
    }

    private static void hookResizeConstraints(ClassLoader cl) {
        int hooked = 0;
        for (String name : CONSTRAINT_CLASSES) {
            Class<?> type = XposedHelpers.findClassIfExists(name, cl);
            if (type == null) continue;
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!"resizeConstraints".equals(method.getName())
                        || p.length != 1 || p[0] != int.class
                        || method.getReturnType() != constraintsCopy.getDeclaringClass()) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isPortrait()) param.args[0] = Prefs.portraitColumns();
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortrait() || param.getResult() == null) return;
                        try {
                            Object current = param.getResult();
                            long min = XposedHelpers.getLongField(current, "min");
                            long max = XposedHelpers.getLongField(current, "max");
                            int maxHeight = (int) max;
                            int ceiling = Prefs.portraitColumns();
                            if (maxHeight <= 0 || ceiling <= 0) return;
                            boolean multiSim = param.thisObject != null
                                    && MULTI_SIM.equals(param.thisObject.getClass().getName());
                            long adjustedMin = min;
                            if (multiSim) {
                                int minWidth = (int) (min >> 32);
                                int minHeight = (int) min;
                                if (minWidth >= ceiling) {
                                    adjustedMin = pack(Math.min(MULTI_SIM_MIN_COLUMNS, ceiling),
                                            Math.max(1, minHeight));
                                }
                            }
                            long expandedMax = pack(ceiling, maxHeight);
                            if (max == expandedMax && adjustedMin == min) return;
                            Object replacement = constraintsCopy.newInstance(adjustedMin, expandedMax, null);
                            param.setResult(replacement);
                            if (multiSim && !multiSimConstraintsLogged) {
                                multiSimConstraintsLogged = true;
                                int minWidth = (int) (adjustedMin >> 32);
                                Util.log("Multi-SIM resize range exposed: "
                                        + minWidth + ".." + ceiling + " columns");
                            }
                            if (!constraintsLogged) {
                                constraintsLogged = true;
                                Util.log("portrait tile resize constraints now expose up to "
                                        + ceiling + " columns");
                            }
                        } catch (Throwable t) {
                            Util.log("portrait resize-constraint result update skipped: " + t);
                        }
                    }
                });
                hooked++;
            }
        }
        if (hooked == 0) Util.log("portrait resize-constraint methods not found");
        else Util.log("portrait resize-constraint result hooks installed (" + hooked + ")");
    }

    private static void hookValidators(ClassLoader cl) {
        int hooked = 0;
        for (String name : VALIDATOR_CLASSES) {
            Class<?> type = XposedHelpers.findClassIfExists(name, cl);
            if (type == null) continue;
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!method.getName().startsWith(VALIDATOR)
                        || p.length != 4 || p[0] != int.class
                        || p[1] != long.class || p[2] != long.class || p[3] != long.class
                        || !"androidx.compose.ui.unit.IntSize".equals(method.getReturnType().getName())) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isPortrait()) param.args[0] = Prefs.portraitColumns();
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortrait() || param.getResult() == null) return;
                        try {
                            int columns = Prefs.portraitColumns();
                            long requested = (Long) param.args[1];
                            long offset = (Long) param.args[2];
                            int requestedWidth = (int) (requested >> 32);
                            int x = (int) (offset >> 32);
                            boolean multiSim = param.thisObject != null
                                    && MULTI_SIM.equals(param.thisObject.getClass().getName());
                            int available = Math.max(1, columns - Math.max(0, x));
                            int minWidth = multiSim
                                    ? Math.min(MULTI_SIM_MIN_COLUMNS, available) : 1;
                            int desired = Math.max(minWidth, Math.min(requestedWidth, available));

                            Object current = param.getResult();
                            long packed = XposedHelpers.getLongField(current, "packedValue");
                            int currentWidth = (int) (packed >> 32);
                            int height = (int) packed;
                            if (height <= 0 || (multiSim
                                    ? desired == currentWidth : desired <= currentWidth)) return;

                            Object corrected = intSizeBox.invoke(null, pack(desired, height));
                            param.setResult(corrected);
                            if (MEDIA_PLAYER.equals(param.thisObject.getClass().getName())) {
                                Object flow = XposedHelpers.getObjectField(param.thisObject, "_currentResizeSize");
                                XposedHelpers.callMethod(flow, "setValue", corrected);
                            }
                            if (multiSim && !multiSimValidatorLogged) {
                                multiSimValidatorLogged = true;
                                Util.log("Multi-SIM span validator accepts shrinking and expanding: "
                                        + minWidth + ".." + columns + " columns");
                            }
                            if (!validatorLogged) {
                                validatorLogged = true;
                                Util.log("portrait tile span validator accepts spans up to "
                                        + columns + " columns");
                            }
                        } catch (Throwable t) {
                            Util.log("portrait tile span validation correction skipped for "
                                    + param.thisObject.getClass().getSimpleName() + ": " + t);
                        }
                    }
                });
                hooked++;
            }
        }
        if (hooked == 0) Util.log("portrait tile span validators not found");
        else Util.log("portrait tile span validator hooks installed (" + hooked + ")");
    }

    private static void hookMultiSimResizeEnabled(ClassLoader cl) throws Exception {
        Class<?> multiSim = XposedHelpers.findClass(MULTI_SIM, cl);
        java.util.ArrayList<Method> methods = new java.util.ArrayList<>();

        // Cover the concrete class and each superclass declaration so either an override
        // or an inherited implementation can expose the resize affordance.
        for (Class<?> type = multiSim; type != null && type != Object.class;
                type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!"isResizeEnabled".equals(method.getName())
                        || method.getParameterTypes().length != 0
                        || method.getReturnType() != boolean.class
                        || methods.contains(method)) continue;
                method.setAccessible(true);
                methods.add(method);
            }
        }
        if (methods.isEmpty()) {
            throw new NoSuchMethodException("MultiSimPreferredBar resize-enabled method hierarchy");
        }

        for (Method method : methods) {
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!isPortrait() || Prefs.portraitColumns() <= 4
                            || !multiSim.isInstance(param.thisObject)) return;
                    boolean wasEnabled = Boolean.TRUE.equals(param.getResult());
                    param.setResult(true);
                    if (!multiSimAffordanceCallLogged) {
                        multiSimAffordanceCallLogged = true;
                        Util.log("Multi-SIM resize affordance call observed; "
                                + method.getDeclaringClass().getSimpleName()
                                + " isResizeEnabled " + wasEnabled + " -> true");
                    }
                }
            });
        }
        Util.log("portrait Multi-SIM resize affordance hooks installed across "
                + methods.size() + " implementation level(s)");
    }

    /**
     * MultiSimPreferredBar is an IdAssignedGridTileItem which inherits GridTileItem's
     * default resize API, but overrides getDefaultSpanSize() with a hard-coded 4x1.
     * Samsung re-reads that default during edit recomposition, resetting the apparent
     * selected width. Override the concrete model's source of truth as well.
     */
    private static void hookMultiSimDefaultSpan(ClassLoader cl) {
        try {
            Class<?> multiSim = XposedHelpers.findClass(MULTI_SIM, cl);
            int hooked = 0;
            for (Method method : multiSim.getDeclaredMethods()) {
                if (!method.getName().startsWith("getDefaultSpanSize-")
                        || method.getParameterTypes().length != 0
                        || method.getReturnType() != long.class) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortrait() || Prefs.portraitColumns() <= 4
                                || !(param.getResult() instanceof Long)) return;
                        long current = (Long) param.getResult();
                        int height = (int) current;
                        int width = (int) (current >> 32);
                        int columns = Prefs.portraitColumns();
                        int targetWidth = PortraitGrid.readMultiSimSpanWidth(columns);
                        if (height <= 0 || width == targetWidth) return;
                        param.setResult(pack(targetWidth, height));
                        if (!multiSimGetterLogged) {
                            multiSimGetterLogged = true;
                            Util.log("Multi-SIM default span follows saved span: "
                                    + width + " -> " + targetWidth + " columns");
                        }
                    }
                });
                hooked++;
            }
            if (hooked == 0) throw new NoSuchMethodException("MultiSimPreferredBar.getDefaultSpanSize");
            Util.log("portrait Multi-SIM default-span hook installed (" + hooked + ")");
        } catch (Throwable t) {
            Util.log("portrait Multi-SIM default-span hook unavailable: " + t);
        }
    }

    /**
     * MultiSimPreferredBar's constructor stores the default span in a public model field.
     * Change that concrete source of truth as the model is created, rather than relying only
     * on the interface getter (which Samsung's custom Compose path may bypass).
     */
    private static void hookMultiSimConstructorSpan(ClassLoader cl) {
        try {
            Class<?> multiSim = XposedHelpers.findClass(MULTI_SIM, cl);
            int hooked = 0;
            for (Constructor<?> constructor : multiSim.getDeclaredConstructors()) {
                XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortrait() || Prefs.portraitColumns() <= 4) return;
                        try {
                            long current = XposedHelpers.getLongField(param.thisObject, "defaultSpanSize");
                            int height = (int) current;
                            if (height <= 0) height = 1;
                            int columns = Prefs.portraitColumns();
                            int targetWidth = PortraitGrid.readMultiSimSpanWidth(columns);
                            XposedHelpers.setLongField(param.thisObject, "defaultSpanSize",
                                    pack(targetWidth, height));
                            if (!multiSimConstructorLogged) {
                                multiSimConstructorLogged = true;
                                Util.log("Multi-SIM model constructor span restored to "
                                        + targetWidth + "x" + height);
                            }
                        } catch (Throwable t) {
                            Util.log("Multi-SIM constructor span update skipped: " + t);
                        }
                    }
                });
                hooked++;
            }
            if (hooked == 0) throw new NoSuchMethodException("MultiSimPreferredBar constructors");
            Util.log("portrait Multi-SIM constructor-span hooks installed (" + hooked + ")");
        } catch (Throwable t) {
            Util.log("portrait Multi-SIM constructor-span hook unavailable: " + t);
        }
    }

    private static long pack(int width, int height) {
        return ((long) width << 32) | (height & 0xffffffffL);
    }

    private static boolean isPortrait() {
        try {
            return AndroidAppHelper.currentApplication() != null
                    && AndroidAppHelper.currentApplication().getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_PORTRAIT;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private PortraitResizeLimits() {}
}
