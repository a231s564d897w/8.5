package io.github.hyeokyoo.tabqp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.TimeUnit;

/** Minimal settings surface: one portrait width selector and an explicit SystemUI restart. */
public final class SettingsActivity extends Activity {
    private SharedPreferences preferences;
    private boolean preferenceBridgeAvailable;
    private TextView selectedWidth;
    private TextView bridgeStatus;

    // SharedPreferences holds listeners weakly, so keep this listener as an Activity field.
    private final SharedPreferences.OnSharedPreferenceChangeListener readableKeeper =
            (prefs, key) -> makePrefsReadable();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        initPreferences();
        buildContent();
        refreshState();
    }

    private void initPreferences() {
        try {
            preferences = getSharedPreferences(Prefs.NAME, Context.MODE_WORLD_READABLE);
            preferenceBridgeAvailable = true;
        } catch (Throwable ignored) {
            preferences = getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
            preferenceBridgeAvailable = isPrefsDirectoryRedirected();
            if (preferenceBridgeAvailable) {
                makePrefsReadable();
                preferences.registerOnSharedPreferenceChangeListener(readableKeeper);
            }
        }
    }

    private File prefsFile() throws ReflectiveOperationException {
        return (File) Context.class
                .getMethod("getSharedPreferencesPath", String.class)
                .invoke(this, Prefs.NAME);
    }

    private boolean isPrefsDirectoryRedirected() {
        try {
            String prefsPath = prefsFile().getCanonicalPath();
            String appPath = getDataDir().getCanonicalPath();
            return !prefsPath.startsWith(appPath + File.separator);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void makePrefsReadable() {
        try {
            File file = prefsFile();
            File parent = file.getParentFile();
            if (parent != null) {
                parent.setReadable(true, false);
                parent.setExecutable(true, false);
            }
            if (file.isFile()) file.setReadable(true, false);
        } catch (Throwable ignored) {
            preferenceBridgeAvailable = false;
        }
    }

    private int selectedColumns() {
        return GridColumns.clamp(
                preferences.getInt(Prefs.KEY_PORTRAIT_COLUMNS, GridColumns.DEFAULT));
    }

    private void buildContent() {
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(22);
        root.addView(title);

        TextView description = new TextView(this);
        description.setText(R.string.settings_description);
        description.setTextSize(14);
        LinearLayout.LayoutParams descriptionParams =
                new LinearLayout.LayoutParams(-1, -2);
        descriptionParams.topMargin = dp(8);
        root.addView(description, descriptionParams);

        selectedWidth = new TextView(this);
        selectedWidth.setTextSize(16);
        LinearLayout.LayoutParams widthParams =
                new LinearLayout.LayoutParams(-1, -2);
        widthParams.topMargin = dp(24);
        root.addView(selectedWidth, widthParams);

        Button choose = new Button(this);
        choose.setText(R.string.action_choose_columns);
        choose.setOnClickListener(this::showColumnChoices);
        root.addView(choose, fullWidth());

        bridgeStatus = new TextView(this);
        bridgeStatus.setTextSize(12);
        LinearLayout.LayoutParams statusParams =
                new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(12);
        root.addView(bridgeStatus, statusParams);

        Button restart = new Button(this);
        restart.setText(R.string.action_restart_systemui);
        restart.setOnClickListener(view -> confirmRestartSystemUi());
        LinearLayout.LayoutParams restartParams = fullWidth();
        restartParams.topMargin = dp(22);
        root.addView(restart, restartParams);

        setContentView(root);
    }

    private void showColumnChoices(View anchor) {
        final int[] values = {4, 5, 6, 7, 8};
        String[] labels = {"4", "5", "6", "7", "8"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_columns_title)
                .setSingleChoiceItems(labels, selectedColumns() - GridColumns.MIN,
                        (dialog, which) -> {
                            int value = values[which];
                            boolean saved = preferences.edit()
                                    .putInt(Prefs.KEY_PORTRAIT_COLUMNS, value)
                                    .commit();
                            if (preferenceBridgeAvailable) makePrefsReadable();
                            if (!saved) {
                                Toast.makeText(this, R.string.toast_save_failed,
                                        Toast.LENGTH_LONG).show();
                            }
                            refreshState();
                            dialog.dismiss();
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void refreshState() {
        selectedWidth.setText(getString(R.string.selected_columns, selectedColumns()));
        bridgeStatus.setText(preferenceBridgeAvailable
                ? R.string.preferences_shared_status
                : R.string.preferences_local_status);
    }

    private void confirmRestartSystemUi() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.restart_confirm_title)
                .setMessage(R.string.restart_confirm_message)
                .setPositiveButton(R.string.action_restart_now,
                        (dialog, which) -> restartSystemUi())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void restartSystemUi() {
        Toast.makeText(this, R.string.toast_restarting_systemui,
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            boolean success = false;
            Process process = null;
            try {
                process = new ProcessBuilder("su", "-c",
                        "killall com.android.systemui || kill $(pidof com.android.systemui)")
                        .redirectErrorStream(true)
                        .start();
                success = process.waitFor(7, TimeUnit.SECONDS)
                        && process.exitValue() == 0;
            } catch (Throwable ignored) {
                success = false;
            } finally {
                if (process != null && process.isAlive()) process.destroyForcibly();
            }
            final boolean result = success;
            runOnUiThread(() -> Toast.makeText(this,
                    result ? R.string.toast_restart_requested : R.string.toast_restart_failed,
                    result ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show());
        }, "QSGrid-SystemUI-Restart").start();
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
