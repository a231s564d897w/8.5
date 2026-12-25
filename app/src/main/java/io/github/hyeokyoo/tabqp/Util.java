package io.github.hyeokyoo.tabqp;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Minimal logging and system-property helpers shared by the SystemUI hooks. */
final class Util {
    private static final String TAG = "QSGrid";

    static void log(String message) {
        XposedBridge.log(TAG + ": " + message);
    }

    static String sysProp(String key) {
        try {
            Object value = XposedHelpers.callStaticMethod(
                    Class.forName("android.os.SystemProperties"), "get", key, "");
            return value == null ? "" : (String) value;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private Util() {}
}
