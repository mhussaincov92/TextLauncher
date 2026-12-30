# Android 9 legacy-device test plan

## Purpose

Validate the supervised-preview paths on Android 9 (API 28), with the Galaxy S4 mini running Pixel Experience as the physical reference device.

This is a compatibility and accessibility test plan. It is **not** permission to enable Device Owner, kiosk lockdown, always-on VPN, or uninstall restrictions.

The app declares Android API 26 as its minimum, so Android 9 is inside the supported installation range. Android 9 cannot test APIs introduced in Android 10 (API 29), including `ConnectivityManager.getConnectionOwnerUid()`. Those paths must remain explicitly unavailable on API 28.

## Automated Android 9 CI lane

The companion workflow `.github/workflows/android-9-compatibility.yml` runs these existing instrumentation suites on an API 28 Google APIs emulator, at normal and 1.3x font scale:

- `GuardianInstallRoleEntryPointTest` — fresh-install role selection, Parent/Child routing, Home component state, and migration.
- `GuardianServiceRoleBoundaryTest` — Parent and unselected roles cannot start Child-only services.
- `GuardianNetworkFilterLifecycleTest` — VPN consent, start/stop, stale state, and notification Stop action.
- `LearningSitesBrowserBoundaryTest` — HTTPS host policy, redirects, subresources, service workers, access windows, and WebView restrictions.
- `GuardianTalkBackEmulatorTest` — keyboard navigation and conditional TalkBack availability checks.

The standard workflow remains responsible for the full JVM suite and the full Android 12 emulator suite. The API 28 lane is deliberately a targeted legacy regression gate, not a second full copy of every test.

A passing emulator run is not a substitute for testing the S4 mini. The emulator does not reproduce Samsung hardware, Pixel Experience customisations, the device's installed WebView provider, or the actual screen-reader/TTS combination.

## Current Android 9 investigation findings

The first two automatic API 28 workflow runs both reached instrumentation and reproduced the same WebView assertion failure:

- Run #3, commit `9f00782bbbf1b1a42c6983afa1969b0670c72620`, failed `LearningSitesBrowserBoundaryTest.webViewSettingsDisableLocalFilesMixedContentPopupsAndThirdPartyCookies`.
- Run #4, commit `3d38e3bd1269de6750aa731a9dd09f5e9f67411c`, reproduced the same failure.
- Both reports show 37 tests passed, 2 TalkBack-dependent tests skipped because TalkBack was not installed in the emulator image, and 1 test failed.
- Both runs used the Android 9 API 28 Google APIs emulator with WebView provider `com.android.chrome` version `69.0.3497.100`.
- The failing assertion was the unconditional expectation that `WebSettings.getSafeBrowsingEnabled()` returned true after requesting `setSafeBrowsingEnabled(true)`. The other browser checks in that test passed.
- Because the first font-scale instrumentation invocation failed, neither run reached the second 1.3x font-scale invocation. These are not full two-scale passes.

This evidence does **not** yet establish whether the old WebView provider lacks Safe Browsing support, fails to initialise it, or reports the setting differently. Android exposes a separate `WebView.startSafeBrowsing()` callback, which returns whether initialisation succeeded. A new test now records that result and the active provider version, and only requires the enabled setting when the provider reports successful initialisation. The unconditional setting assertion has been moved out of the general WebView restrictions test; file/content access, mixed content, pop-ups, cookies and worker restrictions remain independently asserted.

A provider that cannot initialise Safe Browsing must be recorded as an explicit capability limitation. Little Guardian must not claim this additional anti-phishing/malware protection is active on that device. Before a family-use preview, the product must expose this limitation clearly to the parent and make an explicit decision about whether the learning browser may still be used with its separate HTTPS allowlist protections.

The run #115 Android 12 workflow also recorded two first-run wizard test failures caused by `ActivityScenario` observing a role-redirected Activity after it had already been destroyed. The main development branch subsequently changed the test helper to recognise only that specific expected destruction and still assert that the destination screen appears. That fix is not present in this Android 9 branch snapshot and was not part of the API 28 run #3/#4 evidence.

## Android-version differences: compatibility is not equal enforcement

The API 28 lane deliberately checks whether the supervised-preview features remain usable on an older platform. It must not be treated as proof that API 28 applies the same privacy, background-execution, permission, or service rules as newer Android versions.

The app currently targets API 34. Keep the device OS version and the app's target SDK separate in test reports: some behaviour changes apply because of the Android version running the app, while other changes are activated when the app targets a particular API level.

Important differences for this project:

| Platform | Relevant difference | Little Guardian test implication |
|---|---|---|
| Android 9 / API 28 | No Android 11 package-visibility filtering; foreground services already require the normal FOREGROUND_SERVICE permission for apps targeting API 28+; Android 9 also introduced App Standby and additional background-sensor/privacy limits. | Verify app discovery and service startup on this older platform. Do not assume Android 9 has no background restrictions. |
| Android 10 / API 29 | ConnectivityManager.getConnectionOwnerUid() first exists here; Android 10 also changes background location, storage and foreground-service behaviour. | API 28 must report per-connection UID attribution as unavailable. Do not silently replace it with a weaker or allow-all decision. |
| Android 11 / API 30 | Package visibility filtering applies to apps targeting API 30+; apps must declare the package queries needed for discovery. | Compare selectable-app and protected accessibility/TTS-service discovery on API 28 and API 30+. Missing visibility must not cause hidden apps to be treated as safe or approved. |
| Android 12 / API 31 | Apps targeting API 31+ face restrictions on starting foreground services from the background; intent-filter components require explicit android:exported declarations. | Exercise service start from the intended visible parent flow, boot/recovery paths, and component boundaries on API 31+. API 28 passing does not validate these restrictions. |
| Android 13 / API 33 | POST_NOTIFICATIONS becomes a runtime permission. A foreground service still has notification obligations even when notification permission is denied. | Test granted and denied notification permission. Ensure the parent can understand service state and reach Stop/recovery even when the notification is not shown in the normal notification drawer. |
| Android 14 / API 34 | Apps targeting API 34+ must declare appropriate foreground-service types and permissions. The systemExempted type is limited to eligible system integrations, including properly configured VPN apps. | Validate the usage-monitor and VPN service types separately on API 34+. API 28 cannot exercise these gates. |

Do not use a passing API 28 result to infer that modern service starts, package discovery, notification visibility, or VPN foreground promotion will work on API 31–34. Conversely, a modern-only restriction must not be treated as an API 28 regression if Android 9 does not implement that restriction.

### Required cross-version checks

- **App discovery:** compare the launcher app list and protected screen-reader/TTS package detection on API 28 and API 30+. Verify that the manifest queries are sufficient on modern Android and that an incomplete query result is not interpreted as proof that a package is absent or safe.
- **Unsupported network attribution:** on API 28, confirm every feature depending on getConnectionOwnerUid() is explicitly unavailable. Keep the pure policy evaluator tests, but do not claim live per-app network attribution.
- **Foreground-service lifecycle:** on API 28, verify the normal foreground-service permission and visible notification path. On API 31+, verify legitimate foreground start paths and background-start denial handling. On API 34, verify each declared service type and its required permission.
- **Notification permission:** API 28 has no POST_NOTIFICATIONS runtime prompt. Test that flow only on API 33+; on API 28 verify normal notification-channel/foreground-service behaviour instead.
- **Power management:** include screen-off, idle, app standby and reboot checks. Android 9 already has battery and standby limits, and OEM ROMs may add their own behaviour. Record actual results instead of assuming the older OS is more forgiving.
- **Fail-safe behaviour:** when an API is missing, permission is denied, package visibility is incomplete, or a service is rejected, show an understandable unavailable/error state. Never silently widen access, switch to allow-all, or report an enforcement feature as active.

### Platform reference links

- [Android 9 behaviour changes for all apps](https://developer.android.com/about/versions/pie/android-9.0-changes-all)
- [Android 9 foreground-service requirements for apps targeting API 28+](https://developer.android.com/about/versions/pie/android-9.0-changes-28)
- [Android 10 behaviour changes](https://developer.android.com/about/versions/10/behavior-changes-all)
- [ConnectivityManager.getConnectionOwnerUid() API reference](https://developer.android.com/reference/android/net/ConnectivityManager#getConnectionOwnerUid(int,java.net.InetSocketAddress,java.net.InetSocketAddress))
- [Android 11 package visibility](https://developer.android.com/training/package-visibility)
- [Android 12 behaviour changes](https://developer.android.com/about/versions/12/behavior-changes-12)
- [Android 12 foreground-service start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [Android 13 notification runtime permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)
- [Android 14 foreground-service type requirements](https://developer.android.com/about/versions/14/changes/fgs-types-required)

## Safety rules

- Use preview mode only. Do not run `dpm set-device-owner` and do not activate Device Owner from ADB or Android Settings.
- Do not enable kiosk lockdown, uninstall blocking, factory-reset restrictions, always-on VPN, or VPN lockdown.
- Do not replace another VPN. Android permits one active VPN at a time; record whether another VPN was already configured before testing.
- Use a temporary test PIN, not a PIN reused elsewhere.
- Keep access to Android Settings and the existing Home app available.
- Stop immediately if the test device loses ordinary navigation, network access, screen-reader speech, or a reliable route back to Android Home.

## Before testing

Record:

- Device: Samsung Galaxy S4 mini.
- ROM: Pixel Experience.
- Android version and API level (expected Android 9 / API 28).
- Little Guardian branch and commit SHA used for the APK.
- Screen reader: TalkBack or SandFly, including version if known.
- Selected Android text-to-speech engine (eSpeak-NG if installed).
- WebView provider and version, if Android exposes it in Settings.

Install the debug APK from the CI artifact for the exact commit under test. Confirm that its package is `com.localguardian.littleguardian`, so it can be distinguished from the original Text Launcher package.

## Test sequence

### 1. Fresh install and role choice

1. Install Little Guardian without removing the original launcher.
2. Open it from the app list.
3. Confirm the first screen offers clearly named Child's device and Parent's phone choices.
4. Select Child's device.
5. Confirm it enters the Child setup path and does not unexpectedly return to the role chooser.
6. Close and reopen the app. Confirm the Child role persists.
7. Confirm the original launcher remains installed and Android Settings remains available.

Do not select Parent's phone on the S4 if it is being used as the Child test device. The Parent Key screen is currently a placeholder and does not yet provide real pairing or recovery.

### 2. Screen-reader and keyboard access

With TalkBack or SandFly already enabled:

1. Open Little Guardian from the app list.
2. Navigate every first-run screen using swipe navigation, not just touch exploration.
3. Confirm each heading, choice, text field, status, button and error message is announced meaningfully.
4. Confirm the Child launcher exposes labelled search, app-list and Parent controls.
5. Enter Parent controls and confirm the PIN field, Unlock action, errors and lockout explanation are announced.
6. Move through the parent settings using swipe navigation and, where available, a physical keyboard.
7. Increase Android font size and repeat the key flows.
8. Open the accessibility and text-to-speech settings shortcuts. Confirm they open Android Settings rather than a blank or unrelated screen.
9. Test the selected TTS engine from the app's parent controls.

eSpeak-NG is a text-to-speech engine, not a screen reader. Verify the screen reader and speech engine separately. Do not count a spoken TTS test as proof that TalkBack or SandFly navigation works.

Record any unlabeled control, duplicated announcement, invisible focus target, disappearing control, focus trap, speech interruption, or control that cannot be reached without precise sighted tapping.

### 3. Parent PIN and approved apps

1. Create a temporary parent PIN.
2. Enter one incorrect PIN and confirm access is refused with an announced explanation.
3. Enter the correct PIN and confirm Parent controls open.
4. Approve one harmless test app.
5. Confirm the launcher lists only approved apps and launches the selected app.
6. Confirm speech and accessibility services are not offered as child-selectable apps.
7. Reopen Parent controls and verify settings remain saved after leaving the app.

### 4. Usage Access and daily allowance

1. Open the Usage Access explanation from Parent controls.
2. Follow the Android Settings shortcut and grant Usage Access explicitly.
3. Return to Little Guardian and confirm the permission state is refreshed correctly.
4. Set a short test allowance.
5. Use an approved app, switch away, return, and confirm measured foreground time behaves sensibly.
6. Test the parent-granted extra-time action and confirm the displayed remaining time changes.
7. Revoke Usage Access from Android Settings and confirm the app explains that app-time enforcement is unavailable rather than pretending it is active.

The app must not count its own monitor, Android Settings, the selected screen reader, or the selected TTS provider as ordinary child app usage.

### 5. Learning-sites browser

Use a controlled HTTPS test site and a deliberately unapproved hostname. Do not rely on a public learning site remaining unchanged.

1. Add the test hostname to the parent's approved list.
2. Open the built-in browser and confirm the approved page loads.
3. Try an unapproved host and confirm navigation is blocked with an understandable message.
4. Test a link or redirect to an unapproved host.
5. Test a subresource or embedded frame from an unapproved host where the controlled test page supports it.
6. Confirm certificate errors are not bypassed.
7. Confirm site permission and location requests are denied.
8. Confirm downloads, pop-ups, local-file access and mixed content remain disabled.
9. Set a short browser-only allowance and confirm the browser stops when it expires.
10. Reopen the browser and confirm parent settings remain intact.

These checks validate Little Guardian's WebView policy. They do not prove that other apps or their embedded browsers are filtered.

### 6. Experimental VPN lifecycle — optional

Only run this section when the parent screen clearly labels the feature as an experimental no-traffic-routing prototype and no other VPN is in use.

1. Read the on-screen explanation before starting.
2. Confirm Android's VPN consent screen names Little Guardian.
3. Grant consent and confirm the app reports the service state accurately.
4. Confirm the visible ongoing notification appears.
5. Use the in-app Stop control and confirm the state returns to Off.
6. Start it again and use the notification's Stop action.
7. Revoke its VPN permission from Android Settings and confirm the app detects the revocation and clears stale Active state.
8. Confirm normal network access is available after Stop and after revoke.

The current Stage 0 tunnel has no destination routes and no DNS servers, and it does not inspect or forward packets. A successful lifecycle test is **not** proof of internet filtering or child protection.

If the VPN consent screen, Stop action, or ordinary network restoration behaves unexpectedly, stop this section and record the failure. Do not continue by enabling lockdown.

### 7. Restart and ordinary recovery

1. Close and reopen Little Guardian.
2. Restart the phone while it remains in preview mode.
3. Confirm the Child role and parent settings remain intact.
4. Confirm the app has not silently enabled Device Owner, kiosk mode, VPN lockdown, or uninstall blocking.
5. Confirm Android Home and Settings can still be opened.
6. Switch the default Home app back to the original launcher through Android Settings if Little Guardian was selected as Home.
7. Confirm the original launcher opens normally.

## Results template

For each test, record:

- Test name:
- Pass / Fail / Blocked:
- App commit:
- Android build:
- Screen reader and version:
- TTS engine:
- What happened:
- Exact error text or spoken announcement:
- Safe recovery route used:

Do not record children's personal data, real PINs, account details, or unrelated device information in test reports.

## What this plan does not certify

A successful Android 9 run does not certify:

- Device Owner activation or removal.
- Strong kiosk enforcement.
- Protection against factory reset or hardware recovery.
- Parent Key pairing, QR signing, or lost-parent-phone recovery.
- Per-app packet attribution or domain filtering.
- Compatibility with every Android 9 ROM or every screen-reader/TTS combination.

Those remain separate release gates. Device Owner must stay disabled on an everyday family device until an independent parent-held recovery method has been implemented and physically proven.
