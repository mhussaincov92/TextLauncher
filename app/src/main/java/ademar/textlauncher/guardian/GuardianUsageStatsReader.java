package ademar.textlauncher.guardian;

import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads only daily foreground time for parent-approved application packages. */
public final class GuardianUsageStatsReader {
    private final Context context;
    private final AppOpsManager appOps;
    private final UsageStatsManager usageStatsManager;

    public GuardianUsageStatsReader(Context context) {
        this.context = context.getApplicationContext();
        this.appOps = (AppOpsManager) this.context.getSystemService(Context.APP_OPS_SERVICE);
        this.usageStatsManager = (UsageStatsManager) this.context.getSystemService(Context.USAGE_STATS_SERVICE);
    }

    /** Usage access is a special Settings grant; declaring the permission is not enough. */
    public boolean hasUsageAccess() {
        if (appOps == null) {
            return false;
        }
        try {
            int mode = appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.getPackageName()
            );
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * Returns milliseconds used today by approved apps, or -1 when Usage Access
     * is not available. A negative result must never be treated as zero usage.
     */
    public long getApprovedAppUsageMillisToday(Set<String> approvedPackages) {
        if (!hasUsageAccess() || usageStatsManager == null) {
            return -1L;
        }
        if (approvedPackages == null || approvedPackages.isEmpty()) {
            return 0L;
        }

        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);

        List<UsageStats> stats;
        try {
            stats = usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY,
                    start.getTimeInMillis(),
                    System.currentTimeMillis()
            );
        } catch (SecurityException exception) {
            return -1L;
        }
        if (stats == null) {
            return -1L;
        }

        // Keep the highest daily total per package in case the platform returns
        // overlapping daily buckets for the requested time range.
        Map<String, Long> byPackage = new HashMap<>();
        for (UsageStats item : stats) {
            String packageName = item.getPackageName();
            if (approvedPackages.contains(packageName)) {
                long duration = Math.max(0L, item.getTotalTimeInForeground());
                Long old = byPackage.get(packageName);
                if (old == null || duration > old) {
                    byPackage.put(packageName, duration);
                }
            }
        }

        long total = 0L;
        for (long duration : byPackage.values()) {
            if (Long.MAX_VALUE - total < duration) {
                return Long.MAX_VALUE;
            }
            total += duration;
        }
        return total;
    }
}
