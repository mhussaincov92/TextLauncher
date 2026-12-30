package ademar.textlauncher.guardian;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Debug;
import android.os.SystemClock;
import android.util.Log;
import android.webkit.WebView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import ademar.textlauncher.Activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertTrue;

/**
 * PSS checks for the three important memory states: Child launcher, Parent Key,
 * and the built-in browser with a local-only WebView page.
 */
@RunWith(AndroidJUnit4.class)
public final class GuardianMemoryFootprintTest {
    private static final String TAG = "GuardianMemory";
    private static final String TEST_PIN = "246810";

    private Context context;
    private GuardianPreferences preferences;
    private ComponentName childHomeComponent;

    @Before
    public void resetToChildFixture() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.stopService(new android.content.Intent(context, GuardianUsageMonitorService.class));
        context.stopService(new android.content.Intent(context, GuardianNetworkFilterService.class));
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("little_guardian_network_filter_state", Context.MODE_PRIVATE)
                .edit().clear().commit();

        preferences = new GuardianPreferences(context);
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        preferences.setParentPin(TEST_PIN);
        preferences.setDailyTimeLimitEnabled(false);
        preferences.setAllowedDomains(Collections.singleton("school.example.org"));
        childHomeComponent = new ComponentName(context, Activity.class);
        assertTrue(GuardianInstallRoleNavigation.setChildHomeEntryEnabled(context, true));
    }

    @After
    public void stopServicesAndRestoreHomeComponent() {
        context.stopService(new android.content.Intent(context, GuardianUsageMonitorService.class));
        context.stopService(new android.content.Intent(context, GuardianNetworkFilterService.class));
        context.getPackageManager().setComponentEnabledSetting(childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
    }

    @Test
    public void childLauncherStaysWithinItsStartingMemoryBudget() {
        try (ActivityScenario<Activity> scenario = ActivityScenario.launch(Activity.class)) {
            scenario.onActivity(activity -> recordMemory(activity, "child_launcher", 192));
        }
    }

    @Test
    public void parentKeyStaysWithinItsStartingMemoryBudget() {
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));

        try (ActivityScenario<ParentKeyActivity> scenario =
                     ActivityScenario.launch(ParentKeyActivity.class)) {
            scenario.onActivity(activity -> recordMemory(activity, "parent_key", 160));
        }
    }

    @Test
    public void learningSitesAndLocalWebViewStayWithinTheirStartingMemoryBudget() {
        AtomicReference<WebView> browser = new AtomicReference<>();
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView view = activity.createWebView();
                browser.set(view);
                activity.setContentView(view);
                view.loadDataWithBaseURL(
                        "https://school.example.org/",
                        "<!doctype html><html><body><p>Local memory probe</p></body></html>",
                        "text/html", "UTF-8", null);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            SystemClock.sleep(350L);
            scenario.onActivity(activity -> {
                WebView view = browser.get();
                try {
                    recordMemory(activity, "learning_sites_with_local_webview", 256);
                } finally {
                    if (view != null) {
                        view.stopLoading();
                        view.destroy();
                    }
                }
            });
        }
    }

    private void recordMemory(android.app.Activity activity, String scenario, long budgetMiB) {
        long pssKb = readPackagePssKb(activity);
        long javaHeapUsedKb = (Runtime.getRuntime().totalMemory()
                - Runtime.getRuntime().freeMemory()) / 1024L;
        long nativeHeapAllocatedKb = Debug.getNativeHeapAllocatedSize() / 1024L;

        Log.i(TAG, "MEMORY_SAMPLE screen=" + scenario
                + " packagePssKiB=" + pssKb
                + " javaHeapUsedKiB=" + javaHeapUsedKb
                + " nativeHeapAllocatedKiB=" + nativeHeapAllocatedKb
                + " budgetMiB=" + budgetMiB);

        assertTrue("Could not obtain a positive Little Guardian PSS sample", pssKb > 0L);
        assertTrue("Little Guardian exceeded the starting " + budgetMiB
                        + " MiB PSS budget on " + scenario + ": " + pssKb + " KiB",
                pssKb <= budgetMiB * 1024L);
    }

    private long readPackagePssKb(android.app.Activity activity) {
        String packageName = activity.getPackageName();
        ActivityManager manager =
                (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager != null) {
            List<ActivityManager.RunningAppProcessInfo> running =
                    manager.getRunningAppProcesses();
            List<Integer> pids = new ArrayList<>();
            if (running != null) {
                for (ActivityManager.RunningAppProcessInfo process : running) {
                    if (process.processName != null
                            && (process.processName.equals(packageName)
                            || process.processName.startsWith(packageName + ":"))) {
                        pids.add(process.pid);
                    }
                }
            }
            if (!pids.isEmpty()) {
                int[] pidArray = new int[pids.size()];
                for (int i = 0; i < pids.size(); i++) pidArray[i] = pids.get(i);
                try {
                    Debug.MemoryInfo[] memory = manager.getProcessMemoryInfo(pidArray);
                    long total = 0L;
                    for (Debug.MemoryInfo info : memory) {
                        if (info != null) total += info.getTotalPss();
                    }
                    if (total > 0L) return total;
                } catch (RuntimeException ignored) {
                    // Fall back to the current process if Android hides another
                    // package-owned process, such as a WebView renderer.
                }
            }
        }
        return Debug.getPss();
    }
}
