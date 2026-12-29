package ademar.textlauncher.guardian;

import java.net.IDN;
import java.net.URI;
import java.util.Collection;
import java.util.Locale;

/** HTTPS host policy for the future built-in learning-sites browser. */
public final class GuardianWebsiteAllowlist {
    private GuardianWebsiteAllowlist() {
    }

    public static String normalizeDomain(String input) {
        if (input == null) return null;
        String candidate = input.trim().toLowerCase(Locale.ROOT);
        if (candidate.isEmpty()
                || candidate.contains("://")
                || candidate.contains("/")
                || candidate.contains(":")
                || candidate.contains("@")
                || candidate.contains("?")
                || candidate.contains("#")
                || candidate.contains("*")) {
            return null;
        }
        if (candidate.endsWith(".")) candidate = candidate.substring(0, candidate.length() - 1);
        if (candidate.isEmpty() || candidate.startsWith(".") || candidate.contains("..")) return null;

        final String ascii;
        try {
            ascii = IDN.toASCII(candidate, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            return null;
        }

        if (ascii.length() > 253 || ascii.indexOf('.') < 1 || ascii.matches("[0-9.]+")) return null;
        String[] labels = ascii.split("\\.");
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63
                    || label.startsWith("-") || label.endsWith("-")) return null;
        }
        return ascii;
    }

    /**
     * Checks a browser navigation destination. Approved domains include their
     * subdomains, but not lookalike suffixes such as allowed.example.attacker.
     * The WebView applies this policy to main-frame and frame navigations.
     */
    public static boolean isAllowedHttpsNavigation(String address, Collection<String> allowedDomains) {
        return isAllowedHttpsNavigation(address, allowedDomains, true);
    }

    /** When allowSubdomains is false, only an exact hostname match is allowed. */
    public static boolean isAllowedHttpsNavigation(
            String address,
            Collection<String> allowedDomains,
            boolean allowSubdomains) {
        if (address == null || allowedDomains == null || allowedDomains.isEmpty()) return false;
        final URI uri;
        try {
            uri = new URI(address);
        } catch (Exception exception) {
            return false;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null
                || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) return false;

        String host = normalizeDomain(uri.getHost());
        if (host == null) return false;
        for (String entry : allowedDomains) {
            String allowed = normalizeDomain(entry);
            if (allowed != null
                    && (host.equals(allowed) || (allowSubdomains && host.endsWith("." + allowed)))) {
                return true;
            }
        }
        return false;
    }
}
