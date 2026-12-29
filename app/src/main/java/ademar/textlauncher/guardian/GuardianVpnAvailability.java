package ademar.textlauncher.guardian;

/**
 * Pure result mapping for the pre-start scan of active VPN transports.
 * A failed scan must never be treated as evidence that no VPN is running.
 */
public final class GuardianVpnAvailability {
    public enum State {
        ACTIVE,
        NONE,
        UNKNOWN
    }

    private GuardianVpnAvailability() {
    }

    public static State fromScanResult(boolean scanSucceeded, boolean vpnFound) {
        if (!scanSucceeded) {
            return State.UNKNOWN;
        }
        return vpnFound ? State.ACTIVE : State.NONE;
    }
}
