package io.github.hyeokyoo.tabqp;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** SystemUI entry point for the focused portrait Quick Settings implementation. */
public final class MainHook implements IXposedHookLoadPackage {
    private static final AtomicBoolean LOADED = new AtomicBoolean(false);
    private static final AtomicBoolean PREFS_LATCHED = new AtomicBoolean(false);
    private static final String VERIFIED_APPLICATION_CLASS =
            "com.android.systemui.application.impl.SystemUIApplicationImpl";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Stock.SYSTEMUI.equals(lpparam.packageName)
                || !Stock.SYSTEMUI.equals(lpparam.processName)) {
            return;
        }
        if (!LOADED.compareAndSet(false, true)) return;

        if (SafeMode.isCrashLoop(lpparam.appInfo)) {
            Util.log("safe mode active; skipping portrait Quick Settings hooks");
            return;
        }

        Util.log("portrait Quick Settings hooks starting; preferences will latch after Application onCreate");

        String applicationClass = lpparam.appInfo == null ? null : lpparam.appInfo.className;
        if (applicationClass == null || applicationClass.trim().isEmpty()) {
            applicationClass = VERIFIED_APPLICATION_CLASS;
        }
        final String resolvedApplicationClass = applicationClass;
        try {
            XposedHelpers.findAndHookMethod(resolvedApplicationClass,
                    lpparam.classLoader, "onCreate", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!PREFS_LATCHED.compareAndSet(false, true)) return;
                            int selected = Prefs.portraitColumns();
                            PortraitQuickSettingsHooks.maybeLogBuildInfo();
                            Util.log("SystemUI Application preferences latched after onCreate; class="
                                    + resolvedApplicationClass + " selected width=" + selected);
                        }
                    });
            Util.log("SystemUI Application onCreate latch hook installed: " + resolvedApplicationClass);
        } catch (Throwable t) {
            Util.log("SystemUI Application onCreate preference latch hook unavailable for "
                    + resolvedApplicationClass + ": " + t);
        }

        try {
            PortraitQuickSettingsHooks.install(lpparam.classLoader);
        } catch (Throwable t) {
            Util.log("portrait grid/editor hook installation failed safely: " + t);
        }

        try {
            PortraitResizeHooks.install(lpparam.classLoader);
        } catch (Throwable t) {
            Util.log("portrait resize hook installation failed safely: " + t);
        }

        Util.log("portrait Quick Settings hook installation sequence finished; device behavior requires verification");
    }
}
