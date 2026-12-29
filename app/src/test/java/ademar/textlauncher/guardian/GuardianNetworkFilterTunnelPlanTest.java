package ademar.textlauncher.guardian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class GuardianNetworkFilterTunnelPlanTest {
    @Test
    public void tunnelUsesOneLocalHostAddress() {
        assertEquals("10.77.0.1", GuardianNetworkFilterTunnelPlan.getInterfaceAddress());
        assertEquals(32, GuardianNetworkFilterTunnelPlan.getInterfacePrefixLength());
    }

    @Test
    public void noDestinationRoutesAreInstalled() {
        assertTrue(GuardianNetworkFilterTunnelPlan.getRoutes().isEmpty());
    }

    @Test
    public void noDnsServersAreInstalled() {
        assertTrue(GuardianNetworkFilterTunnelPlan.getDnsServers().isEmpty());
    }

    @Test
    public void thePlanCannotContainAFullTunnelRouteInThisStage() {
        assertTrue("The no-route prototype must not contain IPv4 or IPv6 default routes",
                !GuardianNetworkFilterTunnelPlan.getRoutes().contains("0.0.0.0/0")
                        && !GuardianNetworkFilterTunnelPlan.getRoutes().contains("::/0"));
    }
}
