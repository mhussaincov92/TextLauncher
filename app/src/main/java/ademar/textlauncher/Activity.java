package ademar.textlauncher;

import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.speech.tts.TextToSpeech;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityManager;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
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
import ademar.textlauncher.guardian.GuardianProtectedServicePackages;
import ademar.textlauncher.guardian.GuardianPreferences;
import ademar.textlauncher.guardian.GuardianWebsiteAllowlist;
import ademar.textlauncher.guardian.GuardianUsageStatsReader;
import ademar.textlauncher.guardian.GuardianTimeBudget;
import ademar.textlauncher.guardian.GuardianUsageMonitorService;
import ademar.textlauncher.guardian.LearningSitesActivity;
import ademar.textlauncher.guardian.GuardianNetworkFilterService;
import ademar.textlauncher.guardian.GuardianVpnAvailability;
import ademar.textlauncher.guardian.GuardianInstallRole;
import ademar.textlauncher.guardian.GuardianInstallRoleNavigation;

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
    private Button parentControlsButton;
    private TextView emptyApps;
    private TextView accessibilityStatus;
    private TextToSpeech speechTestEngine;
    private BroadcastReceiver broadcastReceiver;
    private GuardianPreferences guardianPreferences;
    private GuardianDevicePolicy devicePolicy;
    private GuardianUsageStatsReader usageStatsReader;
    private TextView usageStatus;
    private TextView websiteTimeStatus;
    private TextView websiteHoursStatus;
    private List<Model> availableApps = new ArrayList<>();
    private boolean parentMode;
    private boolean childRoleInitialized;
    private static final int NETWORK_FILTER_PERMISSION_REQUEST = 5107;
    private static final int NOTIFICATIONS_PERMISSION_REQUEST = 5108;
    private TextView notificationStatus;
    private Button notificationButton;
    private TextView networkFilterStatus;
    private Button networkFilterButton;
    private BroadcastReceiver networkFilterStateReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        guardianPreferences = new GuardianPreferences(this);
        GuardianInstallRole.Role installationRole = guardianPreferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this));
        if (installationRole != GuardianInstallRole.Role.CHILD) {
            GuardianInstallRoleNavigation.launchForRole(this, installationRole);
            return;
        }
        // The parent installation must never be exposed as Android Home.
        if (!GuardianInstallRoleNavigation.setChildHomeEntryEnabled(this, true)) {
            Toast.makeText(this, R.string.install_role_home_change_failed,
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // Child-only services and policy helpers are created only after the role
        // has been resolved as CHILD. Parent Key mode never reaches this code.
        devicePolicy = new GuardianDevicePolicy(this);
        usageStatsReader = new GuardianUsageStatsReader(this);
        childRoleInitialized = true;

        // Roll back an interrupted Device Owner transition before exposing
        // either the child screen or first-run setup. If rollback fails, hold
        // the launcher behind a mandatory parent PIN gate.
        boolean interruptedRecoveryFailed = guardianPreferences.isPolicyTransitionPending()
                && !recoverInterruptedPolicyTransition();

        if (guardianPreferences.isFirstRunSetupPending() && !interruptedRecoveryFailed) {
            startActivity(new Intent(this, ademar.textlauncher.guardian.FirstRunSetupActivity.class));
            finish();
            return;
        }
        bindChildScreen();

        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(ACTION_PACKAGE_ADDED);
        intentFilter.addAction(ACTION_PACKAGE_REMOVED);
        intentFilter.addAction(ACTION_PACKAGE_REPLACED);
        intentFilter.addDataScheme("package");

        broadcastReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                GuardianProtectedServicePackages.invalidateCache();
                refreshAvailableApps();
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(broadcastReceiver, intentFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(broadcastReceiver, intentFilter);
        }

        networkFilterStateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updateNetworkFilterControls();
            }
        };
        IntentFilter networkFilterIntent = new IntentFilter(
                GuardianNetworkFilterService.ACTION_STATUS_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(networkFilterStateReceiver, networkFilterIntent,
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(networkFilterStateReceiver, networkFilterIntent);
        }

        if (interruptedRecoveryFailed) {
            if (guardianPreferences.isParentPinConfigured()) {
                showParentPinDialog(true);
            } else {
                showInitialPinSetup();
            }
        } else if (!guardianPreferences.isParentPinConfigured()
                && !guardianPreferences.isSetupDismissed()) {
            showInitialPinSetup();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // A role redirect can briefly pass through lifecycle callbacks. Do not
        // execute any child-only refresh or policy work before Child init.
        if (!isChildRoleReadyForCallbacks()) {
            return;
        }
        if (!parentMode && guardianPreferences != null
                && guardianPreferences.isChildModeEnabled() && devicePolicy.isDeviceOwner()) {
            if (devicePolicy.enableChildMode(guardianPreferences.getApprovedAppPackages())) {
                if (guardianPreferences.isDailyTimeLimitEnabled()) {
                    GuardianUsageMonitorService.start(this);
                } else {
                    GuardianUsageMonitorService.stop(this);
                }
                devicePolicy.startLockTaskIfPermitted(this);
            } else {
                boolean recovered = restoreNormalChildModePolicies();
                Toast.makeText(this, recovered
                        ? R.string.child_mode_policy_failed
                        : R.string.child_mode_policy_restore_failed, Toast.LENGTH_LONG).show();
            }
        }
        updateUsageStatus();
        updateWebsiteTimeStatus();
        updateWebsiteAccessHoursStatus();
        updateAccessibilityStatus();
        updateNotificationControls();
        updateNetworkFilterControls();
    }

    private boolean isChildRoleReadyForCallbacks() {
        return childRoleInitialized
                && guardianPreferences != null
                && guardianPreferences.getInstallRole(
                        GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this))
                == GuardianInstallRole.Role.CHILD;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (!isChildRoleReadyForCallbacks()
                || requestCode != NETWORK_FILTER_PERMISSION_REQUEST) {
            return;
        }
        if (resultCode == RESULT_OK) {
            GuardianVpnAvailability.State vpnState = getVpnAvailability();
            if (vpnState == GuardianVpnAvailability.State.ACTIVE) {
                showExistingVpnWarning();
            } else if (vpnState == GuardianVpnAvailability.State.UNKNOWN) {
                showVpnStateUnknownWarning();
            } else {
                GuardianNetworkFilterService.requestStart(this);
            }
        } else {
            Toast.makeText(this, R.string.network_filter_permission_declined,
                    Toast.LENGTH_LONG).show();
        }
        updateNetworkFilterControls();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (!isChildRoleReadyForCallbacks()
                || requestCode != NOTIFICATIONS_PERMISSION_REQUEST) {
            return;
        }
        updateNotificationControls();
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        Toast.makeText(this, granted
                ? R.string.notification_permission_granted
                : R.string.notification_permission_not_granted,
                Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onPause() {
        if (speechTestEngine != null) {
            speechTestEngine.stop();
            speechTestEngine.shutdown();
            speechTestEngine = null;
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (speechTestEngine != null) {
            speechTestEngine.shutdown();
            speechTestEngine = null;
        }
        if (broadcastReceiver != null) {
            unregisterReceiver(broadcastReceiver);
        }
        if (networkFilterStateReceiver != null) {
            unregisterReceiver(networkFilterStateReceiver);
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (parentMode) {
            bindChildScreen();
            return;
        }
        // Keep the child launcher as the landing screen.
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
        parentControlsButton = findViewById(R.id.open_parent_controls);
        emptyApps = findViewById(R.id.empty_apps);

        list.setAdapter(adapter);
        list.setEmptyView(emptyApps);
        list.setOnItemClickListener(this);
        list.setOnItemLongClickListener(this);
        filter.addTextChangedListener(this);
        filter.setOnEditorActionListener(this);
        parentControlsButton.setContentDescription(getString(R.string.parent_controls_button_description));
        parentControlsButton.setOnClickListener(view -> showParentPinDialog());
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
        Set<String> protectedServices = GuardianProtectedServicePackages.getProtectedPackages(this);
        long id = 0;
        for (ResolveInfo info : activities) {
            String packageName = info.activityInfo.packageName;
            if (!GuardianAppPolicy.isSelectableApp(packageName)
                    || protectedServices.contains(packageName)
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
                params.topMargin = hasSites ? dp(172) : dp(116);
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

    private void setAccessibleDialogInputHeight(EditText field) {
        // Dialog content can measure EditText backgrounds shorter than their
        // minHeight. An explicit layout height keeps the actual touch target
        // above Android's 48dp baseline.
        int height = dp(56);
        field.setMinHeight(height);
        field.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height));
    }

    private EditText pinField() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setSingleLine(true);
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        setAccessibleDialogInputHeight(field);
        return field;
    }

    private LinearLayout dialogFields() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(8), dp(20), dp(8));
        return layout;
    }

    private void showParentPinDialog() {
        showParentPinDialog(false);
    }

    /**
     * A failed automatic kiosk rollback must not expose the child screen.
     * In that case the parent gate is deliberately non-cancelable until the
     * parent authenticates and can retry the platform cleanup.
     */
    private void showParentPinDialog(boolean recoveryRequired) {
        if (!guardianPreferences.isParentPinConfigured()) {
            showInitialPinSetup();
            return;
        }
        EditText pin = pinField();
        pin.setHint(R.string.parent_pin);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(recoveryRequired
                        ? R.string.policy_recovery_required_title
                        : R.string.parent_controls)
                .setView(padded(pin))
                .setPositiveButton(R.string.unlock, null);
        if (recoveryRequired) {
            builder.setMessage(R.string.policy_recovery_required);
        }
        if (!recoveryRequired) {
            builder.setNegativeButton(android.R.string.cancel, null);
        }
        AlertDialog dialog = builder.create();
        if (recoveryRequired) {
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
        }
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

        // Always visible near the top once the parent has authenticated.
        addAdminButton(root, getString(R.string.restore_normal_use), this::confirmRestoreNormalUse);

        addAdminButton(root, getString(R.string.choose_approved_apps), this::showApprovedAppsEditor);
        addAdminButton(root, getString(R.string.edit_learning_sites), this::showWebsiteEditor);
        addAdminButton(root, getString(guardianPreferences.isWebsiteSubdomainsAllowed()
                ? R.string.website_matching_subdomains_current
                : R.string.website_matching_exact_current), this::showWebsiteHostMatchingDialog);
        addAdminButton(root, getString(R.string.change_parent_pin), this::showChangePinDialog);

        usageStatus = new TextView(this);
        usageStatus.setTextSize(15f);
        usageStatus.setPadding(0, dp(12), 0, dp(12));
        root.addView(usageStatus);
        updateUsageStatus();

        addAdminButton(root, getString(R.string.daily_time_limit), this::showDailyTimeLimitDialog);
        if (guardianPreferences.isDailyTimeLimitEnabled()) {
            addAdminButton(root, getString(R.string.grant_extra_time), this::showGrantExtraTimeDialog);
        }
        websiteTimeStatus = new TextView(this);
        websiteTimeStatus.setTextSize(15f);
        websiteTimeStatus.setPadding(0, dp(8), 0, dp(8));
        root.addView(websiteTimeStatus);
        updateWebsiteTimeStatus();
        addAdminButton(root, getString(R.string.website_time_limit), this::showWebsiteTimeLimitDialog);
        websiteHoursStatus = new TextView(this);
        websiteHoursStatus.setTextSize(15f);
        websiteHoursStatus.setPadding(0, dp(8), 0, dp(8));
        root.addView(websiteHoursStatus);
        updateWebsiteAccessHoursStatus();
        addAdminButton(root, getString(R.string.website_access_hours), this::showWebsiteAccessHoursDialog);
        TextView internetScopeNote = new TextView(this);
        internetScopeNote.setText(R.string.internet_scope_note);
        internetScopeNote.setPadding(0, dp(4), 0, dp(12));
        root.addView(internetScopeNote);

        TextView notificationHeading = new TextView(this);
        notificationHeading.setText(R.string.notification_controls_heading);
        notificationHeading.setTextSize(21f);
        notificationHeading.setPadding(0, dp(16), 0, dp(8));
        root.addView(notificationHeading);

        notificationStatus = new TextView(this);
        notificationStatus.setTextSize(15f);
        notificationStatus.setPadding(0, dp(4), 0, dp(8));
        root.addView(notificationStatus);
        notificationButton = addAdminButton(
                root, getString(R.string.notification_manage_button), this::showNotificationOptions);
        updateNotificationControls();

        TextView networkFilterHeading = new TextView(this);
        networkFilterHeading.setText(R.string.network_filter_heading);
        networkFilterHeading.setTextSize(21f);
        networkFilterHeading.setPadding(0, dp(16), 0, dp(8));
        root.addView(networkFilterHeading);

        networkFilterStatus = new TextView(this);
        networkFilterStatus.setTextSize(15f);
        networkFilterStatus.setPadding(0, dp(4), 0, dp(8));
        root.addView(networkFilterStatus);

        networkFilterButton = addAdminButton(
                root, getString(R.string.network_filter_start), this::toggleNetworkFilter);
        updateNetworkFilterControls();

        addAdminButton(root, getString(R.string.open_usage_access_settings), this::openUsageAccessSettings);

        TextView timeNote = new TextView(this);
        timeNote.setText(R.string.time_limit_measurement_note);
        timeNote.setPadding(0, dp(8), 0, dp(12));
        root.addView(timeNote);

        TextView accessibilityHeading = new TextView(this);
        accessibilityHeading.setText(R.string.accessibility_and_speech);
        accessibilityHeading.setTextSize(21f);
        accessibilityHeading.setPadding(0, dp(16), 0, dp(8));
        root.addView(accessibilityHeading);

        accessibilityStatus = new TextView(this);
        accessibilityStatus.setTextSize(15f);
        accessibilityStatus.setPadding(0, dp(4), 0, dp(8));
        root.addView(accessibilityStatus);
        updateAccessibilityStatus();

        TextView accessibilityNote = new TextView(this);
        accessibilityNote.setText(R.string.accessibility_note);
        accessibilityNote.setPadding(0, dp(4), 0, dp(8));
        root.addView(accessibilityNote);

        addAdminButton(root, getString(R.string.open_accessibility_settings), this::openAccessibilitySettings);
        addAdminButton(root, getString(R.string.open_text_to_speech_settings), this::openTextToSpeechSettings);
        addAdminButton(root, getString(R.string.test_current_speech_engine), this::testCurrentSpeechEngine);

        TextView ownerStatus = new TextView(this);
        ownerStatus.setText(devicePolicy.isDeviceOwner()
                ? R.string.device_owner_active
                : R.string.device_owner_not_active);
        ownerStatus.setPadding(0, dp(8), 0, dp(8));
        root.addView(ownerStatus);

        if (guardianPreferences.isPolicyRecoveryRequired()) {
            TextView recoveryWarning = new TextView(this);
            recoveryWarning.setText(R.string.policy_recovery_required);
            recoveryWarning.setTextSize(16f);
            recoveryWarning.setPadding(0, dp(8), 0, dp(8));
            root.addView(recoveryWarning);
            addAdminButton(root, getString(R.string.retry_policy_recovery), this::retryPolicyRecovery);
        }

        if (devicePolicy.isDeviceOwner()) {
            addAdminButton(root, getString(R.string.start_child_mode), this::startProtectedChildMode);
        } else {
            addAdminButton(root, getString(R.string.preview_child_launcher), this::bindChildScreen);
        }

        android.widget.ScrollView scrollView = new android.widget.ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.addView(root, new android.widget.ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scrollView);
    }

    private void updateAccessibilityStatus() {
        if (accessibilityStatus == null) {
            return;
        }
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (manager == null || !manager.isEnabled()) {
            accessibilityStatus.setText(R.string.no_spoken_accessibility_services);
            return;
        }

        List<AccessibilityServiceInfo> spokenServices =
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN);
        if (spokenServices == null || spokenServices.isEmpty()) {
            accessibilityStatus.setText(R.string.no_spoken_accessibility_services);
            return;
        }

        StringBuilder names = new StringBuilder();
        for (AccessibilityServiceInfo service : spokenServices) {
            if (service.getResolveInfo() == null) {
                continue;
            }
            CharSequence label = service.getResolveInfo().loadLabel(getPackageManager());
            if (label == null || label.length() == 0) {
                continue;
            }
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(label);
        }
        if (names.length() == 0) {
            accessibilityStatus.setText(R.string.no_spoken_accessibility_services);
        } else {
            accessibilityStatus.setText(getString(R.string.spoken_accessibility_services, names));
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (RuntimeException exception) {
            Toast.makeText(this, R.string.open_system_settings_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void openTextToSpeechSettings() {
        try {
            startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
        } catch (RuntimeException exception) {
            Toast.makeText(this, R.string.open_system_settings_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Tests Android's currently selected TTS engine without changing the
     * device-wide choice. This is the same Android TTS service used by TalkBack.
     */
    private void testCurrentSpeechEngine() {
        if (speechTestEngine != null) {
            speechTestEngine.stop();
            speechTestEngine.shutdown();
            speechTestEngine = null;
        }

        final TextToSpeech[] pendingEngine = new TextToSpeech[1];
        pendingEngine[0] = new TextToSpeech(this, status ->
                new Handler(Looper.getMainLooper()).post(() -> {
                    TextToSpeech engine = pendingEngine[0];
                    if (engine == null || engine != speechTestEngine) {
                        return;
                    }
                    if (status != TextToSpeech.SUCCESS) {
                        Toast.makeText(this, R.string.speech_engine_unavailable, Toast.LENGTH_LONG).show();
                        engine.shutdown();
                        speechTestEngine = null;
                        return;
                    }
                    int result = engine.speak(
                            getString(R.string.speech_test_phrase),
                            TextToSpeech.QUEUE_ADD,
                            null,
                            "little_guardian_speech_test"
                    );
                    if (result == TextToSpeech.ERROR) {
                        Toast.makeText(this, R.string.speech_test_failed, Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, R.string.speech_test_started, Toast.LENGTH_SHORT).show();
                    }
                }));
        speechTestEngine = pendingEngine[0];
    }

    private void pauseChildModeForParent() {
        if (guardianPreferences == null
                || (!guardianPreferences.isChildModeEnabled()
                && !guardianPreferences.isPolicyTransitionPending())) {
            return;
        }
        boolean recovered = restoreNormalChildModePolicies();
        if (!recovered) {
            Toast.makeText(this, R.string.policy_recovery_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Save the rollback marker before clearing platform policies. A process
     * death halfway through will be retried on the next app launch.
     */
    private boolean restoreNormalChildModePolicies() {
        boolean journalSaved = guardianPreferences.beginPolicyRecovery();
        try {
            GuardianUsageMonitorService.stop(this);
        } catch (RuntimeException ignored) {
            // Continue with platform policy rollback if the service is already gone.
        }
        stopGuardianNetworkFilterForRecovery();

        boolean policiesCleared = !devicePolicy.isDeviceOwner()
                || devicePolicy.pauseChildModeForParent(
                        this, guardianPreferences.getApprovedAppPackages());
        boolean saved = guardianPreferences.finishPolicyRecovery(
                journalSaved && policiesCleared);
        return journalSaved && policiesCleared && saved;
    }

    private boolean recoverInterruptedPolicyTransition() {
        boolean recovered = restoreNormalChildModePolicies();
        if (!recovered) {
            Toast.makeText(this, R.string.policy_recovery_failed, Toast.LENGTH_LONG).show();
        }
        return recovered;
    }

    private void stopGuardianNetworkFilterForRecovery() {
        try {
            String state = GuardianNetworkFilterService.reconcileSavedState(this);
            if (GuardianNetworkFilterService.STATE_ACTIVE.equals(state)
                    || GuardianNetworkFilterService.STATE_STARTING.equals(state)
                    || GuardianNetworkFilterService.STATE_STOPPING.equals(state)) {
                GuardianNetworkFilterService.requestStop(this);
            }
        } catch (RuntimeException ignored) {
            // Stage 0 has no system-wide routes or DNS, so this cannot black-hole
            // ordinary traffic from other apps.
        }
    }

    private void retryPolicyRecovery() {
        boolean recovered = restoreNormalChildModePolicies();
        Toast.makeText(this, recovered
                ? R.string.policy_recovery_succeeded
                : R.string.policy_recovery_failed, Toast.LENGTH_LONG).show();
        showParentSettings();
    }

    private void confirmRestoreNormalUse() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.restore_normal_use_title)
                .setMessage(R.string.restore_normal_use_message)
                .setNegativeButton(R.string.network_filter_cancel, null)
                .setPositiveButton(R.string.restore_normal_use_confirm,
                        (dialog, which) -> restoreNormalUse())
                .show();
    }

    private void restoreNormalUse() {
        if (!restoreNormalChildModePolicies()) {
            Toast.makeText(this, R.string.policy_recovery_failed, Toast.LENGTH_LONG).show();
            showParentSettings();
            return;
        }
        Toast.makeText(this, R.string.restore_normal_use_done, Toast.LENGTH_LONG).show();
        openAndroidHomeSettings();
    }

    private void openAndroidHomeSettings() {
        try {
            Intent homeSettings = new Intent(Settings.ACTION_HOME_SETTINGS);
            if (homeSettings.resolveActivity(getPackageManager()) != null) {
                startActivity(homeSettings);
                return;
            }
            Intent generalSettings = new Intent(Settings.ACTION_SETTINGS);
            if (generalSettings.resolveActivity(getPackageManager()) != null) {
                startActivity(generalSettings);
                return;
            }
        } catch (RuntimeException ignored) {
            // Fall through to the existing accessible Settings instruction.
        }
        Toast.makeText(this, R.string.setup_home_settings_failed, Toast.LENGTH_LONG).show();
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

        // Journal this before the first individual DevicePolicyManager call.
        if (!guardianPreferences.beginChildModeActivation()) {
            Toast.makeText(this, R.string.child_mode_policy_failed, Toast.LENGTH_LONG).show();
            return;
        }

        if (!devicePolicy.enableChildMode(guardianPreferences.getApprovedAppPackages())) {
            boolean recovered = restoreNormalChildModePolicies();
            Toast.makeText(this, recovered
                    ? R.string.child_mode_policy_failed
                    : R.string.child_mode_policy_restore_failed, Toast.LENGTH_LONG).show();
            return;
        }

        if (!guardianPreferences.completeChildModeActivation()) {
            boolean recovered = restoreNormalChildModePolicies();
            Toast.makeText(this, recovered
                    ? R.string.child_mode_policy_failed
                    : R.string.child_mode_policy_restore_failed, Toast.LENGTH_LONG).show();
            return;
        }

        try {
            GuardianUsageMonitorService.start(this);
            bindChildScreen();
            if (!devicePolicy.startLockTaskIfPermitted(this)
                    && devicePolicy.isDeviceOwner()
                    && !devicePolicy.isPackageAllowedInLockTask(getPackageName())) {
                throw new IllegalStateException("Little Guardian could not enter the permitted kiosk task");
            }
        } catch (RuntimeException exception) {
            boolean recovered = restoreNormalChildModePolicies();
            Toast.makeText(this, recovered
                    ? R.string.child_mode_start_failed
                    : R.string.child_mode_policy_restore_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void updateNotificationControls() {
        if (notificationStatus == null || notificationButton == null) {
            return;
        }

        boolean runtimePermissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        NotificationManager manager = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);

        if (!runtimePermissionGranted) {
            notificationStatus.setText(R.string.notification_permission_missing_status);
            notificationButton.setText(R.string.notification_allow_button);
            notificationButton.setContentDescription(getString(R.string.notification_allow_button));
            notificationButton.setEnabled(true);
            return;
        }

        if (manager == null || !manager.areNotificationsEnabled()) {
            notificationStatus.setText(R.string.notification_disabled_status);
            notificationButton.setText(R.string.notification_open_settings_button);
            notificationButton.setContentDescription(getString(R.string.notification_open_settings_button));
            notificationButton.setEnabled(true);
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !areGuardianNotificationChannelsEnabled(manager)) {
            notificationStatus.setText(R.string.notification_channels_disabled_status);
            notificationButton.setText(R.string.notification_open_settings_button);
            notificationButton.setContentDescription(getString(R.string.notification_open_settings_button));
            notificationButton.setEnabled(true);
            return;
        }

        notificationStatus.setText(R.string.notification_enabled_status);
        notificationButton.setText(R.string.notification_manage_button);
        notificationButton.setContentDescription(getString(R.string.notification_manage_button));
        notificationButton.setEnabled(true);
    }

    private boolean areGuardianNotificationChannelsEnabled(NotificationManager manager) {
        String[] channelIds = {
                "little_guardian_network_test",
                "little_guardian_time_control"
        };
        for (String channelId : channelIds) {
            NotificationChannel channel = manager.getNotificationChannel(channelId);
            if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                return false;
            }
        }
        return true;
    }

    private void showNotificationOptions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.notification_permission_title)
                    .setMessage(R.string.notification_permission_explanation)
                    .setPositiveButton(R.string.notification_allow_button, (dialog, which) ->
                            requestPermissions(
                                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                                    NOTIFICATIONS_PERMISSION_REQUEST))
                    .setNeutralButton(R.string.notification_open_settings_button,
                            (dialog, which) -> openNotificationSettings())
                    .setNegativeButton(R.string.notification_cancel_button, null)
                    .show();
            return;
        }
        openNotificationSettings();
    }

    private void openNotificationSettings() {
        Intent settingsIntent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        try {
            startActivity(settingsIntent);
        } catch (RuntimeException exception) {
            try {
                Intent appDetails = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(appDetails);
            } catch (RuntimeException fallbackException) {
                Toast.makeText(this, R.string.notification_settings_failed,
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void updateNetworkFilterControls() {
        if (networkFilterStatus == null || networkFilterButton == null) {
            return;
        }
        String state = GuardianNetworkFilterService.reconcileSavedState(this);
        if (GuardianNetworkFilterService.STATE_ACTIVE.equals(state)) {
            networkFilterStatus.setText(R.string.network_filter_status_active);
            networkFilterButton.setText(R.string.network_filter_stop);
            networkFilterButton.setContentDescription(getString(R.string.network_filter_stop));
            networkFilterButton.setEnabled(true);
        } else if (GuardianNetworkFilterService.STATE_STARTING.equals(state)
                || GuardianNetworkFilterService.STATE_STOPPING.equals(state)) {
            networkFilterStatus.setText(GuardianNetworkFilterService.STATE_STARTING.equals(state)
                    ? R.string.network_filter_status_starting
                    : R.string.network_filter_status_stopping);
            networkFilterButton.setText(R.string.network_filter_starting_button);
            networkFilterButton.setContentDescription(getString(R.string.network_filter_starting_button));
            networkFilterButton.setEnabled(false);
        } else if (GuardianNetworkFilterService.STATE_ERROR.equals(state)) {
            networkFilterStatus.setText(R.string.network_filter_status_error);
            networkFilterButton.setText(R.string.network_filter_start);
            networkFilterButton.setContentDescription(getString(R.string.network_filter_start));
            networkFilterButton.setEnabled(true);
        } else {
            GuardianVpnAvailability.State vpnState = getVpnAvailability();
            if (vpnState == GuardianVpnAvailability.State.ACTIVE) {
                networkFilterStatus.setText(R.string.network_filter_status_other_vpn);
            } else if (vpnState == GuardianVpnAvailability.State.UNKNOWN) {
                networkFilterStatus.setText(R.string.network_filter_status_vpn_unknown);
            } else {
                networkFilterStatus.setText(R.string.network_filter_status_off);
            }
            networkFilterButton.setText(R.string.network_filter_start);
            networkFilterButton.setContentDescription(getString(R.string.network_filter_start));
            networkFilterButton.setEnabled(true);
        }
    }

    private void toggleNetworkFilter() {
        String state = GuardianNetworkFilterService.getState(this);
        if (GuardianNetworkFilterService.STATE_ACTIVE.equals(state)) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.network_filter_stop_title)
                    .setMessage(R.string.network_filter_stop_message)
                    .setPositiveButton(R.string.network_filter_stop_confirm, (dialog, which) ->
                            GuardianNetworkFilterService.requestStop(this))
                    .setNegativeButton(R.string.network_filter_cancel, null)
                    .show();
            return;
        }
        if (GuardianNetworkFilterService.STATE_STARTING.equals(state)
                || GuardianNetworkFilterService.STATE_STOPPING.equals(state)) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.network_filter_explanation_title)
                .setMessage(R.string.network_filter_explanation)
                .setPositiveButton(R.string.network_filter_continue, (dialog, which) ->
                        requestNetworkFilterConsent())
                .setNegativeButton(R.string.network_filter_cancel, null)
                .show();
    }

    private void requestNetworkFilterConsent() {
        GuardianVpnAvailability.State vpnState = getVpnAvailability();
        if (vpnState == GuardianVpnAvailability.State.ACTIVE) {
            showExistingVpnWarning();
            return;
        }
        if (vpnState == GuardianVpnAvailability.State.UNKNOWN) {
            showVpnStateUnknownWarning();
            return;
        }
        try {
            Intent consent = VpnService.prepare(this);
            if (consent != null) {
                startActivityForResult(consent, NETWORK_FILTER_PERMISSION_REQUEST);
            } else {
                // The user may have approved another VPN since the last check.
                vpnState = getVpnAvailability();
                if (vpnState == GuardianVpnAvailability.State.ACTIVE) {
                    showExistingVpnWarning();
                } else if (vpnState == GuardianVpnAvailability.State.UNKNOWN) {
                    showVpnStateUnknownWarning();
                } else {
                    GuardianNetworkFilterService.requestStart(this);
                }
            }
        } catch (RuntimeException exception) {
            Toast.makeText(this, R.string.network_filter_start_failed, Toast.LENGTH_LONG).show();
        }
    }

    private GuardianVpnAvailability.State getVpnAvailability() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            return GuardianVpnAvailability.State.UNKNOWN;
        }
        ConnectivityManager manager =
                (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (manager == null) {
            return GuardianVpnAvailability.State.UNKNOWN;
        }
        try {
            for (Network network : manager.getAllNetworks()) {
                NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
                if (capabilities != null
                        && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return GuardianVpnAvailability.fromScanResult(true, true);
                }
            }
            return GuardianVpnAvailability.fromScanResult(true, false);
        } catch (RuntimeException exception) {
            // Never treat a failed VPN scan as proof that no other VPN is active.
            return GuardianVpnAvailability.fromScanResult(false, false);
        }
    }

    private void showExistingVpnWarning() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.network_filter_other_vpn_title)
                .setMessage(R.string.network_filter_other_vpn_message)
                .setPositiveButton(R.string.network_filter_open_vpn_settings, (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_VPN_SETTINGS));
                    } catch (RuntimeException exception) {
                        Toast.makeText(this, R.string.open_system_settings_failed,
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.network_filter_cancel, null)
                .show();
    }

    private void showVpnStateUnknownWarning() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.network_filter_vpn_state_unknown_title)
                .setMessage(R.string.network_filter_vpn_state_unknown_message)
                .setPositiveButton(R.string.network_filter_open_vpn_settings, (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_VPN_SETTINGS));
                    } catch (RuntimeException exception) {
                        Toast.makeText(this, R.string.open_system_settings_failed,
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.network_filter_cancel, null)
                .show();
    }

    private Button addAdminButton(LinearLayout root, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setContentDescription(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(56));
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
        editor.setMinHeight(dp(56));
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

    private void showWebsiteHostMatchingDialog() {
        String[] choices = new String[] {
                getString(R.string.website_matching_exact),
                getString(R.string.website_matching_subdomains)
        };
        int selected = guardianPreferences.isWebsiteSubdomainsAllowed() ? 1 : 0;
        new AlertDialog.Builder(this)
                .setTitle(R.string.website_host_matching)
                .setSingleChoiceItems(choices, selected, (dialog, which) -> {
                    guardianPreferences.setWebsiteSubdomainsAllowed(which == 1);
                    dialog.dismiss();
                    showParentSettings();
                })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> showParentSettings())
                .show();
    }

    private void showDailyTimeLimitDialog() {
        EditText minutesInput = new EditText(this);
        setAccessibleDialogInputHeight(minutesInput);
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

    private void showGrantExtraTimeDialog() {
        EditText minutesInput = new EditText(this);
        setAccessibleDialogInputHeight(minutesInput);
        minutesInput.setSingleLine(true);
        minutesInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutesInput.setHint(R.string.extra_time_minutes_hint);

        int alreadyGranted = guardianPreferences.getExtraTimeMinutesToday();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.grant_extra_time)
                .setMessage(getString(R.string.extra_time_help, alreadyGranted))
                .setView(padded(minutesInput))
                .setPositiveButton(R.string.apply_extra_time, null)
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
            try {
                int total = guardianPreferences.addExtraTimeMinutesToday(minutes);
                Toast.makeText(this, getString(R.string.extra_time_granted, total), Toast.LENGTH_LONG).show();
                dialog.dismiss();
                showParentSettings();
            } catch (IllegalArgumentException exception) {
                minutesInput.setError(getString(R.string.extra_time_daily_cap_reached));
            }
        }));
        dialog.setOnCancelListener(d -> showParentSettings());
        dialog.show();
    }

    private void showWebsiteTimeLimitDialog() {
        EditText minutesInput = new EditText(this);
        setAccessibleDialogInputHeight(minutesInput);
        minutesInput.setSingleLine(true);
        minutesInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutesInput.setHint(R.string.website_time_limit_minutes_hint);
        minutesInput.setText(String.valueOf(guardianPreferences.getWebsiteTimeLimitMinutes()));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.website_time_limit)
                .setMessage(R.string.website_time_limit_help)
                .setView(padded(minutesInput))
                .setPositiveButton(R.string.save_website_time_limit, null)
                .setNeutralButton(R.string.disable_website_time_limit, (d, which) -> {
                    guardianPreferences.setWebsiteTimeLimitEnabled(false);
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
            guardianPreferences.setWebsiteTimeLimitMinutes(minutes);
            guardianPreferences.setWebsiteTimeLimitEnabled(true);
            dialog.dismiss();
            showParentSettings();
        }));
        dialog.setOnCancelListener(d -> showParentSettings());
        dialog.show();
    }

    private void showWebsiteAccessHoursDialog() {
        LinearLayout fields = dialogFields();

        TextView startLabel = new TextView(this);
        startLabel.setText(R.string.website_access_start_label);
        EditText startTime = new EditText(this);
        startTime.setId(View.generateViewId());
        startLabel.setLabelFor(startTime.getId());
        fields.addView(startLabel);
        setAccessibleDialogInputHeight(startTime);
        startTime.setSingleLine(true);
        startTime.setInputType(InputType.TYPE_CLASS_TEXT);
        startTime.setHint(R.string.website_access_start_hint);
        startTime.setText(ademar.textlauncher.guardian.WebsiteAccessWindow.formatTime(
                guardianPreferences.getWebsiteAccessWindowStartMinutes()));
        fields.addView(startTime);

        TextView endLabel = new TextView(this);
        endLabel.setText(R.string.website_access_end_label);
        EditText endTime = new EditText(this);
        endTime.setId(View.generateViewId());
        endLabel.setLabelFor(endTime.getId());
        fields.addView(endLabel);
        setAccessibleDialogInputHeight(endTime);
        endTime.setSingleLine(true);
        endTime.setInputType(InputType.TYPE_CLASS_TEXT);
        endTime.setHint(R.string.website_access_end_hint);
        endTime.setText(ademar.textlauncher.guardian.WebsiteAccessWindow.formatTime(
                guardianPreferences.getWebsiteAccessWindowEndMinutes()));
        fields.addView(endTime);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.website_access_hours)
                .setMessage(R.string.website_access_hours_help)
                .setView(fields)
                .setPositiveButton(R.string.save_website_access_hours, null)
                .setNeutralButton(R.string.disable_website_access_hours, (d, which) -> {
                    guardianPreferences.setWebsiteAccessWindowEnabled(false);
                    showParentSettings();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> showParentSettings())
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            final int startMinutes;
            final int endMinutes;
            try {
                startMinutes = ademar.textlauncher.guardian.WebsiteAccessWindow.parseTime(
                        startTime.getText().toString().trim());
            } catch (IllegalArgumentException exception) {
                startTime.setError(getString(R.string.invalid_website_access_time));
                return;
            }
            try {
                endMinutes = ademar.textlauncher.guardian.WebsiteAccessWindow.parseTime(
                        endTime.getText().toString().trim());
            } catch (IllegalArgumentException exception) {
                endTime.setError(getString(R.string.invalid_website_access_time));
                return;
            }
            if (startMinutes == endMinutes) {
                endTime.setError(getString(R.string.website_access_hours_must_differ));
                return;
            }
            guardianPreferences.setWebsiteAccessWindow(startMinutes, endMinutes);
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

    private void updateWebsiteAccessHoursStatus() {
        if (websiteHoursStatus == null || guardianPreferences == null) {
            return;
        }
        if (!guardianPreferences.isWebsiteAccessWindowEnabled()) {
            websiteHoursStatus.setText(R.string.website_access_hours_unrestricted);
            return;
        }
        String start = ademar.textlauncher.guardian.WebsiteAccessWindow.formatTime(
                guardianPreferences.getWebsiteAccessWindowStartMinutes());
        String end = ademar.textlauncher.guardian.WebsiteAccessWindow.formatTime(
                guardianPreferences.getWebsiteAccessWindowEndMinutes());
        websiteHoursStatus.setText(getString(R.string.website_access_hours_status, start, end));
    }

    private void updateWebsiteTimeStatus() {
        if (websiteTimeStatus == null || guardianPreferences == null) {
            return;
        }
        if (!guardianPreferences.isWebsiteTimeLimitEnabled()) {
            websiteTimeStatus.setText(R.string.website_time_limit_disabled);
            return;
        }
        long usedMillis = guardianPreferences.getWebsiteUsageMillisToday();
        long limitMillis = guardianPreferences.getWebsiteTimeLimitMinutes() * 60_000L;
        long remainingMillis = Math.max(0L, limitMillis - usedMillis);
        long remainingMinutes = (remainingMillis + 59_999L) / 60_000L;
        websiteTimeStatus.setText(getString(
                R.string.website_time_limit_status,
                usedMillis / 60_000L,
                guardianPreferences.getWebsiteTimeLimitMinutes(),
                remainingMinutes
        ));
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
            int extraMinutes = guardianPreferences.getExtraTimeMinutesToday();
            if (extraMinutes > 0) {
                usageStatus.setText(getString(
                        R.string.time_remaining_today_with_extra,
                        hours, mins, extraMinutes
                ));
            } else {
                usageStatus.setText(getString(R.string.time_remaining_today, hours, mins));
            }
        }
    }
}
