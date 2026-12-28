package ademar.textlauncher.guardian;

/** Daily local-time window for access to the built-in learning-sites browser. */
public final class WebsiteAccessWindow {
    private static final int MINUTES_PER_DAY = 24 * 60;

    private WebsiteAccessWindow() {
    }

    public static void validate(int startMinutes, int endMinutes) {
        if (startMinutes < 0 || startMinutes >= MINUTES_PER_DAY
                || endMinutes < 0 || endMinutes >= MINUTES_PER_DAY) {
            throw new IllegalArgumentException("Website access times must be within one local day");
        }
        if (startMinutes == endMinutes) {
            throw new IllegalArgumentException("Website access start and end times must differ");
        }
    }

    /**
     * The start is inclusive and the end is exclusive. When the end is earlier
     * than the start, the allowed interval crosses local midnight.
     */
    public static boolean isAllowedAt(int startMinutes, int endMinutes, int currentMinutes) {
        validate(startMinutes, endMinutes);
        if (currentMinutes < 0 || currentMinutes >= MINUTES_PER_DAY) {
            throw new IllegalArgumentException("Current time must be within one local day");
        }
        if (startMinutes < endMinutes) {
            return currentMinutes >= startMinutes && currentMinutes < endMinutes;
        }
        return currentMinutes >= startMinutes || currentMinutes < endMinutes;
    }

    /** Parses a strict 24-hour HH:mm value for parent settings. */
    public static int parseTime(String value) {
        if (value == null || !value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw new IllegalArgumentException("Time must use 24-hour HH:mm format");
        }
        int hours = Integer.parseInt(value.substring(0, 2));
        int minutes = Integer.parseInt(value.substring(3, 5));
        return hours * 60 + minutes;
    }

    public static String formatTime(int minutesOfDay) {
        if (minutesOfDay < 0 || minutesOfDay >= MINUTES_PER_DAY) {
            throw new IllegalArgumentException("Time must be within one local day");
        }
        int hours = minutesOfDay / 60;
        int minutes = minutesOfDay % 60;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", hours, minutes);
    }
}
