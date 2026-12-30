# Little Guardian emulator and constrained-device test strategy

**Status:** initial CI stress matrix; refine only from measured results.  
**Workstream:** `test/android-9-compatibility`.  
**Last reviewed:** 2026-12-30.

## Purpose

Use repeatable Android Virtual Devices (AVDs) to expose compatibility, lifecycle, accessibility, and resource-related defects before a build reaches a family device. The goal is not merely to make CI green: failures must be reproduced, explained, and fixed without weakening meaningful assertions.

This plan supplements, rather than replaces, the Android 9 legacy lane and physical-device checks.

## Branch and safety boundaries

- Keep this work on `test/android-9-compatibility`.
- Do not edit `feature/little-guardian-foundation` or `master`.
- Do not merge, cherry-pick, open a PR, publish a release, or change branch protections without explicit approval.
- Do not manually dispatch, rerun, or cancel GitHub Actions. Let pushes create automatic runs.
- Keep workflow concurrency configured not to cancel active runs; collect each matrix lane's result.
- Use preview mode only. Never enable Device Owner, kiosk lockdown, uninstall blocking, always-on VPN, or VPN lockdown.
- Keep Android Settings and the original Home app available in any physical-device test.
- Never turn an unavailable capability into an allow-all decision or describe a prototype as enforcement.

## Coordination with the main development iteration

The main/foundation iteration owns the remaining first-run wizard ActivityScenario lifecycle race and its repeatable CI proof. This Android 9 iteration must not duplicate or import that fix. Its current product investigation is WebView Safe Browsing: determine why the Android 9 provider reports successful initialisation while the Learning Sites WebView reports the setting disabled, and establish the protection actually available.

Share findings through repository documentation and exact commit/run references. Keep code changes and test conclusions within the assigned branch.

## How emulator execution works

GitHub Actions does not share the developer's local emulator. Each matrix job on a GitHub-hosted runner creates and boots its own AVD using `reactivecircus/android-emulator-runner@v2`, runs its assigned tests, uploads reports, and then shuts the emulator down.

The stress workflow deliberately limits itself to two concurrent matrix jobs. This gives us multiple distinct device configurations without flooding the runner pool or making resource-related test failures harder to interpret. `fail-fast: false` ensures one failing configuration does not cancel the others.

The workflow configures guest AVD CPU cores, guest RAM, and the AVD heap setting. These settings are useful constraints, but they are not the same as throttling the physical GitHub runner CPU or imposing an exact per-process memory ceiling. One emulated CPU core is not equivalent to a slow Unisoc or Snapdragon core. A low-RAM AVD is not, by itself, proof that Android issued a low-memory trim callback. Reports must state these limitations.

The AVD action inputs are documented at:
- https://github.com/ReactiveCircus/android-emulator-runner
- https://github.com/ReactiveCircus/android-emulator-runner/blob/main/action.yml

## Initial automated matrix

The companion workflow is `.github/workflows/emulator-stress-matrix.yml`. It runs automatically when this branch receives a push. It does not have a manual-dispatch trigger.

| Lane | Android | Guest CPU | Guest RAM | AVD heap setting | Font scale | Purpose |
|---|---:|---:|---:|---:|---:|---|
| API 28 standard | 9 / 28 | 2 cores | 2048 MB | 512 MB | 1.0 | Legacy control configuration |
| API 28 constrained | 9 / 28 | 1 core | 1536 MB | 256 MB | 1.3 | Older OS with limited resources and larger text |
| API 31 constrained | 12 / 31 | 1 core | 1536 MB | 256 MB | 1.0 | Android 12 restrictions under constrained guest resources |
| API 34 standard | 14 / 34 | 2 cores | 2048 MB | 512 MB | 1.0 | Current target-SDK platform behaviour |

These are starting profiles, not claims that every Android Go device has these specifications. Adjust them only with a written reason and retain a known baseline for comparison.

## Tests in each lane

The matrix runs the focused Guardian instrumentation suites:

- `GuardianInstallRoleEntryPointTest`
- `GuardianServiceRoleBoundaryTest`
- `GuardianNetworkFilterLifecycleTest`
- `LearningSitesBrowserBoundaryTest`
- `GuardianTalkBackEmulatorTest`

The existing Android 9 workflow remains the legacy regression gate and continues to exercise normal and enlarged font scales. The standard Android workflow remains responsible for the wider JVM and Android 12 suite. Do not silently remove tests from either workflow to get a green result.

TalkBack-dependent tests may report **skipped** when the emulator image does not contain the TalkBack service. A skip is not a pass. Physical screen-reader and TTS checks remain required.

## Stress areas and next stages

The first matrix establishes reproducible AVD profiles. Subsequent focused batches should add testable pressure and recovery scenarios, with evidence:

1. **Memory and process lifecycle:** record `/proc/meminfo`, app `dumpsys meminfo`, trim callbacks where a test can observe them, background/foreground transitions, force-stop and cold-start recovery. Do not call reduced AVD RAM a complete low-memory test.
2. **CPU and responsiveness:** compare the one-core and two-core lanes; record test duration and timeouts. Avoid flaky hard wall-clock assertions until stable baselines exist.
3. **Storage:** record free `/data` space; add a controlled low-storage test fixture before attempting to fill a device partition.
4. **Power and background execution:** test screen-off/idle, app standby, reboot and service recovery where the emulator exposes the behaviour. Confirm the same scenarios on physical hardware.
5. **Network resilience:** test loss/reconnection and unavailable endpoints using controlled test fixtures, not public websites that may change.
6. **Accessibility:** run normal and enlarged fonts, keyboard traversal, labels, focus order and content descriptions. Emulator tests cannot substitute for actual TalkBack/SandFly speech and gesture navigation.

Do not combine all stress dimensions into one random "torture" test. Each scenario should be repeatable, isolated, logged, and tied to a specific expected behaviour.

## Evidence required per run

Every lane should retain the Git commit SHA, lane name, Android release/API, emulator CPU/RAM/heap settings, font scale, test count, pass/fail/skip counts, test XML/HTML reports, and relevant emulator diagnostics.

The workflow captures device properties, memory information, data-partition free space, app memory information after instrumentation, and a bounded logcat excerpt. Use the exact SHA attached to the run when comparing results.

When a lane fails:
1. Identify the exact failing test and assertion from the XML and job logs.
2. Separate product defects, incorrect assumptions in tests, emulator/provider limitations, and infrastructure failures.
3. Reproduce on the same profile before changing code.
4. Add or adjust a focused test only when the expected behaviour is understood.
5. Preserve the failure evidence and document the reason for any platform-specific expectation.
6. Never delete an assertion merely because a device cannot satisfy it; decide and document whether the capability is required, unavailable, or an explicitly accepted limitation.

## Safe Browsing investigation notes

The diagnostic question has two distinct parts:

1. `WebView.startSafeBrowsing()` reports whether the provider successfully initialised the resources used by Safe Browsing. Android's API documentation says URLs are not guaranteed to be protected until this callback returns `true`; the method prepares resources and is not itself a read-back of an individual WebView's setting.
2. `WebSettings.getSafeBrowsingEnabled()` reports whether Safe Browsing is enabled for that WebView instance. Little Guardian's `LearningSitesActivity.createWebView()` explicitly calls `setSafeBrowsingEnabled(true)`, so a later `false` value requires investigation.

At the time of the first matrix setup, the app manifest had no `android.webkit.WebView.EnableSafeBrowsing=false` metadata. The Android 9 provider recorded by earlier CI runs was `com.android.chrome` version `69.0.3497.100`. Instrumentation records the provider/build, effective application metadata, GMS and Play Store package presence/enabled/version state, non-authoritative package-verifier setting hints, and the getter before and after explicit `setSafeBrowsingEnabled(false/true)` calls. The diagnostic test now treats provider warm-up and the effective per-WebView setting as separate facts; it no longer asserts that a successful warm-up must make the effective setting true.

The decisive source check was against the **exact Chromium 69.0.3497.100 tag** matching the provider observed in CI. In that version's `AwSettings.getSafeBrowsingEnabled()`, Chromium first reads `AwSafeBrowsingConfigHelper.getSafeBrowsingUserOptIn()`. If the result is known and false, the method returns false **before** consulting the per-WebView `mSafeBrowsingEnabled` value. That means the app can call `setSafeBrowsingEnabled(true)` and still correctly read back false when the provider's resolved Verify Apps / Safe Browsing user consent is opt-out. This is a direct explanation for the observed behaviour, not merely a current-version analogy.

The exact M69 helper does not read the two Android Settings keys directly. `AwSafeBrowsingConfigHelper.maybeEnableSafeBrowsingFromManifest()` calls `PlatformServiceBridge.querySafeBrowsingUserConsent()`. Its callback stores the returned value; a null/unknown result falls back to M69's default user opt-in, which is false. Separately, `AwContentsStatics.initSafeBrowsing()` invokes `PlatformServiceBridge.warmUpSafeBrowsing()`, which underlies the public `WebView.startSafeBrowsing()` callback. Therefore warm-up success and per-WebView user-consent state are separate provider operations and can legitimately disagree. The Secure `package_verifier_user_consent` and Global `upload_apk_enable` values collected by our diagnostics are clues, not proof of the exact M69 bridge response. We do not change consent settings. Android 11+ package visibility can hide GMS and Play Store from the app's PackageManager query; a failed lookup on API 30+ is labelled `not-found-or-hidden-by-package-visibility`, while host-side ADB diagnostics can inspect package presence separately.

Chromium's current Safe Browsing guidance also says that, for its GMS-based downstream WebView implementation, missing/disabled/out-of-date Google Play Services prevents real Safe Browsing checks (apart from test-only hard-coded URLs), and the user must opt into Google Play Protect's Verify Apps setting. That remains an additional provider-specific condition to check. Do not infer the user's consent from GMS package presence alone.

A behavioral test now loads Chromium's documented internal malware test URL, `chrome://safe-browsing/match?type=malware`, using the real Learning Sites WebView settings. It runs only when both provider warm-up and the WebView's effective Safe Browsing setting are enabled. Otherwise JUnit records an explicit **skip**, not a pass. When active, the test requires `onSafeBrowsingHit` to report the test URL as malware and responds with `backToSafety(false)`. This internal URL is only for testing; it is not a production browsing destination. The test temporarily replaces the WebView client only for this provider-level probe, leaving production HTTPS host allowlist logic and its independent tests unchanged. These allowlist restrictions do not substitute for malicious-site reputation checking.

References:
- [Android WebView Safe Browsing API](https://developer.android.com/reference/android/webkit/WebView#startSafeBrowsing(android.content.Context,android.webkit.ValueCallback))
- [Chromium Android WebView Safe Browsing implementation and GMS/Verify Apps requirements](https://chromium.googlesource.com/chromium/src/+/main/android_webview/browser/safe_browsing/README.md)
- [Exact Chromium 69 AwSettings getter and per-WebView consent gate](https://github.com/chromium/chromium/blob/69.0.3497.100/android_webview/java/src/org/chromium/android_webview/AwSettings.java)
- [Exact Chromium 69 Safe Browsing consent helper and default opt-in](https://github.com/chromium/chromium/blob/69.0.3497.100/android_webview/java/src/org/chromium/android_webview/AwSafeBrowsingConfigHelper.java)
- [Exact Chromium 69 PlatformServiceBridge consent and warm-up methods](https://github.com/chromium/chromium/blob/69.0.3497.100/android_webview/java/src/org/chromium/android_webview/PlatformServiceBridge.java)
- [Exact Chromium 69 Safe Browsing initialisation path](https://github.com/chromium/chromium/blob/69.0.3497.100/android_webview/java/src/org/chromium/android_webview/AwContentsStatics.java)
- [Exact Chromium 69 provider tests for hard-coded malware URLs](https://github.com/chromium/chromium/blob/69.0.3497.100/android_webview/javatests/src/org/chromium/android_webview/test/SafeBrowsingTest.java)
- [Chromium's documented hard-coded Safe Browsing test URLs](https://chromium.googlesource.com/chromium/src/+/main/android_webview/browser/safe_browsing/README.md#hard-coded-urls)

### Emulator matrix harness correction

The first matrix run (#1, run ID `52705460417`, initial workflow commit `6d61af3`) created the API 28 emulators and completed their Android boot. The first two jobs then stopped before instrumentation because the emulator action executes each parsed script line as a separate shell command; a multi-line brace group therefore failed with a shell syntax error. The `adb: device offline` line during early startup was transient and was followed by a successful boot. This was a CI script-harness defect, not an app test failure and not an emulator boot failure.

The workflow now invokes one checked-in script, `bash scripts/run-emulator-stress-tests.sh`, as a single command. That script waits for boot completion, collects provider/GMS/device diagnostics, records the Gradle test exit code correctly, restores font scale, and captures logcat/memory evidence even when instrumentation fails. Re-evaluate the next automatic run before treating this correction as validated.

## Physical-device validation

Emulators are repeatable CI instruments, not hardware replicas. The following checks remain separate:

- **Samsung Galaxy S4 mini, Pixel Experience, expected Android 9/API 28:** verify actual OS/API and WebView provider before testing. Validate swipe navigation with TalkBack or SandFly, selected TTS engine separately, role selection, Parent PIN, approved apps, Usage Access, browser restrictions, and normal recovery.
- **Android 12 Go tablet:** verify the actual API level, RAM, chipset and build first. This is essential evidence for low-resource behaviour and OEM background restrictions.
- **Moto G55 / Android 16:** optional cross-check, not a substitute for the older devices.

Use the debug APK built from the exact branch SHA. No physical-device test may activate Device Owner, kiosk mode, VPN lockdown, or uninstall restrictions.

## Known baseline issues at the time this plan was added

- **Matrix run #3 false-green:** the API 28 standard and constrained jobs executed instrumentation and each recorded one Safe Browsing diagnostic assertion failure plus TalkBack-dependent skips, but the script in that specific run used `if ! ./gradlew ...; then test_exit=$?`, which captures the negated status as zero. Those job conclusions are therefore not valid passes. The script was corrected in a later commit to capture the real Gradle exit status; use only subsequent runs to judge the test outcome.

- **Ownership split:** the main iteration owns the wizard ActivityScenario race and repeatable CI proof. The Android 9 iteration owns the Safe Browsing provider/setting investigation and documenting actual protection.

- Android 9 API 28 workflow runs #5 and #6 both failed in `LearningSitesBrowserBoundaryTest.safeBrowsingIsEnabledWhenTheActiveProviderSupportsIt`: the WebView Safe Browsing initialisation callback succeeded, but the newly created WebView reported the setting as disabled. This needs provider/API investigation; do not weaken the test or claim Safe Browsing is active.
- Android 12 workflow runs #118 and #119 reached the emulator instrumentation stage and failed two `FirstRunSetupRegressionTest` methods: `wizardRechecksUnselectedRoleWhenReturningFromSystemSettings` and `wizardRechecksParentRoleWhenReturningFromSystemSettings`. The recorded lifecycle failure is an ActivityScenario attempt to observe a role-redirected Activity after it had already reached DESTROYED. The main development branch has a later helper fix, but it must not be copied into this branch without a separate, reviewed change.
- TalkBack-specific tests were skipped on these emulator images because the TalkBack service was absent. This is an unresolved accessibility evidence gap, not a pass.

Recheck these statements against the latest automatic CI run before acting on them; they are a dated snapshot, not a permanent diagnosis.

## Release evidence is not implied

A green emulator matrix does not certify:
- Android Go or any particular OEM firmware;
- real low-memory behaviour or battery optimisation on physical devices;
- all TalkBack/SandFly and TTS combinations;
- Safe Browsing availability on every WebView provider;
- Device Owner, kiosk, VPN packet filtering, or parental-control enforcement.

Little Guardian is not ready for family-use release until product safety, accessible recovery, physical-device testing, and the applicable release checks have independently passed.
