package ademar.textlauncher.guardian;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityManager;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.accessibility.AccessibilityChecks;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.Activity;
import ademar.textlauncher.R;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.pressKey;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isFocusable;
import static androidx.test.espresso.matcher.ViewMatchers.isFocused;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Exercises keyboard navigation while the actual TalkBack service is enabled.
 * The headless CI emulator has no audible output, so this proves service state
 * and accessible UI navigation, not the quality or audibility of spoken output.
 */
@RunWith(AndroidJUnit4.class)
public final class GuardianTalkBackEmulatorTest {
    private static final String TAG = "GuardianTalkBackTest";
    private static final String TEST_PARENT_PIN = "246810";

    private Context context;
    private String originalEnabledServices;
    private int originalAccessibilityEnabled;
    private ComponentName childHomeComponent;

    @Before
    public void saveAccessibilityStateAndResetInstall() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        originalEnabledServices = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        originalAccessibilityEnabled = Settings.Secure.getInt(
                context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);

        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        childHomeComponent = new ComponentName(context, Activity.class);
        context.getPackageManager().setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
    }

    @After
    public void restoreAccessibilityState() throws Exception {
        if (originalEnabledServices == null || originalEnabledServices.isEmpty()) {
            runShell("settings delete secure enabled_accessibility_services");
        } else {
            runShell("settings put secure enabled_accessibility_services "
                    + shellQuote(originalEnabledServices));
        }
        runShell("settings put secure accessibility_enabled "
                + originalAccessibilityEnabled);
        if (childHomeComponent != null) {
            context.getPackageManager().setComponentEnabledSetting(childHomeComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
        }
    }

    private void enableTalkBackWhenEmulatorProvidesIt() throws Exception {
        AccessibilityManager manager =
                (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        Assume.assumeTrue("Android did not expose an AccessibilityManager", manager != null);

        List<AccessibilityServiceInfo> installed = manager.getInstalledAccessibilityServiceList();
        AccessibilityServiceInfo talkBack = null;
        StringBuilder inventory = new StringBuilder();
        for (AccessibilityServiceInfo service : installed) {
            String id = service.getId();
            String packageName = service.getResolveInfo() == null
                    ? "" : service.getResolveInfo().serviceInfo.packageName;
            CharSequence label = service.getResolveInfo() == null
                    ? "" : service.getResolveInfo().loadLabel(context.getPackageManager());
            if (inventory.length() > 0) inventory.append(" | ");
            inventory.append(label).append(" [").append(id).append("]");
            String searchable = (id + " " + packageName + " " + label)
                    .toLowerCase(Locale.ROOT);
            if (searchable.contains("talkback")) {
                talkBack = service;
            }
        }
        Log.i(TAG, "EMULATOR_ACCESSIBILITY_SERVICES: " + inventory);

        Assume.assumeTrue(
                "TalkBack is not installed in this emulator image; run this test on a Play Store image or physical device",
                talkBack != null);

        String talkBackId = talkBack.getId();
        boolean alreadyEnabled = false;
        if (originalEnabledServices != null) {
            for (String enabledId : originalEnabledServices.split(":")) {
                if (talkBackId.equals(enabledId)) {
                    alreadyEnabled = true;
                    break;
                }
            }
        }
        String combined = originalEnabledServices == null || originalEnabledServices.isEmpty()
                ? talkBackId
                : (alreadyEnabled ? originalEnabledServices
                : originalEnabledServices + ":" + talkBackId);
        runShell("settings put secure enabled_accessibility_services " + shellQuote(combined));
        runShell("settings put secure accessibility_enabled 1");

        long deadline = SystemClock.elapsedRealtime() + 8_000L;
        boolean active = false;
        while (SystemClock.elapsedRealtime() < deadline) {
            for (AccessibilityServiceInfo enabled :
                    manager.getEnabledAccessibilityServiceList(
                            AccessibilityServiceInfo.FEEDBACK_SPOKEN)) {
                if (talkBackId.equals(enabled.getId())) {
                    active = true;
                    break;
                }
            }
            if (active) break;
            SystemClock.sleep(200L);
        }
        assertTrue("TalkBack must be active before its navigation test starts", active);
    }

    @Test
    public void talkBackCanBeEnabledForTabNavigationWhenEmulatorProvidesIt() throws Exception {
        enableTalkBackWhenEmulatorProvidesIt();
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.install_role_title))
                    .check(matches(isDisplayed()))
                    .perform(click(), pressKey(KeyEvent.KEYCODE_TAB));
            onView(withText(R.string.install_role_child_button))
                    .check(matches(isFocusable()))
                    .check(matches(isFocused()));

            onView(withText(R.string.install_role_child_button))
                    .perform(pressKey(KeyEvent.KEYCODE_TAB));
            onView(withText(R.string.install_role_parent_button))
                    .check(matches(isDisplayed()))
                    .check(matches(isFocusable()))
                    .check(matches(isFocused()))
                    .perform(pressKey(KeyEvent.KEYCODE_ENTER));
        }

        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
        assertEquals(GuardianInstallRole.Role.PARENT,
                new GuardianPreferences(context).getInstallRole(false));
        Log.i(TAG, "TALKBACK_ACTIVE_ROLE_CHOOSER_KEYBOARD_NAVIGATION_PASSED; emulator audio output is disabled");
    }

    @Test
    public void talkBackCanReachParentControlsFromChildLauncherWithTabAndEnter() throws Exception {
        enableTalkBackWhenEmulatorProvidesIt();

        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        GuardianPreferences preferences = new GuardianPreferences(context);
        assertTrue("TalkBack launcher test must explicitly select Child",
                preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        preferences.setParentPin(TEST_PARENT_PIN);
        preferences.setDailyTimeLimitEnabled(false);
        assertTrue(GuardianInstallRoleNavigation.setChildHomeEntryEnabled(context, true));

        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(ademar.textlauncher.R.id.filter))
                    .perform(click(), pressKey(KeyEvent.KEYCODE_TAB));
            onView(withId(ademar.textlauncher.R.id.open_parent_controls))
                    .check(matches(isFocused()))
                    .perform(pressKey(KeyEvent.KEYCODE_ENTER));

            onView(withHint(R.string.parent_pin))
                    .check(matches(isDisplayed()));
            onView(withText(R.string.unlock)).check(matches(isDisplayed()));
        }

        Log.i(TAG, "TALKBACK_ACTIVE_CHILD_LAUNCHER_TO_PARENT_PIN_KEYBOARD_NAVIGATION_PASSED; emulator audio output is disabled");
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void runShell(String command) throws Exception {
        ParcelFileDescriptor descriptor = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().executeShellCommand(command);
        try (InputStream stream = new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            byte[] buffer = new byte[512];
            while (stream.read(buffer) != -1) {
                // Drain output so the shell command completes before the next assertion.
            }
        }
    }
}
