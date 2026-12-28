package ademar.textlauncher.guardian;

import java.util.Set;

/**
 * Incrementally totals foreground app sessions for one local calendar day.
 * Events can be fed in batches, so the reader does not need to replay the
 * previous two days every time its foreground monitor wakes up.
 */
final class UsageEventAccumulator {
    private final long dayStartMillis;
    private final Set<String> approvedPackages;
    private final Set<String> protectedPackages;

    private String foregroundPackage;
    private long foregroundStartMillis;
    private long closedUsageMillis;

    UsageEventAccumulator(
            long dayStartMillis,
            Set<String> approvedPackages,
            Set<String> protectedPackages
    ) {
        this.dayStartMillis = dayStartMillis;
        this.approvedPackages = approvedPackages;
        this.protectedPackages = protectedPackages;
    }

    void accept(String packageName, long timestampMillis, boolean resumed, boolean paused) {
        if (resumed) {
            closeForegroundSession(timestampMillis);
            if (packageName != null
                    && approvedPackages.contains(packageName)
                    && !protectedPackages.contains(packageName)
                    && GuardianAppPolicy.isSelectableApp(packageName)) {
                foregroundPackage = packageName;
                foregroundStartMillis = timestampMillis;
            } else {
                foregroundPackage = null;
                foregroundStartMillis = 0L;
            }
        } else if (paused && packageName != null && packageName.equals(foregroundPackage)) {
            closeForegroundSession(timestampMillis);
        }
    }

    long getTotalMillisAt(long nowMillis) {
        return addSession(
                closedUsageMillis,
                foregroundPackage,
                foregroundStartMillis,
                nowMillis
        );
    }

    private void closeForegroundSession(long sessionEndMillis) {
        closedUsageMillis = addSession(
                closedUsageMillis,
                foregroundPackage,
                foregroundStartMillis,
                sessionEndMillis
        );
        foregroundPackage = null;
        foregroundStartMillis = 0L;
    }

    private long addSession(
            long total,
            String packageName,
            long sessionStart,
            long sessionEnd
    ) {
        if (packageName == null || !approvedPackages.contains(packageName)) {
            return total;
        }
        long overlapStart = Math.max(sessionStart, dayStartMillis);
        long overlapEnd = Math.max(overlapStart, sessionEnd);
        long duration = overlapEnd - overlapStart;
        if (Long.MAX_VALUE - total < duration) {
            return Long.MAX_VALUE;
        }
        return total + duration;
    }
}
