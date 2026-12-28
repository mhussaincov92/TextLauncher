package ademar.textlauncher.guardian;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Explicit wrapper for the Android Device Owner multi-app kiosk APIs.
 * It is deliberately not called automatically during app startup.
 */
public final class GuardianDevicePolicy {
    private final Context context;
    private final DevicePolicyManager dpm;
    private final ActivityManager activityManager;
    private final ComponentName admin;

    public GuardianDevicePolicy(Context context) {
        this.context = context.getApplicationContext();
        this.dpm = this.context.getSystemService(DevicePolicyManager.class);
        this.activityManager = this.context.getSystemService(ActivityManager.class);
        this.admin = new ComponentName(this.context, GuardianDeviceAdminReceiver.class);
    }

    public boolean isDeviceOwner() {
        return dpm != null && dpm.isDeviceOwnerApp(context.getPackageName());
    }

    public String getProvisioningCommand() {
        return "adb shell dpm set-device-owner "
                + context.getPackageName()
                + "/ademar.textlauncher.guardian.GuardianDeviceAdminReceiver";
    }

    public boolean enableChildMode(Set<String> approvedPackages) {
        if (!isDeviceOwner() || approvedPackages == null) {
            return false;
        }

        LinkedHashSet<String> lockTaskPackages = new LinkedHashSet<>();
        lockTaskPackages.add(context.getPackageName());
        lockTaskPackages.addAll(approvedPackages);
        lockTaskPackages.add("com.android.systemui");
        lockTaskPackages.add("com.android.permissioncontroller");
        lockTaskPackages.add("com.google.android.permissioncontroller");

        dpm.setLockTaskPackages(admin, lockTaskPackages.toArray(new String[0]));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE);
        }
        dpm.setStatusBarDisabled(admin, true);

        IntentFilter homeFilter = new IntentFilter(Intent.ACTION_MAIN);
        homeFilter.addCategory(Intent.CATEGORY_HOME);
        homeFilter.addCategory(Intent.CATEGORY_DEFAULT);
        dpm.addPersistentPreferredActivity(
                admin,
                homeFilter,
                new ComponentName(context, ademar.textlauncher.Activity.class)
        );
        return true;
    }

    public boolean isPackageAllowedInLockTask(String packageName) {
        return isDeviceOwner()
                && packageName != null
                && dpm.isLockTaskPermitted(packageName);
    }

    public boolean startLockTaskIfPermitted(Activity activity) {
        if (!isPackageAllowedInLockTask(context.getPackageName())
                || activityManager == null
                || activityManager.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE) {
            return false;
        }
        activity.startLockTask();
        return true;
    }

    /** Restore status bar and the previous HOME resolution without removing Device Owner. */
    public boolean restoreNormalHomeAndStatusBar() {
        if (!isDeviceOwner()) {
            return false;
        }
        dpm.setStatusBarDisabled(admin, false);
        dpm.clearPackagePersistentPreferredActivities(admin, context.getPackageName());
        return true;
    }
}
