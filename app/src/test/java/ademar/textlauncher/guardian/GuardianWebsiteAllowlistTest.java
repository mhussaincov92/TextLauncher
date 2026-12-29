package ademar.textlauncher.guardian;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GuardianWebsiteAllowlistTest {
    @Test public void allowsExactApprovedHost() {
        assertTrue(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk/lesson", Collections.singleton("school.example.co.uk")));
    }
    @Test public void allowsSubdomains() {
        assertTrue(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://www.school.example.co.uk", Collections.singleton("school.example.co.uk")));
    }
    @Test public void rejectsLookalikeSuffix() {
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk.attacker.test", Collections.singleton("school.example.co.uk")));
    }
    @Test public void rejectsUnapprovedHost() {
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://example.org", Collections.singleton("school.example.co.uk")));
    }
    @Test public void rejectsHttpAndNonWebSchemes() {
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "http://school.example.co.uk", Collections.singleton("school.example.co.uk")));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "javascript:alert(1)", Collections.singleton("school.example.co.uk")));
    }
    @Test public void rejectsCredentialsAndUnexpectedPorts() {
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk@attacker.test", Collections.singleton("school.example.co.uk")));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk:8443", Collections.singleton("school.example.co.uk")));
    }
    @Test public void normalizesCaseAndTrailingDot() {
        assertTrue(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://WWW.SCHOOL.EXAMPLE.CO.UK./", Collections.singleton("school.example.co.uk")));
    }
    @Test public void rejectsHostnamesWithTrailingPortOrUserInformationInConfig() {
        assertNull(GuardianWebsiteAllowlist.normalizeDomain("school.example.co.uk:443"));
        assertNull(GuardianWebsiteAllowlist.normalizeDomain("user@school.example.co.uk"));
        assertNull(GuardianWebsiteAllowlist.normalizeDomain("school.example.co.uk/path"));
    }

    @Test public void rejectsAppLaunchSchemesAndLocalFiles() {
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "intent://settings#Intent;scheme=android-app;end", Collections.singleton("school.example.co.uk")));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "file:///sdcard/child-content.html", Collections.singleton("school.example.co.uk")));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "content://com.example.provider/item/1", Collections.singleton("school.example.co.uk")));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "data:text/html,hello", Collections.singleton("school.example.co.uk")));
    }

    @Test public void rejectsUnexpectedHighAndLowPorts() {
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk:80", Collections.singleton("school.example.co.uk")));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk:444", Collections.singleton("school.example.co.uk")));
    }

    @Test public void exactHostModeRejectsAllSubdomains() {
        assertTrue(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk/lesson",
                Collections.singleton("school.example.co.uk"),
                false));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://www.school.example.co.uk/lesson",
                Collections.singleton("school.example.co.uk"),
                false));
    }

    @Test public void subdomainModeDoesNotAllowLookalikeSuffixes() {
        assertTrue(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://classroom.school.example.co.uk/",
                Collections.singleton("school.example.co.uk"),
                true));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://school.example.co.uk.attacker.test/",
                Collections.singleton("school.example.co.uk"),
                true));
    }

    @Test public void rejectsUnsafeConfigurationEntries() {
        assertNull(GuardianWebsiteAllowlist.normalizeDomain("*.example.com"));
        assertNull(GuardianWebsiteAllowlist.normalizeDomain("https://example.com"));
        assertFalse(GuardianWebsiteAllowlist.isAllowedHttpsNavigation(
                "https://example.com", Arrays.asList("*.example.com", "https://example.com")));
    }
}
