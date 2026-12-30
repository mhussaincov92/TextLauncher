#!/usr/bin/env bash
# Run the emulator lane in one shell so status capture and cleanup are reliable.
set -euo pipefail

: "${STRESS_LANE:?STRESS_LANE is required}"
: "${STRESS_API_LEVEL:?STRESS_API_LEVEL is required}"
: "${STRESS_CPU_CORES:?STRESS_CPU_CORES is required}"
: "${STRESS_RAM_SIZE:?STRESS_RAM_SIZE is required}"
: "${STRESS_HEAP_SIZE:?STRESS_HEAP_SIZE is required}"
: "${STRESS_FONT_SCALE:?STRESS_FONT_SCALE is required}"

REPORT_DIR="app/build/reports/emulator-stress"
mkdir -p "$REPORT_DIR"

restore_font_scale() {
  adb shell settings put system font_scale 1.0 >/dev/null 2>&1 || true
}
trap restore_font_scale EXIT

# The emulator action normally waits for boot completion. Keep a bounded
# second check here and record an infrastructure failure distinctly.
adb wait-for-device
boot_completed=""
for attempt in $(seq 1 30); do
  boot_completed="$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
  if [[ "$boot_completed" == "1" ]]; then
    break
  fi
  sleep 2
done

if [[ "$boot_completed" != "1" ]]; then
  adb devices -l > "$REPORT_DIR/${STRESS_LANE}-adb-devices.txt" 2>&1 || true
  echo "Emulator did not report sys.boot_completed=1" >&2
  exit 90
fi

{
  echo "Lane: $STRESS_LANE"
  echo "Commit: ${GITHUB_SHA:-unknown}"
  echo "Configured API: $STRESS_API_LEVEL"
  echo "Configured CPU cores: $STRESS_CPU_CORES"
  echo "Configured RAM: $STRESS_RAM_SIZE"
  echo "Configured AVD heap: $STRESS_HEAP_SIZE"
  echo "Font scale: $STRESS_FONT_SCALE"
  echo
  echo "Android release: $(adb shell getprop ro.build.version.release | tr -d '\r')"
  echo "Android API: $(adb shell getprop ro.build.version.sdk | tr -d '\r')"
  echo "Build fingerprint: $(adb shell getprop ro.build.fingerprint | tr -d '\r')"
  echo "Security patch: $(adb shell getprop ro.build.version.security_patch | tr -d '\r')"
  echo
  echo "=== Memory ==="
  adb shell cat /proc/meminfo | sed -n '1,16p'
  echo
  echo "=== Online CPUs ==="
  adb shell cat /sys/devices/system/cpu/online || true
  echo
  echo "=== Data partition ==="
  adb shell df -h /data || true
  echo
  echo "=== WebView provider ==="
  adb shell dumpsys webviewupdate || true
  echo
  echo "=== GMS package ==="
  adb shell dumpsys package com.google.android.gms 2>&1 | grep -E 'versionName=|versionCode=|enabled=' | sed -n '1,12p' || true
  echo
  echo "=== Play Store package ==="
  adb shell dumpsys package com.android.vending 2>&1 | grep -E 'versionName=|versionCode=|enabled=' | head -n 12 || true
  echo
  echo "=== Safe Browsing / package verifier setting hints ==="
  echo "secure package_verifier_user_consent: $(adb shell settings get secure package_verifier_user_consent | tr -d '\r' || true)"
  echo "global upload_apk_enable: $(adb shell settings get global upload_apk_enable | tr -d '\r' || true)"
  echo "global package_verifier_enable: $(adb shell settings get global package_verifier_enable | tr -d '\r' || true)"
  echo "NOTE: setting values are diagnostic only; they do not prove the active provider's consent interpretation."
} > "$REPORT_DIR/${STRESS_LANE}-device.txt" 2>&1

adb shell settings put system font_scale "$STRESS_FONT_SCALE"

test_exit=0
if ./gradlew --no-daemon connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=ademar.textlauncher.guardian.GuardianInstallRoleEntryPointTest,ademar.textlauncher.guardian.GuardianServiceRoleBoundaryTest,ademar.textlauncher.guardian.GuardianNetworkFilterLifecycleTest,ademar.textlauncher.guardian.LearningSitesBrowserBoundaryTest,ademar.textlauncher.guardian.GuardianTalkBackEmulatorTest; then
  test_exit=0
else
  test_exit=$?
fi

# Preserve device diagnostics even when instrumentation fails.
adb shell dumpsys meminfo com.localguardian.littleguardian > "$REPORT_DIR/${STRESS_LANE}-app-meminfo.txt" 2>&1 || true
adb shell dumpsys webviewupdate > "$REPORT_DIR/${STRESS_LANE}-webview-provider.txt" 2>&1 || true
adb shell dumpsys package com.google.android.gms > "$REPORT_DIR/${STRESS_LANE}-gms-package.txt" 2>&1 || true
adb logcat -d -t 5000 > "$REPORT_DIR/${STRESS_LANE}-logcat.txt" 2>&1 || true
adb shell settings put system font_scale 1.0 || true

exit "$test_exit"
