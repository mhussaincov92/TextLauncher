# Learning-sites browser boundary test plan

This phase hardens the built-in learning browser only. It is not a whole-device network filter.

## Policy rules

- Every navigated destination must be HTTPS, have no embedded user information, use the default HTTPS port, and match a parent-approved host.
- Parents choose either exact-host matching or host-plus-subdomains matching. Legacy installations retain the existing subdomain-allowed behaviour until changed by a parent.
- Main-frame, frame and redirect navigation use the same decision function.
- When the parent-approved local-time window is closed, all external navigation is denied through both WebView callback overloads. Internal about:blank remains allowed so the app can clear a blocked document.
- SSL certificate errors are cancelled. Web permissions, geolocation, pop-ups and downloads remain denied. Local file/content access and mixed content remain disabled.

## Automated coverage

JVM tests cover exact/subdomain decisions, deceptive suffixes, unsafe schemes, ports, blank-page handling and closed-window decisions.

Android 12 instrumentation tests exercise both callback overloads with synthetic WebResourceRequest instances (including frames and redirects), verify WebView settings, verify permission/geolocation/popup denial and verify SSL cancellation. Tests use local in-memory objects; no public website is fetched.

## Important limitations

An approved host can still serve adverts, scripts, chat, user-generated content or external resources. The browser host allowlist is not a content-classification system and does not control networking performed by other apps. Whole-device/per-app network filtering is a separate future VPN-based feature requiring explicit parent permission.
