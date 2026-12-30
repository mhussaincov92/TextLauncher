package ademar.textlauncher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType;
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult;
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator;
import java.util.List;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.accessibility.AccessibilityChecks;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.guardian.FirstRunSetupActivity;
import ademar.textlauncher.guardian.GuardianBootReceiver;
import ademar.textlauncher.guardian.GuardianInstallRole;
import ademar.textlauncher.guardian.GuardianPreferences;
import ademar.textlauncher.guardian.GuardianUsageStatsReader;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class FirstRunSetupRegressionTest {
    private static final String TEST_PIN = "246810";
    private static final int STEP_PIN = 2;
    private static final int STEP_WEBSITES = 4;
    private static final int STEP_DAILY_TIME = 5;
    private static final int STEP_REVIEW = 6;

    private Context context;
    private GuardianPreferences preferences;

    @Before
    public void resetLocalState() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        setUsageAccess("default");
    }

    @After
    public void removeUsageAccessOverride() throws Exception {
        try {
            setUsageAccess("default");
        } finally {
            // Orchestrator clears app data, but PackageManager component overrides
            // survive between invocations. Restore the normal Child Home entry.
            context.getPackageManager().setComponentEnabledSetting(
                    new android.content.ComponentName(context, ademar.textlauncher.Activity.class),
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    android.content.pm.PackageManager.DONT_KILL_APP);
        }
    }

    private void setUsageAccess(String mode) throws Exception {
        String command = "appops set " + context.getPackageName()
                + " GET_USAGE_STATS " + mode;
        ParcelFileDescriptor descriptor = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().executeShellCommand(command);
        try (InputStream stream = new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            byte[] buffer = new byte[256];
            while (stream.read(buffer) != -1) {
                // Drain shell output so the command has completed before checking AppOps.
            }
        }
        SystemClock.sleep(250L);
    }

    private Matcher<View> withErrorText(String expectedError) {
        return new TypeSafeMatcher<View>() {
            @Override
            protected boolean matchesSafely(View view) {
                return view instanceof EditText
                        && expectedError.contentEquals(((EditText) view).getError());
            }

            @Override
            public void describeTo(Description description) {
                description.appendText("EditText error text: ").appendValue(expectedError);
            }
        };
    }

    private void assertAccessibilityErrorsAbsent(ActivityScenario<? extends android.app.Activity> scenario) {
        scenario.onActivity(activity -> {
            AccessibilityValidator validator = new AccessibilityValidator();
            validator.setRunChecksFromRootView(true);
            validator.setThrowExceptionForErrors(false);
            List<AccessibilityViewCheckResult> results =
                    validator.checkAndReturnResults(activity.getWindow().getDecorView());

            StringBuilder errors = new StringBuilder();
            for (AccessibilityViewCheckResult result : results) {
                if (result.getType() != AccessibilityCheckResultType.ERROR) {
                    continue;
                }
                errors.append("\n- ").append(result.getMessage());
                if (result.getSourceCheckClass() != null) {
                    errors.append(" [").append(result.getSourceCheckClass().getSimpleName()).append("]");
                }
                View view = result.getView();
                if (view != null) {
                    errors.append(" view=").append(view.getClass().getSimpleName());
                    errors.append(" id=").append(view.getId());
                    errors.append(" height=").append(view.getHeight());
                    errors.append(" width=").append(view.getWidth());
                    errors.append(" contentDescription=").append(view.getContentDescription());
                }
            }
            assertTrue("Accessibility errors in wizard hierarchy:" + errors, errors.length() == 0);
        });
    }

    private EditText findEditTextByHint(View root, CharSequence expectedHint) {
        if (root instanceof EditText) {
            EditText field = (EditText) root;
            CharSequence actualHint = field.getHint();
            if (actualHint != null && expectedHint.toString().contentEquals(actualHint)) {
                return field;
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                EditText found = findEditTextByHint(group.getChildAt(index), expectedHint);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void setInputText(Activity activity, int hintResource, String value) {
        EditText field = findEditTextByHint(
                activity.getWindow().getDecorView(), activity.getString(hintResource));
        assertTrue("Expected an input field with hint " + activity.getString(hintResource),
                field != null);
        field.setText(value);
        field.setSelection(field.length());
    }

    private GuardianPreferences prepareAtStep(int step, boolean configurePin) {
        assertTrue("Wizard test fixtures must explicitly select the Child role",
                preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        if (configurePin) {
            preferences.setParentPin(TEST_PIN);
        }
        assertTrue("Setup preparation state must be saved", preferences.markSetupPrepared(42));
        preferences.markSetupBootDetected();
        assertTrue("The setup must be active after a later boot signal",
                preferences.activateSetupAfterBoot(42));
        preferences.setSetupStep(step);
        return preferences;
    }

    private void launchWizardDirectly() {
        Intent launch = new Intent(context, FirstRunSetupActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(launch);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private boolean isExpectedDestroyedActivityScenarioFailure(IllegalStateException failure) {
        String message = failure.getMessage();
        return message != null && message.contains("Activity has been destroyed already");
    }

    private void resumeWizardExpectingRoleRedirect(
            ActivityScenario<FirstRunSetupActivity> scenario, int destinationTitle) {
        // Returning to the wizard triggers the role check in onResume. That
        // check starts the correct destination and calls finish() on the stale
        // Child wizard. ActivityScenario can therefore report that the old
        // Activity was already destroyed while processing this very transition.
        boolean wizardFinishedByRoleRedirect = false;
        try {
            scenario.moveToState(Lifecycle.State.RESUMED);
        } catch (IllegalStateException lifecycleFailure) {
            assertTrue("Unexpected ActivityScenario failure while resuming the wizard: "
                            + lifecycleFailure,
                    isExpectedDestroyedActivityScenarioFailure(lifecycleFailure));
            wizardFinishedByRoleRedirect = true;
        }

        // Espresso waits for the destination Activity to become visible even
        // when ActivityScenario observed the old Activity's destruction first.
        onView(withText(destinationTitle)).check(matches(isDisplayed()));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        if (!wizardFinishedByRoleRedirect) {
            try {
                // If the first transition returned before finish() completed,
                // a second lifecycle request must now observe DESTROYED.
                scenario.moveToState(Lifecycle.State.RESUMED);
            } catch (IllegalStateException lifecycleFailure) {
                assertTrue("Unexpected ActivityScenario failure after role redirect: "
                                + lifecycleFailure,
                        isExpectedDestroyedActivityScenarioFailure(lifecycleFailure));
                wizardFinishedByRoleRedirect = true;
            }
        }

        assertTrue("The stale Child wizard must finish when the installation role changes",
                wizardFinishedByRoleRedirect);
    }

    @Test
    public void directWizardLaunchInParentRoleRoutesToParentKeyBeforeSetupStateChanges() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));

        launchWizardDirectly();

        onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
        assertEquals(GuardianInstallRole.Role.PARENT, preferences.getInstallRole(false));
        assertFalse("Parent must not prepare the Child setup wizard", preferences.isSetupPrepared());
        assertFalse("Parent must not activate the Child setup wizard", preferences.isSetupActive());
        assertEquals("Only the Parent role marker may exist after this redirect", 1,
                context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().size());
    }

    @Test
    public void directWizardLaunchOnUnselectedInstallRoutesToRoleChooserWithoutSetupState() {
        launchWizardDirectly();

        onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
        assertEquals(GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));
        assertTrue("Direct unselected entry must not create any setup preferences",
                context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().isEmpty());
    }

    @Test
    public void wizardRechecksParentRoleWhenReturningFromSystemSettings() {
        prepareAtStep(0, false);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_welcome_title)).check(matches(isDisplayed()));
            scenario.moveToState(Lifecycle.State.STARTED);
            context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                    .edit().clear().commit();
            preferences = new GuardianPreferences(context);
            assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
            resumeWizardExpectingRoleRedirect(scenario, R.string.parent_key_status);
            onView(withText(R.string.parent_key_status)).check(matches(isDisplayed()));
            assertFalse(preferences.isSetupPrepared());
        }
    }

    @Test
    public void wizardRechecksUnselectedRoleWhenReturningFromSystemSettings() {
        prepareAtStep(0, false);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_welcome_title)).check(matches(isDisplayed()));
            scenario.moveToState(Lifecycle.State.STARTED);
            context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                    .edit().clear().commit();
            preferences = new GuardianPreferences(context);
            resumeWizardExpectingRoleRedirect(scenario, R.string.install_role_title);
            onView(withText(R.string.install_role_title)).check(matches(isDisplayed()));
            assertEquals(GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));
        }
    }

    @Test
    public void freshInstallAndLegacyInstallAreDistinguished() {
        assertTrue("A fresh install without a parent PIN needs setup",
                preferences.isFirstRunSetupPending());

        preferences.setParentPin(TEST_PIN);
        assertFalse("An existing install with a parent PIN must not be hijacked by first-run setup",
                preferences.isFirstRunSetupPending());

        preferences.markSetupPrepared(10);
        assertTrue("An explicitly prepared setup must remain pending",
                preferences.isFirstRunSetupPending());
    }

    @Test
    public void bootCounterRejectsSameAndBackwardsBootsAndAcceptsLaterBoot() {
        assertTrue(preferences.markSetupPrepared(100));
        assertFalse(preferences.activateSetupAfterBoot(100));
        assertFalse(preferences.activateSetupAfterBoot(99));
        assertFalse(preferences.activateSetupAfterBoot(-1));
        assertTrue(preferences.activateSetupAfterBoot(101));
        assertTrue("Repeated boot checks must not reset an active wizard",
                preferences.activateSetupAfterBoot(101));
        assertEquals(0, preferences.getSetupStep());
    }

    @Test
    public void bootReceiverIgnoresUnrelatedActionsAndRecordsOnlyPreparedSetup() {
        GuardianBootReceiver receiver = new GuardianBootReceiver();
        receiver.onReceive(context, new Intent("com.example.UNRELATED"));
        assertTrue(preferences.markSetupPrepared(-1));
        assertFalse("A boot broadcast sent before preparation must not be reused",
                preferences.activateSetupAfterBoot(-1));

        receiver.onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertTrue("A real later boot signal releases the prepared wizard",
                preferences.activateSetupAfterBoot(-1));
    }

    @Test
    public void completedSetupCannotBeReactivatedByStaleBootState() {
        preferences.setParentPin(TEST_PIN);
        assertTrue(preferences.markSetupPrepared(7));
        preferences.markSetupBootDetected();
        assertTrue(preferences.activateSetupAfterBoot(7));
        assertTrue(preferences.finishFirstRunSetup(
                Collections.<String>emptySet(),
                Collections.<String>emptySet(),
                false,
                60
        ));

        preferences.markSetupBootDetected();
        assertFalse(preferences.activateSetupAfterBoot(8));
        assertFalse(preferences.isFirstRunSetupPending());
        assertFalse(preferences.isSetupActive());
    }

    @Test
    public void cancelledSetupClearsBootTriggerAndDoesNotReopenOnNextLaunch() {
        preferences.setParentPin(TEST_PIN);
        assertTrue(preferences.markSetupPrepared(42));
        preferences.markSetupBootDetected();
        assertTrue(preferences.activateSetupAfterBoot(42));
        preferences.setSetupDraftApps(Collections.singleton("com.example.draft"));
        preferences.setSetupDraftWebsites("school.example");

        assertTrue(preferences.dismissFirstRunSetup());

        GuardianPreferences afterCancel = new GuardianPreferences(context);
        assertTrue(afterCancel.isSetupDismissed());
        assertFalse(afterCancel.isSetupPrepared());
        assertFalse(afterCancel.isSetupActive());
        assertFalse(afterCancel.isFirstRunSetupPending());
        assertTrue(afterCancel.getSetupDraftApps().isEmpty());
        assertEquals("", afterCancel.getSetupDraftWebsites());
        assertTrue("The parent PIN must be retained", afterCancel.verifyParentPin(TEST_PIN));

        assertTrue("A later explicit setup preparation can be started",
                afterCancel.markSetupPrepared(50));
        assertFalse(afterCancel.isSetupDismissed());
        assertTrue(afterCancel.isFirstRunSetupPending());
    }

    @Test
    public void interruptedPolicyActivationIsDurablyMarkedForRecovery() {
        assertTrue(preferences.beginChildModeActivation());

        GuardianPreferences afterProcessRestart = new GuardianPreferences(context);
        assertTrue(afterProcessRestart.isPolicyTransitionPending());
        assertTrue(afterProcessRestart.isPolicyRecoveryRequired());
        assertFalse(afterProcessRestart.isChildModeEnabled());
    }

    @Test
    public void policyActivationPublishesActiveStateAndClearsJournalAtomically() {
        assertTrue(preferences.beginChildModeActivation());
        assertTrue(preferences.completeChildModeActivation());

        GuardianPreferences afterProcessRestart = new GuardianPreferences(context);
        assertTrue(afterProcessRestart.isChildModeEnabled());
        assertFalse(afterProcessRestart.isPolicyTransitionPending());
        assertFalse(afterProcessRestart.isPolicyRecoveryRequired());
    }

    @Test
    public void interruptedPolicyRecoveryCanBeResumedAfterProcessRestart() {
        preferences.setChildModeEnabled(true);
        assertTrue(preferences.beginPolicyRecovery());

        GuardianPreferences afterProcessRestart = new GuardianPreferences(context);
        assertFalse(afterProcessRestart.isChildModeEnabled());
        assertTrue(afterProcessRestart.isPolicyTransitionPending());

        assertTrue(afterProcessRestart.beginPolicyRecovery());
        assertTrue(afterProcessRestart.finishPolicyRecovery(true));
        GuardianPreferences recovered = new GuardianPreferences(context);
        assertFalse(recovered.isChildModeEnabled());
        assertFalse(recovered.isPolicyTransitionPending());
        assertFalse(recovered.isPolicyRecoveryRequired());
    }

    @Test
    public void failedPolicyRecoveryLeavesVisibleRetryStateWithoutLoop() {
        preferences.setChildModeEnabled(true);
        assertTrue(preferences.beginPolicyRecovery());
        assertTrue(preferences.finishPolicyRecovery(false));

        GuardianPreferences afterProcessRestart = new GuardianPreferences(context);
        assertFalse(afterProcessRestart.isChildModeEnabled());
        assertFalse(afterProcessRestart.isPolicyTransitionPending());
        assertTrue(afterProcessRestart.isPolicyRecoveryRequired());
    }

    @Test
    public void setupStepRejectsOutOfRangeValues() {
        preferences.setSetupStep(0);
        preferences.setSetupStep(6);
        assertEquals(6, preferences.getSetupStep());

        try {
            preferences.setSetupStep(-1);
            throw new AssertionError("Negative setup step was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            preferences.setSetupStep(7);
            throw new AssertionError("Setup step after Review was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test
    public void draftAppCollectionsAreCopiedTrimmedAndNullSafe() {
        preferences.setSetupDraftApps(Arrays.asList(" com.example.safe ", "", null, "com.example.other"));
        Set<String> draft = preferences.getSetupDraftApps();
        assertTrue(draft.contains("com.example.safe"));
        assertTrue(draft.contains("com.example.other"));
        assertEquals(2, draft.size());

        draft.clear();
        assertEquals("Mutating a returned set must not mutate private preferences",
                2, preferences.getSetupDraftApps().size());

        preferences.setSetupDraftApps(null);
        assertTrue(preferences.getSetupDraftApps().isEmpty());
        preferences.setSetupDraftWebsites(null);
        assertEquals("", preferences.getSetupDraftWebsites());
    }

    @Test
    public void dailyTimeDraftAcceptsOnlyTheSupportedInclusiveRange() {
        preferences.setSetupDraftDailyLimitMinutes(1);
        assertEquals(1, preferences.getSetupDraftDailyLimitMinutes());
        preferences.setSetupDraftDailyLimitMinutes(1440);
        assertEquals(1440, preferences.getSetupDraftDailyLimitMinutes());

        try {
            preferences.setSetupDraftDailyLimitMinutes(0);
            throw new AssertionError("Zero minutes was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            preferences.setSetupDraftDailyLimitMinutes(1441);
            throw new AssertionError("More than one day was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test
    public void parentPinIsSaltedAndNeverStoredAsPlainText() {
        preferences.setParentPin(TEST_PIN);
        assertTrue(preferences.isParentPinConfigured());
        assertTrue(preferences.verifyParentPin(TEST_PIN));
        assertFalse(preferences.verifyParentPin("000000"));

        String stored = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE).getAll().toString();
        assertFalse("The parent PIN must not be persisted as plain text",
                stored.contains(TEST_PIN));
        assertTrue("The salt is persisted", stored.contains("parent_pin_salt"));
        assertTrue("The hash is persisted", stored.contains("parent_pin_hash"));
    }

    @Test
    public void corruptedPinSaltOrHashFailsClosedWithoutCrashing() {
        preferences.setParentPin(TEST_PIN);
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("parent_pin_salt", "%%%").commit();
        assertFalse("Malformed base64 salt must reject the PIN",
                preferences.verifyParentPin(TEST_PIN));

        preferences.setParentPin(TEST_PIN);
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putInt("parent_pin_salt", 123).commit();
        assertFalse("Wrong-typed salt must reject the PIN",
                preferences.verifyParentPin(TEST_PIN));

        preferences.setParentPin(TEST_PIN);
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("parent_pin_hash", "AA==").commit();
        assertFalse("A truncated hash must reject the PIN",
                preferences.verifyParentPin(TEST_PIN));
    }

    @Test
    public void corruptedPinLockoutAndFailureCounterFailClosedWithoutCrashing() {
        preferences.setParentPin(TEST_PIN);
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("pin_lockout_until", "not-a-number").commit();

        assertFalse("A damaged lockout marker must not permit PIN entry",
                preferences.verifyParentPin(TEST_PIN));
        assertTrue("A damaged lockout marker must create a short fail-closed lockout",
                preferences.getPinLockoutRemainingMillis() > 0L);

        preferences.setParentPin(TEST_PIN);
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("pin_failures", "not-an-integer").commit();

        assertFalse("A wrong PIN with a damaged failure counter must be rejected",
                preferences.verifyParentPin("000000"));
        assertTrue("A damaged failure counter must trigger the retry lockout",
                preferences.getPinLockoutRemainingMillis() > 0L);
    }

    @Test
    public void failedFinishDoesNotPartiallyReplaceExistingParentSettings() {
        preferences.setParentPin(TEST_PIN);
        preferences.setApprovedAppPackages(Collections.singleton("com.example.old"));
        preferences.setAllowedDomains(Collections.singleton("old.school.example"));
        preferences.setDailyTimeLimitEnabled(true);
        preferences.setDailyLimitMinutes(75);
        preferences.setSetupDraftWebsites("valid.school.example\nhttps://bad.example");

        assertFalse(preferences.finishFirstRunSetup(
                Collections.singleton("com.example.new"),
                Arrays.asList("new.school.example", "https://bad.example"),
                true,
                30
        ));

        assertEquals(Collections.singleton("com.example.old"), preferences.getApprovedAppPackages());
        assertEquals(Collections.singleton("old.school.example"), preferences.getAllowedDomains());
        assertTrue(preferences.isDailyTimeLimitEnabled());
        assertEquals(75, preferences.getDailyLimitMinutes());
        assertFalse(preferences.isSetupCompleted());
        assertEquals("valid.school.example\nhttps://bad.example", preferences.getSetupDraftWebsites());
    }

    @Test
    public void successfulFinishNormalizesDataClearsDraftsAndIsIdempotent() {
        preferences.setParentPin(TEST_PIN);
        preferences.setSetupDraftApps(Collections.singleton("com.example.draft"));
        preferences.setSetupDraftWebsites("School.Example.Org.");
        preferences.setSetupDraftDailyLimitEnabled(true);
        preferences.setSetupDraftDailyLimitMinutes(1440);

        assertTrue(preferences.finishFirstRunSetup(
                Arrays.asList(" com.example.safe ", "", null, "com.example.safe"),
                Arrays.asList("School.Example.Org.", "www.example.org"),
                true,
                1440
        ));

        assertEquals(new HashSet<>(Arrays.asList("com.example.safe")), preferences.getApprovedAppPackages());
        assertEquals(new HashSet<>(Arrays.asList("school.example.org", "www.example.org")),
                preferences.getAllowedDomains());
        assertTrue(preferences.isDailyTimeLimitEnabled());
        assertEquals(1440, preferences.getDailyLimitMinutes());
        assertTrue(preferences.isSetupCompleted());
        assertFalse(preferences.isSetupActive());
        assertEquals(0, preferences.getSetupStep());
        assertTrue(preferences.getSetupDraftApps().isEmpty());
        assertEquals("", preferences.getSetupDraftWebsites());
        assertFalse(preferences.isSetupDraftDailyLimitEnabled());

        // A duplicate click or stale callback must not replace the completed choices.
        assertTrue(preferences.finishFirstRunSetup(
                Collections.<String>emptySet(),
                Collections.singleton("invalid/domain"),
                false,
                60
        ));
        assertEquals(new HashSet<>(Arrays.asList("com.example.safe")), preferences.getApprovedAppPackages());
        assertEquals(new HashSet<>(Arrays.asList("school.example.org", "www.example.org")),
                preferences.getAllowedDomains());
        assertTrue(preferences.isDailyTimeLimitEnabled());
        assertEquals(1440, preferences.getDailyLimitMinutes());
    }

    @Test
    public void invalidPinAndMismatchStayOnPinStepWithoutSaving() {
        prepareAtStep(STEP_PIN, false);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withHint(R.string.setup_pin_new))
                    .perform(typeText("12345"), closeSoftKeyboard());
            onView(withText(R.string.setup_next)).perform(click());
            onView(withHint(R.string.setup_pin_new))
                    .check(matches(withErrorText(context.getString(R.string.pin_must_be_six_digits))));

            onView(withHint(R.string.setup_pin_new))
                    .perform(replaceText(TEST_PIN), closeSoftKeyboard());
            onView(withHint(R.string.setup_pin_confirm))
                    .perform(replaceText("135790"), closeSoftKeyboard());
            onView(withText(R.string.setup_next)).perform(click());
            onView(withHint(R.string.setup_pin_confirm))
                    .check(matches(withErrorText(context.getString(R.string.pin_entries_do_not_match))));
        }

        assertFalse("An invalid or mismatched PIN must not be saved",
                preferences.isParentPinConfigured());
        assertEquals(STEP_PIN, preferences.getSetupStep());
    }

    @Test
    public void invalidWebsiteAddressIsRejectedInlineWithoutAdvancing() {
        prepareAtStep(STEP_WEBSITES, true);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withHint(R.string.setup_websites_hint))
                    .perform(replaceText("https://school.example.org"), closeSoftKeyboard());
            onView(withText(R.string.setup_next)).perform(click());
            onView(withHint(R.string.setup_websites_hint))
                    .check(matches(withErrorText(context.getString(
                            R.string.setup_invalid_website, "https://school.example.org"))));
        }

        assertEquals("Invalid website values must not advance the wizard",
                STEP_WEBSITES, preferences.getSetupStep());
        assertFalse("An invalid host must not appear in the approved list",
                preferences.getAllowedDomains().contains("school.example.org"));
    }

    @Test
    public void invalidDailyMinutesAreRejectedBeforeTheUsagePermissionPrompt() throws Exception {
        setUsageAccess("deny");
        prepareAtStep(STEP_DAILY_TIME, true);
        preferences.setSetupDraftDailyLimitEnabled(true);
        preferences.setSetupDraftDailyLimitMinutes(60);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            assertAccessibilityErrorsAbsent(scenario);
            scenario.onActivity(activity ->
                    setInputText(activity, R.string.setup_daily_minutes_hint, "1441"));
            assertAccessibilityErrorsAbsent(scenario);
            onView(withText(R.string.setup_next)).perform(click());
            onView(withHint(R.string.setup_daily_minutes_hint))
                    .check(matches(withErrorText(context.getString(R.string.daily_limit_range))));
        }

        assertEquals(STEP_DAILY_TIME, preferences.getSetupStep());
        assertFalse(preferences.isSetupCompleted());
    }

    @Test
    public void decliningUsageAccessKeepsDailyTimerOffAndAllowsSafeCompletion() throws Exception {
        setUsageAccess("deny");
        assertFalse(new GuardianUsageStatsReader(context).hasUsageAccess());
        prepareAtStep(STEP_DAILY_TIME, true);
        preferences.setSetupDraftDailyLimitEnabled(true);
        preferences.setSetupDraftDailyLimitMinutes(30);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_next)).perform(click());
            onView(withText(R.string.setup_usage_access_declined)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_leave_limit_off)).perform(click());
            onView(withText(R.string.setup_review_title)).check(matches(isDisplayed()));
            assertFalse(preferences.isSetupDraftDailyLimitEnabled());
            onView(withText(R.string.setup_finish)).perform(click());
            onView(withText(R.string.setup_finish_title)).check(matches(isDisplayed()));
        }

        assertTrue(preferences.isSetupCompleted());
        assertFalse("Declining Usage Access must leave the app-time limit disabled",
                preferences.isDailyTimeLimitEnabled());
    }

    @Test
    public void dailyLimitCanOnlyFinishWhenUsageAccessIsActuallyAllowed() throws Exception {
        setUsageAccess("allow");
        assertTrue("The emulator AppOps grant must be visible to the app",
                new GuardianUsageStatsReader(context).hasUsageAccess());
        prepareAtStep(STEP_DAILY_TIME, true);
        preferences.setSetupDraftDailyLimitEnabled(true);
        preferences.setSetupDraftDailyLimitMinutes(35);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_next)).perform(click());
            onView(withText(R.string.setup_review_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_review_usage_on)).check(matches(isDisplayed()));
            onView(withText(context.getString(R.string.setup_review_daily_on, 35)))
                    .check(matches(isDisplayed()));
            onView(withText(R.string.setup_finish)).perform(click());
            onView(withText(R.string.setup_finish_title)).check(matches(isDisplayed()));
        }

        assertTrue(preferences.isSetupCompleted());
        assertTrue(preferences.isDailyTimeLimitEnabled());
        assertEquals(35, preferences.getDailyLimitMinutes());
    }

    @Test
    public void activityRecreationRestoresCurrentStepAndWebsiteDraft() {
        prepareAtStep(STEP_WEBSITES, true);
        preferences.setSetupDraftWebsites("school.example.org");
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_websites_title)).check(matches(isDisplayed()));
            onView(withHint(R.string.setup_websites_hint))
                    .check(matches(withText("school.example.org")));
            scenario.recreate();
            onView(withText(R.string.setup_websites_title)).check(matches(isDisplayed()));
            onView(withHint(R.string.setup_websites_hint))
                    .check(matches(withText("school.example.org")));
            assertEquals("Recreated wizard must remain Child", GuardianInstallRole.Role.CHILD,
                    preferences.getInstallRole(false));
        }

        assertEquals(STEP_WEBSITES, preferences.getSetupStep());
    }

    @Test
    public void landscapeRotationKeepsWizardUsable() {
        prepareAtStep(STEP_WEBSITES, true);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            scenario.onActivity(activity ->
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            SystemClock.sleep(500L);
            onView(withText(R.string.setup_websites_title)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_next)).check(matches(isDisplayed()));
            assertAccessibilityErrorsAbsent(scenario);
            scenario.onActivity(activity ->
                    setInputText(activity, R.string.setup_websites_hint, "school.example.org"));
            assertAccessibilityErrorsAbsent(scenario);
            onView(withText(R.string.setup_next)).perform(click());
            onView(withText(R.string.setup_time_title)).check(matches(isDisplayed()));
            scenario.onActivity(activity ->
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        }
        assertEquals("Moving between pages in landscape must still persist progress",
                STEP_DAILY_TIME, preferences.getSetupStep());
    }

    @Test
    public void reviewCannotCommitDailyLimitIfUsageAccessWasRemoved() throws Exception {
        setUsageAccess("deny");
        prepareAtStep(STEP_REVIEW, true);
        preferences.setSetupDraftDailyLimitEnabled(true);
        preferences.setSetupDraftDailyLimitMinutes(45);
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<FirstRunSetupActivity> scenario =
                     ActivityScenario.launch(FirstRunSetupActivity.class)) {
            onView(withText(R.string.setup_finish)).perform(click());
            onView(withText(R.string.setup_finish_needs_usage)).check(matches(isDisplayed()));
            onView(withText(R.string.setup_leave_limit_off)).perform(click());
            onView(withText(R.string.setup_review_title)).check(matches(isDisplayed()));
            assertFalse(preferences.isSetupDraftDailyLimitEnabled());
        }

        assertFalse("A stale review choice must not activate the timer without Usage Access",
                preferences.isDailyTimeLimitEnabled());
        assertFalse(preferences.isSetupCompleted());
    }
}
