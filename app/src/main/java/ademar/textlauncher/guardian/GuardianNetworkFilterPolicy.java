package ademar.textlauncher.guardian;

import java.util.Set;

/**
 * Pure, side-effect-free decision model for future per-app VPN rules.
 *
 * This class does not inspect packets, start a VPN, or change device traffic.
 * A live packet handler must obtain a trustworthy UID before using this model.
 */
public final class GuardianNetworkFilterPolicy {
    public enum Protocol {
        TCP,
        UDP,
        OTHER
    }

    public enum Decision {
        ALLOW,
        DENY,
        NO_EXPLICIT_RULE,
        UNKNOWN_UID,
        ATTRIBUTION_UNAVAILABLE,
        UNSUPPORTED_PROTOCOL
    }

    private GuardianNetworkFilterPolicy() {
    }

    /**
     * Evaluates only explicit UID rules. An absent rule is deliberately not
     * treated as allow or deny: a parent-facing default policy must be chosen
     * and tested before this model is connected to a live tunnel.
     *
     * Deny rules take precedence if a UID accidentally appears in both sets.
     * Null rule sets are treated as empty and are never modified.
     */
    public static Decision evaluate(
            Protocol protocol,
            int uid,
            boolean uidAttributionAvailable,
            Set<Integer> allowedUids,
            Set<Integer> deniedUids) {
        if (protocol == null || protocol == Protocol.OTHER) {
            return Decision.UNSUPPORTED_PROTOCOL;
        }
        if (!uidAttributionAvailable) {
            return Decision.ATTRIBUTION_UNAVAILABLE;
        }
        if (uid < 0) {
            return Decision.UNKNOWN_UID;
        }
        if (deniedUids != null && deniedUids.contains(uid)) {
            return Decision.DENY;
        }
        if (allowedUids != null && allowedUids.contains(uid)) {
            return Decision.ALLOW;
        }
        return Decision.NO_EXPLICIT_RULE;
    }
}
