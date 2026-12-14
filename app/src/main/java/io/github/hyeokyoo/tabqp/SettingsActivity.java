package io.github.hyeokyoo.tabqp;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.util.concurrent.TimeUnit;

/**
 * Phone-sized Material 3 settings for the S10e portrait Quick Settings grid only.
 * Preference handling is unchanged from earlier releases; only the presentation is new.
 */
public final class SettingsActivity extends AppCompatActivity {
    private static final int[] COLUMN_BUTTON_IDS = {
            R.id.cols_4, R.id.cols_5, R.id.cols_6, R.id.cols_7, R.id.cols_8
    };

    private SharedPreferences prefs;
    private boolean preferencesAvailable;
    private boolean pendingRestart;
    private boolean refreshingColumns;
    private View root;
    private TextView status;
    private TextView selectedSummary;
    private GridPreviewView preview;
    private MaterialButtonToggleGroup columnsGroup;

    private final SharedPreferences.OnSharedPreferenceChangeListener readableKeeper =
            (shared, key) -> makePrefsReadable();

    @Override
    protected void onCreate(Bundle state) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(state);
        openPreferences();
        setContentView(R.layout.activity_settings);
        bindScreen();
        refreshScreen(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs != null) {
            try {
                prefs.getAll();
                refreshScreen(false);
            } catch (Throwable ignored) {
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void openPreferences() {
        try {
            prefs = getSharedPreferences(Prefs.NAME, Context.MODE_WORLD_READABLE);
            preferencesAvailable = true;
        } catch (Throwable worldReadableDenied) {
            try {
                prefs = getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
                preferencesAvailable = isPrefsDirRedirected();
                if (preferencesAvailable) {
                    makePrefsReadable();
                    prefs.registerOnSharedPreferenceChangeListener(readableKeeper);
                }
            } catch (Throwable failure) {
                preferencesAvailable = false;
            }
        }
    }

    private File preferencesFile() throws ReflectiveOperationException {
        return (File) Context.class
                .getMethod("getSharedPreferencesPath", String.class)
                .invoke(this, Prefs.NAME);
    }

    private boolean isPrefsDirRedirected() {
        try {
            return !preferencesFile().getCanonicalPath()
                    .startsWith(getDataDir().getCanonicalPath());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void makePrefsReadable() {
        try {
            File file = preferencesFile();
            File directory = file.getParentFile();
            if (directory != null) {
                directory.setReadable(true, false);
                directory.setExecutable(true, false);
            }
            if (file.exists()) file.setReadable(true, false);
        } catch (Throwable ignored) {
        }
    }

    private void bindScreen() {
        root = findViewById(R.id.root);
        status = findViewById(R.id.status);
        selectedSummary = findViewById(R.id.selected_summary);
        preview = findViewById(R.id.preview);
        columnsGroup = findViewById(R.id.columns_group);

        // Targeting Android 15+ draws edge to edge: keep content clear of the system bars.
        final View scroll = findViewById(R.id.scroll);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            scroll.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        for (int i = 0; i < COLUMN_BUTTON_IDS.length; i++) {
            int columns = GridColumns.MIN + i;
            View button = findViewById(COLUMN_BUTTON_IDS[i]);
            button.setTag(columns);
            button.setContentDescription(getString(R.string.a11y_columns_option, columns));
        }

        columnsGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (refreshingColumns || !isChecked) return;
            View checked = group.findViewById(checkedId);
            if (checked == null || !(checked.getTag() instanceof Integer)) return;
            saveColumns((Integer) checked.getTag());
        });

        findViewById(R.id.action_reset).setOnClickListener(
                v -> saveColumns(GridColumns.DEFAULT));
        findViewById(R.id.action_restart).setOnClickListener(v -> confirmRestart());
    }

    private void refreshScreen(boolean animatePreview) {
        int selected = currentColumns();
        if (columnsGroup != null) {
            refreshingColumns = true;
            columnsGroup.check(COLUMN_BUTTON_IDS[selected - GridColumns.MIN]);
            refreshingColumns = false;
        }
        if (preview != null) preview.setColumns(selected, animatePreview);
        if (selectedSummary != null) {
            selectedSummary.setText(getString(R.string.selected_columns, selected));
        }
        if (status != null) {
            status.setText(preferencesAvailable
                    ? (pendingRestart ? getString(R.string.restart_pending)
                                      : getString(R.string.preferences_ready))
                    : getString(R.string.preferences_unavailable));
        }
    }

    private int currentColumns() {
        if (prefs == null) return GridColumns.DEFAULT;
        try {
            return GridColumns.clamp(prefs.getInt(
                    Prefs.KEY_PORTRAIT_COLUMNS, GridColumns.DEFAULT));
        } catch (Throwable ignored) {
            return GridColumns.DEFAULT;
        }
    }

    private void saveColumns(int columns) {
        if (prefs == null || !preferencesAvailable) {
            message(R.string.preferences_unavailable, false);
            refreshScreen(false);
            return;
        }
        boolean saved = prefs.edit()
                .putInt(Prefs.KEY_PORTRAIT_COLUMNS, GridColumns.clamp(columns))
                .commit();
        if (!saved) {
            message(R.string.pref_save_failed, false);
            refreshScreen(false);
            return;
        }
        makePrefsReadable();
        pendingRestart = true;
        refreshScreen(true);
        message(R.string.pref_saved, true);
    }

    private void confirmRestart() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.restart_confirm_title)
                .setMessage(R.string.restart_confirm_msg)
                .setPositiveButton(R.string.action_restart_now,
                        (dialog, which) -> restartSystemUi())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void restartSystemUi() {
        message(R.string.toast_restarting_systemui, false);
        new Thread(() -> {
            boolean success = false;
            try {
                Process process = new ProcessBuilder("su", "-c",
                        "killall com.android.systemui || kill $(pidof com.android.systemui)")
                        .redirectErrorStream(true)
                        .start();
                success = process.waitFor(10, TimeUnit.SECONDS)
                        && process.exitValue() == 0;
            } catch (Throwable ignored) {
            }
            final boolean restarted = success;
            runOnUiThread(() -> {
                if (restarted) {
                    pendingRestart = false;
                    message(R.string.toast_restart_requested, false);
                } else {
                    message(R.string.toast_restart_failed, false);
                }
                refreshScreen(false);
            });
        }, "TabQP-SystemUI-Restart").start();
    }

    /** Snackbar replaces toasts; after a save it offers the restart that applies the change. */
    private void message(int textResource, boolean offerRestart) {
        if (root == null || isFinishing()) return;
        Snackbar snackbar = Snackbar.make(root, textResource, Snackbar.LENGTH_LONG);
        if (offerRestart) {
            snackbar.setAction(R.string.action_restart_now, v -> confirmRestart());
        }
        snackbar.show();
    }
}
