package io.github.hyeokyoo.tabqp;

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

    static int portraitColumns() {
        if (!loaded) {
            synchronized (Prefs.class) {
                if (!loaded) {
                    int value = GridColumns.DEFAULT;
                    try {
                        XSharedPreferences preferences = new XSharedPreferences(PKG, NAME);
                        preferences.makeWorldReadable();
                        preferences.reload();
                        value = GridColumns.clamp(
                                preferences.getInt(KEY_PORTRAIT_COLUMNS, GridColumns.DEFAULT));
                    } catch (Throwable ignored) {
                        value = GridColumns.DEFAULT;
                    }
                    portraitColumns = value;
                    loaded = true;
                }
            }
        }
        return portraitColumns;
    }

    private Prefs() {}
}
