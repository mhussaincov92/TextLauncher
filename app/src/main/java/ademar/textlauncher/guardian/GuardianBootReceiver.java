package ademar.textlauncher.guardian;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Records a reboot so first-run setup can wait for a later device start. */
public final class GuardianBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        GuardianPreferences preferences = new GuardianPreferences(context);
        GuardianInstallRole.Role role = preferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(context));
        // Parent Key installs must not create child setup, VPN or monitoring state.
        if (role != GuardianInstallRole.Role.CHILD) {
            return;
        }
        GuardianNetworkFilterService.resetSavedStateAfterBoot(context);
        preferences.markSetupBootDetected();
    }
}