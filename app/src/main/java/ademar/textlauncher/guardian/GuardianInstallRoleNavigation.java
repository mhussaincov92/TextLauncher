package ademar.textlauncher.guardian;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Toast;

import ademar.textlauncher.R;

/** Routes the same APK to its selected installation role. */
public final class GuardianInstallRoleNavigation {
    private GuardianInstallRoleNavigation() { }

    /**
     * Resolve the selected Home app. If Android cannot answer, treat the app
     * as Home for migration safety so an old installation is never offered
     * Parent mode merely because a vendor API failed.
     */
    public static boolean isCurrentlySelectedAsHome(Context context) {
        try {
            PackageManager manager = context.getPackageManager();
            Intent homeIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo resolved = manager.resolveActivity(
                    homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            boolean selected = resolved != null && resolved.activityInfo != null
                    && context.getPackageName().equals(resolved.activityInfo.packageName);
            if (!selected) {
                return false;
            }

            // A fresh installation may be selected as Home before its first
            // launch. Preserve migration only for a package that has actually
            // received an update since its original installation.
            PackageInfo installed = manager.getPackageInfo(context.getPackageName(), 0);
            return GuardianInstallRole.isLegacyHomeSelection(
                    true, installed.firstInstallTime, installed.lastUpdateTime);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // If Android cannot report package metadata, preserve an old Home
            // installation rather than risking a surprise Parent role.
            return true;
        }
    }

    /**
     * Only the child installation exposes the HOME activity. Parent Key mode
     * must leave the normal phone launcher available.
     */
    public static boolean setChildHomeEntryEnabled(Context context, boolean enabled) {
        try {
            PackageManager manager = context.getPackageManager();
            ComponentName homeComponent = new ComponentName(
                    context, ademar.textlauncher.Activity.class);
            int state = enabled
                    ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            manager.setComponentEnabledSetting(
                    homeComponent, state, PackageManager.DONT_KILL_APP);
            boolean currentlyEnabled = manager.getComponentEnabledSetting(homeComponent)
                    != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            return currentlyEnabled == enabled;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Opens the correct role screen and clears any previous role's activity
     * stack. The role selector and parent screen do not initialise child policy.
     */
    public static boolean launchForRole(Activity activity, GuardianInstallRole.Role role) {
        final Class<?> destination;
        if (role == GuardianInstallRole.Role.UNSELECTED) {
            destination = GuardianInstallRoleActivity.class;
        } else if (role == GuardianInstallRole.Role.CHILD) {
            if (!setChildHomeEntryEnabled(activity, true)) {
                Toast.makeText(activity, R.string.install_role_home_change_failed,
                        Toast.LENGTH_LONG).show();
                activity.finish();
                return false;
            }
            destination = ademar.textlauncher.Activity.class;
        } else {
            if (!setChildHomeEntryEnabled(activity, false)) {
                Toast.makeText(activity, R.string.install_role_home_change_failed,
                        Toast.LENGTH_LONG).show();
                activity.finish();
                return false;
            }
            destination = ParentKeyActivity.class;
        }

        Intent intent = new Intent(activity, destination);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            activity.startActivity(intent);
            activity.finish();
            return true;
        } catch (RuntimeException failure) {
            Toast.makeText(activity, R.string.install_role_open_failed,
                    Toast.LENGTH_LONG).show();
            activity.finish();
            return false;
        }
    }

    public static boolean isChildHomeEntryEnabled(Context context) {
        try {
            PackageManager manager = context.getPackageManager();
            ComponentName component = new ComponentName(context, ademar.textlauncher.Activity.class);
            return manager.getComponentEnabledSetting(component)
                    != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        } catch (RuntimeException failure) {
            return false;
        }
    }
}
