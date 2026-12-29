package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.io.IOException;

/**
 * Empty, no-route VPN lifecycle prototype.
 *
 * It creates a TUN interface only after an explicit parent action and Android
 * consent. The Stage 0 allow-list contains only Little Guardian itself, so
 * other installed apps continue using Android system networking. The service
 * installs no routes, DNS servers or packet worker and does not inspect packets.
 */
public final class GuardianNetworkFilterService extends VpnService {
    public static final String STATE_OFF = "off";
    public static final String STATE_STARTING = "starting";
    public static final String STATE_ACTIVE = "active";
    public static final String STATE_STOPPING = "stopping";
    public static final String STATE_ERROR = "error";

    public static final String ACTION_STATUS_CHANGED =
            "com.localguardian.littleguardian.action.NETWORK_FILTER_STATUS_CHANGED";
    private static final String ACTION_START =
            "com.localguardian.littleguardian.action.START_EMPTY_NETWORK_TEST";
    private static final String ACTION_STOP =
            "com.localguardian.littleguardian.action.STOP_EMPTY_NETWORK_TEST";

    private static final String STATE_PREFERENCES = "little_guardian_network_filter_state";
    private static final String KEY_STATE = "state";
    private static final String CHANNEL_ID = "little_guardian_network_test";
    private static final int NOTIFICATION_ID = 5108;
    private static final int NOTIFICATION_STOP_REQUEST = 5109;

    private ParcelFileDescriptor tunnelInterface;

    public static String getState(Context context) {
        return statePreferences(context).getString(KEY_STATE, STATE_OFF);
    }

    /**
     * The service is deliberately not started after reboot. Clear any saved
     * ACTIVE/STARTING state because the old TUN interface cannot survive reboot.
     */
    public static void resetSavedStateAfterBoot(Context context) {
        if (!STATE_OFF.equals(getState(context))) {
            setState(context, STATE_OFF);
        }
    }

    public static void requestStart(Context context) {
        setState(context, STATE_STARTING);
        Intent intent = new Intent(context, GuardianNetworkFilterService.class)
                .setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (RuntimeException exception) {
            setState(context, STATE_ERROR);
        }
    }

    public static void requestStop(Context context) {
        setState(context, STATE_STOPPING);
        Intent intent = new Intent(context, GuardianNetworkFilterService.class)
                .setAction(ACTION_STOP);
        try {
            context.startService(intent);
        } catch (RuntimeException exception) {
            setState(context, STATE_ERROR);
        }
    }

    private static SharedPreferences statePreferences(Context context) {
        return context.getSharedPreferences(STATE_PREFERENCES, Context.MODE_PRIVATE);
    }

    private static void setState(Context context, String state) {
        statePreferences(context).edit().putString(KEY_STATE, state).commit();
        Intent changed = new Intent(ACTION_STATUS_CHANGED);
        changed.setPackage(context.getPackageName());
        context.sendBroadcast(changed);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            closeTunnel();
            setState(this, STATE_OFF);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action)) {
            setState(this, STATE_ERROR);
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (tunnelInterface != null) {
            setState(this, STATE_ACTIVE);
            return START_NOT_STICKY;
        }

        try {
            VpnService.Builder builder = new VpnService.Builder()
                    .setSession(getString(R.string.network_filter_session))
                    .addAddress(
                            GuardianNetworkFilterTunnelPlan.getInterfaceAddress(),
                            GuardianNetworkFilterTunnelPlan.getInterfacePrefixLength());

            // Android sends all app traffic through a VPN by default. Keep this
            // first lifecycle test limited to Little Guardian itself so other
            // installed apps continue to use their normal system networks.
            try {
                builder.addAllowedApplication(getPackageName());
            } catch (PackageManager.NameNotFoundException exception) {
                throw new IllegalStateException(
                        "Little Guardian could not be added to its VPN allow-list.", exception);
            }

            // The Stage 0 plan has empty route and DNS lists. Keep the loops so
            // future stages must change the reviewed plan, not hide routes here.
            for (String route : GuardianNetworkFilterTunnelPlan.getRoutes()) {
                String[] parts = route.split("/", 2);
                builder.addRoute(parts[0], Integer.parseInt(parts[1]));
            }
            for (String dnsServer : GuardianNetworkFilterTunnelPlan.getDnsServers()) {
                builder.addDnsServer(dnsServer);
            }

            ParcelFileDescriptor established = builder.establish();
            if (established == null) {
                throw new IllegalStateException("Android did not establish the test VPN interface.");
            }
            tunnelInterface = established;

            // Android 14's SYSTEM_EXEMPTED foreground type is available to an
            // active VPN. Establish the TUN first, then promote immediately.
            // If promotion is rejected, the catch path closes the TUN.
            promoteToForeground();
            setState(this, STATE_ACTIVE);
        } catch (RuntimeException exception) {
            closeTunnel();
            setState(this, STATE_ERROR);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    private void promoteToForeground() {
        createNotificationChannel();
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // SYSTEM_EXEMPTED is an Android 14+ type. The app must have been
            // granted VPN consent, which registers it as a VPN integration.
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
        } else {
            // Before Android 14, use the platform-compatible foreground API.
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            throw new IllegalStateException("Notification service is unavailable.");
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.network_filter_notification_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.network_filter_notification_channel_description));
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent openApp = new Intent(this, ademar.textlauncher.Activity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this,
                NOTIFICATION_ID,
                openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, GuardianNetworkFilterService.class)
                .setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(
                this,
                NOTIFICATION_STOP_REQUEST,
                stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder notification = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        notification.setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(getString(R.string.network_filter_notification_title))
                .setContentText(getString(R.string.network_filter_notification_text))
                .setContentIntent(contentIntent)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.network_filter_stop), stopIntent);
        return notification.build();
    }

    private synchronized void closeTunnel() {
        if (tunnelInterface == null) {
            return;
        }
        try {
            tunnelInterface.close();
        } catch (IOException ignored) {
            // The system may already have closed the descriptor after revoke.
        } finally {
            tunnelInterface = null;
        }
    }

    @Override
    public void onRevoke() {
        // Android may invoke onRevoke() on a binder thread. Close the TUN
        // immediately, then perform service/notification lifecycle work on main.
        closeTunnel();
        setState(this, STATE_OFF);
        new Handler(Looper.getMainLooper()).post(() -> {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        });
    }

    @Override
    public void onDestroy() {
        closeTunnel();
        String state = getState(this);
        if (STATE_ACTIVE.equals(state) || STATE_STARTING.equals(state)
                || STATE_STOPPING.equals(state)) {
            setState(this, STATE_OFF);
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
