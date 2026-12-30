package ademar.textlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.speech.tts.TextToSpeech;
import android.net.VpnService;
import android.view.KeyEvent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.accessibility.AccessibilityChecks;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.guardian.GuardianInstallRole;
import ademar.textlauncher.guardian.GuardianInstallRoleActivity;
import ademar.textlauncher.guardian.GuardianPreferences;
import ademar.textlauncher.guardian.GuardianNetworkFilterService;
import ademar.textlauncher.guardian.GuardianVpnAvailability;
import ademar.textlauncher.guardian.GuardianNetworkFilterTunnelPlan;
import ademar.textlauncher.guardian.GuardianProtectedServicePackages;
import ademar.textlauncher.guardian.LearningSitesActivity;
import ademar.textlauncher.guardian.WebsiteAccessWindow;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.action.ViewActions.pressBack;
import static androidx.test.espresso.action.ViewActions.pressKey;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.hasContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.isClickable;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isFocusable;
import static androidx.test.espresso.matcher.ViewMatchers.isFocused;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.anyOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GuardianAccessibilityTest {
    private static final String TEST_PARENT_PIN = "246810";

    @Before
    public void prepareParentSetup() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        GuardianPreferences preferences = new GuardianPreferences(context);
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences.setParentPin(TEST_PARENT_PIN);
        preferences.setDailyTimeLimitEnabled(true);
        preferences.setDailyLimitMinutes(60);
    }

    @Test
    public void freshInstallChoosesChildBeforeShowingPreparationAndWaitingForWizard() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();

        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<GuardianInstallRoleActivity> roleScenario =
                     ActivityScenario.launch(GuardianInstallRoleActivity.class)) {
            onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
            onView(withText(R.string.install_role_child_button)).perform(click());
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals("A fresh install must select Child before entering its setup wizard",
                GuardianInstallRole.Role.CHILD,
                new GuardianPreferences(context).getInstallRole(false));
        // The emulator may already have Little Guardian selected as Home.
        // In that case the correct first Child screen is the restart message.
        onView(anyOf(
                withText(R.string.setup_prepare_title),
                withText(R.string.setup_ready_title)
        )).check(matches(isDisplayed()));
        onView(withText(R.string.setup_choose_home)).check(matches(allOf(
                isDisplayed(), isClickable(), isFocusable()
        )));
        onView(withText(R.string.setup_welcome_title)).check(doesNotExist());
    }

    @Test
    public void setupDraftAndStepSurviveReopeningPreferences() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        GuardianPreferences preferences = new GuardianPreferences(context);
        preferences.setSetupStep(4);
        preferences.setSetupDraftWebsites("school.example.org");
        preferences.setSetupDraftDailyLimitEnabled(true);
        preferences.setSetupDraftDailyLimitMinutes(45);

        GuardianPreferences reopened = new GuardianPreferences(context);
        assertTrue("The current wizard step should be saved", reopened.getSetupStep() == 4);
        assertTrue("Website draft should survive reopening", reopened.getSetupDraftWebsites().contains("school.example.org"));
        assertTrue("Daily-limit choice should survive reopening", reopened.isSetupDraftDailyLimitEnabled());
        assertTrue("Daily minutes should survive reopening", reopened.getSetupDraftDailyLimitMinutes() == 45);
    }

    @Test
    public void setupDoesNotStartUntilTheDeviceHasRebooted() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        GuardianPreferences preferences = new GuardianPreferences(context);

        preferences.markSetupPrepared(77);
        assertTrue("The setup must not start during the boot in which Home was chosen",
                !preferences.activateSetupAfterBoot(77));
        assertTrue("The wizard must remain inactive before a reboot",
                !preferences.isSetupActive());
        assertTrue("The wizard starts after the boot count increases",
                preferences.activateSetupAfterBoot(78));
    }

    @Test
    public void bootCompletedClearsStaleVpnStateAndStillReleasesFirstRunSetup() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        GuardianPreferences preferences = new GuardianPreferences(context);
        preferences.markSetupPrepared(-1);
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().putString("state", GuardianNetworkFilterService.STATE_ACTIVE).commit();

        new ademar.textlauncher.guardian.GuardianBootReceiver().onReceive(
                context, new Intent(Intent.ACTION_BOOT_COMPLETED));

        assertEquals("A VPN that is not restarted after reboot must not look active",
                GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));
        assertTrue("The same boot broadcast must still release the first-run wizard",
                preferences.activateSetupAfterBoot(-1));
    }

    @Test
    public void bootCompletedFallbackCanReleaseTheWizard() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        GuardianPreferences preferences = new GuardianPreferences(context);

        preferences.markSetupPrepared(-1);
        preferences.markSetupBootDetected();
        assertTrue("A boot-completed broadcast is the fallback when the boot counter is unavailable",
                preferences.activateSetupAfterBoot(-1));
    }

    @Test
    public void parentCanCompleteTheWholeFirstRunWizardWithoutEnablingLockdown() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        GuardianPreferences preferences = new GuardianPreferences(context);
        preferences.markSetupPrepared(100);
        preferences.markSetupBootDetected();
        assertTrue(preferences.activateSetupAfterBoot(100));

        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<ademar.textlauncher.guardian.FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(ademar.textlauncher.guardian.FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_welcome_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_next)).perform(click());

            onView(withText(R.string.setup_accessibility_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_next)).perform(click());

            onView(withText(R.string.setup_pin_title)).check(matches(isDisplayed()));
            onView(withHint(R.string.setup_pin_new)).perform(typeText(TEST_PARENT_PIN), closeSoftKeyboard());
            onView(withHint(R.string.setup_pin_confirm)).perform(typeText(TEST_PARENT_PIN), closeSoftKeyboard());
            onView(withText(R.string.setup_next)).perform(click());

            onView(withText(R.string.setup_apps_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_back)).perform(click());
            onView(withText(R.string.setup_pin_already_created)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_next)).perform(click());
            onView(withText(R.string.setup_apps_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_save_apps)).perform(click());

            onView(withText(R.string.setup_websites_title)).check(matches(isDisplayed()));
            onView(withHint(R.string.setup_websites_hint))
                    .perform(typeText("school.example.org"), closeSoftKeyboard());
            onView(withText(R.string.setup_next)).perform(click());

            onView(withText(R.string.setup_time_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_next)).perform(click());

            onView(withText(R.string.setup_review_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_finish)).perform(click());
            onView(withText(R.string.setup_finish_title)).check(matches(isDisplayed()));
        }

        GuardianPreferences saved = new GuardianPreferences(context);
        assertTrue("The parent PIN must be saved", saved.isParentPinConfigured());
        assertTrue("The reviewed setup must be committed", saved.isSetupCompleted());
        assertTrue("First run must not enable protected child mode", !saved.isChildModeEnabled());
        assertTrue("The daily timer remains off when the parent leaves it off",
                !saved.isDailyTimeLimitEnabled());
        assertTrue("The approved learning host is saved and normalized",
                saved.getAllowedDomains().contains("school.example.org"));
        assertTrue("The parent PIN is not exposed as plain text in local preferences",
                !context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().toString().contains(TEST_PARENT_PIN));
    }

    @Test
    public void policyRecoveryWarningIsStoredUntilRecoverySucceeds() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        GuardianPreferences preferences = new GuardianPreferences(context);

        preferences.setPolicyRecoveryRequired(true);
        assertTrue("A failed recovery must remain visible to the parent",
                preferences.isPolicyRecoveryRequired());

        preferences.setPolicyRecoveryRequired(false);
        assertTrue("A successful retry clears the warning",
                !preferences.isPolicyRecoveryRequired());
    }

    @Test
    public void childLauncherHasNamedSearchParentAndAppControls() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.filter)).check(matches(allOf(
                    isDisplayed(),
                    withHint(R.string.filter)
            )));
            onView(withId(R.id.open_parent_controls)).check(matches(allOf(
                    isDisplayed(),
                    isClickable(),
                    isFocusable(),
                    hasContentDescription()
            )));
            onView(withId(R.id.list)).check(matches(hasContentDescription()));
            onView(withId(R.id.clear_filter)).check(matches(hasContentDescription()));
        }
    }

    @Test
    public void keyboardTabAndEnterReachParentControls() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.filter))
                    .perform(click(), pressKey(KeyEvent.KEYCODE_TAB));
            onView(withId(R.id.open_parent_controls)).check(matches(isFocused()));
            onView(withId(R.id.open_parent_controls)).perform(pressKey(KeyEvent.KEYCODE_ENTER));
            onView(withHint(R.string.parent_pin)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void setupCancellationIsAccessibleAndPreservesParentPin() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        GuardianPreferences preferences = new GuardianPreferences(context);
        assertTrue(preferences.isParentPinConfigured());
        preferences.markSetupPrepared(100);
        preferences.markSetupBootDetected();
        assertTrue(preferences.activateSetupAfterBoot(100));
        preferences.setSetupDraftWebsites("school.example.org");

        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<ademar.textlauncher.guardian.FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(ademar.textlauncher.guardian.FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_cancel_setup))
                    .check(matches(allOf(isDisplayed(), isClickable(), isFocusable())))
                    .perform(click());
            onView(withText(R.string.setup_cancel_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_cancel_message)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_cancel_confirm)).perform(click());
        }

        GuardianPreferences afterCancel = new GuardianPreferences(context);
        assertTrue("Cancellation should be persisted", afterCancel.isSetupDismissed());
        assertTrue("The existing PIN must remain valid", afterCancel.verifyParentPin(TEST_PARENT_PIN));
        assertTrue("The unfinished website draft must be discarded",
                afterCancel.getSetupDraftWebsites().isEmpty());
    }

    @Test
    public void parentCanReviewAndCancelNormalUseRecoveryDialog() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.restore_normal_use))
                    .perform(scrollTo())
                    .check(matches(allOf(isDisplayed(), isClickable(), isFocusable())))
                    .perform(click());
            onView(withText(R.string.restore_normal_use_title)).check(matches(isDisplayed()));
            onView(withText(R.string.restore_normal_use_message)).check(matches(isDisplayed()));
            onView(withText(R.string.network_filter_cancel)).perform(click());

            onView(withText(R.string.restore_normal_use))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
        }
    }

    @Test
    public void parentControlsExposeAccessibilityAndSpeechSettings() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).check(matches(isDisplayed()));
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.notification_controls_heading))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.notification_enabled_status))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.notification_manage_button))
                    .perform(scrollTo())
                    .check(matches(allOf(isDisplayed(), isClickable(), isFocusable())));

            onView(withText(R.string.accessibility_and_speech))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.open_accessibility_settings))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.open_text_to_speech_settings))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.test_current_speech_engine))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));

            onView(withText(R.string.parent_controls))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.parent_controls)).perform(pressBack());
            onView(withId(R.id.open_parent_controls)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void parentCanGrantExtraTimeThroughTheParentControls() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());
            onView(withText(R.string.grant_extra_time))
                    .perform(scrollTo())
                    .check(matches(allOf(isDisplayed(), isClickable())))
                    .perform(click());
            onView(withHint(R.string.extra_time_minutes_hint))
                    .check(matches(isDisplayed()))
                    .perform(typeText("15"));
            onView(withText(R.string.apply_extra_time)).perform(click());
        }

        assertTrue("Parent grant should be stored for the current local day",
                new GuardianPreferences(context).getExtraTimeMinutesToday() == 15);
    }

    @Test
    public void parentCanSetASeparateLearningWebsiteTimeLimit() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());
            onView(withText(R.string.website_time_limit))
                    .perform(scrollTo())
                    .check(matches(allOf(isDisplayed(), isClickable())))
                    .perform(click());
            onView(withHint(R.string.website_time_limit_minutes_hint))
                    .check(matches(isDisplayed()))
                    .perform(replaceText("20"));
            onView(withText(R.string.save_website_time_limit)).perform(click());
        }

        GuardianPreferences preferences = new GuardianPreferences(context);
        assertTrue("Website time limit should be enabled",
                preferences.isWebsiteTimeLimitEnabled());
        assertTrue("Website limit should be twenty minutes",
                preferences.getWebsiteTimeLimitMinutes() == 20);
    }

    @Test
    public void parentCanConfigureOvernightWebsiteAccessHours() {
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());
            onView(withText(R.string.website_access_hours))
                    .perform(scrollTo())
                    .check(matches(allOf(isDisplayed(), isClickable())))
                    .perform(click());
            onView(withHint(R.string.website_access_start_hint))
                    .check(matches(isDisplayed()))
                    .perform(replaceText("19:00"));
            onView(withHint(R.string.website_access_end_hint))
                    .perform(replaceText("07:00"));
            onView(withText(R.string.save_website_access_hours)).perform(click());
        }

        GuardianPreferences preferences = new GuardianPreferences(context);
        assertTrue("Website access window should be enabled",
                preferences.isWebsiteAccessWindowEnabled());
        assertTrue("Start time should be 19:00",
                preferences.getWebsiteAccessWindowStartMinutes() == 19 * 60);
        assertTrue("End time should be 07:00",
                preferences.getWebsiteAccessWindowEndMinutes() == 7 * 60);
        assertTrue("Overnight time should be allowed after midnight",
                WebsiteAccessWindow.isAllowedAt(19 * 60, 7 * 60, 0));
        assertTrue("Morning after the end time should be blocked",
                !WebsiteAccessWindow.isAllowedAt(19 * 60, 7 * 60, 8 * 60));
    }

    @Test
    public void learningSitesPickerShowsOnlyParentApprovedHosts() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        GuardianPreferences preferences = new GuardianPreferences(context);
        preferences.setAllowedDomains(Collections.singleton("school.example.org"));

        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            onView(withText("Open school.example.org")).check(matches(isDisplayed()));
            onView(withText("Open attacker.example")).check(doesNotExist());
        }
    }

    @Test
    public void networkFilterManifestUsesProtectedVpnServiceAndDisablesAlwaysOn() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent intent = new Intent(VpnService.SERVICE_INTERFACE)
                .setPackage(context.getPackageName());
        ResolveInfo resolved = context.getPackageManager().resolveService(intent,
                PackageManager.GET_META_DATA);

        assertEquals("Active-VPN detection requires ACCESS_NETWORK_STATE in the APK",
                PackageManager.PERMISSION_GRANTED,
                context.getPackageManager().checkPermission(
                        android.Manifest.permission.ACCESS_NETWORK_STATE,
                        context.getPackageName()));
        assertTrue("The VPN service must be registered with Android", resolved != null);
        assertTrue("Only Android may bind to the VPN service",
                "android.permission.BIND_VPN_SERVICE".equals(resolved.serviceInfo.permission));
        assertTrue("The VPN service must be explicitly exported for Android to bind",
                resolved.serviceInfo.exported);
        assertTrue("Always-on VPN must remain disabled for this prototype",
                resolved.serviceInfo.metaData != null
                        && !resolved.serviceInfo.metaData.getBoolean(
                                "android.net.VpnService.SUPPORTS_ALWAYS_ON", true));
    }

    @Test
    public void failedVpnNetworkScanMustNotBeTreatedAsNoExistingVpn() {
        assertEquals(GuardianVpnAvailability.State.UNKNOWN,
                GuardianVpnAvailability.fromScanResult(false, false));
    }

    @Test
    public void experimentalNetworkFilterExplainsNoTrafficIsRoutedBeforeConsent() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.network_filter_heading))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
            onView(withText(R.string.network_filter_start))
                    .perform(scrollTo())
                    .check(matches(isClickable()))
                    .perform(click());
            onView(withText(R.string.network_filter_explanation))
                    .check(matches(isDisplayed()));
            onView(withText(R.string.network_filter_cancel)).perform(click());
        }

        assertTrue("Cancelling the explanation must leave the test VPN off",
                GuardianNetworkFilterService.STATE_OFF.equals(
                        GuardianNetworkFilterService.getState(context)));
    }

    @Test
    public void experimentalTunnelPlanContainsNoRoutesAndNoDnsServers() {
        assertTrue("The first VPN prototype must not route any destinations",
                GuardianNetworkFilterTunnelPlan.getRoutes().isEmpty());
        assertTrue("The first VPN prototype must not replace DNS",
                GuardianNetworkFilterTunnelPlan.getDnsServers().isEmpty());
        assertTrue("The interface needs a single host address, not a gateway subnet",
                GuardianNetworkFilterTunnelPlan.getInterfacePrefixLength() == 32);
    }

    @Test
    public void installedSpeechAndAccessibilityServicesAreProtectedFromAppSuspension() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        PackageManager packageManager = context.getPackageManager();
        Set<String> protectedPackages = GuardianProtectedServicePackages.getProtectedPackages(context);

        List<ResolveInfo> speechEngines = packageManager.queryIntentServices(
                new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0);
        for (ResolveInfo service : speechEngines) {
            assertTrue("TTS engine must be protected: " + service.serviceInfo.packageName,
                    protectedPackages.contains(service.serviceInfo.packageName));
        }

        List<ResolveInfo> accessibilityServices = packageManager.queryIntentServices(
                new Intent("android.accessibilityservice.AccessibilityService"), 0);
        for (ResolveInfo service : accessibilityServices) {
            assertTrue("Accessibility service must be protected: " + service.serviceInfo.packageName,
                    protectedPackages.contains(service.serviceInfo.packageName));
        }
    }
}
