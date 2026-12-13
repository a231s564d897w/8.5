package io.github.hyeokyoo.tabqp;

import android.os.SystemClock;

import de.robv.android.xposed.XSharedPreferences;

/** Read-only SystemUI preference access through LSPosed/Vector xposedsharedprefs. */
final class Prefs {
    static final String PKG = "io.github.hyeokyoo.tabqp";
    static final String NAME = "tabqp_prefs";
    static final String KEY_PORTRAIT_COLUMNS = "portrait_columns";
    static final int DEFAULT_PORTRAIT_COLUMNS = GridColumns.DEFAULT;

    private static final long RELOAD_INTERVAL_MS = 150L;
    private static volatile XSharedPreferences sharedPreferences;
    private static volatile long lastReloadAt;

    private static XSharedPreferences get() {
        XSharedPreferences prefs = sharedPreferences;
        if (prefs == null) {
            synchronized (Prefs.class) {
                prefs = sharedPreferences;
                if (prefs == null) {
                    prefs = new XSharedPreferences(PKG, NAME);
                    prefs.makeWorldReadable();
                    sharedPreferences = prefs;
                    lastReloadAt = SystemClock.uptimeMillis();
                }
            }
            return prefs;
        }

        long now = SystemClock.uptimeMillis();
        if (now - lastReloadAt >= RELOAD_INTERVAL_MS) {
            lastReloadAt = now;
            try {
                if (prefs.hasFileChanged()) prefs.reload();
            } catch (Throwable ignored) {
            }
        }
        return prefs;
    }

    /** Defaults to Samsung's stock four-column grid when the preference is absent or unreadable. */
    static int portraitColumns() {
        try {
            return GridColumns.clamp(
                    get().getInt(KEY_PORTRAIT_COLUMNS, DEFAULT_PORTRAIT_COLUMNS));
        } catch (Throwable ignored) {
            return DEFAULT_PORTRAIT_COLUMNS;
        }
    }

    private Prefs() {
    }
}
