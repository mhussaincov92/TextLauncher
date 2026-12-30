package ademar.textlauncher;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.Settings;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import ademar.textlauncher.guardian.FirstRunSetupActivity;
import ademar.textlauncher.guardian.GuardianInstallRole;
import ademar.textlauncher.guardian.GuardianInstallRoleNavigation;
import ademar.textlauncher.guardian.GuardianPreferences;

import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Exercises the real settings-to-wizard return transition.
 *
 * The wizard intentionally starts the correct role Activity and finishes itself
 * from onResume when its persisted role changes. ActivityScenario.moveToState()
 * is not suitable for this case because it expects the old Activity to reach RESUMED even though it immediately
 * finishes as part of the redirect. Instead, this test
 * places Android Settings above the wizard and returns using the system Back
 * action, then observes the old Activity's actual destruction independently.
 */
@RunWith(AndroidJUnit4.class)
public final class FirstRunSetupRoleReturnLifecycleTest {
    private static final long SETTINGS_TIMEOUT_MS = 15_000L;
    private static final long DESTROY_TIMEOUT_SECONDS = 10L;
    private static final String SETTINGS_PREFS = "little_guardian_parent_settings";

    private Context context;
    private GuardianPreferences preferences;
    private Application application;
    private ComponentName childHomeComponent;

    @Before
    public void resetLocalState() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        application = (Application) context.getApplicationContext();
        context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        childHomeComponent = new ComponentName(context, ademar.textlauncher.Activity.class);
        context.getPackageManager().setComponentEnabledSetting(
                childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP);
    }

    @After
    public void restoreHomeComponent() {
        if (context != null && childHomeComponent != null) {
            context.getPackageManager().setComponentEnabledSetting(
                    childHomeComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    PackageManager.DONT_KILL_APP);
        }
    }

    private boolean waitForForegroundPackage(UiDevice device, String packageName) {
        long deadline = SystemClock.uptimeMillis() + SETTINGS_TIMEOUT_MS;
        while (SystemClock.uptimeMillis() < deadline) {
            if (packageName.equals(device.getCurrentPackageName())) {
                return true;
            }
            SystemClock.sleep(100L);
        }
        return packageName.equals(device.getCurrentPackageName());
    }

    private void sendSystemBackThroughShell() throws Exception {
        ParcelFileDescriptor commandOutput = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().executeShellCommand("input keyevent 4");
        try (InputStream output =
                     new ParcelFileDescriptor.AutoCloseInputStream(commandOutput)) {
            byte[] buffer = new byte[128];
            while (output.read(buffer) != -1) {
                // Drain output so the shell command has fully completed.
            }
        }
    }

    private void prepareActiveChildWizard() {
        assertTrue("The fixture must explicitly select the Child role",
                preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        assertTrue("Setup preparation must be persisted",
                preferences.markSetupPrepared(42));
        preferences.markSetupBootDetected();
        assertTrue("The wizard must be active before it is launched",
                preferences.activateSetupAfterBoot(42));
        preferences.setSetupStep(0);
    }

    private void returnFromSettingsAfterChangingRole(
            GuardianInstallRole.Role nextRole,
            int expectedDestinationTitle) throws Exception {
        prepareActiveChildWizard();

        Intent settingsIntent = new Intent(Settings.ACTION_SETTINGS);
        String settingsPackage = "com.android.settings";

        CountDownLatch wizardDestroyed = new CountDownLatch(1);
        Application.ActivityLifecycleCallbacks lifecycleCallbacks =
                new Application.ActivityLifecycleCallbacks() {
                    @Override public void onActivityCreated(Activity activity, Bundle state) { }
                    @Override public void onActivityStarted(Activity activity) { }
                    @Override public void onActivityResumed(Activity activity) { }
                    @Override public void onActivityPaused(Activity activity) { }
                    @Override public void onActivityStopped(Activity activity) { }
                    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
                    @Override public void onActivityDestroyed(Activity activity) {
                        if (activity instanceof FirstRunSetupActivity) {
                            wizardDestroyed.countDown();
                        }
                    }
                };

        application.registerActivityLifecycleCallbacks(lifecycleCallbacks);
        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_welcome_title)).check(matches(isDisplayed()));

            // Use the actual Android Settings activity as the covering screen.
            // The wizard receives a real OS-driven onResume when Back is pressed.
            scenario.onActivity(activity -> activity.startActivity(settingsIntent));

            UiDevice device = UiDevice.getInstance(
                    InstrumentationRegistry.getInstrumentation());
            assertTrue("Android Settings did not become the foreground screen. "
                            + "Current package: " + device.getCurrentPackageName(),
                    waitForForegroundPackage(device, settingsPackage));
            assertEquals("The wizard must remain alive while Settings is open",
                    1L, wizardDestroyed.getCount());

            context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
                    .edit().clear().commit();
            preferences = new GuardianPreferences(context);
            if (nextRole != GuardianInstallRole.Role.UNSELECTED) {
                assertTrue("The role change must be saved before returning",
                        preferences.selectInstallRole(nextRole));
            }

            // Instrumentation input injection is restricted to this test app and
            // cannot send a key to the separate Settings app. Use the test
            // automation shell's input command for a genuine system Back key.
            sendSystemBackThroughShell();

            assertTrue("The stale Child wizard must be destroyed after the role redirect. "
                            + "Current package: " + device.getCurrentPackageName(),
                    wizardDestroyed.await(DESTROY_TIMEOUT_SECONDS, TimeUnit.SECONDS));

            assertTrue("The selected role destination did not return to the foreground. "
                            + "Current package: " + device.getCurrentPackageName(),
                    waitForForegroundPackage(device, context.getPackageName()));
            onView(withText(expectedDestinationTitle)).check(matches(isDisplayed()));
            assertEquals("The selected installation role must remain authoritative",
                    nextRole, preferences.getInstallRole(false));
            assertFalse("Parent or unselected role must not retain prepared Child setup",
                    preferences.isSetupPrepared());
            assertFalse("Parent or unselected role must not retain active Child setup",
                    preferences.isSetupActive());
        } finally {
            application.unregisterActivityLifecycleCallbacks(lifecycleCallbacks);
        }
    }

    @Test
    public void wizardRechecksParentRoleWhenReturningFromSystemSettings() throws Exception {
        returnFromSettingsAfterChangingRole(
                GuardianInstallRole.Role.PARENT,
                R.string.parent_key_status);
    }

    @Test
    public void wizardRechecksUnselectedRoleWhenReturningFromSystemSettings() throws Exception {
        returnFromSettingsAfterChangingRole(
                GuardianInstallRole.Role.UNSELECTED,
                R.string.install_role_title);
    }
}
