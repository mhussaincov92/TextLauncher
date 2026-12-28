package ademar.textlauncher.guardian;

import android.app.admin.DeviceAdminReceiver;

/**
 * Device Policy Controller receiver. Installing the app does not activate
 * Device Owner; explicit provisioning is a separate, later setup step.
 */
public final class GuardianDeviceAdminReceiver extends DeviceAdminReceiver {
}
