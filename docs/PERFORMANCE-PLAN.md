# Little Guardian performance plan

Performance is a product requirement for the primary Unisoc Android 12 tablet. The launcher must leave enough CPU, memory and foreground time for Android, TalkBack/SandFly and the selected TTS engine.

## Current design advantages

- Text-only launcher rows; no network-loaded artwork, video, analytics SDK or cloud account.
- The WebView is created only when the parent-approved learning-sites browser is opened.
- No animation loop or polling in the child launcher screen.
- App rows are now indexed through a precomputed visible list rather than repeatedly scanning a boolean filter array for each row.
- Installed TTS/accessibility provider packages are cached briefly and the cache is invalidated on package install, removal or replacement.

## Usage monitoring

The usage monitor needs to remain active only when protected child mode and a daily app allowance are enabled. The reader now rebuilds usage state once when the local day, approved app set or protected speech/accessibility package set changes. It then queries Android UsageStatsManager only from the end of the previous successful query, rather than rescanning the previous-day lookback window on every monitor cycle.

The first query after a process restart or local midnight still performs a wider history query so an app that remained in the foreground across midnight can be accounted for. This is deliberate correctness work. Later queries are incremental.

## Low-resource device policy

- Keep the child screen text-first and avoid loading application icons unless a measured accessibility benefit justifies their memory cost.
- Do not add animated backgrounds, parallax, video previews, image carousels or remote fonts.
- Keep WebView out of the process path until a child actually opens the learning-sites browser; destroy it when the browser activity ends.
- Do not start the foreground monitor unless child mode and the app-time limit require it.
- Avoid repeatedly querying PackageManager and AccessibilityManager; refresh only after package changes or cache expiry.
- Do not disable Android hardware acceleration globally or force software rendering without measurement. That can make the interface slower.
- Never reduce speech service priority, disable animations system-wide, or suspend TalkBack, SandFly or TTS as a performance shortcut.

## Emulator memory regression checks

- `GuardianMemoryFootprintTest` records package PSS, Java heap use and native heap allocation for the Child launcher, Parent Key, and Learning Sites with a locally loaded WebView page. It uses no remote page or network request.
- Starting emulator PSS ceilings are 192 MiB for the Child launcher, 160 MiB for Parent Key, and 256 MiB for the browser/WebView state. These are regression ceilings, not claims about actual device use or a substitute for a measured Unisoc baseline.
- The test records the measured values in the instrumentation logcat artifact at normal and 1.3× font scale. Same-package renderer processes are included when Android exposes them to the app process.

## Measurements before further tuning

Use the Android 12 emulator for repeatable regression tests, but measure actual frame time, memory and CPU on the Unisoc tablet before claiming an improvement. Record at minimum:
- App process PSS and peak memory while idle, opening parent controls and opening WebView.
- Startup-to-first-focus time and TalkBack focus-to-speech latency.
- Main-thread frame/jank during search typing and long app lists.
- CPU wakeups and usage-event query duration while the foreground monitor is enabled.
- Battery drain during a controlled idle period with child mode off and on.

A setting called “Performance mode” should only be added if it changes measurable behaviour. The first step is to make the normal mode efficient automatically, not add a switch that merely gives the illusion of optimisation.
