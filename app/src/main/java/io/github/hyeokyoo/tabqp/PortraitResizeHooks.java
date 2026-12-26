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
    private static final ThreadLocal<Boolean> IN_MULTISIM_COMPOSE_GATE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> MULTISIM_RESIZE_HANDLE_CALLED = new ThreadLocal<>();
    private static final ThreadLocal<Object> MULTISIM_FORCED_FALSE_STATE = new ThreadLocal<>();
    private static final Set<Method> MULTISIM_STATE_GETTERS_HOOKED = new HashSet<>();
    private static volatile int multiSimCurWidth = -1;
    private static volatile int multiSimCurHeight = -1;
    private static volatile int multiSimMinWidth = MULTI_SIM_MIN_WIDTH;
    private static volatile int multiSimMinHeight = 1;
    private static volatile int multiSimMaxWidth = GridColumns.DEFAULT;
    private static volatile int multiSimMaxHeight = 1;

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
                                    ? columns : Math.min(originalMaxWidth, columns);

                            if (isMultiSim(param.thisObject) && originalMaxWidth >= MULTI_SIM_MIN_WIDTH) {
                                minWidth = Math.min(MULTI_SIM_MIN_WIDTH, maxWidth);
                            } else {
                                minWidth = Math.min(minWidth, maxWidth);
                            }
                            maxWidth = Math.max(minWidth, maxWidth);

                            Object adjusted = constructor.newInstance(
                                    pack(minWidth, minHeight), pack(maxWidth, maxHeight), null);
                            param.setResult(adjusted);
                            if (PortraitQuickSettingsHooks.isPortraitEditing()) {
                                String currentSize = "N/A";
                                try {
                                    long current = XposedHelpers.getLongField(param.thisObject, "defaultSpanSize");
                                    currentSize = ((int) (current >> 32)) + "x" + (int) current;
                                } catch (Throwable ignored) { }
                                String simple = param.thisObject.getClass().getSimpleName();
                                PortraitQuickSettingsHooks.logOnce("resize-matrix-" + simple,
                                        "RESIZE_MATRIX: " + simple + " cur=" + currentSize
                                                + " min=" + minWidth + "x" + minHeight
                                                + " max=" + maxWidth + "x" + maxHeight
                                                + " affordanceCalled=N/A affordanceResult=N/A");
                            }
                            if (isMultiSim(param.thisObject)) {
                                multiSimMinWidth = minWidth;
                                multiSimMinHeight = minHeight;
                                multiSimMaxWidth = maxWidth;
                                multiSimMaxHeight = maxHeight;
                                try {
                                    long current = XposedHelpers.getLongField(param.thisObject, "defaultSpanSize");
                                    multiSimCurWidth = (int) (current >> 32);
                                    multiSimCurHeight = (int) current;
                                } catch (Throwable ignored) { }
                                PortraitQuickSettingsHooks.logOnce("multisim-constraints-" + columns,
                                        "MultiSimPreferredBar inherited GridTileItem.resizeConstraints: min="
                                                + minWidth + " max=" + maxWidth
                                                + " selectedCols=" + columns);
                            }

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

    private static void ensureMultiSimStateGetterHook(Object state) throws Throwable {
        if (state == null) throw new IllegalStateException("Multi-SIM Boolean resize gate State f$11 is null");
        for (Class<?> current = state.getClass(); current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (!"getValue".equals(method.getName()) || method.getParameterTypes().length != 0
                        || method.getReturnType() == void.class) continue;
                synchronized (MULTISIM_STATE_GETTERS_HOOKED) {
                    if (!MULTISIM_STATE_GETTERS_HOOKED.add(method)) continue;
                }
                try {
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (param.thisObject == MULTISIM_FORCED_FALSE_STATE.get()) {
                                param.setResult(Boolean.FALSE);
                            }
                        }
                    });
                } catch (Throwable t) {
                    synchronized (MULTISIM_STATE_GETTERS_HOOKED) {
                        MULTISIM_STATE_GETTERS_HOOKED.remove(method);
                    }
                    throw t;
                }
            }
        }
    }

    private static void hookMultiSimResizeEnabled(ClassLoader loader) throws Throwable {
        Class<?> multiSim = XposedHelpers.findClass(MULTI_SIM, loader);
        int composeGateCount = 0;

        // DEX inspection: f$2 is the edit-mode MutableState, f$3 is the Float
        // animateAsState value (runtime AnimationState), and f$11 is the Boolean
        // gate whose true value skips GridTileItem.isResizeEnabled/ResizeHandle.
        // Only the identity-matched f$11 getter is forced false for this Multi-SIM
        // portrait edit composition; f$3 is never modified.
        try {
            Class<?> closure = XposedHelpers.findClass(
                    Stock.QS + "ui.base.spannablegrid.SpannableGridTileKt$$ExternalSyntheticLambda3",
                    loader);
            for (Method method : closure.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!"invoke".equals(method.getName()) || p.length != 2
                        || p[0] != Object.class || p[1] != Object.class
                        || method.getReturnType() != Object.class) continue;

                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object tile = XposedHelpers.getObjectField(param.thisObject, "f$1");
                            if (!multiSim.isInstance(tile)
                                    || !PortraitQuickSettingsHooks.isPortraitPanelScreen()
                                    || !PortraitQuickSettingsHooks.isPortraitEditing()
                                    || PortraitQuickSettingsHooks.isGridDragging()) return;

                            Object state2 = XposedHelpers.getObjectField(param.thisObject, "f$2");
                            Object animationState = XposedHelpers.getObjectField(param.thisObject, "f$3");
                            Object gateState = XposedHelpers.getObjectField(param.thisObject, "f$11");
                            Object old2 = XposedHelpers.callMethod(state2, "getValue");
                            Object oldGate = XposedHelpers.callMethod(gateState, "getValue");
                            Object animationValue = XposedHelpers.callMethod(animationState, "getValue");
                            if (!(oldGate instanceof Boolean)) {
                                PortraitQuickSettingsHooks.logOnce("multisim-f11-contract",
                                        "Multi-SIM resize hook skipped: f$11.getValue() is not Boolean ("
                                                + (oldGate == null ? "null" : oldGate.getClass().getName()) + ")");
                                return;
                            }
                            ensureMultiSimStateGetterHook(gateState);
                            param.setObjectExtra("qsgrid_multisim_gate_states",
                                    new Object[]{state2, old2, gateState, oldGate,
                                            animationState, animationValue});
                            XposedHelpers.callMethod(state2, "setValue", Boolean.TRUE);
                            MULTISIM_FORCED_FALSE_STATE.set(gateState);
                            IN_MULTISIM_COMPOSE_GATE.set(Boolean.TRUE);
                            MULTISIM_RESIZE_HANDLE_CALLED.set(Boolean.FALSE);
                        } catch (Throwable t) {
                            PortraitQuickSettingsHooks.logOnce("multisim-compose-gate-before",
                                    "Multi-SIM Compose resize gate adjustment unavailable: " + t);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object extra = param.getObjectExtra("qsgrid_multisim_gate_states");
                        if (!(extra instanceof Object[])) return;
                        Object[] old = (Object[]) extra;
                        boolean handleCalled = Boolean.TRUE.equals(MULTISIM_RESIZE_HANDLE_CALLED.get());
                        try {
                            Object state2 = old[0];
                            Object gateState = old[2];
                            Object animationState = old[4];
                            Object new2 = XposedHelpers.callMethod(state2, "getValue");
                            String target = param.method.getDeclaringClass().getSimpleName()
                                    + "." + param.method.getName();
                            PortraitQuickSettingsHooks.logOnce("multisim-gate-result",
                                    "MultiSim resize gate: " + target
                                            + " f$2=" + old[1] + "->" + new2
                                            + " f$11=" + old[3] + "->forced-false"
                                            + " f$11Class=" + gateState.getClass().getSimpleName()
                                            + " f$3Class=" + animationState.getClass().getSimpleName()
                                            + " f$3ValueType=" + (old[5] == null ? "null"
                                                    : old[5].getClass().getSimpleName()));
                            PortraitQuickSettingsHooks.logOnce("multisim-hook-result",
                                    "MULTISIM_HOOK: " + target + " tile=MultiSimPreferredBar"
                                            + " f$2=" + old[1] + " f$11=" + old[3]
                                            + " ret=" + param.getResult()
                                            + " affordanceCalled=" + handleCalled);
                            PortraitQuickSettingsHooks.logOnce("resize-matrix-multisim",
                                    "RESIZE_MATRIX: MultiSimPreferredBar cur="
                                            + multiSimCurWidth + "x" + multiSimCurHeight
                                            + " min=" + multiSimMinWidth + "x" + multiSimMinHeight
                                            + " max=" + multiSimMaxWidth + "x" + multiSimMaxHeight
                                            + " affordanceCalled=" + handleCalled
                                            + " affordanceResult=" + (handleCalled ? "true" : "false"));
                        } catch (Throwable t) {
                            PortraitQuickSettingsHooks.logOnce("multisim-compose-gate-after",
                                    "Multi-SIM Compose resize gate readback failed: " + t);
                        } finally {
                            try {
                                XposedHelpers.callMethod(old[0], "setValue", old[1]);
                            } catch (Throwable restoreFailure) {
                                PortraitQuickSettingsHooks.logOnce("multisim-state-restore",
                                        "Multi-SIM Compose gate state restore failed: " + restoreFailure);
                            }
                            MULTISIM_FORCED_FALSE_STATE.remove();
                            IN_MULTISIM_COMPOSE_GATE.remove();
                            MULTISIM_RESIZE_HANDLE_CALLED.remove();
                        }
                    }
                });
                composeGateCount++;
            }
            if (composeGateCount == 0) throw new NoSuchMethodException(
                    "SpannableGridTileKt$$ExternalSyntheticLambda3.invoke(Object,Object)");
        } catch (Throwable t) {
            Util.log("Multi-SIM Compose handle gate unavailable: " + t);
        }

        int handleObserverCount = 0;
        try {
            Class<?> handle = XposedHelpers.findClass(
                    Stock.QS + "ui.base.spannablegrid.ResizeHandleKt", loader);
            for (Method method : handle.getDeclaredMethods()) {
                if (!method.getName().startsWith("ResizeHandle-")) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_MULTISIM_COMPOSE_GATE.get())) {
                            MULTISIM_RESIZE_HANDLE_CALLED.set(Boolean.TRUE);
                        }
                    }
                });
                handleObserverCount++;
            }
            if (handleObserverCount == 0) throw new NoSuchMethodException("ResizeHandleKt.ResizeHandle-*");
        } catch (Throwable t) {
            Util.log("Multi-SIM ResizeHandle invocation observer unavailable: " + t);
        }

        int fallbackCount = 0;
        try {
            Class<?> gridTileItem = XposedHelpers.findClass(GRID_TILE_ITEM, loader);
            if (!gridTileItem.isAssignableFrom(multiSim)) {
                throw new IllegalStateException("MultiSimPreferredBar no longer implements GridTileItem");
            }
            Method predicate = gridTileItem.getDeclaredMethod("isResizeEnabled");
            if (predicate.getParameterTypes().length != 0
                    || predicate.getReturnType() != boolean.class
                    || Modifier.isAbstract(predicate.getModifiers())) {
                throw new NoSuchMethodException("GridTileItem.isResizeEnabled() concrete interface default");
            }
            XposedBridge.hookMethod(predicate, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!multiSim.isInstance(param.thisObject)
                            || !PortraitQuickSettingsHooks.isPortraitPanelScreen()
                            || !PortraitQuickSettingsHooks.isPortraitEditing()) return;
                    if (!Boolean.TRUE.equals(param.getResult())) param.setResult(true);
                    multiSimAffordanceLogged = true;
                }
            });
            fallbackCount++;
        } catch (Throwable t) {
            Util.log("Multi-SIM GridTileItem predicate fallback unavailable: " + t);
        }

        if (composeGateCount == 0 && fallbackCount == 0) {
            throw new NoSuchMethodException("Multi-SIM Compose gate and GridTileItem predicate fallback unavailable");
        }
        PortraitQuickSettingsHooks.logOnce("multisim-resize-hooks-installed",
                "Multi-SIM Compose resize gate installed: compose=" + composeGateCount
                        + ", ResizeHandle observer=" + handleObserverCount
                        + ", predicateFallback=" + fallbackCount);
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

    static String multiSimSpanDiagnostic(int columns) {
        int fallback = MultiSimSpanPolicy.defaultWidth(GridColumns.clamp(columns));
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return fallback + "x1(default; app-context-unavailable)";
            File file = new File(app.getFilesDir(), MULTI_SIM_MARKER);
            if (!file.isFile()) return fallback + "x1(default)";
            if (file.length() > 24) return fallback + "x1(default; invalid-marker-size)";
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                if (line == null) return fallback + "x1(default; empty-marker)";
                String[] parts = line.trim().split(":", -1);
                if (parts.length != 2) return fallback + "x1(default; invalid-marker)";
                int savedColumns = Integer.parseInt(parts[0]);
                int savedWidth = Integer.parseInt(parts[1]);
                int width = MultiSimSpanPolicy.restoreSavedWidth(
                        savedColumns, savedWidth, GridColumns.clamp(columns));
                return width + "x1(saved)";
            }
        } catch (Throwable ignored) {
            return fallback + "x1(default; marker-unreadable)";
        }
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
