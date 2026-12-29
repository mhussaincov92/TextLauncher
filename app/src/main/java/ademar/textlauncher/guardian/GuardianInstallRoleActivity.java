package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** First-install role choice for the single Little Guardian APK. */
public final class GuardianInstallRoleActivity extends Activity {
    private GuardianPreferences preferences;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = new GuardianPreferences(this);
        GuardianInstallRole.Role role = preferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this));
        if (role != GuardianInstallRole.Role.UNSELECTED) {
            GuardianInstallRoleNavigation.launchForRole(this, role);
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
        title.setText(R.string.install_role_title);
        title.setTextSize(28f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setFocusable(true);
        title.setFocusableInTouchMode(true);
        title.setPadding(0, 0, 0, dp(16));
        content.addView(title);

        TextView introduction = body(R.string.install_role_intro);
        content.addView(introduction);

        TextView childTitle = heading(R.string.install_role_child_title);
        content.addView(childTitle);
        content.addView(body(R.string.install_role_child_description));
        Button childButton = button(R.string.install_role_child_button,
                () -> choose(GuardianInstallRole.Role.CHILD));
        content.addView(childButton);

        TextView parentTitle = heading(R.string.install_role_parent_title);
        parentTitle.setPadding(0, dp(24), 0, dp(8));
        content.addView(parentTitle);
        content.addView(body(R.string.install_role_parent_description));
        Button parentButton = button(R.string.install_role_parent_button,
                () -> choose(GuardianInstallRole.Role.PARENT));
        content.addView(parentButton);

        TextView privacy = body(R.string.install_role_privacy_note);
        privacy.setPadding(0, dp(20), 0, 0);
        content.addView(privacy);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        title.post(() -> {
            title.requestFocus();
            title.announceForAccessibility(title.getText());
        });
    }

    private void choose(GuardianInstallRole.Role role) {
        if (role == GuardianInstallRole.Role.PARENT
                && !GuardianInstallRoleNavigation.setChildHomeEntryEnabled(this, false)) {
            Toast.makeText(this, R.string.install_role_home_change_failed,
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (role == GuardianInstallRole.Role.CHILD
                && !GuardianInstallRoleNavigation.setChildHomeEntryEnabled(this, true)) {
            Toast.makeText(this, R.string.install_role_home_change_failed,
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!preferences.selectInstallRole(role)) {
            if (role == GuardianInstallRole.Role.PARENT) {
                GuardianInstallRoleNavigation.setChildHomeEntryEnabled(this, true);
            }
            Toast.makeText(this, R.string.install_role_save_failed,
                    Toast.LENGTH_LONG).show();
            return;
        }
        GuardianInstallRoleNavigation.launchForRole(this, role);
    }

    private TextView heading(int text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(21f);
        view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setPadding(0, dp(18), 0, dp(8));
        return view;
    }

    private TextView body(int text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(18f);
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(0, 0, 0, dp(12));
        return view;
    }

    private Button button(int text, Runnable action) {
        Button view = new Button(this);
        view.setText(text);
        view.setAllCaps(false);
        view.setTextSize(18f);
        view.setMinHeight(dp(64));
        view.setGravity(Gravity.CENTER);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
