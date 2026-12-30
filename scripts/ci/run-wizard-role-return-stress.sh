#!/usr/bin/env bash
set -euo pipefail

# Each invocation runs both Parent and Unselected role-return cases against
# the same booted Android 12 emulator. Any failure stops the loop immediately.
for attempt in 1 2 3 4 5; do
  echo "Wizard role-return lifecycle repetition ${attempt}/5"
  ./gradlew --no-daemon connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=ademar.textlauncher.FirstRunSetupRoleReturnLifecycleTest
  echo "WIZARD_ROLE_RETURN_REPEAT_PASSED=${attempt}"
done
