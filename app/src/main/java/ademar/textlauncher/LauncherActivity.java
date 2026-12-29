package ademar.textlauncher;

import ademar.textlauncher.guardian.GuardianInstallRole;
import ademar.textlauncher.guardian.GuardianInstallRoleNavigation;
import ademar.textlauncher.guardian.GuardianPreferences;

public final class LauncherActivity extends android.app.Activity {
    @Override
    protected void onStart() {
        super.onStart();
        GuardianPreferences preferences = new GuardianPreferences(this);
        GuardianInstallRole.Role role = preferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this));
        GuardianInstallRoleNavigation.launchForRole(this, role);
    }
}
