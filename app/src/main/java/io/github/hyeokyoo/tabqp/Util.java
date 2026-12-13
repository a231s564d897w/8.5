package io.github.hyeokyoo.tabqp;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Small helpers used by the portrait Quick Settings hooks. */
final class Util {
    private static final String TAG = "S10eQSGrid";

    static void log(String message) {
        XposedBridge.log(TAG + ": " + message);
    }

    /** System property value, or an empty string when unset or unreadable. */
    static String sysProp(String key) {
        try {
            Object value = XposedHelpers.callStaticMethod(
                    Class.forName("android.os.SystemProperties"), "get", key, "");
            return value == null ? "" : (String) value;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private Util() {
    }
}
