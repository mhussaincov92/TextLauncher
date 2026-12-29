package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.Set;

/**
 * Visible foreground service that checks the parent's daily allowance and
 * asks Device Owner to suspend the approved apps when the allowance is used.
 */
public final class GuardianUsageMonitorService extends Service {
    private static final String CHANNEL_ID = "little_guardian_time_control";
    private static final int NOTIFICATION_ID = 4107;
    private static final long CHECK_INTERVAL_MILLIS = 15_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private GuardianPreferences preferences;
    private GuardianUsageStatsReader usageReader;
    private GuardianDevicePolicy devicePolicy;
    private Boolean lastSuspensionState;

    private final Runnable monitor = new Runnable() {
        @Override
        public void run() {
            checkUsageAndApplyPolicy();
        }
    };

    public static void start(Context context) {
        Context appContext = context.getApplicationContext();
        GuardianPreferences rolePreferences = new GuardianPreferences(appContext);
        GuardianInstallRole.Role role = rolePreferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(appContext));
        if (role != GuardianInstallRole.Role.CHILD) {
            return;
        }
        Intent intent = new Intent(appContext, GuardianUsageMonitorService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.startForegroundService(intent);
        } else {
            appContext.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.getApplicationContext().stopService(
                new Intent(context.getApplicationContext(), GuardianUsageMonitorService.class)
        );
    }

    @Override
    public void onCreate() {
        super.onCreate();
        preferences = new GuardianPreferences(this);
        if (!isChildInstallation()) {
            // Parent and unselected installs must not initialise child-only helpers.
            return;
        }
        usageReader = new GuardianUsageStatsReader(this);
        devicePolicy = new GuardianDevicePolicy(this);
        createNotificationChannel();
    }

    private boolean isChildInstallation() {
        return preferences != null
                && preferences.getInstallRole(
                        GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this))
                == GuardianInstallRole.Role.CHILD;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Android can recreate a sticky service with a null start intent. Recheck
        // the role before foreground work or policy operations run.
        if (!isChildInstallation() || usageReader == null || devicePolicy == null) {
            handler.removeCallbacks(monitor);
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.monitor_notification_starting)));
        handler.removeCallbacks(monitor);
        handler.post(monitor);
        return START_STICKY;
    }

    private void checkUsageAndApplyPolicy() {
        if (!isChildInstallation()) {
            handler.removeCallbacks(monitor);
            stopForeground(true);
            stopSelf();
            return;
        }
        if (!preferences.isChildModeEnabled() || !devicePolicy.isDeviceOwner()) {
            devicePolicy.setApprovedAppsSuspended(preferences.getApprovedAppPackages(), false);
            stopForeground(true);
            stopSelf();
            return;
        }

        if (!preferences.isDailyTimeLimitEnabled()) {
            // No daily app timer is active, so there is no reason to keep a
            // foreground service and periodic usage checks resident.
            devicePolicy.setApprovedAppsSuspended(preferences.getApprovedAppPackages(), false);
            stopForeground(true);
            stopSelf();
            return;
        }

        boolean shouldSuspend = false;
        String message;
        if (!usageReader.hasUsageAccess()) {
            shouldSuspend = true;
            message = getString(R.string.monitor_notification_usage_access_missing);
        } else {
            long remaining = GuardianTimeBudget.getRemainingMillis(preferences, usageReader);
            if (remaining < 0L) {
                shouldSuspend = true;
                message = getString(R.string.monitor_notification_usage_access_missing);
            } else if (remaining == 0L) {
                shouldSuspend = true;
                message = getString(R.string.monitor_notification_limit_reached);
            } else {
                long minutes = remaining / 60_000L;
                message = getString(R.string.monitor_notification_minutes_left, minutes);
            }
        }

        if (lastSuspensionState == null || lastSuspensionState != shouldSuspend) {
            Set<String> approved = preferences.getApprovedAppPackages();
            String[] failures = devicePolicy.setApprovedAppsSuspended(approved, shouldSuspend);
            lastSuspensionState = failures.length == 0 ? shouldSuspend : null;
            if (failures.length > 0) {
                message = getString(R.string.monitor_notification_some_apps_not_paused, failures.length);
            }
        }

        updateNotification(message);
        handler.removeCallbacks(monitor);
        handler.postDelayed(monitor, CHECK_INTERVAL_MILLIS);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.monitor_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription(getString(R.string.monitor_notification_channel_description));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String message) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return new Notification.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(getString(R.string.monitor_notification_title))
                    .setContentText(message)
                    .setCategory(Notification.CATEGORY_SERVICE)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .build();
        }
        return new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(getString(R.string.monitor_notification_title))
                .setContentText(message)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String message) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(message));
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(monitor);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
