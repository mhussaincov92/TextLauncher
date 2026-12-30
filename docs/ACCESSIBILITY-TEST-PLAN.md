# Little Guardian accessibility and speech test plan

Accessibility is a release requirement, not optional polish.

## Design rules

- The launcher has a visible, labelled Parent controls button. A long-press gesture is not the only way into parent settings.
- Search, clear-search, the approved-app list, learning websites and every parent action have meaningful labels.
- Editable fields use their visible label and hint. Do not add a conflicting `contentDescription` to an `EditText`, because it can mask the field's current value for screen readers.
- Parent settings are scrollable so no control is stranded below the screen.
- Text uses scalable Android text units; app names may use multiple lines.
- Child-mode Device Owner policy explicitly clears the permitted-accessibility-services restriction. TalkBack, SandFly and other user-selected accessibility services are not disabled or replaced.
- Little Guardian never changes the default TTS engine. The parent can open Android Accessibility and Text-to-speech settings and test the currently selected engine.

## Notifications and background status

- The parent screen reports whether Android notification permission, the app-wide notification switch and Little Guardian's network/time-control channels are enabled.
- On Android 13 and later, the parent can request `POST_NOTIFICATIONS` after reading an explanation; the parent can also open Android's per-app notification settings.
- Denying notification permission does not silently block the experimental VPN or time monitor. The status explains that services may still run while their ongoing notices are hidden.
- The parent controls remain labelled and reachable with TalkBack, SandFly, keyboard navigation and enlarged text.

## Speech support

TalkBack and similar screen readers are Android Accessibility Services. eSpeak-NG is a Text-to-speech engine. These are different Android components: the screen reader sends speech through the currently selected TTS engine.

The speech test button initializes Android's current default engine and speaks a short test phrase. Installed TTS engine and accessibility-service packages are discovered from Android's service registry and are excluded from the app picker, daily app-use total and suspension requests, so the timer cannot suspend TalkBack or eSpeak-NG. It does not select a new engine or bundle a voice. eSpeak-NG should therefore remain selectable through Android Text-to-speech settings and can be checked with the speech-test button once installed.

## Automated checks

GuardianAccessibilityTest runs on an Android 12 (API 31) emulator. It enables Espresso AccessibilityChecks, verifies the child launcher controls expose labels, enters the parent area through its labelled button, checks that the notification status and settings control are present, and verifies the accessibility and speech settings shortcuts.

The regular JVM test suite validates app-policy rules, the HTTPS website allowlist, separate browser time-budget arithmetic, parent-granted extra-time calculations, cumulative grant limits, local-date expiry and incremental usage-event accounting (foreground app switching, day-boundary overlap, and exclusion of protected speech packages). It also tests browser access-hour boundaries, including overnight windows and strict 24-hour input parsing. The Android 12 emulator opens the parent access-hours dialog and verifies that a 19:00-to-07:00 window is stored and calculated correctly. Android 12 emulator tests cover the parent-only extra-time and website-limit settings, verify that the learning-sites picker exposes only configured hosts, and use a hardware keyboard to verify Tab focus from search to Parent controls and Enter activation. CI runs the full instrumentation suite at the default text scale and again with Android font scale set to 1.3.

The extra-time grant is available only when the combined daily limit is enabled. It is added to the existing allowance rather than replacing it, is capped at 1440 bonus minutes per local day, and resets automatically when the device local date changes.

The separate learning-browser limit applies only to the built-in browser. It is independent of the combined app-and-browser limit and can be used without granting Usage Access when the combined limit is disabled. The browser rechecks the quota every five seconds and stops the page at the limit. This browser timer does not limit internet traffic from other approved apps.

## Manual release checks

Automation cannot replace real screen-reader use. Before a candidate APK is offered for the tablet or Moto:

1. Navigate the entire child screen with TalkBack and SandFly; verify every item is announced and activated in a logical order.
2. Repeat with eSpeak-NG selected as Android's default TTS engine; verify screen-reader speech, launcher navigation, parent PIN entry and browser controls.
3. Verify that starting and pausing protected child mode does not stop, hide or disallow the active accessibility service.
4. Test Android Back from parent settings returns to the child launcher, and all controls remain reachable by scrolling.
5. Test large font, display scaling, portrait/landscape and a device restart.
6. Confirm the user can reach Android accessibility and TTS settings in parent mode.

A green emulator build is not a claim that the actual tablet's vendor ROM or every installed speech engine has been validated.

## First-run wizard checks

- Preparation screen confirms the Android Home choice before recording the current boot.
- Wizard activates only after a later boot count or a recorded BOOT_COMPLETED broadcast.
- Wizard progress, app selections, website text and daily time choices persist in private local storage.
- Usage Access is checked after returning from Android Settings; a declined permission cannot be presented as an active time limit.
- Final app, website and time settings are committed together only after review.
- First-run setup never provisions Device Owner or applies device lockdown policies.
- Manual TalkBack, SandFly and eSpeak-NG testing on the Unisoc tablet remains mandatory.

- The Android 12 emulator walks through all seven wizard screens, saves a parent PIN, skips optional websites and daily time, finishes the local setup, and confirms that protected child mode remains off.
- Boot-count gating and the BOOT_COMPLETED fallback are covered by instrumentation tests.

## First-run stress and regression coverage

The expanded Android 12 instrumentation suite checks these setup failure and recovery paths:

- Fresh-install versus legacy-install routing, boot-counter same/backwards/later values, and the BOOT_COMPLETED fallback.
- An already-completed wizard cannot be reactivated by a stale boot event.
- Step bounds, copied draft collections, null/blank app entries, and daily-limit boundary values.
- Parent PIN validation, mismatch rejection, and the absence of plain-text PIN storage.
- Atomic final-save behaviour when a host is invalid, plus protection against a duplicate Finish action overwriting completed settings.
- Invalid website and daily-minute UI errors keep the parent on the relevant step.
- Usage Access refusal leaves the timer off; an actual emulator AppOps grant permits the chosen limit; removing the grant before Finish prevents activation.
- Activity recreation restores the current step and website draft.
- The wizard remains usable through a landscape rotation.
- The complete end-to-end test saves an example learning host and confirms that protected child mode remains off.

CI runs this suite on Android 12/API 31 at normal and 1.3 font scales. This remains emulator evidence; it does not replace manual TalkBack, SandFly, and eSpeak-NG testing on the Unisoc tablet.

## Browser and internet boundary regression tests

- Both WebView navigation callback overloads, direct resource interception and the ServiceWorkerClient callback use the same decision function for access hours and approved hosts.
- Service workers have file and content-provider access disabled; their network fetches are subject to the same HTTPS host and access-hours rules.
- Direct unapproved HTTPS resource requests, insecure HTTP resources and POST navigations to unapproved hosts are returned as blocked responses; approved-host resources and local embedded data URLs remain available. Top-level data URLs are blocked.
- Service-worker resource requests use an application-scoped policy object so the global WebView service-worker callback does not retain an Activity or access UI elements.
- Android documents that WebView only reports the initial URL for redirected resource requests. The resource allow-list therefore narrows direct requests but is not claimed to be a complete redirect-proof network firewall.
- Parent can select exact-host matching or approved-host-plus-subdomains matching; legacy installations retain the earlier subdomain behaviour by default.
- Modern and legacy navigation, main-frame requests, nested frames and redirects are exercised with synthetic URLs.
- Closed access hours block both callback overloads, while internal about:blank remains available to clear a page.
- Android instrumentation checks local file/content access, mixed content, cookies, pop-ups, JavaScript window creation and geolocation settings.
- Permission, geolocation, pop-up and TLS error callbacks are verified without contacting public hosts.
- These are browser-only controls; they do not filter traffic from other applications.
- The experimental VPN controls are in the PIN-protected parent screen, use 56dp parent controls, and explain before Android consent that only Little Guardian is on the VPN allowed-app list, other apps use Android system networking, and the test configures no internet destination routes or DNS servers.
- Android instrumentation uses UI Automator to accept the system VPN consent when needed, confirm that the TUN interface reaches active state, verify that the separate non-allow-listed instrumentation package uses the system network, and stop it from the parent screen. New tests also exercise the notification Stop action and force-stop recovery. Android may create internal safety routes; the app does not configure these. This validates the consent/start/stop path on the emulator, not physical-device VPN-provider coexistence or manual revoke behaviour.

## Instrumentation isolation and focus diagnostics

- Android Test Orchestrator runs each instrumentation test in a separate instrumentation invocation.
- `clearPackageData: true` clears the Little Guardian app's data between invocations; each test must therefore establish all preferences and fixtures it needs in its own setup.
- This is deliberate protection against leaked Activities, dialogs, preferences and other process state between UI tests. It also makes failures easier to attribute to one test.
- A 29 December 2026 run of 37 tests recorded 17 `RootViewWithoutFocusException` failures. The failing roots reported `has-window-focus=false`; compilation, JVM tests and APK assembly had already succeeded. This was a common UI-test focus failure, not 17 distinct assertion failures.
- Run #71 subsequently passed all 45 instrumentation tests at normal and 1.3 font scales, including the independent-UID VPN bypass check. Keep the uploaded reports as evidence; emulator success does not replace physical-device tests.
- Run #72 passed the notification-status controls on Android 12. The Android 13+ runtime permission prompt still needs a modern-device test. The parent screen also checks for stale VPN state after service death, so a stopped tunnel is not announced as active. Retain test reports even when instrumentation fails.


## Normal-use recovery controls

- The PIN-authenticated parent screen puts **Restore normal phone use** near the top, before the longer settings list. The button opens a confirmation dialog with separately labelled Restore phone use and Cancel actions.
- Confirming recovery stops the app's usage monitor, requests that the experimental VPN stop, attempts the individual Device Owner policy resets, and opens Android Home settings only if the rollback state is saved successfully.
- A failed policy reset leaves the recovery warning and Retry safe recovery button visible; the UI must not report that normal use has been restored.
- Test with TalkBack and SandFly: reach the button by linear navigation and keyboard Tab, read the full dialog explanation, activate Cancel, then repeat and activate Restore. Check that the Home settings screen is announced after a successful rollback.
- First-run preparation, restart guidance, and the welcome page have a Cancel setup and choose another Home app action. Its confirmation explains that drafts and pending boot state are cleared while a configured parent PIN is preserved. Test the positive and negative dialog actions with TalkBack and keyboard navigation.
- Preference regression tests cover write-ahead activation, interrupted rollback, failed recovery state, and setup dismissal. These tests verify the persistent state model; they do not simulate a real process kill between every DevicePolicyManager call. Physical or host-driven tests must cover those crash points.


## Installation-role service isolation

- Usage Monitor and VPN enforce the installation role inside their own service entry points, not only in the UI methods that normally start them. Parent or unselected installs must not initialise Usage Access / Device Policy helpers or start the experimental VPN.
- VPN Stop remains available regardless of installation role so a stale tunnel can always be closed.
- Learning Sites resolves the installation role before creating its Usage Access reader, WebView or service-worker policy. Direct Parent or unselected entry routes to Parent Key or the role chooser.
- Android activity-result and runtime-permission callbacks are ignored until Child mode is initialised and the selected role is revalidated.
- Emulator tests verify these component boundaries; manual TalkBack/SandFly navigation and physical Android 9 / Android 16 behaviour remain required release checks.


## TalkBack-enabled keyboard navigation

- The Android 12 Google APIs emulator test discovers installed spoken accessibility services through AccessibilityManager. When TalkBack is present, it enables the actual TalkBack service for the duration of the test, checks that Android reports it active, then uses Tab and Enter to reach and activate the off-screen Parent role button.
- If the emulator image does not include TalkBack, the test is explicitly skipped with the service inventory in its log; it must not silently claim TalkBack coverage.
- With TalkBack active, tests cover both the first-install role chooser's off-screen Parent button and the Child launcher's Tab-to-Parent-controls / Enter-to-open-PIN path.
- The workflow runs the emulator with audio disabled. This test verifies a live TalkBack service and its interaction with accessible controls, but cannot judge audible speech quality, voice selection, or speech latency. Those remain manual TalkBack/SandFly/eSpeak-NG release checks on hardware.

## First-install role chooser keyboard access

- The role chooser has a focusable heading and two native labelled buttons. Keyboard-only instrumentation sends Tab from the heading to Child, then Tab to the off-screen Parent choice, and Enter to select Parent. The test verifies Parent Key is shown and the Child Home entry is disabled.
- Keep the Parent option reachable through ordinary focus movement and scrolling at default and enlarged text sizes; do not rely on touch-only scrolling.

## Cross-screen navigation integration

- The end-to-end Android test starts in the Child launcher, opens the approved learning-sites picker, returns to the launcher, enters the Parent PIN, opens Parent controls, and returns through Preview Child launcher. The approved host and Child installation role must remain intact throughout.
- Direct component-entry and service-boundary tests remain separate: cross-screen navigation must not replace role guards inside activities, services, and receivers.

## First-run wizard role isolation

- First Run Setup is a Child-only screen. It resolves the installation role before creating the Usage Access reader or reading and writing setup preparation state.
- Returning from Android Accessibility or Usage Access Settings rechecks the role before the wizard refreshes or renders another step. When Parent / Unselected is detected, the stale wizard deliberately finishes after launching the correct destination; the lifecycle test asserts that expected destruction and verifies the destination screen rather than requiring the old Activity to remain resumed.
- Direct Parent entry routes to Parent Key; direct unselected entry routes to the role chooser. Both routes avoid creating Child setup state.
- Normal Child setup remains scrollable, preserves its step and drafts through recreation, and remains covered by keyboard, TalkBack/SandFly and enlarged-text checks.
- Fresh-install UI coverage must select Child through the role chooser before checking the Child setup wizard. Parent/unselected role tests must restore the Child Home component override after each test: Android Test Orchestrator clears app data, but PackageManager component enabled-state overrides persist between invocations.
