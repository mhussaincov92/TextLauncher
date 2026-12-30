# Little Guardian Android Compatibility Laboratory

**Plan updated:** 30 December 2026  
**Status:** Investigation and staged implementation plan; no additional emulator matrix has been enabled.  
**Repository:** `mhussaincov92/TextLauncher`

## Purpose

Little Guardian must remain dependable across older Android devices, modern Android releases, Android Go devices, ordinary Android devices, small phones and tablets. The test laboratory should catch platform regressions early without booting every Android release for every commit or confusing emulator results with real-device proof.

This document defines the smallest useful staged strategy. It does not authorise a broad CI matrix, Device Owner provisioning, kiosk lockdown, or VPN lockdown.

## 1. Current project and CI baseline

The current application configuration on `feature/little-guardian-foundation` is:

| Setting | Current value |
|---|---|
| Application ID | `com.localguardian.littleguardian` |
| Minimum SDK | 26 (Android 8.0) |
| Compile SDK | 34 |
| Target SDK | 34 |
| Java source / target | 11 |
| Gradle toolchain | Java 17 |
| Version | `0.2.0-guardian-alpha.3` |

The routine workflow currently builds with Android SDK 34 and runs the full instrumentation suite on an API 31 (Android 12) x86_64 Google APIs emulator. It uses two CPU cores, a Pixel 2 hardware profile, headless/no-audio mode, and runs once at the normal font scale and again at 1.3x. JVM tests and debug APK creation happen in the same workflow.

A separate workflow exists on `test/android-9-compatibility`. It runs selected legacy suites on API 28 at normal and 1.3x font scale. That branch is independent and must remain so until the owner explicitly approves integration.

The main workflow uses per-ref concurrency with `cancel-in-progress: false` and `queue: max`. Preserve the queue: new commits must not cancel an active emulator run or silently replace the backlog.

### Evidence and known gaps at plan creation

- The API 28 lane's run #4 completed with one failure in `LearningSitesBrowserBoundaryTest.webViewSettingsDisableLocalFilesMixedContentPopupsAndThirdPartyCookies`. The TalkBack tests were skipped because the image did not expose an installed TalkBack service. The WebView failure must be investigated against the actual WebView provider/version and feature support; do not simply skip the security assertion.
- The Android 9 emulator does not reproduce the Galaxy S4 mini ROM, hardware, vendor power management, installed WebView provider, or the user's TalkBack/SandFly and eSpeak-NG combination.
- The main branch's run #117 for commit `7b58707` was still in progress at the time this document was drafted. A running job is not a passing result.
- No emulator result proves genuine Android Go behaviour or the performance of the physical Unisoc tablet.

Check the linked workflow run and commit SHA whenever using a result as release evidence. Results only apply to the exact SHA tested.

## 2. Recommended Android coverage

Do not use a full copy of every instrumentation test on every API level. Use a full suite on one stable baseline, then small suites tied to meaningful platform changes.

| Android release | API | Recommended coverage | Why it matters |
|---|---:|---|---|
| Android 8.0 | 26 | Minimum-SDK build/install smoke when practical | Establishes the declared minimum. The existing API 28 test does not prove API 26 compatibility. |
| Android 9 | 28 | Dedicated legacy compatibility suite | Older WebView, VPN lifecycle, role boundaries, basic foreground-service behaviour and real S4 follow-up. |
| Android 10 | 29 | Focused API-29 feature-gating tests | `ConnectivityManager.getConnectionOwnerUid()` first exists at API 29; verify API 28 reports this capability unavailable rather than substituting a weaker decision. Also check Android 10 permission/storage and background behaviour where used. |
| Android 11 | 30 | Focused package-discovery tests | Package visibility filtering affects apps targeting API 30+. Verify the manifest queries discover only what the app needs, including launchable apps, TTS engines and accessibility services. |
| Android 12 | 31 | Full routine instrumentation suite | Current CI baseline. Covers role flows, services, navigation, browser policy, integration and regression checks. |
| Android 12L | 32 | Targeted tablet and large-screen layout suite | Useful for the tablet UI, resizing, configuration changes and focus order. It is not necessary to duplicate the full API 31 suite unless a real API-32-specific regression appears. |
| Android 13 | 33 | Focused notification-permission suite | Test notification permission granted and denied, and confirm foreground-service status and Stop/recovery remain understandable. |
| Android 14 | 34 | Focused foreground-service and VPN suite | Current target SDK. Validate each declared foreground-service type/permission and the VPN service's eligibility and promotion path. |
| Android 15 | 35 | Target-SDK migration suite when target is raised | Exercise changes activated by targeting API 35, including edge-to-edge and foreground-service time limits where applicable. Running on API 35 while still targeting 34 is a different test. |
| Android 16 | 36 | Current-OS compatibility smoke and feature-specific tests | Catch changes affecting all apps and test newer platform behaviour without making this a second full routine suite. |
| Android 17 | 37 | New-OS smoke plus dedicated memory/process-survival suite | Android 17 introduces app memory limits based on device RAM; test memory pressure, process termination and state restoration. |

Android 17 (API 37) was released on 16 June 2026. Its memory limits are based on device total RAM and can terminate an app process that exceeds its limit. Treat this as a specific test priority rather than assuming an API 31 PSS ceiling proves API 37 safety.

**Important distinction:** Android version and target SDK are two separate axes. Some behaviour changes depend on the OS running the app; others activate only when the app targets a particular API. Every report must record both. A result on API 35 with target SDK 34 does not certify the target-35 behaviour changes.

### Version-specific test ownership

- **API 28:** Legacy availability, host policy, WebView provider capability, VPN consent/start/stop, role isolation, and no unsupported API fallback.
- **API 29:** API-29-only network attribution capability and fail-closed behaviour when unavailable on API 28.
- **API 30:** Package visibility, explicit manifest `<queries>`, and safe handling of incomplete package results.
- **API 31:** Foreground-service start restrictions for the app's target level, exported-component declarations, and visible-parent start paths.
- **API 33:** Notification permission granted/denied, channels, foreground-service status and recovery controls.
- **API 34:** Correct foreground-service types and permissions; distinguish the usage monitor from the VPN service.
- **API 35+:** Add tests when the target SDK is raised and when the app uses affected platform features. Do not pre-emptively duplicate all tests on every release.
- **API 37:** Memory cap/process death, cold restart, state restoration, user-visible error state and preservation of the selected installation role.

When a platform capability is absent, the expected behaviour is an explicit, understandable unavailable state. Never silently allow all traffic, widen the app/site allow-list, or report a protection service as active when it is not.

## 3. Android Go and standard Android are different test dimensions

Android Go is an Android system configuration for entry-level devices; it is not a separate API level and should not result in a separate Little Guardian APK. Keep one application ID and one installable APK unless concrete evidence requires a different build.

The Android Developers Go-edition guidance lists these minimum device-RAM requirements:

| Go-edition release | API | Published minimum device RAM |
|---|---:|---:|
| Android 9 | 28 | 512 MB |
| Android 10 | 29 | 512 MB |
| Android 11 | 30 | 1 GB |
| Android 12 | 31 | 1 GB |
| Android 13 | 33 | 2 GB |

These are Go-device eligibility requirements, not the amount of RAM available to Little Guardian. Do not extrapolate an unlisted threshold to later Go releases without checking updated Android documentation.

Use three distinct test profiles:

1. **Standard Android emulator:** the ordinary Google APIs image used for repeatable functional tests.
2. **Constrained emulator:** explicitly restrict virtual RAM, CPU cores and storage where useful. This can expose memory pressure, process recreation and slow-device issues.
3. **Physical Android Go device:** the Unisoc Android 12 Go tablet. This is the only one of the three that proves behaviour on the actual Go build, vendor kernel, 32-bit ARM environment and OEM power management.

The emulator runner supports virtual RAM size, heap size and CPU-core settings, but setting an AVD to a small RAM value does not turn it into a certified Android Go device. The system image, low-RAM device flag, system components, memory policy and OEM customisations are separate variables.

For every emulator and physical-device report, capture where available:

- Android release, API level, build fingerprint and security patch.
- Device model, ABI/bitness, total RAM and available RAM.
- `ActivityManager.isLowRamDevice()` and `getMemoryClass()`.
- Screen size/density and font scale.
- WebView provider package and version.
- Screen reader, TTS engine and versions.
- Little Guardian commit SHA, APK hash and target SDK.

Do not label a run "Android Go" just because the AVD has 1–2 GB assigned RAM.

## 4. Low-memory and process-survival testing

The existing `GuardianMemoryFootprintTest` is a useful first regression probe. It samples PSS, Java heap and native heap in the Child launcher, Parent Key and local WebView states. Its initial PSS ceilings are provisional regression ceilings, not measured physical-device budgets.

One measurement limitation must be explicit: the test tries to add same-package processes visible through `ActivityManager`, but falls back to `Debug.getPss()` for the current process when other processes are unavailable. A fallback sample may therefore omit a separate WebView renderer. Logs and release reports must say whether the value is current-process PSS or an aggregate of visible app-owned processes. Do not report it as complete package memory unless all relevant processes were included.

Required memory scenarios:

- Fresh launch, idle Child launcher, app-list/search use and Parent controls.
- Browser opening, local page load, leaving browser and returning.
- Screen off/on, background/foreground transitions and process recreation.
- Low-memory trim callbacks and OS-initiated process death.
- Restore role, PIN-protected parent entry, approved apps/sites and settings after restart.
- Check for duplicate services, stale "active" status, orphaned WebViews and retained Activity references.
- Record PSS, Java/native heap, process count, startup-to-first-focus and UI responsiveness.
- On API 30+, capture process-exit information where available; on API 37, correlate process death with memory pressure and available diagnostics.

Keep WebView lazy and destroy it when no longer needed. Do not save RAM by disabling hardware acceleration globally, lowering screen-reader priority, changing TTS selection, suppressing Android animations for the user, or interfering with accessibility services.

## 5. Accessibility validation

Accessibility is a release gate, not a best-effort extra.

### Automated emulator coverage

- Keyboard-only navigation and predictable focus order on all important setup and parent screens.
- Meaningful labels, hints, error messages and status announcements.
- Normal font scale and 1.3x font scale; add a larger setting if real layout issues justify it.
- Child/Parent role selection, PIN entry, parent controls, settings shortcuts and recovery navigation.
- TalkBack service activation only on an image where the real service is installed and available.
- Preserve instrumentation logs showing installed/enabled accessibility services and skipped-test reasons.

The current headless CI uses `-noaudio`. It cannot prove spoken output quality, speech timing, pronunciation or whether speech is intelligible through the device's audio path. A test that enables TalkBack and navigates controls is not an audible TalkBack certification. A skipped TalkBack test is not a pass.

### Physical-device checks

On the Galaxy S4 mini and Unisoc tablet, perform real swipe navigation and keyboard checks with the screen reader actually used on the device. Test TalkBack/SandFly and eSpeak-NG independently: eSpeak-NG is a speech engine, not a screen reader. Check that app controls remain reachable, speech is not interrupted, dialogs and notifications are announced, and no lockout or recovery path depends on sighted-only interaction.

A Play Store emulator image may help with TalkBack availability, but it still cannot validate the user's SandFly/eSpeak-NG combination or physical audio behaviour.

## 6. GitHub Actions structure

Keep the current workflow lean. Do not create a large API matrix at this stage.

### Level 1 — Routine development

Run on every push to the active development branch:

- JVM unit tests.
- Compile/build and debug APK.
- Full API 31 instrumentation suite at normal and 1.3x font scale.
- Upload test reports and the exact-SHA debug APK.

This is the current routine workflow. Keep its concurrency queue behaviour.

### Level 2 — Targeted compatibility regression

Maintain separate, focused suites for platform changes that cannot be validated on API 31:

- API 28 legacy lane.
- API 30 package visibility.
- API 33 notification permission.
- API 34 foreground-service/VPN requirements.
- API 29 network attribution when that feature is implemented.

Run the smallest relevant test classes, not the full suite on every version. Trigger these on relevant code changes or as an explicit release gate. Preserve reports and record actual image/provider details.

### Level 3 — Modern Android and release validation

Before a supervised preview or release candidate:

- Run the appropriate compatibility suite on API 35/36 and API 37.
- Run the API 37 memory/process-survival suite.
- Run a constrained emulator profile.
- Complete physical Android 9 and Android 12 Go checks.
- Run the Android 16 physical smoke test on the Moto G55 only when a real-device-specific check is justified.

Start with at most two emulator jobs running in parallel. Increase parallelism only after observing queue time, runner availability and actual workflow duration. Avoid a full 10-version matrix on every push.

### Runtime and runner estimate

The API 28 run #4 took approximately five minutes from workflow start to its first failing instrumentation pass, including setup/boot and test execution. That is a single observed run, not a guarantee. An added emulator job should initially be budgeted as several runner-minutes; boot time, SDK download/cache state, API image and test count will change the result. Two jobs in parallel may reduce wall-clock time while consuming the combined runner-minutes.

Measure actual durations over several successful runs before committing to a wider matrix. Keep standard public GitHub-hosted runners and KVM-backed emulator execution; no paid device farm or self-hosted runner is justified by the current evidence.

## 7. Physical-device validation matrix

| Device | Role in the lab | What it uniquely proves |
|---|---|---|
| Samsung Galaxy S4 mini, Pixel Experience, Android 9/API 28 | Legacy physical reference | Actual older ROM, WebView provider, hardware, screen reader/TTS interaction, installation and Home recovery. |
| Unisoc M7152P_EEA tablet, Android 12 Go, 32-bit ARM | Primary low-resource physical reference | Genuine Go build, 32-bit ABI, actual RAM pressure, OEM process killing, battery/idle behaviour, TTS/screen reader and tablet layout. |
| Motorola Moto G55 5G, Android 16 | Occasional modern physical smoke test | OEM Android 16 behaviour, current permission/service flows and real-device upgrade checks. Do not make it a routine CI dependency. |

For each physical run, record the exact APK commit/hash and test checklist. Never extrapolate a result from one manufacturer's Android build to every device on that API level.

## 8. Release gates

A supervised technical preview must not proceed until:

1. Routine API 31/JVM CI passes at both font scales on the candidate SHA.
2. API 28 legacy failures are resolved or explicitly classified with a safe, evidence-backed limitation.
3. Relevant API 30, 33 and 34 targeted platform tests pass.
4. Manual keyboard and physical screen-reader testing is completed on at least the Unisoc tablet and one other supported device.
5. Actual Unisoc memory, startup, idle/battery and WebView measurements are recorded.
6. Installation, upgrade, process death, ordinary uninstall and Home restoration are validated.
7. A locally signed release APK is install/upgrade tested and the product's preview limitations are clearly stated.

Everyday family protection has additional separate gates: real Parent Key identity and pairing, signed approvals, durable anti-replay protection, physically independent recovery, and safe rollback validation. Emulator coverage cannot replace these. Device Owner and kiosk/lockdown work remain disabled until the independent recovery path is physically demonstrated.

## 9. Incremental implementation order

1. Stabilise the existing API 28 and API 31 lanes; fix the WebView provider/capability assertion without weakening the security policy.
2. Add an API 30 package-visibility test focused on the manifest queries and safe discovery behaviour.
3. Add API 33 notification-permission tests for granted and denied states.
4. Add API 34 foreground-service/VPN eligibility tests for the current target SDK.
5. Add an API 29 capability test when the per-app attribution feature is implemented.
6. Add API 37 memory/process-survival coverage and one constrained-RAM emulator profile.
7. Add API 35/36 target-SDK migration checks when the target SDK is raised or affected functionality changes.
8. Keep API 32 tablet layout checks focused; verify Go behaviour on the physical Unisoc device.

No step requires a separate Go APK. No step authorises a large matrix before earlier evidence justifies it.

## 10. References

- [Android platform/API levels](https://developer.android.com/guide/topics/manifest/uses-sdk-element)
- [Android app compatibility and behaviour changes](https://developer.android.com/guide/app-compatibility)
- [Android Go edition and minimum RAM requirements](https://developer.android.com/guide/topics/androidgo)
- [Android 17 release announcement](https://android-developers.googleblog.com/2026/06/Android-17.html)
- [Android 17 memory-efficiency guidance](https://android-developers.googleblog.com/2026/06/prioritizing-memory-efficiency-steps-for-android-17.html)
- [ReactiveCircus Android Emulator Runner inputs](https://github.com/ReactiveCircus/android-emulator-runner/blob/main/action.yml)
- [Android 12 foreground-service background-start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [Android 13 notification runtime permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)
- [Android 14 foreground-service type requirements](https://developer.android.com/about/versions/14/changes/fgs-types-required)
