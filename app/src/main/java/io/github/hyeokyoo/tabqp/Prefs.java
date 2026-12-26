package io.github.hyeokyoo.tabqp;

import android.app.AndroidAppHelper;

import de.robv.android.xposed.XSharedPreferences;

/**
 * Read-only SystemUI snapshot of the portrait grid preference.
 *
 * Settings changes are intentionally applied only after the user restarts SystemUI.
 * Re-reading XSharedPreferences on a hot timer allowed the selected width to change
 * halfway through one edit/persistence transaction while the runtime coordinate marker
 * still described the previous width.
 */
final class Prefs {
    static final String PKG = "io.github.hyeokyoo.tabqp";
    static final String NAME = "tabqp_prefs";
    static final String KEY_PORTRAIT_COLUMNS = "portrait_columns";

    private static volatile boolean loaded;
    private static volatile int portraitColumns = GridColumns.DEFAULT;
    private static volatile int diskColumns = -1;

    static int portraitColumns() {
        // handleLoadPackage runs before AndroidAppHelper exposes the application context.
        // Do not latch the fallback width during that early phase.
        if (!loaded && AndroidAppHelper.currentApplication() == null) return GridColumns.DEFAULT;
        if (!loaded) {
            synchronized (Prefs.class) {
                if (!loaded) {
                    if (AndroidAppHelper.currentApplication() == null) return GridColumns.DEFAULT;
                    int value = GridColumns.DEFAULT;
                    try {
                        XSharedPreferences preferences = new XSharedPreferences(PKG, NAME);
                        preferences.makeWorldReadable();
                        preferences.reload();
                        boolean hasKey = preferences.getAll().containsKey(KEY_PORTRAIT_COLUMNS);
                        diskColumns = hasKey
                                ? GridColumns.clamp(preferences.getInt(KEY_PORTRAIT_COLUMNS, GridColumns.DEFAULT))
                                : -1;
                        value = diskColumns > 0 ? diskColumns : GridColumns.DEFAULT;
                    } catch (Throwable ignored) {
                        diskColumns = -1;
                        value = GridColumns.DEFAULT;
                    }
                    portraitColumns = value;
                    loaded = true;
                }
            }
        }
        return portraitColumns;
    }

    static String diskColumnsLabel() {
        return diskColumns > 0 ? String.valueOf(diskColumns) : "MISSING";
    }

    private Prefs() {}
}
