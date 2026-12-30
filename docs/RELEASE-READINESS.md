# Little Guardian release readiness

**Current status: engineering alpha, not a family-use release.**

The current Android configuration identifies itself as version `0.2.0-guardian-alpha.3`, application ID `com.localguardian.littleguardian`, minimum Android API 26 and target API 34. The automated workflow produces a debug APK; it does not yet certify a signed release APK or a store-ready release.

## What can be used today

The safest useful evaluation mode is **Child launcher preview without Device Owner**:

- A local Child installation can show the approved app list and launch its built-in HTTPS learning-sites browser.
- Parent settings on the Child device are protected by the local PIN.
- Usage Access can support the optional app-time allowance when the parent explicitly grants it.
- The built-in browser applies its own approved-host rules and local website limits.
- Android remains in ordinary user mode. Little Guardian does not prevent a child from opening other launchers, browsers, Android Settings, or other app features outside its own screen.

This is a supervised technical preview, not a whole-device parental-control product. It should be tested on a spare or recoverable device, not treated as a protection boundary for unsupervised everyday use.

## What is not ready

| Area | Current state | Release consequence |
|---|---|---|
| Parent phone / Parent Key | The second installation role opens a compact placeholder screen. No Keystore identity, supervised pairing, QR scanner, signed approvals or durable replay protection are connected. | A separate Parent phone cannot yet manage a Child installation. |
| Independent recovery | No physically separate lost-parent-phone / forgotten-PIN recovery kit has been implemented and validated. | Device Owner must remain lab-only; do not provision it on an everyday family device. |
| Whole-device enforcement | Preview mode controls Little Guardian's own launcher and browser only. | Do not claim it blocks other browsers, apps, Settings, app installs or network traffic. |
| CI validation | The latest role-return/keyboard batch still needs a clean full workflow run after its asynchronous lifecycle assertion fix and the new tests. | No release candidate until the complete suite passes at both font scales. |
| Screen-reader validation | Keyboard UI tests exist; TalkBack service coverage is conditional on the emulator image. | Manual TalkBack, SandFly and eSpeak-NG checks are still required. |
| Memory validation | Emulator PSS checks are being added. The Unisoc tablet still needs real idle, launcher, WebView and monitor measurements. | Do not claim low-memory suitability until hardware measurements are recorded. |
| Device compatibility | Android 12 emulator coverage exists; real Android 9 and Android 16 hardware checks remain open. | The emulator does not prove OEM-specific Home, VPN, permission or accessibility behaviour. |
| Release packaging | CI currently uploads a debug APK; release signing and an install/upgrade verification run are not yet part of the workflow. | No signed public APK or release tag yet. |

## Gates for a useful public preview

1. Get the full Android build, JVM and instrumentation suite green at normal and 1.3× font scales, including the new TalkBack probe (or an explicit documented skip when the emulator lacks TalkBack), memory samples and end-to-end journey.
2. Complete manual keyboard-only and screen-reader testing with TalkBack/SandFly and eSpeak-NG on real hardware. Record first-focus and speech behaviour.
3. Measure PSS, startup, idle battery and monitor behaviour on the Unisoc Android 12 tablet; also smoke-test the Moto G55 Android 16 and Galaxy S4 mini Android 9.
4. Build a locally signed release APK, install it cleanly, update an existing Child installation without changing its role or Home state, and verify ordinary uninstall / Home restoration in preview mode.
5. Publish honest scope notes: preview mode is not whole-device enforcement, the Parent Key is not paired, and Device Owner is not enabled.

## Additional gates before everyday family protection

- Finish the Parent Key Keystore identity, supervised pairing and QR approval flow.
- Add a durable child-side anti-replay store and verify tampered, expired, repeated and wrong-device approvals fail closed.
- Design and physically validate the independent forgotten-PIN / lost-parent-phone recovery kit.
- Only then consider enabling Device Owner, after repeated rollback and power/recovery tests on each target ROM.
- Test interrupted setup, app update, process death, reboot, permission revocation and recovery with the actual screen readers enabled.

## Honest distance estimate

Little Guardian is beyond a mock-up: the Child launcher, local Parent controls, first-run wizard, approved-sites browser, usage monitoring foundations, and substantial role/service isolation tests exist. The current blocking work is not cosmetic; CI still has a role-return test race and the new emulator/readiness coverage has not yet passed.

A limited **supervised preview** is the nearer milestone, after clean CI, the physical accessibility and compatibility checks, memory measurements, and signed install/upgrade validation. A **daily-use family release with a separate Parent phone and strong lockdown** is materially further away because Parent Key pairing and independent recovery are not implemented. No Device Owner release should be scheduled until those safety pieces are complete and hardware-validated.
