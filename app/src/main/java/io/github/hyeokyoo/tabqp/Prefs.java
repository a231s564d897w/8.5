package io.github.hyeokyoo.tabqp;

import android.os.SystemClock;

import de.robv.android.xposed.XSharedPreferences;

/** Read-only SystemUI access to the single user preference via LSPosed/Vector sharing. */
final class Prefs {
    static final String PKG = "io.github.hyeokyoo.tabqp";
    static final String NAME = "tabqp_prefs";
    static final String KEY_PORTRAIT_COLUMNS = "portrait_columns";

    private static final long RELOAD_INTERVAL_MS = 250L;
    private static volatile XSharedPreferences shared;
    private static volatile long lastReloadAt;

    private static XSharedPreferences preferences() {
        XSharedPreferences current = shared;
        if (current == null) {
            synchronized (Prefs.class) {
                current = shared;
                if (current == null) {
                    current = new XSharedPreferences(PKG, NAME);
                    current.makeWorldReadable();
                    current.reload();
                    shared = current;
                    lastReloadAt = SystemClock.uptimeMillis();
                }
            }
            return current;
        }

        long now = SystemClock.uptimeMillis();
        if (now - lastReloadAt >= RELOAD_INTERVAL_MS) {
            lastReloadAt = now;
            try {
                if (current.hasFileChanged()) current.reload();
            } catch (Throwable ignored) {
                // Retain the last successfully loaded preference snapshot.
            }
        }
        return current;
    }

    static int portraitColumns() {
        try {
            return GridColumns.clamp(
                    preferences().getInt(KEY_PORTRAIT_COLUMNS, GridColumns.DEFAULT));
        } catch (Throwable t) {
            return GridColumns.DEFAULT;
        }
    }

    private Prefs() {}
}
