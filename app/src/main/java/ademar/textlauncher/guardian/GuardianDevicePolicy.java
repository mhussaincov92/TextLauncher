package ademar.textlauncher.guardian;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.UserManager;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Device Owner policy application. These methods are inert until the app is
 * explicitly provisioned as Device Owner and the parent starts child mode.
 */
public final class GuardianDevicePolicy {
    private static final String[] CHILD_MODE_RESTRICTIONS = new String[] {
            UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_UNINSTALL_APPS,
            UserManager.DISALLOW_APPS_CONTROL,
            UserManager.DISALLOW_DEBUGGING_FEATURES,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_CONFIG_DATE_TIME
    };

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

        try {
            Set<String> protectedServices = GuardianProtectedServicePackages.getProtectedPackages(context);
            // Clear any stale suspension before starting child mode. Speech
            // engines and accessibility services must stay alive.
            if (!protectedServices.isEmpty()) {
                dpm.setPackagesSuspended(admin, protectedServices.toArray(new String[0]), false);
            }

            LinkedHashSet<String> lockTaskPackages = new LinkedHashSet<>();
            lockTaskPackages.add(context.getPackageName());
            for (String packageName : approvedPackages) {
                if (GuardianAppPolicy.isSelectableApp(packageName)
                        && !protectedServices.contains(packageName)
                        && isInstalled(packageName)) {
                    lockTaskPackages.add(packageName);
                }
            }
            addIfInstalled(lockTaskPackages, "com.android.systemui");
            addIfInstalled(lockTaskPackages, "com.android.permissioncontroller");
            addIfInstalled(lockTaskPackages, "com.google.android.permissioncontroller");

            // Never lock out TalkBack, SandFly or another parent-selected
            // accessibility service while enabling child mode.
            dpm.setPermittedAccessibilityServices(admin, null);
            dpm.setLockTaskPackages(admin, lockTaskPackages.toArray(new String[0]));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Keep Android's long-press power menu available while kiosk
                // mode is active. Power-off/restart must remain a physical
                // fallback; do not suppress Global Actions as LOCK_TASK_FEATURE_NONE does.
                dpm.setLockTaskFeatures(
                        admin, DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS);
            }
            dpm.setStatusBarDisabled(admin, true);
            dpm.setUninstallBlocked(admin, context.getPackageName(), true);

            for (String restriction : CHILD_MODE_RESTRICTIONS) {
                dpm.addUserRestriction(admin, restriction);
            }

            IntentFilter homeFilter = new IntentFilter(Intent.ACTION_MAIN);
            homeFilter.addCategory(Intent.CATEGORY_HOME);
            homeFilter.addCategory(Intent.CATEGORY_DEFAULT);
            dpm.addPersistentPreferredActivity(
                    admin,
                    homeFilter,
                    new ComponentName(context, ademar.textlauncher.Activity.class)
            );
            return true;
        } catch (RuntimeException exception) {
            // Fail safe: undo any partial policy set before reporting failure.
            pauseChildModeForParent(null, approvedPackages);
            return false;
        }
    }

    public String[] setApprovedAppsSuspended(Set<String> approvedPackages, boolean suspended) {
        if (!isDeviceOwner() || approvedPackages == null || dpm == null) {
            return approvedPackages == null ? new String[0] : approvedPackages.toArray(new String[0]);
        }

        Set<String> protectedServices = GuardianProtectedServicePackages.getProtectedPackages(context);
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        for (String packageName : approvedPackages) {
            if (GuardianAppPolicy.isSelectableApp(packageName)
                    && !protectedServices.contains(packageName)
                    && !packageName.equals(context.getPackageName())
                    && isInstalled(packageName)) {
                candidates.add(packageName);
            }
        }
        if (candidates.isEmpty()) {
            return new String[0];
        }

        try {
            return dpm.setPackagesSuspended(admin, candidates.toArray(new String[0]), suspended);
        } catch (RuntimeException exception) {
            return candidates.toArray(new String[0]);
        }
    }

    public boolean pauseChildModeForParent(Activity activity, Set<String> approvedPackages) {
        if (!isDeviceOwner() || dpm == null) {
            return false;
        }

        // Recovery is best-effort: one failed policy reset must not prevent
        // the remaining safety policies from being removed.
        boolean recovered = true;

        try {
            String[] stillSuspended = setApprovedAppsSuspended(approvedPackages, false);
            if (stillSuspended.length > 0) {
                recovered = false;
            }
        } catch (RuntimeException exception) {
            recovered = false;
        }

        try {
            Set<String> protectedServices = GuardianProtectedServicePackages.getProtectedPackages(context);
            if (!protectedServices.isEmpty()) {
                String[] stillSuspended = dpm.setPackagesSuspended(
                        admin, protectedServices.toArray(new String[0]), false);
                if (stillSuspended.length > 0) {
                    recovered = false;
                }
            }
        } catch (RuntimeException exception) {
            recovered = false;
        }

        for (String restriction : CHILD_MODE_RESTRICTIONS) {
            try {
                dpm.clearUserRestriction(admin, restriction);
            } catch (RuntimeException exception) {
                recovered = false;
            }
        }

        try {
            // Null removes any accessibility-service allowlist restriction.
            dpm.setPermittedAccessibilityServices(admin, null);
        } catch (RuntimeException exception) {
            recovered = false;
        }

        try {
            dpm.setStatusBarDisabled(admin, false);
        } catch (RuntimeException exception) {
            recovered = false;
        }

        try {
            // Undo the app-uninstall block installed by enableChildMode().
            dpm.setUninstallBlocked(admin, context.getPackageName(), false);
        } catch (RuntimeException exception) {
            recovered = false;
        }

        try {
            // Undo the forced Home-app choice installed by enableChildMode().
            dpm.clearPackagePersistentPreferredActivities(admin, context.getPackageName());
        } catch (RuntimeException exception) {
            recovered = false;
        }

        try {
            dpm.setLockTaskPackages(admin, new String[] { context.getPackageName() });
        } catch (RuntimeException exception) {
            recovered = false;
        }

        try {
            if (activity != null && activityManager != null
                    && activityManager.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE) {
                activity.stopLockTask();
            }
        } catch (RuntimeException exception) {
            recovered = false;
        }
        return recovered;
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
        try {
            activity.startLockTask();
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private void addIfInstalled(Set<String> packages, String packageName) {
        if (isInstalled(packageName)) {
            packages.add(packageName);
        }
    }

    private boolean isInstalled(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) {
            return false;
        }
        try {
            context.getPackageManager().getApplicationInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException exception) {
            return false;
        }
    }
}
