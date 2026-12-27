package io.github.hyeokyoo.tabqp;

import android.app.AndroidAppHelper;
import android.content.Context;
import android.content.res.Configuration;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Portrait-only integration with Samsung's native Quick Settings stores and editor.
 * The module widens the verified grid contracts; Samsung continues to own tile identity,
 * reorder/add/remove transactions, edit state, and DataStore persistence.
 */
final class PortraitQuickSettingsHooks {
    private static final String PANEL_STORE = Stock.QS + "ui.panel.PanelItemStoreImpl";
    private static final String GRID_STORE = Stock.QS + "ui.panel.GridStoreImpl";
    private static final String SCENE_VM = Stock.QS + "ui.panel.QuickSettingSceneViewModel";
    private static final String EDIT_VM = Stock.QS + "ui.panel.EditModeViewModelImpl";
    private static final String QUICK_PANEL_VM = Stock.QS + "ui.panel.QuickPanelViewModelImpl";
    private static final String REORDER_VM = Stock.QS + "ui.panel.ReorderViewModelImpl";
    private static final String SAVE_COORDINATOR = Stock.QS + "ui.panel.SaveEventCoordinatorImpl";
    private static final String LOAD_EVENT_COORDINATOR = Stock.QS + "ui.panel.LoadEventCoordinatorImpl";
    private static final String AVAILABLE_GRID_TILES = Stock.QS + "ui.available.AvailableGridTilesKt";
    private static final String TILE_PACKING = Stock.QS + "ui.base.reorder.TilePackingKt";
    private static final String DATA_STORE_EMITTER =
            Stock.QS + "data.datasource.PreferenceDataSourceImpl$syncWithDataStore$3";
    private static final String GRID_TILE_DATA = Stock.QS + "domain.model.GridTileData";
    private static final String MULTI_SIM_PANEL_ITEM =
            Stock.QS + "domain.model.items.MultiSimPreferredBar";
    private static final String QUICK_TILE_BOX_ITEM =
            Stock.QS + "domain.model.items.QuickTileBox";
    private static final String QUICK_SETTING_GRID = Stock.QS + "ui.panel.QuickSettingTileGridKt";
    private static final String TILE_LOAD_POSTPROCESSOR = Stock.QS + "data.datasource.TileLoadPostprocessorKt";
    private static final String POSTPROCESSOR_OUTPUT = Stock.QS + "data.datasource.model.PostprocessorOutput";
    private static final String SPANNABLE_GRID = Stock.QS + "ui.base.spannablegrid.SpannableGridKt";
    private static final String GRID_FOCUS =
            Stock.QS + "ui.base.spannablegrid.GridCellFocusState";
    private static final String GRID_GEOMETRY = "com.android.systemui.samsung.common.GeometryKt";
    private static final String MARKER_FILE = "tabqp_portrait_layout_columns_v3";
    private static final String SAVE_EXTRA = "tabqp_pending_portrait_save";
    private static final String POSTPROCESSOR_COLUMNS_EXTRA = "tabqp_postprocess_columns";
    private static final String POSTPROCESSOR_SOURCE_COLUMNS_EXTRA = "tabqp_postprocess_source_columns";
    private static final String TRANSACTION_DEPTH_EXTRA = "tabqp_grid_transaction_depth";
    private static final long SAVE_TTL_MS = 120_000L;
    private static final int MAX_PENDING_SAVES = 16;

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final Object SAVE_LOCK = new Object();
    private static final ArrayList<PendingSave> PENDING_SAVES = new ArrayList<>();
    private static final ThreadLocal<Integer> GRID_TRANSACTION_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> GRID_RENDER_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> AVAILABLE_GRID_RENDER_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> ADD_PLACEMENT_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<List<?>> LOAD_EVENT_ITEMS = new ThreadLocal<>();
    private static final ThreadLocal<Integer> COMMIT_DATA_CHANGED_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Object> ACTIVE_QUICK_TILE_BOX_MODEL = new ThreadLocal<>();
    private static final Set<String> LOG_ONCE = ConcurrentHashMap.newKeySet();
    private static final Set<String> HOOKS_FAILED = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> QUICK_TILE_BOX_VISIBILITY_STATES = new ConcurrentHashMap<>();
    private static final AtomicInteger HOOKS_OK = new AtomicInteger();

    private static volatile Object selectedPanelStore;
    private static volatile Object liveGridStore;
    private static volatile Object activeGridSizeFlow;
    private static volatile Object portraitPanelItemsFlow;
    private static volatile Object activePanelItemsOuterFlow;
    private static volatile Object activePanelItemsListFlow;
    private static volatile Object activeSpannableGridState;
    private static volatile boolean buildInfoLogged;
    private static volatile boolean quickTileBoxEverSeen;
    private static final Set<Method> GRID_SIZE_WRITERS_HOOKED = new HashSet<>();
    private static final Set<String> GRID_SIZE_WRITER_CALLERS_LOGGED = new HashSet<>();
    private static volatile boolean gridSizeFlowWriterLogged;
    private static volatile boolean gridSizeLambdaLogged;
    private static final AtomicBoolean GRID_SIZE_FOUR_WRITE_LOGGED = new AtomicBoolean(false);
    private static volatile boolean staleGridStoreLogged;
    private static volatile QSPanelItemAdapter panelAdapter;
    private static volatile GridTileDataAdapter gridTileDataAdapter;
    private static volatile int runtimeColumns = GridColumns.DEFAULT;
    private static volatile boolean markerLoaded;
    private static volatile boolean portraitEditing;
    private static volatile Method intSizeBox;
    private static volatile Method throwOnFailure;
    private static volatile Object coroutineSuspended;
    private static long saveSequence;

    private static volatile boolean rendererLogged;
    private static volatile boolean availableRendererLogged;
    private static volatile boolean gridComposableLogged;
    private static volatile boolean postprocessorLogged;
    private static volatile boolean focusLogged;
    private static volatile boolean reorderLogged;
    private static volatile boolean addLogged;
    private static volatile boolean addPlacementLogged;

    static void install(ClassLoader loader) {
        if (!INSTALLED.compareAndSet(false, true)) return;

        installStep("QuickSettingTileGrid parent width", () -> hookQuickSettingTileGrid(loader));
        installStep("portrait GridTileData load/repack", () -> hookPortraitTileLoadPostprocessor(loader));
        installStep("Available Tiles renderer scope", () -> hookAvailableGridRendererScope(loader));
        installStep("portrait grid renderer", () -> hookRenderer(loader));
        installStep("portrait edit focus", () -> hookFocus(loader));
        installStep("scene store capture", () -> hookSceneStoreCapture(loader));
        installStep("Compose grid-size publisher", () -> hookGridSizePublisher(loader));
        installStep("portrait load-event four-column filter", () -> hookLoadEventCoordinator(loader));
        installStep("GridStore bounds", () -> hookGridStoreBounds(loader));
        installStep("native reorder width", () -> hookReorder(loader));
        installStep("selected panel geometry", () -> hookPanelStore(loader));
        installStep("PanelItemStore mapNotNull drop probe", () -> hookMapNotNullPanelItems(loader));
        installStep("Panel/DataStore list replacement diagnostics", () -> hookPanelListLifecycleDiagnostics(loader));
        installStep("QuickTileBox native visibility probe", () -> hookQuickTileBoxVisibility(loader));
        installStep("commitDataChanged save scope", () -> hookCommitDataChangedScope(loader));
        installStep("native edit lifecycle", () -> hookEditMode(loader));
        installStep("native Add placement width", () -> hookAddPlacementWidth(loader));
        installStep("available-page Add/Remove bounds", () -> hookAddRemoveTransactions(loader));
        installStep("native drop/resize transaction markers", () -> hookSceneTransactions(loader));
        installStep("native drop containment", () -> hookDropContainment(loader));
        installStep("Samsung DataStore acknowledgement", () -> hookDurableSave(loader));

        Util.log("portrait Quick Settings combined hooks installed; Samsung native editor and persistence remain authoritative");
        maybeLogBuildInfo();
    }

    private interface InstallStep {
        void run() throws Throwable;
    }

    private static void installStep(String label, InstallStep step) {
        try {
            step.run();
            HOOKS_OK.incrementAndGet();
        } catch (Throwable t) {
            HOOKS_FAILED.add(label);
            Util.log(label + " hook unavailable: " + t);
        }
    }

    private static void hookQuickSettingTileGrid(ClassLoader loader) throws Exception {
        Class<?> grid = XposedHelpers.findClass(QUICK_SETTING_GRID, loader);
        int count = 0;

        for (Method method : grid.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!method.getName().startsWith("QuickSettingTileGrid")
                    || method.getName().contains("$")
                    || p.length < 3 || p[1] != long.class || p[2] != long.class) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortraitPanelScreen()) return;
                    enterGridRendererScope(param, false);
                    if (!(param.args[1] instanceof Long)) return;
                    int columns = Prefs.portraitColumns();
                    if (columns <= GridColumns.MIN || columns > GridColumns.MAX) return;

                    long packed = (Long) param.args[1];
                    int stockColumns = (int) (packed >> 32);
                    if (stockColumns != GridColumns.MIN) return;

                    param.args[1] = pack(columns, (int) packed);
                    if (!gridComposableLogged) {
                        gridComposableLogged = true;
                        Util.log("QuickSettingTileGrid parent size changed from "
                                + stockColumns + " to " + columns + " portrait columns");
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    leaveGridRendererScope(param, false);
                }
            });
            count++;
        }

        if (count == 0) {
            throw new NoSuchMethodException("QuickSettingTileGrid composable (packed IntSize arg 1)");
        }
        Util.log("portrait QuickSettingTileGrid parent hooks installed: " + count);
    }

    private static void hookAvailableGridRendererScope(ClassLoader loader) throws Exception {
        Class<?> available = XposedHelpers.findClass(AVAILABLE_GRID_TILES, loader);
        int count = 0;
        for (Method method : available.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"TileContent".equals(method.getName()) || p.length != 12
                    || p[1] != List.class
                    || p[2].getName().indexOf("SpannableGridState") < 0
                    || p[3] != int.class
                    || p[7].getName().indexOf("QuickSettingSceneViewModel") < 0) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    activeSpannableGridState = param.args[2];
                    try {
                        captureSceneStores(param.args[7], loader);
                    } catch (Throwable t) {
                        logOnce("available-scene-capture", "Available Tiles scene-store capture skipped: " + t);
                    }
                    if (!isPortraitPanelStoreScreen()) return;

                    int originalColumns = (Integer) param.args[3];
                    int selected = Prefs.portraitColumns();
                    List<?> items = (List<?>) param.args[1];
                    int effectiveColumns = selected >= GridColumns.MIN && selected <= GridColumns.MAX
                            ? selected : originalColumns;
                    param.args[3] = effectiveColumns;
                    logOnce("available-applied-" + items.size() + "-" + effectiveColumns,
                            "AvailableTiles applied: items=" + items.size() + ", "
                                    + originalColumns + "->" + effectiveColumns
                                    + " source=AvailableGridTilesKt.TileContent");
                    logAvailableTilesSnapshot(items, originalColumns, effectiveColumns);
                    enterGridRendererScope(param, true);
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    leaveGridRendererScope(param, true);
                }
            });
            count++;
        }
        if (count == 0) throw new NoSuchMethodException(
                "AvailableGridTilesKt.TileContent(..., List, SpannableGridState, int, ...)");
        logOnce("available-tilecontent-hook",
                "AvailableGridTilesKt.TileContent selected-column source hook installed: " + count);
    }

    private static void hookPortraitTileLoadPostprocessor(ClassLoader loader) throws Exception {
        Class<?> postprocessor = XposedHelpers.findClass(TILE_LOAD_POSTPROCESSOR, loader);
        Class<?> outputType = XposedHelpers.findClass(POSTPROCESSOR_OUTPUT, loader);
        Class<?> tileType = XposedHelpers.findClass(GRID_TILE_DATA, loader);
        Class<?> screenType = XposedHelpers.findClass(Stock.QS + "ui.panel.ScreenType", loader);

        Field dynamicTiles = findRequiredField(
                outputType, "dynamicTileIncludedGridTileDataList", List.class);
        Field repackedTiles = findRequiredField(
                outputType, "repackUpdatedGridTileDataList", List.class);
        Constructor<?> outputConstructor = outputType.getDeclaredConstructor(List.class, List.class);
        outputConstructor.setAccessible(true);
        GridTileDataAdapter adapter = new GridTileDataAdapter(tileType);
        gridTileDataAdapter = adapter;

        int count = 0;
        for (Method method : postprocessor.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"processPostLoad".equals(method.getName())
                    || p.length != 4
                    || p[0] != List.class || p[1] != List.class
                    || p[2] != boolean.class || p[3] != screenType
                    || method.getReturnType() != outputType) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait() || Prefs.portraitColumns() <= GridColumns.MIN
                            || !"PORTRAIT".equals(String.valueOf(param.args[3]))
                            || !Boolean.TRUE.equals(param.args[2])) {
                        return;
                    }

                    loadMarkerIfNeeded();
                    if (!markerLoaded) {
                        Util.log("TileLoadPostprocessor left stock repack enabled: saved source width is unavailable");
                        return;
                    }

                    int sourceColumns = runtimeColumns;
                    int targetColumns = Prefs.portraitColumns();
                    if (sourceColumns < GridColumns.MIN || sourceColumns > GridColumns.MAX
                            || targetColumns <= GridColumns.MIN || targetColumns > GridColumns.MAX) {
                        return;
                    }

                    List<?> dynamicInput = (List<?>) param.args[0];
                    List<?> updatedInput = (List<?>) param.args[1];
                    if (!adapter.supports(dynamicInput) || !adapter.supports(updatedInput)) {
                        Util.log("TileLoadPostprocessor left stock repack enabled: input list contract changed");
                        return;
                    }

                    // Preflight both lists before disabling Samsung's four-column repack.
                    // If any item cannot be safely reconstructed/reflowed, leave the native path intact.
                    int multiSimWidth = PortraitResizeHooks.readMultiSimSpanWidth(targetColumns);
                    try {
                        adapter.normalize(dynamicInput, sourceColumns, targetColumns, true, multiSimWidth);
                        if (updatedInput != dynamicInput) {
                            adapter.normalize(updatedInput, sourceColumns, targetColumns, true, multiSimWidth);
                        }
                    } catch (Throwable preflightFailure) {
                        Util.log("TileLoadPostprocessor left stock repack enabled: reflow preflight failed: "
                                + preflightFailure);
                        return;
                    }

                    param.setObjectExtra(POSTPROCESSOR_COLUMNS_EXTRA, targetColumns);
                    param.setObjectExtra(POSTPROCESSOR_SOURCE_COLUMNS_EXTRA, sourceColumns);
                    // One UI 8.5 hard-codes portrait post-load repacking to four columns.
                    // The matching after-hook reflows both returned data lists from the recorded
                    // saved source width into the current selection, never assuming source=4.
                    param.args[2] = Boolean.FALSE;
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object columnsValue = param.getObjectExtra(POSTPROCESSOR_COLUMNS_EXTRA);
                    if (!(columnsValue instanceof Integer) || param.getThrowable() != null) return;

                    try {
                        Object result = param.getResult();
                        if (result == null || !outputType.isInstance(result)) {
                            throw new IllegalStateException("processPostLoad returned unexpected PostprocessorOutput");
                        }

                        List<?> dynamic = (List<?>) dynamicTiles.get(result);
                        List<?> updated = (List<?>) repackedTiles.get(result);
                        Object sourceValue = param.getObjectExtra(POSTPROCESSOR_SOURCE_COLUMNS_EXTRA);
                        if (!(sourceValue instanceof Integer)) {
                            throw new IllegalStateException("recorded portrait source width is unavailable");
                        }
                        int sourceColumns = (Integer) sourceValue;
                        int columns = (Integer) columnsValue;
                        int multiSimWidth = PortraitResizeHooks.readMultiSimSpanWidth(columns);

                        List<?> dynamicFixed = adapter.normalize(
                                dynamic, sourceColumns, columns, true, multiSimWidth);
                        List<?> updatedFixed = updated == dynamic ? dynamicFixed
                                : adapter.normalize(updated, sourceColumns, columns, true, multiSimWidth);

                        if (dynamicFixed != dynamic || updatedFixed != updated) {
                            Object rebuilt = outputConstructor.newInstance(dynamicFixed, updatedFixed);
                            param.setResult(rebuilt);
                        }

                        if (!postprocessorLogged) {
                            postprocessorLogged = true;
                            Util.log("TileLoadPostprocessor bypassed stock four-column portrait repack; "
                                    + "reflowed " + sizeOf(dynamicFixed) + " dynamic and "
                                    + sizeOf(updatedFixed) + " updated entries into " + columns
                                    + " columns (Multi-SIM span=" + multiSimWidth + ")");
                        }
                    } catch (Throwable t) {
                        Util.log("portrait TileLoadPostprocessor reflow failed after stock repack bypass: " + t);
                    }
                }
            });
            count++;
        }

        if (count == 0) {
            throw new NoSuchMethodException(
                    "TileLoadPostprocessorKt.processPostLoad(List,List,boolean,ScreenType)");
        }
        Util.log("portrait TileLoadPostprocessor hooks installed: " + count
                + "; stock portrait repack disabled only for verified GridTileData inputs");
    }

    private static Field findRequiredField(Class<?> type, String name, Class<?> fieldType)
            throws NoSuchFieldException {
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                if (field.getType() != fieldType) {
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

    private static int sizeOf(List<?> values) {
        return values == null ? 0 : values.size();
    }

    private static void hookRenderer(ClassLoader loader) throws Exception {
        Class<?> renderer = XposedHelpers.findClass(SPANNABLE_GRID, loader);
        int count = 0;
        for (Method method : renderer.getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (!method.getName().startsWith("SpannableGrid-")
                    || parameters.length < 7
                    || parameters[5] != int.class
                    || parameters[6] != int.class) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null) {
                        for (Object argument : param.args) {
                            if (argument != null
                                    && argument.getClass().getName().indexOf("SpannableGridState") >= 0) {
                                activeSpannableGridState = argument;
                                break;
                            }
                        }
                    }
                    if (!isPortraitPanelScreen() || !isGridRendererScopeActive()) return;
                    int columns = Prefs.portraitColumns();
                    if (columns < GridColumns.MIN || columns > GridColumns.MAX
                            || !(param.args[5] instanceof Integer)) return;
                    int stockColumns = (Integer) param.args[5];
                    if ((stockColumns != GridColumns.MIN && stockColumns != 8)
                            || stockColumns == columns) return;
                    param.args[5] = columns;
                    if (isAvailableGridRendererScopeActive() && !availableRendererLogged) {
                        availableRendererLogged = true;
                        Util.log("Available Tiles SpannableGrid now receives selected portrait width "
                                + columns);
                    }
                    if (!rendererLogged) {
                        rendererLogged = true;
                        Util.log("SpannableGrid renderer now receives selected portrait width " + columns);
                    }
                }
            });
            count++;
        }

        if (count == 0) throw new NoSuchMethodException("SpannableGrid composable (column argument 5)");
        Util.log("portrait SpannableGrid hooks installed: " + count);
    }

    private static void hookFocus(ClassLoader loader) throws Exception {
        Class<?> focus = XposedHelpers.findClass(GRID_FOCUS, loader);
        XposedHelpers.findAndHookConstructor(focus, int.class, int.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!isPortraitPanelScreen() || !isGridRendererScopeActive()) return;

                int columns = Prefs.portraitColumns();
                if (columns >= GridColumns.MIN && columns <= GridColumns.MAX
                        && param.args[0] instanceof Integer
                        && (Integer) param.args[0] != columns) {
                    param.args[0] = columns;
                    if (!focusLogged) {
                        focusLogged = true;
                        Util.log("GridCellFocusState now uses " + columns + " portrait columns");
                    }
                }
            }
        });
        Util.log("portrait GridCellFocusState constructor hook installed");
    }

    private static void hookSceneStoreCapture(ClassLoader loader) throws Exception {
        Class<?> scene = XposedHelpers.findClass(SCENE_VM, loader);
        int count = 0;
        for (Constructor<?> constructor : scene.getDeclaredConstructors()) {
            XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    captureSceneStores(param.thisObject, loader);
                }
            });
            count++;
        }
        if (count == 0) throw new NoSuchMethodException("QuickSettingSceneViewModel constructors");
        Util.log("portrait scene store capture hooks installed: " + count);
    }

    private static void captureSceneStores(Object scene, ClassLoader loader) {
        try {
            Object grid = XposedHelpers.getObjectField(scene, "$$delegate_1");
            Object panel = XposedHelpers.getObjectField(scene, "$$delegate_2");
            if (grid == null || panel == null
                    || !GRID_STORE.equals(grid.getClass().getName())
                    || !PANEL_STORE.equals(panel.getClass().getName())
                    || !isGridStoreOwnedByPanel(grid, panel)) {
                return;
            }
            Object previousPanel = selectedPanelStore;
            if (previousPanel != null && previousPanel != panel) {
                List<?> before = safeCurrentPanelItems(previousPanel);
                List<?> after = safeCurrentPanelItems(panel);
                logPanelListReplacement("captureSceneStores/panel-instance-replaced", before, after, panel);
                Util.log("PANEL_STORE_REPLACED: beforeStore@"
                        + Integer.toHexString(System.identityHashCode(previousPanel))
                        + " afterStore@" + Integer.toHexString(System.identityHashCode(panel))
                        + " beforeItems=" + (before == null ? "unreadable" : describePanelItems(before))
                        + " afterItems=" + (after == null ? "unreadable" : describePanelItems(after))
                        + " callerStack=" + callerStackFrames(5));
            }
            liveGridStore = grid;
            selectedPanelStore = panel;
            portraitPanelItemsFlow = XposedHelpers.getObjectField(panel, "_portraitPanelItems");
            registerPanelItemListFlow(panel);
            registerGridSizeFlow(grid);
            ensureAdapter(loader);
            maybeLogBuildInfo();
        } catch (Throwable t) {
            Util.log("scene store capture skipped: " + t);
        }
    }

    private static Method requireIntSizeBox(ClassLoader loader) throws Exception {
        Method current = intSizeBox;
        if (current != null) return current;
        synchronized (PortraitQuickSettingsHooks.class) {
            current = intSizeBox;
            if (current == null) {
                Class<?> intSize = XposedHelpers.findClass("androidx.compose.ui.unit.IntSize", loader);
                current = intSize.getDeclaredMethod("box-impl", long.class);
                current.setAccessible(true);
                intSizeBox = current;
                Util.log("IntSize.box-impl(long) resolved for GridStore width synchronization");
            }
        }
        return current;
    }

    private static void hookGridSizePublisher(ClassLoader loader) throws Exception {
        requireIntSizeBox(loader);
        Class<?> publisher = XposedHelpers.findClass(
                Stock.QS + "ui.panel.QuickSettingTileGridKt$$ExternalSyntheticLambda4", loader);
        int count = 0;
        for (Method method : publisher.getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (!"invoke".equals(method.getName()) || parameters.length != 1
                    || parameters[0] != Object.class || method.getReturnType() != Object.class) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait() || !(param.args[0] instanceof Integer)) return;
                    try {
                        Object scene = XposedHelpers.getObjectField(param.thisObject, "f$0");
                        captureSceneStores(scene, loader);
                    } catch (Throwable t) {
                        Util.log("QuickSettingTileGrid lambda4 scene capture skipped: " + t);
                    }
                    if (!isPortraitPanelScreen()) return;
                    int measuredColumns = (Integer) param.args[0];
                    int selected = Prefs.portraitColumns();
                    if (selected < GridColumns.MIN || selected > GridColumns.MAX
                            || measuredColumns == selected) return;
                    param.args[0] = selected;
                    param.setObjectExtra("tabqp_grid_lambda_width", new int[]{measuredColumns, selected});
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!isPortraitPanelScreen()) return;
                    try {
                        Object scene = XposedHelpers.getObjectField(param.thisObject, "f$0");
                        captureSceneStores(scene, loader);
                        Object grid = liveGridStore;
                        if (grid == null || !isActivePortraitGridStore(grid)) return;
                        Object flow = XposedHelpers.getObjectField(grid, "_currentGridSize");
                        Object value = XposedHelpers.callMethod(flow, "getValue");
                        long packed = XposedHelpers.getLongField(value, "packedValue");
                        int actualColumns = (int) (packed >> 32);
                        int selected = Prefs.portraitColumns();
                        if (actualColumns == selected && !gridSizeLambdaLogged) {
                            gridSizeLambdaLogged = true;
                            Util.log("QuickSettingTileGrid R8 lambda4 publishes selected "
                                    + selected + " columns through GridStore._currentGridSize");
                        }
                    } catch (Throwable t) {
                        Util.log("QuickSettingTileGrid lambda4 verification skipped: " + t);
                    }
                }
            });
            count++;
        }
        if (count == 0) throw new NoSuchMethodException("QuickSettingTileGrid lambda4 invoke(Object)");
        Util.log("portrait measured GridStore publisher lambda4 hook installed: " + count
                + " (Integer width argument)");
    }

    private static void registerPanelItemListFlow(Object panelStore) {
        if (panelStore == null || !PANEL_STORE.equals(panelStore.getClass().getName())) return;

        Object outerFlow = null;
        Object outerValue = null;
        Object innerFlow = null;
        List<?> currentItems = null;
        List<?> publicItems = null;
        try {
            outerFlow = XposedHelpers.getObjectField(panelStore, "_qsPanelItems");
            activePanelItemsListFlow = null;
            if (outerFlow == null) {
                activePanelItemsOuterFlow = null;
                logOnce("panel-items-outer-null",
                        "PanelItemStoreImpl._qsPanelItems is null; registration will retry on the next store update");
                return;
            }

            // _qsPanelItems is the outer flow. Hook it before validating the payload:
            // its initial value is an inner flow (and may temporarily be null/surrogate).
            activePanelItemsOuterFlow = outerFlow;
            hookGridSizeFlowWriters(outerFlow.getClass());
            outerValue = XposedHelpers.callMethod(outerFlow, "getValue");
            innerFlow = findPanelItemsListFlow(outerValue);
            activePanelItemsListFlow = innerFlow;
            if (innerFlow != null) hookGridSizeFlowWriters(innerFlow.getClass());

            currentItems = readListFromFlowValue(outerValue);
            if (currentItems == null) {
                publicItems = readPublicPanelItems(panelStore);
                if (publicItems != null) currentItems = publicItems;
            }

            logOnce("panel-items-flow-shape-" + System.identityHashCode(outerFlow),
                    "PanelItemStoreImpl._qsPanelItems observer active"
                            + " outerClass=" + outerFlow.getClass().getName()
                            + " outerValue=" + describePanelFlowValue(outerValue)
                            + " innerFlowClass=" + (innerFlow == null ? "unresolved" : innerFlow.getClass().getName())
                            + " currentList=" + (currentItems == null ? "not-ready"
                                    : "List(size=" + currentItems.size() + ")")
                            + " publicQsPanelItems=" + (publicItems == null ? "unavailable"
                                    : "List(size=" + publicItems.size() + ")"));
        } catch (Throwable t) {
            // Keep the outer observer registered even when the initial value cannot be read.
            if (outerFlow != null) {
                activePanelItemsOuterFlow = outerFlow;
                try { hookGridSizeFlowWriters(outerFlow.getClass()); } catch (Throwable ignored) { }
            }
            logOnce("panel-items-flow-register-failed-" + (outerFlow == null ? "null"
                            : System.identityHashCode(outerFlow)),
                    "PanelItemStoreImpl._qsPanelItems observer kept alive despite initial value read failure: "
                            + t + "; outerValue=" + describePanelFlowValue(outerValue)
                            + " innerFlowClass=" + (innerFlow == null ? "unresolved" : innerFlow.getClass().getName()));
        }
    }

    private static boolean isPanelStateFlow(Object value) {
        if (value == null) return false;
        for (Class<?> type = value.getClass(); type != null && type != Object.class;
                type = type.getSuperclass()) {
            if (type.getName().startsWith("kotlinx.coroutines.flow.")) return true;
            for (Class<?> iface : type.getInterfaces()) {
                if (iface.getName().startsWith("kotlinx.coroutines.flow.")) return true;
            }
        }
        return false;
    }

    private static Object findPanelItemsListFlow(Object outerValue) throws Throwable {
        Object current = outerValue;
        for (int depth = 0; depth < 3 && current != null; depth++) {
            if (current instanceof List || !isPanelStateFlow(current)) return null;
            Object next = XposedHelpers.callMethod(current, "getValue");
            if (next instanceof List || next == null) return current;
            if (!isPanelStateFlow(next)) return current;
            current = next;
        }
        return isPanelStateFlow(current) ? current : null;
    }

    private static List<?> readListFromFlowValue(Object flowOrList) throws Throwable {
        Object current = flowOrList;
        for (int depth = 0; depth < 3 && current != null; depth++) {
            if (current instanceof List) return (List<?>) current;
            if (!isPanelStateFlow(current)) return null;
            current = XposedHelpers.callMethod(current, "getValue");
        }
        return current instanceof List ? (List<?>) current : null;
    }

    private static List<?> readPublicPanelItems(Object panelStore) throws Throwable {
        if (panelStore == null) return null;
        Object readOnlyFlow = XposedHelpers.getObjectField(panelStore, "qsPanelItems");
        Object delegate = null;
        try { delegate = XposedHelpers.getObjectField(readOnlyFlow, "$$delegate_0"); }
        catch (Throwable ignored) { }
        List<?> value = readListFromFlowValue(delegate);
        if (value != null) return value;
        return readListFromFlowValue(readOnlyFlow);
    }

    private static String describePanelFlowValue(Object value) {
        if (value == null) return "null";
        if (value instanceof List) return "List(size=" + ((List<?>) value).size() + ")";
        return value.getClass().getName();
    }

    private static void registerGridSizeFlow(Object gridStore) {
        if (gridStore == null || !GRID_STORE.equals(gridStore.getClass().getName())
                || !isGridStoreOwnedByPanel(gridStore, selectedPanelStore)) return;
        try {
            Object state = XposedHelpers.getObjectField(gridStore, "_currentGridSize");
            if (state == null) throw new IllegalStateException("GridStoreImpl._currentGridSize is null");
            activeGridSizeFlow = state;
            hookGridSizeFlowWriters(state.getClass());
        } catch (Throwable t) {
            Util.log("GridStore MutableStateFlow registration skipped: " + t);
        }
    }

    private static void hookGridSizeFlowWriters(Class<?> flowClass) {
        int count = 0;
        for (Class<?> current = flowClass; current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                final int valueIndex;
                if (("setValue".equals(method.getName()) || "tryEmit".equals(method.getName()))
                        && p.length == 1 && p[0] == Object.class) {
                    valueIndex = 0;
                } else if (("compareAndSet".equals(method.getName())
                        || "updateState".equals(method.getName()))
                        && p.length == 2 && p[0] == Object.class && p[1] == Object.class) {
                    valueIndex = 1;
                } else {
                    continue;
                }

                synchronized (GRID_SIZE_WRITERS_HOOKED) {
                    if (!GRID_SIZE_WRITERS_HOOKED.add(method)) continue;
                }
                try {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.thisObject == portraitPanelItemsFlow) {
                                try {
                                    List<?> before = readListFromFlowValue(param.thisObject);
                                    param.setObjectExtra("qsgrid_portrait_items_before",
                                            before == null ? null : new ArrayList<>(before));
                                    if (before != null && param.args != null && param.args.length > valueIndex
                                            && param.args[valueIndex] instanceof List) {
                                        logPanelListReplacement("portraitPanelItems/request",
                                                before, (List<?>) param.args[valueIndex], selectedPanelStore);
                                    }
                                } catch (Throwable t) {
                                    Util.log("PORTRAIT_PANEL_FLOW snapshot before write failed: " + t);
                                }
                                replacePortraitLoadEventItems(param, valueIndex);
                                return;
                            }
                            if (param.thisObject == activePanelItemsOuterFlow) {
                                try {
                                    Object oldOuterValue = XposedHelpers.callMethod(param.thisObject, "getValue");
                                    List<?> oldItems = readListFromFlowValue(oldOuterValue);
                                    param.setObjectExtra("qsgrid_panel_outer_before",
                                            new Object[]{oldOuterValue,
                                                    oldItems == null ? null : new ArrayList<>(oldItems)});
                                } catch (Throwable t) {
                                    logOnce("panel-flow-outer-before-read",
                                            "PanelItemStoreImpl outer StateFlow pre-write snapshot unavailable: " + t);
                                    param.setObjectExtra("qsgrid_panel_outer_before", new Object[]{null, null});
                                }
                                return;
                            }
                            if (param.thisObject == activePanelItemsListFlow) {
                                try {
                                    List<?> previous = readListFromFlowValue(param.thisObject);
                                    if (previous != null) {
                                        param.setObjectExtra("qsgrid_panel_list_before",
                                                new ArrayList<>(previous));
                                    }
                                } catch (Throwable t) {
                                    logOnce("panel-flow-inner-before-read",
                                            "PanelItemStoreImpl inner List StateFlow pre-write snapshot unavailable: " + t);
                                }
                                return;
                            }

                                if (param.thisObject != activeGridSizeFlow
                                    || !isActivePortraitGridStore(liveGridStore)
                                    || param.args == null || param.args.length <= valueIndex) {
                                return;
                            }
                            Object value = param.args[valueIndex];
                            if (value == null
                                    || !"androidx.compose.ui.unit.IntSize".equals(value.getClass().getName())) {
                                return;
                            }

                            try {
                                long packed = XposedHelpers.getLongField(value, "packedValue");
                                int oldColumns = (int) (packed >> 32);
                                int rows = (int) packed;
                                int selected = Prefs.portraitColumns();
                                if (rows < 1 || rows > 64
                                        || selected < GridColumns.MIN || selected > GridColumns.MAX) {
                                    return;
                                }

                                boolean rewritten = oldColumns != selected;
                                if (rewritten) {
                                    Object corrected = intSizeBox.invoke(null, pack(selected, rows));
                                    param.args[valueIndex] = corrected;
                                }
                                param.setObjectExtra("tabqp_grid_size_write", new Object[]{
                                        oldColumns, selected, rows, findGridSizeWriterCaller(), rewritten
                                });
                            } catch (Throwable t) {
                                Util.log("GridStore MutableStateFlow write correction skipped: " + t);
                            }
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object portraitBefore = param.getObjectExtra("qsgrid_portrait_items_before");
                            if (portraitBefore instanceof List && param.getThrowable() == null
                                    && param.thisObject == portraitPanelItemsFlow) {
                                try {
                                    List<?> actual = readListFromFlowValue(param.thisObject);
                                    if (actual != null) {
                                        logPanelListReplacement("portraitPanelItems/" + param.method.getName(),
                                                (List<?>) portraitBefore, actual, selectedPanelStore);
                                    }
                                } catch (Throwable t) {
                                    Util.log("PORTRAIT_PANEL_FLOW snapshot after write failed: " + t);
                                }
                                return;
                            }
                            Object outerBefore = param.getObjectExtra("qsgrid_panel_outer_before");
                            if (outerBefore instanceof Object[] && param.getThrowable() == null
                                    && param.thisObject == activePanelItemsOuterFlow) {
                                try {
                                    Object[] previous = (Object[]) outerBefore;
                                    Object nextOuterValue = XposedHelpers.callMethod(param.thisObject, "getValue");
                                    Object nextInnerFlow = findPanelItemsListFlow(nextOuterValue);
                                    if (nextInnerFlow != activePanelItemsListFlow) {
                                        activePanelItemsListFlow = nextInnerFlow;
                                        if (nextInnerFlow != null) hookGridSizeFlowWriters(nextInnerFlow.getClass());
                                        logOnce("panel-items-inner-flow-rebound-" + System.identityHashCode(nextInnerFlow),
                                                "PanelItemStoreImpl outer StateFlow replaced/revealed its inner list flow; "
                                                        + "observer rebound to "
                                                        + (nextInnerFlow == null ? "no inner StateFlow" : nextInnerFlow.getClass().getName()));
                                    }
                                    List<?> current = readListFromFlowValue(nextOuterValue);
                                    if (previous[1] instanceof List && current != null) {
                                        logPanelListReplacement("outerStateFlow/" + param.method.getName(),
                                                (List<?>) previous[1], current, selectedPanelStore);
                                        logTileDropTransition("outerStateFlow/" + param.method.getName(),
                                                (List<?>) previous[1], current);
                                        recordQuickTileBoxTransition((List<?>) previous[1], current);
                                    } else if (current != null) {
                                        logOnce("panel-items-list-ready-" + current.size(),
                                                "PanelItemStoreImpl selected panel list became available: count="
                                                        + current.size() + " outerValue=" + describePanelFlowValue(nextOuterValue));
                                    }
                                } catch (Throwable t) {
                                    logOnce("panel-flow-outer-after-read",
                                            "PanelItemStoreImpl outer StateFlow post-write rebind/read failed: " + t);
                                }
                                return;
                            }

                            Object panelBefore = param.getObjectExtra("qsgrid_panel_list_before");
                            if (panelBefore instanceof List && param.getThrowable() == null
                                    && param.thisObject == activePanelItemsListFlow) {
                                try {
                                    List<?> current = readListFromFlowValue(param.thisObject);
                                    if (current != null) {
                                        logPanelListReplacement("innerStateFlow/" + param.method.getName(),
                                                (List<?>) panelBefore, current, selectedPanelStore);
                                        logTileDropTransition("innerStateFlow/" + param.method.getName(),
                                                (List<?>) panelBefore, current);
                                        recordQuickTileBoxTransition((List<?>) panelBefore, current);
                                    }
                                } catch (Throwable t) {
                                    logOnce("panel-flow-inner-after-read",
                                            "PanelItemStoreImpl inner StateFlow post-write readback failed: " + t);
                                }
                                return;
                            }

                            

                                Object loadRestore = param.getObjectExtra("tabqp_load_event_restore");
                            if (loadRestore instanceof Object[] && param.getThrowable() == null) {
                                Object[] details = (Object[]) loadRestore;
                                try {
                                    Object actual = XposedHelpers.callMethod(param.thisObject, "getValue");
                                    int actualCount = actual instanceof List ? ((List<?>) actual).size() : -1;
                                    int validRejected = ((Number) details[2]).intValue();
                                    int adjustedInBounds = ((Number) details[4]).intValue();
                                    if (validRejected > 0 || adjustedInBounds > 0
                                            || actualCount != ((Number) details[0]).intValue()) {
                                        Util.log("LoadEventCoordinator portrait 4-column filter bypassed: kept "
                                                + actualCount + " of " + details[0] + " loaded tiles; "
                                                + validRejected + " rejected tiles fit selected bounds; selected="
                                                + details[3] + ", in-bounds adjustments=" + adjustedInBounds);
                                    }
                                } catch (Throwable t) {
                                    Util.log("LoadEventCoordinator restored-list verification skipped: " + t);
                                }
                                return;
                            }
                            Object extra = param.getObjectExtra("tabqp_grid_size_write");
                            if (!(extra instanceof Object[]) || param.getThrowable() != null) return;
                            Object[] details = (Object[]) extra;
                            try {
                                Object current = XposedHelpers.callMethod(param.thisObject, "getValue");
                                long packed = XposedHelpers.getLongField(current, "packedValue");
                                int actualColumns = (int) (packed >> 32);
                                int actualRows = (int) packed;
                                int selected = (Integer) details[1];
                                String caller = String.valueOf(details[3]);
                                boolean rewritten = Boolean.TRUE.equals(details[4]);
                                String action = rewritten && actualColumns == selected
                                        ? "REWRITTEN" : "PASSED";
                                logOnce("grid-size-write-" + caller + "-" + actualColumns,
                                        "GRID_SIZE_WRITE: " + details[0] + "x" + details[2]
                                                + "->" + actualColumns + "x" + actualRows
                                                + " action=" + action + " caller=" + caller);
                                if (actualColumns != selected) return;
                                if ((Integer) details[0] == GridColumns.MIN
                                        && selected > GridColumns.MIN
                                        && GRID_SIZE_FOUR_WRITE_LOGGED.compareAndSet(false, true)) {
                                    Util.log("GridStore._currentGridSize verified stock-width rewrite: "
                                            + "4 -> " + selected + " columns (rows=" + details[2]
                                            + ") via " + caller);
                                }
                                synchronized (GRID_SIZE_WRITER_CALLERS_LOGGED) {
                                    if (!GRID_SIZE_WRITER_CALLERS_LOGGED.add(caller)) return;
                                }
                                Util.log("GridStore._currentGridSize writer corrected "
                                        + details[0] + " -> " + selected + " columns via " + caller);
                            } catch (Throwable t) {
                                Util.log("GridStore MutableStateFlow correction verification skipped: " + t);
                            }
                        }
                    });
                    count++;
                } catch (Throwable t) {
                    Util.log("GridStore MutableStateFlow writer hook failed for "
                            + method.getName() + ": " + t);
                }
            }
        }

        if (count > 0 && !gridSizeFlowWriterLogged) {
            gridSizeFlowWriterLogged = true;
            Util.log("StateFlowImpl writer hooks installed: " + count
                    + " (setValue/tryEmit/compareAndSet/updateState)");
        } else if (count == 0 && !gridSizeFlowWriterLogged) {
            Util.log("GridStore MutableStateFlow exposes no supported write methods: "
                    + flowClass.getName());
        }
    }


    private static List<?> safeCurrentPanelItems(Object store) {
        if (store == null) return null;
        try { return readCurrentPanelItems(store); }
        catch (Throwable t) {
            Util.log("PANEL_LIST_READ: store@" + Integer.toHexString(System.identityHashCode(store))
                    + " error=" + t);
            return null;
        }
    }

    private static SaveItemSnapshot findSnapshotBySimpleName(
            List<SaveItemSnapshot> snapshots, String simpleName) {
        if (snapshots == null) return null;
        for (SaveItemSnapshot item : snapshots) {
            int split = item.key.indexOf('|');
            String className = split < 0 ? item.key : item.key.substring(0, split);
            if (className.endsWith("." + simpleName) || className.equals(simpleName)) return item;
        }
        return null;
    }

    private static String describeSpecialSnapshot(SaveItemSnapshot item) {
        return item == null ? "absent" : shortTileDetail(item);
    }

    private static boolean sameSnapshotIdentity(SaveItemSnapshot a, SaveItemSnapshot b) {
        return a == b || (a != null && b != null && a.key.equals(b.key));
    }

    private static List<String> snapshotIdentitySequence(List<SaveItemSnapshot> items) {
        List<String> values = new ArrayList<>(items.size());
        for (SaveItemSnapshot item : items) values.add(item.key);
        return values;
    }

    private static void logPanelListReplacement(
            String source, List<?> before, List<?> after, Object store) {
        if (before == null || after == null) return;
        List<SaveItemSnapshot> oldItems = snapshotSaveItems(before);
        List<SaveItemSnapshot> newItems = snapshotSaveItems(after);
        SaveItemSnapshot oldBox = findSnapshotBySimpleName(oldItems, "QuickTileBox");
        SaveItemSnapshot newBox = findSnapshotBySimpleName(newItems, "QuickTileBox");
        SaveItemSnapshot oldMultiSim = findSnapshotBySimpleName(oldItems, "MultiSimPreferredBar");
        SaveItemSnapshot newMultiSim = findSnapshotBySimpleName(newItems, "MultiSimPreferredBar");
        boolean boxIdentityChanged = !sameSnapshotIdentity(oldBox, newBox);
        boolean multiSimIdentityChanged = !sameSnapshotIdentity(oldMultiSim, newMultiSim);
        boolean allIdsChanged = !snapshotIdentitySequence(oldItems).equals(snapshotIdentitySequence(newItems));
        if (before.size() == after.size() && !boxIdentityChanged
                && !multiSimIdentityChanged && !allIdsChanged) return;

        Util.log("PANEL_LIST_REPLACEMENT: source=" + source
                + " beforeCount=" + before.size() + " afterCount=" + after.size()
                + " countDelta=" + (after.size() - before.size())
                + " quickTileBoxUuidChanged=" + boxIdentityChanged
                + " beforeQuickTileBox=" + describeSpecialSnapshot(oldBox)
                + " afterQuickTileBox=" + describeSpecialSnapshot(newBox)
                + " multiSimUuidChanged=" + multiSimIdentityChanged
                + " beforeMultiSim=" + describeSpecialSnapshot(oldMultiSim)
                + " afterMultiSim=" + describeSpecialSnapshot(newMultiSim)
                + " beforeItems=" + describePanelItems(before)
                + " afterItems=" + describePanelItems(after)
                + " store=" + (store == null ? "null" : "@" + Integer.toHexString(System.identityHashCode(store)))
                + " callerStack=" + callerStackFrames(6));
    }

    private static void logPanelListState(String source, Object store) {
        List<?> items = safeCurrentPanelItems(store);
        if (items == null) {
            Util.log("PANEL_LIST_STATE: source=" + source + " store=unreadable");
            return;
        }
        List<SaveItemSnapshot> snapshots = snapshotSaveItems(items);
        Util.log("PANEL_LIST_STATE: source=" + source
                + " store@" + Integer.toHexString(System.identityHashCode(store))
                + " count=" + items.size()
                + " quickTileBox=" + describeSpecialSnapshot(findSnapshotBySimpleName(snapshots, "QuickTileBox"))
                + " multiSim=" + describeSpecialSnapshot(findSnapshotBySimpleName(snapshots, "MultiSimPreferredBar"))
                + " items=" + describePanelItems(items)
                + " callerStack=" + callerStackFrames(4));
    }

    private static void logEmptyQuickTileBoxRetention(String source, List<?> items) {
        Object box = findQuickTileBoxWrapper(items);
        if (box == null || quickTileBoxInnerCount(box) != 0) return;
        int width = -1;
        try { width = XposedHelpers.getIntField(box, "spanWidth"); } catch (Throwable ignored) { }
        Util.log("TILE_BOX_RETAINED: source=" + source + " innerCount=0 selectedEntryRetained=true"
                + " visible=false pos=" + quickTileBoxPosition(box)
                + " spanWidth=" + width + " maxPortraitWidth=" + GridColumns.MIN
                + " callerStack=" + callerStackFrames(4));
    }

    static String callerStackFrames(int maximum) {
        StringBuilder result = new StringBuilder();
        int count = 0;
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            String name = frame.getClassName();
            if (name.equals(Thread.class.getName()) || name.equals("dalvik.system.VMStack")
                    || name.startsWith(PortraitQuickSettingsHooks.class.getName())
                    || name.startsWith("de.robv.android.xposed.")
                    || name.startsWith("org.lsposed.") || name.startsWith("io.github.libxposed.")
                    || name.contains("XposedBridge") || name.contains("Vector")
                    || name.startsWith("java.lang.reflect.") || name.startsWith("jdk.internal.reflect.")
                    || !name.startsWith("com.android.systemui.")) continue;
            if (count++ > 0) result.append(" <- ");
            result.append(name).append('#').append(frame.getMethodName())
                    .append(':').append(frame.getLineNumber());
            if (count >= maximum) break;
        }
        return count == 0 ? "unresolved" : result.toString();
    }

    private static boolean isPortraitLoadRequest(Object value) {
        if (value == null) return false;
        String text = String.valueOf(value);
        return text.equals("PORTRAIT") || text.contains("screen=PORTRAIT")
                || text.contains("LoadInput(loadEvent=") && text.contains("screen=PORTRAIT");
    }

    private static String describeDataSourceValue(Object value) {
        if (value == null) return "null";
        if (value instanceof List) return "List(" + ((List<?>) value).size() + ") "
                + describePanelItems((List<?>) value);
        return String.valueOf(value);
    }

    private static void hookPanelListLifecycleDiagnostics(ClassLoader loader) throws Exception {
        Class<?> store = XposedHelpers.findClass(PANEL_STORE, loader);
        int constructorCount = 0;
        for (Constructor<?> constructor : store.getDeclaredConstructors()) {
            XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    List<?> current = safeCurrentPanelItems(param.thisObject);
                    Util.log("PANEL_STORE_CREATED: store@"
                            + Integer.toHexString(System.identityHashCode(param.thisObject))
                            + " items=" + (current == null ? "unreadable" : describePanelItems(current))
                            + " callerStack=" + callerStackFrames(5));
                }
            });
            constructorCount++;
        }

        int backingSetterCount = 0;
        for (Method method : store.getDeclaredMethods()) {
            String name = method.getName().toLowerCase(java.util.Locale.ROOT);
            if (method.getName().equals("updateQsPanelItems")
                    || !(name.contains("panelitems") || name.contains("panel_items"))) continue;
            int listIndex = -1;
            Class<?>[] parameters = method.getParameterTypes();
            for (int i = 0; i < parameters.length; i++) {
                if (List.class.isAssignableFrom(parameters[i])) { listIndex = i; break; }
            }
            if (listIndex < 0) continue;
            final int index = listIndex;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait() || param.args == null || param.args.length <= index
                            || !(param.args[index] instanceof List)) return;
                    List<?> before = safeCurrentPanelItems(param.thisObject);
                    param.setObjectExtra("qsgrid_store_setter_before", before);
                    logPanelListReplacement("PanelItemStoreImpl." + param.method.getName() + "/request",
                            before, (List<?>) param.args[index], param.thisObject);
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object before = param.getObjectExtra("qsgrid_store_setter_before");
                    if (!(before instanceof List) || param.getThrowable() != null) return;
                    logPanelListReplacement("PanelItemStoreImpl." + param.method.getName() + "/applied",
                            (List<?>) before, safeCurrentPanelItems(param.thisObject), param.thisObject);
                }
            });
            backingSetterCount++;
        }

        Class<?> editVm = XposedHelpers.findClass(EDIT_VM, loader);
        int editMethodCount = 0;
        for (String methodName : new String[]{"toggleEditMode", "updatePreviousPanelItemsWhenEdit"}) {
            for (Method method : editVm.getDeclaredMethods()) {
                if (!method.getName().equals(methodName) || method.getParameterTypes().length != 0) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isPortrait()) return;
                        Object panel = null;
                        try { panel = XposedHelpers.getObjectField(param.thisObject, "panelItemStore"); }
                        catch (Throwable ignored) { }
                        Object editState = "unreadable";
                        try {
                            Object flow = XposedHelpers.getObjectField(param.thisObject, "_editMode");
                            editState = XposedHelpers.callMethod(flow, "getValue");
                        } catch (Throwable ignored) { }
                        param.setObjectExtra("qsgrid_edit_lifecycle_panel", panel);
                        param.setObjectExtra("qsgrid_edit_lifecycle_before", safeCurrentPanelItems(panel));
                        Util.log("EDIT_LIFECYCLE: method=" + param.method.getName()
                                + " phase=before editMode=" + editState
                                + " store=" + (panel == null ? "null" : "@" + Integer.toHexString(System.identityHashCode(panel)))
                                + " items=" + describeDataSourceValue(param.getObjectExtra("qsgrid_edit_lifecycle_before"))
                                + " callerStack=" + callerStackFrames(6));
                    }
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object before = param.getObjectExtra("qsgrid_edit_lifecycle_before");
                        Object panel = param.getObjectExtra("qsgrid_edit_lifecycle_panel");
                        if (!(before instanceof List) || param.getThrowable() != null) return;
                        logPanelListReplacement("EditModeViewModelImpl." + param.method.getName(),
                                (List<?>) before, safeCurrentPanelItems(panel), panel);
                        logPanelListState(param.method.getName() + "/after", panel);
                    }
                });
                editMethodCount++;
            }
        }

        Class<?> source = XposedHelpers.findClass(Stock.QS + "data.datasource.PreferenceDataSourceImpl", loader);
        int dataSourceCount = 0;
        for (Method method : source.getDeclaredMethods()) {
            if (!"loadGridTiles".equals(method.getName()) && !"resetGridTiles".equals(method.getName())) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0) return;
                    boolean portraitRequest = false;
                    for (Object arg : param.args) if (isPortraitLoadRequest(arg)) portraitRequest = true;
                    if (!portraitRequest) return;
                    param.setObjectExtra("qsgrid_data_load_args", param.args.clone());
                    Util.log("PANEL_DATA_SOURCE: stage=before method=" + param.method.getName()
                            + " args=" + java.util.Arrays.toString(param.args)
                            + " callerStack=" + callerStackFrames(6));
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object args = param.getObjectExtra("qsgrid_data_load_args");
                    if (args == null) return;
                    Util.log("PANEL_DATA_SOURCE: stage=after method=" + param.method.getName()
                            + " args=" + java.util.Arrays.toString((Object[]) args)
                            + " result=" + describeDataSourceValue(param.getResult())
                            + " throwable=" + param.getThrowable()
                            + " callerStack=" + callerStackFrames(6));
                }
            });
            dataSourceCount++;
        }

        Class<?> postprocessor = XposedHelpers.findClass(TILE_LOAD_POSTPROCESSOR, loader);
        int postprocessorCount = 0;
        for (Method method : postprocessor.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"processPostLoad".equals(method.getName()) || p.length != 4
                    || !List.class.isAssignableFrom(p[0]) || !List.class.isAssignableFrom(p[1])
                    || p[2] != boolean.class) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 4
                            || !isPortraitLoadRequest(param.args[3])) return;
                    Object[] input = new Object[]{param.args[0], param.args[1], param.args[2], param.args[3]};
                    param.setObjectExtra("qsgrid_postprocess_inputs", input);
                    Util.log("PANEL_TILE_POSTPROCESS: stage=before screen=" + param.args[3]
                            + " includeDynamic=" + param.args[2]
                            + " primary=" + describeDataSourceValue(param.args[0])
                            + " secondary=" + describeDataSourceValue(param.args[1])
                            + " callerStack=" + callerStackFrames(6));
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object[] input = (Object[]) param.getObjectExtra("qsgrid_postprocess_inputs");
                    if (input == null) return;
                    Util.log("PANEL_TILE_POSTPROCESS: stage=after screen=" + input[3]
                            + " includeDynamic=" + input[2]
                            + " primaryBefore=" + describeDataSourceValue(input[0])
                            + " secondaryBefore=" + describeDataSourceValue(input[1])
                            + " output=" + describeDataSourceValue(param.getResult())
                            + " throwable=" + param.getThrowable()
                            + " callerStack=" + callerStackFrames(6));
                }
            });
            postprocessorCount++;
        }

        Class<?> defaults = XposedHelpers.findClass(
                Stock.QS + "data.datasource.DefaultModelSpecificQsTileProvider", loader);
        int defaultCount = 0;
        for (Method method : defaults.getDeclaredMethods()) {
            if (!"getDefaultTiles".equals(method.getName()) || method.getParameterTypes().length != 1) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || !isPortraitLoadRequest(param.args[0])) return;
                    Util.log("PANEL_DEFAULT_LAYOUT_SOURCE: screen=" + param.args[0]
                            + " defaults=" + describeDataSourceValue(param.getResult())
                            + " callerStack=" + callerStackFrames(6));
                }
            });
            defaultCount++;
        }
        Util.log("PANEL_LIST_DIAGNOSTICS: constructors=" + constructorCount
                + " backingSetters=" + backingSetterCount + " editLifecycle=" + editMethodCount
                + " dataSourceMethods=" + dataSourceCount + " tilePostprocessors=" + postprocessorCount
                + " defaultLayoutProviders=" + defaultCount);
    }

    private static void hookLoadEventCoordinator(ClassLoader loader) throws Exception {
        Class<?> coordinator = XposedHelpers.findClass(LOAD_EVENT_COORDINATOR, loader);
        Class<?> screenType = XposedHelpers.findClass(Stock.QS + "ui.panel.ScreenType", loader);
        Class<?> continuationImpl = XposedHelpers.findClass(
                "kotlin.coroutines.jvm.internal.ContinuationImpl", loader);
        ensureAdapter(loader);
        int count = 0;

        for (Method method : coordinator.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"loadTilesAsScreenType".equals(method.getName()) || p.length != 3
                    || p[1] != screenType || p[2] != continuationImpl
                    || method.getReturnType() != Object.class) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object previous = LOAD_EVENT_ITEMS.get();
                    param.setObjectExtra("tabqp_previous_load_items", previous);
                    LOAD_EVENT_ITEMS.remove();

                    try {
                        Object continuation = param.args == null || param.args.length < 3
                                ? null : param.args[2];
                        Object screen = param.args == null || param.args.length < 2
                                ? null : param.args[1];
                        // loadTilesAsScreenType is a suspend function. On invokeSuspend the
                        // compiler re-enters it with a null positional ScreenType and restores
                        // the original value from continuation.L$1. The stock width-4 filter
                        // runs only on this resumed path, so relying on args[1] misses its source.
                        boolean resumed = screen == null;
                        if (screen == null && continuation != null) {
                            screen = XposedHelpers.getObjectField(continuation, "L$1");
                        }
                        if (!isPortrait() || !"PORTRAIT".equals(String.valueOf(screen))) return;
                        if (continuation == null
                                || !continuation.getClass().getName().contains("$loadTilesAsScreenType$1")) return;

                        Object panel = XposedHelpers.getObjectField(param.thisObject, "panelItemStore");
                        if (panel == null || !PANEL_STORE.equals(panel.getClass().getName())) return;
                        selectedPanelStore = panel;
                        portraitPanelItemsFlow = XposedHelpers.getObjectField(panel, "_portraitPanelItems");
                        registerPanelItemListFlow(panel);
                        if (portraitPanelItemsFlow != null) {
                            hookGridSizeFlowWriters(portraitPanelItemsFlow.getClass());
                        }

                        Object result = XposedHelpers.getObjectField(continuation, "result");
                        if (result instanceof List) LOAD_EVENT_ITEMS.set((List<?>) result);
                        else if (result instanceof Collection) {
                            LOAD_EVENT_ITEMS.set(new ArrayList<>((Collection<?>) result));
                        }
                        if (LOAD_EVENT_ITEMS.get() != null) {
                            Util.log("PANEL_LOAD_EVENT_SOURCE: screen=PORTRAIT resumed=" + resumed
                                    + " screenSource=" + (resumed ? "continuation.L$1" : "args[1]")
                                    + " loadEvent=" + param.args[0]
                                    + " sourceCount=" + LOAD_EVENT_ITEMS.get().size()
                                    + " sourceItems=" + describePanelItems(LOAD_EVENT_ITEMS.get())
                                    + " store@" + Integer.toHexString(System.identityHashCode(panel))
                                    + " callerStack=" + callerStackFrames(5));
                        }
                    } catch (Throwable t) {
                        Util.log("LoadEventCoordinator source-list capture skipped: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object previous = param.getObjectExtra("tabqp_previous_load_items");
                    if (previous instanceof List) LOAD_EVENT_ITEMS.set((List<?>) previous);
                    else LOAD_EVENT_ITEMS.remove();
                }
            });
            count++;
        }
        if (count == 0) throw new NoSuchMethodException(
                "LoadEventCoordinatorImpl.loadTilesAsScreenType(LoadEvent,ScreenType,ContinuationImpl)");
        Util.log("portrait LoadEventCoordinator filter hook installed: " + count);
    }

    private static void replacePortraitLoadEventItems(
            XC_MethodHook.MethodHookParam param, int valueIndex) {
        List<?> source = LOAD_EVENT_ITEMS.get();
        if (source == null || !isPortraitPanelStoreScreen() || param.args == null
                || param.args.length <= valueIndex || !(param.args[valueIndex] instanceof List)) return;

        List<?> nativeFiltered = (List<?>) param.args[valueIndex];
        int selectedColumns = Prefs.portraitColumns();
        if (selectedColumns < GridColumns.MIN || selectedColumns > GridColumns.MAX) return;

        try {
            Set<Object> nativeKept = Collections.newSetFromMap(new IdentityHashMap<>());
            nativeKept.addAll(nativeFiltered);
            ArrayList<Object> selectedWidthItems = new ArrayList<>(source.size());
            List<String> restoredItems = new ArrayList<>();
            List<String> rejectedItems = new ArrayList<>();
            int nativeDropped = Math.max(0, source.size() - nativeFiltered.size());
            int restored = 0;

            // DEX-verified LoadEventCoordinatorImpl#loadTilesAsScreenType:312 does only
            // x + spanWidth <= 4 for PORTRAIT (8 for LANDSCAPE). Rebuild the selected
            // portrait list from the pre-filter source, retaining the exact QSPanelItem
            // objects and order whenever their right edge fits the selected width.
            // No adapter repack is needed: these positions are already the persisted,
            // collision-free GridTileData positions; normalizing here would replace the
            // Samsung wrapper/UUIDs unnecessarily.
            for (Object item : source) {
                long offset = XposedHelpers.getLongField(item, "spanOffset");
                int x = (int) (offset >> 32);
                int y = (int) offset;
                int width = XposedHelpers.getIntField(item, "spanWidth");
                int height = XposedHelpers.getIntField(item, "spanHeight");
                long right = (long) x + width;
                boolean withinSelected = x >= 0 && y >= 0 && width > 0 && height > 0
                        && right <= selectedColumns;
                if (withinSelected) {
                    selectedWidthItems.add(item);
                    if (!nativeKept.contains(item)) {
                        restored++;
                        restoredItems.add(describeTileForDiagnostic(item)
                                + " reason=NATIVE_PORTRAIT_WIDTH_4_REJECTED_RIGHT_EDGE_" + right
                                + "_WITHIN_SELECTED_WIDTH_" + selectedColumns);
                    }
                } else if (!nativeKept.contains(item)) {
                    rejectedItems.add(describeTileForDiagnostic(item)
                            + " reason=OUTSIDE_SELECTED_WIDTH_" + selectedColumns
                            + " x=" + x + " width=" + width + " right=" + right);
                }
            }

            param.args[valueIndex] = selectedWidthItems;
            param.setObjectExtra("tabqp_load_event_restore", new Object[]{
                    source.size(), nativeFiltered.size(), restored, selectedColumns, rejectedItems.size()
            });
            Util.log("LOAD_EVENT_FILTER_DECISION: caller=LoadEventCoordinatorImpl#loadTilesAsScreenType:312"
                    + " screen=PORTRAIT nativeGridWidth=" + GridColumns.MIN
                    + " effectiveGridWidth=" + selectedColumns
                    + " selectedCols=" + selectedColumns
                    + " sourceCount=" + source.size()
                    + " nativeOutputCount=" + nativeFiltered.size()
                    + " nativeDroppedCount=" + nativeDropped
                    + " restoredCount=" + restored
                    + " beyondSelectedCount=" + rejectedItems.size()
                    + " restoredItems=" + restoredItems
                    + " beyondSelectedItems=" + rejectedItems
                    + " nativeOutputItems=" + describePanelItems(nativeFiltered)
                    + " effectiveOutputItems=" + describePanelItems(selectedWidthItems)
                    + " callerStack=" + callerStackFrames(6));
            logPanelListReplacement("LoadEventCoordinator/override-stock-width-4",
                    nativeFiltered, selectedWidthItems, selectedPanelStore);
        } catch (Throwable t) {
            Util.log("LOAD_EVENT_FILTER_DECISION: restoration failed; native Samsung width-4 result retained: " + t);
        }
    }

    private static String findGridSizeWriterCaller() {
        return topCallerFrames(1);
    }

    

    private static boolean isGridStoreOwnedByPanel(Object gridStore, Object panelStore) {
        if (gridStore == null || panelStore == null
                || !GRID_STORE.equals(gridStore.getClass().getName())
                || !PANEL_STORE.equals(panelStore.getClass().getName())) {
            return false;
        }
        try {
            return XposedHelpers.getObjectField(gridStore, "panelItemStore") == panelStore;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isActivePortraitGridStore(Object gridStore) {
        if (!isPortrait() || gridStore == null || gridStore != liveGridStore
                || !GRID_STORE.equals(gridStore.getClass().getName())) {
            return false;
        }

        Object activePanel = selectedPanelStore;
        if (!isGridStoreOwnedByPanel(gridStore, activePanel)) return false;

        try {
            Object screenState = XposedHelpers.getObjectField(activePanel, "_currentScreenType");
            Object screen = XposedHelpers.callMethod(screenState, "getValue");
            return !"LANDSCAPE".equals(String.valueOf(screen));
        } catch (Throwable t) {
            if (!staleGridStoreLogged) {
                staleGridStoreLogged = true;
                Util.log("GridStore ownership validation failed closed: " + t);
            }
            return false;
        }
    }

    private static void hookGridStoreBounds(ClassLoader loader) throws Exception {
        requireIntSizeBox(loader);
        Class<?> gridStore = XposedHelpers.findClass(GRID_STORE, loader);
        Class<?> panelStore = XposedHelpers.findClass(PANEL_STORE, loader);
        Class<?> intRect = XposedHelpers.findClass("androidx.compose.ui.unit.IntRect", loader);

        // GridStoreImpl is created before the renderer's measured-size callback runs.
        // Samsung's LoadEventCoordinator can validate/drop portrait tiles during that gap.
        // Publish the selected width immediately after the native store constructor so its
        // first overlap/bounds pass cannot still use the stock four-column width.
        Constructor<?> gridStoreConstructor = gridStore.getDeclaredConstructor(panelStore);
        gridStoreConstructor.setAccessible(true);
        XposedBridge.hookMethod(gridStoreConstructor, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!isPortrait()) return;
                try {
                    Object panel = param.args[0];
                    if (!isGridStoreOwnedByPanel(param.thisObject, panel)) {
                        throw new IllegalStateException("GridStore constructor panel owner mismatch");
                    }
                    liveGridStore = param.thisObject;
                    selectedPanelStore = panel;
                    registerPanelItemListFlow(panel);
                    registerGridSizeFlow(param.thisObject);
                    syncGridStoreWidth(param.thisObject, Prefs.portraitColumns());
                    Object state = XposedHelpers.getObjectField(param.thisObject, "_currentGridSize");
                    Object size = XposedHelpers.callMethod(state, "getValue");
                    long packed = XposedHelpers.getLongField(size, "packedValue");
                    int actualColumns = (int) (packed >> 32);
                    int rows = (int) packed;
                    Util.log("GridStore constructor geometry ready before tile loading: "
                            + actualColumns + "x" + rows + " (selected="
                            + Prefs.portraitColumns() + ")");
                } catch (Throwable t) {
                    Util.log("early GridStore constructor width sync skipped: " + t);
                }
            }
        });
        Util.log("portrait early GridStore constructor hook installed");

        int count = 0;

        for (Method method : gridStore.getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (!"checkInBound".equals(method.getName())
                    || parameters.length < 1
                    || parameters[0] != intRect) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait() || !isGridStoreOwnedByPanel(param.thisObject, selectedPanelStore)) return;
                    enterGridTransaction(param);
                    liveGridStore = param.thisObject;
                    registerGridSizeFlow(param.thisObject);
                    if (!isActivePortraitGridStore(param.thisObject)) return;
                    try {
                        syncGridStoreWidth(param.thisObject, Prefs.portraitColumns());
                    } catch (Throwable t) {
                        Util.log("GridStore.checkInBound width sync skipped: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    leaveGridTransaction(param);
                }
            });
            count++;
        }

        if (count == 0) throw new NoSuchMethodException("GridStoreImpl.checkInBound(IntRect,...)");
        Util.log("portrait GridStore final bounds hooks installed: " + count);
    }

    private static void hookReorder(ClassLoader loader) throws Exception {
        requireIntSizeBox(loader);
        Class<?> reorder = XposedHelpers.findClass(REORDER_VM, loader);
        Class<?> reason = XposedHelpers.findClass(Stock.QS + "ui.panel.ReorderReason", loader);
        Class<?> rectTile = XposedHelpers.findClass(Stock.QS + "ui.base.reorder.RectTile", loader);
        Class<?> intRect = XposedHelpers.findClass("androidx.compose.ui.unit.IntRect", loader);

        int count = 0;
        for (Method method : reorder.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"reorderTiles".equals(method.getName())
                    || !Modifier.isStatic(method.getModifiers())
                    || p.length != 7
                    || p[0] != reason || p[1] != int.class || p[2] != int.class
                    || p[3] != List.class || p[4] != rectTile
                    || p[5] != intRect || p[6] != intRect
                    || !java.util.Map.class.isAssignableFrom(method.getReturnType())) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    enterGridTransaction(param);
                    int columns = Prefs.portraitColumns();
                    int rows = (Integer) param.args[2];
                    if (columns < GridColumns.MIN || columns > GridColumns.MAX
                            || rows < 1 || rows > 64) {
                        return;
                    }

                    param.args[1] = columns;
                    Object store = liveGridStore;
                    if (isActivePortraitGridStore(store)) {
                        try {
                            setGridStoreSize(store, columns, rows);
                        } catch (Throwable t) {
                            Util.log("native reorder GridStore sync skipped: " + t);
                        }
                    } else if (!staleGridStoreLogged) {
                        staleGridStoreLogged = true;
                        Util.log("native reorder skipped GridStore sync: captured store does not belong "
                                + "to the active portrait PanelItemStore");
                    }

                    if (!reorderLogged) {
                        reorderLogged = true;
                        Util.log("native reorder now receives " + columns
                                + " columns and preserves Samsung's measured row count " + rows);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    leaveGridTransaction(param);
                }
            });
            count++;
        }

        if (count == 0) throw new NoSuchMethodException("ReorderViewModelImpl.reorderTiles mapped signature");
        Util.log("portrait native reorder hooks installed: " + count);
    }

    private static void hookPanelStore(ClassLoader loader) throws Exception {
        Class<?> store = XposedHelpers.findClass(PANEL_STORE, loader);
        ensureAdapter(loader);

        XposedHelpers.findAndHookMethod(store, "updateQsPanelItems", List.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof List)) return;
                try {
                    List<?> before = new ArrayList<>(readCurrentPanelItems(param.thisObject));
                    List<?> incoming = (List<?>) param.args[0];
                    param.setObjectExtra("qsgrid_update_before", before);
                    logPanelListReplacement("updateQsPanelItems/request", before, incoming, param.thisObject);
                    logTileDropTransition("updateQsPanelItems", before, incoming);
                    if (param.thisObject == selectedPanelStore) {
                        registerPanelItemListFlow(param.thisObject);
                    }
                } catch (Throwable t) {
                    logOnce("update-panel-before",
                            "updateQsPanelItems previous backing-list read failed: " + t);
                }

                if (param.thisObject != selectedPanelStore || !isPortraitPanelStoreScreen()
                        || isGridDragging()) return;
                try {
                    loadMarkerIfNeeded();
                    int selected = Prefs.portraitColumns();
                    List<?> incoming = (List<?>) param.args[0];
                    boolean boxNeedsExpansion = needsQuickTileBoxExpansion(incoming, selected);
                    if (portraitEditing && !boxNeedsExpansion) return;
                    if (runtimeColumns == selected && !boxNeedsExpansion) return;

                    List<?> normalized = panelAdapter.normalize(
                            incoming, runtimeColumns, selected, true,
                            PortraitResizeHooks.readMultiSimSpanWidth(selected));
                    if (normalized != incoming) {
                        param.args[0] = normalized;
                        param.setObjectExtra("qsgrid_normalized_columns", selected);
                        Object oldBox = findQuickTileBoxWrapper(incoming);
                        Object newBox = findQuickTileBoxWrapper(normalized);
                        if (oldBox != null && newBox != null) {
                            int oldWidth = XposedHelpers.getIntField(oldBox, "spanWidth");
                            int newWidth = XposedHelpers.getIntField(newBox, "spanWidth");
                            if (newWidth > oldWidth) {
                                logOnce("qtb-widen-" + oldWidth + "-" + newWidth,
                                        "TILE_BOX: event=WIDENED innerCount="
                                                + quickTileBoxInnerCount(newBox)
                                                + " pos=" + quickTileBoxPosition(newBox)
                                                + " shifted=" + Math.max(0, countGeometryChanges(incoming, normalized) - 1)
                                                + " overlapping=[] caller=" + topCallerFrames(1));
                            }
                        }
                    }
                } catch (Throwable t) {
                    logOnce("selected-panel-normalize-failed",
                            "selected panel geometry normalization skipped: " + t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.getThrowable() != null) return;
                Object before = param.getObjectExtra("qsgrid_update_before");
                if (before instanceof List) {
                    try {
                        List<?> actual = readCurrentPanelItems(param.thisObject);
                        logPanelListReplacement("updateQsPanelItems/applied",
                                (List<?>) before, actual, param.thisObject);
                        logTileDropTransition("updateQsPanelItems", (List<?>) before, actual);
                        logQuickTileBoxGeometryMutation(
                                commitMutationSource("updateQsPanelItems"),
                                (List<?>) before, actual);
                        recordQuickTileBoxTransition((List<?>) before, actual);
                    } catch (Throwable t) {
                        logOnce("update-panel-after",
                                "updateQsPanelItems backing-list readback failed: " + t);
                    }
                }

                Object columns = param.getObjectExtra("qsgrid_normalized_columns");
                if (!(columns instanceof Integer)) return;
                try {
                    List<?> actual = readCurrentPanelItems(param.thisObject);
                    if (sameGeometry(actual, (List<?>) param.args[0])) {
                        runtimeColumns = (Integer) columns;
                    }
                } catch (Throwable t) {
                    logOnce("update-panel-normalized-readback",
                            "selected panel geometry verification skipped: " + t);
                }
            }
        });
        logOnce("panel-store-update-hook",
                "PanelItemStoreImpl.updateQsPanelItems unconditional shrink observer installed");
    }

    private static void hookMapNotNullPanelItems(ClassLoader loader) throws Exception {
        Class<?> store = XposedHelpers.findClass(PANEL_STORE, loader);
        Class<?> function1 = XposedHelpers.findClass("kotlin.jvm.functions.Function1", loader);
        int count = 0;
        for (Method method : store.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"mapNotNullQsPanelItems".equals(method.getName())
                    || p.length != 1 || !function1.isAssignableFrom(p[0])) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length != 1 || param.args[0] == null) return;
                    Object delegate = param.args[0];
                    InvocationHandler handler = (proxy, invoked, args) -> {
                        if ("toString".equals(invoked.getName())) return "QSGridMapNotNull(" + delegate + ")";
                        if ("hashCode".equals(invoked.getName())) return System.identityHashCode(proxy);
                        if ("equals".equals(invoked.getName())) return proxy == (args == null ? null : args[0]);
                        Object result;
                        try {
                            result = invoked.invoke(delegate, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                        if ("invoke".equals(invoked.getName()) && result == null
                                && args != null && args.length > 0) {
                            Object dropped = args[0];
                            String lambda = delegate.getClass().getName();
                            String detail = describeTileForDiagnostic(dropped);
                            logOnce("map-null-" + lambda + "-" + saveItemIdentity(dropped),
                                    "MAP_NULL: lambda=" + lambda + " dropped=" + detail
                                            + " caller=" + topCallerFrames(1));
                            if (isQuickTileBox(dropped) && quickTileBoxInnerCount(dropped) == 0) {
                                logOnce("qtb-map-null-" + saveItemIdentity(dropped),
                                        "TILE_BOX: event=HIDDEN_EMPTY innerCount=0 pos="
                                                + quickTileBoxPosition(dropped)
                                                + " shifted=0 overlapping=[] caller=" + topCallerFrames(1));
                            }
                        }
                        return result;
                    };
                    try {
                        param.args[0] = Proxy.newProxyInstance(
                                function1.getClassLoader(), new Class<?>[]{function1}, handler);
                    } catch (Throwable t) {
                        logOnce("map-not-null-proxy-failed",
                                "mapNotNullQsPanelItems Function1 proxy unavailable: " + t);
                    }
                }
            });
            count++;
        }
        if (count == 0) throw new NoSuchMethodException(
                "PanelItemStoreImpl.mapNotNullQsPanelItems(Function1)");
        logOnce("map-not-null-hook",
                "PanelItemStoreImpl.mapNotNullQsPanelItems(Function1) null mapper probe installed: " + count);
    }

    private static String quickTileBoxSpan(Object wrapper) {
        if (wrapper == null) return "unresolved";
        try {
            int width = XposedHelpers.getIntField(wrapper, "spanWidth");
            int height = XposedHelpers.getIntField(wrapper, "spanHeight");
            return width + "x" + height;
        } catch (Throwable t) {
            return "unresolved";
        }
    }

    private static boolean shouldLogQuickTileBoxVisibilityTransition(
            String identity, String state) {
        if (identity == null || state == null) return false;
        String previous = QUICK_TILE_BOX_VISIBILITY_STATES.put(identity, state);
        return !state.equals(previous);
    }

    private static void hookQuickTileBoxVisibility(ClassLoader loader) throws Exception {
        Class<?> boxClass = XposedHelpers.findClass(QUICK_TILE_BOX_ITEM, loader);
        Class<?> renderer = XposedHelpers.findClass(Stock.QS + "ui.tiles.QuickTileBoxKt", loader);
        int renderCount = 0;
        for (Method method : renderer.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"QuickTileBox".equals(method.getName()) || p.length != 5
                    || !boxClass.isAssignableFrom(p[2])) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (isPortrait()) ACTIVE_QUICK_TILE_BOX_MODEL.set(param.args[2]);
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    ACTIVE_QUICK_TILE_BOX_MODEL.remove();
                }
            });
            renderCount++;
        }
        if (renderCount == 0) throw new NoSuchMethodException("QuickTileBoxKt.QuickTileBox(scope,modifier,box,...)");

        int visibilityCount = 0;
        for (Method method : renderer.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"QuickTileBox$lambda$0".equals(method.getName())
                    || p.length != 1 || method.getReturnType() != boolean.class) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    Object model = ACTIVE_QUICK_TILE_BOX_MODEL.get();
                    int innerCount = model == null ? -1 : quickTileBoxInnerCount(model);
                    Object wrapper = findQuickTileBoxPanelWrapper(model);
                    String position = wrapper == null ? "unresolved" : quickTileBoxPosition(wrapper);
                    boolean nativeVisible = Boolean.TRUE.equals(param.getResult());
                    boolean visible = nativeVisible;
                    if (innerCount == 0) {
                        // Empty-box suppression is unconditional in portrait, including edit-mode transitions.
                        param.setResult(Boolean.FALSE);
                        visible = false;
                    }
                    String event = innerCount == 0 ? "HIDDEN_EMPTY"
                            : visible ? "SHOWN" : "HIDDEN";
                    String boxIdentity = wrapper == null
                            ? "model@" + Integer.toHexString(System.identityHashCode(model))
                            : saveItemIdentity(wrapper);
                    String size = quickTileBoxSpan(wrapper);
                    String state = event + "|inner=" + innerCount + "|native=" + nativeVisible
                            + "|visible=" + visible + "|pos=" + position + "|size=" + size;
                    if (shouldLogQuickTileBoxVisibilityTransition(boxIdentity, state)) {
                        List<String> overlaps = Collections.emptyList();
                        if (wrapper != null && selectedPanelStore != null) {
                            try {
                                overlaps = findQuickTileBoxOverlaps(readCurrentPanelItems(selectedPanelStore));
                            } catch (Throwable ignored) { }
                        }
                        Util.log("TILE_BOX: event=" + event + " id=" + boxIdentity
                                + " innerCount=" + innerCount
                                + " nativeResult=" + nativeVisible + " finalResult=" + visible
                                + " selectedEntryRetained=" + (wrapper != null)
                                + " pos=" + position + " size=" + size
                                + " shifted=0 overlapping=" + overlaps
                                + " callerStack=" + callerStackFrames(4));
                    }
                    if (visible && innerCount > 0) quickTileBoxEverSeen = true;
                }
            });
            visibilityCount++;
        }
        if (visibilityCount == 0) throw new NoSuchMethodException("QuickTileBoxKt.QuickTileBox$lambda$0(State)");
        logOnce("qtb-native-visibility-hook",
                "QuickTileBoxKt native visibility predicate now suppresses empty portrait boxes; "
                        + "position and overlap diagnostics use the selected QSPanelItem wrapper");
    }

    private static void hookCommitDataChangedScope(ClassLoader loader) throws Exception {
        Class<?> coroutine = XposedHelpers.findClass(SCENE_VM + "$commitDataChanged$1", loader);
        int count = 0;
        for (Method method : coroutine.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"invokeSuspend".equals(method.getName())
                    || p.length != 1 || p[0] != Object.class || method.getReturnType() != Object.class) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Integer old = COMMIT_DATA_CHANGED_DEPTH.get();
                    param.setObjectExtra("qsgrid_commit_depth", old);
                    COMMIT_DATA_CHANGED_DEPTH.set(old == null ? 1 : old + 1);
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.getThrowable() == null && !isCoroutineSuspended(param.getResult())) {
                        logPanelListState("commitDataChanged/completed", selectedPanelStore);
                        logEmptyQuickTileBoxRetention("commitDataChanged/completed",
                                safeCurrentPanelItems(selectedPanelStore));
                    }
                    Object old = param.getObjectExtra("qsgrid_commit_depth");
                    if (old instanceof Integer) {
                        if ((Integer) old == 0) COMMIT_DATA_CHANGED_DEPTH.remove();
                        else COMMIT_DATA_CHANGED_DEPTH.set((Integer) old);
                    } else {
                        COMMIT_DATA_CHANGED_DEPTH.remove();
                    }
                }
            });
            count++;
        }
        if (count == 0) throw new NoSuchMethodException(
                "QuickSettingSceneViewModel$commitDataChanged$1.invokeSuspend(Object)");
        logOnce("commit-data-scope-hook", "commitDataChanged coroutine ThreadLocal scope installed");
    }

    private static void hookEditMode(ClassLoader loader) throws Exception {
        Class<?> editVm = XposedHelpers.findClass(EDIT_VM, loader);
        XposedHelpers.findAndHookMethod(editVm, "setEditMode", boolean.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!isPortrait()) return;

                if (Boolean.TRUE.equals(param.args[0])) {
                    try {
                        Object store = XposedHelpers.getObjectField(param.thisObject, "panelItemStore");
                        if (store == null || !PANEL_STORE.equals(store.getClass().getName())) {
                            throw new IllegalStateException("EditModeViewModel panelItemStore has unexpected type");
                        }
                        List<?> before = readCurrentPanelItems(store);
                        selectedPanelStore = store;
                        registerPanelItemListFlow(store);
                        portraitEditing = true;
                        ensureAdapter(loader);
                        Util.log("EDIT_MODE_LIST: phase=before-setEditMode(true) store@"
                                + Integer.toHexString(System.identityHashCode(store))
                                + " items=" + describePanelItems(before)
                                + " callerStack=" + callerStackFrames(5));
                        normalizeBeforeEdit(store);
                        List<?> after = readCurrentPanelItems(store);
                        logPanelListReplacement("setEditMode(true)/normalized", before, after, store);
                        logEmptyQuickTileBoxRetention("setEditMode(true)", after);
                    } catch (Throwable t) {
                        portraitEditing = false;
                        Util.log("pre-edit selected panel normalization skipped: " + t);
                    }
                } else {
                    portraitEditing = false;
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (isPortrait() && param.args != null && param.args.length == 1) {
                    logPanelListState("setEditMode(" + param.args[0] + ")/after", selectedPanelStore);
                    if (Boolean.FALSE.equals(param.args[0])) portraitEditing = false;
                }
            }
        });
        Util.log("portrait native edit-mode lifecycle hook installed");
    }

    private static void normalizeBeforeEdit(Object store) throws Throwable {
        loadMarkerIfNeeded();
        int selected = Prefs.portraitColumns();
        List<?> current = readCurrentPanelItems(store);
        List<?> adjusted = panelAdapter.normalize(current, runtimeColumns, selected, true,
                PortraitResizeHooks.readMultiSimSpanWidth(selected));

        if (adjusted != current) {
            XposedHelpers.callMethod(store, "updateQsPanelItems", adjusted);
            List<?> applied = readCurrentPanelItems(store);
            if (!sameGeometry(applied, adjusted)) {
                throw new IllegalStateException("Samsung selected-item StateFlow rejected normalized geometry");
            }
        }

        runtimeColumns = selected;
        Util.log("native edit snapshot prepared with " + selected
                + " columns; Samsung remains editor owner");
    }

    private static void hookAddPlacementWidth(ClassLoader loader) throws Exception {
        Class<?> scene = XposedHelpers.findClass(SCENE_VM, loader);
        int sceneCount = 0;
        for (Method method : scene.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!method.getName().startsWith("canPlaceTopLeft") || p.length != 1
                    || !"com.android.systemui.samsung.quicksetting.domain.model.Spannable".equals(
                            p[0].getName())
                    || method.getReturnType() != long.class) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    captureSceneStores(param.thisObject, loader);
                    if (!isPortraitPanelScreen()) return;
                    Integer current = ADD_PLACEMENT_DEPTH.get();
                    int depth = current == null ? 0 : current;
                    param.setObjectExtra("tabqp_add_placement_depth", depth);
                    ADD_PLACEMENT_DEPTH.set(depth + 1);
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object previous = param.getObjectExtra("tabqp_add_placement_depth");
                    if (!(previous instanceof Integer)) return;
                    int depth = (Integer) previous;
                    if (depth <= 0) ADD_PLACEMENT_DEPTH.remove();
                    else ADD_PLACEMENT_DEPTH.set(depth);
                }
            });
            sceneCount++;
        }

        Class<?> packing = XposedHelpers.findClass(TILE_PACKING, loader);
        int packingCount = 0;
        for (Method method : packing.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"buildPreciseEmptySpaces$default".equals(method.getName())
                    || p.length != 2 || p[0] != int.class || p[1] != List.class
                    || method.getReturnType() != List.class) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Integer depth = ADD_PLACEMENT_DEPTH.get();
                    if (depth == null || depth <= 0 || !isPortraitPanelScreen()) return;
                    int selected = Prefs.portraitColumns();
                    if (selected < GridColumns.MIN || selected > GridColumns.MAX
                            || !(param.args[0] instanceof Integer)
                            || ((Integer) param.args[0]) == selected) return;
                    int stockColumns = (Integer) param.args[0];
                    param.args[0] = selected;
                    if (!addPlacementLogged) {
                        addPlacementLogged = true;
                        Util.log("native Add canPlaceTopLeft now packs empty spaces using "
                                + selected + " portrait columns (stock width=" + stockColumns + ")");
                    }
                }
            });
            packingCount++;
        }

        if (sceneCount == 0) throw new NoSuchMethodException(
                "QuickSettingSceneViewModel.canPlaceTopLeft(Spannable)");
        if (packingCount == 0) throw new NoSuchMethodException(
                "TilePackingKt.buildPreciseEmptySpaces$default(int,List)");
        Util.log("native Add placement width hooks installed: scene=" + sceneCount
                + ", TilePacking=" + packingCount + "; scoped to canPlaceTopLeft only");
    }

    private static void hookAddRemoveTransactions(ClassLoader loader) throws Exception {
        Class<?> vm = XposedHelpers.findClass(QUICK_PANEL_VM, loader);
        int addCount = 0;
        for (Method method : vm.getDeclaredMethods()) {
            if (!method.getName().startsWith("commitAddTile")) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortraitPanelScreen()) return;
                    enterGridTransaction(param);
                    try {
                        Object grid = XposedHelpers.getObjectField(param.thisObject, "gridStore");
                        Object panel = XposedHelpers.getObjectField(param.thisObject, "panelItemStore");
                        if (grid != null && panel != null
                                && PANEL_STORE.equals(panel.getClass().getName())
                                && isGridStoreOwnedByPanel(grid, panel)) {
                            liveGridStore = grid;
                            selectedPanelStore = panel;
                            portraitPanelItemsFlow = XposedHelpers.getObjectField(panel, "_portraitPanelItems");
                            registerPanelItemListFlow(panel);
                            registerGridSizeFlow(grid);
                            ensureAdapter(loader);
                            if (isActivePortraitGridStore(grid)) syncGridStoreWidth(grid, Prefs.portraitColumns());
                            if (!addLogged) {
                                addLogged = true;
                                Util.log("native commitAddTile receives selected portrait grid bounds");
                            }
                        }
                    } catch (Throwable t) {
                        Util.log("native Add transaction bounds sync skipped: " + t);
                    }
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    leaveGridTransaction(param);
                }
            });
            addCount++;
        }

        Class<?> scene = XposedHelpers.findClass(SCENE_VM, loader);
        int removeCount = 0;
        for (Method method : scene.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"deleteItem".equals(method.getName()) || p.length != 1
                    || p[0] != String.class || method.getReturnType() != boolean.class) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortrait()) return;
                    captureSceneStores(param.thisObject, loader);
                    if (!isPortraitPanelScreen()) return;
                    enterGridTransaction(param);
                    try {
                        Object id = param.args[0];
                        Object target = XposedHelpers.callMethod(selectedPanelStore, "getItem", id);
                        if (target != null) {
                            List<SaveItemSnapshot> snapshots = snapshotSaveItems(
                                    Collections.singletonList(target));
                            if (!snapshots.isEmpty()) {
                                param.setObjectExtra("tabqp_delete_target", snapshots.get(0).detail);
                                param.setObjectExtra("tabqp_delete_id", String.valueOf(id));
                            }
                        }
                        if (isActivePortraitGridStore(liveGridStore)) {
                            syncGridStoreWidth(liveGridStore, Prefs.portraitColumns());
                        }
                    } catch (Throwable t) {
                        Util.log("native deleteItem transaction bounds sync skipped: " + t);
                    }
                }
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getResult())) {
                        Object target = param.getObjectExtra("tabqp_delete_target");
                        Object id = param.getObjectExtra("tabqp_delete_id");
                        if (target instanceof String) {
                            Util.log("deleteItem accepted id=" + id + "; target=" + target
                                    + "; asynchronous removal is traced at PanelItemStoreImpl.updateQsPanelItems");
                        }
                    }
                    leaveGridTransaction(param);
                }
            });
            removeCount++;
        }

        if (addCount == 0) Util.log("QuickPanelViewModelImpl.commitAddTile* was not found");
        else Util.log("native Add transaction hooks installed: " + addCount);
        if (removeCount == 0) Util.log("QuickSettingSceneViewModel.deleteItem(String) was not found");
        else Util.log("native Remove transaction hook installed on deleteItem(String): " + removeCount);
    }

    private static void hookSceneTransactions(ClassLoader loader) throws Exception {
        Class<?> scene = XposedHelpers.findClass(SCENE_VM, loader);
        int count = 0;
        for (Method method : scene.getDeclaredMethods()) {
            String name = method.getName();
            if (!name.startsWith("commitDrop") && !"commitResizeTiles".equals(name)) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (isPortraitPanelScreen()) enterGridTransaction(param);
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    leaveGridTransaction(param);
                }
            });
            count++;
        }

        if (count == 0) {
            Util.log("QuickSettingSceneViewModel commitDrop/commitResize transaction methods not found");
        } else {
            Util.log("native drop/resize transaction markers installed: " + count);
        }
    }

    private static void enterGridTransaction(XC_MethodHook.MethodHookParam param) {
        Integer current = GRID_TRANSACTION_DEPTH.get();
        int depth = current == null ? 0 : current;
        param.setObjectExtra(TRANSACTION_DEPTH_EXTRA, depth);
        GRID_TRANSACTION_DEPTH.set(depth + 1);
    }

    private static void leaveGridTransaction(XC_MethodHook.MethodHookParam param) {
        Object previous = param.getObjectExtra(TRANSACTION_DEPTH_EXTRA);
        if (!(previous instanceof Integer)) return;
        int depth = (Integer) previous;
        if (depth <= 0) {
            GRID_TRANSACTION_DEPTH.remove();
        } else {
            GRID_TRANSACTION_DEPTH.set(depth);
        }
    }

    private static void hookDropContainment(ClassLoader loader) throws Exception {
        Class<?> geometry = XposedHelpers.findClass(GRID_GEOMETRY, loader);
        Class<?> rect = XposedHelpers.findClass("androidx.compose.ui.unit.IntRect", loader);
        Constructor<?> constructor = rect.getDeclaredConstructor(
                int.class, int.class, int.class, int.class);
        constructor.setAccessible(true);

        int count = 0;
        for (Method method : geometry.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"isContainedIn".equals(method.getName())
                    || method.getReturnType() != boolean.class
                    || p.length != 2 || p[0] != rect || p[1] != rect) {
                continue;
            }

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortraitPanelScreen() || !isNativeGridEditTransaction()) return;
                    int columns = Prefs.portraitColumns();
                    if (columns <= GridColumns.MIN) return;

                    try {
                        Object tile = param.args[0];
                        Object bounds = param.args[1];
                        int left = XposedHelpers.getIntField(bounds, "left");
                        int top = XposedHelpers.getIntField(bounds, "top");
                        int right = XposedHelpers.getIntField(bounds, "right");
                        int bottom = XposedHelpers.getIntField(bounds, "bottom");
                        int tileLeft = XposedHelpers.getIntField(tile, "left");
                        int tileTop = XposedHelpers.getIntField(tile, "top");
                        int tileRight = XposedHelpers.getIntField(tile, "right");
                        int tileBottom = XposedHelpers.getIntField(tile, "bottom");

                        if (left == 0 && top == 0 && right == GridColumns.MIN && bottom > 0
                                && tileLeft >= 0 && tileTop >= 0
                                && tileRight > GridColumns.MIN && tileRight <= columns
                                && tileBottom <= bottom) {
                            param.args[1] = constructor.newInstance(0, 0, columns, bottom);
                        }
                    } catch (Throwable t) {
                        logOnce("containment-expand-failed",
                                "narrow native Add/Drop/Resize containment adjustment skipped: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!Boolean.FALSE.equals(param.getResult()) || !isPortraitPanelScreen()) return;
                    try {
                        int columns = Prefs.portraitColumns();
                        Object target = param.args[0];
                        Object bounds = param.args[1];
                        int left = XposedHelpers.getIntField(bounds, "left");
                        int top = XposedHelpers.getIntField(bounds, "top");
                        int right = XposedHelpers.getIntField(bounds, "right");
                        int bottom = XposedHelpers.getIntField(bounds, "bottom");
                        int tileLeft = XposedHelpers.getIntField(target, "left");
                        int tileTop = XposedHelpers.getIntField(target, "top");
                        int tileRight = XposedHelpers.getIntField(target, "right");
                        int tileBottom = XposedHelpers.getIntField(target, "bottom");
                        if (tileLeft < 0 || tileTop < top || tileRight > columns
                                || tileBottom > bottom || tileRight <= tileLeft
                                || tileBottom <= tileTop) return;

                        String methodName = param.method.getDeclaringClass().getSimpleName()
                                + "." + param.method.getName();
                        String key = methodName + "-" + tileLeft + "," + tileTop + ","
                                + tileRight + "," + tileBottom + "-" + columns;
                        logOnce("bound-reject-" + key,
                                "BOUND_REJECT: method=" + methodName
                                        + " target=[" + tileLeft + "," + tileTop + ","
                                        + tileRight + "," + tileBottom + "]"
                                        + " bounds=[" + left + "," + top + "," + right + "," + bottom + "]"
                                        + " selectedCols=" + columns + " caller=" + topCallerFrames(1));
                    } catch (Throwable t) {
                        logOnce("bound-reject-read-failed",
                                "BOUND_REJECT rectangle inspection failed: " + t);
                    }
                }
            });
            count++;
        }

        if (count == 0) throw new NoSuchMethodException("GeometryKt.isContainedIn(IntRect,IntRect)");
        Util.log("native edit containment hooks installed: " + count);
    }

    private static boolean isNativeGridEditTransaction() {
        Integer depth = GRID_TRANSACTION_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static void syncGridStoreWidth(Object store, int columns) throws Throwable {
        if (store == null || columns < GridColumns.MIN || columns > GridColumns.MAX
                || !isGridStoreOwnedByPanel(store, selectedPanelStore)) return;

        Object state = XposedHelpers.getObjectField(store, "_currentGridSize");
        Object size = XposedHelpers.callMethod(state, "getValue");
        long packed = XposedHelpers.getLongField(size, "packedValue");
        int rows = (int) packed;
        if (rows < 1 || rows > 64) return;

        setGridStoreSize(store, columns, rows);
    }

    private static void setGridStoreSize(Object store, int columns, int rows) throws Throwable {
        if (store == null || columns < GridColumns.MIN || columns > GridColumns.MAX
                || rows < 1 || rows > 64) {
            return;
        }

        Object state = XposedHelpers.getObjectField(store, "_currentGridSize");
        Object oldSize = XposedHelpers.callMethod(state, "getValue");
        long oldPacked = XposedHelpers.getLongField(oldSize, "packedValue");
        long expected = pack(columns, rows);
        if (oldPacked == expected) return;

        Method boxing = intSizeBox;
        if (boxing == null) {
            throw new IllegalStateException("IntSize.box-impl(long) is not initialized");
        }
        Object replacement = boxing.invoke(null, expected);
        XposedHelpers.callMethod(state, "setValue", replacement);
        Object actual = XposedHelpers.callMethod(state, "getValue");
        if (actual == null || XposedHelpers.getLongField(actual, "packedValue") != expected) {
            throw new IllegalStateException("GridStore current size rejected " + columns + "x" + rows);
        }
    }

    private static void hookDurableSave(ClassLoader loader) throws Exception {
        Class<?> screenType = XposedHelpers.findClass(Stock.QS + "ui.panel.ScreenType", loader);
        Class<?> continuationImpl = XposedHelpers.findClass(
                "kotlin.coroutines.jvm.internal.ContinuationImpl", loader);
        Class<?> save = XposedHelpers.findClass(SAVE_COORDINATOR, loader);

        XposedHelpers.findAndHookMethod(save, "saveTiles", screenType, List.class,
                continuationImpl, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isPortrait() && param.args != null && param.args.length > 1
                                && "PORTRAIT".equals(String.valueOf(param.args[0]))) {
                            if (param.args[1] instanceof List) {
                                logEmptyQuickTileBoxRetention("saveTiles/before", (List<?>) param.args[1]);
                                logPanelListReplacement("saveTiles/input-vs-store",
                                        safeCurrentPanelItems(selectedPanelStore),
                                        (List<?>) param.args[1], selectedPanelStore);
                            }
                        }
                        if ("PORTRAIT".equals(String.valueOf(param.args[0]))) {
                            logPanelListState("saveTiles/input", selectedPanelStore);
                        }
                        queueSave(param.args[0], param.args[1]);
                    }
                });

        Class<?> continuation = XposedHelpers.findClass("kotlin.coroutines.Continuation", loader);
        Class<?> resultKt = XposedHelpers.findClass("kotlin.ResultKt", loader);
        throwOnFailure = resultKt.getDeclaredMethod("throwOnFailure", Object.class);
        throwOnFailure.setAccessible(true);

        Class<?> singleton = XposedHelpers.findClass(
                "kotlin.coroutines.intrinsics.CoroutineSingletons", loader);
        Field suspended = singleton.getDeclaredField("COROUTINE_SUSPENDED");
        suspended.setAccessible(true);
        coroutineSuspended = suspended.get(null);
        if (coroutineSuspended == null) {
            throw new IllegalStateException("Kotlin COROUTINE_SUSPENDED sentinel unavailable");
        }

        Class<?> emitter = XposedHelpers.findClass(DATA_STORE_EMITTER, loader);
        int count = 0;
        for (Method method : emitter.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"emit".equals(method.getName()) || p.length != 2
                    || p[0] != Object.class || !continuation.isAssignableFrom(p[1])
                    || method.getReturnType() != Object.class) {
                continue;
            }

            method.setAccessible(true);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object pair = param.args[0];
                        Object screen = XposedHelpers.callMethod(pair, "component1");
                        if (!"PORTRAIT".equals(String.valueOf(screen))) return;

                        Object persisted = XposedHelpers.callMethod(pair, "component2");
                        PendingSave pending = matchSave(persisted);
                        if (pending == null || param.args[1] == null) return;

                        Object delegate = param.args[1];
                        AtomicBoolean resumed = new AtomicBoolean(false);
                        InvocationHandler handler = (proxy, invoked, args) -> {
                            if ("equals".equals(invoked.getName())) return proxy == args[0];
                            if ("hashCode".equals(invoked.getName())) return System.identityHashCode(proxy);
                            if ("toString".equals(invoked.getName())) {
                                return "QSGridDataStoreContinuation(" + delegate + ")";
                            }

                            Object result;
                            try {
                                result = invoked.invoke(delegate, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }

                            if ("resumeWith".equals(invoked.getName())
                                    && args != null && args.length > 0
                                    && isSuccessfulResult(args[0])
                                    && resumed.compareAndSet(false, true)) {
                                finishSave(pending);
                            }
                            return result;
                        };

                        Object proxy = Proxy.newProxyInstance(
                                continuation.getClassLoader(),
                                new Class<?>[]{continuation},
                                handler);
                        param.args[1] = proxy;
                        param.setObjectExtra(SAVE_EXTRA, pending);
                    } catch (Throwable t) {
                        Util.log("DataStore completion acknowledgement hook skipped: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.getThrowable() != null) return;
                    Object value = param.getObjectExtra(SAVE_EXTRA);
                    if (!(value instanceof PendingSave)) return;

                    // A non-suspending emit has completed when it returns. Suspended emits
                    // complete only through the wrapped Continuation.resumeWith callback.
                    if (param.getResult() != coroutineSuspended) {
                        finishSave((PendingSave) value);
                    }
                }
            });
            count++;
        }

        if (count == 0) {
            throw new NoSuchMethodException("PreferenceDataSourceImpl DataStore emit(Object,Continuation)");
        }
        Util.log("portrait save marker waits for matching DataStore completion");
    }

    private static void queueSave(Object screen, Object items) {
        if (!isPortrait() || !"PORTRAIT".equals(String.valueOf(screen)) || !(items instanceof List)) {
            return;
        }

        List<?> saveItems = (List<?>) items;
        reportCommitDataChangedSaveMismatch(saveItems);

        int columns = Prefs.portraitColumns();
        loadMarkerIfNeeded();
        if (runtimeColumns != columns) {
            Util.log("portrait save marker not queued: runtime geometry does not match selected width");
            return;
        }

        String signature = geometrySignature(saveItems, false);
        if (signature == null) {
            Util.log("portrait save marker not queued: selected panel geometry could not be read");
            return;
        }

        synchronized (SAVE_LOCK) {
            long now = SystemClock.elapsedRealtime();
            Iterator<PendingSave> iterator = PENDING_SAVES.iterator();
            while (iterator.hasNext()) {
                if (now - iterator.next().createdAt > SAVE_TTL_MS) iterator.remove();
            }

            PENDING_SAVES.add(new PendingSave(++saveSequence, signature, columns, now));
            while (PENDING_SAVES.size() > MAX_PENDING_SAVES) PENDING_SAVES.remove(0);
        }
    }

    private static void reportCommitDataChangedSaveMismatch(List<?> saveItems) {
        if (!isCommitDataChangedCall() || saveItems == null) return;
        Object panelStore = selectedPanelStore;
        if (panelStore == null || !PANEL_STORE.equals(panelStore.getClass().getName())) return;
        try {
            List<?> currentPanel = readCurrentPanelItems(panelStore);
            List<Object> expectedPersisted = new ArrayList<>(currentPanel.size());
            // DEX-verified Samsung filtering: Multi-SIM and QuickControlBar only.
            // QuickTileBox is persisted as GridTileData and must remain in this comparison.
            for (Object item : currentPanel) {
                if (!isFilteredByCommitDataChanged(item)) expectedPersisted.add(item);
            }

            List<SaveItemSnapshot> expected = snapshotPersistedIdentityItems(expectedPersisted);
            List<SaveItemSnapshot> saved = snapshotPersistedIdentityItems(saveItems);
            List<SaveItemSnapshot> missing = findRemovedSnapshotList(expected, saved);
            if (missing.isEmpty()) return;

            List<String> details = new ArrayList<>(missing.size());
            List<String> beforeDetails = new ArrayList<>(expected.size());
            List<String> savedDetails = new ArrayList<>(saved.size());
            for (SaveItemSnapshot item : missing) details.add(item.detail);
            for (SaveItemSnapshot item : expected) beforeDetails.add(shortTileDetail(item));
            for (SaveItemSnapshot item : saved) savedDetails.add(shortTileDetail(item));

            String key = "saveTiles-drop-" + expected.size() + "-" + saved.size()
                    + "-" + details + "-" + savedDetails;
            logOnce(key, "TILE_DROP: source=saveTiles " + expected.size()
                    + "->" + saved.size() + " removed=" + details
                    + " beforeItems=" + beforeDetails
                    + " savedItems=" + savedDetails
                    + " caller=" + topCallerFrames(1));
        } catch (Throwable t) {
            Util.log("commitDataChanged pre-save list comparison skipped: " + t);
        }
    }

    private static List<SaveItemSnapshot> snapshotPersistedIdentityItems(List<?> items) {
        List<SaveItemSnapshot> base = snapshotSaveItems(items);
        List<SaveItemSnapshot> result = new ArrayList<>(base.size());
        for (int i = 0; i < base.size(); i++) {
            SaveItemSnapshot snapshot = base.get(i);
            String identity = persistedIdentity(items.get(i));
            result.add(new SaveItemSnapshot(identity,
                    snapshot.detail + ", persistKey=" + identity,
                    snapshot.isQuickTileBox, snapshot.x, snapshot.y,
                    snapshot.width, snapshot.height));
        }
        return result;
    }

    private static String persistedIdentity(Object item) {
        if (item == null) return "<null>";
        try {
            if (GRID_TILE_DATA.equals(item.getClass().getName())) {
                return String.valueOf(XposedHelpers.getObjectField(item, "type"))
                        + "|" + String.valueOf(XposedHelpers.getObjectField(item, "spec"));
            }
        } catch (Throwable ignored) { }

        Object tile = item;
        try {
            Object wrapped = XposedHelpers.getObjectField(item, "gridTileItem");
            if (wrapped != null) tile = wrapped;
        } catch (Throwable ignored) { }

        String type = null;
        try {
            Object value = XposedHelpers.callMethod(tile, "getType");
            if (value instanceof String) type = (String) value;
        } catch (Throwable ignored) { }
        if (type == null || type.isEmpty()) type = tile.getClass().getSimpleName();

        String spec = readStringField(tile, "spec");
        if (spec == null) {
            try {
                Object child = XposedHelpers.getObjectField(tile, "tile");
                spec = child == null ? null : readStringField(child, "spec");
            } catch (Throwable ignored) { }
        }
        if (spec == null) spec = "";
        return type + "|" + spec;
    }

    private static String readStringField(Object object, String name) {
        if (object == null) return null;
        try {
            Object value = XposedHelpers.getObjectField(object, name);
            return value instanceof String ? (String) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    

    private static boolean isCommitDataChangedCall() {
        Integer depth = COMMIT_DATA_CHANGED_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static boolean isFilteredByCommitDataChanged(Object item) {
        if (item == null) return false;
        try {
            Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
            if (tile == null) return false;
            String className = tile.getClass().getName();
            String simple = tile.getClass().getSimpleName();
            return MULTI_SIM_PANEL_ITEM.equals(className)
                    || "QuickControlBar".equals(simple)
                    || className.endsWith(".QuickControlBar");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void logTileDropTransition(String source, List<?> before, List<?> after) {
        if (before == null || after == null) return;
        List<?> beforeRealTiles = withoutEmptyQuickTileBoxes(before);
        List<?> afterRealTiles = withoutEmptyQuickTileBoxes(after);
        if (afterRealTiles.size() >= beforeRealTiles.size()) return;

        List<SaveItemSnapshot> previous = snapshotSaveItems(beforeRealTiles);
        List<SaveItemSnapshot> current = snapshotSaveItems(afterRealTiles);
        List<SaveItemSnapshot> removed = findRemovedSnapshotList(previous, current);
        List<String> removedDetails = new ArrayList<>(removed.size());
        List<String> beforeDetails = new ArrayList<>(previous.size());
        List<String> afterDetails = new ArrayList<>(current.size());
        for (SaveItemSnapshot item : removed) removedDetails.add(shortTileDetail(item));
        for (SaveItemSnapshot item : previous) beforeDetails.add(shortTileDetail(item));
        for (SaveItemSnapshot item : current) afterDetails.add(shortTileDetail(item));

        String key = "tile-shrink-" + source + "-" + before.size() + "-" + after.size()
                + "-" + removedDetails + "-" + afterDetails;
        logOnce(key, "TILE_DROP: source=" + source + " " + before.size() + "->" + after.size()
                + " removed=" + removedDetails
                + " beforeItems=" + beforeDetails
                + " afterItems=" + afterDetails
                + " caller=" + topCallerFrames(1));
    }

    

    private static SaveItemSnapshot findQuickTileBoxSnapshot(List<SaveItemSnapshot> values) {
        for (SaveItemSnapshot value : values) if (value.isQuickTileBox) return value;
        return null;
    }

    private static boolean anyProtectedSnapshot(List<SaveItemSnapshot> values) {
        for (SaveItemSnapshot value : values) if (isProtectedSnapshot(value)) return true;
        return false;
    }

    private static boolean isProtectedSnapshot(SaveItemSnapshot item) {
        return item != null && (item.isQuickTileBox || item.x >= GridColumns.MIN || item.width > GridColumns.MIN);
    }

    private static String shortTileDetail(SaveItemSnapshot item) {
        int split = item.key.indexOf('|');
        String className = split < 0 ? item.key : item.key.substring(0, split);
        String id = split < 0 ? "<unresolved>" : item.key.substring(split + 1);
        int dot = className.lastIndexOf('.');
        String simple = dot < 0 ? className : className.substring(dot + 1);
        return simple + ":" + id + "@" + item.x + "," + item.y + ":"
                + item.width + "x" + item.height;
    }

    private static List<SaveItemSnapshot> findRemovedSnapshotList(
            List<SaveItemSnapshot> previous, List<SaveItemSnapshot> current) {
        Map<String, Integer> counts = new HashMap<>();
        for (SaveItemSnapshot item : current) {
            Integer count = counts.get(item.key);
            counts.put(item.key, count == null ? 1 : count + 1);
        }
        List<SaveItemSnapshot> removed = new ArrayList<>();
        for (SaveItemSnapshot item : previous) {
            Integer count = counts.get(item.key);
            if (count == null || count == 0) removed.add(item);
            else counts.put(item.key, count - 1);
        }
        return removed;
    }

    private static String dropCallerStack() { return topCallerFrames(1); }

    
    private static List<SaveItemSnapshot> snapshotSaveItems(List<?> items) {
        List<SaveItemSnapshot> snapshots = new ArrayList<>(items.size());
        for (Object item : items) {
            if (item == null) {
                snapshots.add(new SaveItemSnapshot("<null>", "<null item>", false, -1, -1, -1, -1));
                continue;
            }
            Object tile = item;
            try {
                Object wrapped = XposedHelpers.getObjectField(item, "gridTileItem");
                if (wrapped != null) tile = wrapped;
            } catch (Throwable ignored) {
                // Some Samsung wrapper shapes expose the tile through another representation.
            }

            String className = tile.getClass().getName();
            String id = saveItemIdentity(tile);
            int x = -1;
            int y = -1;
            int width = -1;
            int height = -1;
            try {
                if (GRID_TILE_DATA.equals(item.getClass().getName())) {
                    x = XposedHelpers.getIntField(item, "spanX");
                    y = XposedHelpers.getIntField(item, "spanY");
                    width = XposedHelpers.getIntField(item, "spanWidth");
                    height = XposedHelpers.getIntField(item, "spanHeight");
                } else {
                    long offset = XposedHelpers.getLongField(item, "spanOffset");
                    x = (int) (offset >> 32);
                    y = (int) offset;
                    width = XposedHelpers.getIntField(item, "spanWidth");
                    height = XposedHelpers.getIntField(item, "spanHeight");
                }
            } catch (Throwable ignored) {
                // Retain the identity even when geometry cannot be read.
            }
            boolean quickTileBox = "QuickTileBox".equals(tile.getClass().getSimpleName());
            String detail = "class=" + className + ", id/spec=" + id
                    + ", x=" + x + ", y=" + y + ", width=" + width + ", height=" + height;
            snapshots.add(new SaveItemSnapshot(className + "|" + id, detail,
                    quickTileBox, x, y, width, height));
        }
        return snapshots;
    }

    private static String saveItemIdentity(Object tile) {
        try {
            Object key = XposedHelpers.callMethod(tile, "getUniqueKey");
            if (key != null && !String.valueOf(key).isEmpty()) return String.valueOf(key);
        } catch (Throwable ignored) {
            // Try stable fields below.
        }
        for (String field : new String[]{"spec", "tileSpec", "id", "uniqueKey"}) {
            try {
                Object value = XposedHelpers.getObjectField(tile, field);
                if (value != null && !String.valueOf(value).isEmpty()) return String.valueOf(value);
            } catch (Throwable ignored) {
                // Continue to the next known identity field.
            }
        }
        // Runtime identity is the last resort when Samsung exposes no stable unique key.
        // List-to-list snapshots retain the same tile instance across reorder/position changes.
        return "obj@" + Integer.toHexString(System.identityHashCode(tile));
    }

    private static String saveCallerStack() { return topCallerFrames(1); }

    
    private static PendingSave matchSave(Object persistedItems) {
        if (!(persistedItems instanceof List)) return null;

        synchronized (SAVE_LOCK) {
            long now = SystemClock.elapsedRealtime();
            Iterator<PendingSave> iterator = PENDING_SAVES.iterator();
            while (iterator.hasNext()) {
                if (now - iterator.next().createdAt > SAVE_TTL_MS) iterator.remove();
            }

            String persistedSignature = geometrySignature((List<?>) persistedItems, true);
            if (persistedSignature == null) return null;

            for (int i = PENDING_SAVES.size() - 1; i >= 0; i--) {
                PendingSave pending = PENDING_SAVES.get(i);
                if (!pending.completed && pending.columns == Prefs.portraitColumns()
                        && pending.signature.equals(persistedSignature)) {
                    return pending;
                }
            }
        }
        return null;
    }

    private static boolean isNonPersistedDynamicItem(Object item) {
        try {
            Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
            if (tile == null) return false;
            String name = tile.getClass().getName();
            return MULTI_SIM_PANEL_ITEM.equals(name);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String geometrySignature(List<?> items, boolean persisted) {
        if (items == null) return null;

        StringBuilder out = new StringBuilder(items.size() * 24);
        try {
            for (Object item : items) {
                if (item == null) return null;
                // Multi-SIM is a dynamic panel item, not a GridTileData record in Samsung's
                // portrait DataStore list. Excluding it here keeps live and persisted geometry
                // signatures comparable without weakening checks for ordinary tiles/QuickTileBox.
                if (!persisted && isNonPersistedDynamicItem(item)) continue;

                int x;
                int y;
                if (persisted) {
                    if (!GRID_TILE_DATA.equals(item.getClass().getName())) return null;
                    x = XposedHelpers.getIntField(item, "spanX");
                    y = XposedHelpers.getIntField(item, "spanY");
                } else {
                    long offset = XposedHelpers.getLongField(item, "spanOffset");
                    x = (int) (offset >> 32);
                    y = (int) offset;
                }

                int width = XposedHelpers.getIntField(item, "spanWidth");
                int height = XposedHelpers.getIntField(item, "spanHeight");
                out.append(x).append(',').append(y).append(',')
                        .append(width).append(',').append(height).append(';');
            }
            return out.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isSuccessfulResult(Object result) {
        Method method = throwOnFailure;
        if (method == null) return false;
        try {
            method.invoke(null, result);
            return true;
        } catch (InvocationTargetException e) {
            return false;
        } catch (Throwable t) {
            Util.log("DataStore continuation result check failed: " + t);
            return false;
        }
    }

    private static void finishSave(PendingSave pending) {
        synchronized (SAVE_LOCK) {
            if (pending == null || pending.completed || !PENDING_SAVES.contains(pending)) return;
            if (!writeMarker(pending.columns)) return;

            pending.completed = true;
            runtimeColumns = pending.columns;
            Iterator<PendingSave> iterator = PENDING_SAVES.iterator();
            while (iterator.hasNext()) {
                if (iterator.next().sequence <= pending.sequence) iterator.remove();
            }
            Util.log("portrait source-width marker advanced to " + pending.columns
                    + " only after Samsung DataStore success");
        }
    }

    private static void ensureAdapter(ClassLoader loader) throws Exception {
        if (panelAdapter != null) return;
        synchronized (PortraitQuickSettingsHooks.class) {
            if (panelAdapter == null) {
                Class<?> item = XposedHelpers.findClass(
                        Stock.QS + "domain.model.QSPanelItem", loader);
                panelAdapter = new QSPanelItemAdapter(item);
                loadMarkerIfNeeded();
            }
        }
    }

    private static void loadMarkerIfNeeded() {
        if (markerLoaded) return;
        synchronized (PortraitQuickSettingsHooks.class) {
            if (markerLoaded) return;
            if (AndroidAppHelper.currentApplication() == null) return;
            runtimeColumns = readMarker();
            markerLoaded = true;
        }
    }

    private static int readMarker() {
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return GridColumns.DEFAULT;

            File file = new File(app.getFilesDir(), MARKER_FILE);
            if (!file.isFile() || file.length() > 16) return GridColumns.DEFAULT;

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                return GridColumns.clamp(Integer.parseInt(line == null ? "4" : line.trim()));
            }
        } catch (Throwable ignored) {
            return GridColumns.DEFAULT;
        }
    }

    private static boolean writeMarker(int columns) {
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return false;

            File file = new File(app.getFilesDir(), MARKER_FILE);
            File temp = new File(app.getFilesDir(), MARKER_FILE + ".tmp");
            try (FileOutputStream stream = new FileOutputStream(temp, false)) {
                stream.write(String.valueOf(GridColumns.clamp(columns)).getBytes(StandardCharsets.UTF_8));
                stream.getFD().sync();
            }
            if (!temp.renameTo(file)) {
                temp.delete();
                return false;
            }
            return true;
        } catch (Throwable t) {
            Util.log("portrait source-width marker write failed: " + t);
            return false;
        }
    }

    static List<?> readCurrentPanelItems(Object panelStore) throws Throwable {
        if (panelStore == null) throw new IllegalArgumentException("PanelItemStoreImpl is null");

        Object outerFlow = XposedHelpers.getObjectField(panelStore, "_qsPanelItems");
        Object outerValue = outerFlow == null ? null : XposedHelpers.callMethod(outerFlow, "getValue");
        List<?> items = readListFromFlowValue(outerValue);
        if (items != null) return items;

        Object readOnlyFlow = null;
        Object readOnlyDelegate = null;
        Object readOnlyValue = null;
        try {
            readOnlyFlow = XposedHelpers.getObjectField(panelStore, "qsPanelItems");
            try { readOnlyDelegate = XposedHelpers.getObjectField(readOnlyFlow, "$$delegate_0"); }
            catch (Throwable ignored) { }
            items = readListFromFlowValue(readOnlyDelegate);
            if (items != null) return items;
            items = readListFromFlowValue(readOnlyFlow);
            if (items != null) return items;
            if (readOnlyDelegate != null && isPanelStateFlow(readOnlyDelegate)) {
                readOnlyValue = XposedHelpers.callMethod(readOnlyDelegate, "getValue");
            }
        } catch (Throwable ignored) { }

        Object innerValue = null;
        if (isPanelStateFlow(outerValue)) {
            try { innerValue = XposedHelpers.callMethod(outerValue, "getValue"); }
            catch (Throwable ignored) { }
        }
        throw new IllegalStateException("PanelItemStoreImpl selected panel list is not ready"
                + "; _qsPanelItems=" + describePanelFlowValue(outerFlow)
                + "; outerValue=" + describePanelFlowValue(outerValue)
                + "; innerValue=" + describePanelFlowValue(innerValue)
                + "; qsPanelItems=" + describePanelFlowValue(readOnlyFlow)
                + "; qsPanelItems.delegate=" + describePanelFlowValue(readOnlyDelegate)
                + "; qsPanelItems.value=" + describePanelFlowValue(readOnlyValue));
    }

    

    private static boolean sameGeometry(List<?> actual, List<?> expected) {
        if (actual == null || expected == null || actual.size() != expected.size()) return false;
        try {
            for (int i = 0; i < actual.size(); i++) {
                Object a = actual.get(i);
                Object e = expected.get(i);
                if (a == null || e == null) {
                    if (a != e) return false;
                    continue;
                }
                if (XposedHelpers.getIntField(a, "spanWidth")
                        != XposedHelpers.getIntField(e, "spanWidth")
                        || XposedHelpers.getIntField(a, "spanHeight")
                        != XposedHelpers.getIntField(e, "spanHeight")
                        || XposedHelpers.getLongField(a, "spanOffset")
                        != XposedHelpers.getLongField(e, "spanOffset")
                        || XposedHelpers.getObjectField(a, "gridTileItem")
                        != XposedHelpers.getObjectField(e, "gridTileItem")) {
                    return false;
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isPortrait() {
        try {
            Context app = AndroidAppHelper.currentApplication();
            return app != null && app.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_PORTRAIT;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isPortraitPanelScreen() {
        if (!isPortrait()) return false;
        return isActivePortraitGridStore(liveGridStore);
    }

    private static boolean isPortraitPanelStoreScreen() {
        if (!isPortrait()) return false;
        Object panel = selectedPanelStore;
        if (panel == null || !PANEL_STORE.equals(panel.getClass().getName())) return false;
        try {
            Object state = XposedHelpers.getObjectField(panel, "_currentScreenType");
            Object screen = XposedHelpers.callMethod(state, "getValue");
            return !"LANDSCAPE".equals(String.valueOf(screen));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isGridRendererScopeActive() {
        Integer depth = GRID_RENDER_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static boolean isAvailableGridRendererScopeActive() {
        Integer depth = AVAILABLE_GRID_RENDER_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static void enterGridRendererScope(
            XC_MethodHook.MethodHookParam param, boolean available) {
        Integer current = GRID_RENDER_DEPTH.get();
        int depth = current == null ? 0 : current;
        param.setObjectExtra("tabqp_grid_render_depth", depth);
        GRID_RENDER_DEPTH.set(depth + 1);
        if (available) {
            Integer previous = AVAILABLE_GRID_RENDER_DEPTH.get();
            int availableDepth = previous == null ? 0 : previous;
            param.setObjectExtra("tabqp_available_render_depth", availableDepth);
            AVAILABLE_GRID_RENDER_DEPTH.set(availableDepth + 1);
        }
    }

    private static void leaveGridRendererScope(
            XC_MethodHook.MethodHookParam param, boolean available) {
        Object previous = param.getObjectExtra("tabqp_grid_render_depth");
        if (previous instanceof Integer) {
            int depth = (Integer) previous;
            if (depth <= 0) GRID_RENDER_DEPTH.remove();
            else GRID_RENDER_DEPTH.set(depth);
        }
        if (available) {
            Object previousAvailable = param.getObjectExtra("tabqp_available_render_depth");
            if (previousAvailable instanceof Integer) {
                int depth = (Integer) previousAvailable;
                if (depth <= 0) AVAILABLE_GRID_RENDER_DEPTH.remove();
                else AVAILABLE_GRID_RENDER_DEPTH.set(depth);
            }
        }
    }

    

    static void logOnce(String key, String message) {
        if (key != null && LOG_ONCE.add(key)) Util.log(message);
    }

    static void maybeLogBuildInfo() {
        if (buildInfoLogged || AndroidAppHelper.currentApplication() == null) return;
        synchronized (PortraitQuickSettingsHooks.class) {
            if (buildInfoLogged || AndroidAppHelper.currentApplication() == null) return;
            int selected = Prefs.portraitColumns();
            String multiSim = PortraitResizeHooks.multiSimSpanDiagnostic(selected);
            List<String> failed = new ArrayList<>(HOOKS_FAILED);
            Collections.sort(failed);
            logOnce("build-info", "BuildInfo: version=" + BuildConfig.VERSION_NAME
                    + "(" + BuildConfig.VERSION_CODE + ") sha=" + BuildConfig.GIT_SHA
                    + " selectedCols=" + selected + " diskCols=" + Prefs.diskColumnsLabel()
                    + " multiSimSpan=" + multiSim + " hooksOk=" + HOOKS_OK.get()
                    + " hooksFailed=" + failed);
            buildInfoLogged = true;
        }
    }

    private static void logAvailableTilesSnapshot(
            List<?> items, int rendererColumnsBefore, int rendererColumnsEffective) {
        int maxXPlusWidth = 0;
        int sentinelCount = 0;
        int quickTileBoxCount = 0;
        List<String> quickTileBoxIds = new ArrayList<>();
        List<String> sample = new ArrayList<>();
        for (Object item : items) {
            if (isQuickTileBox(item)) {
                quickTileBoxCount++;
                Object tile = item;
                try {
                    Object wrapped = XposedHelpers.getObjectField(item, "gridTileItem");
                    if (wrapped != null) tile = wrapped;
                } catch (Throwable ignored) { }
                String id = persistedIdentity(item);
                if (id == null || id.isEmpty() || id.startsWith("<")) id = saveItemIdentity(tile);
                quickTileBoxIds.add(id);
            }
            try {
                int x;
                int y;
                int width;
                int height;
                try {
                    long offset = XposedHelpers.getLongField(item, "spanOffset");
                    x = (int) (offset >> 32);
                    y = (int) offset;
                } catch (Throwable missingOffset) {
                    x = XposedHelpers.getIntField(item, "spanX");
                    y = XposedHelpers.getIntField(item, "spanY");
                }
                width = XposedHelpers.getIntField(item, "spanWidth");
                height = XposedHelpers.getIntField(item, "spanHeight");
                if (sample.size() < 8) sample.add("(" + x + "," + y + "," + width + "," + height + ")");
                if (x < 0 || y < 0) {
                    // Samsung uses (-1,-1) for unplaced available items. Preserve them as-is.
                    sentinelCount++;
                    continue;
                }
                maxXPlusWidth = Math.max(maxXPlusWidth, x + width);
            } catch (Throwable ignored) {
                if (sample.size() < 8) sample.add("(?,?,?,?)");
            }
        }
        logOnce("available-snapshot-" + items.size() + "-" + rendererColumnsEffective,
                "AVAIL_SNAP: source=AvailableGridTilesKt.TileContent"
                        + " rendererColsBefore=" + rendererColumnsBefore
                        + " rendererColsEffective=" + rendererColumnsEffective
                        + " itemCount=" + items.size() + " sentinelCount=" + sentinelCount
                        + " QuickTileBoxCount=" + quickTileBoxCount
                        + " QuickTileBoxIds=" + quickTileBoxIds
                        + " sample=" + sample + " maxX+W(valid only)=" + maxXPlusWidth);
    }

    private static String topCallerFrames(int maximum) {
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            String className = frame.getClassName();
            String methodName = frame.getMethodName();
            String simpleName = className.substring(className.lastIndexOf('.') + 1);
            if (className.equals(Thread.class.getName())
                    || className.equals("dalvik.system.VMStack")
                    || className.startsWith(PortraitQuickSettingsHooks.class.getName())
                    || className.startsWith("de.robv.android.xposed.")
                    || className.startsWith("org.lsposed.")
                    || className.startsWith("io.github.libxposed.")
                    || className.contains("XposedBridge")
                    || className.contains("Vector")
                    || className.startsWith("java.lang.reflect.")
                    || className.startsWith("jdk.internal.reflect.")
                    || className.contains("$Proxy")
                    || !className.startsWith("com.android.systemui.")
                    || (simpleName.length() <= 2 && methodName.length() <= 2)) {
                continue;
            }
            return className + "#" + methodName;
        }
        return "unresolved";
    }

    

    private static String describeTileForDiagnostic(Object item) {
        List<SaveItemSnapshot> snapshots = snapshotSaveItems(Collections.singletonList(item));
        return snapshots.isEmpty() ? "<unresolved>" : shortTileDetail(snapshots.get(0));
    }

    private static boolean isQuickTileBox(Object item) {
        if (item == null) return false;
        if (QUICK_TILE_BOX_ITEM.equals(item.getClass().getName())) return true;
        try {
            Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
            return tile != null && QUICK_TILE_BOX_ITEM.equals(tile.getClass().getName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int quickTileBoxInnerCount(Object item) {
        try {
            Object tile = item;
            if (!QUICK_TILE_BOX_ITEM.equals(tile.getClass().getName())) {
                tile = XposedHelpers.getObjectField(item, "gridTileItem");
            }
            Object inner = XposedHelpers.getObjectField(tile, "tiles");
            return inner instanceof Collection ? ((Collection<?>) inner).size() : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static Object findQuickTileBoxWrapper(List<?> items) {
        if (items == null) return null;
        for (Object item : items) if (isQuickTileBox(item)) return item;
        return null;
    }

    private static boolean needsQuickTileBoxExpansion(List<?> items, int selected) {
        Object box = findQuickTileBoxWrapper(items);
        if (box == null || quickTileBoxInnerCount(box) <= 0) return false;
        try {
            return XposedHelpers.getIntField(box, "spanWidth") < selected;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static List<?> withoutEmptyQuickTileBoxes(List<?> source) {
        if (source == null || source.isEmpty()) return source;
        ArrayList<Object> kept = null;
        for (int i = 0; i < source.size(); i++) {
            Object item = source.get(i);
            boolean empty = isQuickTileBox(item) && quickTileBoxInnerCount(item) == 0;
            if (empty) {
                if (kept == null) {
                    kept = new ArrayList<>(source.size());
                    for (int j = 0; j < i; j++) kept.add(source.get(j));
                }
            } else if (kept != null) {
                kept.add(item);
            }
        }
        return kept == null ? source : kept;
    }

    private static boolean isCoroutineSuspended(Object result) {
        return coroutineSuspended != null && result == coroutineSuspended;
    }

    private static String commitMutationSource(String source) {
        return isCommitDataChangedCall() ? "commitDataChanged/" + source : source;
    }

    private static String describePanelItems(List<?> items) {
        List<String> details = new ArrayList<>();
        for (SaveItemSnapshot snapshot : snapshotSaveItems(items)) {
            details.add(shortTileDetail(snapshot));
        }
        return details.toString();
    }

    private static void logQuickTileBoxGeometryMutation(
            String source, List<?> before, List<?> after) {
        if (before == null || after == null) return;
        List<SaveItemSnapshot> oldSnapshots = snapshotSaveItems(before);
        List<SaveItemSnapshot> newSnapshots = snapshotSaveItems(after);
        SaveItemSnapshot oldBox = findQuickTileBoxSnapshot(oldSnapshots);
        SaveItemSnapshot newBox = findQuickTileBoxSnapshot(newSnapshots);
        int oldInner = quickTileBoxInnerCount(findQuickTileBoxWrapper(before));
        int newInner = quickTileBoxInnerCount(findQuickTileBoxWrapper(after));
        boolean changed;
        if (oldBox == null || newBox == null) {
            changed = oldBox != newBox;
        } else {
            changed = !oldBox.key.equals(newBox.key)
                    || oldBox.x != newBox.x || oldBox.y != newBox.y
                    || oldBox.width != newBox.width || oldBox.height != newBox.height
                    || oldInner != newInner;
        }
        if (!changed) return;
        Util.log("TILE_BOX_MUTATION: source=" + source
                + " beforeQuickTileBox=" + (oldBox == null ? "absent"
                        : shortTileDetail(oldBox) + ", innerCount=" + oldInner)
                + " afterQuickTileBox=" + (newBox == null ? "absent"
                        : shortTileDetail(newBox) + ", innerCount=" + newInner)
                + " beforeItems=" + describePanelItems(before)
                + " afterItems=" + describePanelItems(after)
                + " caller=" + topCallerFrames(1));
    }

    static int[] findPanelItemSpan(Object tile) {
        Object store = selectedPanelStore;
        if (tile == null || store == null || !PANEL_STORE.equals(store.getClass().getName())) return null;
        try {
            String wanted = saveItemIdentity(tile);
            for (Object item : readCurrentPanelItems(store)) {
                try {
                    Object candidate = XposedHelpers.getObjectField(item, "gridTileItem");
                    if (candidate != tile && (candidate == null
                            || !wanted.equals(saveItemIdentity(candidate)))) continue;
                    long offset = XposedHelpers.getLongField(item, "spanOffset");
                    return new int[]{
                            XposedHelpers.getIntField(item, "spanWidth"),
                            XposedHelpers.getIntField(item, "spanHeight"),
                            (int) (offset >> 32),
                            (int) offset
                    };
                } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            logOnce("multisim-panel-span-read",
                    "Multi-SIM selected QSPanelItem span lookup failed: " + t);
        }
        return null;
    }

    private static Object findQuickTileBoxPanelWrapper(Object model) {
        if (model == null) return null;
        try {
            XposedHelpers.getLongField(model, "spanOffset");
            XposedHelpers.getIntField(model, "spanWidth");
            XposedHelpers.getIntField(model, "spanHeight");
            return model;
        } catch (Throwable ignored) { }

        Object panel = selectedPanelStore;
        if (panel == null || !PANEL_STORE.equals(panel.getClass().getName())) return null;
        try {
            List<?> items = readCurrentPanelItems(panel);
            String modelIdentity = saveItemIdentity(model);
            for (Object candidate : items) {
                if (!isQuickTileBox(candidate)) continue;
                Object tile = XposedHelpers.getObjectField(candidate, "gridTileItem");
                if (tile == model) return candidate;
                String candidateIdentity = saveItemIdentity(tile);
                if (!"<unresolved>".equals(modelIdentity)
                        && modelIdentity.equals(candidateIdentity)) return candidate;
            }
        } catch (Throwable t) {
            logOnce("qtb-wrapper-resolve-failed",
                    "QuickTileBox panel wrapper lookup skipped: " + t);
        }
        return null;
    }

    private static String quickTileBoxPosition(Object wrapper) {
        try {
            long offset = XposedHelpers.getLongField(wrapper, "spanOffset");
            return (int) (offset >> 32) + "," + (int) offset + ":"
                    + XposedHelpers.getIntField(wrapper, "spanWidth") + "x"
                    + XposedHelpers.getIntField(wrapper, "spanHeight");
        } catch (Throwable ignored) {
            return "?,?:?x?";
        }
    }

    private static List<String> findQuickTileBoxOverlaps(List<?> items) {
        List<SaveItemSnapshot> snapshots = snapshotSaveItems(items);
        SaveItemSnapshot box = findQuickTileBoxSnapshot(snapshots);
        if (box == null || box.width < 1 || box.height < 1) return Collections.emptyList();
        List<String> overlapping = new ArrayList<>();
        for (SaveItemSnapshot item : snapshots) {
            if (item == box || item.width < 1 || item.height < 1) continue;
            boolean intersects = box.x < item.x + item.width && item.x < box.x + box.width
                    && box.y < item.y + item.height && item.y < box.y + box.height;
            if (intersects) overlapping.add(shortTileDetail(item));
        }
        return overlapping;
    }

    private static void recordQuickTileBoxTransition(List<?> before, List<?> after) {
        Object oldBox = findQuickTileBoxWrapper(before);
        Object newBox = findQuickTileBoxWrapper(after);
        if (newBox != null) {
            List<String> overlaps = findQuickTileBoxOverlaps(after);
            if (!overlaps.isEmpty()) {
                logOnce("qtb-overlap-" + quickTileBoxPosition(newBox) + "-" + overlaps,
                        "TILE_BOX: event=OVERLAP innerCount=" + quickTileBoxInnerCount(newBox)
                                + " pos=" + quickTileBoxPosition(newBox)
                                + " shifted=0 overlapping=" + overlaps
                                + " caller=" + topCallerFrames(1));
            }
        }
        if (oldBox == null && newBox == null) return;
        if (oldBox == null) {
            int count = quickTileBoxInnerCount(newBox);
            if (count == 0) {
                logOnce("qtb-show-empty-" + quickTileBoxPosition(newBox),
                        "TILE_BOX: event=HIDDEN_EMPTY innerCount=0 pos="
                                + quickTileBoxPosition(newBox)
                                + " shifted=0 overlapping=" + findQuickTileBoxOverlaps(after)
                                + " caller=" + topCallerFrames(1));
                return;
            }
            String event = quickTileBoxEverSeen ? "REINSERTED" : "SHOWN";
            logOnce("qtb-show-" + event + "-" + quickTileBoxPosition(newBox),
                    "TILE_BOX: event=" + event + " innerCount=" + count
                            + " pos=" + quickTileBoxPosition(newBox)
                            + " shifted=0 overlapping=" + findQuickTileBoxOverlaps(after)
                            + " caller=" + topCallerFrames(1));
            quickTileBoxEverSeen = true;
            return;
        }
        if (newBox == null) {
            int count = quickTileBoxInnerCount(oldBox);
            String event = count == 0 ? "HIDDEN_EMPTY" : "OVERLAP";
            logOnce("qtb-hide-" + event + "-" + quickTileBoxPosition(oldBox),
                    "TILE_BOX: event=" + event + " innerCount=" + count
                            + " pos=" + quickTileBoxPosition(oldBox)
                            + " shifted=0 overlapping=" + (count == 0 ? "[]" : "[populated box removed]")
                            + " caller=" + topCallerFrames(1));
            return;
        }
        int oldWidth = XposedHelpers.getIntField(oldBox, "spanWidth");
        int newWidth = XposedHelpers.getIntField(newBox, "spanWidth");
        if (newWidth > oldWidth) {
            logOnce("qtb-flow-widen-" + oldWidth + "-" + newWidth,
                    "TILE_BOX: event=WIDENED innerCount=" + quickTileBoxInnerCount(newBox)
                            + " pos=" + quickTileBoxPosition(newBox)
                            + " shifted=" + Math.max(0, countGeometryChanges(before, after) - 1)
                            + " overlapping=[] caller=" + topCallerFrames(1));
        }
    }

    private static int countGeometryChanges(List<?> before, List<?> after) {
        List<SaveItemSnapshot> previous = snapshotSaveItems(before);
        List<SaveItemSnapshot> current = snapshotSaveItems(after);
        Map<String, SaveItemSnapshot> nowByKey = new HashMap<>();
        for (SaveItemSnapshot value : current) nowByKey.put(value.key, value);
        int changed = 0;
        for (SaveItemSnapshot value : previous) {
            SaveItemSnapshot now = nowByKey.get(value.key);
            if (now != null && (value.x != now.x || value.y != now.y
                    || value.width != now.width || value.height != now.height)) changed++;
        }
        return changed;
    }

    static boolean isGridDragging() {
        Object state = activeSpannableGridState;
        if (state != null) {
            try {
                Object delegate = XposedHelpers.getObjectField(state, "isDragging$delegate");
                if (Boolean.TRUE.equals(XposedHelpers.callMethod(delegate, "getValue"))) return true;
            } catch (Throwable ignored) { }
        }
        Integer depth = GRID_TRANSACTION_DEPTH.get();
        return depth != null && depth > 0;
    }

    static boolean isPortraitEditing() {
        return portraitEditing;
    }

    private static long pack(int width, int height) {
        return ((long) width << 32) | (height & 0xffffffffL);
    }

    private static final class SaveItemSnapshot {
        final String key;
        final String detail;
        final boolean isQuickTileBox;
        final int x;
        final int y;
        final int width;
        final int height;

        SaveItemSnapshot(String key, String detail, boolean isQuickTileBox,
                         int x, int y, int width, int height) {
            this.key = key;
            this.detail = detail;
            this.isQuickTileBox = isQuickTileBox;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    private static final class PendingSave {
        final long sequence;
        final String signature;
        final int columns;
        final long createdAt;
        boolean completed;

        PendingSave(long sequence, String signature, int columns, long createdAt) {
            this.sequence = sequence;
            this.signature = signature;
            this.columns = columns;
            this.createdAt = createdAt;
        }
    }

    private PortraitQuickSettingsHooks() {}
}
