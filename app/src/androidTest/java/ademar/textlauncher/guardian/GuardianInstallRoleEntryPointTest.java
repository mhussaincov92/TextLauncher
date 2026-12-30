package ademar.textlauncher.guardian;

import android.content.ComponentName;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.view.KeyEvent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.Activity;
import ademar.textlauncher.LauncherActivity;
import ademar.textlauncher.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.accessibility.AccessibilityChecks.enable;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.pressKey;
import static androidx.test.espresso.matcher.ViewMatchers.isClickable;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isFocusable;
import static androidx.test.espresso.matcher.ViewMatchers.isFocused;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GuardianInstallRoleEntryPointTest {
    private Context context;
    private GuardianPreferences preferences;
    private PackageManager packageManager;
    private ComponentName childHomeComponent;

    private void launchAppIcon() {
        Intent launch = new Intent(context, LauncherActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(launch);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private void launchChildHomeDirectly() {
        Intent launch = new Intent(context, Activity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(launch);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private void launchParentKeyDirectly() {
        Intent launch = new Intent(context, ParentKeyActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(launch);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Before
    public void resetInstallState() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = new GuardianPreferences(context);
        boolean cleared = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        assertTrue("Could not clear installation test preferences", cleared);
        packageManager = context.getPackageManager();
        childHomeComponent = new ComponentName(context, Activity.class);
        packageManager.setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
    }

    @After
    public void restoreHomeComponentForNextTest() {
        packageManager.setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
    }

    @Test
    public void freshInstallRoleChoicesAreClearlyLabelledAndAccessible() {
        enable().setRunChecksFromRootView(true);
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
            onView(withText(R.string.install_role_intro)).check(matches(isDisplayed()));
            onView(withText(R.string.install_role_child_button))
                    .check(matches(isDisplayed()))
                    .check(matches(isClickable()))
                    .check(matches(isFocusable()));
            onView(withText(R.string.install_role_parent_button))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                    .check(matches(isClickable()))
                    .check(matches(isFocusable()));
        }
    }

    @Test
    public void keyboardTabAndEnterCanChooseOffscreenParentRole() {
        enable().setRunChecksFromRootView(true);
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            // The heading is deliberately focusable so keyboard and switch users
            // have a predictable starting point before the first role control.
            onView(withText(R.string.install_role_title))
                    .perform(click(), pressKey(KeyEvent.KEYCODE_TAB));
            onView(withText(R.string.install_role_child_button)).check(matches(isFocused()));

            // The Parent choice is below the fold. Tab must move focus into view;
            // Enter must activate the same action as a touch selection.
            onView(withText(R.string.install_role_child_button))
                    .perform(pressKey(KeyEvent.KEYCODE_TAB));
            onView(withText(R.string.install_role_parent_button))
                    .check(matches(isDisplayed()))
                    .check(matches(isFocusable()))
                    .check(matches(isFocused()))
                    .perform(pressKey(KeyEvent.KEYCODE_ENTER));
        }

        assertEquals(GuardianInstallRole.Role.PARENT,
                new GuardianPreferences(context).getInstallRole(false));
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                packageManager.getComponentEnabledSetting(childHomeComponent));
        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
    }

    @Test
    public void appIconEntryPointShowsRoleChoicesOnFreshInstall() {
        enable().setRunChecksFromRootView(true);
        launchAppIcon();
        onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
        onView(withText(R.string.install_role_child_button)).check(matches(isDisplayed()));
        onView(withText(R.string.install_role_parent_button))
                .perform(scrollTo())
                .check(matches(isDisplayed()));
    }

    @Test
    public void appIconEntryPointReopensParentKeyWithoutChildHomeEntry() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        enable().setRunChecksFromRootView(true);
        launchAppIcon();

        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                packageManager.getComponentEnabledSetting(childHomeComponent));
        assertTrue("Parent Key must retain the normal app-icon entry point",
                packageManager.getLaunchIntentForPackage(context.getPackageName()) != null);
    }

    @Test
    public void directChildHomeLaunchInParentRoleRedirectsBeforeChildStateIsCreated() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        // Simulate another Android component restoring or enabling the Home
        // entry. An explicit launch must still pass through the role gate.
        packageManager.setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);

        launchChildHomeDirectly();

        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                packageManager.getComponentEnabledSetting(childHomeComponent));
        java.util.Map<String, ?> stored = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE).getAll();
        assertEquals("A direct Child Home launch must not create Child-mode state",
                1, stored.size());
        assertEquals("parent", stored.get("installation_role"));
    }

    @Test
    public void directChildHomeLaunchOnUnselectedInstallShowsRoleChooser() {
        // A fresh installation keeps the Home activity enabled until a role is
        // selected. Exercise that real state: an explicit launch must reach the
        // activity role gate and then show the selector.
        assertTrue(GuardianInstallRoleNavigation.isChildHomeEntryEnabled(context));

        launchChildHomeDirectly();

        onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
        onView(withText(R.string.parent_key_status)).check(doesNotExist());
        assertTrue("The direct launch must not create setup or policy preferences",
                context.getSharedPreferences(
                        "little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().isEmpty());
    }

    @Test
    public void parentKeyRemainsIsolatedAfterActivityRecreation() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));

        try (ActivityScenario<ParentKeyActivity> scenario =
                     ActivityScenario.launch(ParentKeyActivity.class)) {
            onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
            assertEquals(GuardianInstallRole.Role.PARENT,
                    new GuardianPreferences(context).getInstallRole(false));
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    packageManager.getComponentEnabledSetting(childHomeComponent));
        }
    }

    @Test
    public void directParentKeyLaunchInChildRoleRedirectsToChildMode() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        assertTrue(preferences.dismissFirstRunSetup());

        launchParentKeyDirectly();

        onView(withText(R.string.parent_key_status)).check(doesNotExist());
        onView(withText(R.string.install_role_title)).check(doesNotExist());
        assertEquals(GuardianInstallRole.Role.CHILD,
                new GuardianPreferences(context).getInstallRole(false));
        assertTrue(GuardianInstallRoleNavigation.isChildHomeEntryEnabled(context));
    }

    @Test
    public void directParentKeyLaunchOnUnselectedInstallShowsRoleChooser() {
        launchParentKeyDirectly();

        onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
        onView(withText(R.string.parent_key_status)).check(doesNotExist());
        assertTrue("Parent Key entry must not choose a role on behalf of the user",
                context.getSharedPreferences(
                        "little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().isEmpty());
    }

    @Test
    public void unselectedRoleChooserSurvivesActivityRecreation() {
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
            onView(withText(R.string.install_role_child_button)).check(matches(isDisplayed()));
            onView(withText(R.string.install_role_parent_button))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            assertEquals(GuardianInstallRole.Role.UNSELECTED,
                    preferences.getInstallRole(false));
        }
    }

    @Test
    public void childModeSurvivesActivityRecreationWithoutChangingRole() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        assertTrue(preferences.dismissFirstRunSetup());

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            scenario.recreate();
            onView(withText(R.string.parent_key_status)).check(doesNotExist());
            onView(withText(R.string.install_role_title)).check(doesNotExist());
            assertEquals(GuardianInstallRole.Role.CHILD,
                    new GuardianPreferences(context).getInstallRole(false));
            assertTrue(GuardianInstallRoleNavigation.isChildHomeEntryEnabled(context));
        }
    }

    @Test
    public void repeatedParentAppIconLaunchesKeepParentModeAndHomeDisabled() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));

        launchAppIcon();
        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
        launchAppIcon();

        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
        assertEquals(GuardianInstallRole.Role.PARENT,
                new GuardianPreferences(context).getInstallRole(false));
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                packageManager.getComponentEnabledSetting(childHomeComponent));
    }

    @Test
    public void choosingParentRoleOpensParentKeyAndDisablesChildHomeEntry() {
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.install_role_parent_button)).perform(
                    scrollTo(), androidx.test.espresso.action.ViewActions.click());
            assertEquals(GuardianInstallRole.Role.PARENT,
                    new GuardianPreferences(context).getInstallRole(false));
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    packageManager.getComponentEnabledSetting(childHomeComponent));
            onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
            onView(withText(R.string.open_parent_controls)).check(doesNotExist());
            onView(withText(R.string.restore_normal_use)).check(doesNotExist());
        }
    }

    @Test
    public void choosingChildRoleKeepsTheChildHomeEntryEnabled() {
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.install_role_child_button)).perform(
                    androidx.test.espresso.action.ViewActions.click());
            assertEquals(GuardianInstallRole.Role.CHILD,
                    new GuardianPreferences(context).getInstallRole(false));
            assertTrue(GuardianInstallRoleNavigation.isChildHomeEntryEnabled(context));
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    packageManager.getComponentEnabledSetting(childHomeComponent));
        }
    }


    @Test
    public void parentRoleBootReceiverDoesNotCreateChildSetupOrVpnState() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        new GuardianBootReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        java.util.Map<String, ?> stored = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE).getAll();
        assertEquals(1, stored.size());
        assertEquals("parent", stored.get("installation_role"));
    }

    @Test
    public void parentRoleBootReceiverIgnoresUnrelatedBroadcast() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        new GuardianBootReceiver().onReceive(context,
                new Intent(Intent.ACTION_PACKAGE_ADDED));

        java.util.Map<String, ?> stored = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE).getAll();
        assertEquals(1, stored.size());
        assertEquals("parent", stored.get("installation_role"));
    }

    @Test
    public void unselectedInstallationBootDoesNotCreateChildState() {
        packageManager.setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        new GuardianBootReceiver().onReceive(context,
                new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertTrue("An unselected installation must not gain Child setup or VPN state",
                context.getSharedPreferences(
                        "little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().isEmpty());
    }

    @Test
    public void unknownRoleWithoutLegacyDataReturnsToRoleChooser() {
        boolean saved = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("installation_role", "damaged-value").commit();
        assertTrue(saved);

        launchAppIcon();

        onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
        onView(withText(R.string.parent_key_status)).check(doesNotExist());
    }

    @Test
    public void reopeningRoleSelectorCannotSwitchAnExistingParentInstall() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));

        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
            onView(withText(R.string.install_role_title)).check(doesNotExist());
            assertEquals(GuardianInstallRole.Role.PARENT,
                    new GuardianPreferences(context).getInstallRole(false));
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    packageManager.getComponentEnabledSetting(childHomeComponent));
        }
    }

    @Test
    public void childRoleAppIconEntryPointStaysInChildMode() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));

        launchAppIcon();

        onView(withText(R.string.install_role_title)).check(doesNotExist());
        onView(withText(R.string.parent_key_status)).check(doesNotExist());
        assertTrue(GuardianInstallRoleNavigation.isChildHomeEntryEnabled(context));
        assertEquals(GuardianInstallRole.Role.CHILD,
                new GuardianPreferences(context).getInstallRole(false));
    }

    @Test
    public void wrongTypeRoleMarkerOnBootDoesNotCrashOrCreateChildState() {
        boolean saved = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putBoolean("installation_role", true).commit();
        assertTrue(saved);
        packageManager.setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);

        new GuardianBootReceiver().onReceive(context,
                new Intent(Intent.ACTION_BOOT_COMPLETED));

        java.util.Map<String, ?> stored = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE).getAll();
        assertEquals(1, stored.size());
        assertEquals(Boolean.TRUE, stored.get("installation_role"));
        assertEquals(GuardianInstallRole.Role.UNSELECTED,
                preferences.getInstallRole(false));
    }

    @Test
    public void existingChildPinMigratesDirectlyToChildWithoutRoleChooser() {
        preferences.setParentPin("246810");
        try (ActivityScenario<GuardianInstallRoleActivity> scenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            assertEquals(GuardianInstallRole.Role.CHILD,
                    new GuardianPreferences(context).getInstallRole(false));
            onView(withText(R.string.install_role_title)).check(doesNotExist());
            assertTrue(GuardianInstallRoleNavigation.isChildHomeEntryEnabled(context));
        }
    }
}
