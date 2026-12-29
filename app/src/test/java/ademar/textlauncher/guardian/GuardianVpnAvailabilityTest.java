package ademar.textlauncher.guardian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class GuardianVpnAvailabilityTest {
    @Test
    public void successfulScanWithVpnReportsActive() {
        assertEquals(GuardianVpnAvailability.State.ACTIVE,
                GuardianVpnAvailability.fromScanResult(true, true));
    }

    @Test
    public void successfulScanWithoutVpnReportsNone() {
        assertEquals(GuardianVpnAvailability.State.NONE,
                GuardianVpnAvailability.fromScanResult(true, false));
    }

    @Test
    public void failedScanReportsUnknownRatherThanNoVpn() {
        assertEquals(GuardianVpnAvailability.State.UNKNOWN,
                GuardianVpnAvailability.fromScanResult(false, false));
        assertEquals(GuardianVpnAvailability.State.UNKNOWN,
                GuardianVpnAvailability.fromScanResult(false, true));
    }
}
