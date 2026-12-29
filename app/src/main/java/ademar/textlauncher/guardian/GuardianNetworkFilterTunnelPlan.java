package ademar.textlauncher.guardian;

import java.util.Collections;
import java.util.List;

/**
 * Auditable, deliberately empty routing plan for the first VPN lifecycle test.
 * Changing this plan to include routes or DNS servers requires separate tests.
 */
public final class GuardianNetworkFilterTunnelPlan {
    private static final List<String> ROUTES = Collections.emptyList();
    private static final List<String> DNS_SERVERS = Collections.emptyList();

    private GuardianNetworkFilterTunnelPlan() {
    }

    public static String getInterfaceAddress() {
        return "10.77.0.1";
    }

    public static int getInterfacePrefixLength() {
        return 32;
    }

    public static List<String> getRoutes() {
        return ROUTES;
    }

    public static List<String> getDnsServers() {
        return DNS_SERVERS;
    }
}
