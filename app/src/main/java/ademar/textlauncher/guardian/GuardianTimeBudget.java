package ademar.textlauncher.guardian;

/** Combines approved-app foreground time with the learning-sites browser time. */
public final class GuardianTimeBudget {
    private GuardianTimeBudget() {
    }

    /**
     * Returns Long.MAX_VALUE when the parent has disabled the limit, -1 when
     * Usage Access is missing, otherwise the remaining daily allowance.
     */
    public static long getRemainingMillis(
            GuardianPreferences preferences,
            GuardianUsageStatsReader usageReader
    ) {
        if (!preferences.isDailyTimeLimitEnabled()) {
            return Long.MAX_VALUE;
        }
        long appUsage = usageReader.getApprovedAppUsageMillisToday(
                preferences.getApprovedAppPackages()
        );
        if (appUsage < 0L) {
            return -1L;
        }
        long webUsage = preferences.getWebsiteUsageMillisToday();
        long totalUsed = DailyTimeBudget.totalUsedMillis(appUsage, webUsage);
        return DailyTimeBudget.remainingMillis(
                preferences.getDailyLimitMinutes(),
                preferences.getExtraTimeMinutesToday(),
                totalUsed
        );
    }
}
