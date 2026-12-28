package ademar.textlauncher.guardian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class WebsiteAccessWindowTest {
    @Test
    public void daytimeWindowIncludesStartAndExcludesEnd() {
        int start = WebsiteAccessWindow.parseTime("07:00");
        int end = WebsiteAccessWindow.parseTime("19:00");

        assertTrue(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("07:00")));
        assertTrue(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("18:59")));
        assertFalse(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("19:00")));
        assertFalse(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("06:59")));
    }

    @Test
    public void overnightWindowCrossesMidnight() {
        int start = WebsiteAccessWindow.parseTime("19:00");
        int end = WebsiteAccessWindow.parseTime("07:00");

        assertTrue(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("19:00")));
        assertTrue(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("23:59")));
        assertTrue(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("00:00")));
        assertTrue(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("06:59")));
        assertFalse(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("07:00")));
        assertFalse(WebsiteAccessWindow.isAllowedAt(start, end, WebsiteAccessWindow.parseTime("12:00")));
    }

    @Test
    public void parsesAndFormatsStrictTwentyFourHourValues() {
        assertEquals(7 * 60 + 30, WebsiteAccessWindow.parseTime("07:30"));
        assertEquals("07:30", WebsiteAccessWindow.formatTime(7 * 60 + 30));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSingleDigitHour() {
        WebsiteAccessWindow.parseTime("7:30");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidMinute() {
        WebsiteAccessWindow.parseTime("07:60");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsAnEqualStartAndEndTime() {
        WebsiteAccessWindow.validate(8 * 60, 8 * 60);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsOutOfRangeMinutes() {
        WebsiteAccessWindow.isAllowedAt(0, 10, 1440);
    }
}
