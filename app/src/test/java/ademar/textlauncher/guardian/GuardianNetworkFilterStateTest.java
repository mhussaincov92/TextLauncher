package ademar.textlauncher.guardian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class GuardianNetworkFilterStateTest {
    @Test
    public void missingStatusDefaultsToOff() {
        assertEquals(GuardianNetworkFilterState.OFF,
                GuardianNetworkFilterState.reconcile(null, false, 0L));
        assertEquals(GuardianNetworkFilterState.OFF,
                GuardianNetworkFilterState.reconcile("  ", false, 0L));
    }

    @Test
    public void activeStatusIsClearedWhenServiceHasDied() {
        assertEquals(GuardianNetworkFilterState.OFF,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.ACTIVE, false, 0L));
    }

    @Test
    public void activeStatusIsPreservedWhileServiceIsRunning() {
        assertEquals(GuardianNetworkFilterState.ACTIVE,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.ACTIVE, true, 60_000L));
    }

    @Test
    public void recentStartingStateGetsGracePeriod() {
        assertEquals(GuardianNetworkFilterState.STARTING,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.STARTING, false,
                        GuardianNetworkFilterState.TRANSITION_TIMEOUT_MILLIS - 1L));
    }

    @Test
    public void abandonedStartingStateExpires() {
        assertEquals(GuardianNetworkFilterState.OFF,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.STARTING, false,
                        GuardianNetworkFilterState.TRANSITION_TIMEOUT_MILLIS));
    }

    @Test
    public void recentStoppingStateGetsGracePeriod() {
        assertEquals(GuardianNetworkFilterState.STOPPING,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.STOPPING, false, 1_000L));
    }

    @Test
    public void abandonedStoppingStateExpires() {
        assertEquals(GuardianNetworkFilterState.OFF,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.STOPPING, false,
                        GuardianNetworkFilterState.TRANSITION_TIMEOUT_MILLIS + 1L));
    }

    @Test
    public void explicitErrorRemainsVisibleUntilAUserRetries() {
        assertEquals(GuardianNetworkFilterState.ERROR,
                GuardianNetworkFilterState.reconcile(
                        GuardianNetworkFilterState.ERROR, false, Long.MAX_VALUE));
    }

    @Test
    public void unknownStatusesAreNotSilentlyRewritten() {
        assertEquals("unexpected",
                GuardianNetworkFilterState.reconcile("unexpected", false, Long.MAX_VALUE));
    }
}
