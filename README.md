# Little Guardian

A local-first child-mode launcher derived from the lightweight Text Launcher project.

Primary test device: Unisoc M7152P_EEA, Android 12 (API 31), 32-bit ARM userspace.

## First-version scope

- Plain text launcher.
- A short parent-approved list of learning apps and one or two games.
- Built-in learning-sites browser with a strict HTTPS host allowlist.
- Daily time allowance for child-mode apps and sites.
- PIN-protected parent settings.
- Local configuration only: no account, cloud service, subscription, advertising, location tracking, or remote monitoring.

## Current branch status

This branch is the foundation only. It adds a Device Admin receiver, a Device Owner policy wrapper, a tested HTTPS host-matching helper, a tested daily time-budget calculation, and GitHub Actions build/test automation.

The browser screen, parent PIN, daily usage collection, automatic time-expiry enforcement, and recovery/removal flow are not complete. Do not assign Device Owner or enable kiosk policies from this foundation build.

## Separate install identity

The original launcher is installed as 'ademar.textlauncher'. This fork builds as 'com.localguardian.littleguardian' so the demo can be installed beside the existing launcher without an APK signature conflict. The existing launcher remains untouched.

## Build

Run './gradlew testDebugUnitTest assembleDebug'. The installable debug APK is written to 'app/build/outputs/apk/debug/app-debug.apk'. GitHub Actions also publishes it as an artifact.

## Device Owner safety

A Device Owner can prevent normal uninstall and restrict Settings, navigation, notifications, and the power menu. Before provisioning, the project must have a working parent PIN, a tested disable/recovery flow, a working allowlist/browser, and a time tracker tested across app switches, screen-off, reboot, and local midnight.

Do not run the dpm set-device-owner command on the tablet until those pieces have been implemented and verified. Factory reset/recovery access and hardware-level forced shutdown cannot be guaranteed against by an ordinary launcher.

## Upstream

The original Text Launcher code and MIT licence notice are retained. Child-mode and device-management additions are maintained in this fork.
