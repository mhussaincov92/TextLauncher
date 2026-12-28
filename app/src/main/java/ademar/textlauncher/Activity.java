package ademar.textlauncher;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ademar.textlauncher.guardian.GuardianDevicePolicy;
import ademar.textlauncher.guardian.GuardianAppPolicy;
import ademar.textlauncher.guardian.GuardianPreferences;
import ademar.textlauncher.guardian.GuardianWebsiteAllowlist;
import ademar.textlauncher.guardian.GuardianUsageStatsReader;
import ademar.textlauncher.guardian.GuardianTimeBudget;
import ademar.textlauncher.guardian.GuardianUsageMonitorService;
import ademar.textlauncher.guardian.LearningSitesActivity;

import static android.content.Intent.ACTION_MAIN;
import static android.content.Intent.ACTION_PACKAGE_ADDED;
import static android.content.Intent.ACTION_PACKAGE_REMOVED;
import static android.content.Intent.ACTION_PACKAGE_REPLACED;
import static android.content.Intent.CATEGORY_LAUNCHER;
import static android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH;

public final class Activity extends android.app.Activity implements
        Comparator<Model>,
        TextWatcher,
        AdapterView.OnItemClickListener,
        AdapterView.OnItemLongClickListener,
        TextView.OnEditorActionListener,
        View.OnClickListener {

    private final Adapter adapter = new Adapter();

    private EditText filter;
    private ImageView clear;
    private TextView learningSitesButton;
    private TextView emptyApps;
    private BroadcastReceiver broadcastReceiver;
    private GuardianPreferences guardianPreferences;
    private GuardianDevicePolicy devicePolicy;
    private GuardianUsageStatsReader usageStatsReader;
    private TextView usageStatus;
    private List<Model> availableApps = new ArrayList<>();
    private boolean parentMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        guardianPreferences = new GuardianPreferences(this);
        devicePolicy = new GuardianDevicePolicy(this);
        usageStatsReader = new GuardianUsageStatsReader(this);
        bindChildScreen();

        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(ACTION_PACKAGE_ADDED);
        intentFilter.addAction(ACTION_PACKAGE_REMOVED);
        intentFilter.addAction(ACTION_PACKAGE_REPLACED);
        intentFilter.addDataScheme("package");

        broadcastReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                refreshAvailableApps();
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(broadcastReceiver, intentFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(broadcastReceiver, intentFilter);
        }

        if (!guardianPreferences.isParentPinConfigured()) {
            showInitialPinSetup();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!parentMode && guardianPreferences != null
                && guardianPreferences.isChildModeEnabled() && devicePolicy.isDeviceOwner()) {
            if (devicePolicy.enableChildMode(guardianPreferences.getApprovedAppPackages())) {
                GuardianUsageMonitorService.start(this);
                devicePolicy.startLockTaskIfPermitted(this);
            }
        }
        updateUsageStatus();
    }

    @Override
    protected void onDestroy() {
        if (broadcastReceiver != null) {
            unregisterReceiver(broadcastReceiver);
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Keep the child launcher as the landing screen. The parent can unlock
        // through the long-press PIN prompt.
    }

    @Override
    public int compare(Model lhs, Model rhs) {
        return lhs.label.compareToIgnoreCase(rhs.label);
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
    }

    @Override
    public void afterTextChanged(Editable editable) {
        adapter.filter(editable.toString());
        if (clear != null) {
            clear.setVisibility(editable.length() > 0 ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public void onClick(View view) {
        clearSearch();
    }

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int index, long id) {
        if (parentMode) {
            return;
        }
        Model app = adapter.getItem(index);
        if (!guardianPreferences.getApprovedAppPackages().contains(app.packageName)) {
            Toast.makeText(this, R.string.parent_approval_required, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasTimeRemainingForChild()) {
            return;
        }
        hideKeyboard();
        try {
            Intent launchIntent = getPackageManager().getLaunchIntentForPackage(app.packageName);
            if (launchIntent == null) {
                Toast.makeText(this, R.string.app_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(launchIntent);
        } catch (Exception e) {
            Toast.makeText(this, R.string.app_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public boolean onItemLongClick(AdapterView<?> parent, View view, int index, long id) {
        hideKeyboard();
        Toast.makeText(this, R.string.app_details_parent_only, Toast.LENGTH_SHORT).show();
        return true;
    }

    @Override
    public boolean onEditorAction(TextView textView, int actionId, KeyEvent event) {
        return actionId == IME_ACTION_SEARCH && hideKeyboard();
    }

    private void bindChildScreen() {
        parentMode = false;
        setContentView(R.layout.activity);

        ListView list = findViewById(R.id.list);
        filter = findViewById(R.id.filter);
        clear = findViewById(R.id.clear_filter);
        learningSitesButton = findViewById(R.id.learning_sites);
        emptyApps = findViewById(R.id.empty_apps);

        list.setAdapter(adapter);
        list.setEmptyView(emptyApps);
        list.setOnItemClickListener(this);
        list.setOnItemLongClickListener(this);
        filter.addTextChangedListener(this);
        filter.setOnEditorActionListener(this);
        filter.setContentDescription(getString(R.string.parent_search_description));
        filter.setOnLongClickListener(view -> {
            showParentPinDialog();
            return true;
        });
        clear.setOnClickListener(this);
        learningSitesButton.setOnClickListener(view -> openLearningSites());

        refreshAvailableApps();
    }

    private boolean hideKeyboard() {
        InputMethodManager manager = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null && filter != null) {
            manager.hideSoftInputFromWindow(filter.getWindowToken(), 0);
            return true;
        }
        return false;
    }

    private void clearSearch() {
        if (filter != null) {
            filter.setText("");
        }
        hideKeyboard();
    }

    private void refreshAvailableApps() {
        PackageManager packageManager = getPackageManager();
        Intent intent = new Intent(ACTION_MAIN, null);
        intent.addCategory(CATEGORY_LAUNCHER);
        List<ResolveInfo> activities = packageManager.queryIntentActivities(intent, 0);
        LinkedHashMap<String, Model> uniqueApps = new LinkedHashMap<>();
        long id = 0;
        for (ResolveInfo info : activities) {
            String packageName = info.activityInfo.packageName;
            if (!GuardianAppPolicy.isSelectableApp(packageName)
                    || getPackageName().equalsIgnoreCase(packageName)
                    || uniqueApps.containsKey(packageName)) {
                continue;
            }
            uniqueApps.put(packageName, new Model(++id,
                    info.loadLabel(packageManager).toString(), packageName));
        }
        availableApps = new ArrayList<>(uniqueApps.values());
        Collections.sort(availableApps, this);
        updateVisibleApps();
    }

    private void updateVisibleApps() {
        if (filter != null) {
            clearSearch();
        }
        Set<String> approved = guardianPreferences.getApprovedAppPackages();
        List<Model> visible = new ArrayList<>();
        for (Model app : availableApps) {
            if (parentMode || approved.contains(app.packageName)) {
                visible.add(app);
            }
        }
        adapter.update(visible);

        View listView = findViewById(R.id.list);
        if (learningSitesButton != null && listView != null) {
            boolean hasSites = !guardianPreferences.getAllowedDomains().isEmpty();
            learningSitesButton.setVisibility(hasSites ? View.VISIBLE : View.GONE);
            ViewGroup.LayoutParams raw = listView.getLayoutParams();
            if (raw instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) raw;
                params.topMargin = hasSites ? dp(116) : dp(60);
                listView.setLayoutParams(params);
            }
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void showInitialPinSetup() {
        parentMode = true;
        EditText first = pinField();
        EditText confirm = pinField();
        LinearLayout fields = dialogFields();
        fields.addView(first);
        fields.addView(confirm);
        first.setHint(R.string.new_parent_pin);
        confirm.setHint(R.string.confirm_parent_pin);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.create_parent_pin)
                .setMessage(R.string.create_parent_pin_message)
                .setView(fields)
                .setPositiveButton(R.string.save_pin, null)
                .setCancelable(false)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = first.getText().toString();
            if (!value.matches("[0-9]{6,12}")) {
                first.setError(getString(R.string.pin_must_be_six_digits));
                return;
            }
            if (!value.equals(confirm.getText().toString())) {
                confirm.setError(getString(R.string.pin_entries_do_not_match));
                return;
            }
            guardianPreferences.setParentPin(value);
            dialog.dismiss();
            showParentSettings();
        }));
        dialog.show();
    }

    private EditText pinField() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setSingleLine(true);
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        return field;
    }

    private LinearLayout dialogFields() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(8), dp(20), dp(8));
        return layout;
    }

    private void showParentPinDialog() {
        if (!guardianPreferences.isParentPinConfigured()) {
            showInitialPinSetup();
            return;
        }
        EditText pin = pinField();
        pin.setHint(R.string.parent_pin);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.parent_controls)
                .setView(padded(pin))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.unlock, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (guardianPreferences.getPinLockoutRemainingMillis() > 0L) {
                Toast.makeText(this, R.string.pin_temporarily_locked, Toast.LENGTH_LONG).show();
                return;
            }
            if (!guardianPreferences.verifyParentPin(pin.getText().toString())) {
                pin.setError(getString(R.string.incorrect_parent_pin));
                if (guardianPreferences.getPinLockoutRemainingMillis() > 0L) {
                    Toast.makeText(this, R.string.pin_temporarily_locked, Toast.LENGTH_LONG).show();
                }
                return;
            }
            dialog.dismiss();
            showParentSettings();
        }));
        dialog.show();
    }

    private View padded(View child) {
        LinearLayout layout = dialogFields();
        layout.addView(child);
        return layout;
    }

    private void showParentSettings() {
        parentMode = true;
        pauseChildModeForParent();
        refreshAvailableApps();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView heading = new TextView(this);
        heading.setText(R.string.parent_controls);
        heading.setTextSize(24f);
        heading.setPadding(0, 0, 0, dp(12));
        root.addView(heading);

        TextView summary = new TextView(this);
        summary.setText(getString(R.string.parent_summary,
                guardianPreferences.getApprovedAppPackages().size(),
                guardianPreferences.getAllowedDomains().size()));
        summary.setTextSize(16f);
        summary.setPadding(0, 0, 0, dp(14));
        root.addView(summary);

        addAdminButton(root, getString(R.string.choose_approved_apps), this::showApprovedAppsEditor);
        addAdminButton(root, getString(R.string.edit_learning_sites), this::showWebsiteEditor);
        addAdminButton(root, getString(R.string.change_parent_pin), this::showChangePinDialog);

        usageStatus = new TextView(this);
        usageStatus.setTextSize(15f);
        usageStatus.setPadding(0, dp(12), 0, dp(12));
        root.addView(usageStatus);
        updateUsageStatus();

        addAdminButton(root, getString(R.string.daily_time_limit), this::showDailyTimeLimitDialog);
        addAdminButton(root, getString(R.string.open_usage_access_settings), this::openUsageAccessSettings);

        TextView timeNote = new TextView(this);
        timeNote.setText(R.string.time_limit_measurement_note);
        timeNote.setPadding(0, dp(8), 0, dp(12));
        root.addView(timeNote);

        TextView ownerStatus = new TextView(this);
        ownerStatus.setText(devicePolicy.isDeviceOwner()
                ? R.string.device_owner_active
                : R.string.device_owner_not_active);
        ownerStatus.setPadding(0, dp(8), 0, dp(8));
        root.addView(ownerStatus);

        if (devicePolicy.isDeviceOwner()) {
            addAdminButton(root, getString(R.string.start_child_mode), this::startProtectedChildMode);
        } else {
            addAdminButton(root, getString(R.string.preview_child_launcher), this::bindChildScreen);
        }
        setContentView(root);
    }

    private void pauseChildModeForParent() {
        if (guardianPreferences == null || !guardianPreferences.isChildModeEnabled()) {
            return;
        }
        guardianPreferences.setChildModeEnabled(false);
        GuardianUsageMonitorService.stop(this);
        if (devicePolicy.isDeviceOwner()) {
            devicePolicy.pauseChildModeForParent(this, guardianPreferences.getApprovedAppPackages());
        }
    }

    private void startProtectedChildMode() {
        if (!devicePolicy.isDeviceOwner()) {
            Toast.makeText(this, R.string.device_owner_not_active, Toast.LENGTH_LONG).show();
            return;
        }
        if (!guardianPreferences.isDailyTimeLimitEnabled()) {
            Toast.makeText(this, R.string.child_mode_requires_time_limit, Toast.LENGTH_LONG).show();
            showDailyTimeLimitDialog();
            return;
        }
        if (!usageStatsReader.hasUsageAccess()) {
            Toast.makeText(this, R.string.usage_access_required, Toast.LENGTH_LONG).show();
            openUsageAccessSettings();
            return;
        }
        if (guardianPreferences.getApprovedAppPackages().isEmpty()
                && guardianPreferences.getAllowedDomains().isEmpty()) {
            Toast.makeText(this, R.string.child_mode_needs_approved_content, Toast.LENGTH_LONG).show();
            return;
        }

        if (!devicePolicy.enableChildMode(guardianPreferences.getApprovedAppPackages())) {
            Toast.makeText(this, R.string.child_mode_policy_failed, Toast.LENGTH_LONG).show();
            return;
        }

        guardianPreferences.setChildModeEnabled(true);
        try {
            GuardianUsageMonitorService.start(this);
            bindChildScreen();
            devicePolicy.startLockTaskIfPermitted(this);
        } catch (RuntimeException exception) {
            guardianPreferences.setChildModeEnabled(false);
            GuardianUsageMonitorService.stop(this);
            devicePolicy.pauseChildModeForParent(this, guardianPreferences.getApprovedAppPackages());
            Toast.makeText(this, R.string.child_mode_start_failed, Toast.LENGTH_LONG).show();
        }
    }

    private Button addAdminButton(LinearLayout root, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(view -> action.run());
        root.addView(button, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return button;
    }

    private void showApprovedAppsEditor() {
        refreshAvailableApps();
        if (availableApps.isEmpty()) {
            Toast.makeText(this, R.string.no_launchable_apps, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[availableApps.size()];
        boolean[] checked = new boolean[availableApps.size()];
        Set<String> selected = guardianPreferences.getApprovedAppPackages();
        for (int i = 0; i < availableApps.size(); i++) {
            Model app = availableApps.get(i);
            labels[i] = app.label;
            checked[i] = selected.contains(app.packageName);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.choose_approved_apps)
                .setMultiChoiceItems(labels, checked, (dialogInterface, which, isChecked) -> {
                    String packageName = availableApps.get(which).packageName;
                    if (isChecked) selected.add(packageName); else selected.remove(packageName);
                })
                .setPositiveButton(R.string.save_approved_apps, (d, which) -> {
                    guardianPreferences.setApprovedAppPackages(selected);
                    showParentSettings();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> showParentSettings())
                .create();
        dialog.setOnCancelListener(d -> showParentSettings());
        dialog.show();
    }

    private void showWebsiteEditor() {
        EditText editor = new EditText(this);
        editor.setSingleLine(false);
        editor.setMinLines(4);
        editor.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setHint(R.string.website_hosts_hint);
        StringBuilder existing = new StringBuilder();
        for (String domain : guardianPreferences.getAllowedDomains()) {
            if (existing.length() > 0) existing.append('\n');
            existing.append(domain);
        }
        editor.setText(existing.toString());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.edit_learning_sites)
                .setMessage(R.string.website_hosts_help)
                .setView(padded(editor))
                .setPositiveButton(R.string.save_websites, null)
                .setNegativeButton(android.R.string.cancel, (d, which) -> showParentSettings())
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Set<String> domains = new LinkedHashSet<>();
            List<String> invalid = new ArrayList<>();
            String[] entries = editor.getText().toString().split("[,\\r\\n]+");
            for (String entry : entries) {
                if (entry.trim().isEmpty()) continue;
                String normalized = GuardianWebsiteAllowlist.normalizeDomain(entry);
                if (normalized == null) invalid.add(entry.trim());
                else domains.add(normalized);
            }
            if (!invalid.isEmpty()) {
                editor.setError(getString(R.string.invalid_website_hosts, invalid.get(0)));
                return;
            }
            guardianPreferences.setAllowedDomains(domains);
            dialog.dismiss();
            showParentSettings();
        }));
        dialog.setOnCancelListener(d -> showParentSettings());
        dialog.show();
    }

    private void showChangePinDialog() {
        EditText oldPin = pinField();
        EditText newPin = pinField();
        EditText confirm = pinField();
        oldPin.setHint(R.string.current_parent_pin);
        newPin.setHint(R.string.new_parent_pin);
        confirm.setHint(R.string.confirm_parent_pin);
        LinearLayout fields = dialogFields();
        fields.addView(oldPin);
        fields.addView(newPin);
        fields.addView(confirm);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.change_parent_pin)
                .setView(fields)
                .setPositiveButton(R.string.save_pin, null)
                .setNegativeButton(android.R.string.cancel, (d, which) -> showParentSettings())
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!guardianPreferences.verifyParentPin(oldPin.getText().toString())) {
                oldPin.setError(getString(R.string.incorrect_parent_pin));
                return;
            }
            String value = newPin.getText().toString();
            if (!value.matches("[0-9]{6,12}")) {
                newPin.setError(getString(R.string.pin_must_be_six_digits));
                return;
            }
            if (!value.equals(confirm.getText().toString())) {
                confirm.setError(getString(R.string.pin_entries_do_not_match));
                return;
            }
            guardianPreferences.setParentPin(value);
            dialog.dismiss();
            showParentSettings();
        }));
        dialog.setOnCancelListener(d -> showParentSettings());
        dialog.show();
    }

    private void openLearningSites() {
        if (guardianPreferences.getAllowedDomains().isEmpty()) {
            Toast.makeText(this, R.string.no_sites, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasTimeRemainingForChild()) {
            return;
        }
        startActivity(new Intent(this, LearningSitesActivity.class));
    }

    private boolean hasTimeRemainingForChild() {
        if (!guardianPreferences.isDailyTimeLimitEnabled()) {
            return true;
        }
        if (!usageStatsReader.hasUsageAccess()) {
            Toast.makeText(this, R.string.usage_access_required, Toast.LENGTH_LONG).show();
            return false;
        }
        long remaining = GuardianTimeBudget.getRemainingMillis(guardianPreferences, usageStatsReader);
        if (remaining <= 0L) {
            Toast.makeText(this, R.string.daily_time_used, Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    private void showDailyTimeLimitDialog() {
        EditText minutesInput = new EditText(this);
        minutesInput.setSingleLine(true);
        minutesInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutesInput.setHint(R.string.daily_limit_minutes_hint);
        minutesInput.setText(String.valueOf(guardianPreferences.getDailyLimitMinutes()));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.daily_time_limit)
                .setMessage(R.string.daily_time_limit_help)
                .setView(padded(minutesInput))
                .setPositiveButton(R.string.save_time_limit, null)
                .setNeutralButton(R.string.disable_time_limit, (d, which) -> {
                    guardianPreferences.setDailyTimeLimitEnabled(false);
                    updateUsageStatus();
                    showParentSettings();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> showParentSettings())
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String raw = minutesInput.getText().toString().trim();
            int minutes;
            try {
                minutes = Integer.parseInt(raw);
            } catch (NumberFormatException exception) {
                minutesInput.setError(getString(R.string.enter_valid_minutes));
                return;
            }
            if (minutes < 1 || minutes > 1440) {
                minutesInput.setError(getString(R.string.daily_limit_range));
                return;
            }
            guardianPreferences.setDailyLimitMinutes(minutes);
            guardianPreferences.setDailyTimeLimitEnabled(true);
            dialog.dismiss();
            showParentSettings();
        }));
        dialog.setOnCancelListener(d -> showParentSettings());
        dialog.show();
    }

    private void openUsageAccessSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Exception exception) {
            Toast.makeText(this, R.string.open_usage_access_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void updateUsageStatus() {
        if (usageStatus == null || guardianPreferences == null || usageStatsReader == null) {
            return;
        }
        if (!guardianPreferences.isDailyTimeLimitEnabled()) {
            usageStatus.setText(R.string.daily_time_limit_disabled);
            return;
        }
        if (!usageStatsReader.hasUsageAccess()) {
            usageStatus.setText(R.string.usage_access_not_enabled);
            return;
        }
        long remaining = GuardianTimeBudget.getRemainingMillis(guardianPreferences, usageStatsReader);
        if (remaining < 0L) {
            usageStatus.setText(R.string.usage_data_unavailable);
        } else if (remaining == 0L) {
            usageStatus.setText(R.string.daily_time_used);
        } else {
            long minutes = remaining / 60_000L;
            long hours = minutes / 60L;
            long mins = minutes % 60L;
            usageStatus.setText(getString(R.string.time_remaining_today, hours, mins));
        }
    }
}
