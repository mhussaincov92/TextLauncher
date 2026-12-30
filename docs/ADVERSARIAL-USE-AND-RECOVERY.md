# Adversarial use and normal-use recovery

## Design assumption

Treat a curious child as a persistent tester rather than assuming they will use only the buttons shown on the launcher. They may explore Android Settings, app info, notifications, other launchers, alternate apps, network controls, accessibility shortcuts, restarts, or repeated PIN guesses.

There are two different security levels:

- **Launcher preview (no Device Owner):** Little Guardian can control its own launcher and its own learning-site WebView. It cannot reliably stop someone changing the default Home app, opening Android Settings, installing another launcher or browser, using another app's internal browser, clearing app data, uninstalling the app, or switching users. This is a guided child-friendly home screen, not a whole-device lock.
- **Device Owner / Lock Task:** Android can enforce stronger kiosk policies against ordinary navigation and settings changes. This is not bypass-proof against firmware defects, OEM-specific routes, recovery/bootloader access, physical control, or factory reset. It also carries a much higher lock-out risk.

Do not claim either mode is unbreakable. Do not add a more restrictive policy simply because it looks stronger in a demo.

## Likely attempts and honest limits

| Child's likely attempt | Current protection / required test |
|---|---|
| Press Home, Recents, Back, or switch launchers | Preview mode cannot prevent this. Device Owner mode can pin the approved task, but test Home/Recents/Back and all intent/chooser routes on each ROM. |
| Pull down notifications or Quick Settings; use a notification or permission dialog to open Settings | Status bar is disabled in the current kiosk policy. Quick Settings/notification behaviour is vendor-dependent; test permission prompts and every allowed system activity. Never make accessibility or permission settings unreachable to the parent. |
| Open Android Settings via app info, a share sheet, external link, or system dialog | Preview mode cannot block this. Device Owner mode restricts ordinary paths but cannot be assumed to hide every Settings entry point. Test the actual system image, not only an emulator. |
| Install/update an app, enable a second launcher, or install another browser | Preview mode does not manage app installation. Device Owner restrictions can block ordinary user flows; they do not turn the app allowlist into a security boundary against all device maintenance paths. |
| Use a browser built into another app, chat app, social app, QR scanner, document viewer, or external link | Little Guardian's website policy applies to its own WebView only. It does not filter other apps' browser components or sockets. |
| Use another VPN, proxy, Private DNS, DNS-over-HTTPS, mobile data, hotspot, or tethering | Stage 0 intentionally does not filter device traffic. It is an empty VPN for Little Guardian only. Do not describe it as a device-wide firewall. |
| Force-stop the app or VPN, kill a process, trigger memory pressure, change battery settings, stop the notification, revoke VPN in Android Settings, or reboot | VPN status must become OFF/error rather than staying falsely ACTIVE. Other apps must retain ordinary Android networking. Test service stop, notification Stop, process death, Settings revoke, and reboot separately. |
| Add a guest/secondary user, enter safe mode, use recovery/USB debugging, or factory reset | Preview mode cannot prevent these. Device Owner can restrict some everyday paths, but do not claim it defeats recovery, firmware, or physical access. Test any existing alternate profiles on each device. |
| Guess or observe the parent PIN | The PIN is an app gate, not Android device authentication. Avoid birthdays and repeated digits. The current short lockout slows casual guessing but is not a complete anti-brute-force policy; persistent progressive delay and an offline recovery route remain follow-up work. |
| Use TalkBack/SandFly gestures, accessibility shortcuts, eSpeak-NG, keyboard navigation, switch access, volume keys, or power keys | Never suspend or disable a chosen screen reader or speech engine to make kiosk mode appear stronger. Every parent and recovery route must remain labelled, keyboard reachable, and usable with speech. |

## Recovery rules that must never regress

1. **No network kill switch in Stage 0.** The VPN is manual, not always-on, and only allow-lists Little Guardian. It configures no destination routes and no DNS servers. Other apps use Android's normal network, even while the empty interface is active. VPN failure or revoke must not create a system-wide internet outage.
2. **Write ahead before changing policy.** A synchronous marker is saved before the first DevicePolicyManager change and before rollback. The child-mode active flag is published only after every policy call succeeds. After process death during a transition, the next app launch attempts rollback before showing the child UI.
3. **Parent normal-use control.** After PIN authentication, **Restore normal phone use** stops the usage monitor, requests that the test VPN stop, clears each kiosk policy independently, exits Lock Task, and opens Android Home settings only after rollback succeeds.
4. **Truthful failure state.** If any rollback call fails, show the warning, do not say the phone is normal, and retain **Retry safe recovery**. Never silently clear the recovery marker.
5. **A setup cancel route.** The preparation, restart, and first wizard page can cancel setup. Cancellation clears the prepared boot trigger and drafts, preserves the parent PIN and committed settings, and opens Android Home settings. Back from the first wizard page asks for confirmation rather than entering a launch loop.
6. **A physical power route.** Lock Task keeps Android's Global Actions power menu so the long-press power menu remains available. Do not change this to a feature set that suppresses Global Actions.
7. **Accessibility remains first-class.** Do not filter out TalkBack, SandFly, eSpeak-NG, or the selected accessibility service. The recovery dialog, buttons, warnings, and Settings route must be announced and keyboard reachable.

## Recovery ladder

### Normal launcher preview

Use the parent controls to pause Little Guardian features and choose the usual Home app in Android Home settings. Because preview mode is not Device Owner, Android's normal app-info, clear-data, uninstall, and default-Home controls remain available. This is the least risky mode for hardware testing.

### Device Owner / Lock Task

Use the in-app **Restore normal phone use** action while the parent PIN is known. It attempts to stop local services and reverse kiosk restrictions independently. If Android reports a failed rollback, keep the device in a lab environment and press **Retry safe recovery**. Do not continue child-mode trials while recovery remains pending.

The in-app exit does **not** remove Device Owner status. Android documents clearDeviceOwnerApp() as deprecated and intended for testing, with only best-effort policy cleanup; it is not a safe everyday deprovisioning method. A factory reset may erase the device and must not be treated as a routine recovery step.

### Forgotten parent PIN — blocking requirement

The current emergency button is behind the parent PIN. A child or parent who cannot supply that PIN has no independent app-level path to clear kiosk policies. A separate parent-held offline recovery credential / deprovisioning flow is therefore a release blocker for Device Owner mode. Until it exists and is physically tested, do not set Little Guardian as Device Owner on an everyday family phone or tablet. Do not rely on a cloud account, hidden gesture, guessed master PIN, or factory reset as the normal escape.

### VPN and connectivity

Stop the VPN from Parent controls or its notification, or revoke it in Android VPN settings. Android's VpnService revoke callback is expected to close the tunnel and return traffic to an alternate network. Verify connectivity with a separate non-Guardian app rather than trusting a saved status label. Repeat after process death and reboot.

## Red-team acceptance checklist

- [ ] Cancel from first-run preparation; Home settings opens and the wizard does not reappear.
- [ ] Cancel from the welcome page after reboot; drafts are cleared, PIN retained, and Home settings opens.
- [ ] Simulate process death during each policy transition; next launch attempts rollback before rendering the child screen.
- [ ] Simulate process death during each rollback operation; next launch resumes rollback.
- [ ] Cause one policy reset to fail; the warning and Retry safe recovery remain visible.
- [ ] Parent opens controls during child mode; verify app suspension, restrictions, status-bar policy, Home preference, and Lock Task are cleared.
- [ ] Confirm long-press power opens Android Global Actions while Lock Task is active.
- [ ] Stop the VPN from Parent controls and its notification, revoke it in Android VPN settings, and reboot; check that a separate app still has working system connectivity.
- [ ] Test app force-stop/process death from a host-driven test or on hardware. Do not use an in-process instrumentation test to force-stop its own target package; it terminates the test runner.
- [ ] Deny VPN consent, notifications, Usage Access, and background execution; simulate no internet. Each failure leaves ordinary Android use available.
- [ ] Try alternate browsers, app-internal browsers, external links, app installation/updates, app switching, notification and Quick Settings panels, alternate users, and system Settings routes.
- [ ] Repeat parent recovery with TalkBack/SandFly and eSpeak-NG. No control depends on sight, a gesture-only shortcut, or a timed toast.
- [ ] Repeat on Android 9 (S4 mini / Pixel Experience), Android 12 emulator, and Android 16 (Moto G55). Record ROM-specific differences.

## Installation-role adversarial checks

These checks protect the one-APK / two-role boundary independently of the Child-mode recovery tests:

- [ ] Corrupt or unknown role data on a genuinely fresh installation returns to the explicit role chooser; this includes a role preference stored with the wrong data type, which must not crash app startup or boot handling.
- [ ] A stored Parent marker combined with any legacy Child preference resolves to Child and cannot be recommitted as Parent.
- [ ] Opening the role-selector activity again after choosing Parent returns to Parent Key; it cannot silently switch the installation to Child or expose the Child Home entry.
- [ ] Re-entering from the ordinary app icon preserves the selected role: Child opens Child mode; Parent opens Parent Key while the Child Home component remains disabled.
- [ ] Parent and unselected installations ignore boot-completed and unrelated broadcasts without creating Child setup, monitoring or VPN state.
- [ ] Parent Key remains isolated if the Child Home activity is launched or restored through an unexpected route; it must not initialise child policy or Usage Access helpers.
- [ ] Explicitly launch the Child Home activity while Parent is selected and after re-enabling its manifest component; it must route to Parent Key before creating Child state.
- [ ] Explicitly launch the Child Home activity while the role is unselected; it must route to the role chooser and leave child policy/setup state untouched.
- [ ] Recreate Parent Key during its foreground lifecycle; it must retain the Parent role and keep the Child Home component disabled.
- [ ] Explicitly launch Parent Key while Child is selected; it must return to Child mode without changing the selected role.
- [ ] Explicitly launch Parent Key while no role is selected; it must return to the role chooser without making a role selection.
- [ ] Recreate the unselected role chooser; both choices remain accessible and the role stays unselected.
- [ ] Recreate Child mode; the installation remains Child and the Child Home component remains enabled.
- [ ] Launch Parent from the normal app icon repeatedly; Parent Key remains the destination and Child Home remains disabled.
- [ ] Repeat role-choice keyboard, TalkBack/SandFly and 1.3× text-scale checks. The off-screen Parent choice must remain reachable through Tab focus movement and normal scrolling; Enter must activate it without requiring touch. Do not weaken visibility, focus or clickability assertions.

## Release gate

Do not add always-on VPN, default routes, DNS interception, VPN lockdown, Safe Boot restrictions, or more restrictive system UI settings until the corresponding fallback has a repeatable test and a verified physical-device escape. Device Owner remains a lab-only experiment until the forgotten-PIN / deprovisioning path exists.


## Service and activity role-boundary checks

- [ ] Directly start the usage-monitor service in Parent and unselected roles, including an actionless start matching the intent shape used during a sticky restart. It must stop before creating Usage Access / Device Policy helpers or publishing the Child time-control notification.
- [ ] Verify the public usage-monitor start helper also refuses Parent and unselected roles. A Child-role restart must re-read the installation role before foreground work or policy operations.
- [ ] Send the VPN service an explicit START intent in Parent and unselected roles, bypassing its helper; it must leave the VPN off. The public start helper must refuse too.
- [ ] Send the VPN STOP intent in Parent mode; it must clear stale service state. Stop must remain available regardless of installation role.
- [ ] Explicitly launch Learning Sites in Parent mode and while unselected; it must route to Parent Key / the role chooser before creating Usage Access or WebView helpers.
- [ ] Return from Android VPN-consent and notification-permission callbacks only when Child mode is initialised and the Child role is still selected. A late callback must not start Child-only work after a role redirect or storage change.


## Parent PIN corruption checks

- [ ] Replace the stored PIN salt or hash with malformed base64, the wrong preference type, or a truncated value. PIN verification must fail closed without crashing the parent screen.
- [ ] Replace the lockout timestamp or failed-attempt counter with the wrong preference type. Verification and remaining-lockout display must fail closed without throwing or accidentally removing the retry delay.

## First-run wizard installation-role checks

- [ ] Explicitly launch First Run Setup while Parent is selected. It must route to Parent Key before creating a Usage Access reader or changing setup-preparation state.
- [ ] Explicitly launch First Run Setup while no role is selected. It must route to the accessible role chooser and leave setup state untouched.
- [ ] Return to an already-open wizard after Android Settings while the stored role has changed to Parent or become unselected. The wizard must redirect before refreshing or rendering another Child setup step.
- [ ] Recreate a normal Child wizard and verify the current step and draft remain intact. The test fixture must explicitly choose Child rather than relying on an implicit default.
