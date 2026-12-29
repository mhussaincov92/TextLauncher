package ademar.textlauncher.guardian;

import java.util.Collection;

/** Shared browser navigation decision for main-frame, frame and redirect paths. */
public final class GuardianWebsiteNavigationPolicy {
    public enum Decision {
        ALLOW,
        BLOCK_ACCESS_HOURS,
        BLOCK_NOT_APPROVED
    }

    private GuardianWebsiteNavigationPolicy() {
    }

    public static Decision evaluate(
            String destination,
            Collection<String> approvedDomains,
            boolean allowSubdomains,
            boolean accessAllowedNow) {
        // The app uses about:blank internally to clear blocked or closed pages.
        if (destination != null && "about:blank".equalsIgnoreCase(destination)) {
            return Decision.ALLOW;
        }
        if (!accessAllowedNow) {
            return Decision.BLOCK_ACCESS_HOURS;
        }
        if (!GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                destination, approvedDomains, allowSubdomains)) {
            return Decision.BLOCK_NOT_APPROVED;
        }
        return Decision.ALLOW;
    }
}