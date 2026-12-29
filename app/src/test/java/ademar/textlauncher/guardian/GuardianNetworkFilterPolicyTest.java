package ademar.textlauncher.guardian;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;

public final class GuardianNetworkFilterPolicyTest {
    private static final int APP_UID = 10234;

    @Test
    public void explicitlyAllowedTcpUidIsAllowed() {
        assertEquals(GuardianNetworkFilterPolicy.Decision.ALLOW,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.TCP,
                        APP_UID, true, Collections.singleton(APP_UID),
                        Collections.<Integer>emptySet()));
    }

    @Test
    public void explicitlyAllowedUdpUidIsAllowed() {
        assertEquals(GuardianNetworkFilterPolicy.Decision.ALLOW,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.UDP,
                        APP_UID, true, Collections.singleton(APP_UID),
                        Collections.<Integer>emptySet()));
    }

    @Test
    public void explicitDenyTakesPrecedenceOverAnAccidentalAllowConflict() {
        Set<Integer> allowed = Collections.singleton(APP_UID);
        Set<Integer> denied = Collections.singleton(APP_UID);

        assertEquals(GuardianNetworkFilterPolicy.Decision.DENY,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.TCP,
                        APP_UID, true, allowed, denied));
    }

    @Test
    public void invalidUidIsNeverMatchedAgainstRules() {
        assertEquals(GuardianNetworkFilterPolicy.Decision.UNKNOWN_UID,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.UDP,
                        -1, true, Collections.singleton(-1),
                        Collections.<Integer>emptySet()));
    }

    @Test
    public void unavailableUidAttributionIsNotMistakenForAnUnknownAppRule() {
        assertEquals(GuardianNetworkFilterPolicy.Decision.ATTRIBUTION_UNAVAILABLE,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.TCP,
                        APP_UID, false, Collections.singleton(APP_UID),
                        Collections.<Integer>emptySet()));
    }

    @Test
    public void unsupportedProtocolIsReportedBeforeUidPolicyIsEvaluated() {
        assertEquals(GuardianNetworkFilterPolicy.Decision.UNSUPPORTED_PROTOCOL,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.OTHER,
                        APP_UID, true, Collections.singleton(APP_UID),
                        Collections.<Integer>emptySet()));
        assertEquals(GuardianNetworkFilterPolicy.Decision.UNSUPPORTED_PROTOCOL,
                GuardianNetworkFilterPolicy.evaluate(
                        null, APP_UID, true, Collections.<Integer>emptySet(),
                        Collections.<Integer>emptySet()));
    }

    @Test
    public void uidWithoutAnExplicitRuleRemainsUnresolved() {
        assertEquals(GuardianNetworkFilterPolicy.Decision.NO_EXPLICIT_RULE,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.UDP,
                        APP_UID, true, Collections.<Integer>emptySet(),
                        Collections.<Integer>emptySet()));
    }

    @Test
    public void nullRuleSetsAreSafeAndInputsAreNotModified() {
        Set<Integer> allowed = new HashSet<>(Collections.singleton(APP_UID));
        Set<Integer> denied = new HashSet<>();
        assertEquals(GuardianNetworkFilterPolicy.Decision.ALLOW,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.TCP,
                        APP_UID, true, allowed, denied));
        assertEquals(1, allowed.size());
        assertEquals(0, denied.size());
        assertEquals(GuardianNetworkFilterPolicy.Decision.NO_EXPLICIT_RULE,
                GuardianNetworkFilterPolicy.evaluate(
                        GuardianNetworkFilterPolicy.Protocol.TCP,
                        APP_UID, true, null, null));
    }
}
