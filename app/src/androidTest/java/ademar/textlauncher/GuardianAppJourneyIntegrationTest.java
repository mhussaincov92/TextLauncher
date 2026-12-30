package ademar.textlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.accessibility.AccessibilityChecks;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.guardian.GuardianInstallRole;
import ademar.textlauncher.guardian.GuardianInstallRoleNavigation;
import ademar.textlauncher.guardian.GuardianNetworkFilterService;
import ademar.textlauncher.guardian.GuardianPreferences;
import ademar.textlauncher.guardian.GuardianUsageMonitorService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Cross-screen journey test for the main Child / Parent-controls / browser routes. */
@RunWith(AndroidJUnit4.class)
public final class GuardianAppJourneyIntegrationTest {
    private static final String TEST_PIN = "246810";
    private static final String APPROVED_SITE = "school.example.org";

    private Context context;
    private GuardianPreferences preferences;

    @Before
    public void prepareChildJourney() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.stopService(new android.content.Intent(context, GuardianUsageMonitorService.class));
        context.stopService(new android.content.Intent(context, GuardianNetworkFilterService.class));
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().clear().commit();

        preferences = new GuardianPreferences(context);
        assertTrue("Integration fixture must select Child explicitly",
                preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        preferences.setParentPin(TEST_PIN);
        preferences.setAllowedDomains(java.util.Collections.singleton(APPROVED_SITE));
        preferences.setDailyTimeLimitEnabled(false);
        assertTrue(GuardianInstallRoleNavigation.setChildHomeEntryEnabled(context, true));
    }

    @After
    public void stopServicesAndRestoreHomeComponent() {
        context.stopService(new android.content.Intent(context, GuardianUsageMonitorService.class));
        context.stopService(new android.content.Intent(context, GuardianNetworkFilterService.class));
        context.getPackageManager().setComponentEnabledSetting(
                new ComponentName(context, Activity.class),
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP);
    }

    @Test
    public void childCanOpenApprovedSitesAuthenticateParentAndReturnToLauncher() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            // Child launcher -> built-in approved-sites picker -> back to launcher.
            onView(withId(R.id.learning_sites)).check(matches(isDisplayed())).perform(click());
            onView(withText(R.string.learning_sites)).check(matches(isDisplayed()));
            onView(withText("Open " + APPROVED_SITE)).check(matches(isDisplayed()));
            onView(withText(R.string.back_to_apps)).perform(click());
            onView(withId(R.id.learning_sites)).check(matches(isDisplayed()));

            // Child launcher -> PIN gate -> Parent controls -> preview launcher.
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin))
                    .perform(typeText(TEST_PIN), closeSoftKeyboard());
            onView(withText(R.string.unlock)).perform(click());
            onView(withText(R.string.parent_controls)).check(matches(isDisplayed()));

            onView(withText(R.string.preview_child_launcher))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                    .perform(click());
            onView(withId(R.id.learning_sites)).check(matches(isDisplayed()));
            onView(withId(R.id.open_parent_controls)).check(matches(isDisplayed()));
        }

        assertEquals("Returning from Parent controls must retain Child role",
                GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
        assertTrue("Approved browser host must remain saved across the route",
                preferences.getAllowedDomains().contains(APPROVED_SITE));
    }
}
