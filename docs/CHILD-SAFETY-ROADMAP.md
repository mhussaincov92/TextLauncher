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

- **Implemented in the feature branch:** the seven-step first-run wizard, Home-role choice, next-boot hand-off, local draft recovery, explicit Usage Access round-trip, review and final save.
- Workflow run 52421696531 passed 32 instrumentation tests at normal font scale and the same 32 at 1.3× font scale.
- A later 37-test run (52424230346) built the app and passed compilation/JVM tests but had 17 Espresso `RootViewWithoutFocusException` failures. The failed roots all reported `has-window-focus=false`; they did not expose 17 distinct product assertions failing.
- Test execution now uses Android Test Orchestrator 1.6.1 with app-data clearing between test invocations. The workflow also uploads instrumentation reports even when UI tests fail. The orchestrated run still needs to pass at both font scales before the focus issue is marked resolved.
- The wizard does not provision Device Owner or apply lockdown policies. Stronger device-management policies remain a separate, parent-initiated phase after rollback and recovery are tested.
- Real TalkBack, SandFly and eSpeak-NG speech interaction still requires manual testing on the Unisoc tablet; emulator success is not a substitute.

## Next feature batches

1. **Browser and internet boundaries**
   - WebView navigation, direct resource requests and ServiceWorkerClient requests enforce the parent-selected HTTPS host list, including subresources, worker fetches and POST navigations. Service-worker file/content access is disabled. External images, scripts and frames must use approved hosts too.
   - Remaining browser work includes school-day/weekend access schedules and daylight-saving/time-zone-change tests.
   - WebView's interception APIs report the initial URL of a redirecting resource, not every subsequent redirect. Chromium also documents edge cases where `shouldInterceptRequest()` does not run or lacks enough metadata. Treat this as defence-in-depth, not a complete browser firewall or network boundary; retain the user-facing limitation and validate the known cases with tests.
   - Keep browser-only policy clearly separate from device-wide network filtering.

2. **Whole-device and per-app internet controls — current development area**
   - The first VPN lifecycle slice is implemented on the feature branch: parent-only explanation, Android VPN consent, empty explicit destination-route/DNS configuration, visible foreground notification, explicit Stop, revoke cleanup and active-VPN detection. The app declares ACCESS_NETWORK_STATE and fails closed if its scan cannot be completed.
   - Parent controls now report Android 13+ notification permission, app-wide notification availability and both Little Guardian notification-channel states. The parent can request permission or open app notification settings; denying notification permission does not automatically disable the VPN or usage monitor.
   - Run #72 passed the notification-controls UI and manifest checks on the Android 12 emulator. Android 12 verifies the parent UI and app notification state; the Android 13+ runtime permission prompt still needs an Android 16 hardware check.
   - Run #63 passed compilation/JVM tests but failed one Android routing assertion: an empty VPN app allow-list meant Android could include all apps. Stage 0 was corrected to explicitly allow-list Little Guardian alone.
   - Run #64 passed compilation, JVM tests and APK assembly; 41 of 42 Android instrumentation tests passed. The remaining assertion used a second Context/package label from the instrumentation invocation, which was not a reliable independent-app routing test. A separate test APK with its own Android UID is used for the check over IPC.
   - Runs #65 and #67 confirmed that the helper APK installs but the bind attempt from the instrumentation context is rejected. The test now binds through the target app context, with helper-package visibility declared only in the debug application manifest. This keeps the release manifest clean.
   - Run #71 passed all 45 Android instrumentation tests at both configured font scales. This includes the genuine separate-UID probe confirming that a non-allow-listed app retains internet-capable system networking while Little Guardian's empty VPN is active.
   - The next Android regression batch adds a force-stop recovery check and exercises the notification's own Stop action; its result is pending the next automatic CI run.
   - The VPN test-only helper APK is a separate Gradle application module, installed automatically before instrumentation. It is not included in Little Guardian's main or release APK.
   - Android 12 emulator logcat shows the system adding an internal `::/0 unreachable` safety route; Little Guardian itself configures no internet destination routes and no DNS servers.
   - Run #60 compiled and assembled the app, but Android test compilation failed because the new ACCESS_NETWORK_STATE and unknown-VPN assertions lacked a static JUnit `assertEquals` import. The test import is corrected in the next source revision.
   - Run #60 exposed a missing static JUnit `assertEquals` import in the accessibility test; the import was added. Run #61 then exposed an AAPT2 resource-string parse error in two new explanatory sentences; the wording was simplified to avoid apostrophe escaping ambiguity.
   - The Activity now imports and uses the pure VPN-availability decision class. The service establishes its TUN before requesting Android 14's active-VPN foreground-service exemption; failure to promote closes the TUN.
   - Parent UI status now reconciles the saved VPN state with the running service. A dead service cannot continue to be announced as ACTIVE; abandoned STARTING/STOPPING states expire after a 15-second grace period. This does not restart the VPN or alter routing.
   - The prototype declares itself not eligible for always-on VPN and never starts on boot. The boot receiver clears stale saved VPN status to OFF while preserving the first-run wizard reboot signal. The empty Stage 0 VPN is allow-listed for Little Guardian alone; all other apps must bypass it. It does not inspect packets, forward traffic or apply filtering rules.
   - The test tunnel setup is guarded by JVM assertions that its route and DNS lists remain empty; instrumentation checks the protected service declaration, the ACCESS_NETWORK_STATE permission, fail-closed VPN-state handling, accessible consent explanation, Android VPN consent/start/Stop lifecycle and different-UID app bypass.
   - Run #55 completed with 39/40 instrumentation checks passing. The one failure was a test-query mismatch: MATCH_DEFAULT_ONLY hid the service because its VPN intent filter correctly has no DEFAULT category. The service registration remains protected by BIND_VPN_SERVICE; the test now queries using GET_META_DATA without DEFAULT-only filtering.
   - Next, validate revoke and ordinary connectivity restoration on Android 12 emulator, then Android 9 hardware (S4 mini) and Android 16 hardware (Moto G55) before adding any packet reader.
   - No remote server, account, cloud resolver or traffic-history collection.
   - Investigate per-app TCP/UDP owner mapping with `ConnectivityManager.getConnectionOwnerUid()` (Android 10/API 29+). It only supports TCP and UDP and only works for the active VpnService; unknown UIDs and unsupported protocols must have an explicit, tested policy.
   - Pure JVM policy evaluator added in this batch: tests explicit allow/deny, deny precedence, no explicit rule, unknown UID, unsupported protocol and unavailable UID attribution. It is not wired into a VPN or live network traffic.
   - Design DNS handling separately. Cover normal DNS, DNS-over-TLS, DNS-over-HTTPS, IPv4, IPv6, and DNS failure behaviour; do not claim domain blocking from a UID-only firewall.
   - Add per-app allow/deny decisions, daily network windows and byte quotas only after packet ownership and accounting are proven.
   - Protect Little Guardian's own service sockets against routing loops. Do not interrupt TalkBack, SandFly, eSpeak-NG, emergency calling or essential system connectivity.
   - Never silently replace an existing VPN. Explain Android's one-active-VPN constraint and require the parent's explicit confirmation through Android's VPN consent flow.
   - Do not enable always-on VPN, lockdown, auto-start after reboot or fail-closed device-wide policy in this prototype. Prove manual stop/revoke and network restoration first.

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

Use the Android 12 API 31 emulator for repeatable UI, settings, browser-policy and lifecycle tests. Add test cases before adding stronger enforcement. Use network simulations and controlled local test endpoints rather than relying on public websites to be available in CI. After the Android 12 suite and recovery checks are green, use the S4 mini running Pixel Experience Android 9 (API 28) for legacy VPN consent, app allow-list, notification and stop/revoke checks, then the Moto G55 on Android 16 for modern-device checks. Android 9 is below API 29, so it cannot validate `getConnectionOwnerUid()`-based TCP/UDP attribution.

## Known boundary

The current browser controls and browser-only timer apply to Little Guardian's own WebView. They do not stop an approved app from using its own sockets, embedded browser or network service. Whole-device internet control is not implemented until the local network-filter prototype is built, permissioned and proven on the emulator.


## Adversarial-use and recovery gate

See [ADVERSARIAL-USE-AND-RECOVERY.md](ADVERSARIAL-USE-AND-RECOVERY.md) for the threat model, normal-use ladder, and red-team checklist.

Current recovery changes on this branch:
- Device Owner activation and rollback now use a synchronous write-ahead state marker. A process killed between Android policy calls is detected on the next app launch and triggers rollback before the child screen or first-run wizard is shown.
- Parent controls now have a clearly labelled **Restore normal phone use** action. It stops the local usage monitor and requests that the experimental VPN stop, then independently removes each kiosk policy and opens Android Home settings only when rollback succeeds.
- Failed rollback remains visible and leaves **Retry safe recovery** available.
- Setup preparation, restart guidance, and the wizard welcome page now provide a confirmed cancel route. It clears the setup boot trigger and drafts, keeps the existing PIN, and opens Android Home settings.
- Device Owner Lock Task now retains the Android Global Actions power menu. Child-mode policy must not suppress the physical power-off/restart route.

Validation state: the recovery work is now covered by successful automatic workflow run #84 on commit `23a48d5`. The Android 12 emulator passed all 55 instrumentation tests at the default font scale and all 55 again at font scale 1.3. The build also uploaded the debug APK and instrumentation reports. The force-stop acceptance check remains host-driven / physical-device work because an in-process instrumentation test cannot force-stop its own runner.

**Important blocker:** the in-app recovery button still requires the parent's PIN. There is no independent offline recovery credential connected to the app yet. Do not provision Device Owner on an everyday family device until a separate, parent-held recovery method is implemented and physically tested. The ordinary preview mode remains the safe test mode for the S4 mini and Moto G55 until then.

## Parent-held offline recovery key — current next development area

The installation decision is recorded in [PARENT-KEY-INSTALL-EXPERIENCE.md](PARENT-KEY-INSTALL-EXPERIENCE.md): use one Android APK with two roles (Child's device / Parent's phone), rather than a separately listed companion product. The parent role must never request Home, Device Owner, Usage Access or VPN setup. Dynamic QR approval still requires signing software on the parent phone; its ordinary camera alone cannot sign a request. iPhone support is a separate future platform task. Android 11+ supports per-use key authentication with device-credential fallback; Android 9–10 need a supported strong biometric for this crypto-backed signing flow. A parent phone without an acceptable authenticator must not silently get a weaker key. See the install-experience document for the compatibility detail.

The design and first pure-Java protocol core are documented in [PARENT-KEY-PROTOCOL.md](PARENT-KEY-PROTOCOL.md).

### One-APK installation roles — first UI and routing batch

- The first role-model batch adds pure role resolution, persisted `CHILD` / `PARENT` selection, legacy child-preference migration and fail-safe handling of unknown role values. Home-based migration distinguishes a genuinely fresh install from an upgraded legacy install using Android package timestamps, so selecting Little Guardian as Home before first launch does not skip the role chooser. A conflicting `PARENT` marker can never override legacy Child settings.
- This UI batch adds the accessible first-install role selector, both route paths, and the compact Parent Key placeholder screen.
- Child role routes to the existing launcher and setup. The existing HOME activity component remains enabled.
- Parent role disables the child HOME activity component and opens Parent Key through the normal app icon. The role check happens before child Device Policy and Usage Access helper initialisation.
- Parent-mode boot handling is gated: the boot receiver does not create child setup or VPN state for a Parent installation.
- Android instrumentation tests cover role-choice accessibility, Child and Parent selection, app-icon re-entry for fresh and Parent installations, Home-component state, existing-PIN migration, conflicting Parent/Child storage and the parent boot-receiver guard.
- The Parent Key screen is only a placeholder. There is no Keystore key, pairing, QR scanner, signed approval, durable replay store or recovery action yet.
- Automatic CI for the role selector, expanded adversarial role-storage tests and wrong-typed preference handling passed in runs #95–#97. Run #96 passed 80/80 Android 12 instrumentation tests at both default and 1.3× font scale; run #97 passed 83/83 at both scales. Build, JVM tests, instrumentation reports and debug APK uploads all succeeded.
- Run #98 exposed one invalid test setup: it attempted to start the Child Home activity after deliberately disabling that activity component. The product behaviour was not implicated; the test was corrected to exercise the genuine fresh-install state in commit 40db35d.
- Run #99 passed the build, JVM tests and all 86 Android instrumentation tests at both default and 1.3× font scale. The run uploaded the instrumentation reports and debug APK.
- Run #100 passed the build, JVM suite and all 91 Android 12 instrumentation tests at both default and 1.3× font scale. The instrumentation reports and installable debug APK were uploaded.
- The five lifecycle regressions in #100 cover reverse Parent Key entry from Child/unselected roles, chooser recreation, Child activity recreation, and repeated Parent app-icon launches. Real TalkBack/SandFly/eSpeak-NG checks on hardware remain necessary.
- The next foundation batch hardens service boundaries: Usage Monitor and VPN independently enforce Child role, Learning Sites routes before creating child helpers, and late Activity permission results cannot run Child-only work. Its adversarial checks cover direct component starts and role-independent VPN Stop.

### Next implementation batch: secure Parent Key identity

1. Integrate Android Keystore P-256 key generation in Parent mode only.
2. Require a fresh supported authentication event for every signature. Detect unsupported authenticator combinations and hardware capabilities; never silently downgrade.
3. Implement supervised, transcript-bound pairing with an existing child PIN or separately proven recovery credential. Do not trust an arbitrary QR-carried public key.
4. Store the child-side paired public key and durable anti-replay state. Consume nonce and counter before an authorised action.
5. Design and test the physically separate lost-parent-phone recovery kit before enabling the parent key as an emergency escape.
6. Add the accessible QR scanner and connect only the two narrowly scoped recovery actions after all of the above passes.

The same Android APK is the product decision: one download, one package identity, two installation roles. A separate companion-app listing is explicitly out of scope for the first Android release.


- Protocol v1 defines a 90-second, nonce-based challenge timed against the child device's monotonic elapsed clock (not editable wall time), and a signed response bound to one installation, one action and one monotonically increasing counter.
- Its initial allowlist is deliberately narrow: forgotten-PIN reset and Little Guardian's own Restore normal phone use operation. The PIN is entered on the child device; it never travels in the QR.
- P-256 ECDSA/SHA-256 signs the complete canonical challenge. The code rejects another curve, malformed or unknown protocol versions, unknown actions, expired requests, signatures from a different parent key, and approvals for a different challenge.
- Replay protection is specified as a synchronous durable commit that must occur before an action. The Java core exposes a fail-closed `ReplayGuard` contract; the test guard is deliberately in-memory and is not production storage.
- The current change adds the pure-Java wire-format/signature core and unit tests only. It does not add a companion app, Android Keystore adapter, supervised pairing, persistent replay store, QR camera, or recovery UI.
- Next: integrate the parent's non-exportable Keystore key and per-approval authentication; design and test supervised pairing/replacement and a physically separate lost-phone recovery credential; then add the durable child-side replay store. Only after those pieces pass should QR scanning and the first two recovery actions be connected.

No Device Owner activation until the complete independent recovery path and normal-use rollback have been demonstrated on actual hardware.

### First-run setup role isolation — implementation and CI follow-up

First Run Setup now resolves Child / Parent / Unselected before creating the Usage Access reader or reading/writing wizard preparation state, and rechecks the role when returning from Android Settings. Direct Parent entry routes to Parent Key; direct unselected entry routes to the role chooser. Regression tests cover both direct entries, late lifecycle returns, and Child wizard recreation.

Run #102 on commit 49712b2 passed the build, JVM tests and all 27 FirstRunSetupRegressionTest instrumentation cases, including the four new role-boundary tests. The overall emulator suite found nine failures in the older GuardianAccessibilityTest fixtures: the fresh-install wizard test skipped the new role chooser, and a Parent-role lifecycle test left a PackageManager Home-component override behind. The test-only follow-up now selects Child through the fresh-install role chooser and restores the component override after each test. The production role guard is unchanged; the follow-up automatic CI run must validate the complete suite before this batch is marked green.

### Parent PIN damaged-preference hardening

PIN verification now validates the stored salt and hash lengths, treats malformed base64 and wrong-typed preference values as invalid credentials, repairs a wrong-typed lockout marker into a short fail-closed lockout, and treats a damaged failed-attempt counter as the threshold attempt rather than bypassing rate limiting. Instrumentation tests cover malformed, truncated and wrong-typed values; automatic CI must validate the change.

### Keyboard, memory and cross-screen integration pass

- The existing keyboard tests cover Child launcher entry into Parent controls and the off-screen Parent role choice. A new emulator probe now looks for a real installed TalkBack service, enables it temporarily when present, and repeats Tab/Enter navigation with TalkBack active. If the Google APIs image has no TalkBack package, the test reports a skip rather than claiming spoken coverage; audible output remains a hardware check.
- PSS instrumentation samples the Child launcher, Parent Key and a locally loaded Learning Sites WebView. Starting emulator guardrails are 192 MiB, 160 MiB and 256 MiB respectively; actual sample values are recorded for review and must be checked against the Unisoc device.
- A cross-screen journey test connects Child launcher, approved learning-site picker, Parent PIN, Parent controls and return to the Child launcher. These checks complement the direct-entry role and service-boundary tests.
- These additions are queued for automatic CI after the role-return lifecycle assertion correction. No test result is assumed until the corresponding run finishes.

### Wizard role-return lifecycle test correction

The role-return instrumentation initially expected the old wizard to remain RESUMED after changing the role. The correct guard launches Parent Key / the role chooser and finishes the stale wizard, so ActivityScenario correctly observed DESTROYED. The regression now asserts that expected destruction and verifies the destination screen; no production role-routing behaviour was changed.
