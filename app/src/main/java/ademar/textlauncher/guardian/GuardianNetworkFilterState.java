package ademar.textlauncher.guardian;

/** Pure reconciliation rules for the persisted VPN status shown to a parent. */
public final class GuardianNetworkFilterState {
    public static final String OFF = "off";
    public static final String STARTING = "starting";
    public static final String ACTIVE = "active";
    public static final String STOPPING = "stopping";
    public static final String ERROR = "error";

    public static final long TRANSITION_TIMEOUT_MILLIS = 15_000L;

    private GuardianNetworkFilterState() {
    }

    /**
     * Reconciles a stored UI state with the service's current process status.
     * An active VPN cannot remain active if its service is gone. Pending states
     * are given a short grace period to avoid racing a newly requested start/stop.
     */
    public static String reconcile(
            String currentState, boolean serviceRunning, long stateAgeMillis) {
        if (currentState == null || currentState.trim().isEmpty()) {
            return OFF;
        }
        if (serviceRunning || OFF.equals(currentState) || ERROR.equals(currentState)) {
            return currentState;
        }
        if (ACTIVE.equals(currentState)) {
            return OFF;
        }
        if (STARTING.equals(currentState) || STOPPING.equals(currentState)) {
            return stateAgeMillis >= TRANSITION_TIMEOUT_MILLIS ? OFF : currentState;
        }
        return currentState;
    }
}
