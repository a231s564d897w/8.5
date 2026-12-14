package io.github.hyeokyoo.tabqp;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * S10e / One UI 8.5 entry point.
 *
 * The module deliberately changes only the portrait Quick Settings grid and its resize limits.
 * Samsung remains responsible for tile ordering, edit transactions, persistence, and rollback.
 */
public final class MainHook implements IXposedHookLoadPackage {
    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private interface Installer {
        void install() throws Throwable;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Stock.SYSTEMUI.equals(lpparam.packageName)
                || !Stock.SYSTEMUI.equals(lpparam.processName)) {
            return;
        }

        if (!INSTALLED.compareAndSet(false, true)) return;

        if (SafeMode.isCrashLoop(lpparam.appInfo)) return;

        ClassLoader classLoader = lpparam.classLoader;
        if (XposedHelpers.findClassIfExists(Stock.STORE, classLoader) == null) {
            Util.log("unsupported SystemUI build: missing " + Stock.STORE
                    + "; no Quick Settings hooks installed");
            return;
        }

        Util.log("S10e portrait Quick Settings module loaded");

        // These hooks form one feature. If the grid/persistence contract is unavailable,
        // do not leave resize limits active against an unmodified four-column panel.
        install("PortraitGrid", () -> {
            PortraitGrid.install(classLoader);
            PortraitResizeLimits.install(classLoader);
        });
    }

    private static void install(String name, Installer installer) {
        try {
            installer.install();
        } catch (Throwable error) {
            Util.log(name + " failed: " + error);
        }
    }
}
