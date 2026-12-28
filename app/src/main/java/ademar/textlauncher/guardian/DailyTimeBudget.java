package ademar.textlauncher.guardian;

/** Pure daily allowance calculations for the future local usage tracker. */
public final class DailyTimeBudget {
    private static final long MILLIS_PER_MINUTE = 60_000L;
    private static final int MAX_DAILY_MINUTES = 24 * 60;

    private DailyTimeBudget() {
    }

    /** A zero-minute allowance means no child-mode time is available. */
    public static long remainingMillis(int dailyLimitMinutes, long usedMillisToday) {
        if (dailyLimitMinutes < 0 || dailyLimitMinutes > MAX_DAILY_MINUTES) {
            throw new IllegalArgumentException("Daily limit must be between 0 and 1440 minutes");
        }
        long allowance = dailyLimitMinutes * MILLIS_PER_MINUTE;
        return Math.max(0L, allowance - Math.max(0L, usedMillisToday));
    }

    public static long totalUsedMillis(long appUsageMillis, long websiteUsageMillis) {
        long apps = Math.max(0L, appUsageMillis);
        long websites = Math.max(0L, websiteUsageMillis);
        if (Long.MAX_VALUE - apps < websites) {
            return Long.MAX_VALUE;
        }
        return apps + websites;
    }

    public static boolean isExhausted(int dailyLimitMinutes, long usedMillisToday) {
        return remainingMillis(dailyLimitMinutes, usedMillisToday) == 0L;
    }
}
