# Little Guardian

A local-first child-mode launcher derived from the lightweight Text Launcher project.

Primary test device: Unisoc M7152P_EEA, Android 12 (API 31), 32-bit ARM userspace.

## First-version scope

- Plain text launcher showing only parent-approved apps.
- A short parent-approved list of learning apps and one or two games.
- A built-in learning-sites browser with an HTTPS host allowlist.
- Daily time allowance for child-mode apps and sites.
- PIN-protected parent settings.
- Local configuration only: no account, cloud service, subscription, advertising, location tracking, or remote monitoring.

## Current branch status

This branch now includes first-run parent PIN setup (salted PBKDF2 hash and short lockout after repeated failures), parent app approval, an HTTPS learning-sites browser, and the initial Device Owner foundations.

Daily time measurement uses Android Usage Access for approved apps and records time spent in the built-in learning-sites browser. Parents can grant additional minutes from PIN-protected controls; grants add to the normal daily allowance, accumulate up to 24 extra hours per local day, and expire automatically at the next local midnight. A separate optional daily learning-browser limit can also stop browsing without changing the ordinary app allowance; that browser-only timer does not require Usage Access. When Device Owner is active and the parent explicitly starts child mode, a visible foreground service checks the allowance and suspends approved apps when it is exhausted. Usage Access is a separate Android Settings grant; declaring the permission does not grant it. Device Owner policies are not activated automatically by installation. The parent can pause child mode from the PIN-protected parent screen. Pausing unsuspends approved apps, lifts temporary user restrictions, restores the status bar and exits Lock Task while retaining Device Owner. This is the normal parent recovery route.

Removing Device Owner itself is different: Android documents clearDeviceOwnerApp as deprecated and intended for testing, with only best-effort cleanup of previously applied policies; Android recommends a factory reset to remove Device Owner safely. Do not assume a no-wipe uninstall path. We will not provision Device Owner on the tablet until the pause/recovery behavior has been tested on an Android 12 emulator and then verified on the actual Unisoc device.

## Separate install identity

The original launcher is installed as 'ademar.textlauncher'. This fork builds as 'com.localguardian.littleguardian' so the demo can be installed beside the original launcher without an APK signature conflict. The existing launcher remains untouched.

## Build

Run './gradlew testDebugUnitTest assembleDebug'. The installable debug APK is written to 'app/build/outputs/apk/debug/app-debug.apk'. GitHub Actions also publishes it as an artifact.

## Performance on the Unisoc Android 12 tablet

The app is intentionally text-first: no remote content, analytics SDK, animated backgrounds or icon-heavy launcher grid. The usage monitor now processes new UsageStats events incrementally after its initial daily history check, caches installed speech/accessibility provider packages briefly, and stops its foreground service when the combined daily app timer is disabled. The app list keeps a precomputed visible list so row access does not repeatedly scan the full list.

These changes reduce Little Guardian's own avoidable work. They cannot repair slow firmware, a busy Android system or weak storage/CPU in the tablet. Performance claims still require measurements on the actual Unisoc device, especially memory use, startup-to-first-focus time, TalkBack speech latency and idle battery drain.

See docs/PERFORMANCE-PLAN.md for the measurement plan and docs/RELEASE-READINESS.md for the current release gates.

## Accessibility and speech

Accessibility is a release requirement. The child launcher has an explicit Parent controls button, labelled search and app-list controls, a scrollable parent screen, and Android settings shortcuts for Accessibility and Text-to-speech. Child-mode Device Owner policy clears the accessibility-service allowlist restriction so TalkBack, SandFly and other chosen services remain permitted. Installed Android TTS engines and accessibility-service packages are also discovered at runtime and excluded from app approval, usage accounting and app-suspension requests.

eSpeak-NG is a Text-to-speech engine rather than a screen reader. Little Guardian does not change the selected engine; a parent can test the current Android TTS engine from parent controls. An Android 12 emulator test enables Espresso AccessibilityChecks and verifies the key launcher and parent controls. Real TalkBack/SandFly/eSpeak-NG checks remain a required manual release gate.

See docs/ACCESSIBILITY-TEST-PLAN.md.

## Website and application policy

Parent entries are hostnames (for example, school.example.org), not complete URLs. Each approved host also allows its subdomains. The built-in learning-sites browser checks navigation from the main page and embedded frames against the HTTPS host allowlist, blocks unexpected ports and non-web schemes, blocks redirects that escape the list, cancels certificate errors, denies site permission and location requests, disables pop-up windows, and blocks downloads. Mixed content, local-file access and content-provider access are disabled. Ordinary page resources such as scripts, fonts, images and CDNs may still load, so a parent-approved site can still contact services it embeds.

Parents can optionally set a separate daily learning-browser allowance. It is counted locally using elapsed time while the browser is foregrounded, checked every five seconds, and reset using the device's local calendar date. The existing combined daily allowance still counts approved-app foreground time plus browser time. Parents can also set daily local-time access hours for the built-in browser, including windows that cross midnight; the start is included and the end is excluded. Both controls affect only Little Guardian's own browser.

This is not a device-wide network firewall. An approved learning/game app may use its own internet connection, embedded browser or video service, outside the learning-browser whitelist and browser-only timer. Whole-device or per-app internet filtering is a separate future local-only network-control feature; it must be tested with Android's VPN permissions and must not silently displace another VPN. Parents should only approve apps whose built-in content and network use are suitable.

## Device Owner safety

A Device Owner can prevent normal uninstall and restrict Settings, navigation, notifications, and the power menu. Before provisioning, the project must have a working parent recovery / disable-protection route and a time tracker tested across app switches, screen-off, reboot, and local midnight.

Do not run the dpm set-device-owner command on the tablet until those pieces have been implemented and verified. Factory reset/recovery access and hardware-level forced shutdown cannot be guaranteed against by an ordinary launcher.

## Upstream

The original Text Launcher code and MIT licence notice are retained. Child-mode and device-management additions are maintained in this fork.
