package ademar.textlauncher.guardian;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Records a reboot so first-run setup can wait for a later device start. */
public final class GuardianBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            GuardianNetworkFilterService.resetSavedStateAfterBoot(context);
            new GuardianPreferences(context).markSetupBootDetected();
        }
    }
}