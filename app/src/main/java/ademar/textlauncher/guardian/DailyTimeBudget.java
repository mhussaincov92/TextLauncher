package ademar.textlauncher.guardian;

/** Pure daily allowance calculations for the local usage tracker. */
public final class DailyTimeBudget {
    private static final long MILLIS_PER_MINUTE = 60_000L;
    private static final int MAX_DAILY_MINUTES = 24 * 60;
    private static final int MAX_EXTRA_TIME_MINUTES = 24 * 60;

    private DailyTimeBudget() {
    }

    /** A zero-minute allowance means no child-mode time is available. */
    public static long remainingMillis(int dailyLimitMinutes, long usedMillisToday) {
        return remainingMillis(dailyLimitMinutes, 0, usedMillisToday);
    }

    /** Adds a parent-approved one-day top-up to the normal daily allowance. */
    public static long remainingMillis(
            int dailyLimitMinutes,
            int extraTimeMinutes,
            long usedMillisToday
    ) {
        if (dailyLimitMinutes < 0 || dailyLimitMinutes > MAX_DAILY_MINUTES) {
            throw new IllegalArgumentException("Daily limit must be between 0 and 1440 minutes");
        }
        if (extraTimeMinutes < 0 || extraTimeMinutes > MAX_EXTRA_TIME_MINUTES) {
            throw new IllegalArgumentException("Extra time must be between 0 and 1440 minutes");
        }
        long allowance = ((long) dailyLimitMinutes + extraTimeMinutes) * MILLIS_PER_MINUTE;
        return Math.max(0L, allowance - Math.max(0L, usedMillisToday));
    }

    /** Remaining minutes for a separate daily learning-browser allowance. */
    public static long remainingWebsiteMillis(int dailyWebsiteLimitMinutes, long websiteUsageMillisToday) {
        if (dailyWebsiteLimitMinutes < 1 || dailyWebsiteLimitMinutes > MAX_DAILY_MINUTES) {
            throw new IllegalArgumentException("Website limit must be between 1 and 1440 minutes");
        }
        return Math.max(0L,
                dailyWebsiteLimitMinutes * MILLIS_PER_MINUTE - Math.max(0L, websiteUsageMillisToday));
    }

    /** Existing grants count only when their saved local date is today. */
    public static int extraTimeMinutesForDate(String savedDate, String today, int storedMinutes) {
        if (today == null || today.trim().isEmpty()) {
            throw new IllegalArgumentException("Today must be a non-empty local date");
        }
        if (!today.equals(savedDate)) {
            return 0;
        }
        return Math.max(0, Math.min(MAX_EXTRA_TIME_MINUTES, storedMinutes));
    }

    /** Adds a grant without silently replacing or exceeding the 24-hour top-up cap. */
    public static int addExtraTimeMinutes(int currentExtraMinutes, int additionalMinutes) {
        if (currentExtraMinutes < 0 || currentExtraMinutes > MAX_EXTRA_TIME_MINUTES) {
            throw new IllegalArgumentException("Current extra time is outside the allowed range");
        }
        if (additionalMinutes < 1 || additionalMinutes > MAX_EXTRA_TIME_MINUTES) {
            throw new IllegalArgumentException("A grant must be between 1 and 1440 minutes");
        }
        if (currentExtraMinutes > MAX_EXTRA_TIME_MINUTES - additionalMinutes) {
            throw new IllegalArgumentException("The daily extra-time limit would be exceeded");
        }
        return currentExtraMinutes + additionalMinutes;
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
