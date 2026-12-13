package io.github.hyeokyoo.tabqp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.TimeUnit;

/** Phone-sized settings for the S10e portrait Quick Settings grid only. */
public final class SettingsActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int ACCENT = 0xFF3978E8;
    private static final int TEXT = 0xFF202127;
    private static final int MUTED = 0xFF666A73;

    private SharedPreferences prefs;
    private boolean preferencesAvailable;
    private boolean pendingRestart;
    private boolean refreshingColumns;
    private TextView status;
    private TextView selectedSummary;
    private RadioGroup columnsGroup;

    private final SharedPreferences.OnSharedPreferenceChangeListener readableKeeper =
            (shared, key) -> makePrefsReadable();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        openPreferences();
        buildScreen();
        refreshScreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs != null) {
            try {
                prefs.getAll();
                refreshScreen();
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

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFFF5F5F8);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(28), dp(22), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(MATCH, WRAP));

        TextView title = text(getString(R.string.app_name), 26, TEXT, true);
        page.addView(title);

        TextView subtitle = text(getString(R.string.settings_subtitle), 14, MUTED, false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        subtitleParams.topMargin = dp(6);
        page.addView(subtitle, subtitleParams);

        status = text("", 13, MUTED, false);
        status.setPadding(dp(14), dp(12), dp(14), dp(12));
        status.setBackground(roundRect(0xFFE8ECF4, dp(14)));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        statusParams.topMargin = dp(22);
        page.addView(status, statusParams);

        TextView section = text(getString(R.string.pref_portrait_columns_title), 18, TEXT, true);
        LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        sectionParams.topMargin = dp(28);
        page.addView(section, sectionParams);

        TextView explanation = text(
                getString(R.string.pref_portrait_columns_desc), 14, MUTED, false);
        LinearLayout.LayoutParams explanationParams =
                new LinearLayout.LayoutParams(MATCH, WRAP);
        explanationParams.topMargin = dp(6);
        page.addView(explanation, explanationParams);

        columnsGroup = new RadioGroup(this);
        columnsGroup.setOrientation(RadioGroup.HORIZONTAL);
        columnsGroup.setGravity(Gravity.CENTER);
        columnsGroup.setPadding(0, dp(14), 0, dp(8));
        for (int columns = GridColumns.MIN; columns <= GridColumns.MAX; columns++) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setTag(columns);
            option.setText(String.valueOf(columns));
            option.setTextSize(16);
            option.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(dp(52));
            option.setButtonTintList(new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{ACCENT, MUTED}));
            RadioGroup.LayoutParams optionParams =
                    new RadioGroup.LayoutParams(0, dp(54), 1f);
            optionParams.setMargins(dp(2), 0, dp(2), 0);
            columnsGroup.addView(option, optionParams);
        }
        page.addView(columnsGroup, new LinearLayout.LayoutParams(MATCH, WRAP));

        selectedSummary = text("", 14, ACCENT, true);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        summaryParams.topMargin = dp(4);
        page.addView(selectedSummary, summaryParams);

        columnsGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (refreshingColumns) return;
            View checked = group.findViewById(checkedId);
            if (checked == null || !(checked.getTag() instanceof Integer)) return;
            saveColumns((Integer) checked.getTag());
        });

        Button reset = new Button(this);
        reset.setText(R.string.action_reset_columns);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        resetParams.topMargin = dp(18);
        page.addView(reset, resetParams);
        reset.setOnClickListener(v -> saveColumns(GridColumns.DEFAULT));

        Button restart = new Button(this);
        restart.setText(R.string.action_restart_systemui);
        LinearLayout.LayoutParams restartParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        restartParams.topMargin = dp(8);
        page.addView(restart, restartParams);
        restart.setOnClickListener(v -> confirmRestart());

        TextView note = text(getString(R.string.scope_note), 12, MUTED, false);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(MATCH, WRAP);
        noteParams.topMargin = dp(22);
        page.addView(note, noteParams);

        setContentView(scroll);
    }

    private void refreshScreen() {
        int selected = currentColumns();
        if (columnsGroup != null) {
            refreshingColumns = true;
            for (int i = 0; i < columnsGroup.getChildCount(); i++) {
                View child = columnsGroup.getChildAt(i);
                if (child instanceof RadioButton && ((Integer) child.getTag()) == selected) {
                    ((RadioButton) child).setChecked(true);
                    break;
                }
            }
            refreshingColumns = false;
        }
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
            toast(R.string.preferences_unavailable);
            refreshScreen();
            return;
        }
        boolean saved = prefs.edit()
                .putInt(Prefs.KEY_PORTRAIT_COLUMNS, GridColumns.clamp(columns))
                .commit();
        if (!saved) {
            toast(R.string.pref_save_failed);
            refreshScreen();
            return;
        }
        makePrefsReadable();
        pendingRestart = true;
        toast(R.string.pref_saved);
        refreshScreen();
    }

    private void confirmRestart() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.restart_confirm_title)
                .setMessage(R.string.restart_confirm_msg)
                .setPositiveButton(R.string.action_restart_now,
                        (dialog, which) -> restartSystemUi())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void restartSystemUi() {
        toast(R.string.toast_restarting_systemui);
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
                    toast(R.string.toast_restart_requested);
                } else {
                    toast(R.string.toast_restart_failed);
                }
                refreshScreen();
            });
        }, "TabQP-SystemUI-Restart").start();
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return view;
    }

    private android.graphics.drawable.GradientDrawable roundRect(int color, int radius) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private void toast(int textResource) {
        Toast.makeText(this, textResource, Toast.LENGTH_SHORT).show();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
