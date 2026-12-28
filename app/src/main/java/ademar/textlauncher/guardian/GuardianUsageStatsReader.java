package ademar.textlauncher.guardian;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/** Reads foreground usage for approved applications using an incremental event cursor. */
public final class GuardianUsageStatsReader {
    private static final long LOOKBACK_MILLIS = 24L * 60L * 60L * 1000L;

    private final Context context;
    private final AppOpsManager appOps;
    private final UsageStatsManager usageStatsManager;

    // The monitor and the launcher each own a reader. Each reader replays history
    // only when the local day or the relevant allowlists change.
    private long trackedDayStartMillis = -1L;
    private long lastQueryEndMillis = -1L;
    private Set<String> trackedApprovedPackages = new HashSet<>();
    private Set<String> trackedProtectedPackages = new HashSet<>();
    private UsageEventAccumulator accumulator;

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
     * Returns today's milliseconds used by approved apps, including the current
     * foreground session, or -1 when Usage Access is unavailable.
     *
     * The first query of a day rebuilds foreground state from the previous day
     * so an app that remained open across midnight is counted correctly. Later
     * calls query only events since the last successful query (the end time is
     * exclusive in UsageStatsManager), rather than rescanning that whole range.
     */
    public synchronized long getApprovedAppUsageMillisToday(Set<String> approvedPackages) {
        if (!hasUsageAccess() || usageStatsManager == null) {
            resetTracking();
            return -1L;
        }
        if (approvedPackages == null || approvedPackages.isEmpty()) {
            resetTracking();
            return 0L;
        }

        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        long dayStart = start.getTimeInMillis();
        long now = System.currentTimeMillis();

        Set<String> approvedSnapshot = new HashSet<>(approvedPackages);
        Set<String> protectedSnapshot =
                GuardianProtectedServicePackages.getProtectedPackages(context);

        boolean rebuild = accumulator == null
                || trackedDayStartMillis != dayStart
                || !trackedApprovedPackages.equals(approvedSnapshot)
                || !trackedProtectedPackages.equals(protectedSnapshot)
                || lastQueryEndMillis > now;

        long queryStart;
        if (rebuild) {
            accumulator = new UsageEventAccumulator(
                    dayStart,
                    approvedSnapshot,
                    protectedSnapshot
            );
            trackedDayStartMillis = dayStart;
            trackedApprovedPackages = approvedSnapshot;
            trackedProtectedPackages = new HashSet<>(protectedSnapshot);
            queryStart = Math.max(0L, dayStart - LOOKBACK_MILLIS);
            lastQueryEndMillis = -1L;
        } else {
            queryStart = lastQueryEndMillis;
        }

        // There is no new interval to query yet. Keep the in-memory foreground
        // session and return a fresh duration without adding it twice.
        if (now <= queryStart) {
            return accumulator.getTotalMillisAt(now);
        }

        final UsageEvents events;
        try {
            // beginTime is inclusive and endTime is exclusive. Using the last
            // end as the next begin avoids replaying already-accounted events.
            events = usageStatsManager.queryEvents(queryStart, now);
        } catch (SecurityException exception) {
            resetTracking();
            return -1L;
        }
        if (events == null) {
            resetTracking();
            return -1L;
        }

        UsageEvents.Event event = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            int eventType = event.getEventType();

            boolean resumed = eventType == UsageEvents.Event.MOVE_TO_FOREGROUND;
            boolean paused = eventType == UsageEvents.Event.MOVE_TO_BACKGROUND;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resumed = resumed || eventType == UsageEvents.Event.ACTIVITY_RESUMED;
                paused = paused || eventType == UsageEvents.Event.ACTIVITY_PAUSED;
            }

            if (resumed || paused) {
                accumulator.accept(
                        event.getPackageName(),
                        event.getTimeStamp(),
                        resumed,
                        paused
                );
            }
        }

        lastQueryEndMillis = now;
        return accumulator.getTotalMillisAt(now);
    }

    private void resetTracking() {
        trackedDayStartMillis = -1L;
        lastQueryEndMillis = -1L;
        trackedApprovedPackages = new HashSet<>();
        trackedProtectedPackages = new HashSet<>();
        accumulator = null;
    }
}
