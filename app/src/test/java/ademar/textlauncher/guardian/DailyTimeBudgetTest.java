package ademar.textlauncher.guardian;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DailyTimeBudgetTest {
    @Test public void returnsFullAllowanceAtStartOfDay() {
        assertEquals(3_600_000L, DailyTimeBudget.remainingMillis(60, 0L));
    }
    @Test public void subtractsUsedTime() {
        assertEquals(1_800_000L, DailyTimeBudget.remainingMillis(60, 1_800_000L));
    }
    @Test public void clampsAtZeroWhenExhausted() {
        assertEquals(0L, DailyTimeBudget.remainingMillis(30, 1_800_000L));
        assertEquals(0L, DailyTimeBudget.remainingMillis(30, 2_000_000L));
    }
    @Test public void zeroMinutesMeansNoTimeAvailable() {
        assertTrue(DailyTimeBudget.isExhausted(0, 0L));
    }
    @Test public void negativeUsageIsTreatedAsZero() {
        assertEquals(600_000L, DailyTimeBudget.remainingMillis(10, -500L));
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsNegativeLimit() {
        DailyTimeBudget.remainingMillis(-1, 0L);
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsLimitOverTwentyFourHours() {
        DailyTimeBudget.remainingMillis(1441, 0L);
    }
    @Test public void websiteBudgetIsIndependentOfTheCombinedAppBudget() {
        assertEquals(20L * 60_000L, DailyTimeBudget.remainingWebsiteMillis(30, 10L * 60_000L));
        assertEquals(0L, DailyTimeBudget.remainingWebsiteMillis(30, 30L * 60_000L));
    }
    @Test(expected = IllegalArgumentException.class)
    public void rejectsDisabledWebsiteBudgetAsAnActiveLimit() {
        DailyTimeBudget.remainingWebsiteMillis(0, 0L);
    }
    @Test public void parentExtraTimeExtendsTheNormalDailyAllowance() {
        assertEquals(75L * 60_000L, DailyTimeBudget.remainingMillis(60, 15, 0L));
        assertEquals(15L * 60_000L, DailyTimeBudget.remainingMillis(60, 15, 60L * 60_000L));
    }
    @Test public void extraTimeIsAddedToExistingGrant() {
        assertEquals(45, DailyTimeBudget.addExtraTimeMinutes(30, 15));
    }
    @Test(expected = IllegalArgumentException.class)
    public void rejectsExtraTimeGrantBeyondDailyCap() {
        DailyTimeBudget.addExtraTimeMinutes(1_430, 15);
    }
    @Test public void extraTimeExpiresWhenLocalDateChanges() {
        assertEquals(45, DailyTimeBudget.extraTimeMinutesForDate("2026-12-28", "2026-12-28", 45));
        assertEquals(0, DailyTimeBudget.extraTimeMinutesForDate("2026-12-28", "2026-12-29", 45));
    }
    @Test public void corruptedStoredExtraTimeIsSafelyClamped() {
        assertEquals(1_440, DailyTimeBudget.extraTimeMinutesForDate("2026-12-28", "2026-12-28", 2_000));
        assertEquals(0, DailyTimeBudget.extraTimeMinutesForDate("2026-12-28", "2026-12-28", -5));
    }
    @Test public void combinesApprovedAppAndWebsiteUsage() {
        assertEquals(2_700_000L, DailyTimeBudget.totalUsedMillis(1_800_000L, 900_000L));
    }
    @Test public void clampsNegativeUsageComponents() {
        assertEquals(500L, DailyTimeBudget.totalUsedMillis(-100L, 500L));
    }
    @Test public void reportsExhaustion() {
        assertFalse(DailyTimeBudget.isExhausted(30, 1_799_999L));
        assertTrue(DailyTimeBudget.isExhausted(30, 1_800_000L));
    }
}
