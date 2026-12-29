# Little Guardian child-safety roadmap

This is a practical, staged roadmap. Accessibility, offline-first operation, clear parent recovery and emulator testing are requirements for every feature.

## Current foundation

- Parent PIN and local settings.
- Parent-approved app list and HTTPS learning-sites browser.
- Combined daily app-and-browser allowance, plus parent-granted extra time for today.
- Separate daily time limit for the built-in learning-sites browser.
- Parent-configured daily browser access hours, including overnight windows with local-time boundaries.
- Strict browser navigation checks, blocked downloads, denied site permissions and certificate-error rejection.
- Android 12 emulator/JVM tests are the first automated gate. No Device Owner provisioning on a personal device until recovery has been proven.

## First-run setup

- **Complete in the feature branch:** the seven-step first-run wizard, Home-role choice, next-boot hand-off, local draft recovery, explicit Usage Access round-trip, review and final save are implemented.
- Android 12/API 31 CI passed 32 instrumentation tests at normal font scale and the same 32 at 1.3× font scale in workflow run 52421696531. Coverage includes invalid PIN/host/time inputs, Usage Access denial and grant, reboot gating, persistence, duplicate Finish, recreation, rotation and accessibility checks.
- The wizard does not provision Device Owner or apply lockdown policies. Stronger device-management policies remain a separate, parent-initiated phase after rollback and recovery are tested.
- Real TalkBack, SandFly and eSpeak-NG speech interaction still requires manual testing on the Unisoc tablet; emulator success is not a substitute.

## Next feature batches

1. **Browser and internet boundaries**
   - Test HTTPS-only navigation, redirects, nested frames, deceptive hostnames, custom schemes, certificate failures, pop-ups, downloads and permission prompts.
   - Consider parent-selectable exact-host versus subdomain matching.
   - Extend the current daily browser-hours control to school-day/weekend-specific schedules and explicit daylight-saving/time-zone-change tests.

2. **Whole-device and per-app internet controls**
   - Prototype a local on-device network filter, with no remote server, account or traffic logging.
   - Test per-app allow/deny rules, daily network windows and quotas, DNS behaviour, IPv4/IPv6, reboot recovery and fail-safe behaviour.
   - Android uses a special VPN permission and only one active VPN service at a time in normal use. The app must explain this, ask explicitly, and never silently replace an existing VPN.
   - Do not claim that the browser whitelist controls traffic from other applications.

3. **Bedtime and routines**
   - Parent-configured quiet hours and school-day/weekend schedules.
   - A gentle warning before a limit, a clear “time is up” explanation, and a parent-approved exception.
   - Avoid interrupting screen-reader speech or cutting off accessibility functions.

4. **App and content safety**
   - Detect newly installed or updated apps; never auto-approve a new app.
   - Parent review before a new app becomes available.
   - Treat app-internal browsers, adverts, chat, user-generated content and external links as separate risks. A domain allowlist does not guarantee that every page on an approved service is child-appropriate.

5. **Recovery, privacy and parent visibility**
   - Local parent-readable history of changes, grants and blocked navigation (store only the minimum information needed).
   - Backup/restore tests, configuration survival after reboot and Android Settings round trips.
   - Keep essential system functions and accessibility services available; explicitly test emergency calling where the device supports it.
   - Make the parent recovery route obvious and verify it before stronger lockdown policies are enabled.

## Emulator test policy

Use the Android 12 API 31 emulator for repeatable UI, settings, browser-policy and lifecycle tests. Add test cases before adding stronger enforcement. Use network simulations and controlled local test endpoints rather than relying on public websites to be available in CI. Later, run Android 16 compatibility tests on the Moto G55 only after the Android 12 suite and recovery checks are green.

## Known boundary

The current browser controls and browser-only timer apply to Little Guardian's own WebView. They do not stop an approved app from using its own sockets, embedded browser or network service. Whole-device internet control is not implemented until the local network-filter prototype is built, permissioned and proven on the emulator.
