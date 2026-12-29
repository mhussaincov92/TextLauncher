package ademar.textlauncher.guardian;

import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.util.Collections;

/**
 * Shared, thread-safe resource decision for WebView and ServiceWorker callbacks.
 *
 * These callbacks execute away from the UI thread, so this class never touches
 * Views, Activities or Toasts. A null response means an approved request may load.
 */
final class GuardianWebResourcePolicy {
    private GuardianWebResourcePolicy() {
    }

    static WebResourceResponse intercept(
            String destination,
            boolean mainFrame,
            GuardianPreferences preferences) {
        if (isLocalResource(destination, mainFrame)) {
            return null;
        }
        if (preferences != null) {
            GuardianWebsiteNavigationPolicy.Decision decision =
                    GuardianWebsiteNavigationPolicy.evaluate(
                            destination,
                            preferences.getAllowedDomains(),
                            preferences.isWebsiteSubdomainsAllowed(),
                            preferences.isWebsiteAccessAllowedNow());
            if (decision == GuardianWebsiteNavigationPolicy.Decision.ALLOW) {
                return null;
            }
        }
        return blockedResponse();
    }

    private static boolean isLocalResource(String destination, boolean mainFrame) {
        if (destination == null) {
            return false;
        }
        if ("about:blank".equalsIgnoreCase(destination.trim())) {
            return true;
        }
        // Data URLs are allowed for embedded resources, never top-level pages.
        return !mainFrame && destination.regionMatches(true, 0, "data:", 0, 5);
    }

    private static WebResourceResponse blockedResponse() {
        return new WebResourceResponse(
                "text/plain",
                "UTF-8",
                403,
                "Forbidden",
                Collections.singletonMap("Cache-Control", "no-store"),
                new ByteArrayInputStream(new byte[0]));
    }
}
