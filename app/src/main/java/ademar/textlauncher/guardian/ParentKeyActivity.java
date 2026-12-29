package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Parent-only entry screen. This deliberately does not initialise child policy,
 * Usage Access, VPN, Device Owner, notifications, or the Home role.
 */
public final class ParentKeyActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        GuardianPreferences preferences = new GuardianPreferences(this);
        GuardianInstallRole.Role role = preferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this));
        if (role != GuardianInstallRole.Role.PARENT) {
            GuardianInstallRoleNavigation.launchForRole(this, role);
            return;
        }
        if (!GuardianInstallRoleNavigation.setChildHomeEntryEnabled(this, false)) {
            showHomeEntryWarning();
            return;
        }
        render();
    }

    private void render() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int side = dp(24);
        content.setPadding(side, dp(28), side, dp(24));

        TextView title = new TextView(this);
        title.setText(R.string.parent_key_title);
        title.setTextSize(28f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setFocusable(true);
        title.setFocusableInTouchMode(true);
        title.setPadding(0, 0, 0, dp(18));
        content.addView(title);

        TextView status = new TextView(this);
        status.setText(R.string.parent_key_status);
        status.setTextSize(19f);
        status.setLineSpacing(dp(4), 1f);
        status.setPadding(0, 0, 0, dp(20));
        content.addView(status);

        TextView next = new TextView(this);
        next.setText(R.string.parent_key_next_stage);
        next.setTextSize(18f);
        next.setLineSpacing(dp(3), 1f);
        content.addView(next);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        title.post(() -> {
            title.requestFocus();
            title.announceForAccessibility(title.getText() + ". " + status.getText());
        });
    }

    private void showHomeEntryWarning() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(28), dp(24), dp(24));
        TextView title = new TextView(this);
        title.setText(R.string.parent_key_home_warning_title);
        title.setTextSize(24f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        content.addView(title);
        TextView message = new TextView(this);
        message.setText(R.string.parent_key_home_warning_message);
        message.setTextSize(18f);
        message.setPadding(0, dp(14), 0, 0);
        content.addView(message);
        setContentView(content);
        title.setFocusable(true);
        title.setFocusableInTouchMode(true);
        title.post(() -> {
            title.requestFocus();
            title.announceForAccessibility(title.getText() + ". " + message.getText());
        });
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
