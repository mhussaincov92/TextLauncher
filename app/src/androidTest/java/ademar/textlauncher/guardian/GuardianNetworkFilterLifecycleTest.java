package ademar.textlauncher.guardian;

import ademar.textlauncher.Activity;
import ademar.textlauncher.R;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.accessibility.AccessibilityChecks;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

@RunWith(AndroidJUnit4.class)
public final class GuardianNetworkFilterLifecycleTest {
    private static final String TEST_PARENT_PIN = "246810";
    private Context context;

    @Before
    public void prepareParentAndClearFilterState() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().clear().commit();
        new GuardianPreferences(context).setParentPin(TEST_PARENT_PIN);
    }

    @After
    public void stopAnyTestVpn() {
        if (context != null) {
            context.stopService(new Intent(context, GuardianNetworkFilterService.class));
            SystemClock.sleep(250L);
        }
    }

    @Test
    public void parentCanGrantVpnConsentStartEmptyInterfaceAndStopIt() throws Exception {
        boolean consentDialogExpected = VpnService.prepare(context) != null;
        AccessibilityChecks.enable().setRunChecksFromRootView(true);

        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.network_filter_start))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                    .perform(click());
            onView(withText(R.string.network_filter_explanation)).check(matches(isDisplayed()));
            onView(withText(R.string.network_filter_continue)).perform(click());

            if (consentDialogExpected) {
                UiDevice device = UiDevice.getInstance(
                        InstrumentationRegistry.getInstrumentation());
                UiObject2 allowButton = device.wait(
                        Until.findObject(By.res("android:id/button1")), 10_000L);
                assertNotNull("Android VPN consent must present its positive action", allowButton);
                allowButton.click();
            }

            waitForState(GuardianNetworkFilterService.STATE_ACTIVE, 15_000L);
            assertNonAllowlistedTestProcessUsesSystemNetwork();

            onView(withText(R.string.network_filter_stop))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                    .perform(click());
            onView(withText(R.string.network_filter_stop_confirm))
                    .check(matches(isDisplayed()))
                    .perform(click());

            waitForState(GuardianNetworkFilterService.STATE_OFF, 10_000L);
        }
    }

    private void assertNonAllowlistedTestProcessUsesSystemNetwork() {
        // Instrumentation runs under its own package. Only the Little Guardian
        // target package is allow-listed by the Stage 0 VPN service.
        Context instrumentationContext =
                InstrumentationRegistry.getInstrumentation().getContext();
        assertFalse("The test package must be separate from Little Guardian",
                context.getPackageName().equals(instrumentationContext.getPackageName()));

        ConnectivityManager manager = (ConnectivityManager)
                instrumentationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        assertNotNull("Android must expose ConnectivityManager for the routing check", manager);

        long deadline = SystemClock.elapsedRealtime() + 5_000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            Network active = manager.getActiveNetwork();
            if (active != null) {
                NetworkCapabilities capabilities = manager.getNetworkCapabilities(active);
                if (capabilities != null) {
                    assertFalse("The non-allowlisted instrumentation package must use the system network",
                            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN));
                    return;
                }
            }
            SystemClock.sleep(100L);
        }
        throw new AssertionError("Could not verify that the instrumentation package bypasses the test VPN.");
    }

    private void waitForState(String expected, long timeoutMillis) {
        long deadline = SystemClock.elapsedRealtime() + timeoutMillis;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (expected.equals(GuardianNetworkFilterService.getState(context))) {
                return;
            }
            SystemClock.sleep(100L);
        }
        assertEquals("The network-filter service did not reach state " + expected,
                expected, GuardianNetworkFilterService.getState(context));
    }
}
