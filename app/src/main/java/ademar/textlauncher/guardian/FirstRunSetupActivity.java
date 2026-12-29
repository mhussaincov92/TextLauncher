package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class FirstRunSetupActivity extends Activity {
    private static final int HOME_REQUEST = 4101;
    private static final int WELCOME = 0, ACCESSIBILITY = 1, PIN = 2, APPS = 3,
            WEBSITES = 4, DAILY_TIME = 5, REVIEW = 6;

    private GuardianPreferences preferences;
    private GuardianUsageStatsReader usageStats;
    private boolean refreshWhenResumed;
    private boolean roleRedirected;
    private EditText pinField, pinConfirmField, websitesField, minutesField;
    private CheckBox dailyLimitCheck;
    private Button usageSettingsButton;

    private static final class AppChoice {
        final String packageName;
        final String label;
        AppChoice(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = new GuardianPreferences(this);
        // The setup wizard belongs only to the Child installation. Resolve the
        // role before creating a Usage Access reader or touching wizard state.
        if (!ensureChildRole()) {
            return;
        }
        usageStats = new GuardianUsageStatsReader(this);
        refreshStage();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Recheck after returning from Android Settings; a stale wizard must
        // never continue if the installation role is no longer Child.
        if (preferences == null || !ensureChildRole()) {
            return;
        }
        if (refreshWhenResumed) {
            refreshWhenResumed = false;
            refreshStage();
            render();
        }
    }

    private boolean ensureChildRole() {
        if (roleRedirected) {
            return false;
        }
        GuardianInstallRole.Role role = preferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this));
        if (role != GuardianInstallRole.Role.CHILD) {
            roleRedirected = true;
            GuardianInstallRoleNavigation.launchForRole(this, role);
            return false;
        }
        return true;
    }

    private void refreshStage() {
        if (!preferences.isSetupPrepared() && homeSelected()) {
            preferences.markSetupPrepared(readBootCount());
        }
        preferences.activateSetupAfterBoot(readBootCount());
    }

    private int readBootCount() {
        try {
            return Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException exception) {
            return -1;
        }
    }

    private boolean homeSelected() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                RoleManager manager = getSystemService(RoleManager.class);
                if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)
                        && manager.isRoleHeld(RoleManager.ROLE_HOME)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Some vendor Android builds expose the system resolver but
                // have incomplete Home-role support. Check the resolved Home app below.
            }
        }

        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo info = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return info != null && info.activityInfo != null
                && getPackageName().equals(info.activityInfo.packageName);
    }

    private void chooseHome() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                RoleManager manager = getSystemService(RoleManager.class);
                if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    refreshWhenResumed = true;
                    startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME), HOME_REQUEST);
                    return;
                }
            }
            refreshWhenResumed = true;
            startActivityForResult(new Intent(Settings.ACTION_HOME_SETTINGS), HOME_REQUEST);
        } catch (RuntimeException exception) {
            Toast.makeText(this, R.string.setup_home_settings_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void render() {
        if (preferences.isSetupCompleted()) {
            openLauncher();
        } else if (!preferences.isSetupPrepared()) {
            renderPreparation();
        } else if (!preferences.isSetupActive()) {
            renderRestart();
        } else {
            renderStep(preferences.getSetupStep());
        }
    }

    private void renderPreparation() {
        LinearLayout content = content();
        title(content, R.string.setup_prepare_title);
        body(content, R.string.setup_prepare_message);
        LinearLayout actions = vertical();
        button(actions, R.string.setup_choose_home, this::chooseHome);
        button(actions, R.string.setup_cancel_setup, this::confirmCancelSetup);
        setScreen(content, actions);
    }

    private void renderRestart() {
        LinearLayout content = content();
        title(content, R.string.setup_ready_title);
        body(content, R.string.setup_ready_message);
        if (readBootCount() < 0) body(content, R.string.setup_boot_not_detected);
        LinearLayout actions = vertical();
        button(actions, R.string.setup_choose_home, this::chooseHome);
        button(actions, R.string.setup_how_restart, () ->
                new AlertDialog.Builder(this)
                        .setTitle(R.string.setup_how_restart)
                        .setMessage(R.string.setup_restart_help)
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
        button(actions, R.string.setup_cancel_setup, this::confirmCancelSetup);
        setScreen(content, actions);
    }

    private void renderStep(int step) {
        LinearLayout content = content();
        TextView progress = new TextView(this);
        progress.setText(getString(R.string.setup_step_progress, step + 1));
        progress.setTextSize(15f);
        progress.setPadding(0, 0, 0, dp(10));
        progress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(progress);

        LinearLayout controls = vertical();
        switch (step) {
            case WELCOME:
                title(content, R.string.setup_welcome_title);
                body(content, R.string.setup_welcome_body);
                break;
            case ACCESSIBILITY:
                title(content, R.string.setup_accessibility_title);
                body(content, R.string.setup_accessibility_body);
                button(controls, R.string.setup_open_accessibility, this::openAccessibility);
                break;
            case PIN:
                title(content, R.string.setup_pin_title);
                body(content, R.string.setup_pin_body);
                if (preferences.isParentPinConfigured()) {
                    body(content, R.string.setup_pin_already_created);
                }
                pinField = input(controls, R.string.setup_pin_new,
                        InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                pinConfirmField = input(controls, R.string.setup_pin_confirm,
                        InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                break;
            case APPS:
                title(content, R.string.setup_apps_title);
                body(content, R.string.setup_apps_body);
                buildApps(controls);
                break;
            case WEBSITES:
                title(content, R.string.setup_websites_title);
                body(content, R.string.setup_websites_body);
                websitesField = input(controls, R.string.setup_websites_hint,
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                websitesField.setMinLines(4);
                websitesField.setGravity(Gravity.TOP | Gravity.START);
                websitesField.setText(preferences.getSetupDraftWebsites());
                websitesField.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        preferences.setSetupDraftWebsites(s.toString());
                    }
                    public void afterTextChanged(Editable s) { }
                });
                break;
            case DAILY_TIME:
                title(content, R.string.setup_time_title);
                body(content, R.string.setup_time_body);
                dailyLimitCheck = new CheckBox(this);
                dailyLimitCheck.setText(R.string.setup_enable_daily_limit);
                dailyLimitCheck.setTextSize(18f);
                dailyLimitCheck.setMinHeight(dp(56));
                dailyLimitCheck.setChecked(preferences.isSetupDraftDailyLimitEnabled());
                controls.addView(dailyLimitCheck);
                minutesField = input(controls, R.string.setup_daily_minutes_hint, InputType.TYPE_CLASS_NUMBER);
                minutesField.setText(String.valueOf(preferences.getSetupDraftDailyLimitMinutes()));
                minutesField.setVisibility(dailyLimitCheck.isChecked() ? View.VISIBLE : View.GONE);
                TextView usageStatus = new TextView(this);
                usageStatus.setText(usageStats.hasUsageAccess()
                        ? R.string.setup_usage_access_status_on : R.string.setup_usage_access_status_off);
                usageStatus.setTextSize(16f);
                usageStatus.setPadding(0, dp(8), 0, dp(8));
                controls.addView(usageStatus);
                usageSettingsButton = button(controls, R.string.setup_open_usage_access, this::openUsageAccess);
                usageSettingsButton.setVisibility(dailyLimitCheck.isChecked() ? View.VISIBLE : View.GONE);
                dailyLimitCheck.setOnCheckedChangeListener((view, checked) -> {
                    preferences.setSetupDraftDailyLimitEnabled(checked);
                    minutesField.setVisibility(checked ? View.VISIBLE : View.GONE);
                    usageSettingsButton.setVisibility(checked ? View.VISIBLE : View.GONE);
                });
                minutesField.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        try {
                            int value = Integer.parseInt(s.toString().trim());
                            if (value >= 1 && value <= 1440) preferences.setSetupDraftDailyLimitMinutes(value);
                        } catch (NumberFormatException ignored) { }
                    }
                    public void afterTextChanged(Editable s) { }
                });
                break;
            case REVIEW:
                title(content, R.string.setup_review_title);
                buildReview(controls);
                break;
            default:
                preferences.setSetupStep(WELCOME);
                renderStep(WELCOME);
                return;
        }
        content.addView(controls);

        LinearLayout navigation = new LinearLayout(this);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        if (step == WELCOME) {
            Button leave = button(navigation, R.string.setup_cancel_setup, this::confirmCancelSetup);
            leave.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            Button back = button(navigation, R.string.setup_back, this::back);
            back.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        if (step == REVIEW) {
            Button finish = button(navigation, R.string.setup_finish, this::finishSetup);
            finish.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            Button next = button(navigation, step == APPS ? R.string.setup_save_apps : R.string.setup_next, this::next);
            next.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        setScreen(content, navigation);
    }

    private void buildApps(LinearLayout root) {
        Set<String> selected = preferences.getSetupDraftApps();
        List<AppChoice> available = availableApps();
        Set<String> currentlyAvailable = new LinkedHashSet<>();
        for (AppChoice app : available) currentlyAvailable.add(app.packageName);
        selected.retainAll(currentlyAvailable);
        preferences.setSetupDraftApps(selected);
        if (available.isEmpty()) {
            body(root, R.string.setup_apps_empty);
            return;
        }
        for (AppChoice app : available) {
            CheckBox box = new CheckBox(this);
            box.setText(app.label);
            box.setTextSize(18f);
            box.setMinHeight(dp(56));
            box.setPadding(dp(8), dp(6), dp(8), dp(6));
            box.setChecked(selected.contains(app.packageName));
            box.setOnCheckedChangeListener((button, checked) -> {
                Set<String> draft = preferences.getSetupDraftApps();
                if (checked) draft.add(app.packageName); else draft.remove(app.packageName);
                preferences.setSetupDraftApps(draft);
            });
            root.addView(box, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private List<AppChoice> availableApps() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
        Set<String> protectedPackages = GuardianProtectedServicePackages.getProtectedPackages(this);
        Set<String> seen = new LinkedHashSet<>();
        List<AppChoice> apps = new ArrayList<>();
        if (resolved != null) {
            for (ResolveInfo item : resolved) {
                if (item.activityInfo == null) continue;
                String packageName = item.activityInfo.packageName;
                if (!GuardianAppPolicy.isSelectableApp(packageName)
                        || protectedPackages.contains(packageName)
                        || getPackageName().equals(packageName) || !seen.add(packageName)) continue;
                CharSequence label = item.loadLabel(pm);
                apps.add(new AppChoice(packageName, label == null ? packageName : label.toString()));
            }
        }
        Collections.sort(apps, Comparator.comparing(x -> x.label.toLowerCase(java.util.Locale.ROOT)));
        return apps;
    }

    private void buildReview(LinearLayout root) {
        reviewLine(root, R.string.setup_review_pin);
        List<String> appLabels = new ArrayList<>();
        PackageManager pm = getPackageManager();
        for (String packageName : preferences.getSetupDraftApps()) {
            try {
                CharSequence label = pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0));
                appLabels.add(label == null ? packageName : label.toString());
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        Collections.sort(appLabels, String.CASE_INSENSITIVE_ORDER);
        reviewLine(root, getString(R.string.setup_review_apps,
                appLabels.isEmpty() ? getString(R.string.setup_no_apps) : join(appLabels)));
        Set<String> domains = parseDomains(preferences.getSetupDraftWebsites(), null);
        reviewLine(root, getString(R.string.setup_review_websites,
                domains == null || domains.isEmpty() ? getString(R.string.setup_no_websites) : join(new ArrayList<>(domains))));
        reviewLine(root, preferences.isSetupDraftDailyLimitEnabled()
                ? getString(R.string.setup_review_daily_on, preferences.getSetupDraftDailyLimitMinutes())
                : getString(R.string.setup_review_daily_off));
        reviewLine(root, getString(usageStats.hasUsageAccess()
                ? R.string.setup_review_usage_on : R.string.setup_review_usage_off));
        reviewLine(root, getString(homeSelected()
                ? R.string.setup_review_home_on : R.string.setup_review_home_off));
        if (!homeSelected()) {
            body(root, R.string.setup_home_not_selected_before_finish);
            button(root, R.string.setup_choose_home, this::chooseHome);
        }
        if (preferences.isSetupDraftDailyLimitEnabled() && !usageStats.hasUsageAccess()) {
            body(root, R.string.setup_finish_needs_usage);
            button(root, R.string.setup_open_settings_again, () -> {
                preferences.setSetupStep(DAILY_TIME);
                renderStep(DAILY_TIME);
            });
        }
    }

    private Set<String> parseDomains(String raw, EditText field) {
        Set<String> result = new LinkedHashSet<>();
        for (String entry : (raw == null ? "" : raw).split("[,\\r\\n]+")) {
            if (entry.trim().isEmpty()) continue;
            String host = GuardianWebsiteAllowlist.normalizeDomain(entry);
            if (host == null) {
                if (field != null) {
                    field.setError(getString(R.string.setup_invalid_website, entry.trim()));
                    field.requestFocus();
                }
                return null;
            }
            result.add(host);
        }
        return result;
    }

    private void next() {
        int step = preferences.getSetupStep();
        if (step == WELCOME || step == ACCESSIBILITY) {
            preferences.setSetupStep(step + 1);
        } else if (step == PIN) {
            String pin = pinField == null ? "" : pinField.getText().toString();
            String confirm = pinConfirmField == null ? "" : pinConfirmField.getText().toString();
            if (preferences.isParentPinConfigured() && pin.isEmpty() && confirm.isEmpty()) {
                // Going back to this page must not force a parent to create a new PIN.
                preferences.setSetupStep(APPS);
                renderStep(APPS);
                return;
            }
            if (!pin.matches("[0-9]{6,12}")) {
                if (pinField != null) pinField.setError(getString(R.string.pin_must_be_six_digits));
                return;
            }
            if (!pin.equals(confirm)) {
                if (pinConfirmField != null) pinConfirmField.setError(getString(R.string.pin_entries_do_not_match));
                return;
            }
            try {
                preferences.setParentPin(pin);
                preferences.setSetupStep(APPS);
            } catch (RuntimeException exception) {
                Toast.makeText(this, R.string.create_parent_pin, Toast.LENGTH_LONG).show();
                return;
            }
        } else if (step == APPS) {
            preferences.setSetupStep(WEBSITES);
        } else if (step == WEBSITES) {
            if (parseDomains(preferences.getSetupDraftWebsites(), websitesField) == null) return;
            preferences.setSetupStep(DAILY_TIME);
        } else if (step == DAILY_TIME) {
            if (preferences.isSetupDraftDailyLimitEnabled()) {
                String value = minutesField == null ? "" : minutesField.getText().toString().trim();
                int minutes;
                try {
                    minutes = Integer.parseInt(value);
                } catch (NumberFormatException exception) {
                    if (minutesField != null) minutesField.setError(getString(R.string.enter_valid_minutes));
                    return;
                }
                if (minutes < 1 || minutes > 1440) {
                    if (minutesField != null) minutesField.setError(getString(R.string.daily_limit_range));
                    return;
                }
                preferences.setSetupDraftDailyLimitMinutes(minutes);
                if (!usageStats.hasUsageAccess()) {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.setup_time_title)
                            .setMessage(R.string.setup_usage_access_declined)
                            .setPositiveButton(R.string.setup_open_settings_again,
                                    (dialog, which) -> openUsageAccess())
                            .setNegativeButton(R.string.setup_leave_limit_off, (dialog, which) -> {
                                preferences.setSetupDraftDailyLimitEnabled(false);
                                preferences.setSetupStep(REVIEW);
                                renderStep(REVIEW);
                            })
                            .show();
                    return;
                }
            }
            preferences.setSetupStep(REVIEW);
        }
        renderStep(preferences.getSetupStep());
    }

    private void back() {
        int step = preferences.getSetupStep();
        if (step > 0) {
            preferences.setSetupStep(step - 1);
            renderStep(step - 1);
        }
    }

    private void finishSetup() {
        boolean daily = preferences.isSetupDraftDailyLimitEnabled();
        if (daily && !usageStats.hasUsageAccess()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.setup_time_title)
                    .setMessage(R.string.setup_finish_needs_usage)
                    .setPositiveButton(R.string.setup_open_settings_again, (dialog, which) -> {
                        preferences.setSetupStep(DAILY_TIME);
                        openUsageAccess();
                    })
                    .setNegativeButton(R.string.setup_leave_limit_off, (dialog, which) -> {
                        preferences.setSetupDraftDailyLimitEnabled(false);
                        renderStep(REVIEW);
                    })
                    .show();
            return;
        }
        Set<String> domains = parseDomains(preferences.getSetupDraftWebsites(), null);
        if (domains == null) {
            preferences.setSetupStep(WEBSITES);
            renderStep(WEBSITES);
            return;
        }
        Set<String> available = new LinkedHashSet<>();
        for (AppChoice app : availableApps()) available.add(app.packageName);
        Set<String> apps = preferences.getSetupDraftApps();
        apps.retainAll(available);

        if (!preferences.finishFirstRunSetup(apps, domains, daily,
                preferences.getSetupDraftDailyLimitMinutes())) {
            Toast.makeText(this, R.string.setup_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        renderFinish();
    }

    private void renderFinish() {
        LinearLayout content = content();
        title(content, R.string.setup_finish_title);
        body(content, homeSelected()
                ? R.string.setup_finish_message
                : R.string.setup_finish_message_home_not_selected);
        LinearLayout actions = vertical();
        button(actions, R.string.setup_finish_button, this::openLauncher);
        setScreen(content, actions);
    }

    private void openLauncher() {
        Intent intent = new Intent(this, ademar.textlauncher.Activity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }

    private void openAccessibility() {
        try {
            refreshWhenResumed = true;
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (RuntimeException exception) {
            Toast.makeText(this, R.string.open_system_settings_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void openUsageAccess() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.setup_open_usage_access)
                .setMessage(R.string.setup_usage_access_explain)
                .setPositiveButton(R.string.setup_open_settings_again, (dialog, which) -> {
                    try {
                        refreshWhenResumed = true;
                        startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    } catch (RuntimeException exception) {
                        Toast.makeText(this, R.string.open_usage_access_failed, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void reviewLine(LinearLayout root, int id) {
        TextView line = new TextView(this);
        line.setText(id);
        line.setTextSize(17f);
        line.setPadding(0, dp(7), 0, dp(7));
        root.addView(line);
    }

    private void reviewLine(LinearLayout root, String text) {
        TextView line = new TextView(this);
        line.setText(text);
        line.setTextSize(17f);
        line.setPadding(0, dp(7), 0, dp(7));
        root.addView(line);
    }

    private EditText input(LinearLayout root, int hint, int type) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(type);
        boolean multiline = (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        field.setSingleLine(!multiline);
        field.setTextSize(18f);

        // minHeight alone can be measured shorter by the EditText background at
        // enlarged font scales. Use an explicit 56dp height for single-line
        // fields; retain wrap-content for the multi-line website editor.
        int targetHeight = dp(multiline ? 112 : 56);
        field.setMinHeight(targetHeight);
        field.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                multiline ? ViewGroup.LayoutParams.WRAP_CONTENT : targetHeight));
        return field;
    }

    private LinearLayout content() {
        LinearLayout root = vertical();
        root.setPadding(dp(20), dp(22), dp(20), dp(18));
        return root;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void title(LinearLayout root, int id) {
        TextView view = new TextView(this);
        view.setText(id);
        view.setTextSize(26f);
        view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setPadding(0, 0, 0, dp(16));
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        root.addView(view);
        view.post(() -> {
            view.requestFocus();
            view.announceForAccessibility(view.getText());
        });
    }

    private void body(LinearLayout root, int id) {
        TextView view = new TextView(this);
        view.setText(id);
        view.setTextSize(18f);
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(0, 0, 0, dp(14));
        root.addView(view);
    }

    private Button button(LinearLayout root, int id, Runnable action) {
        Button view = new Button(this);
        view.setText(id);
        view.setAllCaps(false);
        view.setTextSize(16f);
        view.setMinHeight(dp(56));
        view.setOnClickListener(v -> action.run());
        root.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }

    private void setScreen(LinearLayout content, LinearLayout navigation) {
        LinearLayout page = vertical();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        navigation.setPadding(dp(12), dp(6), dp(12), dp(10));
        page.addView(navigation);
        setContentView(page);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static String join(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) builder.append(", ");
            builder.append(value);
        }
        return builder.toString();
    }

    private void confirmCancelSetup() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.setup_cancel_title)
                .setMessage(R.string.setup_cancel_message)
                .setNegativeButton(R.string.setup_cancel_keep, null)
                .setPositiveButton(R.string.setup_cancel_confirm,
                        (dialog, which) -> cancelSetup())
                .show();
    }

    private void cancelSetup() {
        if (!preferences.dismissFirstRunSetup()) {
            Toast.makeText(this, R.string.setup_cancel_failed, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent homeSettings = new Intent(Settings.ACTION_HOME_SETTINGS);
            if (homeSettings.resolveActivity(getPackageManager()) != null) {
                startActivity(homeSettings);
            } else {
                Intent generalSettings = new Intent(Settings.ACTION_SETTINGS);
                if (generalSettings.resolveActivity(getPackageManager()) != null) {
                    startActivity(generalSettings);
                } else {
                    Toast.makeText(this, R.string.setup_home_settings_failed, Toast.LENGTH_LONG).show();
                }
            }
        } catch (RuntimeException exception) {
            Toast.makeText(this, R.string.setup_home_settings_failed, Toast.LENGTH_LONG).show();
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        if (preferences != null && preferences.isSetupActive() && preferences.getSetupStep() > 0) {
            back();
        } else {
            // Back at the first page must not close into an unfinished Home loop.
            confirmCancelSetup();
        }
    }
}