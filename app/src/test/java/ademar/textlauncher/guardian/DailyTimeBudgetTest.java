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
