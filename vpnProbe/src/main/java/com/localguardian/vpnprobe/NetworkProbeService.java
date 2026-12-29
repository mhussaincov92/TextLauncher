package com.localguardian.vpnprobe;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;

/**
 * Test-only helper installed as a separate APK and UID.
 * It reports its own default network to the instrumentation test over Messenger.
 * This app is never included in the Little Guardian release APK.
 */
public final class NetworkProbeService extends Service {
    public static final int MESSAGE_QUERY_NETWORK = 1;
    public static final int MESSAGE_NETWORK_RESULT = 2;

    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message request) {
            if (request.what != MESSAGE_QUERY_NETWORK || request.replyTo == null) {
                return;
            }

            Bundle result = new Bundle();
            result.putInt("uid", Process.myUid());
            result.putString("package_name", getPackageName());

            ConnectivityManager manager = (ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            Network active = manager == null ? null : manager.getActiveNetwork();
            NetworkCapabilities capabilities = active == null || manager == null
                    ? null : manager.getNetworkCapabilities(active);

            result.putBoolean("has_active_network", capabilities != null);
            result.putBoolean("has_internet", capabilities != null
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));
            result.putBoolean("has_vpn_transport", capabilities != null
                    && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN));
            result.putBoolean("has_system_transport", capabilities != null
                    && (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)));

            Message response = Message.obtain(null, MESSAGE_NETWORK_RESULT);
            response.setData(result);
            try {
                request.replyTo.send(response);
            } catch (RemoteException ignored) {
                // The instrumentation process may have timed out or been stopped.
            }
        }
    });

    @Override
    public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }
}
