package ademar.textlauncher.guardian;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;

import java.util.Calendar;
import java.util.Set;

/** Reads only foreground usage for parent-approved application packages. */
public final class GuardianUsageStatsReader {
    private static final long LOOKBACK_MILLIS = 24L * 60L * 60L * 1000L;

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
     * Returns milliseconds used today by approved apps, including the current
     * foreground session, or -1 when Usage Access is unavailable.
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
        long dayStart = start.getTimeInMillis();
        long now = System.currentTimeMillis();
        long queryStart = Math.max(0L, dayStart - LOOKBACK_MILLIS);

        UsageEvents events;
        try {
            events = usageStatsManager.queryEvents(queryStart, now);
        } catch (SecurityException exception) {
            return -1L;
        }
        if (events == null) {
            return -1L;
        }

        Set<String> protectedServices = GuardianProtectedServicePackages.getProtectedPackages(context);
        UsageEvents.Event event = new UsageEvents.Event();
        String foregroundPackage = null;
        long foregroundStart = 0L;
        long total = 0L;

        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            String packageName = event.getPackageName();
            long timestamp = event.getTimeStamp();
            int eventType = event.getEventType();

            boolean resumed = eventType == UsageEvents.Event.MOVE_TO_FOREGROUND;
            boolean paused = eventType == UsageEvents.Event.MOVE_TO_BACKGROUND;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resumed = resumed || eventType == UsageEvents.Event.ACTIVITY_RESUMED;
                paused = paused || eventType == UsageEvents.Event.ACTIVITY_PAUSED;
            }

            if (resumed) {
                total = addSession(total, foregroundPackage, foregroundStart,
                        timestamp, dayStart, approvedPackages);
                foregroundPackage = GuardianAppPolicy.isSelectableApp(packageName)
                        && !protectedServices.contains(packageName)
                        && approvedPackages.contains(packageName) ? packageName : null;
                foregroundStart = timestamp;
            } else if (paused && packageName != null && packageName.equals(foregroundPackage)) {
                total = addSession(total, foregroundPackage, foregroundStart,
                        timestamp, dayStart, approvedPackages);
                foregroundPackage = null;
                foregroundStart = 0L;
            }
        }

        total = addSession(total, foregroundPackage, foregroundStart,
                now, dayStart, approvedPackages);
        return total;
    }

    private static long addSession(
            long total,
            String packageName,
            long sessionStart,
            long sessionEnd,
            long dayStart,
            Set<String> approvedPackages
    ) {
        if (packageName == null || !approvedPackages.contains(packageName)) {
            return total;
        }
        long overlapStart = Math.max(sessionStart, dayStart);
        long overlapEnd = Math.max(overlapStart, sessionEnd);
        long duration = overlapEnd - overlapStart;
        if (Long.MAX_VALUE - total < duration) {
            return Long.MAX_VALUE;
        }
        return total + duration;
    }
}
