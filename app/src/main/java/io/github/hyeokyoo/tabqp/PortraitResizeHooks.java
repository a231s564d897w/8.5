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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
    private static final ThreadLocal<Object> ACTIVE_MULTISIM_EARLY_GATE_STATE = new ThreadLocal<>();
    private static final Set<Method> MULTISIM_EARLY_GATE_GETTERS_HOOKED = new HashSet<>();
    private static final Map<String, String> MULTISIM_LOG_STATE = new ConcurrentHashMap<>();
    private static volatile int multiSimCurWidth = -1;
    private static volatile int multiSimCurHeight = -1;
    private static volatile int multiSimCurX = -1;
    private static volatile int multiSimCurY = -1;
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
            ITEMS + "QuickTileDrawer",
            ITEMS + "QuickTileBox"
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

    private static void deoptimizeCaller(ClassLoader loader, String className, String methodName) {
        try {
            Class<?> caller = XposedHelpers.findClass(className, loader);
            Method deoptimize = XposedBridge.class.getDeclaredMethod(
                    "deoptimizeMethod", java.lang.reflect.Member.class);
            deoptimize.setAccessible(true);
            int count = 0;
            for (Method method : caller.getDeclaredMethods()) {
                if (!methodName.equals(method.getName())) continue;
                deoptimize.invoke(null, method);
                count++;
            }
            if (count == 0) throw new NoSuchMethodException(className + "." + methodName);
            Util.log("MULTISIM_DEOPTIMIZE: caller=" + className + "." + methodName
                    + " methods=" + count + " result=OK");
        } catch (Throwable t) {
            Util.log("MULTISIM_DEOPTIMIZE: caller=" + className + "." + methodName
                    + " result=FAILED error=" + t);
        }
    }

    private static void hookConstraints(ClassLoader loader) throws Throwable {
        Constructor<?> constructor = constraintsConstructor;
        if (constructor == null) throw new IllegalStateException("SpanSizeConstraints constructor unresolved");
        // resizeConstraints() is invoked by this R8 callback. Deoptimize the caller before
        // hooking the GridTileItem interface default, otherwise ART can retain an inlined 4x1 result.
        deoptimizeCaller(loader,
                Stock.QS + "ui.base.spannablegrid.ResizeHandleKt" + "$" + "$ExternalSyntheticLambda4", "invoke");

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
                            boolean multiSimTile = isMultiSim(param.thisObject);
                            int maxWidth = multiSimTile ? columns
                                    : originalMaxWidth >= GridColumns.MIN
                                    ? columns : Math.min(originalMaxWidth, columns);

                            if (multiSimTile) {
                                // Keep Samsung's native min width/height (including vertical resize)
                                // but never exceed the selected portrait grid width.
                                minWidth = Math.max(1, Math.min(minWidth, maxWidth));
                                minHeight = Math.max(1, minHeight);
                                maxHeight = Math.max(minHeight, maxHeight);
                            } else {
                                minWidth = Math.min(minWidth, maxWidth);
                            }
                            maxWidth = Math.max(minWidth, maxWidth);

                            Object adjusted = constructor.newInstance(
                                    pack(minWidth, minHeight), pack(maxWidth, maxHeight), null);
                            param.setResult(adjusted);
                            if (PortraitQuickSettingsHooks.isPortraitEditing() && !isMultiSim(param.thisObject)) {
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
                                String panelSpan = updateMultiSimCurrentSpan(param.thisObject);
                                PortraitQuickSettingsHooks.logOnce("multisim-constraints-" + columns,
                                        "MultiSimPreferredBar inherited GridTileItem.resizeConstraints: "
                                                + "originalMax=" + originalMaxWidth + " finalMin="
                                                + minWidth + " finalMax=" + maxWidth
                                                + " selectedCols=" + columns
                                                + " panelSpan=" + panelSpan);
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
                                    ? Math.max(1, Math.min(MULTI_SIM_MIN_WIDTH, available)) : 1;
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
        int composeObserverCount = 0;
        // This R8 lambda contains the isResizeEnabled() call and its if-eqz branch.
        // Deoptimize it so the interface-default method hook cannot be bypassed by inlining.
        deoptimizeCaller(loader,
                Stock.QS + "ui.base.spannablegrid.SpannableGridTileKt" + "$" + "$ExternalSyntheticLambda3", "invoke");

        // DEX-verified contract:
        // f$12 is the early MutableState<Boolean> gate. The decorated branch then requires
        // f$17=false, f$2 editMode=true, f$18=false and f$25 View present. The final branch
        // requires f$9=false, f$2=true and f$5=false before GridTileItem.isResizeEnabled().
        // f$26 is read later and passed into ResizeHandle. Never mutate a captured State.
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
                                    || !PortraitQuickSettingsHooks.isPortrait()) return;

                            Object editModeState = XposedHelpers.getObjectField(param.thisObject, "f$2");
                            Object animationState = XposedHelpers.getObjectField(param.thisObject, "f$3");
                            Object otherState = XposedHelpers.getObjectField(param.thisObject, "f$11");
                            Object earlyGateState = XposedHelpers.getObjectField(param.thisObject, "f$12");
                            Object state16 = XposedHelpers.getObjectField(param.thisObject, "f$16");
                            Object state17 = XposedHelpers.getObjectField(param.thisObject, "f$17");
                            Object state18 = XposedHelpers.getObjectField(param.thisObject, "f$18");
                            Object state19 = XposedHelpers.getObjectField(param.thisObject, "f$19");
                            Object state26 = XposedHelpers.getObjectField(param.thisObject, "f$26");
                            Object anchorView = XposedHelpers.getObjectField(param.thisObject, "f$25");
                            Object editModeValue = XposedHelpers.callMethod(editModeState, "getValue");
                            boolean f25Present = anchorView != null;
                            Object earlyGateValue = readComposeStateValue(earlyGateState);
                            boolean editMode = Boolean.TRUE.equals(editModeValue);
                            boolean dragging = PortraitQuickSettingsHooks.isGridDragging();

                            boolean f5 = Boolean.parseBoolean(readComposeBooleanField(param.thisObject, "f$5"));
                            boolean f9 = Boolean.parseBoolean(readComposeBooleanField(param.thisObject, "f$9"));
                            Object f17Value = readComposeStateValue(state17);
                            Object f18Value = readComposeStateValue(state18);
                            Object f26Value = readComposeStateValue(state26);
                            String tileIdentity = String.valueOf(System.identityHashCode(tile));
                            String viewIdentity = anchorView == null ? "null"
                                    : Integer.toHexString(System.identityHashCode(anchorView));
                            String composeSignature = editMode + "|" + f5 + "|" + f9 + "|"
                                    + earlyGateValue + "|" + f17Value + "|" + f18Value + "|"
                                    + viewIdentity + "|" + f26Value + "|" + dragging;
                            logMultiSimStateChange("compose-" + tileIdentity, composeSignature,
                                    "MULTISIM_COMPOSE: tile=MultiSimPreferredBar editMode=" + editMode
                                            + " f$2=" + describeComposeState(editModeState)
                                            + " f$3Class=" + animationState.getClass().getName()
                                            + " f$4=" + readComposeBooleanField(param.thisObject, "f$4")
                                            + " f$5=" + f5
                                            + " f$6=" + readComposeBooleanField(param.thisObject, "f$6")
                                            + " f$9=" + f9
                                            + " f$11Class=" + otherState.getClass().getName()
                                            + " f$12=" + describeComposeState(earlyGateState)
                                            + " f$16Class=" + state16.getClass().getName()
                                            + " f$17=" + describeComposeState(state17)
                                            + " f$18=" + describeComposeState(state18)
                                            + " f$19Class=" + state19.getClass().getName()
                                            + " f$21=" + readComposeBooleanField(param.thisObject, "f$21")
                                            + " f$22=" + readComposeBooleanField(param.thisObject, "f$22")
                                            + " f$25=" + describeComposeObject(anchorView)
                                            + " f$26=" + describeComposeState(state26)
                                            + " dragging=" + dragging
                                            + " callerStack=" + PortraitQuickSettingsHooks.callerStackFrames(3));
                            // DEX callsite checks after the f$25 View: f$9 must be false,
                            // f$2 editMode true, f$5 false, then isResizeEnabled must return true.
                            // f$17=false, f$2=true, f$18=false, and a non-null f$25 pass
                            // the preceding decorated-tile branch. f$26 is a later handle argument.
                            String branchSignature = "f$17=" + f17Value + "|f$2=" + editMode
                                    + "|f$18=" + f18Value + "|f$25=" + viewIdentity
                                    + "|f$9=" + f9 + "|f$5=" + f5
                                    + "|f$26=" + f26Value + "|dragging=" + dragging;
                            logMultiSimStateChange("resize-branch-" + tileIdentity, branchSignature,
                                    "MULTISIM_RESIZE_BRANCH: tile=MultiSimPreferredBar"
                                            + " f$17Value=" + f17Value
                                            + " f$2EditMode=" + editMode
                                            + " f$18Value=" + f18Value
                                            + " f$25ViewPresent=" + f25Present
                                            + " f$25View=" + describeComposeObject(anchorView)
                                            + " f$9=" + f9 + " f$5=" + f5
                                            + " f$26ResizeHandleArg=" + f26Value
                                            + " edgeOwnerDraw=" + readComposeBooleanMethod(tile, "getEdgeOwnerDraw")
                                            + " cornerOwnerDraw=" + readComposeBooleanMethod(tile, "getCornerOwnerDraw")
                                            + " callsite=GridTileItem.isResizeEnabled@0x0508"
                                            + " skipIfFalse=0x050f");

                            // DEX code units 0146-0156: f$12.getValue() is tested by if-nez.
                            // A true value skips the selected-list body containing ResizeHandle.
                            if (!editMode || dragging) return;
                            ensureMultiSimEarlyGateHook(earlyGateState);
                            param.setObjectExtra("qsgrid_multisim_previous_scope",
                                    new Object[]{IN_MULTISIM_COMPOSE_GATE.get(),
                                            ACTIVE_MULTISIM_EARLY_GATE_STATE.get(),
                                            MULTISIM_RESIZE_HANDLE_CALLED.get()});
                            param.setObjectExtra("qsgrid_multisim_compose_state",
                                    new Object[]{editModeValue, animationState, otherState,
                                            earlyGateState, state17, tile, earlyGateValue, anchorView});
                            IN_MULTISIM_COMPOSE_GATE.set(Boolean.TRUE);
                            ACTIVE_MULTISIM_EARLY_GATE_STATE.set(earlyGateState);
                            MULTISIM_RESIZE_HANDLE_CALLED.set(Boolean.FALSE);
                            int selectedCols = Prefs.portraitColumns();
                            multiSimMinWidth = Math.max(1, Math.min(MULTI_SIM_MIN_WIDTH, selectedCols));
                            multiSimMaxWidth = selectedCols;
                            // Preserve native/runtime height bounds; only width is clamped to grid.
                            if (multiSimMinHeight < 1) multiSimMinHeight = 1;
                            if (multiSimMaxHeight < multiSimMinHeight) multiSimMaxHeight = Math.max(1, multiSimMinHeight);
                            updateMultiSimCurrentSpan(tile);
                        } catch (Throwable t) {
                            PortraitQuickSettingsHooks.logOnce("multisim-compose-state-read",
                                    "Multi-SIM captured edit-mode State read failed; native resize predicate retained: " + t);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object extra = param.getObjectExtra("qsgrid_multisim_compose_state");
                        if (!(extra instanceof Object[])) return;
                        Object[] state = (Object[]) extra;
                        boolean handleCalled = Boolean.TRUE.equals(MULTISIM_RESIZE_HANDLE_CALLED.get());
                        try {
                            String target = param.method.getDeclaringClass().getSimpleName()
                                    + "." + param.method.getName();
                            String hookSignature = String.valueOf(state[0]) + "|f17="
                                    + describeComposeState(state[4]) + "|f25="
                                    + describeComposeObject(state[7]) + "|called=" + handleCalled
                                    + "|throwable=" + (param.getThrowable() != null);
                            logMultiSimStateChange("hook-result-" + System.identityHashCode(state[5]),
                                    hookSignature,
                                    "MULTISIM_HOOK: " + target + " tile=MultiSimPreferredBar"
                                            + " editMode=" + state[0]
                                            + " f$3Class=" + state[1].getClass().getName()
                                            + " f$11Class=" + state[2].getClass().getName()
                                            + " f$12=" + state[6]
                                            + " f$12Class=" + state[3].getClass().getName()
                                            + " f$17=" + describeComposeState(state[4])
                                            + " f$25View=" + describeComposeObject(state[7])
                                            + " affordanceCalled=" + handleCalled
                                            + " closureThrowable=" + (param.getThrowable() != null));
                            String panelSpan = updateMultiSimCurrentSpan(state[5]);
                            String matrixSignature = multiSimCurWidth + "x" + multiSimCurHeight
                                    + "|" + panelSpan + "|" + multiSimMinWidth + "x" + multiSimMinHeight
                                    + "|" + multiSimMaxWidth + "x" + multiSimMaxHeight + "|"
                                    + handleCalled;
                            logMultiSimStateChange("resize-matrix-" + Prefs.portraitColumns(),
                                    matrixSignature,
                                    "RESIZE_MATRIX: MultiSimPreferredBar cur="
                                            + (multiSimCurWidth < 0 ? "MISSING"
                                                    : multiSimCurWidth + "x" + multiSimCurHeight)
                                            + " panelSpan=" + panelSpan
                                            + " min=" + multiSimMinWidth + "x" + multiSimMinHeight
                                            + " max=" + multiSimMaxWidth + "x" + multiSimMaxHeight
                                            + " affordanceCalled=" + handleCalled
                                            + " affordanceResult=" + handleCalled);
                        } finally {
                            restoreMultiSimScope(param.getObjectExtra("qsgrid_multisim_previous_scope"),
                                    handleCalled);
                        }
                    }
                });
                composeObserverCount++;
            }
            if (composeObserverCount == 0) {
                throw new NoSuchMethodException("SpannableGridTileKt$$ExternalSyntheticLambda3.invoke(Object,Object)");
            }
        } catch (Throwable t) {
            Util.log("Multi-SIM Compose resize observer unavailable: " + t);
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
                            Util.log("MULTISIM_RESIZE_HANDLE: method=" + param.method.getName()
                                    + " invoked=true args=" + java.util.Arrays.toString(param.args)
                                    + " callerStack=" + PortraitQuickSettingsHooks.callerStackFrames(4));
                        }
                    }
                });
                handleObserverCount++;
            }
            if (handleObserverCount == 0) {
                throw new NoSuchMethodException("ResizeHandleKt.ResizeHandle-*");
            }
        } catch (Throwable t) {
            Util.log("Multi-SIM ResizeHandle invocation observer unavailable: " + t);
        }

        int predicateCount = 0;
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
                    Object tile = param.thisObject;
                    boolean multiSimTile = multiSim.isInstance(tile);
                    boolean multiSimInScope = multiSimTile
                            && Boolean.TRUE.equals(IN_MULTISIM_COMPOSE_GATE.get());
                    // Do not couple the actual native callsite predicate to live GridStore
                    // ownership. That read may be false during Compose re-entry even though
                    // this is the active portrait Multi-SIM lambda.
                    if (!multiSimTile || !PortraitQuickSettingsHooks.isPortrait()) return;
                    boolean portraitPanel = PortraitQuickSettingsHooks.isPortraitPanelScreen();
                    if (!multiSimInScope && !PortraitQuickSettingsHooks.isPortraitPanelScreen()) return;
                    String tileType = tile.getClass().getSimpleName();
                    boolean nativeEnabled = Boolean.TRUE.equals(param.getResult());
                    boolean effective = nativeEnabled;
                    // Force enabled for Multi-SIM on portrait panel so the generic resize
                    // gate can render a handle whenever Samsung's composition reaches it.
                    // (Dedicated MultiSIMPreferredBarKt path currently bypasses this gate;
                    // this keeps behavior correct if Samsung routes through the generic path.)
                    if (portraitPanel) {
                        effective = true;
                        param.setResult(Boolean.TRUE);
                        multiSimAffordanceLogged = true;
                    }
                    Util.log("MULTISIM_PREDICATE: tile=" + tileType
                            + " native=" + nativeEnabled + " effective=" + effective
                            + " inMultiSimLambda=" + multiSimInScope
                            + " portraitPanel=" + portraitPanel
                            + " source=GridTileItem.isResizeEnabled()");
                }
            });
            predicateCount++;
        } catch (Throwable t) {
            Util.log("Multi-SIM GridTileItem.isResizeEnabled predicate hook unavailable: " + t);
        }

        // Dedicated Multi-SIM composable path (DEX-confirmed): SpannableGridTileKt Lambda3
        // dispatches MultiSimPreferredBar to MultiSIMPreferredBarKt.MultiSimPreferredBar and
        // does not run the generic isResizeEnabled/ResizeHandle branch for that case.
        // Hook the dedicated composable so we can confirm it is active on device and keep
        // span/constraint state in sync. (No Compose ResizeHandle exists in this method.)
        int dedicatedCount = 0;
        try {
            Class<?> multiSimKt = XposedHelpers.findClass(
                    Stock.QS + "ui.tiles.MultiSIMPreferredBarKt", loader);
            for (Method method : multiSimKt.getDeclaredMethods()) {
                if (!"MultiSimPreferredBar".equals(method.getName())) continue;
                Class<?>[] p = method.getParameterTypes();
                // MultiSimPreferredBar(scope, modifier, item, composer, flags)
                if (p.length < 4) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object tile = param.args.length > 2 ? param.args[2] : null;
                            if (!multiSim.isInstance(tile) || !PortraitQuickSettingsHooks.isPortrait()) return;
                            int selectedCols = Prefs.portraitColumns();
                            multiSimMinWidth = Math.max(1, Math.min(MULTI_SIM_MIN_WIDTH, selectedCols));
                            multiSimMaxWidth = selectedCols;
                            if (multiSimMinHeight < 1) multiSimMinHeight = 1;
                            if (multiSimMaxHeight < multiSimMinHeight) multiSimMaxHeight = Math.max(1, multiSimMinHeight);
                            updateMultiSimCurrentSpan(tile);
                            logMultiSimStateChange("dedicated-compose-" + System.identityHashCode(tile),
                                    selectedCols + "|" + multiSimCurWidth + "x" + multiSimCurHeight,
                                    "MULTISIM_DEDICATED_COMPOSE: tile=MultiSimPreferredBar"
                                            + " selectedCols=" + selectedCols
                                            + " panelSpan=" + multiSimCurWidth + "x" + multiSimCurHeight
                                            + " min=" + multiSimMinWidth + "x" + multiSimMinHeight
                                            + " max=" + multiSimMaxWidth + "x" + multiSimMaxHeight
                                            + " editMode=" + PortraitQuickSettingsHooks.isPortraitEditing()
                                            + " note=dedicated-MultiSIMPreferredBarKt-path-no-generic-ResizeHandle");
                        } catch (Throwable t) {
                            PortraitQuickSettingsHooks.logOnce("multisim-dedicated-compose",
                                    "Multi-SIM dedicated compose hook failed: " + t);
                        }
                    }
                });
                dedicatedCount++;
            }
        } catch (Throwable t) {
            Util.log("Multi-SIM dedicated MultiSIMPreferredBarKt hook unavailable: " + t);
        }

        if (composeObserverCount == 0 || predicateCount == 0) {
            throw new NoSuchMethodException("Multi-SIM Compose observer or GridTileItem.isResizeEnabled hook unavailable");
        }
        PortraitQuickSettingsHooks.logOnce("multisim-resize-hooks-installed",
                "Multi-SIM resize path hooks installed: Compose observer=" + composeObserverCount
                        + ", native GridTileItem.isResizeEnabled() if-eqz gate="
                        + predicateCount + ", ResizeHandle observer=" + handleObserverCount
                        + ", dedicated MultiSIMPreferredBarKt observer=" + dedicatedCount);
    }

    


    private static void logMultiSimStateChange(String key, String signature, String message) {
        String previous = MULTISIM_LOG_STATE.put(key, signature);
        if (!signature.equals(previous)) Util.log(message);
    }

    private static String readComposeBooleanMethod(Object target, String name) {
        if (target == null) return "unreadable";
        try { return String.valueOf(XposedHelpers.callMethod(target, name)); }
        catch (Throwable t) { return "unreadable(" + t.getClass().getSimpleName() + ")"; }
    }

    private static void restoreMultiSimScope(Object previousScope, boolean nestedHandleCalled) {
        if (!(previousScope instanceof Object[])) {
            IN_MULTISIM_COMPOSE_GATE.remove();
            ACTIVE_MULTISIM_EARLY_GATE_STATE.remove();
            MULTISIM_RESIZE_HANDLE_CALLED.remove();
            return;
        }
        Object[] previous = (Object[]) previousScope;
        if (Boolean.TRUE.equals(previous[0])) IN_MULTISIM_COMPOSE_GATE.set(Boolean.TRUE);
        else IN_MULTISIM_COMPOSE_GATE.remove();

        if (previous[1] != null) ACTIVE_MULTISIM_EARLY_GATE_STATE.set(previous[1]);
        else ACTIVE_MULTISIM_EARLY_GATE_STATE.remove();

        boolean parentCalled = Boolean.TRUE.equals(previous[2]);
        boolean combinedCalled = parentCalled || nestedHandleCalled;
        if (combinedCalled) MULTISIM_RESIZE_HANDLE_CALLED.set(Boolean.TRUE);
        else if (previous[2] instanceof Boolean) MULTISIM_RESIZE_HANDLE_CALLED.set(Boolean.FALSE);
        else MULTISIM_RESIZE_HANDLE_CALLED.remove();
    }

    private static void ensureMultiSimEarlyGateHook(Object state) throws Throwable {
        if (state == null) throw new IllegalStateException("SpannableGridTileKt f$12 MutableState is null");
        Method getter = findStateValueGetter(state.getClass());
        synchronized (MULTISIM_EARLY_GATE_GETTERS_HOOKED) {
            if (!MULTISIM_EARLY_GATE_GETTERS_HOOKED.add(getter)) return;
        }
        try {
            XposedBridge.hookMethod(getter, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject != ACTIVE_MULTISIM_EARLY_GATE_STATE.get()
                            || !Boolean.TRUE.equals(IN_MULTISIM_COMPOSE_GATE.get())
                            || !(param.getResult() instanceof Boolean)) return;
                    boolean nativeValue = Boolean.TRUE.equals(param.getResult());
                    boolean effectiveValue = nativeValue;
                    if (nativeValue) {
                        // DEX branch: f$12 true jumps over the panel body and ResizeHandle.
                        param.setResult(Boolean.FALSE);
                        effectiveValue = false;
                    }
                    logMultiSimStateChange("early-gate-" + System.identityHashCode(param.thisObject),
                            nativeValue + "->" + effectiveValue,
                            "MULTISIM_EARLY_GATE: field=f$12 class="
                                    + param.thisObject.getClass().getName()
                                    + " native=" + nativeValue + " effective=" + effectiveValue
                                    + " branch=if-nez-skips-panel-body-when-true");
                }
            });
        } catch (Throwable t) {
            synchronized (MULTISIM_EARLY_GATE_GETTERS_HOOKED) {
                MULTISIM_EARLY_GATE_GETTERS_HOOKED.remove(getter);
            }
            throw t;
        }
    }

    private static Method findStateValueGetter(Class<?> root) throws NoSuchMethodException {
        for (Class<?> current = root; current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if ("getValue".equals(method.getName()) && method.getParameterTypes().length == 0
                        && !method.getReturnType().isPrimitive()
                        && !Modifier.isAbstract(method.getModifiers())) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        throw new NoSuchMethodException(root.getName() + ".getValue()");
    }

    private static Object readComposeStateValue(Object state) {
        if (state == null) return "null";
        try { return XposedHelpers.callMethod(state, "getValue"); }
        catch (Throwable t) { return "unreadable(" + t.getClass().getSimpleName() + ")"; }
    }

    private static String describeComposeState(Object state) {
        if (state == null) return "null";
        return state.getClass().getSimpleName() + "(value=" + readComposeStateValue(state) + ")";
    }

    private static String describeComposeObject(Object value) {
        if (value == null) return "null";
        return value.getClass().getName() + "@"
                + Integer.toHexString(System.identityHashCode(value));
    }

    private static String readComposeBooleanField(Object target, String name) {
        try { return String.valueOf(XposedHelpers.getBooleanField(target, name)); }
        catch (Throwable t) { return "unreadable"; }
    }

    private static String updateMultiSimCurrentSpan(Object tile) {
        int[] span = PortraitQuickSettingsHooks.findPanelItemSpan(tile);
        if (span == null || span.length < 4) {
            multiSimCurWidth = -1;
            multiSimCurHeight = -1;
            multiSimCurX = -1;
            multiSimCurY = -1;
            return "MISSING";
        }
        multiSimCurWidth = span[0];
        multiSimCurHeight = span[1];
        multiSimCurX = span[2];
        multiSimCurY = span[3];
        return span[0] + "x" + span[1] + "@" + span[2] + "," + span[3];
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
