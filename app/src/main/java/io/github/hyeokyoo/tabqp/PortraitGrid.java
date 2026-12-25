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
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Applies the selected 4..8 column count to the PORTRAIT Quick Settings grid.
 *
 * The stock portrait layout is stored in a 4-column coordinate space. When the selected
 * column count differs from the coordinate space used by the saved layout, this hook scales
 * each item's x/width proportionally while retaining its row, height, and relative position.
 * Ordinary controls are not repacked from (0, 0) or forced to full width. The outer Quick
 * Tile Box is the deliberate exception: it spans the selected panel width while its inner
 * tile collection keeps Samsung's independent native grid.
 *
 * While Samsung's edit mode is active, the incoming list is passed through unchanged so the
 * native editor remains responsible for drag, resize, and collision handling. The runtime
 * coordinate width tracks in-memory normalization separately from the sidecar marker. That
 * marker advances only after Samsung's DataStore edit has completed successfully for matching
 * persisted GridTileData geometry.
 */
final class PortraitGrid {
    private static final String ITEM = Stock.QS + "domain.model.QSPanelItem";
    private static final String SPANNABLE_GRID =
            Stock.QS + "ui.base.spannablegrid.SpannableGridKt";
    private static final String EDIT_MODE_VM = Stock.QS + "ui.panel.EditModeViewModelImpl";
    private static final String GRID_CELL_FOCUS_STATE =
            Stock.QS + "ui.base.spannablegrid.GridCellFocusState";
    private static final String GRID_STORE = Stock.QS + "ui.panel.GridStoreImpl";
    // Samsung keeps this geometry helper under samsung.common, outside quicksetting.ui.
    private static final String GRID_GEOMETRY = "com.android.systemui.samsung.common.GeometryKt";
    private static final String LAYOUT_COLUMNS_FILE = "tabqp_portrait_layout_columns_v3";
    private static final String MULTI_SIM_SPAN_FILE = "tabqp_multisim_span_width_v1";
    private static final Object MULTI_SIM_SPAN_LOCK = new Object();
    private static final String SAVE_COORDINATOR = Stock.QS + "ui.panel.SaveEventCoordinatorImpl";
    private static final String DATA_STORE_EMITTER =
            Stock.QS + "data.datasource.PreferenceDataSourceImpl$syncWithDataStore$3";
    private static final String GRID_TILE_DATA = Stock.QS + "domain.model.GridTileData";
    private static final String PENDING_SAVE_EXTRA = "tabqp_pending_layout_save";
    private static final long PENDING_SAVE_TIMEOUT_MS = 120000L;
    private static final int MAX_PENDING_SAVES = 16;
    private static final Object PENDING_SAVE_LOCK = new Object();
    private static final ArrayList<PendingLayoutSave> pendingLayoutSaves = new ArrayList<>();

    private static Method copy;
    private static volatile int runtimeLayoutColumns = GridColumns.DEFAULT;
    private static long nextSaveSequence;
    private static volatile Object coroutineSuspended;
    private static volatile Method throwOnFailure;
    private static int copySpanIdx = -1;
    private static int copyMaskIdx = -1;
    private static boolean gridHookLogged;
    private static volatile boolean portraitEditing;
    private static volatile boolean portraitEditSession;
    // Samsung's drag engine reports the real panel size (for example 5x9), while
    // GridStoreImpl may retain a stale measured height (for example 5x4).
    private static volatile int activePanelRows;
    // ReorderViewModelImpl.reorderTiles is static in the target APK, so keep the live store
    // captured from QuickSettingSceneViewModel and its Compose publisher.
    private static volatile Object activeGridStore;
    private static volatile boolean reorderGridSyncUnavailableLogged;
    private static volatile boolean publisherCaptureFailureLogged;
    private static volatile boolean boundsUpdateFailureLogged;
    private static volatile boolean gridStoreCaptureLogged;
    private static volatile boolean reorderGridSyncFailureLogged;
    private static volatile String lastGridSizeLog = "";

    static void install(ClassLoader cl) throws Exception {
        resolveCopy(XposedHelpers.findClass(ITEM, cl));
        if (copy == null) throw new IllegalStateException("QSPanelItem.copy$default not found");

        runtimeLayoutColumns = readLayoutColumns();
        // Install the durable-save acknowledgement before any hook can transform panel geometry.
        hookDurableLayoutPersistence(cl);

        hookGridColumns(cl);
        hookGridFocusState(cl);
        hookGridStoreBounds(cl);
        hookReorderPanelSize(cl);
        hookResizeCommitDiagnostics(cl);
        hookGridContainment(cl);
        hookEditMode(cl);
        XposedHelpers.findAndHookMethod(Stock.STORE, cl, "updateQsPanelItems", List.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration() || !isPortraitStore(param.thisObject)
                                || portraitEditing) return;
                        int columns = Prefs.portraitColumns();
                        int sourceColumns = runtimeLayoutColumns;
                        try {
                            List<?> source = (List<?>) param.args[0];
                            if (source == null || source.isEmpty()) return;

                            List<Object> adjusted = null;
                            if (columns != sourceColumns) {
                                adjusted = scaleLayout(source, sourceColumns, columns);
                                if (adjusted != null && adjusted.size() == source.size()) {
                                    param.setObjectExtra("tabqp_scaled_columns", columns);
                                } else {
                                    adjusted = null;
                                }
                            }

                            List<?> current = adjusted == null ? source : adjusted;
                            List<Object> withMultiSimSpan = applySpecialPanelSpans(current, columns);
                            if (withMultiSimSpan != null) {
                                adjusted = withMultiSimSpan;
                                param.setObjectExtra("tabqp_multisim_span_adjusted", true);
                            }
                            if (adjusted != null) param.args[0] = adjusted;
                        } catch (Throwable t) {
                            Util.log("portrait layout normalization skipped; source marker retained: " + t);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.getThrowable() != null) return;
                        Object changed = param.getObjectExtra("tabqp_scaled_columns");
                        Object multiSimAdjusted = param.getObjectExtra("tabqp_multisim_span_adjusted");
                        if (!(changed instanceof Integer) && !Boolean.TRUE.equals(multiSimAdjusted)) return;
                        try {
                            List<?> value = readCurrentPanelItems(param.thisObject);
                            if (!sameLayoutGeometry(value, (List<?>) param.args[0])) {
                                Util.log("portrait panel list update not retained by selected backing StateFlow");
                                return;
                            }
                            if (changed instanceof Integer) {
                                runtimeLayoutColumns = (Integer) changed;
                                Util.log("portrait runtime layout normalized to " + changed
                                        + " columns; durable marker waits for Samsung DataStore");
                            }
                            if (Boolean.TRUE.equals(multiSimAdjusted)) {
                                Util.log("Multi-SIM dynamic span restored into selected panel state");
                            }
                        } catch (Throwable t) {
                            Util.log("portrait panel list update verification failed: " + t);
                        }
                    }
                });
        Util.log("portrait Quick Settings grid hook installed");
    }


    /**
     * Track Samsung's own save pipeline. updateQsPanelItems() changes only the selected
     * in-memory StateFlow; SaveEventCoordinatorImpl converts that runtime list to
     * GridTileData, then PreferenceDataSourceImpl's DataStore collector performs the durable
     * Preferences.edit(). The marker is committed only after that edit resumes successfully.
     */
    private static void hookDurableLayoutPersistence(ClassLoader cl) throws Exception {
        Class<?> screenType = XposedHelpers.findClass(Stock.QS + "ui.panel.ScreenType", cl);
        Class<?> continuationImpl = XposedHelpers.findClass(
                "kotlin.coroutines.jvm.internal.ContinuationImpl", cl);
        Class<?> saveCoordinator = XposedHelpers.findClass(SAVE_COORDINATOR, cl);
        XposedHelpers.findAndHookMethod(saveCoordinator, "saveTiles",
                screenType, List.class, continuationImpl, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            enqueuePendingLayoutSave(param.args[0], param.args[1]);
                        } catch (Throwable t) {
                            Util.log("portrait durable-save snapshot skipped: " + t);
                        }
                    }
                });

        Class<?> continuation = XposedHelpers.findClass("kotlin.coroutines.Continuation", cl);
        Class<?> resultKt = XposedHelpers.findClass("kotlin.ResultKt", cl);
        throwOnFailure = resultKt.getDeclaredMethod("throwOnFailure", Object.class);
        throwOnFailure.setAccessible(true);

        Class<?> coroutineSingletons = XposedHelpers.findClass(
                "kotlin.coroutines.intrinsics.CoroutineSingletons", cl);
        Field suspendedField = coroutineSingletons.getDeclaredField("COROUTINE_SUSPENDED");
        suspendedField.setAccessible(true);
        coroutineSuspended = suspendedField.get(null);
        if (coroutineSuspended == null) {
            throw new IllegalStateException("Kotlin COROUTINE_SUSPENDED sentinel unavailable");
        }

        Class<?> emitter = XposedHelpers.findClass(DATA_STORE_EMITTER, cl);
        int hooked = 0;
        for (Method method : emitter.getDeclaredMethods()) {
            Class<?>[] p = method.getParameterTypes();
            if (!"emit".equals(method.getName()) || p.length != 2
                    || p[0] != Object.class || !continuation.isAssignableFrom(p[1])
                    || method.getReturnType() != Object.class) continue;
            method.setAccessible(true);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object pair = param.args[0];
                        Object screen = XposedHelpers.callMethod(pair, "component1");
                        if (!"PORTRAIT".equals(String.valueOf(screen))) return;
                        Object storedItems = XposedHelpers.callMethod(pair, "component2");
                        PendingLayoutSave pending = findMatchingPendingSave(storedItems);
                        if (pending == null || param.args[1] == null) return;

                        Object delegate = param.args[1];
                        AtomicBoolean resumed = new AtomicBoolean(false);
                        InvocationHandler handler = (proxy, continuationMethod, args) -> {
                            String name = continuationMethod.getName();
                            if ("resumeWith".equals(name)) {
                                Object result = args == null || args.length == 0 ? null : args[0];
                                if (isSuccessfulContinuationResult(result)
                                        && resumed.compareAndSet(false, true)) {
                                    completePendingLayoutSave(pending);
                                }
                            } else if ("equals".equals(name)) {
                                return proxy == (args == null ? null : args[0]);
                            } else if ("hashCode".equals(name)) {
                                return System.identityHashCode(proxy);
                            } else if ("toString".equals(name)) {
                                return "TabQPDataStoreContinuation(" + delegate + ")";
                            }

                            try {
                                return continuationMethod.invoke(delegate, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        };
                        Object proxy = Proxy.newProxyInstance(
                                continuation.getClassLoader(),
                                new Class<?>[]{continuation},
                                handler);
                        param.args[1] = proxy;
                        param.setObjectExtra(PENDING_SAVE_EXTRA, pending);
                    } catch (Throwable t) {
                        Util.log("portrait DataStore completion hook skipped: " + t);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.getThrowable() != null) return;
                    Object pending = param.getObjectExtra(PENDING_SAVE_EXTRA);
                    if (!(pending instanceof PendingLayoutSave)) return;
                    // A non-suspending edit has already completed when emit() returns.
                    // Suspended edits are committed by the wrapped Continuation.resumeWith().
                    if (param.getResult() != coroutineSuspended) {
                        completePendingLayoutSave((PendingLayoutSave) pending);
                    }
                }
            });
            hooked++;
        }
        if (hooked == 0) {
            throw new NoSuchMethodException(
                    "PreferenceDataSourceImpl$syncWithDataStore$3.emit(Object, Continuation)");
        }
        Util.log("portrait durable layout persistence hooks installed (saveTiles + DataStore edit)");
    }

    private static void enqueuePendingLayoutSave(Object screen, Object items) throws Exception {
        if (!isPortraitConfiguration() || !"PORTRAIT".equals(String.valueOf(screen))
                || !(items instanceof List)) return;
        int columns = Prefs.portraitColumns();
        if (runtimeLayoutColumns != columns) {
            Util.log("portrait save not tracked: runtime width " + runtimeLayoutColumns
                    + " differs from selected width " + columns);
            return;
        }
        String signature = itemGeometrySignature((List<?>) items, false, columns);
        if (signature == null) {
            Util.log("portrait save not tracked: runtime geometry is outside " + columns + " columns");
            return;
        }

        synchronized (PENDING_SAVE_LOCK) {
            long now = SystemClock.elapsedRealtime();
            Iterator<PendingLayoutSave> iterator = pendingLayoutSaves.iterator();
            while (iterator.hasNext()) {
                if (now - iterator.next().createdAt > PENDING_SAVE_TIMEOUT_MS) iterator.remove();
            }
            PendingLayoutSave pending = new PendingLayoutSave(
                    ++nextSaveSequence, signature, columns, now);
            pendingLayoutSaves.add(pending);
            while (pendingLayoutSaves.size() > MAX_PENDING_SAVES) {
                pendingLayoutSaves.remove(0);
            }
            Util.log("portrait layout save queued for DataStore: " + ((List<?>) items).size()
                    + " item(s), " + columns + " columns");
        }
    }

    private static PendingLayoutSave findMatchingPendingSave(Object storedItems) {
        if (!(storedItems instanceof List)) return null;
        synchronized (PENDING_SAVE_LOCK) {
            long now = SystemClock.elapsedRealtime();
            Iterator<PendingLayoutSave> iterator = pendingLayoutSaves.iterator();
            while (iterator.hasNext()) {
                if (now - iterator.next().createdAt > PENDING_SAVE_TIMEOUT_MS) iterator.remove();
            }
            for (int i = pendingLayoutSaves.size() - 1; i >= 0; i--) {
                PendingLayoutSave pending = pendingLayoutSaves.get(i);
                if (pending.completed || pending.columns != Prefs.portraitColumns()) continue;
                try {
                    String storedSignature = itemGeometrySignature(
                            (List<?>) storedItems, true, pending.columns);
                    if (pending.signature.equals(storedSignature)) return pending;
                } catch (Throwable t) {
                    Util.log("portrait persisted geometry comparison skipped: " + t);
                    return null;
                }
            }
        }
        return null;
    }

    private static boolean isSuccessfulContinuationResult(Object result) {
        Method method = throwOnFailure;
        if (method == null) return false;
        try {
            method.invoke(null, result);
            return true;
        } catch (InvocationTargetException e) {
            return false;
        } catch (Throwable t) {
            Util.log("portrait DataStore continuation result check failed: " + t);
            return false;
        }
    }

    private static void completePendingLayoutSave(PendingLayoutSave pending) {
        if (pending == null) return;
        synchronized (PENDING_SAVE_LOCK) {
            if (pending.completed || !pendingLayoutSaves.contains(pending)) return;
            if (!writeLayoutColumns(pending.columns)) return;
            pending.completed = true;
            runtimeLayoutColumns = pending.columns;
            Iterator<PendingLayoutSave> iterator = pendingLayoutSaves.iterator();
            while (iterator.hasNext()) {
                if (iterator.next().sequence <= pending.sequence) iterator.remove();
            }
            Util.log("portrait durable layout save confirmed by DataStore: "
                    + pending.columns + " columns");
        }
    }

    private static String itemGeometrySignature(
            List<?> items, boolean persistedGridTileData, int columns) {
        if (items == null) return null;
        int[][] geometry = new int[items.size()][4];
        try {
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                if (item == null) return null;
                if (persistedGridTileData) {
                    if (!GRID_TILE_DATA.equals(item.getClass().getName())) return null;
                    geometry[i][0] = XposedHelpers.getIntField(item, "spanX");
                    geometry[i][1] = XposedHelpers.getIntField(item, "spanY");
                } else {
                    long offset = XposedHelpers.getLongField(item, "spanOffset");
                    geometry[i][0] = (int) (offset >> 32);
                    geometry[i][1] = (int) offset;
                }
                geometry[i][2] = XposedHelpers.getIntField(item, "spanWidth");
                geometry[i][3] = XposedHelpers.getIntField(item, "spanHeight");
            }
            return GridColumns.geometrySignature(geometry, columns);
        } catch (Throwable t) {
            Util.log("portrait layout signature extraction failed: " + t);
            return null;
        }
    }

    private static final class PendingLayoutSave {
        final long sequence;
        final String signature;
        final int columns;
        final long createdAt;
        boolean completed;

        PendingLayoutSave(long sequence, String signature, int columns, long createdAt) {
            this.sequence = sequence;
            this.signature = signature;
            this.columns = columns;
            this.createdAt = createdAt;
        }
    }

    /** The Compose signature is (... ContextMenuScope, int columns, int rows, ...). */
    private static void hookGridColumns(ClassLoader cl) {
        Class<?> grid = XposedHelpers.findClass(SPANNABLE_GRID, cl);
        int hooks = 0;
        for (Method method : grid.getDeclaredMethods()) {
            if (!method.getName().startsWith("SpannableGrid-")) continue;
            Class<?>[] types = method.getParameterTypes();
            if (types.length < 7 || types[5] != int.class || types[6] != int.class) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortraitConfiguration()) return;
                    int selected = Prefs.portraitColumns();
                    if (selected <= 4 || !(param.args[5] instanceof Integer)) return;
                    int stockColumns = (Integer) param.args[5];
                    if (stockColumns < 1 || stockColumns == selected) return;
                    param.args[5] = selected;
                    if (!gridHookLogged) {
                        gridHookLogged = true;
                        Util.log("portrait SpannableGrid columns set to " + selected);
                    }
                }
            });
            hooks++;
        }
        if (hooks == 0) throw new IllegalStateException("SpannableGrid composable signature not found");
        Util.log("portrait SpannableGrid column hook installed (" + hooks + " methods)");
    }

    /**
     * Samsung's edit cursor uses a second grid-size model, separate from SpannableGrid.
     * Its first constructor argument is IntSize.width (column count); if left at four,
     * movement/drop targeting still wraps at the old edge even though eight columns render.
     */
    private static void hookGridFocusState(ClassLoader cl) {
        try {
            Class<?> focusState = XposedHelpers.findClass(GRID_CELL_FOCUS_STATE, cl);
            XposedHelpers.findAndHookConstructor(focusState, int.class, int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!isPortraitConfiguration()) return;
                    int selected = Prefs.portraitColumns();
                    if (selected > 4 && param.args[0] instanceof Integer
                            && ((Integer) param.args[0]) > 0
                            && ((Integer) param.args[0]) != selected) {
                        param.args[0] = selected;
                        Util.log("portrait edit focus grid width set to " + selected);
                    }
                }
            });
            Util.log("portrait GridCellFocusState width hook installed");
        } catch (Throwable t) {
            Util.log("portrait edit focus grid hook unavailable: " + t);
        }
    }

    /**
     * GridStoreImpl performs the final add/resize bounds check using a separate IntSize.
     * Widen that authoritative bounds model as well as the renderer/focus model, otherwise
     * Samsung rejects valid drops in columns 5..8 as out-of-bounds.
     */
    private static void hookGridStoreBounds(ClassLoader cl) {
        try {
            Class<?> gridStore = XposedHelpers.findClass(GRID_STORE, cl);
            Class<?> panelStore = XposedHelpers.findClass(Stock.STORE, cl);
            Class<?> intRect = XposedHelpers.findClass("androidx.compose.ui.unit.IntRect", cl);
            Class<?> intSize = XposedHelpers.findClass("androidx.compose.ui.unit.IntSize", cl);
            Method box = null;
            for (Method method : intSize.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (method.getName().equals("box-impl") && p.length == 1
                        && p[0] == long.class && method.getReturnType() == intSize) {
                    method.setAccessible(true);
                    box = method;
                    break;
                }
            }
            if (box == null) throw new NoSuchMethodException("IntSize.box-impl(long)");

            final Method boxMethod = box;
            hookGridSizePublisher(cl, boxMethod, gridStore);
            hookSceneViewModelStoreCapture(cl, gridStore, boxMethod);
            XposedHelpers.findAndHookConstructor(gridStore, panelStore, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    widenGridStoreBounds(param.thisObject, param.args[0], boxMethod);
                }
            });

            // Also refresh lazily: GridStoreImpl may be constructed before Samsung changes its
            // current screen state from the boot default to PORTRAIT.
            for (Method method : gridStore.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!"checkInBound".equals(method.getName()) || p.length < 1 || p[0] != intRect) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object panel = XposedHelpers.getObjectField(param.thisObject, "panelItemStore");
                            captureGridStore(param.thisObject, panel, boxMethod, "GridStoreImpl.checkInBound");
                        } catch (Throwable t) {
                            if (!boundsUpdateFailureLogged) {
                                boundsUpdateFailureLogged = true;
                                Util.log("portrait checkInBound geometry refresh failed: " + t);
                            }
                        }
                    }
                });
            }

            // commitAddTile checks currentGridSize before it calls checkInBound, so widen here too.
            Class<?> quickPanelVm = XposedHelpers.findClass(
                    Stock.QS + "ui.panel.QuickPanelViewModelImpl", cl);
            for (Method method : quickPanelVm.getDeclaredMethods()) {
                if (!method.getName().startsWith("commitAddTile") || method.getReturnType() != boolean.class) {
                    continue;
                }
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object grid = XposedHelpers.getObjectField(param.thisObject, "gridStore");
                            Object panel = XposedHelpers.getObjectField(param.thisObject, "panelItemStore");
                            captureGridStore(grid, panel, boxMethod, "QuickPanelViewModelImpl.commitAddTile");
                        } catch (Throwable t) {
                            Util.log("portrait add-tile bounds refresh skipped: " + t);
                        }
                    }
                });
            }
            Util.log("portrait GridStore bounds hooks installed");
        } catch (Throwable t) {
            // Keep the renderer usable even if Samsung changes the private bounds model.
            Util.log("portrait GridStore bounds hook unavailable: " + t);
        }
    }

    /**
     * QuickSettingTileGridKt republishes the measured IntSize through this generated callback.
     * It is the authoritative writer of GridStoreImpl._currentGridSize and overwrites a width
     * widened earlier by a pre-commit hook. Re-apply the selected width after every publication.
     */
    private static void hookGridSizePublisher(ClassLoader cl, Method boxMethod, Class<?> gridStoreClass) {
        try {
            Class<?> publisher = XposedHelpers.findClass(
                    Stock.QS + "ui.panel.QuickSettingTileGridKt$$ExternalSyntheticLambda4", cl);
            Class<?> intSize = boxMethod.getReturnType();
            int hooked = 0;
            for (Method method : publisher.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!"invoke".equals(method.getName()) || p.length != 1 || p[0] != Object.class
                        || method.getReturnType() != Object.class) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration()) return;
                        try {
                            Object publishedSize = param.args[0];
                            if (publishedSize == null || !intSize.isInstance(publishedSize)) return;
                            long packed = XposedHelpers.getLongField(publishedSize, "packedValue");
                            int sourceColumns = (int) (packed >> 32);
                            int rows = (int) packed;
                            int selected = Prefs.portraitColumns();
                            if (selected < 4 || selected > 8 || sourceColumns < 1
                                    || sourceColumns == selected || rows < 1) return;
                            param.args[0] = boxMethod.invoke(null, pack(selected, rows));
                            Util.log("portrait GridStore publisher input corrected "
                                    + sourceColumns + " -> " + selected + " columns before Samsung update");
                        } catch (Throwable t) {
                            logPublisherCaptureFailure("QuickSettingTileGrid size input correction failed: " + t);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration()) return;
                        try {
                            Object sceneVm = XposedHelpers.getObjectField(param.thisObject, "f$0");
                            if (sceneVm == null) return;
                            Object grid = XposedHelpers.getObjectField(sceneVm, "$$delegate_1");
                            if (grid == null || !gridStoreClass.isInstance(grid)) {
                                logPublisherCaptureFailure("QuickSettingTileGrid lambda exposed no GridStoreImpl");
                                return;
                            }
                            Object panel = XposedHelpers.getObjectField(grid, "panelItemStore");
                            captureGridStore(grid, panel, boxMethod, "QuickSettingTileGrid lambda");
                        } catch (Throwable t) {
                            logPublisherCaptureFailure("QuickSettingTileGrid lambda capture failed: " + t);
                        }
                    }
                });
                hooked++;
            }
            if (hooked == 0) throw new NoSuchMethodException("QuickSettingTileGridKt lambda invoke(Object)");
            Util.log("portrait live GridStore size publisher hook installed (" + hooked + ")");
        } catch (Throwable t) {
            Util.log("portrait GridStore size publisher hook unavailable: " + t);
        }
    }

    private static void hookSceneViewModelStoreCapture(
            ClassLoader cl, Class<?> gridStoreClass, Method boxMethod) {
        try {
            Class<?> sceneVm = XposedHelpers.findClass(
                    Stock.QS + "ui.panel.QuickSettingSceneViewModel", cl);
            int hooked = 0;
            for (Constructor<?> constructor : sceneVm.getDeclaredConstructors()) {
                XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration()) return;
                        try {
                            Object grid = XposedHelpers.getObjectField(param.thisObject, "$$delegate_1");
                            Object panel = XposedHelpers.getObjectField(param.thisObject, "$$delegate_2");
                            if (gridStoreClass.isInstance(grid)) {
                                captureGridStore(grid, panel, boxMethod, "QuickSettingSceneViewModel constructor");
                            }
                        } catch (Throwable t) {
                            logPublisherCaptureFailure("QuickSettingSceneViewModel store capture failed: " + t);
                        }
                    }
                });
                hooked++;
            }
            if (hooked == 0) throw new NoSuchMethodException("QuickSettingSceneViewModel constructor");
            Util.log("portrait scene ViewModel GridStore capture hook installed (" + hooked + ")");
        } catch (Throwable t) {
            Util.log("portrait scene ViewModel GridStore capture hook unavailable: " + t);
        }
    }

    private static void captureGridStore(
            Object gridStore, Object panelStore, Method boxMethod, String source) {
        if (gridStore == null || panelStore == null
                || !isPortraitConfiguration() || !isPortraitStore(panelStore)) return;
        activeGridStore = gridStore;
        if (!gridStoreCaptureLogged) {
            gridStoreCaptureLogged = true;
            Util.log("portrait live GridStore captured via " + source + " ("
                    + gridStore.getClass().getName() + ")");
        }
        widenGridStoreBounds(gridStore, panelStore, boxMethod);
    }

    private static void logPublisherCaptureFailure(String message) {
        if (publisherCaptureFailureLogged) return;
        publisherCaptureFailureLogged = true;
        Util.log("portrait GridStore capture unavailable: " + message);
    }

    /**
     * Samsung's ReorderViewModelImpl.reorderTiles is static in the supplied One UI 8.5 APK.
     * The live GridStore is captured from QuickSettingSceneViewModel.$$delegate_1 instead of
     * querying param.thisObject (which is always null for a static method).
     */
    private static void hookReorderPanelSize(ClassLoader cl) {
        try {
            Class<?> reorderVm = XposedHelpers.findClass(
                    Stock.QS + "ui.panel.ReorderViewModelImpl", cl);
            Class<?> gridStoreClass = XposedHelpers.findClass(GRID_STORE, cl);
            Class<?> reorderReason = XposedHelpers.findClass(
                    Stock.QS + "ui.panel.ReorderReason", cl);
            Class<?> rectTile = XposedHelpers.findClass(
                    Stock.QS + "ui.base.reorder.RectTile", cl);
            Class<?> intRect = XposedHelpers.findClass("androidx.compose.ui.unit.IntRect", cl);
            Class<?> intSize = XposedHelpers.findClass("androidx.compose.ui.unit.IntSize", cl);
            Method box = null;
            for (Method method : intSize.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (method.getName().equals("box-impl") && p.length == 1
                        && p[0] == long.class && method.getReturnType() == intSize) {
                    method.setAccessible(true);
                    box = method;
                    break;
                }
            }
            if (box == null) throw new NoSuchMethodException("IntSize.box-impl(long)");
            final Method boxMethod = box;

            int hooked = 0;
            for (Method method : reorderVm.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!"reorderTiles".equals(method.getName()) || !Modifier.isStatic(method.getModifiers())
                        || p.length != 7 || p[0] != reorderReason
                        || p[1] != int.class || p[2] != int.class || p[3] != List.class
                        || p[4] != rectTile || p[5] != intRect || p[6] != intRect
                        || !java.util.Map.class.isAssignableFrom(method.getReturnType())) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration() || Prefs.portraitColumns() <= 4) return;
                        int panelRows = (Integer) param.args[2];
                        if (panelRows < 1 || panelRows > 64) return;

                        Object gridStore = activeGridStore;
                        if (gridStore == null || !gridStoreClass.isInstance(gridStore)) {
                            if (!reorderGridSyncUnavailableLogged) {
                                reorderGridSyncUnavailableLogged = true;
                                Util.log("portrait reorder left native geometry unchanged: live GridStoreImpl not captured");
                            }
                            return;
                        }

                        int selected = Prefs.portraitColumns();
                        try {
                            activePanelRows = panelRows;
                            syncGridStoreSize(gridStore, selected, panelRows, boxMethod);
                            int sourceColumns = (Integer) param.args[1];
                            if (sourceColumns != selected) param.args[1] = selected;
                            String state = selected + "x" + panelRows;
                            if (!state.equals(lastGridSizeLog)) {
                                lastGridSizeLog = state;
                                Util.log("portrait edit geometry synchronized: " + sourceColumns + " -> "
                                        + selected + " columns, " + panelRows + " live rows");
                            }
                        } catch (Throwable t) {
                            activePanelRows = 0;
                            if (!reorderGridSyncFailureLogged) {
                                reorderGridSyncFailureLogged = true;
                                Util.log("portrait reorder geometry sync failed (gridStore="
                                        + gridStore.getClass().getName() + ", columns=" + selected
                                        + ", rows=" + panelRows + "): " + t);
                            }
                        }
                    }
                });
                hooked++;
            }
            if (hooked == 0) throw new NoSuchMethodException("static ReorderViewModelImpl.reorderTiles(ReorderReason,int,int,List,RectTile,IntRect,IntRect)");
            Util.log("portrait static reorder panel-size hook installed (" + hooked + ")");
        } catch (Throwable t) {
            Util.log("portrait live reorder panel-size hook unavailable: " + t);
        }
    }

    /** Publish the exact selected IntSize and the exact row count supplied by Samsung's edit engine. */
    private static boolean syncGridStoreSize(
            Object gridStore, int columns, int rows, Method boxMethod) throws Exception {
        if (gridStore == null) return false;
        Object state = XposedHelpers.getObjectField(gridStore, "_currentGridSize");
        if (state == null) throw new IllegalStateException("GridStoreImpl._currentGridSize is null");
        Object oldSize = XposedHelpers.callMethod(state, "getValue");
        if (oldSize == null) throw new IllegalStateException("GridStore current size has no value");
        long oldPacked = XposedHelpers.getLongField(oldSize, "packedValue");
        int oldColumns = (int) (oldPacked >> 32);
        int oldRows = (int) oldPacked;
        if (columns < 4 || columns > 8 || rows < 1 || rows > 64) return false;
        if (oldColumns == columns && oldRows == rows) return false;

        Object corrected = boxMethod.invoke(null, pack(columns, rows));
        XposedHelpers.callMethod(state, "setValue", corrected);
        Object actual = XposedHelpers.callMethod(state, "getValue");
        if (actual == null || XposedHelpers.getLongField(actual, "packedValue") != pack(columns, rows)) {
            throw new IllegalStateException("GridStore size write did not persist expected " + columns + "x" + rows);
        }
        return true;
    }

    /**
     * commitResizeTiles is Samsung's explicit resize commit path. Log the committed model
     * widths so the next device trace distinguishes a failed bounds/drop from a failed
     * resize-to-model conversion.
     */
    private static void hookResizeCommitDiagnostics(ClassLoader cl) {
        try {
            Class<?> sceneVm = XposedHelpers.findClass(
                    Stock.QS + "ui.panel.QuickSettingSceneViewModel", cl);
            int hooked = 0;
            for (Method method : sceneVm.getDeclaredMethods()) {
                if (!"commitResizeTiles".equals(method.getName())
                        || method.getParameterTypes().length != 0
                        || method.getReturnType() != void.class) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration() || param.getThrowable() != null) return;
                        try {
                            Object store = XposedHelpers.getObjectField(param.thisObject, "$$delegate_2");
                            int width = findMultiSimSpanWidth(readCurrentPanelItems(store));
                            param.setObjectExtra("tabqp_multisim_width_before", width);
                        } catch (Throwable t) {
                            Util.log("Multi-SIM resize pre-commit capture skipped: " + t);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration() || Prefs.portraitColumns() <= 4
                                || param.getThrowable() != null) return;
                        try {
                            Object store = XposedHelpers.getObjectField(param.thisObject, "$$delegate_2");
                            List<?> value = readCurrentPanelItems(store);
                            Object oldWidthValue = param.getObjectExtra("tabqp_multisim_width_before");
                            int oldMultiSimWidth = oldWidthValue instanceof Integer ? (Integer) oldWidthValue : -1;
                            int newMultiSimWidth = findMultiSimSpanWidth(value);
                            if (oldMultiSimWidth > 0 && newMultiSimWidth > 0
                                    && oldMultiSimWidth != newMultiSimWidth) {
                                if (writeMultiSimSpanWidth(Prefs.portraitColumns(), newMultiSimWidth)) {
                                    Util.log("Multi-SIM custom span saved: "
                                            + oldMultiSimWidth + " -> " + newMultiSimWidth
                                            + " columns");
                                }
                            }
                            int wide = 0;
                            int max = 0;
                            StringBuilder items = new StringBuilder();
                            for (Object item : value) {
                                int width = XposedHelpers.getIntField(item, "spanWidth");
                                max = Math.max(max, width);
                                if (width > 4) {
                                    wide++;
                                    Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
                                    if (items.length() > 0) items.append(", ");
                                    items.append(tile.getClass().getSimpleName()).append("=").append(width);
                                }
                            }
                            Util.log("portrait resize commit stored " + wide
                                    + " wide item(s), maxWidth=" + max
                                    + (items.length() == 0 ? "" : " [" + items + "]"));
                        } catch (Throwable t) {
                            Util.log("portrait resize commit diagnostics skipped: " + t);
                        }
                    }
                });
                hooked++;
            }
            if (hooked == 0) throw new NoSuchMethodException("QuickSettingSceneViewModel.commitResizeTiles()");
            Util.log("portrait resize commit diagnostic hook installed");
        } catch (Throwable t) {
            Util.log("portrait resize commit diagnostic hook unavailable: " + t);
        }
    }

    /**
     * QuickPanelViewModelImpl.commitAddTile performs an independent IntRect-in-grid check
     * before calling GridStoreImpl.checkInBound. Some One UI 8.5 paths still pass a four-column
     * container rectangle there after the visual grid has expanded. Widen only that exact
     * origin-anchored panel bounds rectangle, and only when the proposed drop fits the selected
     * 4..8 columns. Collision checks against other controls are left untouched.
     */
    private static void hookGridContainment(ClassLoader cl) {
        try {
            Class<?> geometry = XposedHelpers.findClass(GRID_GEOMETRY, cl);
            Class<?> intRect = XposedHelpers.findClass("androidx.compose.ui.unit.IntRect", cl);
            Constructor<?> constructor = intRect.getDeclaredConstructor(
                    int.class, int.class, int.class, int.class);
            constructor.setAccessible(true);
            int count = 0;
            for (Method method : geometry.getDeclaredMethods()) {
                Class<?>[] p = method.getParameterTypes();
                if (!"isContainedIn".equals(method.getName())
                        || method.getReturnType() != boolean.class
                        || p.length != 2 || p[0] != intRect || p[1] != intRect) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isPortraitConfiguration()) return;
                        int columns = Prefs.portraitColumns();
                        if (columns <= 4 || !isGridCommitValidation()) return;
                        try {
                            Object target = param.args[0];
                            Object bounds = param.args[1];
                            int left = XposedHelpers.getIntField(bounds, "left");
                            int top = XposedHelpers.getIntField(bounds, "top");
                            int right = XposedHelpers.getIntField(bounds, "right");
                            int bottom = XposedHelpers.getIntField(bounds, "bottom");
                            int targetLeft = XposedHelpers.getIntField(target, "left");
                            int targetRight = XposedHelpers.getIntField(target, "right");
                            int targetTop = XposedHelpers.getIntField(target, "top");
                            int targetBottom = XposedHelpers.getIntField(target, "bottom");

                            if (left == 0 && top == 0 && right == 4 && bottom > 0
                                    && targetLeft >= 0 && targetRight > 4
                                    && targetRight <= columns
                                    && targetTop >= 0 && targetBottom <= bottom) {
                                param.args[1] = constructor.newInstance(0, 0, columns, bottom);
                            }
                        } catch (Throwable t) {
                            Util.log("portrait commit containment adjustment skipped: " + t);
                        }
                    }
                });
                count++;
            }
            if (count == 0) throw new NoSuchMethodException("GeometryKt.isContainedIn(IntRect,IntRect)");
            Util.log("portrait commit containment hook installed (" + count + " overloads)");
        } catch (Throwable t) {
            Util.log("portrait commit containment hook unavailable: " + t);
        }
    }

    private static boolean isGridCommitValidation() {
        String vmName = Stock.QS + "ui.panel.QuickPanelViewModelImpl";
        String sceneVmName = Stock.QS + "ui.panel.QuickSettingSceneViewModel";
        String storeName = Stock.QS + "ui.panel.GridStoreImpl";
        String reorderVmName = Stock.QS + "ui.panel.ReorderViewModelImpl";
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (vmName.equals(frame.getClassName())
                    && (frame.getMethodName().startsWith("commitAddTile")
                    || frame.getMethodName().contains("canDropOnPanel"))) {
                return true;
            }
            if (sceneVmName.equals(frame.getClassName())
                    && (frame.getMethodName().startsWith("commitDrop")
                    || frame.getMethodName().startsWith("commitResize")
                    || frame.getMethodName().contains("Resize")
                    || frame.getMethodName().contains("Drop"))) {
                return true;
            }
            if (storeName.equals(frame.getClassName()) && "checkInBound".equals(frame.getMethodName())) {
                return true;
            }
            if (reorderVmName.equals(frame.getClassName())) {
                return true;
            }
        }
        return false;
    }

    private static void widenGridStoreBounds(Object gridStore, Object panelStore, Method boxMethod) {
        if (gridStore == null || panelStore == null
                || !isPortraitConfiguration() || !isPortraitStore(panelStore)) return;
        int columns = Prefs.portraitColumns();
        if (columns <= 4) return;
        try {
            Object state = XposedHelpers.getObjectField(gridStore, "_currentGridSize");
            if (state == null) throw new IllegalStateException("GridStore current-size flow is null");
            Object oldSize = XposedHelpers.callMethod(state, "getValue");
            if (oldSize == null) throw new IllegalStateException("GridStore current-size value is null");
            long oldPacked = XposedHelpers.getLongField(oldSize, "packedValue");
            int oldColumns = (int) (oldPacked >> 32);
            int oldRows = (int) oldPacked;
            int rows = activePanelRows > 0 ? activePanelRows : oldRows;
            if (oldRows < 1 || rows < 1 || rows > 64) return;
            if (oldColumns == columns && oldRows == rows) return;

            Object widened = boxMethod.invoke(null, pack(columns, rows));
            XposedHelpers.callMethod(state, "setValue", widened);
            Object actual = XposedHelpers.callMethod(state, "getValue");
            if (actual == null || XposedHelpers.getLongField(actual, "packedValue") != pack(columns, rows)) {
                throw new IllegalStateException("GridStore bounds write did not persist " + columns + "x" + rows);
            }
            String stateText = oldColumns + "x" + oldRows + " -> " + columns + "x" + rows;
            if (!stateText.equals(lastGridSizeLog)) {
                lastGridSizeLog = stateText;
                Util.log("portrait GridStore bounds synchronized " + stateText);
            }
        } catch (Throwable t) {
            if (!boundsUpdateFailureLogged) {
                boundsUpdateFailureLogged = true;
                Util.log("portrait GridStore bounds update failed: " + t);
            }
        }
    }

    /** Track only portrait edits; landscape editing stays fully independent. */
    private static void hookEditMode(ClassLoader cl) {
        Class<?> vm = XposedHelpers.findClass(EDIT_MODE_VM, cl);
        XposedHelpers.findAndHookMethod(vm, "setEditMode", boolean.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                boolean entering = Boolean.TRUE.equals(param.args[0]);
                if (entering) {
                    boolean portrait = isPortraitConfiguration();
                    Object store = null;
                    try {
                        store = XposedHelpers.getObjectField(param.thisObject, "panelItemStore");
                        portrait = portrait && isPortraitStore(store);
                    } catch (Throwable ignored) {
                        portrait = false;
                    }
                    portraitEditSession = portrait;
                    if (portrait) {
                        activePanelRows = 0;
                        lastGridSizeLog = "";
                        // Normalize the actual item list before Samsung takes its edit snapshot.
                        // Keep the fallback list hook disabled during this synchronous update.
                        portraitEditing = true;
                        normalizeLayoutBeforeEdit(store);
                    }
                } else if (portraitEditSession) {
                    // End edit-time bypass; runtime coordinate width remains independent of
                    // the durable sidecar marker until Samsung confirms its DataStore write.
                    portraitEditing = false;
                    portraitEditSession = false;
                    activePanelRows = 0;
                }
            }
        });
        Util.log("portrait pre-edit layout normalization hook installed");
    }

    /**
     * Read the currently selected native tile list from Samsung's nested state flow.
     *
     * In the target One UI 8.5 DEX, PanelItemStoreImpl._qsPanelItems is a StateFlow whose
     * value is another MutableStateFlow<List<QSPanelItem>>. updateQsPanelItems(List) performs
     * this same two-level lookup before writing the inner flow. Reading only the outer flow
     * therefore returns a MutableStateFlow, not the tile list.
     */
    private static List<?> readCurrentPanelItems(Object panelStore) throws Exception {
        if (panelStore == null) throw new IllegalArgumentException("PanelItemStoreImpl is null");
        Object selectedItemsState = XposedHelpers.getObjectField(panelStore, "_qsPanelItems");
        if (selectedItemsState == null) {
            throw new IllegalStateException("PanelItemStoreImpl._qsPanelItems is null");
        }
        Object itemListState = XposedHelpers.callMethod(selectedItemsState, "getValue");
        if (itemListState == null) {
            throw new IllegalStateException("selected QS panel list StateFlow is null");
        }
        Object value = XposedHelpers.callMethod(itemListState, "getValue");
        if (!(value instanceof List)) {
            throw new IllegalStateException("selected QS panel StateFlow value is "
                    + (value == null ? "null" : value.getClass().getName()) + ", not List");
        }
        return (List<?>) value;
    }

    private static void normalizeLayoutBeforeEdit(Object panelStore) {
        if (panelStore == null) return;
        int columns = Prefs.portraitColumns();
        int sourceColumns = runtimeLayoutColumns;
        try {
            List<?> source = readCurrentPanelItems(panelStore);
            if (source.isEmpty()) {
                runtimeLayoutColumns = columns;
                Util.log("portrait empty panel uses " + columns
                        + " runtime columns; durable marker waits for Samsung DataStore");
                return;
            }

            List<Object> desired = null;
            if (columns != sourceColumns) desired = scaleLayout(source, sourceColumns, columns);
            List<?> current = desired == null ? source : desired;
            List<Object> withMultiSimSpan = applySpecialPanelSpans(current, columns);
            if (withMultiSimSpan != null) desired = withMultiSimSpan;

            if (desired == null) return;
            if (desired.size() != source.size()) {
                throw new IllegalStateException("normalizer did not return a complete list");
            }
            XposedHelpers.callMethod(panelStore, "updateQsPanelItems", desired);
            List<?> applied = readCurrentPanelItems(panelStore);
            if (!sameLayoutGeometry(applied, desired)) {
                throw new IllegalStateException("Samsung backing tile list did not retain normalized item geometry");
            }
            if (columns != sourceColumns) {
                runtimeLayoutColumns = columns;
                Util.log("portrait layout normalized in memory before edit snapshot: "
                        + sourceColumns + " -> " + columns + " columns (" + desired.size()
                        + " items); durable marker unchanged until Samsung DataStore commit");
            }
            if (withMultiSimSpan != null) {
                Util.log("Quick Tile Box / Multi-SIM special spans restored before edit snapshot");
            }
        } catch (Throwable t) {
            Util.log("pre-edit portrait normalization failed; previous coordinate marker retained: " + t);
        }
    }

    private static boolean isPortraitConfiguration() {
        try {
            Context app = AndroidAppHelper.currentApplication();
            return app != null && app.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_PORTRAIT;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPortraitStore(Object store) {
        // Samsung's reorder path can temporarily publish UNKNOWN while the device is still
        // physically/configurationally portrait. The resource configuration is authoritative
        // for this hook; an explicit LANDSCAPE store state still wins and remains untouched.
        if (!isPortraitConfiguration()) return false;
        try {
            Object state = XposedHelpers.getObjectField(store, "_currentScreenType");
            Object screen = XposedHelpers.callMethod(state, "getValue");
            return !"LANDSCAPE".equals(String.valueOf(screen));
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Coordinate width used by the persisted portrait layout; absent means stock's four. */
    private static int readLayoutColumns() {
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return 4;
            File file = new File(app.getFilesDir(), LAYOUT_COLUMNS_FILE);
            if (!file.isFile() || file.length() > 16) return 4;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                return GridColumns.clamp(Integer.parseInt(line == null ? "4" : line.trim()));
            }
        } catch (Throwable ignored) {
            return 4;
        }
    }

    /** Persist the coordinate width only after Samsung's DataStore edit has completed. */
    private static boolean writeLayoutColumns(int columns) {
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return false;
            File file = new File(app.getFilesDir(), LAYOUT_COLUMNS_FILE);
            File temp = new File(app.getFilesDir(), LAYOUT_COLUMNS_FILE + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp, false)) {
                out.write(String.valueOf(GridColumns.clamp(columns)).getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!temp.renameTo(file)) {
                temp.delete();
                Util.log("could not persist portrait layout column width");
                return false;
            }
            return true;
        } catch (Throwable t) {
            Util.log("portrait layout column marker write failed: " + t);
            return false;
        }
    }

    private static boolean isMultiSimPanelItem(Object item) {
        if (item == null) return false;
        try {
            Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
            return tile != null && (Stock.QS + "domain.model.items.MultiSimPreferredBar")
                    .equals(tile.getClass().getName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int findMultiSimSpanWidth(List<?> items) {
        if (items == null) return -1;
        for (Object item : items) {
            if (isMultiSimPanelItem(item)) {
                try {
                    return XposedHelpers.getIntField(item, "spanWidth");
                } catch (Throwable ignored) {
                    return -1;
                }
            }
        }
        return -1;
    }

    /**
     * MultiSIMPreferred is inserted by Samsung's dynamic-tile preprocessor as a 4-column item
     * and is not part of gridTiles_PORTRAIT. Keep its editable span in a small SystemUI-side
     * sidecar, independent of Samsung's static GridTileData list.
     */
    static int readMultiSimSpanWidth(int columns) {
        // Four columns is the untouched Samsung baseline. A wider-grid custom width must not
        // leak into the stock-width mode when the user switches the selector back to four.
        if (columns <= 4) return 4;
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null) return columns;
            File file = new File(app.getFilesDir(), MULTI_SIM_SPAN_FILE);
            if (!file.isFile() || file.length() > 24) return columns;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                if (line == null) return columns;
                String[] parts = line.trim().split(":", -1);
                if (parts.length != 2) return columns;
                int storedColumns = Integer.parseInt(parts[0]);
                int storedWidth = Integer.parseInt(parts[1]);
                if (storedColumns < 4 || storedColumns > 8 || storedWidth < 1
                        || storedWidth > storedColumns) return columns;
                return Math.max(1, Math.min(columns,
                        Math.round(storedWidth * (columns / (float) storedColumns))));
            }
        } catch (Throwable t) {
            Util.log("Multi-SIM saved span read skipped: " + t);
            return columns;
        }
    }

    private static boolean writeMultiSimSpanWidth(int columns, int width) {
        try {
            Context app = AndroidAppHelper.currentApplication();
            if (app == null || columns < 4 || columns > 8 || width < 1 || width > columns) {
                return false;
            }
            synchronized (MULTI_SIM_SPAN_LOCK) {
                File file = new File(app.getFilesDir(), MULTI_SIM_SPAN_FILE);
                File temp = new File(app.getFilesDir(), MULTI_SIM_SPAN_FILE + ".tmp");
                String value = columns + ":" + width;
                try (FileOutputStream out = new FileOutputStream(temp, false)) {
                    out.write(value.getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                }
                if (!temp.renameTo(file)) {
                    temp.delete();
                    Util.log("Multi-SIM custom span sidecar rename failed");
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            Util.log("Multi-SIM custom span sidecar write failed: " + t);
            return false;
        }
    }

    private static boolean isQuickTileBoxPanelItem(Object item) {
        if (item == null) return false;
        try {
            Object tile = XposedHelpers.getObjectField(item, "gridTileItem");
            return tile != null && (Stock.QS + "domain.model.items.QuickTileBox")
                    .equals(tile.getClass().getName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static List<Object> applySpecialPanelSpans(List<?> source, int columns) throws Exception {
        if (source == null || source.isEmpty()) return null;
        List<Object> result = null;
        for (int i = 0; i < source.size(); i++) {
            Object item = source.get(i);
            boolean multiSim = isMultiSimPanelItem(item);
            boolean tileBox = isQuickTileBoxPanelItem(item);
            if (!multiSim && !tileBox) continue;
            int targetWidth = multiSim ? readMultiSimSpanWidth(columns) : columns;
            int currentWidth = XposedHelpers.getIntField(item, "spanWidth");
            if (currentWidth == targetWidth) continue;
            long offset = XposedHelpers.getLongField(item, "spanOffset");
            int x = (int) (offset >> 32);
            int y = (int) offset;
            int height = Math.max(1, XposedHelpers.getIntField(item, "spanHeight"));
            if (result == null) result = new ArrayList<>(source);
            result.set(i, resized(item, Math.max(0, Math.min(columns - targetWidth, x)),
                    y, targetWidth, height));
        }
        return result;
    }

    /**
     * Verify the persisted model, not just the absence of an exception from updateQsPanelItems.
     * The sidecar width must never move forward unless Samsung's live StateFlow contains the
     * exact transformed coordinates and spans; otherwise a restart could scale the old layout
     * from the wrong source width.
     */
    private static boolean sameLayoutGeometry(List<?> actual, List<?> expected) {
        if (actual == null || expected == null || actual.size() != expected.size()) return false;
        for (int i = 0; i < expected.size(); i++) {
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
                    != XposedHelpers.getLongField(e, "spanOffset")) return false;
        }
        return true;
    }

    private static void resolveCopy(Class<?> itemClass) {
        for (Method method : itemClass.getDeclaredMethods()) {
            if (!method.getName().startsWith("copy-") || !method.getName().endsWith("$default")) continue;
            Class<?>[] p = method.getParameterTypes();
            if (p.length < 5 || p[0] != itemClass) continue;
            int span = -1;
            for (int i = 1; i + 2 < p.length; i++) {
                if (p[i] == int.class && p[i + 1] == int.class && p[i + 2] == long.class) {
                    span = i;
                    break;
                }
            }
            int mask = -1;
            for (int i = p.length - 1; i > span + 2; i--) {
                if (p[i] == int.class) {
                    mask = i;
                    break;
                }
            }
            if (span >= 1 && mask > span + 2) {
                method.setAccessible(true);
                copy = method;
                copySpanIdx = span;
                copyMaskIdx = mask;
                return;
            }
        }
    }

    private static Object zero(Class<?> type) {
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == boolean.class) return false;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        return null;
    }

    private static long pack(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }

    private static Object resized(Object item, int x, int y, int width, int height) throws Exception {
        Class<?>[] types = copy.getParameterTypes();
        Object[] args = new Object[types.length];
        args[0] = item;
        for (int i = 1; i < types.length; i++) args[i] = zero(types[i]);
        args[copySpanIdx] = width;
        args[copySpanIdx + 1] = height;
        args[copySpanIdx + 2] = pack(x, y);
        args[copyMaskIdx] = ~((1 << (copySpanIdx - 1))
                | (1 << copySpanIdx)
                | (1 << (copySpanIdx + 1)));
        return copy.invoke(null, args);
    }

    private static final class Item {
        final Object source;
        final int index;
        final int x, y, width, height;
        final boolean alreadyExpanded;

        Item(Object source, int index, int sourceColumns) {
            this.source = source;
            this.index = index;
            long offset = XposedHelpers.getLongField(source, "spanOffset");
            this.x = (int) (offset >> 32);
            this.y = (int) offset;
            this.width = Math.max(1, XposedHelpers.getIntField(source, "spanWidth"));
            this.height = Math.max(1, XposedHelpers.getIntField(source, "spanHeight"));
            this.alreadyExpanded = x < 0 || x + width > sourceColumns;
        }
    }

    private static final class Grid {
        final int columns;
        final List<boolean[]> occupied = new ArrayList<>();

        Grid(int columns) { this.columns = columns; }

        boolean free(int x, int y, int width, int height) {
            if (x < 0 || y < 0 || width < 1 || x + width > columns || height < 1) return false;
            for (int row = y; row < y + height && row < occupied.size(); row++) {
                for (int col = x; col < x + width; col++) {
                    if (occupied.get(row)[col]) return false;
                }
            }
            return true;
        }

        void place(int x, int y, int width, int height) {
            while (occupied.size() < y + height) occupied.add(new boolean[columns]);
            for (int row = y; row < y + height; row++) {
                for (int col = x; col < x + width; col++) occupied.get(row)[col] = true;
            }
        }
    }

    private static int[] nearestFree(Grid grid, int preferredX, int preferredY, int width, int height) {
        int targetX = Math.max(0, Math.min(grid.columns - width, preferredX));
        int targetY = Math.max(0, preferredY);
        for (int row = targetY; ; row++) {
            for (int distance = 0; distance < grid.columns; distance++) {
                int right = targetX + distance;
                if (right + width <= grid.columns && grid.free(right, row, width, height)) {
                    return new int[]{right, row};
                }
                int left = targetX - distance;
                if (distance != 0 && left >= 0 && grid.free(left, row, width, height)) {
                    return new int[]{left, row};
                }
            }
        }
    }

    /** Scale the persisted grid geometry without discarding x/y or control-specific spans. */
    private static List<Object> scaleLayout(List<?> source, int sourceColumns, int columns) throws Exception {
        if (source == null || source.isEmpty()) return null;
        if (sourceColumns == columns) return null;

        float ratio = columns / (float) sourceColumns;
        List<Item> items = new ArrayList<>(source.size());
        for (int i = 0; i < source.size(); i++) items.add(new Item(source.get(i), i, sourceColumns));
        // Reserve entries which already use expanded coordinates first, then place legacy items.
        items.sort(Comparator.comparingInt((Item i) -> i.alreadyExpanded ? 0 : 1)
                .thenComparingInt(i -> i.y).thenComparingInt(i -> i.x).thenComparingInt(i -> i.index));

        Grid grid = new Grid(columns);
        Object[] result = new Object[source.size()];
        for (Item item : items) {
            int width = item.alreadyExpanded
                    ? Math.max(1, Math.min(columns, item.width))
                    : Math.max(1, Math.min(columns, Math.round(item.width * ratio)));
            // item.source is QSPanelItem; inspect its wrapped gridTileItem for the special
            // outer Tile Box. Its inner button grid retains Samsung's independent layout.
            if (isQuickTileBoxPanelItem(item.source)) width = columns;
            int x = item.alreadyExpanded ? item.x : Math.round(item.x * ratio);
            x = Math.max(0, Math.min(columns - width, x));
            int y = Math.max(0, item.y);
            int height = item.height;
            int[] position = nearestFree(grid, x, y, width, height);
            grid.place(position[0], position[1], width, height);
            result[item.index] = resized(item.source, position[0], position[1], width, height);
        }
        return new ArrayList<>(Arrays.asList(result));
    }

    private PortraitGrid() {}
}
