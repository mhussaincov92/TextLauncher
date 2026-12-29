package ademar.textlauncher.guardian;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;

public final class GuardianWebsiteNavigationPolicyTest {
    private static final String APPROVED = "school.example.org";

    @Test
    public void approvedHttpsHostPassesWhenHoursAreOpen() {
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.ALLOW,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "https://school.example.org/lesson",
                        Collections.singleton(APPROVED), true, true));
    }

    @Test
    public void approvedSubdomainPassesOnlyWhenSubdomainsAreEnabled() {
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.ALLOW,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "https://class.school.example.org/",
                        Collections.singleton(APPROVED), true, true));
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.BLOCK_NOT_APPROVED,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "https://class.school.example.org/",
                        Collections.singleton(APPROVED), false, true));
    }

    @Test
    public void closedAccessHoursBlockEvenAnApprovedHost() {
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.BLOCK_ACCESS_HOURS,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "https://school.example.org/lesson",
                        Collections.singleton(APPROVED), true, false));
    }

    @Test
    public void internalBlankPageCanAlwaysBeUsedToClearTheWebView() {
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.ALLOW,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "about:blank",
                        Collections.singleton(APPROVED), false, false));
    }

    @Test
    public void httpCustomSchemesAndUnapprovedRedirectDestinationsAreBlocked() {
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.BLOCK_NOT_APPROVED,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "http://school.example.org/",
                        Collections.singleton(APPROVED), true, true));
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.BLOCK_NOT_APPROVED,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "intent://settings#Intent;end",
                        Collections.singleton(APPROVED), true, true));
        assertEquals(GuardianWebsiteNavigationPolicy.Decision.BLOCK_NOT_APPROVED,
                GuardianWebsiteNavigationPolicy.evaluate(
                        "https://attacker.test/redirect",
                        Collections.singleton(APPROVED), true, true));
    }
}