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

Daily time measurement uses Android Usage Access for approved apps and records time spent in the built-in learning-sites browser. When Device Owner is active and the parent explicitly starts child mode, a visible foreground service checks the allowance and suspends approved apps when it is exhausted. Usage Access is a separate Android Settings grant; declaring the permission does not grant it. Device Owner policies are not activated automatically by installation. The parent can pause child mode from the PIN-protected parent screen. Runtime enforcement and the complete Device Owner removal/recovery route still require real-device testing. Do not provision Device Owner on the tablet until that recovery route has been verified.

## Separate install identity

The original launcher is installed as 'ademar.textlauncher'. This fork builds as 'com.localguardian.littleguardian' so the demo can be installed beside the original launcher without an APK signature conflict. The existing launcher remains untouched.

## Build

Run './gradlew testDebugUnitTest assembleDebug'. The installable debug APK is written to 'app/build/outputs/apk/debug/app-debug.apk'. GitHub Actions also publishes it as an artifact.

## Website policy

Parent entries are hostnames (for example, school.example.org), not complete URLs. Each approved host also allows its subdomains. Top-level browser navigation is restricted to HTTPS hosts on the approved list. External downloads are disabled. This is a navigation allowlist, not a network firewall: approved websites may load third-party resources inside a page.

## Device Owner safety

A Device Owner can prevent normal uninstall and restrict Settings, navigation, notifications, and the power menu. Before provisioning, the project must have a working parent recovery / disable-protection route and a time tracker tested across app switches, screen-off, reboot, and local midnight.

Do not run the dpm set-device-owner command on the tablet until those pieces have been implemented and verified. Factory reset/recovery access and hardware-level forced shutdown cannot be guaranteed against by an ordinary launcher.

## Upstream

The original Text Launcher code and MIT licence notice are retained. Child-mode and device-management additions are maintained in this fork.
