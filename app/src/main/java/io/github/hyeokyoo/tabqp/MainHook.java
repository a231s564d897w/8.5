package io.github.hyeokyoo.tabqp;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Minimal module entry point. Only the main SystemUI process is eligible for QS hooks.
 * Feature hooks are added in separately tested implementation phases.
 */
public final class MainHook implements IXposedHookLoadPackage {
    private static final AtomicBoolean LOADED = new AtomicBoolean(false);

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Stock.SYSTEMUI.equals(lpparam.packageName)
                || !Stock.SYSTEMUI.equals(lpparam.processName)) {
            return;
        }
        if (!LOADED.compareAndSet(false, true)) return;

        if (SafeMode.isCrashLoop(lpparam.appInfo)) {
            Util.log("safe mode active; skipping QS hook installation");
            return;
        }

        Util.log("main SystemUI process accepted; configured portrait width="
                + Prefs.portraitColumns()
                + "; focused QS hook implementation is being rebuilt");
    }
}
