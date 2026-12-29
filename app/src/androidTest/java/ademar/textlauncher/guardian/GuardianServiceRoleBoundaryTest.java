package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.espresso.Espresso;
import androidx.test.espresso.assertion.ViewAssertions;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GuardianServiceRoleBoundaryTest {
    private Context context;
    private GuardianPreferences preferences;

    @Before
    public void prepareParentRoleAndStopOldServices() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.stopService(new Intent(context, GuardianUsageMonitorService.class));
        context.stopService(new Intent(context, GuardianNetworkFilterService.class));
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        assertTrue("A clean test installation must accept the Parent role",
                preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        waitForServiceStopped(GuardianUsageMonitorService.class);
        waitForServiceStopped(GuardianNetworkFilterService.class);
    }

    @After
    public void stopTestServicesAndRestoreHomeComponent() {
        context.stopService(new Intent(context, GuardianUsageMonitorService.class));
        context.stopService(new Intent(context, GuardianNetworkFilterService.class));
        GuardianInstallRoleNavigation.setChildHomeEntryEnabled(context, true);
    }

    @Test
    public void parentRoleCannotStartUsageMonitorThroughEitherEntryPoint() {
        // Exercise the component directly, bypassing its public start helper.
        context.startService(new Intent(context, GuardianUsageMonitorService.class));
        waitForServiceStopped(GuardianUsageMonitorService.class);

        // The normal helper must also refuse to start the Child-only service.
        GuardianUsageMonitorService.start(context);
        waitForServiceStopped(GuardianUsageMonitorService.class);

        assertFalse("Parent role must not leave the usage monitor resident",
                isServiceRunning(GuardianUsageMonitorService.class));
        assertFalse("Parent role must not publish the Child time-control notification",
                hasNotification(4107));
    }

    @Test
    public void parentRoleRejectsDirectVpnStartButStillAllowsStop() {
        assertEquals(GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));

        // The public wrapper should refuse before changing state or starting the service.
        GuardianNetworkFilterService.requestStart(context);
        assertEquals("Parent mode must not advertise VPN startup",
                GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));
        assertFalse(isServiceRunning(GuardianNetworkFilterService.class));

        // An explicit component Intent must not bypass the service's own role check.
        Intent directStart = new Intent(context, GuardianNetworkFilterService.class)
                .setAction(GuardianNetworkFilterService.ACTION_START);
        context.startService(directStart);
        waitForServiceStopped(GuardianNetworkFilterService.class);
        assertEquals("A direct Parent-mode VPN start must leave the service off",
                GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));

        // The Stop action is deliberately allowed in every role so a stale tunnel
        // can always be torn down even if installation state is damaged.
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().putString("state", GuardianNetworkFilterService.STATE_ACTIVE)
                .putLong("state_changed_at", System.currentTimeMillis()).commit();
        Intent stop = new Intent(context, GuardianNetworkFilterService.class)
                .setAction(GuardianNetworkFilterService.ACTION_STOP);
        context.startService(stop);
        waitForVpnState(GuardianNetworkFilterService.STATE_OFF);
    }

    @Test
    public void directLearningSitesLaunchInParentRoleRoutesToParentKey() {
        Intent launch = new Intent(context, LearningSitesActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(launch);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        Espresso.onView(withText(R.string.parent_key_status))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));
        assertEquals("The browser entry must not switch installation role",
                GuardianInstallRole.Role.PARENT, preferences.getInstallRole(false));
        java.util.Map<String, ?> savedPreferences = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE).getAll();
        assertEquals("Parent browser entry must not create Child setup preferences",
                1, savedPreferences.size());
        assertTrue(savedPreferences.containsKey("installation_role"));
    }

    @Test
    public void directLearningSitesLaunchOnUnselectedInstallShowsRoleChooser() {
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        assertEquals(GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));

        Intent launch = new Intent(context, LearningSitesActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(launch);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        Espresso.onView(withText(R.string.install_role_title))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));
        assertEquals("Direct browser entry must not select a role",
                GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));
        assertTrue("The empty installation must remain free of Child preferences",
                context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                        .getAll().isEmpty());
    }

    @Test
    public void unselectedRoleCannotStartChildServices() {
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        assertEquals(GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));

        context.startService(new Intent(context, GuardianUsageMonitorService.class));
        waitForServiceStopped(GuardianUsageMonitorService.class);
        GuardianUsageMonitorService.start(context);
        waitForServiceStopped(GuardianUsageMonitorService.class);

        GuardianNetworkFilterService.requestStart(context);
        assertEquals(GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));
        context.startService(new Intent(context, GuardianNetworkFilterService.class)
                .setAction(GuardianNetworkFilterService.ACTION_START));
        waitForServiceStopped(GuardianNetworkFilterService.class);

        assertFalse(isServiceRunning(GuardianUsageMonitorService.class));
        assertFalse(isServiceRunning(GuardianNetworkFilterService.class));
        assertEquals(GuardianNetworkFilterService.STATE_OFF,
                GuardianNetworkFilterService.getState(context));
        assertFalse(hasNotification(4107));
    }

    private void waitForVpnState(String expected) {
        long deadline = SystemClock.elapsedRealtime() + 5_000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (expected.equals(GuardianNetworkFilterService.getState(context))) {
                return;
            }
            SystemClock.sleep(100L);
        }
        assertEquals(expected, GuardianNetworkFilterService.getState(context));
    }

    private void waitForServiceStopped(Class<?> serviceClass) {
        // Allow Android to deliver the start request before observing the service list.
        SystemClock.sleep(350L);
        long deadline = SystemClock.elapsedRealtime() + 5_000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!isServiceRunning(serviceClass)) {
                return;
            }
            SystemClock.sleep(100L);
        }
        assertFalse("Service should stop for Parent/unselected role: "
                + serviceClass.getSimpleName(), isServiceRunning(serviceClass));
    }

    @SuppressWarnings("deprecation")
    private boolean isServiceRunning(Class<?> serviceClass) {
        ActivityManager manager =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        assertNotNull("ActivityManager must be available", manager);
        ComponentName expected = new ComponentName(context, serviceClass);
        for (ActivityManager.RunningServiceInfo running
                : manager.getRunningServices(Integer.MAX_VALUE)) {
            if (expected.equals(running.service)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasNotification(int notificationId) {
        android.app.NotificationManager manager =
                (android.app.NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        assertNotNull("NotificationManager must be available", manager);
        for (android.service.notification.StatusBarNotification notification
                : manager.getActiveNotifications()) {
            if (notification.getId() == notificationId) {
                return true;
            }
        }
        return false;
    }
}
