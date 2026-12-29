package ademar.textlauncher.guardian;

import ademar.textlauncher.Activity;
import ademar.textlauncher.R;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationManager;
import android.service.notification.StatusBarNotification;
import android.content.ServiceConnection;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GuardianNetworkFilterLifecycleTest {
    private static final String TEST_PARENT_PIN = "246810";
    private static final String VPN_PROBE_PACKAGE = "com.localguardian.vpnprobe";
    private static final int PROBE_MESSAGE_QUERY_NETWORK = 1;
    private static final int PROBE_MESSAGE_NETWORK_RESULT = 2;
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
            assertSeparateProbePackageUsesSystemNetwork();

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

    private void assertSeparateProbePackageUsesSystemNetwork() throws Exception {
        // A different Context object or package label does not prove that the
        // calling process has a different Android UID. Query a separately
        // installed APK and verify the UID returned by its own process.
        // Bind with the target application context. The debug APK manifest grants
        // this package visibility only to debug builds; production/release builds
        // do not need to know about the test helper.
        Intent probeIntent = new Intent().setComponent(new ComponentName(
                VPN_PROBE_PACKAGE, VPN_PROBE_PACKAGE + ".NetworkProbeService"));

        CountDownLatch resultReady = new CountDownLatch(1);
        AtomicReference<Bundle> result = new AtomicReference<>();
        AtomicReference<Throwable> probeError = new AtomicReference<>();

        Messenger replyMessenger = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override
            public void handleMessage(Message response) {
                if (response.what == PROBE_MESSAGE_NETWORK_RESULT) {
                    result.set(response.getData());
                    resultReady.countDown();
                }
            }
        });

        ServiceConnection connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder serviceBinder) {
                try {
                    Messenger service = new Messenger(serviceBinder);
                    Message request = Message.obtain(null, PROBE_MESSAGE_QUERY_NETWORK);
                    request.replyTo = replyMessenger;
                    service.send(request);
                } catch (RuntimeException | RemoteException exception) {
                    probeError.set(exception);
                    resultReady.countDown();
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                probeError.set(new IllegalStateException(
                        "The separate VPN probe service disconnected."));
                resultReady.countDown();
            }
        };

        boolean bound = context.bindService(
                probeIntent, connection, Context.BIND_AUTO_CREATE);
        assertTrue("The separate VPN probe APK must be installed and its service bindable", bound);
        try {
            assertTrue("The separate VPN probe did not return its network state",
                    resultReady.await(10, TimeUnit.SECONDS));
            if (probeError.get() != null) {
                throw new AssertionError(
                        "The separate VPN probe could not report network state.", probeError.get());
            }

            Bundle probe = result.get();
            assertNotNull("The separate VPN probe must return a result", probe);
            int probeUid = probe.getInt("uid", -1);
            assertTrue("The probe must report its real Android application UID", probeUid >= 0);
            assertNotEquals("The probe must run under a UID separate from Little Guardian",
                    context.getApplicationInfo().uid, probeUid);
            assertTrue("The non-allow-listed probe must have an active network",
                    probe.getBoolean("has_active_network"));
            assertTrue("The non-allow-listed probe must retain an internet-capable system network",
                    probe.getBoolean("has_internet"));
            assertTrue("The non-allow-listed probe must use a normal system transport",
                    probe.getBoolean("has_system_transport"));
            assertFalse("The non-allow-listed probe must bypass Little Guardian's VPN",
                    probe.getBoolean("has_vpn_transport"));
        } finally {
            context.unbindService(connection);
        }
    }

    @Test
    public void staleActiveVpnStateIsClearedWhenTheServiceIsNotRunning() {
        context.stopService(new Intent(context, GuardianNetworkFilterService.class));
        context.getSharedPreferences(
                "little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit()
                .putString("state", GuardianNetworkFilterService.STATE_ACTIVE)
                .putLong("state_changed_at", System.currentTimeMillis())
                .commit();

        assertEquals(GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.reconcileSavedState(context));
    }

    @Test
    public void parentControlsDoNotAnnounceADeadVpnAsActive() {
        context.stopService(new Intent(context, GuardianNetworkFilterService.class));
        context.getSharedPreferences(
                "little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit()
                .putString("state", GuardianNetworkFilterService.STATE_ACTIVE)
                .putLong("state_changed_at", System.currentTimeMillis())
                .commit();

        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.network_filter_status_off))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
        }
    }

    private void startVpnFromParentControls() throws Exception {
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
        }
    }

    @Test
    public void notificationStopActionClosesTheVpnAndRemovesItsNotification() throws Exception {
        startVpnFromParentControls();

        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        assertNotNull("Android must expose NotificationManager", manager);

        Notification.Action stopAction = null;
        for (StatusBarNotification active : manager.getActiveNotifications()) {
            Notification notification = active.getNotification();
            if (notification == null || notification.actions == null) {
                continue;
            }
            for (Notification.Action action : notification.actions) {
                if (action.title != null
                        && getNotificationStopLabel().contentEquals(action.title)) {
                    stopAction = action;
                    break;
                }
            }
            if (stopAction != null) {
                break;
            }
        }

        assertNotNull("The active VPN notification must expose a labelled Stop action", stopAction);
        stopAction.actionIntent.send();
        waitForState(GuardianNetworkFilterService.STATE_OFF, 10_000L);

        long deadline = SystemClock.elapsedRealtime() + 5_000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            boolean notificationStillVisible = false;
            for (StatusBarNotification active : manager.getActiveNotifications()) {
                if (active.getId() == 5108) {
                    notificationStillVisible = true;
                    break;
                }
            }
            if (!notificationStillVisible) {
                return;
            }
            SystemClock.sleep(100L);
        }
        assertFalse("Stopping from the notification must remove the ongoing VPN notice",
                hasVpnNotification(manager));
    }

    private String getNotificationStopLabel() {
        return context.getString(R.string.network_filter_stop);
    }

    private boolean hasVpnNotification(NotificationManager manager) {
        for (StatusBarNotification active : manager.getActiveNotifications()) {
            if (active.getId() == 5108) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void forceStoppingGuardianRemovesItsVpnAndKeepsOtherAppsOnSystemNetwork() throws Exception {
        startVpnFromParentControls();
        assertSeparateProbePackageUsesSystemNetwork();

        UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        device.executeShellCommand("am force-stop " + context.getPackageName());

        // Re-launch through the normal Activity path. Its parent-screen status
        // reconciliation runs in the actual Little Guardian process/UID.
        AccessibilityChecks.enable().setRunChecksFromRootView(true);
        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            onView(withId(R.id.open_parent_controls)).perform(click());
            onView(withHint(R.string.parent_pin)).perform(typeText(TEST_PARENT_PIN));
            onView(withText(R.string.unlock)).perform(click());

            onView(withText(R.string.network_filter_status_off))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()));
        }

        assertEquals("The app must not retain a stale ACTIVE status after force-stop",
                GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));
        assertSeparateProbePackageUsesSystemNetwork();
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
